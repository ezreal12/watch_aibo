package com.watchaibo.engine

import com.watchaibo.util.WatchAiboLogger
import kotlin.random.Random

/**
 * 음악 재생 감지 시 로봇 눈과 비주얼라이저의 음악 반응을 제어하는 컨트롤러.
 *
 * Perlin Noise + 가짜 BPM으로 자연스러운 리듬 시뮬레이션을 생성하고,
 * 비트에 맞춘 눈 크기 펄스, 좌우 스윙, 글로우 변화를 출력한다.
 *
 * 사용법:
 * 1. setMusicPlaying(true/false)로 음악 상태를 전달
 * 2. 매 프레임 update(currentTimeMs, deltaTimeMs) 호출
 * 3. 출력값(beatIntensity, swayX, eyeScalePulse 등)을 렌더러에서 참조
 */
class MusicModeController {

    companion object {
        private const val TAG = "MusicMode"

        // ── 전환 시간 ──
        private const val ENTER_TRANSITION_MS = 1500L
        private const val EXIT_TRANSITION_MS = 2000L

        // ── 비주얼라이저 ──
        const val BAR_COUNT = 32
        private const val BAND_COUNT = 8
        private const val BAR_SMOOTHING = 0.3f

        // ── 눈 반응 스케일 ──
        private const val SWAY_X_SCALE = 0.3f
        private const val SWAY_Y_SCALE = 0.15f
        private const val EYE_SCALE_PULSE_MAX = 0.05f
        private const val GLOW_PULSE_MAX = 0.25f

        // ── Squint (가늘게 감기) ──
        private const val SQUINT_TOTAL_DURATION_MS = 550L   // 150ms 감기 + 400ms 복귀
        private const val SQUINT_INTENSITY_THRESHOLD = 0.7f
        private const val SQUINT_MIN_BEAT_INTERVAL = 2
        private const val SQUINT_MAX_BEAT_INTERVAL = 3

        // ── 비주얼라이저 Perlin 노이즈 ──
        private const val BAR_NOISE_SPEED = 0.8f
        private const val BAR_NOISE_OFFSET_SCALE = 0.5f
        private const val BAR_BASE_AMPLITUDE = 0.3f
        private const val BAR_BEAT_AMPLITUDE = 0.5f
        private const val BAR_NOISE_AMPLITUDE = 0.2f
    }

    // ── 상태 ──
    /** 음악 모드가 활성 상태인지 (전환 중 포함) */
    var isActive: Boolean = false
        private set
    /** 전환 진행도 (0=비활성, 1=완전 활성) */
    var transitionProgress: Float = 0f
        private set

    // ── 출력값 (프레임 루프에서 참조) ──
    /** 비트 강도 (0~1) */
    var beatIntensity: Float = 0f
        private set
    /** 좌우 스윙 (-1~1) */
    var swayX: Float = 0f
        private set
    /** 상하 바운스 (0~1) */
    var swayY: Float = 0f
        private set
    /** 눈 크기 펄스 (0~0.12) */
    var eyeScalePulse: Float = 0f
        private set
    /** 글로우 밝기 펄스 (0~0.25) */
    var glowPulse: Float = 0f
        private set
    /** true일 때 눈 가늘게 감기 */
    var isSquinting: Boolean = false
        private set

    /** 비주얼라이저 바 진폭 데이터 (0~1, 32개) */
    val barAmplitudes: FloatArray = FloatArray(BAR_COUNT)

    // ── 내부 ──
    private val rhythmEngine = RhythmSimulationEngine()
    private var isMusicPlaying: Boolean = false
    private var enterStartTimeMs: Long = 0L
    private var exitStartTimeMs: Long = 0L
    private var isTransitioning: Boolean = false
    private var isEntering: Boolean = false

    // ── Squint 관리 ──
    private var squintStartTimeMs: Long = 0L
    private var lastBeatIndex: Int = -1
    private var beatsUntilSquint: Int = SQUINT_MIN_BEAT_INTERVAL
    private var beatsSinceSquint: Int = 0

    // ── 비주얼라이저 Perlin 시간 ──
    private var barNoiseTime: Float = 0f

    /**
     * 음악 재생 상태를 설정한다.
     * true로 전환 시 진입 애니메이션이 시작되고,
     * false로 전환 시 퇴장 애니메이션이 시작된다.
     *
     * @param playing 음악 재생 중 여부
     */
    fun setMusicPlaying(playing: Boolean) {
        if (playing == isMusicPlaying) return
        isMusicPlaying = playing

        if (playing) {
            onMusicStarted()
        } else {
            onMusicStopped()
        }
    }

    /**
     * 매 프레임 호출. 전환 보간, 리듬 시뮬레이션, 출력값을 갱신한다.
     *
     * @param currentTimeMs 현재 시각 (uptimeMillis)
     * @param deltaTimeMs 이전 프레임 이후 경과 시간 (밀리초)
     */
    fun update(currentTimeMs: Long, deltaTimeMs: Long) {
        // 1) 전환 보간 업데이트
        updateTransition(currentTimeMs)

        // 2) 비활성이면 출력 0
        if (transitionProgress <= 0f) {
            resetOutputs()
            return
        }

        // 3) 리듬 시뮬레이션 업데이트
        val rhythm = rhythmEngine.update(deltaTimeMs)

        // 4) 전환 진행도에 따라 출력값 스케일링
        val t = transitionProgress
        beatIntensity = rhythm.beatIntensity * t
        swayX = kotlin.math.sin(rhythm.swayPhase) * SWAY_X_SCALE * t
        swayY = kotlin.math.abs(kotlin.math.sin(rhythm.swayPhase * 2f)) * SWAY_Y_SCALE * t
        eyeScalePulse = rhythm.beatIntensity * EYE_SCALE_PULSE_MAX * t
        glowPulse = rhythm.beatIntensity * GLOW_PULSE_MAX * t

        // 5) Squint (가늘게 감기) 업데이트
        updateSquint(currentTimeMs, rhythm)

        // 6) 비주얼라이저 바 업데이트
        updateBars(rhythm, deltaTimeMs)
    }

    // ── 전환 처리 ──

    /** 음악 시작 시 진입 전환을 시작한다. */
    private fun onMusicStarted() {
        isActive = true
        isTransitioning = true
        isEntering = true
        enterStartTimeMs = System.currentTimeMillis()
        rhythmEngine.reset()

        WatchAiboLogger.i(TAG, "음악 모드 진입 시작 (${ENTER_TRANSITION_MS}ms)")
    }

    /** 음악 종료 시 퇴장 전환을 시작한다. */
    private fun onMusicStopped() {
        isTransitioning = true
        isEntering = false
        exitStartTimeMs = System.currentTimeMillis()

        WatchAiboLogger.i(TAG, "음악 모드 퇴장 시작 (${EXIT_TRANSITION_MS}ms)")
    }

    /**
     * 전환 진행도를 업데이트한다.
     * 진입: 0→1 (1.5초), 퇴장: 1→0 (2초)
     */
    private fun updateTransition(currentTimeMs: Long) {
        if (!isTransitioning) return

        val now = System.currentTimeMillis()

        if (isEntering) {
            // 진입 전환: 0 → 1
            val elapsed = now - enterStartTimeMs
            transitionProgress = (elapsed.toFloat() / ENTER_TRANSITION_MS).coerceIn(0f, 1f)

            if (transitionProgress >= 1f) {
                isTransitioning = false
                WatchAiboLogger.d(TAG, "음악 모드 진입 완료")
            }
        } else {
            // 퇴장 전환: 1 → 0
            val elapsed = now - exitStartTimeMs
            transitionProgress = 1f - (elapsed.toFloat() / EXIT_TRANSITION_MS).coerceIn(0f, 1f)

            if (transitionProgress <= 0f) {
                isTransitioning = false
                isActive = false
                resetOutputs()
                resetSquintState()
                barNoiseTime = 0f
                WatchAiboLogger.d(TAG, "음악 모드 퇴장 완료")
            }
        }
    }

    // ── Squint (가늘게 감기) ──

    /**
     * 가늘게 감기(squint)를 업데이트한다.
     * 2~3비트 중 1번, beatIntensity > 0.7이고 강박일 때 트리거.
     * 총 550ms(150ms 감기 + 400ms 복귀) 유지.
     */
    private fun updateSquint(currentTimeMs: Long, rhythm: RhythmState) {
        // 현재 squint 진행 중이면 만료 체크
        if (isSquinting) {
            val elapsed = currentTimeMs - squintStartTimeMs
            if (elapsed >= SQUINT_TOTAL_DURATION_MS) {
                isSquinting = false
            }
            return
        }

        // 새 비트 감지
        if (rhythm.currentBeatIndex != lastBeatIndex) {
            lastBeatIndex = rhythm.currentBeatIndex
            beatsSinceSquint++

            // 조건: 강박 + 충분한 강도 + 비트 간격 충족
            if (rhythm.isAccent &&
                rhythm.beatIntensity > SQUINT_INTENSITY_THRESHOLD &&
                beatsSinceSquint >= beatsUntilSquint
            ) {
                triggerSquint(currentTimeMs)
            }
        }
    }

    /** 가늘게 감기를 트리거한다. */
    private fun triggerSquint(currentTimeMs: Long) {
        isSquinting = true
        squintStartTimeMs = currentTimeMs
        beatsSinceSquint = 0
        beatsUntilSquint = SQUINT_MIN_BEAT_INTERVAL + Random.nextInt(
            SQUINT_MAX_BEAT_INTERVAL - SQUINT_MIN_BEAT_INTERVAL + 1
        )
    }

    /** squint 상태를 초기화한다. */
    private fun resetSquintState() {
        isSquinting = false
        squintStartTimeMs = 0L
        lastBeatIndex = -1
        beatsSinceSquint = 0
        beatsUntilSquint = SQUINT_MIN_BEAT_INTERVAL
    }

    // ── 비주얼라이저 바 ──

    /**
     * 32개 비주얼라이저 바를 업데이트한다.
     *
     * 8개 밴드를 Perlin noise로 생성한 뒤 32개 바로 보간하고,
     * 인접 바 간 스무딩을 적용한다.
     */
    private fun updateBars(rhythm: RhythmState, deltaTimeMs: Long) {
        barNoiseTime += deltaTimeMs * 0.001f * BAR_NOISE_SPEED
        val t = transitionProgress

        // 1) 8밴드 Perlin noise 생성
        val bands = FloatArray(BAND_COUNT) { i ->
            val noiseVal = SimplePerlinNoise.noise1D(barNoiseTime + i * BAR_NOISE_OFFSET_SCALE)
            val base = BAR_BASE_AMPLITUDE + rhythm.beatIntensity * BAR_BEAT_AMPLITUDE
            (base + noiseVal * BAR_NOISE_AMPLITUDE).coerceIn(0f, 1f) * t
        }

        // 2) 8밴드 → 32바 보간
        val barsPerBand = BAR_COUNT.toFloat() / BAND_COUNT
        for (i in 0 until BAR_COUNT) {
            val bandPos = i / barsPerBand
            val bandIndex = bandPos.toInt().coerceIn(0, BAND_COUNT - 2)
            val fraction = bandPos - bandIndex
            val interpolated = SimplePerlinNoise.lerp(
                bands[bandIndex],
                bands[bandIndex + 1],
                fraction
            )
            barAmplitudes[i] = interpolated
        }

        // 3) 인접 바 간 스무딩 (양방향 평균)
        smoothBars()
    }

    /** 인접 바 간 스무딩을 적용한다. */
    private fun smoothBars() {
        // 임시 배열 없이 1-pass 스무딩 (좌→우)
        for (i in 1 until BAR_COUNT) {
            barAmplitudes[i] = SimplePerlinNoise.lerp(
                barAmplitudes[i],
                barAmplitudes[i - 1],
                BAR_SMOOTHING
            )
        }
        // 우→좌 스무딩 (양방향 균형)
        for (i in BAR_COUNT - 2 downTo 0) {
            barAmplitudes[i] = SimplePerlinNoise.lerp(
                barAmplitudes[i],
                barAmplitudes[i + 1],
                BAR_SMOOTHING * 0.5f
            )
        }
    }

    // ── 출력 리셋 ──

    /** 모든 출력값을 0으로 초기화한다. */
    private fun resetOutputs() {
        beatIntensity = 0f
        swayX = 0f
        swayY = 0f
        eyeScalePulse = 0f
        glowPulse = 0f
        isSquinting = false
        for (i in barAmplitudes.indices) {
            barAmplitudes[i] = 0f
        }
    }
}

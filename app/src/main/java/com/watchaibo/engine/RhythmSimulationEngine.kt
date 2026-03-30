package com.watchaibo.engine

import com.watchaibo.util.WatchAiboLogger
import kotlin.random.Random

/**
 * 가짜 BPM + Perlin Noise 기반 리듬 시뮬레이션 엔진.
 *
 * 실제 오디오 데이터 없이 자연스러운 리듬감을 생성한다.
 * BPM은 60~160 범위에서 부드럽게 변하며,
 * 4가지 강세 패턴(BASIC, SYNCO, HALF, BUILDUP)을 순환한다.
 */
class RhythmSimulationEngine {

    companion object {
        private const val TAG = "RhythmEngine"

        // ── BPM 범위 ──
        private const val BPM_MIN = 80f
        private const val BPM_MAX = 140f
        private const val BPM_EFFECTIVE_MIN = 60f
        private const val BPM_EFFECTIVE_MAX = 160f

        // ── BPM 보간 속도 ──
        private const val BPM_LERP_SPEED = 0.02f

        // ── Perlin 노이즈 배율 ──
        private const val BPM_NOISE_SCALE = 0.1f
        private const val BPM_NOISE_AMPLITUDE = 5f
        private const val SWAY_NOISE_SCALE = 0.5f
        private const val SWAY_NOISE_AMPLITUDE = 0.4f
        private const val ENERGY_NOISE_SCALE = 0.3f
        private const val ENERGY_NOISE_BASE = 0.7f
        private const val ENERGY_NOISE_AMPLITUDE = 0.3f

        // ── 비트 곡선 (ADSR) ──
        private const val ATTACK_END = 0.1f
        private const val DECAY_END = 0.3f
        private const val DECAY_DROP = 0.4f
        private const val SUSTAIN_LEVEL = 0.6f
    }

    // ── BPM 관리 ──
    private var currentBPM: Float = 110f
    private var targetBPM: Float = 110f
    private var beatPhase: Float = 0f
    var currentBeatIndex: Int = 0
        private set
    private var beatsInPattern: Int = 0
    private var bpmChangeAfterBeats: Int = randomBeatCount()

    // ── 강세 패턴 ──
    private val PATTERNS = arrayOf(
        floatArrayOf(1.0f, 0.4f, 0.7f, 0.4f),   // BASIC (4/4 기본)
        floatArrayOf(1.0f, 0.3f, 0.5f, 0.8f),   // SYNCO (싱코페이션)
        floatArrayOf(1.0f, 0.2f, 1.0f, 0.2f),   // HALF (2박 강세)
        floatArrayOf(0.5f, 0.6f, 0.7f, 1.0f)    // BUILDUP (점진 상승)
    )
    private val PATTERN_NAMES = arrayOf("BASIC", "SYNCO", "HALF", "BUILDUP")
    private var currentPatternIndex: Int = 0
    private var currentPattern: FloatArray = PATTERNS[0]

    // ── Perlin noise 시간 ──
    private var perlinTime: Float = 0f

    /**
     * 매 프레임 호출. 리듬 상태를 갱신하고 반환한다.
     *
     * @param deltaTimeMs 이전 프레임 이후 경과 시간 (밀리초)
     * @return 현재 리듬 상태
     */
    fun update(deltaTimeMs: Long): RhythmState {
        // 1) BPM 부드러운 보간
        currentBPM = SimplePerlinNoise.lerp(currentBPM, targetBPM, BPM_LERP_SPEED)

        // 2) Perlin noise로 BPM 미세 변동
        val bpmNoise = SimplePerlinNoise.noise1D(perlinTime * BPM_NOISE_SCALE + 200f) * BPM_NOISE_AMPLITUDE
        val effectiveBPM = (currentBPM + bpmNoise).coerceIn(BPM_EFFECTIVE_MIN, BPM_EFFECTIVE_MAX)
        val beatIntervalMs = 60000f / effectiveBPM

        // 3) 비트 위상 진행
        beatPhase += deltaTimeMs / beatIntervalMs
        if (beatPhase >= 1f) {
            beatPhase -= 1f
            onNewBeat()
        }

        // 4) Perlin 시간 진행
        perlinTime += deltaTimeMs * 0.001f

        // 5) 비트 곡선 (ADSR 엔벨로프)
        val rawBeat = beatCurve(beatPhase)
        val accentMultiplier = currentPattern[currentBeatIndex % currentPattern.size]

        // 6) 에너지 노이즈
        val energyNoise = SimplePerlinNoise.noise1D(perlinTime * ENERGY_NOISE_SCALE) *
                ENERGY_NOISE_AMPLITUDE + ENERGY_NOISE_BASE

        // 7) 스웨이 위상
        val swayPhase = perlinTime * 2f +
                SimplePerlinNoise.noise1D(perlinTime * SWAY_NOISE_SCALE + 100f) * SWAY_NOISE_AMPLITUDE

        return RhythmState(
            beatIntensity = (rawBeat * accentMultiplier * energyNoise).coerceIn(0f, 1f),
            isOnBeat = beatPhase < 0.1f,
            isAccent = currentBeatIndex % currentPattern.size == 0,
            swayPhase = swayPhase,
            energy = energyNoise,
            currentBeatIndex = currentBeatIndex
        )
    }

    /** 리듬 엔진 상태를 초기화한다. */
    fun reset() {
        currentBPM = 110f
        targetBPM = 110f
        beatPhase = 0f
        currentBeatIndex = 0
        beatsInPattern = 0
        bpmChangeAfterBeats = randomBeatCount()
        currentPatternIndex = 0
        currentPattern = PATTERNS[0]
        perlinTime = 0f
        WatchAiboLogger.d(TAG, "리듬 엔진 리셋")
    }

    // ── 내부 로직 ──

    /**
     * 비트 곡선 (ADSR 엔벨로프).
     * attack(0~0.1) → decay(0.1~0.3) → sustain+release(0.3~1.0)
     */
    private fun beatCurve(phase: Float): Float {
        return when {
            phase < ATTACK_END -> phase / ATTACK_END                                           // attack
            phase < DECAY_END -> 1.0f - (phase - ATTACK_END) / (DECAY_END - ATTACK_END) * DECAY_DROP  // decay
            else -> SUSTAIN_LEVEL * (1.0f - (phase - DECAY_END) / (1.0f - DECAY_END))         // sustain+release
        }.coerceIn(0f, 1f)
    }

    /** 새 비트 발생 시 호출. 패턴 순환과 BPM 변경을 처리한다. */
    private fun onNewBeat() {
        currentBeatIndex++
        beatsInPattern++

        // BPM 변경 주기 도달 시 새 BPM 설정
        if (beatsInPattern >= bpmChangeAfterBeats) {
            changeBPM()
            beatsInPattern = 0
            bpmChangeAfterBeats = randomBeatCount()
        }

        // 16비트마다 패턴 변경
        if (currentBeatIndex % 16 == 0) {
            changePattern()
        }
    }

    /** 새로운 목표 BPM을 랜덤 설정한다. */
    private fun changeBPM() {
        val oldBPM = targetBPM
        targetBPM = BPM_MIN + Random.nextFloat() * (BPM_MAX - BPM_MIN)
        WatchAiboLogger.d(TAG, "BPM 변경: ${oldBPM.toInt()} → ${targetBPM.toInt()}")
    }

    /** 다음 강세 패턴으로 전환한다. */
    private fun changePattern() {
        val oldIndex = currentPatternIndex
        currentPatternIndex = (currentPatternIndex + 1 + Random.nextInt(PATTERNS.size - 1)) % PATTERNS.size
        currentPattern = PATTERNS[currentPatternIndex]
        WatchAiboLogger.d(TAG, "패턴 변경: ${PATTERN_NAMES[oldIndex]} → ${PATTERN_NAMES[currentPatternIndex]}")
    }

    /** BPM 변경 주기용 랜덤 비트 수 (16~32) */
    private fun randomBeatCount(): Int = 16 + Random.nextInt(17)
}

/**
 * 리듬 시뮬레이션의 프레임별 출력 상태.
 */
data class RhythmState(
    /** 비트 강도 (0~1) */
    val beatIntensity: Float,
    /** 현재 비트 시점인지 여부 (위상 < 0.1) */
    val isOnBeat: Boolean,
    /** 현재 비트가 강박인지 여부 */
    val isAccent: Boolean,
    /** 스웨이(좌우 흔들림) 위상값 */
    val swayPhase: Float,
    /** 에너지 레벨 (0.4~1.0) */
    val energy: Float,
    /** 현재 비트 인덱스 (누적) */
    val currentBeatIndex: Int
)

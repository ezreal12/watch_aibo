package com.watchaibo.engine

import com.watchaibo.util.WatchAiboLogger
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 로봇 눈의 시선(Gaze) 방향을 제어하는 컨트롤러.
 *
 * Compose에 의존하지 않는 순수 Kotlin 클래스로,
 * 매 프레임마다 update()를 호출하여 현재 시선 위치를 갱신한다.
 *
 * 주요 기능:
 * - LERP 기반 부드러운 시선 이동
 * - 특정 위치 바라보기 (lookAt)
 * - 랜덤 시선 이동 (randomLook)
 * - Idle 모드: 자동으로 주기적 랜덤 시선 이동
 * - 성격 모드에 따른 시선 이동 속도 조절
 */
class GazeController(
    /** LERP 보간 속도 (0~1, 클수록 빠르게 목표에 도달) */
    private var lerpSpeed: Float = 0.08f
) {
    companion object {
        private const val TAG = "GazeCtrl"

        /** 시선 X 범위 (-MAX ~ +MAX) */
        private const val MAX_GAZE_X = 1.0f

        /** 시선 Y 범위 (-MAX ~ +MAX) */
        private const val MAX_GAZE_Y = 1.0f

        /** 랜덤 시선의 X 범위 제한 */
        private const val RANDOM_X_RANGE = 0.7f

        /** 랜덤 시선의 Y 범위 제한 (수직은 더 제한적) */
        private const val RANDOM_Y_RANGE = 0.3f

        /** 시선이 목표에 도달했다고 판정하는 임계값 */
        private const val ARRIVAL_THRESHOLD = 0.005f

        /** 기본 Idle 모드 최소 간격 (ms) */
        private const val DEFAULT_IDLE_MIN_INTERVAL_MS = 1500L

        /** 기본 Idle 모드 최대 간격 (ms) */
        private const val DEFAULT_IDLE_MAX_INTERVAL_MS = 4000L

        /** deltaTime 최대 제한 (ms) - 너무 큰 점프 방지 */
        private const val MAX_DELTA_TIME_MS = 100L
    }

    // --- 현재 시선 위치 (읽기 전용 외부 접근) ---

    /** 현재 시선 X 위치 (-1=왼쪽, 0=중앙, 1=오른쪽) */
    var currentX: Float = 0f
        private set

    /** 현재 시선 Y 위치 (-1=위, 0=중앙, 1=아래) */
    var currentY: Float = 0f
        private set

    // --- 내부 상태 ---

    /** 목표 시선 X */
    private var targetX: Float = 0f

    /** 목표 시선 Y */
    private var targetY: Float = 0f

    /** 시선이 목표에 도달했는지 여부 */
    private var arrived: Boolean = true

    /** 속도 배율 (성격 모드에 의해 조절) */
    private var speedMultiplier: Float = 1.0f

    // --- Idle 모드 ---

    /** Idle 모드 활성화 여부 */
    private var idleModeEnabled: Boolean = false

    /** Idle 시선 이동 최소 간격 (ms) */
    private var idleMinIntervalMs: Long = DEFAULT_IDLE_MIN_INTERVAL_MS

    /** Idle 시선 이동 최대 간격 (ms) */
    private var idleMaxIntervalMs: Long = DEFAULT_IDLE_MAX_INTERVAL_MS

    /** 다음 Idle 시선 이동 시각 (ms) */
    private var nextIdleLookTimeMs: Long = 0L

    /** 누적 시간 (ms) - Idle 타이머용 */
    private var accumulatedTimeMs: Long = 0L

    /** 초기화 여부 */
    private var initialized: Boolean = false

    // --- 공개 API ---

    /**
     * 매 프레임마다 호출하여 시선 위치를 업데이트한다.
     *
     * @param deltaTimeMs 이전 프레임으로부터 경과한 시간 (밀리초)
     */
    fun update(deltaTimeMs: Long) {
        // 첫 호출 시 초기화
        if (!initialized) {
            initialize()
        }

        // deltaTime 제한 (탭 전환 등으로 큰 점프 방지)
        val clampedDelta = deltaTimeMs.coerceIn(0L, MAX_DELTA_TIME_MS)

        // 누적 시간 갱신
        accumulatedTimeMs += clampedDelta

        // Idle 모드 처리
        if (idleModeEnabled) {
            updateIdleMode()
        }

        // 시선 보간 업데이트
        updateGazeInterpolation(clampedDelta)
    }

    /**
     * 특정 위치를 바라보도록 목표를 설정한다.
     *
     * @param x 목표 X 위치 (-1.0 ~ 1.0)
     * @param y 목표 Y 위치 (-1.0 ~ 1.0)
     */
    fun lookAt(x: Float, y: Float) {
        val clampedX = x.coerceIn(-MAX_GAZE_X, MAX_GAZE_X)
        val clampedY = y.coerceIn(-MAX_GAZE_Y, MAX_GAZE_Y)

        WatchAiboLogger.d(TAG, "lookAt 호출: (%.2f, %.2f) → 클램프: (%.2f, %.2f)".format(x, y, clampedX, clampedY))

        targetX = clampedX
        targetY = clampedY
        arrived = false
    }

    /**
     * 랜덤 위치를 바라보도록 목표를 설정한다.
     * X: -0.7~0.7, Y: -0.3~0.3 범위 내에서 랜덤 선택.
     */
    fun randomLook() {
        val rx = Random.nextFloat() * 2 * RANDOM_X_RANGE - RANDOM_X_RANGE
        val ry = Random.nextFloat() * 2 * RANDOM_Y_RANGE - RANDOM_Y_RANGE

        WatchAiboLogger.d(TAG, "randomLook: (%.2f, %.2f)".format(rx, ry))
        lookAt(rx, ry)
    }

    /**
     * 시선을 중앙(0, 0)으로 되돌린다.
     */
    fun lookCenter() {
        WatchAiboLogger.d(TAG, "lookCenter 호출")
        lookAt(0f, 0f)
    }

    /**
     * Idle 시선 모드를 설정한다.
     * 활성화하면 주기적으로 자동 randomLook을 실행한다.
     *
     * @param enabled Idle 모드 활성화 여부
     * @param minInterval 최소 간격 (ms)
     * @param maxInterval 최대 간격 (ms)
     */
    fun setIdleMode(
        enabled: Boolean,
        minInterval: Long = DEFAULT_IDLE_MIN_INTERVAL_MS,
        maxInterval: Long = DEFAULT_IDLE_MAX_INTERVAL_MS
    ) {
        val wasEnabled = idleModeEnabled
        idleModeEnabled = enabled
        idleMinIntervalMs = minInterval.coerceAtLeast(500L)
        idleMaxIntervalMs = maxInterval.coerceAtLeast(idleMinIntervalMs + 500L)

        if (enabled && !wasEnabled) {
            scheduleNextIdleLook()
            WatchAiboLogger.i(TAG, "Idle 모드 활성화 - 간격: ${idleMinIntervalMs}~${idleMaxIntervalMs}ms")
        } else if (!enabled && wasEnabled) {
            WatchAiboLogger.i(TAG, "Idle 모드 비활성화")
        }
    }

    /**
     * 성격 모드에 따라 시선 이동 속도를 조절한다.
     *
     * @param speed 속도 배율 (0.5=느림/차분, 1.0=보통, 2.0=빠름/활발)
     */
    fun setSpeed(speed: Float) {
        val clampedSpeed = speed.coerceIn(0.1f, 5.0f)
        if (clampedSpeed == speedMultiplier) return
        WatchAiboLogger.i(TAG, "시선 속도 변경: $speedMultiplier → $clampedSpeed (lerpSpeed: $lerpSpeed)")
        speedMultiplier = clampedSpeed
    }

    /**
     * LERP 보간 속도를 직접 설정한다.
     *
     * @param speed 보간 속도 (0.01~0.5, 클수록 빠르게 도달)
     */
    fun setLerpSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.01f, 0.5f)
        if (clamped == lerpSpeed) return
        lerpSpeed = clamped
        WatchAiboLogger.d(TAG, "LERP 속도 설정: $lerpSpeed")
    }

    /**
     * 시선이 현재 목표에 도달했는지 반환한다.
     */
    fun hasArrived(): Boolean = arrived

    /**
     * 현재 시선 상태 정보를 반환한다 (디버깅용).
     */
    fun getDebugInfo(): String {
        return "GazeController[current=(%.2f, %.2f), target=(%.2f, %.2f), " +
                "arrived=$arrived, speed=$speedMultiplier, idle=$idleModeEnabled]"
                    .format(currentX, currentY, targetX, targetY)
    }

    // --- 내부 로직 ---

    /**
     * 첫 update 호출 시 초기화를 수행한다.
     */
    private fun initialize() {
        initialized = true
        WatchAiboLogger.i(TAG, "초기화 완료 - lerpSpeed: $lerpSpeed, speedMultiplier: $speedMultiplier")
    }

    /**
     * Idle 모드 타이머 확인 및 자동 randomLook 실행.
     */
    private fun updateIdleMode() {
        if (accumulatedTimeMs >= nextIdleLookTimeMs) {
            WatchAiboLogger.d(TAG, "Idle 자동 시선 이동 실행")
            randomLook()
            scheduleNextIdleLook()
        }
    }

    /**
     * 시선 LERP 보간 업데이트.
     * deltaTime을 기반으로 프레임 독립적인 보간을 수행한다.
     */
    private fun updateGazeInterpolation(deltaTimeMs: Long) {
        if (arrived) return

        // 프레임 독립적 보간 계수 계산
        // 60fps 기준으로 lerpSpeed를 정규화
        val frameNormalizedSpeed = lerpSpeed * speedMultiplier * (deltaTimeMs / 16.667f)
        val t = frameNormalizedSpeed.coerceIn(0f, 1f)

        // LERP 보간
        val prevX = currentX
        val prevY = currentY
        currentX = lerp(currentX, targetX, t)
        currentY = lerp(currentY, targetY, t)

        // 도달 판정
        val distanceX = abs(currentX - targetX)
        val distanceY = abs(currentY - targetY)
        val distance = sqrt(distanceX * distanceX + distanceY * distanceY)

        if (distance < ARRIVAL_THRESHOLD) {
            currentX = targetX
            currentY = targetY
            arrived = true
            WatchAiboLogger.d(TAG, "시선 목표 도달: (%.2f, %.2f)".format(currentX, currentY))
        }
    }

    /**
     * 다음 Idle 시선 이동 시간을 스케줄링한다.
     */
    private fun scheduleNextIdleLook() {
        // 속도 배율 적용: 빠를수록 간격이 짧아짐
        val adjustedMin = (idleMinIntervalMs / speedMultiplier).toLong().coerceAtLeast(300L)
        val adjustedMax = (idleMaxIntervalMs / speedMultiplier).toLong().coerceAtLeast(adjustedMin + 300L)

        val interval = Random.nextLong(adjustedMin, adjustedMax + 1)
        nextIdleLookTimeMs = accumulatedTimeMs + interval

        WatchAiboLogger.d(TAG, "다음 Idle 시선 이동 예약: +${interval}ms (범위: ${adjustedMin}~${adjustedMax}ms)")
    }

    /**
     * 두 값 사이를 선형 보간한다.
     */
    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

package com.watchaibo.power

import com.watchaibo.util.WatchAiboLogger

private const val TAG = "FrameRateCtrl"

/** Ambient 모드 프레임 간격 (ms) - 1fps */
private const val AMBIENT_FRAME_INTERVAL_MS = 1000L

/** Pseudo-Ambient 모드 프레임 간격 (ms) - 2fps */
private const val PSEUDO_AMBIENT_FRAME_INTERVAL_MS = 500L

/**
 * 동적 프레임 레이트 컨트롤러.
 *
 * 상태(Ambient/Interactive, idle/animating)와 PowerProfile에 따라
 * 프레임 루프의 실행 간격을 동적으로 조절한다.
 *
 * 사용 방법 (RobotEyeScreen 프레임 루프에서):
 * ```
 * while (true) {
 *     withFrameMillis { ... }
 *     delay(frameRateController.getDelayMs())
 * }
 * ```
 */
class FrameRateController {

    /** 현재 애니메이션 진행 중 여부 */
    var isAnimating: Boolean = false
        private set

    /** Ambient 모드 여부 */
    var isAmbient: Boolean = false
        private set

    /** Pseudo-Ambient 모드 여부 (5분 무상호작용) */
    var isPseudoAmbient: Boolean = false
        private set

    /** 활성 프레임 간격 (ms) - PowerProfile에서 설정 */
    private var activeIntervalMs: Long = 16L

    /** 대기 프레임 간격 (ms) - PowerProfile에서 설정 */
    private var idleIntervalMs: Long = 66L

    /** 마지막 애니메이션 활성 시각 (ms) */
    private var lastAnimationTimeMs: Long = 0L

    /** 애니메이션 비활성 후 idle 전환까지 대기 시간 (ms) */
    private var idleTransitionDelayMs: Long = 500L

    /** 초기화 여부 */
    private var initialized: Boolean = false

    /**
     * PowerProfile로부터 프레임 간격을 업데이트한다.
     */
    fun updateFromProfile(profile: PowerProfile) {
        val prevActive = activeIntervalMs
        val prevIdle = idleIntervalMs

        activeIntervalMs = profile.activeFrameIntervalMs.coerceAtLeast(16L)
        idleIntervalMs = profile.idleFrameIntervalMs.coerceAtLeast(16L)

        if (!initialized || prevActive != activeIntervalMs || prevIdle != idleIntervalMs) {
            initialized = true
            WatchAiboLogger.i(TAG, "프레임 간격 업데이트: active=${activeIntervalMs}ms (~${1000 / activeIntervalMs}fps), " +
                "idle=${idleIntervalMs}ms (~${1000 / idleIntervalMs}fps)")
        }
    }

    /**
     * 애니메이션 활성 상태를 설정한다.
     *
     * 다음 조건 중 하나라도 true이면 animating:
     * - 깜빡임 진행 중
     * - 감정 전환 보간 중
     * - 시선 이동 중
     * - 바운스 애니메이션 중
     * - 어지러움 효과 중
     * - 터치 이벤트 직후 (2초간)
     */
    fun setAnimating(animating: Boolean, currentTimeMs: Long = System.currentTimeMillis()) {
        if (animating && !isAnimating) {
            WatchAiboLogger.d(TAG, "애니메이션 활성화")
        }
        isAnimating = animating
        if (animating) {
            lastAnimationTimeMs = currentTimeMs
        }
    }

    /**
     * Ambient 모드 상태를 설정한다.
     */
    fun setAmbient(ambient: Boolean) {
        if (isAmbient != ambient) {
            isAmbient = ambient
            WatchAiboLogger.i(TAG, "모드 전환: ${if (ambient) "Ambient (${AMBIENT_FRAME_INTERVAL_MS}ms)" else "Interactive"}")
        }
    }

    /**
     * Pseudo-Ambient 모드 상태를 설정한다.
     * 5분 무상호작용 시 진입하여 2fps로 감소.
     */
    fun setPseudoAmbient(pseudoAmbient: Boolean) {
        if (isPseudoAmbient != pseudoAmbient) {
            isPseudoAmbient = pseudoAmbient
            WatchAiboLogger.i(TAG, "Pseudo-Ambient: ${if (pseudoAmbient) "ON (${PSEUDO_AMBIENT_FRAME_INTERVAL_MS}ms, ~2fps)" else "OFF"}")
        }
    }

    /**
     * 다음 프레임까지 대기해야 할 시간(ms)을 반환한다.
     *
     * - Ambient 모드: 1000ms (1fps)
     * - Interactive + animating: activeIntervalMs
     * - Interactive + idle: idleIntervalMs
     *
     * withFrameMillis 자체가 ~16ms를 소비하므로 그만큼 차감.
     */
    fun getDelayMs(currentTimeMs: Long = System.currentTimeMillis()): Long {
        if (isAmbient) {
            return AMBIENT_FRAME_INTERVAL_MS
        }

        // Pseudo-Ambient: 2fps (Ambient보다 높지만 idle보다 낮음)
        if (isPseudoAmbient) {
            return PSEUDO_AMBIENT_FRAME_INTERVAL_MS
        }

        // 애니메이션이 끝난 후 일정 시간 지나면 idle로 전환
        val timeSinceLastAnimation = currentTimeMs - lastAnimationTimeMs
        val effectivelyIdle = !isAnimating && timeSinceLastAnimation > idleTransitionDelayMs

        val targetInterval = if (effectivelyIdle) {
            idleIntervalMs
        } else {
            activeIntervalMs
        }

        // withFrameMillis가 ~16ms 소비하므로 차감
        return (targetInterval - 16L).coerceAtLeast(0L)
    }

    /**
     * 현재 프레임 레이트 상태 디버그 정보.
     */
    fun getDebugInfo(): String {
        val mode = when {
            isAmbient -> "AMBIENT"
            isPseudoAmbient -> "PSEUDO_AMBIENT"
            isAnimating -> "ACTIVE"
            else -> "IDLE"
        }
        val interval = when {
            isAmbient -> AMBIENT_FRAME_INTERVAL_MS
            isPseudoAmbient -> PSEUDO_AMBIENT_FRAME_INTERVAL_MS
            isAnimating -> activeIntervalMs
            else -> idleIntervalMs
        }
        return "FrameRate[$mode, ~${1000 / interval}fps, interval=${interval}ms]"
    }
}

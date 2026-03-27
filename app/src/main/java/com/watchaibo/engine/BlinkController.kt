package com.watchaibo.engine

import com.watchaibo.util.WatchAiboLogger
import kotlin.math.pow
import kotlin.random.Random

/**
 * 로봇 눈의 깜빡임(Blink)을 제어하는 상태 머신.
 *
 * Compose에 의존하지 않는 순수 Kotlin 클래스로,
 * 매 프레임마다 update()를 호출하여 현재 blinkProgress(0~1)를 얻는다.
 *
 * 주요 기능:
 * - 랜덤 자동 깜빡임 (3~8초 간격, 설정 가능)
 * - 비대칭 속도: 닫히는 단계가 열리는 단계보다 빠름
 * - 즉시 깜빡임 트리거 / 더블 블링크
 * - 성격 모드에 따른 속도 조절
 */
class BlinkController(
    /** 자동 깜빡임 최소 간격 (ms) */
    private var minIntervalMs: Long = 3000L,
    /** 자동 깜빡임 최대 간격 (ms) */
    private var maxIntervalMs: Long = 8000L,
    /** 깜빡임 총 지속시간 (ms) - 닫힘+열림 합산 */
    private var blinkDurationMs: Long = 200L
) {
    companion object {
        private const val TAG = "BlinkCtrl"

        /** 깜빡임에서 닫히는 단계가 차지하는 비율 (빠르게 닫힘) */
        private const val CLOSE_PHASE_RATIO = 0.35f

        /** 깜빡임에서 열리는 단계가 차지하는 비율 (천천히 열림) */
        private const val OPEN_PHASE_RATIO = 0.65f

        /** 더블 블링크 간 대기 시간 (ms) */
        private const val DOUBLE_BLINK_GAP_MS = 120L

        /** 최소 깜빡임 지속시간 (ms) */
        private const val MIN_BLINK_DURATION_MS = 150L

        /** 최대 깜빡임 지속시간 (ms) */
        private const val MAX_BLINK_DURATION_MS = 300L
    }

    /**
     * 깜빡임 상태 머신의 현재 상태.
     */
    private enum class BlinkPhase {
        /** 눈이 열려있는 대기 상태 */
        IDLE,
        /** 눈이 닫히는 중 */
        CLOSING,
        /** 눈이 열리는 중 */
        OPENING,
        /** 더블 블링크 사이 대기 */
        DOUBLE_BLINK_GAP
    }

    // --- 상태 변수 ---

    /** 현재 깜빡임 진행도 (0=눈 열림, 1=눈 닫힘) */
    private var _blinkProgress: Float = 0f

    /** 현재 깜빡임 상태 */
    private var phase: BlinkPhase = BlinkPhase.IDLE

    /** 현재 상태가 시작된 시각 (ms) */
    private var phaseStartTimeMs: Long = 0L

    /** 다음 자동 깜빡임 시각 (ms) */
    private var nextAutoBlinkTimeMs: Long = 0L

    /** 속도 배율 (성격 모드에 의해 조절) */
    private var speedMultiplier: Float = 1.0f

    /** 더블 블링크 대기 중인지 여부 */
    private var pendingDoubleBlink: Boolean = false

    /** 마지막 update가 호출된 시각 (초기화 감지용) */
    private var lastUpdateTimeMs: Long = 0L

    /** 초기화 여부 */
    private var initialized: Boolean = false

    // --- 공개 API ---

    /**
     * 매 프레임마다 호출하여 현재 blinkProgress를 반환한다.
     *
     * @param currentTimeMs 현재 시각 (밀리초, SystemClock.uptimeMillis() 등)
     * @return blinkProgress (0=눈 열림, 1=눈 닫힘)
     */
    fun update(currentTimeMs: Long): Float {
        // 첫 호출 시 초기화
        if (!initialized) {
            initialize(currentTimeMs)
        }

        lastUpdateTimeMs = currentTimeMs

        when (phase) {
            BlinkPhase.IDLE -> updateIdle(currentTimeMs)
            BlinkPhase.CLOSING -> updateClosing(currentTimeMs)
            BlinkPhase.OPENING -> updateOpening(currentTimeMs)
            BlinkPhase.DOUBLE_BLINK_GAP -> updateDoubleBlinkGap(currentTimeMs)
        }

        return _blinkProgress
    }

    /**
     * 즉시 깜빡임을 트리거한다.
     * 이미 깜빡임 중이면 무시한다.
     */
    fun triggerBlink() {
        if (phase != BlinkPhase.IDLE) {
            WatchAiboLogger.d(TAG, "깜빡임 트리거 무시 - 이미 진행 중: $phase")
            return
        }
        WatchAiboLogger.anim(TAG, "즉시 깜빡임 트리거")
        startBlink(lastUpdateTimeMs)
    }

    /**
     * 연속 2회 깜빡임(더블 블링크)을 트리거한다.
     * 이미 깜빡임 중이면 무시한다.
     */
    fun triggerDoubleBlink() {
        if (phase != BlinkPhase.IDLE) {
            WatchAiboLogger.d(TAG, "더블 블링크 트리거 무시 - 이미 진행 중: $phase")
            return
        }
        WatchAiboLogger.anim(TAG, "더블 블링크 트리거")
        pendingDoubleBlink = true
        startBlink(lastUpdateTimeMs)
    }

    /**
     * 성격 모드에 따라 깜빡임 빈도 및 속도를 조절한다.
     *
     * @param speed 속도 배율 (0.5=느림/차분, 1.0=보통, 2.0=빠름/활발)
     */
    fun setBlinkSpeed(speed: Float) {
        val clampedSpeed = speed.coerceIn(0.1f, 5.0f)
        if (clampedSpeed == speedMultiplier) return
        WatchAiboLogger.i(TAG, "깜빡임 속도 변경: $speedMultiplier → $clampedSpeed")
        speedMultiplier = clampedSpeed

        // 속도에 따라 깜빡임 간격 재조정
        recalculateBlinkDuration()
    }

    /**
     * 자동 깜빡임 간격을 설정한다.
     *
     * @param minMs 최소 간격 (ms)
     * @param maxMs 최대 간격 (ms)
     */
    fun setAutoBlinkInterval(minMs: Long, maxMs: Long) {
        require(minMs > 0) { "최소 간격은 0보다 커야 합니다: $minMs" }
        require(maxMs >= minMs) { "최대 간격($maxMs)은 최소 간격($minMs) 이상이어야 합니다" }

        WatchAiboLogger.i(TAG, "자동 깜빡임 간격 변경: ${minIntervalMs}~${maxIntervalMs}ms → ${minMs}~${maxMs}ms")
        minIntervalMs = minMs
        maxIntervalMs = maxMs
    }

    /**
     * 현재 깜빡임 상태 정보를 반환한다 (디버깅용).
     */
    fun getDebugInfo(): String {
        return "BlinkController[phase=$phase, progress=${"%.3f".format(_blinkProgress)}, " +
                "speed=$speedMultiplier, duration=${blinkDurationMs}ms]"
    }

    // --- 내부 로직 ---

    /**
     * 첫 update 호출 시 초기화를 수행한다.
     */
    private fun initialize(currentTimeMs: Long) {
        lastUpdateTimeMs = currentTimeMs
        scheduleNextAutoBlink(currentTimeMs)
        recalculateBlinkDuration()
        initialized = true
        WatchAiboLogger.i(TAG, "초기화 완료 - 간격: ${minIntervalMs}~${maxIntervalMs}ms, " +
                "지속시간: ${blinkDurationMs}ms, 속도: $speedMultiplier")
    }

    /**
     * IDLE 상태 업데이트: 자동 깜빡임 시점 확인.
     */
    private fun updateIdle(currentTimeMs: Long) {
        _blinkProgress = 0f

        if (currentTimeMs >= nextAutoBlinkTimeMs) {
            WatchAiboLogger.d(TAG, "자동 깜빡임 실행 (예정: ${nextAutoBlinkTimeMs}ms, 현재: ${currentTimeMs}ms)")
            startBlink(currentTimeMs)
        }
    }

    /**
     * CLOSING 상태 업데이트: 눈을 닫는 중.
     * easeIn 커브를 사용하여 처음에 느리고 끝에 빠르게 닫힌다.
     */
    private fun updateClosing(currentTimeMs: Long) {
        val closeDurationMs = (blinkDurationMs * CLOSE_PHASE_RATIO).toLong()
        val elapsed = currentTimeMs - phaseStartTimeMs
        val t = (elapsed.toFloat() / closeDurationMs.toFloat()).coerceIn(0f, 1f)

        // easeIn: 처음에 느리고 끝에 빠르게 (가속)
        _blinkProgress = easeIn(t)

        if (elapsed >= closeDurationMs) {
            // 닫힘 완료 → 열기 시작
            _blinkProgress = 1f
            transitionTo(BlinkPhase.OPENING, currentTimeMs)
        }
    }

    /**
     * OPENING 상태 업데이트: 눈을 여는 중.
     * easeOut 커브를 사용하여 처음에 빠르고 끝에 느리게 열린다.
     */
    private fun updateOpening(currentTimeMs: Long) {
        val openDurationMs = (blinkDurationMs * OPEN_PHASE_RATIO).toLong()
        val elapsed = currentTimeMs - phaseStartTimeMs
        val t = (elapsed.toFloat() / openDurationMs.toFloat()).coerceIn(0f, 1f)

        // easeOut: 처음에 빠르고 끝에 느리게 (감속)
        // 1에서 0으로 감소 (닫힘 → 열림)
        _blinkProgress = 1f - easeOut(t)

        if (elapsed >= openDurationMs) {
            // 열기 완료
            _blinkProgress = 0f
            onBlinkComplete(currentTimeMs)
        }
    }

    /**
     * DOUBLE_BLINK_GAP 상태: 더블 블링크 사이 짧은 대기.
     */
    private fun updateDoubleBlinkGap(currentTimeMs: Long) {
        _blinkProgress = 0f
        val elapsed = currentTimeMs - phaseStartTimeMs

        if (elapsed >= DOUBLE_BLINK_GAP_MS) {
            WatchAiboLogger.d(TAG, "더블 블링크 - 두 번째 깜빡임 시작")
            startBlink(currentTimeMs)
        }
    }

    /**
     * 깜빡임 한 사이클 완료 후 처리.
     */
    private fun onBlinkComplete(currentTimeMs: Long) {
        if (pendingDoubleBlink) {
            // 더블 블링크: 짧은 갭 후 두 번째 깜빡임
            pendingDoubleBlink = false
            transitionTo(BlinkPhase.DOUBLE_BLINK_GAP, currentTimeMs)
        } else {
            // 일반 완료: IDLE로 복귀
            transitionTo(BlinkPhase.IDLE, currentTimeMs)
            scheduleNextAutoBlink(currentTimeMs)
        }
    }

    /**
     * 깜빡임 시작.
     */
    private fun startBlink(currentTimeMs: Long) {
        transitionTo(BlinkPhase.CLOSING, currentTimeMs)
    }

    /**
     * 상태 전환.
     */
    private fun transitionTo(newPhase: BlinkPhase, currentTimeMs: Long) {
        val oldPhase = phase
        phase = newPhase
        phaseStartTimeMs = currentTimeMs

        if (oldPhase != newPhase) {
            WatchAiboLogger.d(TAG, "상태 전환: $oldPhase → $newPhase")
        }
    }

    /**
     * 다음 자동 깜빡임 시간을 랜덤으로 스케줄링한다.
     * 속도 배율이 적용되어 빠른 성격은 더 자주 깜빡인다.
     */
    private fun scheduleNextAutoBlink(currentTimeMs: Long) {
        // 속도 배율 적용: 빠를수록 간격이 짧아짐
        val adjustedMin = (minIntervalMs / speedMultiplier).toLong().coerceAtLeast(500L)
        val adjustedMax = (maxIntervalMs / speedMultiplier).toLong().coerceAtLeast(adjustedMin + 500L)

        val interval = Random.nextLong(adjustedMin, adjustedMax + 1)
        nextAutoBlinkTimeMs = currentTimeMs + interval

        WatchAiboLogger.d(TAG, "다음 자동 깜빡임 예약: +${interval}ms (범위: ${adjustedMin}~${adjustedMax}ms)")
    }

    /**
     * 속도 배율에 따라 깜빡임 지속시간을 재계산한다.
     * 빠른 성격은 더 빠르게 깜빡인다.
     */
    private fun recalculateBlinkDuration() {
        val baseDuration = Random.nextLong(MIN_BLINK_DURATION_MS, MAX_BLINK_DURATION_MS + 1)
        blinkDurationMs = (baseDuration / speedMultiplier).toLong()
            .coerceIn(MIN_BLINK_DURATION_MS / 2, MAX_BLINK_DURATION_MS * 2)

        WatchAiboLogger.d(TAG, "깜빡임 지속시간 재계산: ${blinkDurationMs}ms (속도: $speedMultiplier)")
    }

    // --- 이징 함수 ---

    /**
     * easeIn: 처음에 느리고 끝에 빠르게 (가속 커브).
     * 눈이 닫히는 동작에 사용 - 자연스러운 가속.
     */
    private fun easeIn(t: Float): Float = t * t

    /**
     * easeOut: 처음에 빠르고 끝에 느리게 (감속 커브).
     * 눈이 열리는 동작에 사용 - 자연스러운 감속.
     */
    private fun easeOut(t: Float): Float = 1f - (1f - t).pow(2)
}

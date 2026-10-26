package com.watchaibo.engine

import androidx.compose.ui.graphics.Color
import com.watchaibo.model.Emotion
import com.watchaibo.model.EyeExpression
import com.watchaibo.model.lerpExpression
import com.watchaibo.util.WatchAiboLogger

/**
 * 로봇 눈의 감정 상태를 관리하는 엔진.
 *
 * Compose에 의존하지 않는 순수 Kotlin 클래스로,
 * 매 프레임마다 update()를 호출하여 현재 보간된 감정 상태를 얻는다.
 *
 * 주요 기능:
 * - 감정 전환 시 부드러운 보간 처리
 * - 자동 복귀 (autoRevertMs가 설정된 감정은 시간이 지나면 NEUTRAL로)
 * - 우선순위 기반 감정 관리: 인터랙션 > 행동 > 기본
 * - 색상 보간 (ARGB 채널별)
 */
class EmotionEngine(
    /** 감정 전환 보간 지속시간 (ms) */
    private var transitionDurationMs: Long = 400L
) {
    companion object {
        private const val TAG = "EmotionEngine"

        /** 최소 전환 지속시간 (ms) */
        private const val MIN_TRANSITION_DURATION_MS = 100L

        /** 최대 전환 지속시간 (ms) */
        private const val MAX_TRANSITION_DURATION_MS = 1000L
    }

    /**
     * 감정 우선순위 레벨.
     * 높은 우선순위의 감정이 낮은 우선순위를 덮어쓴다.
     */
    enum class EmotionPriority {
        /** 기본 감정 (가장 낮음) */
        BASE,
        /** 행동 기반 감정 (센서, 배터리 등) */
        BEHAVIOR,
        /** 인터랙션 감정 (터치, 제스처 등 - 가장 높음) */
        INTERACTION
    }

    /**
     * 감정 엔진의 출력 상태.
     * 매 프레임마다 update()가 반환하는 보간된 감정 상태.
     *
     * @property expression 현재 보간된 눈 형태 파라미터
     * @property glowColor 현재 보간된 글로우 색상
     * @property transitionProgress 전환 진행도 (0=전환 시작, 1=전환 완료)
     */
    data class EmotionState(
        val expression: EyeExpression,
        val glowColor: Color,
        val transitionProgress: Float
    )

    // --- 감정 상태 ---

    /** 현재 활성 감정 (읽기 전용 외부 접근) */
    var currentEmotion: Emotion = Emotion.NEUTRAL
        private set

    /** 이전 감정 (전환 보간용) */
    private var previousEmotion: Emotion = Emotion.NEUTRAL

    /** 현재 감정의 우선순위 */
    private var currentPriority: EmotionPriority = EmotionPriority.BASE

    /** 현재 감정의 트리거 설명 (외부에서 감정 원인 판별용으로 읽기 가능) */
    var currentTrigger: String = "초기화"
        private set

    // --- 전환 상태 ---

    /** 전환 진행 중인지 여부 */
    private var isTransitioning: Boolean = false

    /** 전환 시작 시각 (ms) */
    private var transitionStartTimeMs: Long = 0L

    /** 현재 전환 진행도 (0~1) */
    private var transitionProgress: Float = 1f

    // --- 자동 복귀 ---

    /** 감정이 설정된 시각 (ms) - 자동 복귀 타이머 기준 */
    private var emotionSetTimeMs: Long = 0L

    /** 자동 복귀 진행 중인지 여부 */
    private var autoRevertScheduled: Boolean = false

    // --- 보간된 상태 캐시 ---

    /** 이전 감정의 EyeExpression */
    private var previousExpression: EyeExpression = EyeExpression.NEUTRAL

    /** 목표 감정의 EyeExpression */
    private var targetExpression: EyeExpression = EyeExpression.NEUTRAL

    /** 이전 감정의 글로우 색상 */
    private var previousGlowColor: Color = Emotion.NEUTRAL.glowColor

    /** 목표 감정의 글로우 색상 */
    private var targetGlowColor: Color = Emotion.NEUTRAL.glowColor

    /** 초기화 여부 */
    private var initialized: Boolean = false

    // --- 공개 API ---

    /**
     * 감정을 변경한다.
     * 이전 감정에서 새 감정으로의 부드러운 전환이 시작된다.
     *
     * @param emotion 새 감정
     * @param trigger 감정 변경 트리거 설명 (로깅용)
     * @param priority 감정 우선순위 (기본: INTERACTION)
     */
    fun setEmotion(
        emotion: Emotion,
        trigger: String,
        priority: EmotionPriority = EmotionPriority.INTERACTION,
        persistent: Boolean = false
    ) {
        // 동일한 감정이면 무시 (트리거만 다른 경우도 무시)
        if (emotion == currentEmotion && !isTransitioning) {
            WatchAiboLogger.d(TAG, "동일 감정 설정 무시: ${emotion.name} (트리거: $trigger)")
            return
        }

        // 우선순위 확인: 현재 감정의 우선순위가 더 높으면 무시
        if (priority.ordinal < currentPriority.ordinal) {
            WatchAiboLogger.d(TAG, "낮은 우선순위 감정 무시: ${emotion.name}($priority) < " +
                    "${currentEmotion.name}($currentPriority)")
            return
        }

        // 감정 전환 로깅
        WatchAiboLogger.emotion(
            from = currentEmotion.displayName,
            to = emotion.displayName,
            trigger = trigger
        )

        // 전환 상태 설정
        previousEmotion = currentEmotion
        previousExpression = getCurrentInterpolatedExpression()
        previousGlowColor = getCurrentInterpolatedColor()

        currentEmotion = emotion
        currentPriority = priority
        currentTrigger = trigger

        targetExpression = EyeExpression.fromEmotion(emotion)
        targetGlowColor = emotion.glowColor

        // 감정별 전환 속도 적용
        transitionDurationMs = if (emotion == Emotion.NEUTRAL) {
            previousEmotion.transitionOutMs
        } else {
            emotion.transitionInMs
        }.coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)

        // 전환 시작 (다음 update에서 시간 설정됨)
        isTransitioning = true
        transitionProgress = 0f
        transitionStartTimeMs = -1L // update에서 설정

        // 자동 복귀 스케줄링
        autoRevertScheduled = emotion.shouldAutoRevert && !persistent
        emotionSetTimeMs = -1L // update에서 설정

        WatchAiboLogger.i(TAG, "감정 설정: ${emotion.name} (우선순위: $priority, " +
                "전환: ${transitionDurationMs}ms, " +
                "자동복귀: ${if (emotion.shouldAutoRevert) "${emotion.autoRevertMs}ms" else "없음"})")
    }

    /**
     * 매 프레임마다 호출하여 현재 보간된 감정 상태를 반환한다.
     *
     * @param currentTimeMs 현재 시각 (밀리초)
     * @return 현재 보간된 EmotionState
     */
    fun update(currentTimeMs: Long): EmotionState {
        // 첫 호출 시 초기화
        if (!initialized) {
            initialize(currentTimeMs)
        }

        // 전환 시작 시간 지연 설정 (setEmotion에서 -1로 설정된 경우)
        if (transitionStartTimeMs < 0L) {
            transitionStartTimeMs = currentTimeMs
        }
        if (emotionSetTimeMs < 0L) {
            emotionSetTimeMs = currentTimeMs
        }

        // 전환 보간 업데이트
        if (isTransitioning) {
            updateTransition(currentTimeMs)
        }

        // 자동 복귀 확인
        if (autoRevertScheduled && !isTransitioning) {
            checkAutoRevert(currentTimeMs)
        }

        // 현재 보간된 상태 계산 및 반환
        return calculateCurrentState()
    }

    /**
     * 전환 지속시간을 설정한다.
     *
     * @param durationMs 전환 지속시간 (ms, 100~1000 범위로 클램핑)
     */
    fun setTransitionDuration(durationMs: Long) {
        val clamped = durationMs.coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)
        WatchAiboLogger.i(TAG, "전환 지속시간 변경: ${transitionDurationMs}ms → ${clamped}ms")
        transitionDurationMs = clamped
    }

    /**
     * 즉시 NEUTRAL 감정으로 초기화한다 (전환 없음).
     */
    fun reset() {
        WatchAiboLogger.i(TAG, "감정 엔진 리셋 → NEUTRAL")

        currentEmotion = Emotion.NEUTRAL
        previousEmotion = Emotion.NEUTRAL
        currentPriority = EmotionPriority.BASE
        currentTrigger = "리셋"

        isTransitioning = false
        transitionProgress = 1f
        autoRevertScheduled = false

        previousExpression = EyeExpression.NEUTRAL
        targetExpression = EyeExpression.NEUTRAL
        previousGlowColor = Emotion.NEUTRAL.glowColor
        targetGlowColor = Emotion.NEUTRAL.glowColor
    }

    /**
     * 우선순위 체크 없이 감정을 강제 전환한다.
     * 자동 복귀 등 시스템 내부 메커니즘에서 사용.
     */
    private fun forceRevert(emotion: Emotion, trigger: String) {
        WatchAiboLogger.emotion(
            from = currentEmotion.displayName,
            to = emotion.displayName,
            trigger = trigger
        )

        // 이전 감정의 전환 속도를 먼저 캡처 (currentEmotion 변경 전)
        val outTransitionMs = currentEmotion.transitionOutMs

        previousEmotion = currentEmotion
        previousExpression = getCurrentInterpolatedExpression()
        previousGlowColor = getCurrentInterpolatedColor()

        currentEmotion = emotion
        currentPriority = EmotionPriority.BASE
        currentTrigger = trigger

        targetExpression = EyeExpression.fromEmotion(emotion)
        targetGlowColor = emotion.glowColor

        // 이전 감정에서 나가는 전환 속도 적용
        transitionDurationMs = outTransitionMs
            .coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)

        isTransitioning = true
        transitionProgress = 0f
        transitionStartTimeMs = -1L

        autoRevertScheduled = emotion.shouldAutoRevert
        emotionSetTimeMs = -1L

        WatchAiboLogger.i(TAG, "강제 복귀: ${emotion.name} (전환: ${transitionDurationMs}ms, 우선순위 → BASE)")
    }

    /**
     * 현재 감정이 전환 중인지 반환한다.
     */
    fun isInTransition(): Boolean = isTransitioning

    /**
     * 현재 감정 상태 정보를 반환한다 (디버깅용).
     */
    fun getDebugInfo(): String {
        return "EmotionEngine[emotion=${currentEmotion.name}, " +
                "priority=$currentPriority, " +
                "transitioning=$isTransitioning, " +
                "progress=${"%.2f".format(transitionProgress)}, " +
                "autoRevert=$autoRevertScheduled, " +
                "trigger=$currentTrigger]"
    }

    // --- 내부 로직 ---

    /**
     * 첫 update 호출 시 초기화를 수행한다.
     */
    private fun initialize(currentTimeMs: Long) {
        emotionSetTimeMs = currentTimeMs
        transitionStartTimeMs = currentTimeMs
        initialized = true
        WatchAiboLogger.i(TAG, "초기화 완료 - 전환 지속시간: ${transitionDurationMs}ms")
    }

    /**
     * 전환 보간을 업데이트한다.
     */
    private fun updateTransition(currentTimeMs: Long) {
        val elapsed = currentTimeMs - transitionStartTimeMs
        transitionProgress = (elapsed.toFloat() / transitionDurationMs.toFloat()).coerceIn(0f, 1f)

        if (transitionProgress >= 1f) {
            // 전환 완료
            isTransitioning = false
            transitionProgress = 1f

            // 완료 후 이전 상태를 현재 상태로 동기화
            previousExpression = targetExpression
            previousGlowColor = targetGlowColor

            WatchAiboLogger.d(TAG, "감정 전환 완료: ${currentEmotion.name}")
        }
    }

    /**
     * 자동 복귀 시점을 확인하고 NEUTRAL로 복귀한다.
     */
    private fun checkAutoRevert(currentTimeMs: Long) {
        if (!currentEmotion.shouldAutoRevert) {
            autoRevertScheduled = false
            return
        }

        val elapsed = currentTimeMs - emotionSetTimeMs
        if (elapsed >= currentEmotion.autoRevertMs) {
            WatchAiboLogger.i(TAG, "자동 복귀 실행: ${currentEmotion.name} → NEUTRAL " +
                    "(${elapsed}ms 경과, 설정: ${currentEmotion.autoRevertMs}ms)")

            forceRevert(
                emotion = Emotion.NEUTRAL,
                trigger = "자동 복귀 (${currentEmotion.displayName} → 기본)"
            )
            autoRevertScheduled = false
        }
    }

    /**
     * 현재 보간된 EmotionState를 계산한다.
     */
    private fun calculateCurrentState(): EmotionState {
        val expression: EyeExpression
        val glowColor: Color

        if (isTransitioning) {
            // smoothStep 보간 적용
            val smoothT = smoothStep(transitionProgress)
            expression = lerpExpression(previousExpression, targetExpression, smoothT)
            glowColor = lerpColor(previousGlowColor, targetGlowColor, smoothT)
        } else {
            expression = targetExpression
            glowColor = targetGlowColor
        }

        return EmotionState(
            expression = expression,
            glowColor = glowColor,
            transitionProgress = transitionProgress
        )
    }

    /**
     * 현재 보간 진행도에 따른 EyeExpression을 반환한다.
     * (새 전환 시작 시 이전 상태 캡처용)
     */
    private fun getCurrentInterpolatedExpression(): EyeExpression {
        return if (isTransitioning) {
            val smoothT = smoothStep(transitionProgress)
            lerpExpression(previousExpression, targetExpression, smoothT)
        } else {
            targetExpression
        }
    }

    /**
     * 현재 보간 진행도에 따른 글로우 색상을 반환한다.
     * (새 전환 시작 시 이전 상태 캡처용)
     */
    private fun getCurrentInterpolatedColor(): Color {
        return if (isTransitioning) {
            val smoothT = smoothStep(transitionProgress)
            lerpColor(previousGlowColor, targetGlowColor, smoothT)
        } else {
            targetGlowColor
        }
    }

    // --- 보간 유틸리티 ---

    /**
     * 두 Color 사이를 ARGB 채널별로 선형 보간한다.
     *
     * @param from 시작 색상
     * @param to 목표 색상
     * @param t 보간 계수 (0~1)
     * @return 보간된 색상
     */
    private fun lerpColor(from: Color, to: Color, t: Float): Color {
        val clampedT = t.coerceIn(0f, 1f)
        return Color(
            alpha = lerpFloat(from.alpha, to.alpha, clampedT),
            red = lerpFloat(from.red, to.red, clampedT),
            green = lerpFloat(from.green, to.green, clampedT),
            blue = lerpFloat(from.blue, to.blue, clampedT)
        )
    }

    /**
     * 두 Float 값 사이를 선형 보간한다.
     */
    private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * smoothStep 보간: 시작과 끝에서 감속, 중간에서 가속.
     * 자연스러운 전환 효과를 제공한다.
     */
    private fun smoothStep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
}

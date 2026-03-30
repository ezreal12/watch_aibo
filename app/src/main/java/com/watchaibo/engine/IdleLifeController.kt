package com.watchaibo.engine

import com.watchaibo.model.Emotion
import com.watchaibo.util.WatchAiboLogger
import kotlin.random.Random

/**
 * 로봇 눈에 "살아있는 느낌"을 부여하는 Idle Life 컨트롤러.
 *
 * 외부 자극 없이도 주기적으로 미세 표정 변화, 감정 스파크,
 * 성격 baseEmotion 적용을 수행하여 눈이 한 상태에 고정되는 느낌을 방지한다.
 */
class IdleLifeController {

    companion object {
        private const val TAG = "IdleLife"

        // ── 미세 표정 ──
        private const val MICRO_EXPR_CYCLE_MS = 3000L
        private const val MICRO_OPENNESS_RANGE = 0.04f
        private const val MICRO_HEIGHT_RANGE = 0.015f
        private const val MICRO_EXPR_UPDATE_INTERVAL_MS = 150L  // sin() 계산 주기 (150ms)

        // ── 감정 스파크 ──
        private const val SPARK_MIN_INTERVAL_MS = 8_000L
        private const val SPARK_MAX_INTERVAL_MS = 20_000L
        private const val SPARK_DURATION_MS = 1800L

        // ── 성격 baseEmotion ──
        private const val PERSONALITY_MIN_INTERVAL_MS = 10_000L
        private const val PERSONALITY_MAX_INTERVAL_MS = 20_000L
        private const val PERSONALITY_HOLD_DURATION_MS = 5_000L

        private val SPARK_EMOTIONS = listOf(
            Emotion.CURIOUS,
            Emotion.SURPRISED,
            Emotion.HAPPY,
            Emotion.SAD,
            Emotion.LOVE,
            Emotion.STAR
        )
    }

    // ── 미세 표정 상태 ──
    var microOpennessOffset: Float = 0f
        private set
    var microHeightOffset: Float = 0f
        private set
    private var lastMicroExprUpdateMs: Long = 0L

    // ── 감정 스파크 상태 ──
    private var nextSparkTimeMs: Long = 0L
    var pendingSparkEmotion: Emotion? = null
        private set
    private var isSparkActive: Boolean = false
    private var sparkExpiryMs: Long = 0L

    // ── 성격 baseEmotion 상태 ──
    private var nextPersonalityTimeMs: Long = 0L
    var pendingPersonalityEmotion: Emotion? = null
        private set
    private var isPersonalityActive: Boolean = false
    private var personalityExpiryMs: Long = 0L

    /** 심박수 기반 스파크 간격 배율 (외부에서 설정) */
    var heartRateMultiplier: Float = 1.0f

    var isEnabled: Boolean = true

    private var initialized: Boolean = false

    /**
     * 매 프레임 호출.
     *
     * @param currentTimeMs 현재 시각 (uptimeMillis)
     * @param isCurrentlyInEmotion 현재 NEUTRAL이 아닌 감정이 활성 중인지
     * @param baseEmotion BehaviorController의 현재 성격 baseEmotion
     */
    fun update(
        currentTimeMs: Long,
        isCurrentlyInEmotion: Boolean,
        baseEmotion: Emotion
    ) {
        if (!isEnabled) {
            microOpennessOffset = 0f
            microHeightOffset = 0f
            return
        }

        if (!initialized) {
            initialize(currentTimeMs)
        }

        // 1) 미세 표정 - 항상 동작
        updateMicroExpression(currentTimeMs)

        // 2) 감정 스파크 - NEUTRAL 상태일 때만
        if (!isCurrentlyInEmotion) {
            updateEmotionSpark(currentTimeMs)
        } else if (!isSparkActive) {
            nextSparkTimeMs = currentTimeMs + (randomRange(SPARK_MIN_INTERVAL_MS, SPARK_MAX_INTERVAL_MS) / heartRateMultiplier.coerceAtLeast(0.5f)).toLong()
        }

        // 3) 성격 baseEmotion - NEUTRAL 상태 + 스파크 비활성일 때만
        if (!isCurrentlyInEmotion && !isSparkActive) {
            updatePersonalityEmotion(currentTimeMs, baseEmotion)
        } else if (!isPersonalityActive) {
            nextPersonalityTimeMs = currentTimeMs + randomRange(PERSONALITY_MIN_INTERVAL_MS, PERSONALITY_MAX_INTERVAL_MS)
        }

        // 4) 만료 체크
        checkSparkExpiry(currentTimeMs)
        checkPersonalityExpiry(currentTimeMs)
    }

    fun consumeSparkEmotion(): Emotion? {
        val emotion = pendingSparkEmotion
        pendingSparkEmotion = null
        return emotion
    }

    fun consumePersonalityEmotion(): Emotion? {
        val emotion = pendingPersonalityEmotion
        pendingPersonalityEmotion = null
        return emotion
    }

    // ── 내부 로직 ──

    private fun initialize(currentTimeMs: Long) {
        nextSparkTimeMs = currentTimeMs + randomRange(SPARK_MIN_INTERVAL_MS, SPARK_MAX_INTERVAL_MS)
        nextPersonalityTimeMs = currentTimeMs + randomRange(PERSONALITY_MIN_INTERVAL_MS, PERSONALITY_MAX_INTERVAL_MS)
        initialized = true
        WatchAiboLogger.i(TAG, "초기화 완료")
    }

    private fun updateMicroExpression(currentTimeMs: Long) {
        if (currentTimeMs - lastMicroExprUpdateMs < MICRO_EXPR_UPDATE_INTERVAL_MS) return
        lastMicroExprUpdateMs = currentTimeMs

        val phase = (currentTimeMs % MICRO_EXPR_CYCLE_MS).toFloat() / MICRO_EXPR_CYCLE_MS.toFloat()
        val sineValue = kotlin.math.sin(phase * 2.0 * Math.PI).toFloat()

        microOpennessOffset = sineValue * MICRO_OPENNESS_RANGE
        microHeightOffset = sineValue * MICRO_HEIGHT_RANGE
    }

    private fun updateEmotionSpark(currentTimeMs: Long) {
        if (isSparkActive) return
        if (currentTimeMs < nextSparkTimeMs) return

        val sparkEmotion = SPARK_EMOTIONS[Random.nextInt(SPARK_EMOTIONS.size)]
        pendingSparkEmotion = sparkEmotion
        isSparkActive = true
        sparkExpiryMs = currentTimeMs + SPARK_DURATION_MS

        WatchAiboLogger.anim(TAG, "감정 스파크 발동: ${sparkEmotion.displayName} (${SPARK_DURATION_MS}ms)")
    }

    private fun updatePersonalityEmotion(currentTimeMs: Long, baseEmotion: Emotion) {
        if (isPersonalityActive) return
        if (currentTimeMs < nextPersonalityTimeMs) return
        if (baseEmotion == Emotion.NEUTRAL) return

        pendingPersonalityEmotion = baseEmotion
        isPersonalityActive = true
        personalityExpiryMs = currentTimeMs + PERSONALITY_HOLD_DURATION_MS

        WatchAiboLogger.anim(TAG, "성격 감정 적용: ${baseEmotion.displayName} (${PERSONALITY_HOLD_DURATION_MS}ms)")
    }

    private fun checkSparkExpiry(currentTimeMs: Long) {
        if (!isSparkActive) return
        if (currentTimeMs >= sparkExpiryMs) {
            isSparkActive = false
            nextSparkTimeMs = currentTimeMs + (randomRange(SPARK_MIN_INTERVAL_MS, SPARK_MAX_INTERVAL_MS) / heartRateMultiplier.coerceAtLeast(0.5f)).toLong()
            WatchAiboLogger.d(TAG, "감정 스파크 만료")
        }
    }

    private fun checkPersonalityExpiry(currentTimeMs: Long) {
        if (!isPersonalityActive) return
        if (currentTimeMs >= personalityExpiryMs) {
            isPersonalityActive = false
            nextPersonalityTimeMs = currentTimeMs + (randomRange(PERSONALITY_MIN_INTERVAL_MS, PERSONALITY_MAX_INTERVAL_MS) / heartRateMultiplier.coerceAtLeast(0.5f)).toLong()
            WatchAiboLogger.d(TAG, "성격 감정 만료")
        }
    }

    private fun randomRange(min: Long, max: Long): Long {
        return min + Random.nextLong(max - min + 1)
    }
}

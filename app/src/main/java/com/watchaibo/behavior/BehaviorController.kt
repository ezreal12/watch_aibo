package com.watchaibo.behavior

import com.watchaibo.model.Emotion
import com.watchaibo.util.WatchAiboLogger
import java.util.Calendar
import kotlin.random.Random

/**
 * 로봇 눈의 성격/행동 시스템 컨트롤러.
 *
 * 시간대에 따라 성격 모드가 자동 전환되며,
 * 센서 상태(걷기, 유휴, 손목 올림, 오래 안봄)에 따라
 * 행동 파라미터가 오버라이드된다.
 */

// ──────────────────────────────────────────────
// 성격 모드
// ──────────────────────────────────────────────

/** 시간대 기반 성격 모드 */
enum class PersonalityMode(val displayName: String) {
    /** 06:00~12:00 - 활발하고 호기심 많은 모드 */
    CURIOUS_PUPPY("호기심 강아지"),
    /** 12:00~18:00 - 장난기 많은 모드 */
    PRANKSTER("장난꾸러기"),
    /** 18:00~22:00 - 차분하고 조용한 모드 */
    CALM_CAT("차분한 고양이"),
    /** 22:00~06:00 - 졸리고 느린 모드 */
    SLEEPY("졸림")
}

// ──────────────────────────────────────────────
// 행동 파라미터
// ──────────────────────────────────────────────

/**
 * 성격별 행동 파라미터.
 * 각 파라미터는 애니메이션 컨트롤러들이 참조하는 배율/기본값이다.
 */
data class BehaviorParams(
    /** 깜빡임 속도 배율 (0.5~2.0) */
    val blinkSpeed: Float,
    /** 시선 이동 속도 배율 */
    val gazeSpeed: Float,
    /** 시선 변경 빈도 배율 */
    val gazeFrequency: Float,
    /** idle 시 눈 열림 기본값 (0=닫힘, 1=완전 열림) */
    val idleEyeOpenness: Float,
    /** 터치 반응 강도 배율 */
    val reactionIntensity: Float,
    /** 기본 감정 */
    val baseEmotion: Emotion
)

// ──────────────────────────────────────────────
// BehaviorController
// ──────────────────────────────────────────────

class BehaviorController {

    companion object {
        private const val TAG = "BehaviorCtrl"

        private const val TIME_CHECK_INTERVAL_MS = 60_000L          // 시간대 확인 주기 (60초)
        private const val LONG_ABSENCE_THRESHOLD_MS = 10 * 60 * 1000L // 오래 안봄 판정 (10분)
        private const val WRIST_RAISE_EMOTION_DURATION_MS = 2_000L  // 손목 올림 반가움 유지 (2초)
        private const val IDLE_CALM_THRESHOLD_MS = 5 * 60 * 1000L   // 유휴→차분 전환 기준 (5분)
        private const val IDLE_INTERPOLATION_PER_MINUTE = 0.10f     // 유휴 보간: 1분당 10%

        // 특수 행동: PRANKSTER 윙크 (30~90초 쿨다운, 20% 확률)
        private const val WINK_MIN_COOLDOWN_MS = 30_000L
        private const val WINK_MAX_COOLDOWN_MS = 90_000L
        private const val WINK_PROBABILITY = 0.20f
        // 특수 행동: SLEEPY 하품 (20~60초 쿨다운, 30% 확률)
        private const val YAWN_MIN_COOLDOWN_MS = 20_000L
        private const val YAWN_MAX_COOLDOWN_MS = 60_000L
        private const val YAWN_PROBABILITY = 0.30f
        // 특수 행동: SLEEPY 꾸벅꾸벅 (40~120초 쿨다운, 15% 확률)
        private const val NOD_OFF_MIN_COOLDOWN_MS = 40_000L
        private const val NOD_OFF_MAX_COOLDOWN_MS = 120_000L
        private const val NOD_OFF_PROBABILITY = 0.15f

        /** 성격별 기본 파라미터 */
        private val PERSONALITY_PARAMS = mapOf(
            PersonalityMode.CURIOUS_PUPPY to BehaviorParams(
                blinkSpeed = 1.3f,
                gazeSpeed = 1.2f,
                gazeFrequency = 1.5f,
                idleEyeOpenness = 1.0f,
                reactionIntensity = 1.3f,
                baseEmotion = Emotion.CURIOUS
            ),
            PersonalityMode.PRANKSTER to BehaviorParams(
                blinkSpeed = 1.0f,
                gazeSpeed = 1.5f,
                gazeFrequency = 1.0f,
                idleEyeOpenness = 0.9f,
                reactionIntensity = 1.5f,
                baseEmotion = Emotion.HAPPY
            ),
            PersonalityMode.CALM_CAT to BehaviorParams(
                blinkSpeed = 0.6f,
                gazeSpeed = 0.5f,
                gazeFrequency = 0.4f,
                idleEyeOpenness = 0.7f,
                reactionIntensity = 0.7f,
                baseEmotion = Emotion.NEUTRAL
            ),
            PersonalityMode.SLEEPY to BehaviorParams(
                blinkSpeed = 0.3f,
                gazeSpeed = 0.3f,
                gazeFrequency = 0.2f,
                idleEyeOpenness = 0.3f,
                reactionIntensity = 0.4f,
                baseEmotion = Emotion.SLEEPY
            )
        )

        /** 걷기 오버라이드 파라미터 */
        private val WALKING_OVERRIDE = BehaviorParams(
            blinkSpeed = 1.5f,
            gazeSpeed = 1.5f,
            gazeFrequency = 1.0f,
            idleEyeOpenness = 1.0f,
            reactionIntensity = 1.3f,
            baseEmotion = Emotion.HAPPY
        )
    }

    // ──────────────────────────────────────────
    // 공개 상태
    // ──────────────────────────────────────────

    /** 현재 성격 모드 (시간 기반) */
    var currentMode: PersonalityMode = getPersonalityForTime(getCurrentHour())
        private set

    /** 현재 적용 중인 행동 파라미터 (오버라이드 반영) */
    var currentParams: BehaviorParams = getBaseParams(currentMode)
        private set

    /** 현재 오버라이드된 감정 (손목 올림, 오래 안봄 등) */
    var overrideEmotion: Emotion? = null
        private set

    // 내부 상태
    private var lastTimeCheckMs: Long = 0L
    private var isWalking: Boolean = false
    private var idleStartMs: Long = 0L                          // 유휴 시작 시각 (0=유휴 아님)
    private var lastSeenMs: Long = System.currentTimeMillis()   // 마지막 손목 올림 시각
    private var isLongAbsence: Boolean = false                  // 오래 안봄 상태
    private var wristRaiseEmotionExpiryMs: Long = 0L            // 손목 올림 감정 만료 시각
    private var absenceReactionPhase: Int = 0                   // 삐짐 시퀀스 단계 (0=없음, 1=SAD, 2=SURPRISED, 3=HAPPY)
    private var absenceReactionNextPhaseMs: Long = 0L           // 삐짐 시퀀스 다음 단계 전환 시각
    private var nextWinkCheckMs: Long = 0L                      // 다음 윙크 가능 시각
    private var nextYawnCheckMs: Long = 0L                      // 다음 하품 가능 시각
    private var nextNodOffCheckMs: Long = 0L                    // 다음 꾸벅꾸벅 가능 시각
    private var idleInterpolation: Float = 0f                   // 유휴 보간 비율 (0=원래, 1=CALM_CAT)

    init {
        WatchAiboLogger.i(TAG, "초기화 완료 - 성격: ${currentMode.displayName}")
        resetSpecialBehaviorTimers(System.currentTimeMillis())
    }

    /**
     * 매 프레임 호출. 시간대 확인, 센서 오버라이드, 특수 행동 타이머 등을 갱신한다.
     * @param currentTimeMs 현재 시스템 시각 (밀리초)
     */
    fun update(currentTimeMs: Long) {
        // 1) 시간대 기반 성격 확인 (60초 주기)
        checkTimeBasedPersonality(currentTimeMs)

        // 2) 오래 안봄 판정
        checkLongAbsence(currentTimeMs)

        // 3) 삐짐 → 기쁨 시퀀스 진행
        updateAbsenceReactionSequence(currentTimeMs)

        // 4) 손목 올림 감정 만료 처리
        updateWristRaiseEmotion(currentTimeMs)

        // 5) 유휴 보간 업데이트
        updateIdleInterpolation(currentTimeMs)

        // 6) 최종 파라미터 계산
        computeCurrentParams()
    }

    /**
     * 시간(hour)에 따른 성격 모드를 반환한다.
     * - 06:00~11:59 → CURIOUS_PUPPY
     * - 12:00~17:59 → PRANKSTER
     * - 18:00~21:59 → CALM_CAT
     * - 22:00~05:59 → SLEEPY
     */
    fun getPersonalityForTime(hour: Int): PersonalityMode {
        return when (hour) {
            in 6..11 -> PersonalityMode.CURIOUS_PUPPY
            in 12..17 -> PersonalityMode.PRANKSTER
            in 18..21 -> PersonalityMode.CALM_CAT
            else -> PersonalityMode.SLEEPY // 22~23, 0~5
        }
    }

    // ── 센서 이벤트 핸들러 ──

    /**
     * 걷기 상태 변경 이벤트.
     * isWalking=true이면 성격 무관하게 활발 파라미터로 오버라이드한다.
     */
    fun onWalking(isWalking: Boolean) {
        if (this.isWalking != isWalking) {
            this.isWalking = isWalking
            WatchAiboLogger.sensor("Walking", "걷기 상태 변경: $isWalking")
            if (isWalking) {
                // 걷기 시작 → 유휴 상태 리셋
                idleStartMs = 0L
                idleInterpolation = 0f
                WatchAiboLogger.d(TAG, "걷기 오버라이드 활성화")
            } else {
                WatchAiboLogger.d(TAG, "걷기 오버라이드 해제")
            }
        }
    }

    /**
     * 유휴(가만히 있음) 상태 알림.
     * 5분 이상 유휴 시 점진적으로 CALM_CAT 파라미터에 가까워진다.
     * @param idleDurationMs 유휴 지속 시간 (밀리초)
     */
    fun onIdle(idleDurationMs: Long) {
        if (idleStartMs == 0L && idleDurationMs > 0) {
            idleStartMs = System.currentTimeMillis() - idleDurationMs
            WatchAiboLogger.sensor("Idle", "유휴 시작 감지: ${idleDurationMs}ms")
        }
    }

    /**
     * 손목 올림 이벤트.
     * 반가움(HAPPY) 감정을 트리거하며 2초간 유지된다.
     * 오래 안봤을 경우 삐짐 → 기쁨 시퀀스를 시작한다.
     */
    fun onWristRaise() {
        val now = System.currentTimeMillis()
        WatchAiboLogger.sensor("WristRaise", "손목 올림 감지")

        if (isLongAbsence) {
            // 오래 안봄 상태에서 손목 올림 → 삐짐 시퀀스 시작
            startAbsenceReactionSequence(now)
            isLongAbsence = false
        } else {
            // 일반 상황 → 반가움
            overrideEmotion = Emotion.HAPPY
            wristRaiseEmotionExpiryMs = now + WRIST_RAISE_EMOTION_DURATION_MS
            WatchAiboLogger.emotion(
                currentParams.baseEmotion.displayName,
                Emotion.HAPPY.displayName,
                "손목 올림"
            )
        }

        // 마지막 본 시각 갱신
        lastSeenMs = now
    }

    /**
     * 오래 안봄 이벤트 (외부에서 명시적으로 호출 가능).
     * 10분 이상 손목을 올리지 않으면 자동으로도 감지된다.
     */
    fun onLongAbsence() {
        if (!isLongAbsence) {
            isLongAbsence = true
            overrideEmotion = Emotion.SAD
            WatchAiboLogger.emotion(
                currentParams.baseEmotion.displayName,
                Emotion.SAD.displayName,
                "오래 안봄 (10분+)"
            )
            WatchAiboLogger.d(TAG, "삐짐 상태 진입 - 손목 올림 시 시퀀스 시작 예정")
        }
    }

    // ── 특수 행동 판정 ──

    /**
     * PRANKSTER 모드에서 윙크를 해야 하는지 판정.
     * 30~90초 쿨다운 후 20% 확률로 true 반환.
     */
    fun shouldWink(): Boolean {
        if (currentMode != PersonalityMode.PRANKSTER) return false
        val now = System.currentTimeMillis()
        if (now < nextWinkCheckMs) return false

        val result = Random.nextFloat() < WINK_PROBABILITY
        nextWinkCheckMs = now + randomCooldown(WINK_MIN_COOLDOWN_MS, WINK_MAX_COOLDOWN_MS)

        if (result) {
            WatchAiboLogger.anim("SpecialBehavior", "윙크 발동! (PRANKSTER)")
        }
        return result
    }

    /**
     * SLEEPY 모드에서 하품을 해야 하는지 판정.
     * 20~60초 쿨다운 후 30% 확률로 true 반환.
     */
    fun shouldYawn(): Boolean {
        if (currentMode != PersonalityMode.SLEEPY) return false
        val now = System.currentTimeMillis()
        if (now < nextYawnCheckMs) return false

        val result = Random.nextFloat() < YAWN_PROBABILITY
        nextYawnCheckMs = now + randomCooldown(YAWN_MIN_COOLDOWN_MS, YAWN_MAX_COOLDOWN_MS)

        if (result) {
            WatchAiboLogger.anim("SpecialBehavior", "하품 발동! (SLEEPY)")
        }
        return result
    }

    /**
     * SLEEPY 모드에서 꾸벅꾸벅 조는지 판정.
     * 40~120초 쿨다운 후 15% 확률로 true 반환.
     */
    fun shouldNodOff(): Boolean {
        if (currentMode != PersonalityMode.SLEEPY) return false
        val now = System.currentTimeMillis()
        if (now < nextNodOffCheckMs) return false

        val result = Random.nextFloat() < NOD_OFF_PROBABILITY
        nextNodOffCheckMs = now + randomCooldown(NOD_OFF_MIN_COOLDOWN_MS, NOD_OFF_MAX_COOLDOWN_MS)

        if (result) {
            WatchAiboLogger.anim("SpecialBehavior", "꾸벅꾸벅 발동! (SLEEPY)")
        }
        return result
    }

    /**
     * 오래 안봤을 때의 삐짐 → 기쁨 감정 시퀀스를 반환한다.
     * 현재 시퀀스 단계에 따라 SAD → SURPRISED → HAPPY를 순서대로 반환.
     */
    fun getAbsenceReaction(): Emotion {
        return when (absenceReactionPhase) {
            1 -> Emotion.SAD
            2 -> Emotion.SURPRISED
            3 -> Emotion.HAPPY
            else -> currentParams.baseEmotion
        }
    }

    /**
     * 60초 주기로 현재 시간을 확인하고 성격 모드를 갱신한다.
     */
    private fun checkTimeBasedPersonality(currentTimeMs: Long) {
        if (currentTimeMs - lastTimeCheckMs < TIME_CHECK_INTERVAL_MS) return
        lastTimeCheckMs = currentTimeMs

        val hour = getCurrentHour()
        val newMode = getPersonalityForTime(hour)

        if (newMode != currentMode) {
            val previousMode = currentMode
            currentMode = newMode
            WatchAiboLogger.personality(
                previousMode.displayName,
                newMode.displayName,
                "시간대 변경 (${hour}시)"
            )
            // 성격 전환 시 특수 행동 타이머 리셋
            resetSpecialBehaviorTimers(currentTimeMs)
            // 유휴 보간 리셋
            idleInterpolation = 0f
        }
    }

    /** 현재 시각의 hour(0~23)를 반환 */
    private fun getCurrentHour(): Int {
        return Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }

    /**
     * 마지막 손목 올림 이후 10분 이상 경과했는지 확인.
     */
    private fun checkLongAbsence(currentTimeMs: Long) {
        if (isLongAbsence) return // 이미 삐짐 상태
        if (absenceReactionPhase > 0) return // 시퀀스 진행 중

        val elapsed = currentTimeMs - lastSeenMs
        if (elapsed >= LONG_ABSENCE_THRESHOLD_MS) {
            onLongAbsence()
        }
    }

    /**
     * 삐짐 → 놀람 → 기쁨 시퀀스를 시작한다.
     * 손목 올림 시 호출된다.
     */
    private fun startAbsenceReactionSequence(now: Long) {
        absenceReactionPhase = 1 // SAD 시작
        overrideEmotion = Emotion.SAD
        absenceReactionNextPhaseMs = now + 1_000L // 1초 후 SURPRISED로

        WatchAiboLogger.d(TAG, "삐짐 시퀀스 시작: SAD → SURPRISED → HAPPY")
        WatchAiboLogger.emotion(
            currentParams.baseEmotion.displayName,
            Emotion.SAD.displayName,
            "삐짐 시퀀스 Phase 1"
        )
    }

    /**
     * 삐짐 시퀀스의 다음 단계를 진행한다.
     */
    private fun updateAbsenceReactionSequence(currentTimeMs: Long) {
        if (absenceReactionPhase == 0) return
        if (currentTimeMs < absenceReactionNextPhaseMs) return

        when (absenceReactionPhase) {
            1 -> {
                // SAD → SURPRISED
                absenceReactionPhase = 2
                overrideEmotion = Emotion.SURPRISED
                absenceReactionNextPhaseMs = currentTimeMs + 1_500L // 1.5초 후 HAPPY로
                WatchAiboLogger.emotion(
                    Emotion.SAD.displayName,
                    Emotion.SURPRISED.displayName,
                    "삐짐 시퀀스 Phase 2"
                )
            }
            2 -> {
                // SURPRISED → HAPPY
                absenceReactionPhase = 3
                overrideEmotion = Emotion.HAPPY
                absenceReactionNextPhaseMs = currentTimeMs + 2_000L // 2초 후 종료
                WatchAiboLogger.emotion(
                    Emotion.SURPRISED.displayName,
                    Emotion.HAPPY.displayName,
                    "삐짐 시퀀스 Phase 3"
                )
            }
            3 -> {
                // HAPPY → 종료 (기본 감정으로 복귀)
                absenceReactionPhase = 0
                overrideEmotion = null
                WatchAiboLogger.d(TAG, "삐짐 시퀀스 종료 - 기본 감정 복귀")
            }
        }
    }

    /**
     * 손목 올림으로 트리거된 HAPPY 감정의 2초 만료를 처리한다.
     */
    private fun updateWristRaiseEmotion(currentTimeMs: Long) {
        // 삐짐 시퀀스 진행 중이면 손목 올림 만료 처리 무시
        if (absenceReactionPhase > 0) return
        if (wristRaiseEmotionExpiryMs == 0L) return

        if (currentTimeMs >= wristRaiseEmotionExpiryMs) {
            overrideEmotion = null
            wristRaiseEmotionExpiryMs = 0L
            WatchAiboLogger.d(TAG, "손목 올림 반가움 만료 - 기본 감정 복귀")
        }
    }

    /**
     * 5분+ 유휴 시 CALM_CAT 파라미터 방향으로 점진 보간한다.
     * 1분당 10%씩 CALM_CAT에 가까워진다.
     */
    private fun updateIdleInterpolation(currentTimeMs: Long) {
        // 걷는 중이면 보간 리셋
        if (isWalking) {
            idleInterpolation = 0f
            return
        }
        // 이미 CALM_CAT이면 보간 불필요
        if (currentMode == PersonalityMode.CALM_CAT) {
            idleInterpolation = 0f
            return
        }

        if (idleStartMs == 0L) return

        val idleDuration = currentTimeMs - idleStartMs
        if (idleDuration < IDLE_CALM_THRESHOLD_MS) {
            idleInterpolation = 0f
            return
        }

        // 5분 이후 경과 시간에 비례하여 보간 (1분당 10%)
        val minutesPastThreshold =
            (idleDuration - IDLE_CALM_THRESHOLD_MS).toFloat() / 60_000f
        idleInterpolation =
            (minutesPastThreshold * IDLE_INTERPOLATION_PER_MINUTE).coerceIn(0f, 1f)
    }

    /**
     * 센서 오버라이드(걷기, 유휴 보간)를 반영한 최종 파라미터를 계산한다.
     */
    private fun computeCurrentParams() {
        // 1) 기본 성격 파라미터
        var params = getBaseParams(currentMode)

        // 2) 유휴 보간 적용 (CALM_CAT 방향)
        if (idleInterpolation > 0f && !isWalking) {
            val calmParams = getBaseParams(PersonalityMode.CALM_CAT)
            params = lerpParams(params, calmParams, idleInterpolation)
        }

        // 3) 걷기 오버라이드 적용 (최우선)
        if (isWalking) {
            params = params.copy(
                blinkSpeed = WALKING_OVERRIDE.blinkSpeed,
                gazeSpeed = WALKING_OVERRIDE.gazeSpeed,
                reactionIntensity = WALKING_OVERRIDE.reactionIntensity
            )
        }

        // 4) 감정 오버라이드 적용
        if (overrideEmotion != null) {
            params = params.copy(baseEmotion = overrideEmotion!!)
        }

        currentParams = params
    }

    /** 성격 모드의 기본 파라미터를 반환 */
    private fun getBaseParams(mode: PersonalityMode): BehaviorParams {
        return PERSONALITY_PARAMS[mode]
            ?: error("성격 모드에 대한 파라미터가 정의되지 않음: $mode")
    }

    /** 두 BehaviorParams를 선형 보간 */
    private fun lerpParams(
        from: BehaviorParams,
        to: BehaviorParams,
        t: Float
    ): BehaviorParams {
        return BehaviorParams(
            blinkSpeed = lerp(from.blinkSpeed, to.blinkSpeed, t),
            gazeSpeed = lerp(from.gazeSpeed, to.gazeSpeed, t),
            gazeFrequency = lerp(from.gazeFrequency, to.gazeFrequency, t),
            idleEyeOpenness = lerp(from.idleEyeOpenness, to.idleEyeOpenness, t),
            reactionIntensity = lerp(from.reactionIntensity, to.reactionIntensity, t),
            baseEmotion = if (t >= 0.5f) to.baseEmotion else from.baseEmotion
        )
    }

    /** 선형 보간 */
    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /** min~max 범위의 랜덤 쿨다운(밀리초)을 반환 */
    private fun randomCooldown(minMs: Long, maxMs: Long): Long {
        return minMs + Random.nextLong(maxMs - minMs + 1)
    }

    /** 특수 행동 타이머를 현재 시각 기준으로 리셋 */
    private fun resetSpecialBehaviorTimers(currentTimeMs: Long) {
        nextWinkCheckMs = currentTimeMs + randomCooldown(
            WINK_MIN_COOLDOWN_MS, WINK_MAX_COOLDOWN_MS
        )
        nextYawnCheckMs = currentTimeMs + randomCooldown(
            YAWN_MIN_COOLDOWN_MS, YAWN_MAX_COOLDOWN_MS
        )
        nextNodOffCheckMs = currentTimeMs + randomCooldown(
            NOD_OFF_MIN_COOLDOWN_MS, NOD_OFF_MAX_COOLDOWN_MS
        )
        WatchAiboLogger.d(TAG, "특수 행동 타이머 리셋")
    }
}

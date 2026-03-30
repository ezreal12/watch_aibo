package com.watchaibo.behavior

import android.os.SystemClock
import com.watchaibo.model.Emotion
import com.watchaibo.util.WatchAiboLogger
import kotlin.random.Random

/**
 * 로봇 눈의 행동 시스템 컨트롤러.
 *
 * 고정 중립 기본 파라미터(NEUTRAL_BASE)를 사용하며,
 * 심박수 배율과 센서 상태(걷기, 손목 올림, 오래 안봄)에 따라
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

        private const val LONG_ABSENCE_THRESHOLD_MS = 10 * 60 * 1000L // 오래 안봄 판정 (10분)
        private const val WRIST_RAISE_EMOTION_DURATION_MS = 2_000L  // 손목 올림 반가움 유지 (2초)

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

        /** 고정 중립 기본 파라미터 (시간대 무관) */
        private val NEUTRAL_BASE = BehaviorParams(
            blinkSpeed = 1.0f,
            gazeSpeed = 1.0f,
            gazeFrequency = 1.0f,
            idleEyeOpenness = 0.85f,
            reactionIntensity = 1.0f,
            baseEmotion = Emotion.NEUTRAL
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

    /** 현재 성격 모드 (고정) */
    var currentMode: PersonalityMode = PersonalityMode.CALM_CAT  // 고정 성격
        private set

    /** 현재 적용 중인 행동 파라미터 (오버라이드 반영) */
    var currentParams: BehaviorParams = NEUTRAL_BASE
        private set

    /** 현재 오버라이드된 감정 (손목 올림, 오래 안봄 등) */
    var overrideEmotion: Emotion? = null
        private set(value) {
            if (field != value) { field = value; isDirty = true }
        }

    /** 심박수 기반 행동 배율 (0.5~2.0) */
    private var heartRateMultiplier: Float = 1.0f
        set(value) {
            if (field != value) { field = value; isDirty = true }
        }

    /** 현재 심박수 (BPM) */
    private var currentHeartRate: Float = 0f

    // 내부 상태
    private var isWalking: Boolean = false
        set(value) {
            if (field != value) { field = value; isDirty = true }
        }

    /** computeCurrentParams() 재계산 필요 여부 (입력 변경 시 true) */
    private var isDirty: Boolean = true
    private var idleStartMs: Long = 0L                          // 유휴 시작 시각 (0=유휴 아님)
    private var lastSeenMs: Long = SystemClock.uptimeMillis()   // 마지막 손목 올림 시각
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
        resetSpecialBehaviorTimers(SystemClock.uptimeMillis())
    }

    /**
     * 매 프레임 호출. 시간대 확인, 센서 오버라이드, 특수 행동 타이머 등을 갱신한다.
     * @param currentTimeMs 현재 시스템 시각 (밀리초)
     */
    fun update(currentTimeMs: Long) {
        // 1) 오래 안봄 판정
        checkLongAbsence(currentTimeMs)

        // 2) 삐짐 → 기쁨 시퀀스 진행
        updateAbsenceReactionSequence(currentTimeMs)

        // 3) 손목 올림 감정 만료 처리
        updateWristRaiseEmotion(currentTimeMs)

        // 4) 유휴 보간 업데이트
        updateIdleInterpolation(currentTimeMs)

        // 5) 최종 파라미터 계산
        computeCurrentParams()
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
            idleStartMs = SystemClock.uptimeMillis() - idleDurationMs
            WatchAiboLogger.sensor("Idle", "유휴 시작 감지: ${idleDurationMs}ms")
        }
    }

    /**
     * 손목 올림 이벤트.
     * 반가움(HAPPY) 감정을 트리거하며 2초간 유지된다.
     * 오래 안봤을 경우 삐짐 → 기쁨 시퀀스를 시작한다.
     */
    fun onWristRaise() {
        val now = SystemClock.uptimeMillis()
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

    /**
     * 심박수 변경 이벤트.
     * 심박수에 따라 행동 파라미터 배율을 조절한다.
     */
    fun onHeartRateChanged(bpm: Float) {
        currentHeartRate = bpm
        heartRateMultiplier = when {
            bpm <= 0f -> 1.0f    // 센서 없음/무효
            bpm <= 60f -> 0.5f   // 안정
            bpm <= 80f -> 1.0f   // 보통
            bpm <= 110f -> 1.5f  // 활동
            else -> 2.0f         // 운동
        }
        WatchAiboLogger.sensor("HeartRate", "HR=${bpm.toInt()} bpm → 배율=${heartRateMultiplier}")
    }

    // ── 특수 행동 판정 ──

    /**
     * PRANKSTER 모드에서 윙크를 해야 하는지 판정.
     * 30~90초 쿨다운 후 20% 확률로 true 반환.
     */
    fun shouldWink(): Boolean {
        if (currentMode != PersonalityMode.PRANKSTER) return false
        val now = SystemClock.uptimeMillis()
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
        val now = SystemClock.uptimeMillis()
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
        val now = SystemClock.uptimeMillis()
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
     * 유휴 보간 업데이트.
     * 고정 중립 파라미터 사용 중 → 유휴 보간 불필요.
     */
    private fun updateIdleInterpolation(currentTimeMs: Long) {
        // 고정 중립 파라미터 사용 중 → 유휴 보간 불필요
        idleInterpolation = 0f
    }

    /**
     * 센서 오버라이드(걷기, 유휴 보간)를 반영한 최종 파라미터를 계산한다.
     * dirty flag가 false이면 입력이 변하지 않았으므로 재계산을 스킵한다.
     */
    private fun computeCurrentParams() {
        if (!isDirty) return
        // 1) 고정 중립 기본 파라미터
        var params = NEUTRAL_BASE

        // 2) 걷기 오버라이드 적용
        if (isWalking) {
            params = params.copy(
                blinkSpeed = WALKING_OVERRIDE.blinkSpeed,
                gazeSpeed = WALKING_OVERRIDE.gazeSpeed,
                reactionIntensity = WALKING_OVERRIDE.reactionIntensity
            )
        }

        // 3) 감정 오버라이드 적용
        if (overrideEmotion != null) {
            params = params.copy(baseEmotion = overrideEmotion!!)
        }

        // 4) 심박수 배율 적용
        if (heartRateMultiplier != 1.0f) {
            params = params.copy(
                blinkSpeed = params.blinkSpeed * heartRateMultiplier,
                gazeSpeed = params.gazeSpeed * heartRateMultiplier,
                gazeFrequency = params.gazeFrequency * heartRateMultiplier,
                reactionIntensity = params.reactionIntensity * heartRateMultiplier
            )
        }

        currentParams = params
        isDirty = false
    }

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

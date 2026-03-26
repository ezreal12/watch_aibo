# 감정 자동복귀 버그 수정 + Idle Life 시스템 구현 플랜

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 감정이 한 상태에 고정되는 버그를 수정하고, Idle Life 시스템으로 눈에 생동감을 부여한다.

**Architecture:** EmotionEngine의 우선순위 시스템을 수정하여 auto-revert가 항상 동작하게 하고, IdleLifeController를 새로 생성하여 미세 표정 변화/감정 스파크/성격 baseEmotion 적용을 담당한다. 감정 Decay는 즉시 NEUTRAL이 아닌 성격 baseEmotion을 경유하는 2단계 복귀로 구현한다.

**Tech Stack:** Kotlin, Jetpack Compose for Wear OS

---

## Phase 1: EmotionEngine 버그 수정 (병렬 가능)

### Task 1: EmotionEngine 자동복귀 우선순위 수정

**Files:**
- Modify: `app/src/main/java/com/watchaibo/engine/EmotionEngine.kt`

**근본 원인:**
1. `checkAutoRevert()`가 `priority = BASE`로 `setEmotion()` 호출
2. `setEmotion()`에서 `BASE < INTERACTION`이므로 차단
3. `isAutoRevertExpired()`가 항상 `false` 반환하여 우회 불가

**변경 내용:**

#### 1-1. `isAutoRevertExpired()` 실제 구현 (라인 365-369)

```kotlin
// 변경 전:
private fun isAutoRevertExpired(): Boolean {
    if (!currentEmotion.shouldAutoRevert || emotionSetTimeMs < 0L) return false
    return false
}

// 변경 후:
private fun isAutoRevertExpired(): Boolean {
    if (!currentEmotion.shouldAutoRevert || emotionSetTimeMs < 0L) return false
    val elapsed = System.currentTimeMillis() - emotionSetTimeMs
    // emotionSetTimeMs는 uptimeMillis 기반이므로 현재 시간도 동일 기준 사용
    // 실제로는 update()에서 currentTimeMs를 마지막으로 저장해야 함
    return false // 아래 1-2에서 근본적으로 해결
}
```

#### 1-2. `checkAutoRevert()`에서 우선순위 우회 (라인 291-309)

auto-revert는 시스템 내부 메커니즘이므로, 우선순위 체크를 우회하는 전용 메서드 사용:

```kotlin
// 변경 전:
private fun checkAutoRevert(currentTimeMs: Long) {
    if (!currentEmotion.shouldAutoRevert) {
        autoRevertScheduled = false
        return
    }
    val elapsed = currentTimeMs - emotionSetTimeMs
    if (elapsed >= currentEmotion.autoRevertMs) {
        WatchAiboLogger.i(TAG, "자동 복귀 실행: ${currentEmotion.name} → NEUTRAL " +
                "(${elapsed}ms 경과, 설정: ${currentEmotion.autoRevertMs}ms)")
        setEmotion(
            emotion = Emotion.NEUTRAL,
            trigger = "자동 복귀 (${currentEmotion.displayName} → 기본)",
            priority = EmotionPriority.BASE
        )
        autoRevertScheduled = false
    }
}

// 변경 후:
private fun checkAutoRevert(currentTimeMs: Long) {
    if (!currentEmotion.shouldAutoRevert) {
        autoRevertScheduled = false
        return
    }
    val elapsed = currentTimeMs - emotionSetTimeMs
    if (elapsed >= currentEmotion.autoRevertMs) {
        WatchAiboLogger.i(TAG, "자동 복귀 실행: ${currentEmotion.name} → NEUTRAL " +
                "(${elapsed}ms 경과, 설정: ${currentEmotion.autoRevertMs}ms)")
        // 자동 복귀는 우선순위 무관하게 강제 실행
        forceRevert(
            emotion = Emotion.NEUTRAL,
            trigger = "자동 복귀 (${currentEmotion.displayName} → 기본)"
        )
        autoRevertScheduled = false
    }
}
```

#### 1-3. `forceRevert()` 메서드 추가

우선순위 체크를 우회하는 강제 복귀 메서드:

```kotlin
/**
 * 우선순위 체크 없이 감정을 강제 전환한다.
 * 자동 복귀, 시스템 강제 전환 등에 사용.
 */
private fun forceRevert(emotion: Emotion, trigger: String) {
    WatchAiboLogger.emotion(
        from = currentEmotion.displayName,
        to = emotion.displayName,
        trigger = trigger
    )

    previousEmotion = currentEmotion
    previousExpression = getCurrentInterpolatedExpression()
    previousGlowColor = getCurrentInterpolatedColor()

    currentEmotion = emotion
    currentPriority = EmotionPriority.BASE  // 복귀 후 BASE로 리셋
    currentTrigger = trigger

    targetExpression = EyeExpression.fromEmotion(emotion)
    targetGlowColor = emotion.glowColor

    isTransitioning = true
    transitionProgress = 0f
    transitionStartTimeMs = -1L

    autoRevertScheduled = emotion.shouldAutoRevert
    emotionSetTimeMs = -1L

    WatchAiboLogger.i(TAG, "강제 복귀: ${emotion.name} (우선순위 → BASE)")
}
```

#### 1-4. `isAutoRevertExpired()` 제거

더 이상 필요 없으므로 `setEmotion()`의 우선순위 체크에서 호출 제거:

```kotlin
// 변경 전 (라인 134-139):
if (priority.ordinal < currentPriority.ordinal && !isAutoRevertExpired()) {
    WatchAiboLogger.d(TAG, "낮은 우선순위 감정 무시: ${emotion.name}($priority) < " +
            "${currentEmotion.name}($currentPriority)")
    return
}

// 변경 후:
if (priority.ordinal < currentPriority.ordinal) {
    WatchAiboLogger.d(TAG, "낮은 우선순위 감정 무시: ${emotion.name}($priority) < " +
            "${currentEmotion.name}($currentPriority)")
    return
}
```

`isAutoRevertExpired()` 메서드 자체를 삭제.

**Commit:** `fix: auto-revert bypasses priority check via forceRevert()`

---

### Task 2: SURPRISED→HAPPY 전환 우선순위 수정

**Files:**
- Modify: `app/src/main/java/com/watchaibo/ui/RobotEyeScreen.kt`

**근본 원인:** 라인 274에서 SURPRISED→HAPPY 전환이 기본 `INTERACTION` 우선순위를 사용하여, 이후 auto-revert(BASE)가 차단됨.

**변경 내용 (라인 269-280):**

```kotlin
// 변경 전:
LaunchedEffect(emotionEngine.currentEmotion) {
    if (emotionEngine.currentEmotion == Emotion.SURPRISED) {
        delay(SURPRISED_TO_HAPPY_DELAY_MS)
        if (emotionEngine.currentEmotion == Emotion.SURPRISED) {
            emotionEngine.setEmotion(
                emotion = Emotion.HAPPY,
                trigger = "놀람 → 기쁨 자동 전환"
            )
        }
    }
}

// 변경 후:
LaunchedEffect(emotionEngine.currentEmotion) {
    if (emotionEngine.currentEmotion == Emotion.SURPRISED) {
        delay(SURPRISED_TO_HAPPY_DELAY_MS)
        if (emotionEngine.currentEmotion == Emotion.SURPRISED) {
            emotionEngine.setEmotion(
                emotion = Emotion.HAPPY,
                trigger = "놀람 → 기쁨 자동 전환",
                priority = EmotionEngine.EmotionPriority.BEHAVIOR
            )
        }
    }
}
```

BEHAVIOR 우선순위로 변경하면, auto-revert의 forceRevert가 이를 무시하고 복귀 가능.

**Commit:** `fix: SURPRISED→HAPPY uses BEHAVIOR priority instead of INTERACTION`

---

## Phase 2: Idle Life 시스템 (Phase 1 완료 후, 병렬 가능)

### Task 3: IdleLifeController.kt 생성

**Files:**
- Create: `app/src/main/java/com/watchaibo/engine/IdleLifeController.kt`

**설계:**

```kotlin
package com.watchaibo.engine

import com.watchaibo.behavior.BehaviorController
import com.watchaibo.model.Emotion
import com.watchaibo.util.WatchAiboLogger
import kotlin.random.Random

/**
 * 로봇 눈에 "살아있는 느낌"을 부여하는 Idle Life 컨트롤러.
 *
 * 외부 자극(터치, 센서) 없이도 주기적으로 미세 표정 변화,
 * 감정 스파크, 성격 baseEmotion 적용 등을 수행한다.
 *
 * 주요 기능:
 * - 미세 표정(Micro-Expression): eyeOpenness/eyeHeight ±5% 진동 ("숨 쉬는 느낌")
 * - 감정 스파크(Emotion Spark): 20~45초마다 짧은 감정 플래시
 * - 성격 baseEmotion 적용: 10~20초마다 성격의 기본 감정으로 부드럽게 전환
 */
class IdleLifeController {

    companion object {
        private const val TAG = "IdleLife"

        // ── 미세 표정 ──
        /** 미세 표정 진동 주기 (ms) - 부드러운 사인파 */
        private const val MICRO_EXPR_CYCLE_MS = 3000L
        /** eyeOpenness 진동 범위 (±) */
        private const val MICRO_OPENNESS_RANGE = 0.04f
        /** eyeHeight 진동 범위 (±) */
        private const val MICRO_HEIGHT_RANGE = 0.015f

        // ── 감정 스파크 ──
        /** 감정 스파크 최소 간격 (ms) */
        private const val SPARK_MIN_INTERVAL_MS = 20_000L
        /** 감정 스파크 최대 간격 (ms) */
        private const val SPARK_MAX_INTERVAL_MS = 45_000L
        /** 감정 스파크 지속시간 (ms) */
        private const val SPARK_DURATION_MS = 1200L

        // ── 성격 baseEmotion ──
        /** 성격 감정 적용 최소 간격 (ms) */
        private const val PERSONALITY_MIN_INTERVAL_MS = 10_000L
        /** 성격 감정 적용 최대 간격 (ms) */
        private const val PERSONALITY_MAX_INTERVAL_MS = 20_000L
        /** 성격 감정 유지 시간 (ms) */
        private const val PERSONALITY_HOLD_DURATION_MS = 5_000L

        /** 감정 스파크 후보 (성격 모드와 무관한 "발견/호기심" 계열) */
        private val SPARK_EMOTIONS = listOf(
            Emotion.CURIOUS,
            Emotion.SURPRISED,
            Emotion.HAPPY
        )
    }

    // ── 미세 표정 상태 ──
    /** 미세 표정 eyeOpenness 보정값 (합산용) */
    var microOpennessOffset: Float = 0f
        private set
    /** 미세 표정 eyeHeight 보정값 (합산용) */
    var microHeightOffset: Float = 0f
        private set

    // ── 감정 스파크 상태 ──
    /** 다음 감정 스파크 시각 */
    private var nextSparkTimeMs: Long = 0L
    /** 감정 스파크 발동 여부 (프레임 루프에서 읽고 소비) */
    var pendingSparkEmotion: Emotion? = null
        private set
    /** 감정 스파크가 활성 중인지 */
    private var isSparkActive: Boolean = false
    /** 감정 스파크 만료 시각 */
    private var sparkExpiryMs: Long = 0L

    // ── 성격 baseEmotion 상태 ──
    /** 다음 성격 감정 적용 시각 */
    private var nextPersonalityTimeMs: Long = 0L
    /** 성격 감정 발동 여부 (프레임 루프에서 읽고 소비) */
    var pendingPersonalityEmotion: Emotion? = null
        private set
    /** 성격 감정 활성 중인지 */
    private var isPersonalityActive: Boolean = false
    /** 성격 감정 만료 시각 */
    private var personalityExpiryMs: Long = 0L

    /** 활성 상태 - false면 모든 기능 비활성 */
    var isEnabled: Boolean = true

    /** 초기화 여부 */
    private var initialized: Boolean = false

    /**
     * 매 프레임 호출. 미세 표정 진동, 감정 스파크 타이머, 성격 감정 타이머를 갱신한다.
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

        // 1) 미세 표정 - 항상 동작 (NEUTRAL일 때도)
        updateMicroExpression(currentTimeMs)

        // 2) 감정 스파크 - NEUTRAL 상태일 때만 발동
        if (!isCurrentlyInEmotion) {
            updateEmotionSpark(currentTimeMs)
        } else {
            // 다른 감정 활성 중이면 스파크 타이머 리셋
            if (!isSparkActive) {
                nextSparkTimeMs = currentTimeMs + randomRange(SPARK_MIN_INTERVAL_MS, SPARK_MAX_INTERVAL_MS)
            }
        }

        // 3) 성격 baseEmotion - NEUTRAL 상태일 때만 발동
        if (!isCurrentlyInEmotion && !isSparkActive) {
            updatePersonalityEmotion(currentTimeMs, baseEmotion)
        } else if (!isPersonalityActive) {
            nextPersonalityTimeMs = currentTimeMs + randomRange(PERSONALITY_MIN_INTERVAL_MS, PERSONALITY_MAX_INTERVAL_MS)
        }

        // 4) 스파크/성격 만료 체크
        checkSparkExpiry(currentTimeMs)
        checkPersonalityExpiry(currentTimeMs)
    }

    /**
     * 감정 스파크 소비 (프레임 루프에서 호출 후 null로 리셋).
     */
    fun consumeSparkEmotion(): Emotion? {
        val emotion = pendingSparkEmotion
        pendingSparkEmotion = null
        return emotion
    }

    /**
     * 성격 감정 소비 (프레임 루프에서 호출 후 null로 리셋).
     */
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

    /**
     * 사인파 기반 미세 표정 진동.
     * eyeOpenness와 eyeHeight를 미세하게 변동시켜 "숨 쉬는" 느낌을 준다.
     */
    private fun updateMicroExpression(currentTimeMs: Long) {
        val phase = (currentTimeMs % MICRO_EXPR_CYCLE_MS).toFloat() / MICRO_EXPR_CYCLE_MS.toFloat()
        val sineValue = kotlin.math.sin(phase * 2.0 * Math.PI).toFloat()

        microOpennessOffset = sineValue * MICRO_OPENNESS_RANGE
        microHeightOffset = sineValue * MICRO_HEIGHT_RANGE
    }

    /**
     * 감정 스파크 타이머 체크 및 발동.
     */
    private fun updateEmotionSpark(currentTimeMs: Long) {
        if (isSparkActive) return
        if (currentTimeMs < nextSparkTimeMs) return

        // 스파크 발동
        val sparkEmotion = SPARK_EMOTIONS[Random.nextInt(SPARK_EMOTIONS.size)]
        pendingSparkEmotion = sparkEmotion
        isSparkActive = true
        sparkExpiryMs = currentTimeMs + SPARK_DURATION_MS

        WatchAiboLogger.anim(TAG, "감정 스파크 발동: ${sparkEmotion.displayName} (${SPARK_DURATION_MS}ms)")
    }

    /**
     * 성격 baseEmotion 적용 타이머 체크 및 발동.
     */
    private fun updatePersonalityEmotion(currentTimeMs: Long, baseEmotion: Emotion) {
        if (isPersonalityActive) return
        if (currentTimeMs < nextPersonalityTimeMs) return
        if (baseEmotion == Emotion.NEUTRAL) return // NEUTRAL이면 적용 불필요

        pendingPersonalityEmotion = baseEmotion
        isPersonalityActive = true
        personalityExpiryMs = currentTimeMs + PERSONALITY_HOLD_DURATION_MS

        WatchAiboLogger.anim(TAG, "성격 감정 적용: ${baseEmotion.displayName} (${PERSONALITY_HOLD_DURATION_MS}ms)")
    }

    private fun checkSparkExpiry(currentTimeMs: Long) {
        if (!isSparkActive) return
        if (currentTimeMs >= sparkExpiryMs) {
            isSparkActive = false
            nextSparkTimeMs = currentTimeMs + randomRange(SPARK_MIN_INTERVAL_MS, SPARK_MAX_INTERVAL_MS)
            WatchAiboLogger.d(TAG, "감정 스파크 만료")
        }
    }

    private fun checkPersonalityExpiry(currentTimeMs: Long) {
        if (!isPersonalityActive) return
        if (currentTimeMs >= personalityExpiryMs) {
            isPersonalityActive = false
            nextPersonalityTimeMs = currentTimeMs + randomRange(PERSONALITY_MIN_INTERVAL_MS, PERSONALITY_MAX_INTERVAL_MS)
            WatchAiboLogger.d(TAG, "성격 감정 만료")
        }
    }

    private fun randomRange(min: Long, max: Long): Long {
        return min + Random.nextLong(max - min + 1)
    }
}
```

**Commit:** `feat: add IdleLifeController for micro-expressions and emotion sparks`

---

### Task 4: Emotion.kt에 감정별 전환 속도 추가

**Files:**
- Modify: `app/src/main/java/com/watchaibo/model/Emotion.kt`

**변경 내용:**

감정별 전환 속도를 추가하여 놀람은 빠르게, 기쁨→중립은 느리게 전환:

```kotlin
// 변경 전:
enum class Emotion(
    val glowColor: Color,
    val displayName: String,
    val autoRevertMs: Long = 3000L
)

// 변경 후:
enum class Emotion(
    val glowColor: Color,
    val displayName: String,
    val autoRevertMs: Long = 3000L,
    /** 이 감정으로 전환할 때의 전환 속도 (ms) */
    val transitionInMs: Long = 400L,
    /** 이 감정에서 나갈 때의 전환 속도 (ms) */
    val transitionOutMs: Long = 400L
)
```

각 감정별 값:

| 감정 | transitionInMs | transitionOutMs | 의미 |
|------|---------------|-----------------|------|
| NEUTRAL | 400 | 400 | 기본 |
| HAPPY | 300 | 600 | 빠르게 기뻐지고, 천천히 사라짐 |
| ANGRY | 200 | 500 | 빠르게 화나고, 서서히 풀림 |
| SAD | 500 | 700 | 천천히 슬퍼지고, 더 천천히 사라짐 |
| SURPRISED | 150 | 250 | 매우 빠르게 놀라고, 빠르게 사라짐 |
| SLEEPY | 600 | 800 | 서서히 졸리고, 매우 천천히 사라짐 |
| CURIOUS | 300 | 400 | 빠르게 호기심, 보통 속도로 사라짐 |
| LOVE | 350 | 500 | 보통 속도, 서서히 사라짐 |
| DIZZY | 200 | 400 | 빠르게 어지럽고, 보통 속도로 사라짐 |
| DEAD | 800 | 1000 | 매우 느리게 (위험 신호) |
| STAR | 250 | 350 | 빠르게 반짝, 빠르게 사라짐 |

**Commit:** `feat: add per-emotion transition speed to Emotion enum`

---

## Phase 3: 통합 (Phase 2 완료 후 순차)

### Task 5: EmotionEngine에 감정별 전환 속도 적용

**Files:**
- Modify: `app/src/main/java/com/watchaibo/engine/EmotionEngine.kt`

**변경 내용:**

`setEmotion()` 내부에서 전환 속도를 감정에 따라 동적으로 설정:

```kotlin
// setEmotion() 내, targetExpression 설정 직후 추가:

// 감정별 전환 속도 적용
// 진입 속도: 새 감정의 transitionInMs
// 단, 기존 감정 → NEUTRAL 복귀 시에는 기존 감정의 transitionOutMs 사용
val dynamicDuration = if (emotion == Emotion.NEUTRAL) {
    previousEmotion.transitionOutMs
} else {
    emotion.transitionInMs
}
transitionDurationMs = dynamicDuration.coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)
```

동일하게 `forceRevert()` 내부에도 적용:

```kotlin
// forceRevert() 내, targetExpression 설정 직후:
val dynamicDuration = currentEmotion.transitionOutMs  // 현재 감정에서 나가는 속도
transitionDurationMs = dynamicDuration.coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)
```

**주의:** `transitionDurationMs`를 인스턴스 변수가 아닌, 현재 전환의 지속시간으로 관리. 기존에 생성자 파라미터로 받던 것을 기본값으로 변경하고, 매 전환마다 덮어쓰기.

**Commit:** `feat: apply per-emotion transition speed in EmotionEngine`

---

### Task 6: RobotEyeScreen.kt IdleLifeController 통합

**Files:**
- Modify: `app/src/main/java/com/watchaibo/ui/RobotEyeScreen.kt`

**변경 내용:**

#### 6-1. IdleLifeController 초기화 추가 (1b 섹션 근처)

```kotlin
// ── 1b. 전력 관리 컨트롤러 ── 아래에 추가
val idleLifeController = remember { IdleLifeController() }
```

import 추가:
```kotlin
import com.watchaibo.engine.IdleLifeController
```

#### 6-2. 프레임 루프에 IdleLifeController 업데이트 추가

기존 "8) 특수 행동" 직후, "9) 어지러움" 이전에 삽입:

```kotlin
// 8.5) Idle Life 업데이트
if (animLevel != AnimationLevel.STATIC && animLevel != AnimationLevel.DEAD) {
    val isInEmotion = emotionEngine.currentEmotion != Emotion.NEUTRAL
    idleLifeController.update(
        currentTimeMs = currentTimeMs,
        isCurrentlyInEmotion = isInEmotion,
        baseEmotion = params.baseEmotion
    )

    // 감정 스파크 소비
    idleLifeController.consumeSparkEmotion()?.let { sparkEmotion ->
        emotionEngine.setEmotion(
            emotion = sparkEmotion,
            trigger = "Idle 감정 스파크",
            priority = EmotionEngine.EmotionPriority.BEHAVIOR
        )
    }

    // 성격 감정 소비
    idleLifeController.consumePersonalityEmotion()?.let { personalityEmotion ->
        emotionEngine.setEmotion(
            emotion = personalityEmotion,
            trigger = "성격 기본 감정 (${behaviorController.currentMode.displayName})",
            priority = EmotionEngine.EmotionPriority.BEHAVIOR
        )
    }
} else {
    // STATIC/DEAD 모드에서는 Idle Life 비활성
    idleLifeController.isEnabled = false
}
```

#### 6-3. 미세 표정 보정값 EyeState에 반영

기존 EyeState 합성 부분 수정 (라인 411-426):

```kotlin
// 변경 전:
eyeState = EyeState(
    expression = emotionState.expression.copy(
        leftEyeScale = emotionState.expression.leftEyeScale * eyeScale,
        rightEyeScale = emotionState.expression.rightEyeScale * eyeScale
    ),
    ...
)

// 변경 후:
val microOpenness = idleLifeController.microOpennessOffset
val microHeight = idleLifeController.microHeightOffset
eyeState = EyeState(
    expression = emotionState.expression.copy(
        leftEyeScale = emotionState.expression.leftEyeScale * eyeScale,
        rightEyeScale = emotionState.expression.rightEyeScale * eyeScale,
        eyeOpenness = (emotionState.expression.eyeOpenness + microOpenness).coerceIn(0f, 1f),
        eyeHeight = (emotionState.expression.eyeHeight + microHeight).coerceIn(0.05f, 0.5f)
    ),
    ...
)
```

#### 6-4. AnimationLevel에 따른 IdleLifeController 제어

`AnimationLevel.MINIMAL`에서는 미세 표정만, 감정 스파크 비활성:

프레임 루프의 8.5 섹션에서:
```kotlin
// MINIMAL에서는 미세 표정만 허용
if (animLevel == AnimationLevel.MINIMAL) {
    idleLifeController.isEnabled = true
    // 스파크/성격 감정은 소비하지 않음 (미세 표정만 적용)
} else {
    // ...기존 코드
}
```

**Commit:** `feat: integrate IdleLifeController into RobotEyeScreen`

---

## Phase 4: 빌드 + 배포 + 테스트

### Task 7: 빌드 및 디바이스 배포

**절차:**
1. `./gradlew :app:assembleDebug` 빌드
2. `adb -s <DEVICE> push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/`
3. `adb -s <DEVICE> shell pm install -r /data/local/tmp/app-debug.apk`
4. 앱 실행 확인

**Commit:** (빌드 에러 수정 시)

---

### Task 8: Mobile MCP 검증 테스트

**테스트 항목:**

1. **Auto-Revert 동작 확인**: 탭 → SURPRISED → HAPPY → 4초 후 NEUTRAL 복귀 (logcat + 스크린샷)
2. **미세 표정 확인**: NEUTRAL 상태에서 눈이 미세하게 움직이는지 (스크린 레코딩)
3. **감정 스파크 확인**: 30초 이상 방치 후 자발적 감정 변화 발생 여부 (logcat)
4. **성격 감정 확인**: 성격 모드의 baseEmotion이 주기적으로 표시되는지 (logcat)
5. **감정 전환 속도**: SURPRISED는 빠르게, SLEEPY는 느리게 전환되는지 (관찰)

**증거 수집:**
- `docs/test-evidence/emotion_autorevert_fixed.png`
- `docs/test-evidence/idle_life_micro_expression.png`

---

## 병렬 실행 계획

```
Phase 1 (병렬):
  Agent A: Task 1 (EmotionEngine 자동복귀 수정)
  Agent B: Task 2 (SURPRISED→HAPPY 우선순위 수정)

Phase 2 (Phase 1 완료 후, 병렬):
  Agent C: Task 3 (IdleLifeController 생성)
  Agent D: Task 4 (Emotion.kt 전환 속도 추가)

Phase 3 (Phase 2 완료 후, 순차):
  Main: Task 5 (EmotionEngine 전환 속도 적용)
  Main: Task 6 (RobotEyeScreen 통합)

Phase 4 (Phase 3 완료 후, 순차):
  Main: Task 7 (빌드 + 배포)
  Main: Task 8 (테스트)
```

## 파일 변경 요약

| 파일 | 작업 | Task |
|------|------|------|
| `app/src/.../engine/EmotionEngine.kt` | 수정 (auto-revert fix + 전환 속도) | 1, 5 |
| `app/src/.../ui/RobotEyeScreen.kt` | 수정 (우선순위 + IdleLife 통합) | 2, 6 |
| `app/src/.../engine/IdleLifeController.kt` | **신규** | 3 |
| `app/src/.../model/Emotion.kt` | 수정 (전환 속도 추가) | 4 |

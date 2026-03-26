# Watch Aibo Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** TicWatch Pro 5용 커스텀 런처 앱 - 네온 글로우 로봇 눈 애니메이션 홈 화면

**Architecture:** Single Activity + Compose Canvas 기반. 모든 눈 렌더링은 drawRoundRect + blur glow로 처리. 감정/행동/입력 시스템이 독립 모듈로 분리되어 EyeState를 통해 통합.

**Tech Stack:** Kotlin, Jetpack Compose for Wear OS, Compose Canvas, Animatable, compileSdk 34 / minSdk 30

---

## 실행 순서 및 의존성

```
Phase 1: 프로젝트 골격 + 데이터 모델 (순차, 기반)
  └── Task 1: 프로젝트 설정 + 공유 모델

Phase 2: 핵심 컴포넌트 (병렬 4개)
  ├── Task 2: EyeRenderer (렌더링)
  ├── Task 3: BlinkController + GazeController + EmotionEngine (애니메이션)
  ├── Task 4: TouchHandler + SensorHandler (입력)
  └── Task 5: BehaviorController (행동)

Phase 3: 통합 (순차)
  └── Task 6: RobotEyeScreen + MainActivity
```

---

## Task 1: 프로젝트 골격 + 공유 데이터 모델

**Files:**
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts` (project)
- Create: `gradle.properties`
- Create: `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/values/themes.xml`
- Create: `app/src/main/java/com/watchaibo/util/WatchAiboLogger.kt`
- Create: `app/src/main/java/com/watchaibo/model/Emotion.kt`
- Create: `app/src/main/java/com/watchaibo/model/EyeExpression.kt`
- Create: `app/src/main/java/com/watchaibo/model/EyeState.kt`

### 핵심 공유 모델 (모든 에이전트가 참조)

#### WatchAiboLogger.kt
```kotlin
package com.watchaibo.util

import android.util.Log

object WatchAiboLogger {
    private const val APP_TAG = "WatchAibo"

    fun d(tag: String, message: String) {
        Log.d("$APP_TAG:$tag", message)
    }

    fun i(tag: String, message: String) {
        Log.i("$APP_TAG:$tag", message)
    }

    fun w(tag: String, message: String) {
        Log.w("$APP_TAG:$tag", message)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$APP_TAG:$tag", message, throwable)
        } else {
            Log.e("$APP_TAG:$tag", message)
        }
    }
}
```

#### Emotion.kt
```kotlin
package com.watchaibo.model

import androidx.compose.ui.graphics.Color

enum class Emotion(val glowColor: Color, val displayName: String) {
    NEUTRAL(Color(0xFF00FFFF), "기본"),
    HAPPY(Color(0xFF39FF14), "기쁨"),
    ANGRY(Color(0xFFFF1744), "화남"),
    SAD(Color(0xFF448AFF), "슬픔"),
    SURPRISED(Color(0xFFFFEA00), "놀람"),
    SLEEPY(Color(0xFFFF9100), "졸림"),
    CURIOUS(Color(0xFF18FFFF), "호기심"),
    LOVE(Color(0xFFFF4081), "사랑"),
    DIZZY(Color(0xFFE040FB), "어지러움"),
    DEAD(Color(0xFFB71C1C), "죽음"),
    STAR(Color(0xFFFFD740), "별");
}
```

#### EyeExpression.kt
```kotlin
package com.watchaibo.model

data class EyeExpression(
    val eyeWidth: Float = 0.35f,
    val eyeHeight: Float = 0.4f,
    val eyeOpenness: Float = 1.0f,
    val cornerRadius: Float = 0.3f,
    val pupilSize: Float = 0.15f,
    val pupilOffsetX: Float = 0f,
    val pupilOffsetY: Float = 0f,
    val leftEyeScale: Float = 1.0f,
    val rightEyeScale: Float = 1.0f,
    val eyeSpacing: Float = 0.12f,
    val verticalOffset: Float = 0f
) {
    companion object {
        val NEUTRAL = EyeExpression()
        val HAPPY = EyeExpression(eyeHeight = 0.25f, cornerRadius = 0.5f, eyeOpenness = 0.7f)
        val ANGRY = EyeExpression(eyeHeight = 0.25f, cornerRadius = 0.1f, eyeWidth = 0.4f, verticalOffset = -0.02f)
        val SAD = EyeExpression(eyeHeight = 0.45f, eyeWidth = 0.3f, cornerRadius = 0.2f, eyeOpenness = 0.6f)
        val SURPRISED = EyeExpression(eyeWidth = 0.4f, eyeHeight = 0.5f, cornerRadius = 0.45f, pupilSize = 0.1f)
        val SLEEPY = EyeExpression(eyeHeight = 0.15f, eyeOpenness = 0.3f, cornerRadius = 0.4f)
        val LOVE = EyeExpression(eyeWidth = 0.38f, eyeHeight = 0.38f, cornerRadius = 0.5f)
        val DIZZY = EyeExpression(eyeWidth = 0.35f, eyeHeight = 0.35f, cornerRadius = 0.5f)
        val DEAD = EyeExpression(eyeWidth = 0.3f, eyeHeight = 0.3f, eyeOpenness = 0.0f)
        val STAR = EyeExpression(eyeWidth = 0.38f, eyeHeight = 0.38f, cornerRadius = 0.5f)
    }
}

fun lerpExpression(from: EyeExpression, to: EyeExpression, t: Float): EyeExpression {
    val s = smoothStep(t)
    return EyeExpression(
        eyeWidth = lerp(from.eyeWidth, to.eyeWidth, s),
        eyeHeight = lerp(from.eyeHeight, to.eyeHeight, s),
        eyeOpenness = lerp(from.eyeOpenness, to.eyeOpenness, s),
        cornerRadius = lerp(from.cornerRadius, to.cornerRadius, s),
        pupilSize = lerp(from.pupilSize, to.pupilSize, s),
        pupilOffsetX = lerp(from.pupilOffsetX, to.pupilOffsetX, s),
        pupilOffsetY = lerp(from.pupilOffsetY, to.pupilOffsetY, s),
        leftEyeScale = lerp(from.leftEyeScale, to.leftEyeScale, s),
        rightEyeScale = lerp(from.rightEyeScale, to.rightEyeScale, s),
        eyeSpacing = lerp(from.eyeSpacing, to.eyeSpacing, s),
        verticalOffset = lerp(from.verticalOffset, to.verticalOffset, s)
    )
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun smoothStep(t: Float) = t * t * (3f - 2f * t)
```

#### EyeState.kt
```kotlin
package com.watchaibo.model

data class EyeState(
    val expression: EyeExpression = EyeExpression.NEUTRAL,
    val emotion: Emotion = Emotion.NEUTRAL,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val blinkProgress: Float = 0f,
    val glowIntensity: Float = 1.0f,
    val specialEffect: SpecialEffect = SpecialEffect.NONE,
    val isInteracting: Boolean = false
)

enum class SpecialEffect {
    NONE,
    HEART_EYES,
    STAR_EYES,
    DEAD_EYES,
    DIZZY_SPIN,
    BOUNCE
}
```

---

## Task 2: EyeRenderer

**Files:**
- Create: `app/src/main/java/com/watchaibo/renderer/EyeRenderer.kt`

**구현 내용:**
- Compose Canvas 기반 두 눈 렌더링
- RoundRect으로 눈 형태, drawCircle로 동공
- 네온 글로우: Paint에 BlurMaskFilter 적용 또는 동일 형상을 blur 처리된 레이어로 중복 그리기
- 원형 클리핑 (clipPath)
- 특수 이펙트 렌더링 (하트, 별, X_X)
- EyeState를 입력으로 받아 그리기
- 철저한 로깅

---

## Task 3: 애니메이션 컨트롤러

**Files:**
- Create: `app/src/main/java/com/watchaibo/engine/BlinkController.kt`
- Create: `app/src/main/java/com/watchaibo/engine/GazeController.kt`
- Create: `app/src/main/java/com/watchaibo/engine/EmotionEngine.kt`

**구현 내용:**

### BlinkController
- 3~8초 랜덤 간격 자동 깜빡임
- 비대칭 속도 (닫힘 빠름, 열림 느림)
- 연속 깜빡임 지원
- 성격 모드에 따라 깜빡임 빈도 조절 파라미터

### GazeController
- LERP 기반 시선 이동
- 랜덤 idle 시선 (1.5~4초 간격)
- 터치/센서 입력에 대한 즉각적 시선 변경
- spring 느낌의 부드러운 이동

### EmotionEngine
- 감정 상태 머신 (현재 감정, 목표 감정)
- 감정별 EyeExpression 프리셋 매핑
- 감정 전환 보간 (300~500ms, smoothStep)
- 감정별 글로우 색상 보간 (animateColorAsState)
- 감정 우선순위 (인터랙션 > 시간 기반 > idle)
- 감정 자동 복귀 (트리거 감정은 일정 시간 후 NEUTRAL로)

---

## Task 4: 입력 핸들러

**Files:**
- Create: `app/src/main/java/com/watchaibo/input/TouchHandler.kt`
- Create: `app/src/main/java/com/watchaibo/input/SensorHandler.kt`

**구현 내용:**

### TouchHandler
- 단일 탭 → onTap(x, y)
- 더블탭 → onDoubleTap()
- 롱프레스 → onLongPress()
- 쓰다듬기 감지 (짧은 거리 스와이프 연속 3회 이내) → onPetting()
- 스와이프(긴 거리)는 소비하지 않고 부모에게 전달
- Compose pointerInput + detectTapGestures 사용

### SensorHandler
- 가속도계: 손목 기울기 → (tiltX, tiltY) 정규화
- 걸음 감지: TYPE_STEP_DETECTOR 센서
- 크라운 회전: onRotaryScrollEvent
- 손목 올림 감지 (wrist raise)
- 배터리 레벨 모니터링
- 시계 착용 여부 (off-body 센서)

---

## Task 5: BehaviorController

**Files:**
- Create: `app/src/main/java/com/watchaibo/behavior/BehaviorController.kt`

**구현 내용:**

### 성격 모드
```
enum PersonalityMode { CURIOUS_PUPPY, PRANKSTER, CALM_CAT, SLEEPY }
```

### 시간대 매핑
- 06:00~12:00 → CURIOUS_PUPPY
- 12:00~18:00 → PRANKSTER
- 18:00~22:00 → CALM_CAT
- 22:00~06:00 → SLEEPY

### 성격별 파라미터
```
CURIOUS_PUPPY: 빈번한 시선, 빠른 깜빡임, 높은 반응성
PRANKSTER: 윙크, 과장 리액션, 불규칙 깜빡임
CALM_CAT: 느린 시선, 반쯤 감은 눈, 차분한 반응
SLEEPY: 꾸벅꾸벅, 긴 깜빡임, 하품
```

### 센서 오버라이드
- 걷는 중 → 활발 모드 강제
- 5분+ 가만히 → 점점 차분
- 시계 들어올림 → 반가움
- 오래 안봄(10분+) → 삐짐 → 봤을때 기쁨

---

## Task 6: 통합 (RobotEyeScreen + MainActivity)

**Files:**
- Create: `app/src/main/java/com/watchaibo/ui/RobotEyeScreen.kt`
- Create: `app/src/main/java/com/watchaibo/MainActivity.kt`

**구현 내용:**

### RobotEyeScreen
- 모든 컨트롤러를 통합하는 메인 Composable
- LaunchedEffect로 프레임 루프 (withFrameMillis)
- 각 컨트롤러의 상태를 EyeState로 합성
- EyeRenderer에 상태 전달
- 터치 입력: detectTapGestures로 탭만 소비, 스와이프는 패스스루

### MainActivity
- HOME + DEFAULT intent-filter
- singleTask, clearTaskOnLaunch, stateNotNeeded
- Compose 설정 + RobotEyeScreen 호출
- WakeLock 유지 (애니메이션 중단 방지)

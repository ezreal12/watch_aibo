# 엔진/컨트롤러 레이어 배터리 분석 보고서

**분석 일시**: 2026-03-30
**대상 레이어**: engine/, behavior/, model/
**분석 파일 수**: 13개

---

## 1. 현재 상태 요약

### 1.1 프레임 루프 구조

메인 프레임 루프 (`RobotEyeScreen.kt` L294~L529)에서 매 프레임마다 **모든 컨트롤러가 순차 호출**된다:

```
while (true) {
    withFrameMillis {
        1) BlinkController.update(currentTimeMs)          // 매 프레임
        2) GazeCompositor.composite(deltaTimeMs)           // 매 프레임
        3) EmotionEngine.update(currentTimeMs)             // 매 프레임
        4) BehaviorController.update(currentTimeMs)        // 매 프레임
        5) IdleLifeController.update(currentTimeMs, ...)   // 매 프레임
        6) MusicModeController.update(currentTimeMs, ...)  // 매 프레임
        7) ExpressionCompositor.composite(...)              // 매 프레임
    }
    delay(frameRateController.getDelayMs())
}
```

### 1.2 프레임 레이트 프로필 (`PowerProfile.kt`)

| 배터리 레벨 | 프로필 | Active FPS | Idle FPS | 글로우 |
|-------------|--------|-----------|---------|--------|
| >50% / 충전 | FULL_POWER | 60fps (16ms) | 15fps (66ms) | 100% |
| 20~50% | MODERATE | 30fps (33ms) | 10fps (100ms) | 70% |
| 10~20% | LOW_POWER | 15fps (66ms) | 5fps (200ms) | 40% |
| 5~10% | CRITICAL | 5fps (200ms) | 5fps (200ms) | 20% |
| <5% | EMERGENCY | 1fps (1000ms) | 1fps (1000ms) | 10% |

### 1.3 각 컨트롤러별 업데이트 주기 및 동작

| 컨트롤러 | 호출 빈도 | 주요 작업 | idle 시 부하 |
|----------|----------|----------|-------------|
| **BlinkController** | 매 프레임 (15~60fps) | 상태 머신 분기, 시간 비교 | 극저 (단순 비교) |
| **GazeCompositor** | 매 프레임 (15~60fps) | 5개 레이어 LERP, 리스트 정렬, 합성 | **중간** (매 프레임 정렬) |
| **EmotionEngine** | 매 프레임 (15~60fps) | 보간 계산, smoothStep | 극저 (전환 없으면 거의 무연산) |
| **BehaviorController** | 매 프레임 (15~60fps) | 타이머 비교, 파라미터 계산 | 극저 (단순 조건 분기) |
| **IdleLifeController** | 매 프레임 (15~60fps) | sin() 계산, 타이머 비교 | **낮음~중간** (sin 매 프레임) |
| **MusicModeController** | 매 프레임 (15~60fps) | RhythmEngine + Perlin noise + 32바 계산 | **비활성 시 거의 0** |
| **ExpressionCompositor** | 매 프레임 (15~60fps) | 순수 산술 (덧셈, 곱셈, coerceIn) | 극저 |

### 1.4 추가 폴링 루프

- **음악 감지 폴링** (`RobotEyeScreen.kt` L267~L276): `delay(1500L)` 주기로 `MusicNotificationListener.isMusicPlaying || audioManager.isMusicActive`를 체크하는 별도 코루틴이 상시 동작

---

## 2. 배터리 소모 원인 분석

### 2.1 높은 영향 (🔴)

#### 🔴 P1: GazeCompositor - 매 프레임 리스트 정렬

**파일**: `GazeCompositor.kt` L121
**문제**: `composite()` 함수 내에서 매 프레임마다 `allLayers.sortedByDescending { it.priority }`를 호출한다.

```kotlin
// L121 - 매 프레임마다 새 정렬 리스트 생성 (5개 요소)
for (layer in allLayers.sortedByDescending { it.priority }) {
```

- `sortedByDescending`은 매번 새 리스트를 할당하고 정렬한다
- 60fps에서 초당 60회 리스트 생성 + 정렬 + GC 압력 발생
- 레이어 수가 5개로 적지만, **GC 압력이 누적**되면 Wear OS의 제한된 메모리 환경에서 배터리 영향이 커진다

**예상 영향**: 중~높음 (GC 압력이 주요 원인)

---

#### 🔴 P2: IdleLifeController - 매 프레임 sin() 연산 (상시)

**파일**: `IdleLifeController.kt` L135~L141
**문제**: `updateMicroExpression()`이 **항상** (idle/비idle 무관) 매 프레임 호출되며, 매번 `sin()` + modulo + 부동소수점 나눗셈을 수행한다.

```kotlin
// L136-140 - 매 프레임 sin() 연산
private fun updateMicroExpression(currentTimeMs: Long) {
    val phase = (currentTimeMs % MICRO_EXPR_CYCLE_MS).toFloat() / MICRO_EXPR_CYCLE_MS.toFloat()
    val sineValue = kotlin.math.sin(phase * 2.0 * Math.PI).toFloat()
    microOpennessOffset = sineValue * MICRO_OPENNESS_RANGE    // * 0.04
    microHeightOffset = sineValue * MICRO_HEIGHT_RANGE        // * 0.015
}
```

- 3000ms 주기의 사인파이지만, 출력 범위가 극히 작다 (openness: +/-0.04, height: +/-0.015)
- **60fps에서 초당 60회 sin() 호출**하지만 시각적 기여도가 매우 낮다
- MICRO_EXPR_CYCLE_MS(3000ms) 주기로 값이 부드럽게 변하므로, 매 프레임 갱신이 불필요하다

**예상 영향**: 중 (sin() 자체보다 "항상 실행" + 사실상 불필요한 정밀도가 문제)

---

#### 🔴 P3: 음악 모드 - RhythmSimulationEngine + Perlin Noise 연산 부하

**파일**: `RhythmSimulationEngine.kt`, `MusicModeController.kt`, `SimplePerlinNoise.kt`
**문제**: 음악 재생 중일 때, 매 프레임마다 **다수의 Perlin noise 호출 + ADSR 엔벨로프 + 32바 비주얼라이저 계산**이 수행된다.

**RhythmSimulationEngine.update()** (매 프레임, `RhythmSimulationEngine.kt` L72~L111):
- `SimplePerlinNoise.noise1D()` x3 호출 (BPM noise, energy noise, sway noise)
- LERP 보간 1회
- beatCurve(ADSR) 분기 계산
- 부동소수점 연산 10~15회

**MusicModeController.updateBars()** (매 프레임, `MusicModeController.kt` L266~L293):
- `SimplePerlinNoise.noise1D()` x8 호출 (8밴드 Perlin noise)
- 32바 보간 루프 (32회 반복 x LERP)
- 양방향 스무딩 (31회 + 31회 = 62회 LERP)

**프레임당 총 Perlin noise 호출**: 11회
**프레임당 총 LERP 연산**: ~100회

**SimplePerlinNoise.noise1D()** (`SimplePerlinNoise.kt` L24~L31):
- fade() 함수: 6회 곱셈 + 2회 덧셈/뺄셈
- 2회 배열 접근 (PERM)
- grad1D() x2
- lerp() x1

60fps 기준: 초당 약 **660회 Perlin noise + 6000회 LERP** 연산

**단, 이 부하는 음악 재생 중에만 발생하며, 비활성 시 `transitionProgress <= 0f`에서 즉시 반환된다 (`MusicModeController.kt` L128~L130).**

```kotlin
// L128-130 - 비활성 시 조기 반환 (잘 설계됨)
if (transitionProgress <= 0f) {
    resetOutputs()
    return
}
```

**예상 영향**: 높음 (음악 재생 중 한정, 비재생 시 영향 없음)

---

#### 🔴 P4: 프레임 루프 "항상 실행" 구조 - idle 상태에서도 모든 컨트롤러 호출

**파일**: `RobotEyeScreen.kt` L293~L529
**문제**: `FrameRateController`가 idle 시 66ms(15fps) 간격으로 줄이지만, **여전히 모든 7개 컨트롤러가 매 프레임 호출**된다.

상태 변화가 전혀 없는 idle 상태(NEUTRAL, 시선 도착, 깜빡임 대기, 음악 비활성)에서도:
- BlinkController: 시간 비교 1회
- GazeCompositor: 5개 레이어 업데이트 + 정렬 + 합성
- EmotionEngine: 조건 분기 2~3회
- BehaviorController: 조건 분기 3~4회 + computeCurrentParams()에서 data class copy
- IdleLifeController: sin() 1회 + 타이머 비교 2회
- ExpressionCompositor: 산술 연산 ~10회

**핵심 이슈**: BehaviorController.computeCurrentParams()가 매 프레임 `data class copy()`를 수행하여 객체를 생성한다 (`BehaviorController.kt` L457~L485). 이는 GC 압력의 원인이 된다.

**예상 영향**: 중~높음 (24시간 연속 실행 시 누적 GC 압력이 상당)

---

### 2.2 중간 영향 (🟡)

#### 🟡 P5: BehaviorController.computeCurrentParams() - 매 프레임 data class 생성

**파일**: `BehaviorController.kt` L457~L485
**문제**: 매 프레임 `BehaviorParams` data class의 `copy()`가 최대 3회 호출되어 단기 객체가 생성된다.

```kotlin
// L458-485 - 매 프레임 최대 3번 copy() 호출
private fun computeCurrentParams() {
    var params = NEUTRAL_BASE                                    // 참조 (OK)
    if (isWalking) {
        params = params.copy(blinkSpeed=..., gazeSpeed=..., ...) // copy #1
    }
    if (overrideEmotion != null) {
        params = params.copy(baseEmotion = overrideEmotion!!)    // copy #2
    }
    if (heartRateMultiplier != 1.0f) {
        params = params.copy(blinkSpeed=..., gazeSpeed=..., ...) // copy #3
    }
    currentParams = params
}
```

60fps * 3 copy/frame = 초당 최대 180개 단기 객체 생성

**예상 영향**: 중간 (Wear OS의 제한된 GC 환경에서 누적)

---

#### 🟡 P6: GazeCompositor - weight=0 레이어도 합성 루프에서 검사

**파일**: `GazeCompositor.kt` L113~L147
**문제**: 5개 레이어 중 일반적으로 2개만 활성(idleGaze, tiltOffset)이지만, 합성 단계에서 모든 레이어를 반복 검사한다.

```kotlin
// L113-115 - 모든 레이어 업데이트 (weight=0이면 내부에서 스킵)
for (layer in allLayers) {
    layer.update(clamped, speedMultiplier)  // weight <= 0이면 조기 반환 (OK)
}

// L121-128 - 모든 레이어 정렬 후 순회 (불필요한 정렬)
for (layer in allLayers.sortedByDescending { it.priority }) { ... }

// L137-141 - 모든 레이어 ADDITIVE 순회
for (layer in allLayers) { ... }
```

레이어 `update()`에서 `weight <= 0f`이면 조기 반환하므로 연산 부하는 작지만, 리스트 순회 자체와 정렬 비용은 남아 있다.

**예상 영향**: 낮음~중간

---

#### 🟡 P7: 음악 감지 폴링 - 1.5초 주기 상시 폴링

**파일**: `RobotEyeScreen.kt` L267~L276
**문제**: 음악 재생 여부를 1.5초(1500ms) 주기로 상시 폴링한다.

```kotlin
LaunchedEffect(Unit) {
    while (true) {
        val isPlaying = MusicNotificationListener.isMusicPlaying
            || audioManager.isMusicActive
        musicModeController.setMusicPlaying(isPlaying)
        delay(1500L)
    }
}
```

- 이 폴링 자체의 CPU 부하는 매우 낮다 (bool 읽기 2회 + 함수 호출 1회)
- 하지만 **코루틴이 상시 활성** 상태이며, AudioManager.isMusicActive가 내부적으로 IPC/Binder 호출을 수행할 수 있다
- 음악이 재생되지 않는 대부분의 시간에도 폴링이 계속된다

**예상 영향**: 낮음~중간 (Binder IPC의 wake 비용)

---

#### 🟡 P8: IdleLifeController - 감정 스파크 / 성격 감정 타이머 (연산은 적지만 감정 전환 유발)

**파일**: `IdleLifeController.kt` L143~L181
**문제**: 감정 스파크(8~20초 간격)와 성격 감정(10~20초 간격)이 주기적으로 감정 전환을 유발한다.

감정 전환 자체는 EmotionEngine에서 처리되며, 전환 기간(200~1000ms) 동안 `isTransitioning=true`가 되어:
1. FrameRateController가 `isAnimating=true`로 판단 (활성 FPS 유지)
2. smoothStep + lerpExpression + lerpColor 매 프레임 계산

**idle 상태에서 감정 스파크 빈도**:
- 스파크: 8~20초마다 1회, 지속 1.8초
- 성격: 10~20초마다 1회, 지속 5초
- 전환 보간: 각 감정의 transitionIn + transitionOut 시간 동안 활성 FPS

예: 매 15초마다 감정 전환 발생 -> 전환 보간 ~0.4~0.8초 -> 지속 1.8~5초 -> 복귀 전환 ~0.4~0.8초
=> **실질적으로 idle 상태가 거의 없을 수 있다** (스파크 + 성격이 겹치면)

**예상 영향**: 중간 (idle FPS로 전환되지 못하게 방해)

---

### 2.3 낮은 영향 (🟢)

#### 🟢 P9: EmotionEngine - 전환 완료 시 불필요한 연산 최소화됨

**파일**: `EmotionEngine.kt`
**분석**: 전환 완료 후 (`isTransitioning=false`) `calculateCurrentState()`에서 단순 참조 반환. 잘 설계되어 있음.

```kotlin
// L364-371 - 전환 없으면 단순 반환 (효율적)
if (isTransitioning) {
    val smoothT = smoothStep(transitionProgress)
    expression = lerpExpression(previousExpression, targetExpression, smoothT)
    glowColor = lerpColor(previousGlowColor, targetGlowColor, smoothT)
} else {
    expression = targetExpression   // 단순 참조
    glowColor = targetGlowColor    // 단순 참조
}
```

**예상 영향**: 극저 (잘 최적화됨)

---

#### 🟢 P10: BlinkController - 상태 머신 효율적

**파일**: `BlinkController.kt`
**분석**: IDLE 상태에서 `updateIdle()`은 단순 시간 비교 1회만 수행. 깜빡임은 3~8초 간격으로만 발생하며, 지속 200ms. 전체 시간의 97%+ 이상이 IDLE 상태의 단순 비교.

```kotlin
// L194-200 - IDLE: 단순 시간 비교
private fun updateIdle(currentTimeMs: Long) {
    _blinkProgress = 0f
    if (currentTimeMs >= nextAutoBlinkTimeMs) {
        startBlink(currentTimeMs)
    }
}
```

**예상 영향**: 극저

---

#### 🟢 P11: ExpressionCompositor - 순수 함수, 상태 없음

**파일**: `ExpressionCompositor.kt`
**분석**: `object`(싱글톤)으로 상태를 갖지 않는 순수 함수형 합성기. 매 프레임 산술 연산 ~10회 (덧셈, 곱셈, coerceIn)만 수행. 객체 생성은 `base.copy()` 1회뿐.

**예상 영향**: 극저

---

#### 🟢 P12: SimplePerlinNoise - 구현 자체는 효율적

**파일**: `SimplePerlinNoise.kt`
**분석**: 표준 1D Perlin noise 구현. 룩업 테이블(PERM) 기반으로 분기 없이 산술만 수행. 호출 빈도가 문제이지 구현 자체는 효율적.

**예상 영향**: 극저 (개별 호출 기준)

---

#### 🟢 P13: Model 클래스 (Emotion, EyeExpression, EyeState) - data class 구조 자체는 문제 없음

**파일**: `Emotion.kt`, `EyeExpression.kt`, `EyeState.kt`
**분석**: enum과 data class 정의. `lerpExpression()` 함수 (`EyeExpression.kt` L131~L143)가 매번 새 `EyeExpression` 객체를 생성하지만, 이는 감정 전환 중에만 호출되므로 문제 범위가 제한적.

**예상 영향**: 극저

---

## 3. 최적화 제안

### 3.1 [즉시 적용 가능] GazeCompositor 리스트 정렬 제거

**현재 코드** (`GazeCompositor.kt` L121):
```kotlin
for (layer in allLayers.sortedByDescending { it.priority })
```

**개선 방향**:
레이어의 priority는 초기화 시 고정되므로, 정렬된 리스트를 미리 캐싱한다.

```kotlin
// 생성자 또는 init 블록에서 1회만 정렬
private val replaceLayersByPriority = allLayers
    .filter { it.blendMode == GazeBlendMode.REPLACE }
    .sortedByDescending { it.priority }

// composite() 내에서
for (layer in replaceLayersByPriority) {
    if (layer.weight > 0f) {
        baseX = layer.currentX * layer.weight
        baseY = layer.currentY * layer.weight
        baseFound = true
        break
    }
}
```

**예상 절감**: 초당 60개 리스트 객체 생성 제거 -> GC 압력 감소

---

### 3.2 [즉시 적용 가능] BehaviorController.computeCurrentParams() 최적화

**현재 코드** (`BehaviorController.kt` L457~L485):
매 프레임 최대 3회 `data class copy()` 호출

**개선 방향**:
"dirty flag" 패턴을 사용하여 상태 변경 시에만 재계산한다.

```kotlin
private var paramsDirty: Boolean = true

fun update(currentTimeMs: Long) {
    // 상태 변경 감지 로직...
    if (paramsDirty) {
        computeCurrentParams()
        paramsDirty = false
    }
}

// 상태 변경 시 dirty 플래그 설정
fun onWalking(isWalking: Boolean) {
    if (this.isWalking != isWalking) {
        this.isWalking = isWalking
        paramsDirty = true
    }
}
```

또는 더 간단하게, 변경 여부를 먼저 확인한 후에만 copy()를 수행:
```kotlin
private fun computeCurrentParams() {
    // 이전 값과 동일하면 스킵
    val newParams = calculateNewParams()
    if (newParams != currentParams) {
        currentParams = newParams
    }
}
```

**예상 절감**: 초당 최대 180개 -> 거의 0개 단기 객체 생성

---

### 3.3 [즉시 적용 가능] IdleLifeController 미세 표정 업데이트 주기 감소

**현재 코드** (`IdleLifeController.kt` L135~L141):
매 프레임 sin() 계산 (60fps -> 초당 60회)

**개선 방향**:
3000ms 주기 사인파에서 +/-0.04 범위의 미세 변화는 100~200ms 간격으로 업데이트해도 시각적 차이가 없다.

```kotlin
private var lastMicroUpdateTimeMs: Long = 0L
private const val MICRO_UPDATE_INTERVAL_MS = 150L  // 6.7fps로 줄임

private fun updateMicroExpression(currentTimeMs: Long) {
    if (currentTimeMs - lastMicroUpdateTimeMs < MICRO_UPDATE_INTERVAL_MS) return
    lastMicroUpdateTimeMs = currentTimeMs

    val phase = (currentTimeMs % MICRO_EXPR_CYCLE_MS).toFloat() / MICRO_EXPR_CYCLE_MS.toFloat()
    val sineValue = kotlin.math.sin(phase * 2.0 * Math.PI).toFloat()
    microOpennessOffset = sineValue * MICRO_OPENNESS_RANGE
    microHeightOffset = sineValue * MICRO_HEIGHT_RANGE
}
```

**예상 절감**: sin() 호출 60/sec -> 6.7/sec (약 89% 감소)

---

### 3.4 [중간 우선순위] 음악 모드 비주얼라이저 연산 최적화

**현재 코드** (`MusicModeController.kt` L266~L313):
매 프레임 Perlin noise 8회 + 32바 보간 + 양방향 스무딩

**개선 방향 A**: 비주얼라이저 바 업데이트 주기를 30fps로 제한

```kotlin
private var lastBarUpdateTimeMs: Long = 0L
private const val BAR_UPDATE_INTERVAL_MS = 33L  // ~30fps

private fun updateBars(rhythm: RhythmState, deltaTimeMs: Long) {
    val now = System.currentTimeMillis()
    if (now - lastBarUpdateTimeMs < BAR_UPDATE_INTERVAL_MS) return
    lastBarUpdateTimeMs = now
    // ... 기존 로직
}
```

**개선 방향 B**: Perlin noise 결과를 간단한 룩업 테이블로 캐싱

**예상 절감**: Perlin noise 호출 50% 감소, LERP 연산 50% 감소

---

### 3.5 [중간 우선순위] 감정 스파크/성격 감정 빈도에 따른 idle FPS 유지 방해 완화

**현재 상태** (`IdleLifeController.kt`):
- 스파크: 8~20초마다, 1.8초 지속
- 성격: 10~20초마다, 5초 지속
- 이들이 연쇄적으로 발생하면 idle FPS(15fps)로 거의 전환되지 않음

**개선 방향**: MINIMAL/STATIC 레벨이 아닌 경우에도, "미세한 변화만 있는 상태"를 idle로 간주하는 임계값 조정

- FrameRateController에서 `isAnimating` 판단 시 `emotionEngine.isInTransition()`이 빠져 있으므로, 감정 전환 중에도 idle로 판단될 수 있다 (오히려 좋은 점)
- 하지만 스파크/성격 감정이 setEmotion()을 트리거하면 EmotionEngine.isTransitioning=true가 되고, 짧은 시간 내 다시 autoRevert로 또 전환이 발생한다

**구체적 제안**:
1. 스파크 최소 간격을 12초로 올리고 (현재 8초), 성격 감정 최소 간격을 15초로 올린다 (현재 10초)
2. 스파크와 성격 감정이 동시 발생하지 않도록 상호 배제 로직 강화 (현재 `!isSparkActive` 조건이 있지만, 스파크 종료 직후 즉시 성격 감정이 발생할 수 있음)

**예상 절감**: idle FPS 유지 시간 증가 -> 프레임당 전체 연산량 감소

---

### 3.6 [낮은 우선순위] 음악 감지 폴링 최적화

**현재 코드** (`RobotEyeScreen.kt` L267~L276):
1.5초 주기 상시 폴링

**개선 방향**:
- 이벤트 기반 전환: NotificationListenerService에서 음악 상태 변경 시 직접 콜백
- 폴링 간격 확대: 5초 간격으로 변경 (음악 감지 지연 3.5초 증가는 UX에 큰 영향 없음)

```kotlin
delay(5000L)  // 1500L -> 5000L
```

**예상 절감**: AudioManager IPC 호출 빈도 70% 감소

---

### 3.7 [설계 수준] 컨트롤러별 조건부 스킵 도입

**현재 구조**: 모든 컨트롤러가 매 프레임 무조건 호출
**개선 방향**: 각 컨트롤러에 "변화 예정 시점"을 반환하는 API를 추가하여, 변화가 없는 구간에서는 호출 자체를 스킵

```kotlin
// 예시: BlinkController
fun nextEventTimeMs(): Long = nextAutoBlinkTimeMs

// 메인 루프에서:
if (currentTimeMs >= blinkController.nextEventTimeMs() || blinkController.isBlinking()) {
    blinkController.update(currentTimeMs)
}
```

이 방식은 idle 상태에서 실행되는 컨트롤러 수를 7개 -> 2~3개로 줄일 수 있다.

**예상 절감**: idle 상태 프레임당 연산량 50~60% 감소

---

## 4. 코드 레벨 상세 분석

### 4.1 EmotionEngine.kt (441줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L129 | `setEmotion()` 동일 감정 무시 | 효율적 |
| L187-213 | `update()` 매 프레임 호출 | 전환 없으면 경량 |
| L360-378 | `calculateCurrentState()` | 전환 중에만 smoothStep+lerp, 아니면 참조 반환 |
| L417-425 | `lerpColor()` ARGB 보간 | 전환 중 4채널 lerp (8회 연산), 전환 시에만 |
| L436-439 | `smoothStep()` | 단순 산술 (3회 연산), 전환 시에만 |

**결론**: 잘 최적화됨. 전환 없는 idle에서 부하 거의 없음.

---

### 4.2 BlinkController.kt (330줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L94-110 | `update()` 매 프레임 | 상태 머신 분기 1회 (경량) |
| L194-200 | `updateIdle()` | 시간 비교 1회 + 대입 1회 |
| L207-219 | `updateClosing()` | easeIn() = t*t (깜빡임 중에만, ~70ms) |
| L226-239 | `updateOpening()` | easeOut() = 1-(1-t)^2 (깜빡임 중에만, ~130ms) |
| L294-303 | `scheduleNextAutoBlink()` | 나눗셈 + Random (깜빡임 완료 시 1회) |

**결론**: 매우 효율적. 개선 불필요.

---

### 4.3 GazeController.kt (296줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L104-123 | `update()` | deltaTime 클램프 + 누적 + idle 체크 |
| L239-244 | `updateIdleMode()` | 시간 비교 1회 |
| L251-276 | `updateGazeInterpolation()` | arrived=true이면 즉시 반환 (효율적) |
| L256 | 프레임 정규화 | `deltaTimeMs / 16.667f` 매 프레임 부동소수점 나눗셈 1회 |

**참고**: GazeController는 현재 코드에서 직접 사용되지 않을 수 있음 (GazeCompositor로 대체됨). 사용되지 않으면 dead code.

---

### 4.4 GazeCompositor.kt (185줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L94-148 | `composite()` 매 프레임 | 🔴 전체가 항상 실행 |
| L101 | deltaTime 클램프 | OK |
| L109 | tapTarget.weight 감쇠 | 매 프레임 곱셈+뺄셈 (weight>0 시) |
| L113-115 | 5개 레이어 update | weight=0이면 조기 반환 (OK) |
| L121 | **sortedByDescending** | 🔴 매 프레임 리스트 생성+정렬 |
| L137-141 | ADDITIVE 순회 | 5개 요소 순회 (경량) |

---

### 4.5 ExpressionCompositor.kt (51줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L18-50 | `composite()` | 순수 산술. base.copy() 1회. 경량. |

**결론**: 개선 불필요.

---

### 4.6 IdleLifeController.kt (188줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L77-112 | `update()` 매 프레임 | 미세 표정 항상 + 스파크/성격 조건부 |
| L92 | `updateMicroExpression()` **항상** 호출 | 🔴 sin() 매 프레임 |
| L95-101 | 스파크 업데이트 | 시간 비교 (경량) |
| L103-107 | 성격 업데이트 | 시간 비교 (경량) |
| L136 | `currentTimeMs % MICRO_EXPR_CYCLE_MS` | Long modulo (경량) |
| L137 | `kotlin.math.sin(phase * 2.0 * Math.PI)` | 🔴 삼각함수 매 프레임 |

---

### 4.7 MusicModeController.kt (329줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L123-149 | `update()` | 비활성 시 L128에서 조기 반환 (효율적) |
| L128-130 | 비활성 시 `resetOutputs()` + return | 잘 설계됨 |
| L134 | `rhythmEngine.update()` | 🔴 활성 시 Perlin noise x3 + ADSR |
| L145 | `updateSquint()` | 시간 비교 + 비트 감지 (경량) |
| L148 | `updateBars()` | 🔴 활성 시 Perlin noise x8 + 32바 보간 + 스무딩 |
| L158 | `System.currentTimeMillis()` 사용 | 🟡 uptimeMillis가 아닌 wall clock 사용 (일관성 문제) |
| L296-313 | `smoothBars()` | 62회 LERP (활성 시에만) |

**L158 주의사항**: `updateTransition()`에서 `System.currentTimeMillis()`를 사용하지만, 메인 루프는 `SystemClock.uptimeMillis()`를 사용한다. 시간 기준이 다르면 NTP 동기화나 시스템 시간 변경 시 전환 타이밍이 어긋날 수 있다. 배터리 직접 영향은 없지만 버그 가능성이 있다.

---

### 4.8 RhythmSimulationEngine.kt (195줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L72-111 | `update()` | 🔴 Perlin noise x3 + LERP + beatCurve |
| L74 | `SimplePerlinNoise.lerp()` BPM 보간 | 매 프레임 (경량) |
| L77 | `noise1D()` BPM 노이즈 | 매 프레임 Perlin noise #1 |
| L96-97 | `noise1D()` 에너지 노이즈 | 매 프레임 Perlin noise #2 |
| L100-101 | `noise1D()` 스웨이 노이즈 | 매 프레임 Perlin noise #3 |
| L103-110 | RhythmState 생성 | 🟡 매 프레임 data class 생성 |
| L133-139 | `beatCurve()` | ADSR 분기 (경량) |

---

### 4.9 SimplePerlinNoise.kt (38줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L12-16 | PERM 테이블 초기화 | 앱 시작 시 1회 (OK) |
| L24-31 | `noise1D()` | 배열 접근 2회 + fade + grad1D x2 + lerp (효율적) |
| L33 | `fade()` | 6회 곱셈 + 2회 덧셈 (표준 구현) |

**결론**: 구현 자체는 최적. 호출 빈도만 관리 필요.

---

### 4.10 BehaviorController.kt (506줄)

| 라인 | 항목 | 평가 |
|------|------|------|
| L181-196 | `update()` 매 프레임 | 5개 하위 함수 순차 호출 |
| L364-372 | `checkLongAbsence()` | 시간 비교 (경량) |
| L394-428 | `updateAbsenceReactionSequence()` | 시간 비교 + 분기 (경량, 드물게 실행) |
| L433-443 | `updateWristRaiseEmotion()` | 시간 비교 (경량) |
| L449-452 | `updateIdleInterpolation()` | 대입 1회 (사실상 no-op) |
| L457-485 | **`computeCurrentParams()`** | 🟡 매 프레임 data class copy (최대 3회) |
| L298-346 | 특수 행동 판정 | 쿨다운 체크 + Random (드물게 실행, 프레임 루프가 아닌 호출 시에만) |

---

### 4.11 Model 파일 (Emotion.kt, EyeExpression.kt, EyeState.kt)

| 파일 | 라인 | 항목 | 평가 |
|------|------|------|------|
| EyeExpression.kt | L131-143 | `lerpExpression()` | 8개 필드 lerp + smoothStep (전환 시에만) |
| EyeExpression.kt | L131 | 새 EyeExpression 생성 | 전환 시 매 프레임 1개 객체 (수용 가능) |
| Emotion.kt | 전체 | enum 정의 | 런타임 부하 없음 |
| EyeState.kt | 전체 | data class 정의 | 메인 루프에서 매 프레임 1개 생성 (불가피) |

---

## 5. 우선순위별 최적화 로드맵

| 순위 | 제안 | 난이도 | 예상 절감 | 대상 파일 |
|------|------|--------|----------|----------|
| 1 | GazeCompositor 정렬 캐싱 | 낮음 | GC 압력 큰 폭 감소 | GazeCompositor.kt |
| 2 | BehaviorController dirty flag | 낮음 | 초당 180 객체 제거 | BehaviorController.kt |
| 3 | IdleLifeController sin() 주기 감소 | 낮음 | sin() 89% 감소 | IdleLifeController.kt |
| 4 | 음악 비주얼라이저 30fps 제한 | 낮음 | Perlin noise 50% 감소 | MusicModeController.kt |
| 5 | 감정 스파크 간격 확대 | 낮음 | idle FPS 유지 시간 증가 | IdleLifeController.kt |
| 6 | 음악 감지 폴링 5초로 확대 | 극저 | IPC 70% 감소 | RobotEyeScreen.kt |
| 7 | 컨트롤러 조건부 스킵 | 중간 | idle 연산 50-60% 감소 | RobotEyeScreen.kt, 각 컨트롤러 |

---

## 6. 부록: MusicModeController 시간 기준 불일치 (버그 리포트)

**파일**: `MusicModeController.kt` L158, L182, L194
**문제**: `onMusicStarted()`와 `onMusicStopped()`에서 `System.currentTimeMillis()`를 사용하지만, `update()`에 전달되는 `currentTimeMs`는 `SystemClock.uptimeMillis()` 기반이다.

```kotlin
// L158 - System.currentTimeMillis() 사용
enterStartTimeMs = System.currentTimeMillis()

// L182 - updateTransition()에서도 System.currentTimeMillis()
val now = System.currentTimeMillis()
val elapsed = now - enterStartTimeMs
```

`updateTransition()`이 내부적으로 `System.currentTimeMillis()`를 직접 호출하므로 기능적으로는 일관되지만, 메인 루프의 `currentTimeMs`(uptimeMillis 기반)와 혼용되어 혼란을 초래할 수 있다. 또한 `System.currentTimeMillis()`는 시스템 시간 변경(NTP 동기화 등)에 영향을 받아 전환 애니메이션 타이밍이 어긋날 수 있다.

**권장**: `System.currentTimeMillis()` -> `SystemClock.uptimeMillis()`로 통일하거나, `update()`에 전달되는 `currentTimeMs`를 활용하도록 변경.

# 렌더링/UI/전력 레이어 배터리 분석 보고서

> **대상 디바이스**: TicWatch Pro 5 Enduro (466x466 원형 AMOLED, Wear OS 4)
> **문제**: 약 12시간 만에 배터리 방전
> **제약**: 잠금/절전 불가 -- 로봇 눈은 항상 표시되어야 함
> **분석 일시**: 2026-03-30

---

## 1. 현재 상태 요약

### 1.1 EyeRenderer.kt (549줄)
Interactive 모드에서 두 눈을 Compose Canvas에 렌더링하는 핵심 파일.

- **렌더링 요소**: 배경(검정) -> 원형 클리핑 -> 시선 오프셋 -> 글로우(BlurMaskFilter) -> 눈 본체(RoundRect) -> 특수 이펙트(하트/별/X)
- **Paint 캐싱**: `remember`로 `glowPaint`, `bodyPaint` 2개를 캐싱하여 매 프레임 재생성 방지 (양호)
- **BlurMaskFilter**: 매 프레임 `glowPaint`에 새 `BlurMaskFilter` 인스턴스를 생성 (문제)
- **Path 생성**: 하트/별 이펙트 시 매 프레임 `Path` 객체를 `createHeartPath()`, `createStarPath()`로 신규 생성 (문제)
- **클리핑 Path**: 매 프레임 `Path().apply { addOval(...) }`로 원형 클리핑 Path 신규 생성 (문제)
- **리플렉션**: `asAndroidPath()`에서 `getDeclaredField("internalPath")` 리플렉션 사용 (비용 발생)

### 1.2 AmbientEyeRenderer.kt (161줄)
Ambient 모드 전용 간소화 렌더러. 전력 최적화가 잘 되어 있음.

- **글로우 없음**: BlurMaskFilter 미사용 (양호)
- **윤곽선만 표시**: `Stroke(width = 3f)` 스타일로 전력 절약 (양호)
- **특수 이펙트 무시**: 하트/별/X 렌더링 안 함 (양호)
- **번인 보호**: 랜덤 오프셋 적용 (양호)
- **Path 생성**: 매 프레임 원형 클리핑 `Path` 신규 생성 (EyeRenderer와 동일한 문제)

### 1.3 MusicVisualizerRenderer.kt (163줄)
음악 모드 시 하단에 32개 이퀄라이저 바를 오버레이하는 렌더러.

- **Paint 캐싱**: `remember`로 `glowPaint`, `barPaint` 캐싱 (양호)
- **BlurMaskFilter**: 매 프레임 `glowPaint`에 새 `BlurMaskFilter` 생성 (문제)
- **early return**: amplitude가 모두 0이면 즉시 반환 (양호)
- **nativeCanvas 직접 사용**: 32개 바 각각에 글로우 + 본체 = 최대 64회 drawLine 호출 (비용 높음)
- **sqrt 연산**: 매 프레임 바마다 `kotlin.math.sqrt()` 2회 호출 (원형 클리핑 계산, 최대 64회)

### 1.4 RobotEyeScreen.kt (599줄)
모든 컴포넌트를 통합하는 메인 Composable. 프레임 루프와 상태 관리 핵심.

- **메인 프레임 루프**: `LaunchedEffect(Unit)` + `withFrameMillis` + `delay`로 구성
- **프레임 간격 제어**: `FrameRateController.getDelayMs()`로 동적 조절
- **음악 감지 폴링**: `delay(1500L)` 간격으로 `AudioManager.isMusicActive` 폴링 (별도 코루틴)
- **매 프레임 EyeState 생성**: 매 프레임 `EyeState(...)` data class 신규 인스턴스 생성 (GC 부하)
- **ExpressionCompositor.composite()**: 매 프레임 새 Expression 객체 생성
- **isAnimating 판별**: 5개 조건 OR 체크로 idle 전환 판단

### 1.5 PowerProfile.kt (149줄)
배터리 레벨에 따른 5단계 전력 프로필 정의.

| 프로필 | 배터리 | Active FPS | Idle FPS | 글로우 | 애니메이션 |
|--------|--------|-----------|---------|-------|----------|
| FULL_POWER | >50% / 충전 | 60fps (16ms) | 15fps (66ms) | 100% | FULL |
| MODERATE | 20-50% | 30fps (33ms) | 10fps (100ms) | 70% | REDUCED |
| LOW_POWER | 10-20% | 15fps (66ms) | 5fps (200ms) | 40% | MINIMAL |
| CRITICAL | 5-10% | 5fps (200ms) | 5fps (200ms) | 20% | STATIC |
| EMERGENCY | <5% | 1fps (1000ms) | 1fps (1000ms) | 10% | DEAD |

### 1.6 FrameRateController.kt (142줄)
프레임 레이트를 동적으로 조절하는 컨트롤러.

- **3가지 모드**: Ambient (1fps), Active (PowerProfile 기준), Idle (PowerProfile 기준)
- **idle 전환 지연**: 애니메이션 종료 후 2초(idleTransitionDelayMs) 대기 후 idle로 전환
- **withFrameMillis 보정**: 16ms 차감 (`targetInterval - 16L`)

---

## 2. 배터리 소모 원인 분석

### 높은 영향 (RED)

#### RED-1: FULL_POWER 프로필의 60fps가 배터리 50% 이상에서 상시 적용
- **위치**: `PowerProfile.kt` L54 (`activeFrameIntervalMs = 16L`)
- **문제**: 배터리 50% 이상일 때(사용 시간의 전반부 ~6시간) 활성 상태에서 60fps로 렌더링. Wear OS에서 상시 표시(Always-On) 앱이 60fps를 유지하는 것은 과도함. 일반 워치페이스도 30fps 이하를 목표로 함.
- **영향**: CPU/GPU가 초당 60회 렌더 파이프라인을 실행. AMOLED 패널 리프레시도 60Hz 유지.
- **예상 절감**: 60fps -> 30fps 전환 시 렌더링 부하 ~50% 감소

#### RED-2: BlurMaskFilter 매 프레임 재생성 (GPU 셰이더 비용)
- **위치**: `EyeRenderer.kt` L120-127, `MusicVisualizerRenderer.kt` L98-107
- **문제**: `BlurMaskFilter(glowBlurRadius, BlurMaskFilter.Blur.NORMAL)`을 매 프레임 새로 생성. BlurMaskFilter는 GPU에 블러 셰이더를 설정하는 비용이 큰 객체로, 파라미터가 변경되지 않으면 캐싱해야 함.
- **코드**:
  ```kotlin
  // EyeRenderer.kt L122-124 - 매 프레임 실행
  maskFilter = if (eyeState.glowIntensity > 0f) {
      BlurMaskFilter(glowBlurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
  } else { null }
  ```
- **영향**: 글로우가 켜져 있는 동안(대부분의 시간) 매 프레임 GPU 셰이더 재컴파일 가능성. 특히 MusicVisualizerRenderer에서도 동일 패턴 사용.
- **예상 절감**: BlurMaskFilter 캐싱으로 GPU 부하 20-30% 감소 가능

#### RED-3: 음악 모드 시 32개 바 x 2회 draw = 64회 drawLine + 글로우
- **위치**: `MusicVisualizerRenderer.kt` L111-161
- **문제**: 음악 재생 중 매 프레임 최대 64회의 drawLine 호출(32 글로우 + 32 본체). 각 글로우 바에 BlurMaskFilter가 적용되어 있어 GPU 비용이 매우 높음. 이 렌더러는 EyeRenderer 위에 추가로 오버레이되므로 총 렌더링 비용이 거의 2배.
- **영향**: 음악 감상 중 배터리 소모 급증
- **예상 절감**: 바 개수 축소(32 -> 16) + 글로우 제거로 50% 이상 절감

#### RED-4: Idle 전환 지연 2초 + isAnimating 조건의 과도한 민감성
- **위치**: `FrameRateController.kt` L44 (`idleTransitionDelayMs = 2000L`), `RobotEyeScreen.kt` L480-485
- **문제**: `isAnimating` 판별 조건:
  ```kotlin
  val isAnimating = blinkProgress > 0f ||
      !gazeCompositor.hasArrived() ||
      isDizzyActive ||
      bounceAnimatable.isRunning ||
      musicModeController.transitionProgress > 0f
  ```
  - `gazeCompositor.hasArrived()`는 시선이 완벽히 목표에 도달해야 false. 미세한 센서 노이즈로 인한 틸트 변화만으로도 시선이 계속 "이동 중"으로 판정됨.
  - `blinkProgress > 0f`는 자동 깜빡임(약 3-5초 간격)이 발생할 때마다 active 상태 트리거.
  - 결과적으로 시스템이 거의 항상 active 상태(60fps/30fps)에 머무르고, idle(15fps/10fps)로 전환되는 시간이 극히 적음.
- **영향**: idle 프레임레이트로 떨어질 기회가 거의 없어 상시 높은 FPS 유지
- **예상 절감**: idle 전환 조건 완화 + 지연 축소(2s -> 0.5s)로 평균 FPS 40-50% 감소 가능

#### RED-5: Interactive 모드 Idle FPS가 여전히 높음 (15fps at >50%)
- **위치**: `PowerProfile.kt` L55 (`idleFrameIntervalMs = 66L`)
- **문제**: 아무 애니메이션도 없는 정적 상태에서도 15fps(66ms)로 렌더링. 눈이 정적이면 1-5fps면 충분. 특히 RED-4와 결합하면, idle로 잘 전환되지도 않는데 idle FPS 자체도 높음.
- **영향**: 정적 상태에서도 불필요한 렌더링 반복
- **예상 절감**: idle FPS를 5fps로 낮추면 정적 상태 렌더링 비용 ~67% 감소

### 중간 영향 (YELLOW)

#### YELLOW-1: 매 프레임 Path 객체 신규 생성 (GC 부하)
- **위치**: `EyeRenderer.kt` L106-108 (클리핑 Path), L368 (하트 Path), L424-448 (별 Path 2개)
- **문제**:
  ```kotlin
  // 매 프레임 실행
  val clipCirclePath = Path().apply {
      addOval(Rect(...))
  }
  ```
  원형 클리핑 Path는 화면 크기가 변하지 않으므로 캐싱 가능. 하트/별 이펙트의 Path도 위치가 같으면 캐싱 가능.
- **영향**: Kotlin/JVM의 GC 부하 증가. 60fps에서 초당 60개의 Path 객체(+ 이펙트 시 추가)가 생성되고 바로 GC 대상이 됨. GC pause는 프레임 드랍을 유발하여 체감 성능도 저하.
- **예상 절감**: Path 캐싱으로 GC 부하 감소 (배터리 영향은 간접적, CPU 부하 5-10% 감소)

#### YELLOW-2: 매 프레임 EyeState data class 인스턴스 생성
- **위치**: `RobotEyeScreen.kt` L509-521
- **문제**: 매 프레임 `EyeState(...)` 신규 인스턴스를 생성. 이 객체는 여러 하위 필드를 포함하며 `ExpressionCompositor.composite()`도 매 프레임 새 Expression을 반환. Compose의 `mutableStateOf`에 새 객체를 대입하면 리컴포지션이 트리거됨.
- **영향**: 매 프레임 data class 생성 + 비교 + 리컴포지션 비용. 60fps에서 초당 60회.
- **예상 절감**: 변경 감지 후 대입하거나 mutableState를 세분화하면 불필요한 리컴포지션 방지 가능

#### YELLOW-3: nativeCanvas 직접 접근 패턴의 하드웨어 가속 우회
- **위치**: `EyeRenderer.kt` L328-331, `MusicVisualizerRenderer.kt` L147-151
- **문제**: `drawContext.canvas.nativeCanvas.drawRoundRect(...)` 패턴으로 Android native Canvas에 직접 접근. BlurMaskFilter는 하드웨어 가속 레이어에서 일부 비효율적으로 처리되거나 소프트웨어 렌더링으로 폴백될 수 있음 (Android 버전/GPU에 따라 다름).
- **영향**: 소프트웨어 렌더링 폴백 시 CPU 부하 급증

#### YELLOW-4: MusicVisualizerRenderer의 sqrt 연산 반복
- **위치**: `MusicVisualizerRenderer.kt` L129-137
- **문제**: 32개 바 각각에 대해 `kotlin.math.sqrt()` 2회 = 매 프레임 최대 64회 sqrt 호출. 원형 클리핑 계산인데, 바의 X 좌표는 고정이므로 프레임 간 캐싱 가능.
- **영향**: CPU 부하 (FPU 연산). 절대적 비용은 크지 않으나 60fps에서 누적됨.

#### YELLOW-5: 클리핑 Path를 AmbientEyeRenderer에서도 매 프레임 생성
- **위치**: `AmbientEyeRenderer.kt` L63-65
- **문제**: Ambient 모드는 1fps이므로 영향이 작지만, 동일한 Path 재생성 패턴이 존재.
- **영향**: 낮음 (1fps이므로 초당 1회)

### 낮은 영향 (GREEN)

#### GREEN-1: 리플렉션 기반 Path 변환
- **위치**: `EyeRenderer.kt` L539-548
- **문제**: `getDeclaredField("internalPath")` 리플렉션. 하트 이펙트 활성 시에만 호출.
- **영향**: 하트 이펙트는 더블탭 시 일시적이므로 전체 배터리 영향 미미

#### GREEN-2: 음악 감지 폴링
- **위치**: `RobotEyeScreen.kt` L267-277
- **문제**: 1.5초 간격 `AudioManager.isMusicActive` 폴링. 비용 자체는 낮으나 더 효율적인 방법(BroadcastReceiver) 존재.
- **영향**: 매우 낮음

#### GREEN-3: 로깅 오버헤드
- **위치**: 전 파일에 걸쳐 `WatchAiboLogger.d/i` 호출 다수
- **문제**: 프레임 루프 내부에서 이펙트 변경 등 로깅. 프로덕션에서 DEBUG 레벨이면 I/O 비용.
- **영향**: 낮음 (조건부 호출이므로 매 프레임은 아님)

---

## 3. 최적화 제안

### 3.1 [RED-1] Active FPS를 30fps로 제한 (예상 절감: 높음)

**현재 코드** (`PowerProfile.kt` L54):
```kotlin
val FULL_POWER = PowerProfile(
    activeFrameIntervalMs = 16L,   // 60fps
    idleFrameIntervalMs = 66L,     // 15fps
    ...
)
```

**개선 방향**:
```kotlin
val FULL_POWER = PowerProfile(
    activeFrameIntervalMs = 33L,   // 30fps (Wear OS 권장 상한)
    idleFrameIntervalMs = 200L,    // 5fps (정적 상태에 충분)
    ...
)
```

**근거**: Wear OS에서 60fps는 게임 수준이며, 눈 애니메이션은 30fps에서도 충분히 부드러움. Google의 Wear OS 개발 가이드도 배터리 수명을 위해 30fps 이하를 권장.

**예상 효과**: 배터리 50% 이상 구간(~6시간)에서 렌더링 부하 50% 감소. 전체 배터리 수명 20-30% 연장.

### 3.2 [RED-2] BlurMaskFilter 캐싱 (예상 절감: 중간~높음)

**현재 코드** (`EyeRenderer.kt` L120-127):
```kotlin
// 매 프레임 실행
val glowBlurRadius = DEFAULT_GLOW_BLUR_RADIUS * eyeState.glowIntensity
glowPaint.asFrameworkPaint().apply {
    maskFilter = BlurMaskFilter(glowBlurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
}
```

**개선 방향**:
```kotlin
// remember 블록에서 캐싱
var cachedBlurRadius = remember { mutableFloatStateOf(-1f) }
var cachedBlurFilter = remember { mutableStateOf<BlurMaskFilter?>(null) }

// 프레임 루프에서 조건부 생성
val glowBlurRadius = DEFAULT_GLOW_BLUR_RADIUS * eyeState.glowIntensity
if (glowBlurRadius != cachedBlurRadius.floatValue) {
    cachedBlurRadius.floatValue = glowBlurRadius
    cachedBlurFilter.value = BlurMaskFilter(glowBlurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
}
glowPaint.asFrameworkPaint().maskFilter = cachedBlurFilter.value
```

**예상 효과**: glowIntensity가 변하지 않는 프레임(대부분)에서 BlurMaskFilter 재생성 방지. GPU 셰이더 설정 비용 절감.

### 3.3 [RED-3] 음악 비주얼라이저 최적화 (예상 절감: 중간)

**현재**: 32개 바 x (글로우 + 본체) = 최대 64회 draw 호출 + BlurMaskFilter

**개선 방향**:
1. **바 개수 축소**: 32 -> 16개 (시각적 차이 미미, 원형 466px 화면에서 32개는 과밀)
2. **글로우 제거 또는 조건부**: 배터리 50% 이하에서 글로우 비활성. 또는 글로우 바를 하나의 Path로 묶어 단일 draw 호출로 변환.
3. **sqrt 캐싱**: 바의 X 좌표가 고정이므로 원형 경계 Y값을 프레임 간 캐싱.
4. **배터리 프로필 연동**: MODERATE 이하에서 비주얼라이저 자동 비활성화.

**예상 효과**: 음악 모드 렌더링 비용 50-70% 감소.

### 3.4 [RED-4] Idle 전환 로직 개선 (예상 절감: 높음)

**현재 문제**: `gazeCompositor.hasArrived()`가 센서 노이즈로 거의 항상 false.

**개선 방향**:
1. **idle 판별에서 시선 이동 제외**: 시선 이동은 시각적 변화가 미미하므로 idle 판별에서 제외하거나, 임계값 기반으로 "큰 시선 이동"만 active로 판정.
2. **깜빡임을 idle 판별에서 제외**: 자동 깜빡임은 예측 가능하므로 해당 프레임만 active로 짧게 처리.
3. **idle 전환 지연 축소**: 2000ms -> 500ms.
4. **2단계 idle**: idle-low(10fps) -> idle-deep(2fps) 추가.

```kotlin
// 개선안
val isAnimating = isDizzyActive ||
    bounceAnimatable.isRunning ||
    musicModeController.transitionProgress > 0f ||
    (blinkProgress > 0f && blinkProgress < 0.95f) // 깜빡임 중간만
// 시선 이동은 isAnimating에서 제외 (시각 변화 미미)
```

**예상 효과**: 평상시(눈이 정적) idle FPS 유지 시간이 80%+ 증가. 평균 FPS 대폭 감소.

### 3.5 [RED-5] Idle FPS 대폭 감소 (예상 절감: 중간)

**현재**: FULL_POWER idle = 15fps, MODERATE idle = 10fps

**개선 방향**:
- FULL_POWER idle: 15fps -> 5fps (200ms)
- MODERATE idle: 10fps -> 3fps (333ms)
- 정적 상태가 5초 이상 지속되면 추가로 1-2fps까지 감소

### 3.6 [YELLOW-1] Path 객체 캐싱 (예상 절감: 낮음~중간)

**현재** (`EyeRenderer.kt` L106-108):
```kotlin
// 매 프레임 신규 생성
val clipCirclePath = Path().apply {
    addOval(Rect(centerX - radius, centerY - radius, centerX + radius, centerY + radius))
}
```

**개선 방향**: `remember`로 캐싱하고 화면 크기 변경 시에만 재생성.
```kotlin
val clipCirclePath = remember { Path() }
// Canvas 내에서:
clipCirclePath.reset()
clipCirclePath.addOval(...)
```
또는 더 좋은 방법으로 `drawIntoCanvas` + `clipRect`/`clipOval`을 사용하면 Path 생성 자체가 불필요.

### 3.7 [YELLOW-2] EyeState 변경 감지 최적화 (예상 절감: 낮음)

**현재**: 매 프레임 `eyeState = EyeState(...)` 무조건 대입 -> Compose 리컴포지션 트리거.

**개선 방향**: 상태 변경 여부를 먼저 확인하고, 변경 시에만 대입. 또는 EyeState를 세분화된 mutableState로 분리.

### 3.8 [추가 제안] Ambient 모드 적극 활용

**현재**: Ambient 모드는 시스템이 자동 전환할 때만 진입 (사용자가 화면을 내리면).

**개선 방향**:
1. **착용 중 + 정적 상태 지속 5분 이상**: 자체적으로 "pseudo-ambient" 모드 진입 (글로우 끄기 + 윤곽선만 + 5fps).
2. **화면 밝기 동적 조절**: `brightnessMultiplier`가 정의되어 있으나 실제 적용 코드가 보이지 않음. 이를 실제 `WindowManager.LayoutParams.screenBrightness`에 연동하면 AMOLED 전력 절감.

### 3.9 [추가 제안] 글로우 효과 경량화

**현재**: BlurMaskFilter(28px 반경) + nativeCanvas 직접 접근.

**개선 방향**:
1. **프리렌더링**: 글로우 형태를 Bitmap으로 한 번 렌더링 후 캐싱. 색상/크기 변경 시에만 재생성.
2. **간소화된 글로우**: BlurMaskFilter 대신 반투명 확대 RoundRect로 시뮬레이션 (2-3겹 반투명 RoundRect).
3. **글로우 비활성 옵션**: 사용자 설정으로 글로우 끄기 가능하게.

---

## 4. 코드 레벨 상세 분석

### 4.1 EyeRenderer.kt

| 라인 | 문제 유형 | 설명 |
|------|----------|------|
| L106-108 | 매 프레임 객체 생성 | `Path().apply { addOval(...) }` 원형 클리핑 Path 매 프레임 신규 생성 |
| L120-127 | GPU 비용 | `BlurMaskFilter` 매 프레임 신규 생성. glowIntensity가 바뀌지 않으면 캐싱해야 함 |
| L122 | 불필요한 계산 | `glowBlurRadius.coerceAtLeast(1f)` 매 프레임 계산 (값 변화 드묾) |
| L368 | 매 프레임 객체 생성 | `createHeartPath()` 하트 이펙트 시 매 프레임 Path 신규 생성 |
| L424-448 | 매 프레임 객체 생성 | `createStarPath()` 2회 호출 (별 + 별 테두리). 매 프레임 Path 2개 신규 생성 |
| L440-448 | 불필요한 이중 렌더링 | 별 테두리를 별도 Path로 1.1x 크기로 재생성. 단일 Path + Stroke로 대체 가능 |
| L539-548 | 리플렉션 비용 | `getDeclaredField("internalPath")` 리플렉션. 반환값 캐싱 불가 (Path 내용이 변함) |

### 4.2 AmbientEyeRenderer.kt

| 라인 | 문제 유형 | 설명 |
|------|----------|------|
| L63-65 | 매 프레임 객체 생성 | 원형 클리핑 Path 신규 생성 (1fps이므로 영향 미미) |
| - | 양호 | 글로우 없음, 윤곽선만, 특수 이펙트 무시. 전력 최적화 우수. |

### 4.3 MusicVisualizerRenderer.kt

| 라인 | 문제 유형 | 설명 |
|------|----------|------|
| L98-107 | GPU 비용 | `BlurMaskFilter` 매 프레임 신규 생성 (EyeRenderer와 동일) |
| L111-161 | 높은 draw 호출 수 | 최대 64회 drawLine (32 글로우 + 32 본체). 각 글로우에 BlurMaskFilter 적용 |
| L129-137 | 반복 연산 | `kotlin.math.sqrt()` 매 프레임 바당 2회, 최대 64회. X 좌표 고정이므로 캐싱 가능 |
| L89 | dp->px 변환 반복 | `GLOW_BLUR_RADIUS_DP.dp.toPx()` 매 프레임 계산 (값 불변, 캐싱 가능) |

### 4.4 RobotEyeScreen.kt

| 라인 | 문제 유형 | 설명 |
|------|----------|------|
| L298-529 | 프레임 루프 전체 | `while(true)` + `withFrameMillis`로 상시 실행. 절전 모드에서도 루프 자체는 돌아감 |
| L313-315 | 미완성 절전 | `isScreenSleeping` 시 `EyeState()` 생성 + 대입 (불필요한 객체 생성. 단순 return만 하면 됨) |
| L480-485 | 과도한 active 판정 | `gazeCompositor.hasArrived()` 센서 노이즈에 민감 -> 거의 항상 active |
| L509-521 | 매 프레임 객체 생성 | `EyeState(...)` data class 매 프레임 신규 생성. Compose 리컴포지션 트리거 |
| L269-276 | 불필요한 폴링 | `AudioManager.isMusicActive` 1.5초 폴링 (BroadcastReceiver로 대체 가능) |
| L524-528 | 비효율적 delay | `delay(delayMs)` 후 `withFrameMillis` 호출. delay + withFrameMillis 합산 시간이 의도보다 길어질 수 있음 |

### 4.5 PowerProfile.kt

| 라인 | 문제 유형 | 설명 |
|------|----------|------|
| L54 | 과도한 FPS | `activeFrameIntervalMs = 16L` (60fps). Wear OS 상시 표시에 과도 |
| L55 | 높은 idle FPS | `idleFrameIntervalMs = 66L` (15fps). 정적 상태에 과도 |
| L63 | 미활용 설정 | `brightnessMultiplier = 1.0f` 정의되어 있으나 실제 화면 밝기 제어 코드 부재 |

### 4.6 FrameRateController.kt

| 라인 | 문제 유형 | 설명 |
|------|----------|------|
| L44 | 긴 idle 전환 지연 | `idleTransitionDelayMs = 2000L`. RED-4와 결합 시 idle 전환이 거의 발생하지 않음 |
| L56 | 하한 강제 | `activeIntervalMs = profile.activeFrameIntervalMs.coerceAtLeast(16L)`. 16ms(60fps) 하한이 있어 CRITICAL 프로필의 200ms도 16ms 미만으로는 못 내림 (현재 문제없으나 향후 1fps 이하 프로필 추가 시 제한) |
| L121 | 보정 부정확 | `targetInterval - 16L` 고정 차감. withFrameMillis의 실제 소비 시간은 16ms가 아닐 수 있음 (렌더링 부하에 따라 변동) |

---

## 5. 종합 우선순위 및 예상 효과

| 순위 | 항목 | 난이도 | 예상 배터리 절감 |
|------|------|-------|----------------|
| 1 | RED-1: Active FPS 60->30 | 매우 쉬움 (상수 1개 변경) | 15-25% |
| 2 | RED-4: Idle 전환 로직 개선 | 중간 | 15-20% |
| 3 | RED-5: Idle FPS 15->5 | 매우 쉬움 (상수 1개 변경) | 10-15% |
| 4 | RED-2: BlurMaskFilter 캐싱 | 쉬움 | 5-10% |
| 5 | RED-3: 비주얼라이저 경량화 | 중간 | 5-10% (음악 모드 시) |
| 6 | YELLOW-1: Path 캐싱 | 쉬움 | 3-5% |
| 7 | YELLOW-2: EyeState 변경 감지 | 중간 | 2-3% |
| 8 | 추가-3.8: pseudo-ambient 도입 | 높음 | 10-20% (장기 정적 시) |
| 9 | 추가-3.9: 글로우 프리렌더링 | 높음 | 5-10% |

> **1-3번만 적용해도 배터리 수명 40-60% 연장 가능 (12시간 -> 17-19시간 예상)**
> 1-5번 모두 적용 시 50-80% 연장 가능 (12시간 -> 18-22시간 예상)

---

## 6. 핵심 결론

**12시간 방전의 주요 원인은 FPS가 과도하게 높고, idle 전환이 거의 일어나지 않는 구조적 문제입니다.**

1. **FULL_POWER에서 active 60fps + idle 15fps**: Wear OS 상시 표시 앱에 60fps는 과도. 30fps로도 로봇 눈 애니메이션은 부드러움.
2. **idle 전환이 사실상 작동하지 않음**: 센서 노이즈 -> 시선 미도달 -> 항상 active 판정 -> 항상 60fps.
3. **BlurMaskFilter 매 프레임 재생성**: GPU 셰이더 비용이 높은 객체를 캐싱하지 않음.
4. **brightnessMultiplier 미활용**: 정의만 되어 있고 실제 화면 밝기에 연동되지 않음.

**가장 빠르고 효과적인 조치**: `PowerProfile.kt`의 상수 2개 변경(active 16->33, idle 66->200) + `RobotEyeScreen.kt`의 isAnimating 조건에서 gazeCompositor 제외. 이 3줄 변경으로 배터리 수명이 40%+ 연장될 수 있음.

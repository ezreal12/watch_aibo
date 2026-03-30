# Wear OS 배터리 최적화 베스트 프랙티스 조사 보고서

> **대상 디바이스**: TicWatch Pro 5 Enduro (Wear OS 4, API 33, Snapdragon W5+ Gen 1)
> **컨텍스트**: 커스텀 런처에서 네온 로봇 눈 애니메이션 상시 표시, 현재 약 12시간 배터리 수명
> **목표**: 24시간 이상 배터리 유지
> **조사일**: 2026-03-30

---

## 1. Wear OS 공식 가이드라인

### 1.1 Ambient Mode 권장 사항

Google 공식 문서(developer.android.com/training/wearables/always-on)에서 제시하는 핵심 원칙:

| 이벤트 | 배터리 영향 | 완화 방법 |
|--------|-----------|----------|
| 네트워크 접근 (LTE/Wi-Fi) | **매우 높음** | 충전 중일 때로 지연 |
| 화면 ON + Interactive 모드 | **높음** | Ambient 모드(Always-On) 활용 |
| GPS 센서 접근 | **높음** | 사용자 요청 시에만 |
| 높은 CPU 사용률 | **높음** | Jetpack Compose flow 소비 |
| 심박수 센서 | **중간** | Health Services 또는 콜백 시에만 깨움 |
| Bluetooth 장치 접근 | **중간** | 세션을 짧게 유지 |

#### Ambient Mode 핵심 API

```kotlin
// Horologist AmbientAware (현재 권장 API)
AmbientAware(lifecycle = LocalLifecycleOwner.current.lifecycle) { ambientState ->
    when (ambientState) {
        is AmbientState.Ambient -> {
            // 저전력 UI: 단색, 최소 픽셀, 1분당 1회 업데이트
        }
        is AmbientState.Interactive -> {
            // 풀 UI: 네온 컬러, 애니메이션, 30fps
        }
    }
}
```

- `AmbientLifecycleObserver` + `AmbientLifecycleCallback` 사용
- 콜백: `onEnterAmbient()`, `onExitAmbient()`, `onUpdateAmbient()` (분당 1회)
- `AmbientDetails`에 `deviceHasLowBitAmbient`와 `burnInProtectionRequired` 정보 포함
- **Wear OS 6**: "Force Global AOD Experience" - 마지막 앱이 resumed 상태로 ambient에서도 표시

#### FLAG_KEEP_SCREEN_ON vs Ambient Mode

| 방식 | 특성 | 배터리 영향 |
|------|------|-----------|
| `FLAG_KEEP_SCREEN_ON` | Interactive 상태 유지, 풀 밝기 | **심각** - Google: "Use with extreme caution" |
| Ambient Mode | 저전력으로 계속 표시 | **효율적** - 분당 1회 업데이트 |

**결론**: 상시 표시가 필요한 경우 반드시 Ambient Mode를 활용해야 함.

### 1.2 Always-On Display 최적화 규칙

#### OPR (On-Pixel Ratio) 제한

- **Ambient 모드에서 15% 이하**의 픽셀만 켜야 함 (Wear OS App Quality 요구사항)
- Google Play Store에서 15% 초과 시 **앱 거부** 가능
- Samsung WFS(Watch Face Studio)에서도 15% OPR 경고 제공

#### Ambient 모드 디자인 규칙

1. **5% 이하**의 화면 픽셀만 점등 (YouTube 공식 가이드 권장)
2. 고체 색상 블록 회피 (번인 방지)
3. 분당 1회만 화면 업데이트
4. 비트맵 필터링 비활성화 (`Paint.setFilterBitmap(false)`)
5. 흰색/밝은 색상 대신 단색 아웃라인 사용

---

## 2. OLED 디스플레이 최적화

### 2.1 색상별 전력 소모 차이

OLED 디스플레이에서 색상은 전력 소모에 직접적 영향을 미침. 연구 결과(MobiCom 2016, Google Android Dev Summit):

#### 색상별 전력 비율 (상대값)

| 색상 | 상대 전력 | 비고 |
|------|----------|------|
| 검정 (#000000) | **0** (꺼짐) | 전류 0mA |
| 빨강 | **1x** (기준) | 가장 효율적인 색상 |
| 초록 | **~1x** | 빨강과 유사 |
| 파랑 | **~3.5x** | 가장 비효율적 (빨강 대비 3.5배) |
| 흰색 | **~5.5x** | R+G+B 모두 점등 |
| 시안 (Cyan) | **~4.5x** | G+B 조합으로 높은 전력 |

**핵심 발견**: R:G:B 전력 비율은 대략 **1:1:3.5**

#### APL(Average Picture Level)별 OLED 전력 소모 (스마트폰 기준 참고)

| 시나리오 | APL | OLED 전력 (mW) | LCD 전력 (mW) | 절감률 |
|---------|-----|----------------|---------------|--------|
| 시스템 메뉴 (다크) | 5% | 180 | 650 | **72%** |
| 비디오 재생 (평균) | 25% | 420 | 680 | 38% |
| 소셜 앱 (밝은) | 60% | 750 | 700 | -7% |
| 순수 흰색 | 100% | 1150 | 720 | -59% |

**APL 50% 이하에서 OLED가 압도적으로 효율적**

### 2.2 검정 배경 활용 전략

- 검은 픽셀 = 완전 꺼짐 = 전력 0
- 순수 검정(#000000)과 다크 그레이(#1A1A1A) 간 배터리 차이는 미미
- AOD 모드에서 순수 검정 배경 + 2nit 밝기 = **약 5mW** (워치 디스플레이 기준)

#### Watch Aibo 적용 전략

| 모드 | 배경 | 네온 색상 | OPR 목표 |
|------|------|----------|---------|
| Interactive | 검정 (#000000) | 네온 시안/초록/빨강 | 15-25% |
| Ambient | 검정 (#000000) | 단색 흰/회색 아웃라인 | **5% 이하** |
| 저전력 | 검정 (#000000) | 최소 흰색 도트만 | **2% 이하** |

### 2.3 밝기 제어

- 밝기 400nit -> 1000nit 시 디스플레이 전류 **약 2.1배** 증가
- 디스플레이 모듈은 전체 배터리 소모의 **35-55%** 차지
- **권장**: Ambient 모드에서 밝기를 최소값으로 설정
- 자동 밝기 비활성화 고려 (센서 polling도 전력 소모)

### 2.4 색상 최적화 권장사항

Watch Aibo 네온 로봇 눈에 적용:

1. **파란색 최소화**: 네온 시안(#00FFFF)은 G+B로 매우 비효율적 -> 네온 그린(#00FF00)이나 네온 레드(#FF0000)가 훨씬 효율적
2. **글로우 효과 제한**: 밝은 픽셀 수를 최소화하는 것이 핵심
3. **Ambient에서 컬러 -> 단색**: Ambient 모드에서는 흰색 아웃라인만 사용
4. **배터리 잔량 기반 색상 전환**: 배터리 부족 시 더 어두운/빨간 색상으로 전환

---

## 3. 프레임레이트 권장값

### 3.1 Interactive 모드 권장 FPS

| FPS | 사용 시나리오 | 배터리 영향 | 참조 |
|-----|------------|-----------|------|
| **60fps** | 사용자 터치 직후, 스크롤 | 높음 | 시스템 기본 |
| **30fps** | 일반 애니메이션 | **권장** | Google 공식: "Most animations look fluid at 30fps" |
| **15fps** | 간단한 애니메이션 | 낮음 | WFF(Watch Face Format) 최대 제한 |
| **10fps** | 배경 효과 | 매우 낮음 | 상시 표시 앱 권장 |

**Google 공식 권장: "Avoid running animations at a higher frame rate than 30fps"**

### 3.2 Ambient 모드 권장 FPS

| FPS | 설명 |
|-----|------|
| **1/60 fps** (분당 1회) | 표준 Ambient 업데이트 (`onUpdateAmbient()`) |
| **0fps** | 정적 이미지 (가장 효율적) |

Ambient 모드에서는 **절대로 연속 애니메이션을 실행하지 말 것**.

### 3.3 상태별 적응형 FPS 전략

Watch Aibo에 적용 가능한 적응형 FPS 전략:

```
상태 전이 다이어그램:

[사용자 터치/상호작용]
  -> Interactive 모드 (30fps, 풀 네온 애니메이션)
  -> 5-10초 후 감속 (15fps, 느린 애니메이션)
  -> 30초 후 대기 (10fps, 미세한 움직임만)
  -> 화면 어두워짐 (5fps, 호흡 효과만)
  -> Ambient 진입 (1/60fps, 정적 아웃라인)

[손목 올리기/탭]
  -> Interactive 모드로 즉시 복귀
```

#### 구현 참고 (ComposeOClock 오픈소스)

```kotlin
// 적응형 프레임레이트 - ComposeOClock 패턴
// 최대 60fps, 상태에 따라 자동 조절
// Compose 내장 rememberInfiniteTransition()이 커스텀 대비 28.7% CPU 감소
```

### 3.4 CPU 수면 허용

Google 공식: "Even a blinking colon uses battery power with every blink"

- 애니메이션 사이에 CPU가 수면할 수 있도록 허용
- `delay()`를 사용하여 의도적으로 프레임 건너뛰기
- Render 메서드 내에서 최소한의 작업만 수행

---

## 4. 센서/서비스 최적화

### 4.1 센서 샘플링 전략

#### 센서별 배터리 영향과 권장 샘플링

| 센서 | 배터리 영향 | Watch Aibo 용도 | 권장 주기 |
|------|-----------|---------------|----------|
| 가속도계 | 낮음~중간 | 틸트 감지, 제스처 | 50Hz (기본), 비활성 시 해제 |
| 자이로스코프 | 중간 | 회전 감지 | **필요할 때만** 등록, 즉시 해제 |
| 심박수 | 중간 | 감정 모듈레이션 | 5초 간격 샘플링 |
| Off-Body | **매우 낮음** | 착용 감지 | 하드웨어 기반, 상시 OK |
| GPS | **매우 높음** | 미사용 | 절대 사용 금지 |

#### 핵심 규칙

1. **사용 후 즉시 해제**: `sensorManager.unregisterListener()` 반드시 호출
2. **배경 센서 제한**: Wear OS가 백그라운드 센서 데이터 수집을 자동 throttle
3. **Health Services 사용 권장**: 직접 SensorManager 대신 Health Services가 배치 처리로 더 효율적
4. **TYPE_ROTATION_VECTOR 사용**: 가속도계+자이로 대신 -> 하드웨어 퓨전으로 **CPU 33% 절감**

```bash
# 센서 사용 상태 확인
adb shell dumpsys sensorservice
```

### 4.2 서비스 라이프사이클 관리

#### Wear OS 백그라운드 제한

- **App Standby Mode**: 미사용 앱의 백그라운드 작업 제한
- **Battery Optimization**: Wake Lock 및 고빈도 센서 접근 제한
- **Foreground Service**: 지속적 작업에는 Foreground Service + 알림 필요
- **WorkManager**: 주기적 작업에 적합 (배터리 효율적 스케줄링)

#### Watch Aibo 서비스 전략

```
[포그라운드 서비스]
  - 커스텀 런처 Activity (항상 활성)
  - 센서 리스너는 Activity 생명주기에 바인딩

[비활성 시]
  - Ambient 모드: 센서 모두 해제
  - 배터리 부족 시: 센서 완전 중지

[충전 중]
  - 풀 센서 + 풀 FPS 허용
  - 데이터 동기화 수행
```

### 4.3 Data Layer API 최적화

- 각 전송은 전력을 소모하며 앱을 깨움
- 상태 변화만 전송 (빈번한 업데이트 대신)
- UI 업데이트에 필요한 변화만 전송
- `WearableListenerService` 대신 상태 기반 접근

---

## 5. Compose Wear OS 최적화

### 5.1 리컴포지션 최적화

#### 불필요한 리컴포지션의 원인

1. 읽는 State가 변경될 때
2. Composable 함수의 파라미터가 변경될 때
3. Lambda/함수 참조가 변경될 때

#### 최적화 기법

**1. `remember`와 `derivedStateOf` 활용**

```kotlin
@Composable
fun RobotEyeStatus(bpm: Int) {
    // 불필요한 리컴포지션 방지
    val emotionState by remember(bpm) {
        derivedStateOf {
            when {
                bpm > 100 -> EmotionState.Excited
                bpm > 70 -> EmotionState.Normal
                else -> EmotionState.Calm
            }
        }
    }
    // emotionState가 실제로 변할 때만 리컴포지션
}
```

**2. 비싼 연산을 Composable 밖으로 호이스팅**

```kotlin
// BAD: 매 리컴포지션마다 Path 생성
@Composable
fun EyeShape() {
    Canvas(modifier) {
        val path = Path() // 매번 할당!
        path.moveTo(...)
    }
}

// GOOD: remember로 캐싱
@Composable
fun EyeShape() {
    val path = remember { Path() }
    Canvas(modifier) {
        path.reset()
        path.moveTo(...)
    }
}
```

**3. Modifier.graphicsLayer로 draw phase만 변경**

```kotlin
// 리컴포지션 없이 시각적 변환만 수행
Modifier.graphicsLayer {
    alpha = animatedAlpha.value    // draw phase에서만 실행
    scaleX = animatedScale.value   // composition/layout 건너뜀
    translationY = offset.value
}
```

**4. State 읽기 지연 (Lambda 패턴)**

```kotlin
// BAD: SnackDetail이 매번 리컴포지션
@Composable
fun EyePosition(offsetY: Int) {
    Column(modifier = Modifier.offset(y = offsetY.dp)) { ... }
}

// GOOD: draw/layout phase에서만 읽음
@Composable
fun EyePosition(offsetProvider: () -> Int) {
    Column(
        modifier = Modifier.offset { IntOffset(0, offsetProvider()) }
    ) { ... }
}
```

### 5.2 불필요한 렌더링 방지

#### Compose 3단계 이해

| 단계 | 설명 | 비용 |
|------|------|------|
| **Composition** | 무엇을 표시할지 결정 | **가장 높음** |
| **Layout** | 어디에 표시할지 결정 | 중간 |
| **Drawing** | 어떻게 그릴지 결정 | 낮음 |

**원칙: 가능하면 Drawing phase에서만 변경이 일어나도록 설계**

#### 애니메이션 API 효율성 비교

| API | CPU 감소 | 메모리 감소 | 에너지 효율 | 권장 |
|-----|---------|-----------|-----------|------|
| `rememberInfiniteTransition()` | **28.7%** | **36.4%** | 높음 | **강력 권장** |
| `AnimatedVisibility` | - | - | **41.3% 절감** | 나타남/사라짐에 사용 |
| 커스텀 `LaunchedEffect + withFrameMillis` | 기준 | 기준 | 기준 | 세밀한 제어 필요 시만 |

#### 안티패턴과 해결책

| 안티패턴 | 문제 | 해결책 |
|---------|------|--------|
| `Canvas` 내 객체 할당 | GC 빈발, 전력 낭비 | `remember`로 외부 캐싱 |
| 전체 화면 `invalidate()` | 불필요한 전체 리드로 | 부분 영역만 갱신 |
| 불안정(Unstable) 클래스 파라미터 | 항상 리컴포지션 | `@Stable` 또는 `@Immutable` 어노테이션 |
| 매번 새 Lambda 생성 | 리컴포지션 트리거 | `remember { }` 래핑 |

---

## 6. TicWatch Pro 5 Enduro 특성

### 6.1 하드웨어 스펙 요약

| 항목 | 값 |
|------|-----|
| 프로세서 | Snapdragon W5+ Gen 1 (4nm + 22nm 코프로세서) |
| CPU | 4x Cortex-A53 1.7GHz |
| GPU | A702 1GHz |
| ML | ARM Ethos-U55 |
| RAM | 2GB LPDDR4 |
| 배터리 | **628mAh** (typical) |
| 디스플레이 | 1.43" 466x466 AMOLED + FSTN ULP 듀얼 |
| 공식 배터리 | Smart Mode 최대 90시간, Essential Mode 최대 45일 |

### 6.2 듀얼 디스플레이 활용 가능성

#### FSTN (Ultra-Low-Power) 디스플레이

- AMOLED 위에 물리적으로 위치 (투명 레이어)
- 18가지 백라이트 컬러 선택 가능
- 심박수, 혈중산소, 칼로리, 나침반, 걸음수 표시 가능
- Essential Mode에서는 FSTN만 동작 -> 45일 배터리

#### 개발자 접근 제한

- **서드파티 개발자가 FSTN을 직접 제어하는 공개 API 없음**
- Mobvoi 자체 앱(TicHealth, Essential Mode)만 FSTN 제어 가능
- XDA Forums에서 Essential Mode 파라미터 해킹 시도 존재 (`config.enable_display_offload`)
- `ro.config.small_battery: true` 설정 존재

#### Watch Aibo에서의 활용 방안

FSTN 직접 제어가 불가하므로 대안 전략:

1. **Essential Mode 자동 전환 활용**: 야간(수면 시) Essential Mode로 자동 전환 설정
   - 기본 설정으로 이미 활성화됨
   - 사용자 습관에 맞춰 시작/종료 시간 커스터마이즈 가능

2. **배터리 부족 시 Essential Mode 유도**: 배터리 5% 이하 시 Essential Mode 전환 유도

3. **향후 API 공개 모니터링**: Mobvoi의 TicDesign 라이브러리 업데이트 확인

### 6.3 Snapdragon W5+ Gen 1 특성 활용

- **코프로세서(22nm)**: 저전력 작업(AOD, 센서 모니터링)을 코프로세서에서 처리
- **하드웨어 가속 Canvas**: `Canvas.isHardwareAccelerated()` 확인 후 활용
- **GPU 활용**: 복잡한 그래픽은 GPU 가속으로 CPU 부하 감소

---

## 7. 실전 사례 및 참조

### 7.1 워치페이스 전력 소모 실측 데이터

Monsoon Power Monitor 실측 (lifetips.alibaba.com 참조):

| 워치페이스 유형 | Ambient (mW) | Interactive (mW) | 일일 소모율 (%/hr) |
|--------------|-------------|------------------|------------------|
| Google 기본 | 9.8 | 32.1 | 4.1 |
| 최적화 안된 3rd-party | 16.3 | 48.7 | 5.8 |
| **효율적 커스텀** | **7.1** | **26.4** | **3.4** |

**효율적 커스텀 워치페이스는 최적화 안된 것 대비 Ambient에서 56%, Interactive에서 46% 절감**

### 7.2 ComposeOClock 오픈소스 프로젝트

GitHub: [Splitties/ComposeOClock](https://github.com/Splitties/ComposeOClock)

- Compose Canvas API로 Wear OS 워치페이스 렌더링
- 적응형 리프레시 레이트 내장 (워치 최대 60fps, 폰 120fps)
- Shader 효과 지원 (Wear OS 4+)
- 상태 변화 시 자동 리컴포지션/리렌더
- 레이어 캐싱 개발 중

### 7.3 배터리 효율 극대화 체크리스트

#### 디스플레이 최적화
- [ ] 검정 배경 사용 (#000000)
- [ ] 파란색 픽셀 최소화 (R:G:B = 1:1:3.5)
- [ ] Ambient 모드에서 OPR 5% 이하
- [ ] Interactive 모드에서도 OPR 25% 이하
- [ ] 밝기 자동 조절 또는 최소 밝기

#### 프레임레이트 최적화
- [ ] Interactive: 최대 30fps (60fps 금지)
- [ ] Idle: 10-15fps로 감속
- [ ] Ambient: 분당 1회 업데이트
- [ ] 적응형 FPS 구현 (상호작용 -> 감속 -> Ambient)

#### 렌더링 최적화
- [ ] `rememberInfiniteTransition()` 사용 (커스텀 루프 대신)
- [ ] `Modifier.graphicsLayer` 활용 (리컴포지션 방지)
- [ ] `remember`로 Path, Paint 객체 캐싱
- [ ] render() 내 객체 할당/리소스 로딩 금지
- [ ] `@Stable`/`@Immutable` 어노테이션 적용

#### 센서 최적화
- [ ] Ambient 모드에서 모든 센서 해제
- [ ] 심박수: 5초 간격 샘플링
- [ ] TYPE_ROTATION_VECTOR 사용 (가속도계+자이로 대체)
- [ ] Off-Body 센서로 착용 감지 (전력 거의 없음)
- [ ] GPS 절대 사용 금지

#### 서비스 최적화
- [ ] 충전 중일 때만 데이터 동기화
- [ ] Data Layer API 상태 변화만 전송
- [ ] 불필요한 WearableListenerService 제거
- [ ] WorkManager로 주기적 작업 관리

### 7.4 Watch Aibo 예상 전력 절감 효과

현재 12시간 배터리 기준 예상 개선:

| 최적화 항목 | 예상 절감 | 적용 난이도 | 우선순위 |
|-----------|----------|-----------|---------|
| 적응형 FPS (30fps -> 상태 기반) | **20-30%** | 중간 | **1순위** |
| Ambient 모드 구현 (OPR 5%) | **25-35%** | 중간 | **1순위** |
| 색상 최적화 (파란색 감소) | **5-10%** | 낮음 | 2순위 |
| 센서 해제/감소 | **5-15%** | 낮음 | 2순위 |
| Compose 리컴포지션 최적화 | **10-15%** | 높음 | 3순위 |
| 네트워크/BT 최소화 | **5-10%** | 낮음 | 3순위 |

**모든 최적화 적용 시 예상**: 12시간 -> **24-36시간** (2-3배 개선 예상)

---

## 참조 출처

### Google 공식 문서
- https://developer.android.com/training/wearables/always-on
- https://developer.android.com/training/wearables/apps/power
- https://developer.android.com/training/wearables/watch-faces/performance
- https://developer.android.com/develop/ui/compose/performance/bestpractices

### Samsung 개발자 블로그
- https://developer.samsung.com/sdp/blog/en/2024/05/07/optimizing-watch-face-battery-usage-by-reducing-on-pixel-ratio

### 연구 논문/기술 자료
- MobiCom 2016: "Measuring and Optimizing Android Smartwatch Energy Consumption"
- MDPI Energies 2020: "Adaptive Color Selection to Limit Power Consumption for Multi-Color OLED"
- Blog: "Optimizing Performance and Energy Consumption in Jetpack Compose Apps"

### 오픈소스 프로젝트
- https://github.com/Splitties/ComposeOClock (Compose Watch Face 프레임워크)

### Horologist 라이브러리
- https://google.github.io/horologist/compose-layout/#ambientaware-composable

### 디바이스 정보
- https://www.mobvoi.com/pages/ticwatchpro5enduro
- Gadgetoid TicWatch Pro 5 Enduro Review

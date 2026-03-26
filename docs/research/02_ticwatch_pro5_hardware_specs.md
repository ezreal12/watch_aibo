# TicWatch Pro 5 하드웨어 스펙 및 디바이스 특성 리서치

> 작성일: 2026-03-26
> 목적: TicWatch Pro 5 디바이스의 하드웨어 사양과 개발 시 고려해야 할 디바이스 특성 조사

---

## 1. TicWatch Pro 5 하드웨어 사양 요약

### 1.1 핵심 스펙 표

| 항목 | 스펙 |
|------|------|
| **프로세서** | Qualcomm Snapdragon W5+ Gen 1 Wearable Platform |
| **CPU** | 4x ARM Cortex-A53 @ 1.7GHz (4nm 공정) |
| **GPU** | Adreno A702 @ 1GHz |
| **코프로세서** | 22nm 저전력 코프로세서 (RTOS 지원) |
| **ML 엔진** | ARM Ethos-U55 |
| **RAM** | 2GB LPDDR4 |
| **내장 스토리지** | 32GB |
| **디스플레이 (메인)** | 1.43인치 AMOLED, 466 x 466px, 326ppi |
| **디스플레이 (보조)** | Ultra-Low-Power (FSTN) 디스플레이 |
| **보호 유리** | Corning Gorilla Anti-fingerprint Cover Glass |
| **배터리** | 628mAh (typical) |
| **배터리 수명** | Smart Mode 최대 80시간 / Essential Mode 최대 45일 |
| **충전** | 자기 충전, 30분에 65% 급속 충전 |
| **연결** | Bluetooth 5.2, Wi-Fi 2.4GHz |
| **GNSS** | GPS + Beidou + Glonass + Galileo + QZSS |
| **NFC** | Google Pay 지원 (13.56MHz) |
| **스피커** | 내장 |
| **마이크** | 내장 |
| **방수/방진** | 5ATM (수영 가능), MIL-STD-810H |
| **크기** | 50.1(H) x 48.0(L) x 12.2(D) mm |
| **무게** | 44.3g (밴드 제외) |
| **케이스 소재** | 7000 시리즈 알루미늄 + 고강도 나일론/유리섬유 |
| **스트랩** | 24mm 실리콘 (교체 가능) |
| **OS** | Wear OS 3 (출시 시) -> Wear OS 4 (2024.09 업데이트) |
| **호환 기기** | Android 8.0 이상 스마트폰 |
| **색상** | Obsidian / Sandstone |
| **출시가** | $349 / EUR359 |

### 1.2 센서 목록

| 센서 | 용도 |
|------|------|
| **가속도계 (Accelerometer)** | 동작 감지, 걸음수 계측, 손목 기울임 감지 |
| **자이로 센서 (Gyro Sensor)** | 회전/방향 감지, 동작 추적 |
| **HD PPG 심박수 센서** | 심박수 모니터링 (녹색 LED) |
| **SpO2 센서** | 혈중 산소 포화도 측정 (적색 LED) |
| **피부 온도 센서** | 체온 모니터링 |
| **저지연 오프바디 센서** | 시계 착용 여부 감지 |
| **기압계 (Barometer)** | 고도/기압 측정 |
| **나침반 (Compass)** | 방향 감지 |

> **참고**: PPG 센서의 녹색 LED 모드(심박수/HRV)와 적색 LED 모드(SpO2)는 동시 사용이 불가능합니다. 이는 Mobvoi 하드웨어 구현의 제한사항입니다.

### 1.3 Snapdragon W5+ Gen 1 프로세서 상세

| 항목 | 스펙 |
|------|------|
| **공정** | 4nm (메인 SoC) + 22nm (코프로세서) |
| **CPU** | 4x ARM Cortex-A53 @ 1.7GHz |
| **GPU** | Adreno A702 @ 1GHz |
| **ML** | ARM Ethos-U55 |
| **메모리 지원** | 최대 16GB LPDDR4 |
| **Bluetooth** | 5.3 (칩셋 기준, TicWatch Pro 5는 5.2 구현) |
| **모뎀** | Release 13 LTE Cat 1 bis (TicWatch Pro 5에서는 미사용) |

**코프로세서 역할**:
- 22nm 공정의 저전력 코프로세서가 경량 작업 처리
- Always-on Display, 센서 모니터링 등 상시 동작 기능 담당
- RTOS(Real-Time Operating System)를 Wear OS와 병렬 실행 가능
- Essential Mode에서 메인 SoC를 대신하여 기본 기능 유지

**이전 세대 대비 개선 (vs Snapdragon Wear 4100+)**:
- 전력 효율 50% 이상 향상
- 성능 2배 이상 향상
- 다이 크기 30% 이상 축소

---

## 2. 듀얼 디스플레이 시스템

### 2.1 AMOLED 메인 디스플레이

| 항목 | 스펙 |
|------|------|
| **크기** | 1.43인치 (원형) |
| **해상도** | 466 x 466 픽셀 |
| **PPI** | 326ppi |
| **패널 유형** | AMOLED |
| **보호 유리** | Corning Gorilla Anti-fingerprint Cover Glass |
| **밝기** | 직사광선에서도 가독성 확보 |
| **AOD 지원** | Full Color Always-On Display 지원 |

### 2.2 FSTN Ultra-Low-Power (ULP) 보조 디스플레이

| 항목 | 스펙 |
|------|------|
| **유형** | FSTN (Film-compensated Super Twisted Nematic) |
| **위치** | AMOLED 패널 위에 물리적으로 적층 |
| **표시 방식** | 세그먼트(segment) 스타일 (Casio 디지털 시계와 유사) |
| **백라이트** | 18가지 컬러 선택 가능 |
| **전력 소비** | 극도로 낮음 (Essential Mode에서 최대 45일 사용) |

**ULP 디스플레이 표시 가능 정보**:
- 시간/날짜
- 심박수 (온디맨드 측정)
- 혈중 산소 (온디맨드 측정)
- 칼로리 소모량
- 걸음수
- 나침반 방위
- 배터리 잔량
- GPS 상태 (운동 중)
- 운동 심박수 존 (백라이트 컬러 변경으로 표시)

### 2.3 디스플레이 전환 메커니즘

```
[Smart Mode]
  AMOLED 활성 → 사용자 상호작용 중
  ↓ (손목 내리기 / 타임아웃)
  ULP 디스플레이 활성 (AOD) → AMOLED 비활성화
  ↓ (손목 올리기 / 터치 / 크라운 조작)
  AMOLED 다시 활성

[Essential Mode]
  ULP 디스플레이만 활성 (Wear OS 비활성)
  → 코프로세서가 기본 기능 유지
  → 크라운 회전으로 ULP 타일 간 전환
  → 심박수, SpO2, 칼로리, 나침반 등 온디맨드 측정 가능

[Smart Essential Mode]
  스케줄 기반 자동 전환
  → 예: 수면 시 또는 30분 이상 손목에서 떨어져 있으면 Essential Mode로 자동 전환
```

### 2.4 개발자의 ULP 디스플레이 제어 가능 여부

| 항목 | 상태 |
|------|------|
| **서드파티 개발자 ULP 직접 제어** | 불가능 (공개 API 없음) |
| **ULP 타일 커스터마이징** | Mobvoi 자체 앱만 가능 |
| **ULP 백라이트 색상 변경** | 시스템 설정에서만 가능 |
| **AMOLED AOD 커스터마이징** | Wear OS 표준 API를 통해 가능 |
| **Ambient Mode 콜백** | `AmbientLifecycleObserver` API 사용 가능 |

> **핵심**: 서드파티 개발자는 ULP(FSTN) 디스플레이를 직접 제어할 수 없습니다. Wear OS의 표준 Ambient Mode / Always-on Display API만 사용 가능하며, 이는 AMOLED 디스플레이의 AOD 모드에만 적용됩니다. ULP 디스플레이는 Mobvoi의 자체 시스템 앱(TicExercise, TicHealth 등)에서만 제어합니다.

### 2.5 Ambient Mode와 ULP의 관계

```
Always-On Display 설정 옵션:
  1. AMOLED AOD → Smart Mode에서만 동작, Essential Mode에서는 자동으로 ULP로 전환
  2. ULP AOD (기본값) → Smart Mode + Essential Mode 모두에서 ULP 표시

개발자 관점:
  - 앱에서 AmbientLifecycleObserver 사용 시 → AMOLED 기반 Ambient 화면 제어
  - ULP로의 전환은 시스템 레벨에서 자동 처리
  - 앱이 Ambient 상태에서 추가 시간이 지나면 → 시스템이 ULP로 전환
```

---

## 3. Mobvoi 개발자 리소스

### 3.1 공식 개발자 리소스

| 리소스 | 설명 | URL |
|--------|------|-----|
| **Mobvoi Developers** | Mobvoi 공식 개발자 포털 | mobvoi.com (Products & Services > Mobvoi developers) |
| **TicDesign** | 스마트워치 앱용 오픈소스 UI 디자인 라이브러리 | https://github.com/mobvoi/ticdesign |
| **TicDesign Design Doc** | 원형 화면 UX 디자인 가이드 | http://ticdesign.chumenwenwen.com/en/design/ |
| **Mobvoi Health 앱** | 건강 데이터 통합 앱 | Google Play Store |
| **TimeShow** | 워치페이스 마켓 (10,000+ 워치페이스) | 시계 내장 앱 |

### 3.2 TicDesign SDK

- **저장소**: github.com/mobvoi/ticdesign
- **용도**: TicWatch 전용 UI 컴포넌트 라이브러리
- **참고**: 주로 구형 TicWatch (Ticwear OS) 용으로 설계됨
- **현재 상태**: Wear OS 3+ 이후로는 Google의 표준 Wear OS API/Compose for Wear OS 사용 권장
- **Gradle 의존성**: `build.gradle`에서 추가 가능

### 3.3 디바이스 고유 기능 접근 방법

| 기능 | 접근 방법 |
|------|----------|
| **심박수** | Wear OS Health Services API (표준) |
| **SpO2** | Wear OS Health Services API (표준) |
| **피부 온도** | Wear OS Health Services API |
| **로터리 크라운** | Wear OS RotaryInput API (Compose) / `onGenericMotionEvent` |
| **GPS** | Android Location API / Google Play Services |
| **NFC (Google Pay)** | Google Wallet API |
| **ULP 디스플레이** | 서드파티 접근 불가 |
| **Essential Mode** | 서드파티 접근 불가 (시스템 기능) |
| **센서 데이터** | Android SensorManager / Health Services API |

---

## 4. Wear OS 호환성

### 4.1 OS 버전 이력

| 시기 | OS 버전 | Android 기반 | API 레벨 |
|------|---------|-------------|---------|
| **2023.05 (출시)** | Wear OS 3 | Android 11 | API 30 |
| **2023-2024** | Wear OS 3.5 | Android 11 | API 30 |
| **2024.09 (업데이트)** | Wear OS 4 | Android 13 | API 33 |

> **현재 상태 (2026년 기준)**: Wear OS 4가 최신 공식 버전입니다. Wear OS 5는 Pixel Watch 3, Galaxy Watch 7 등 신형 기기에 배포되었으나, TicWatch Pro 5의 Wear OS 5 업데이트 여부는 미확인입니다.

### 4.2 Google Play Services

| 항목 | 상태 |
|------|------|
| **Google Play Store** | 지원 (앱 설치 가능) |
| **Google Pay / Wallet** | 지원 |
| **Google Health Connect** | 지원 |
| **Google Maps** | 지원 |
| **Google 어시스턴트** | 제한적 (TicWatch에서 일부 기능 미지원 보고) |

### 4.3 개발 타겟 권장사항

```
앱 개발 시:
  - minSdk: API 30 (Wear OS 3)
  - targetSdk: API 33 (Wear OS 4)
  - compileSdk: API 33 이상

워치페이스 개발 시:
  - Watch Face Format (WFF) 권장 (Wear OS 4+)
  - 기존 CanvasWatchFaceService도 지원

Compose for Wear OS:
  - androidx.wear.compose 라이브러리 사용
  - Material 3 for Wear OS 사용 가능
```

---

## 5. 개발 시 고려사항

### 5.1 원형 화면 UI 레이아웃

**핵심 수치**:

| 항목 | 값 |
|------|-----|
| **화면 형태** | 원형 (chin 없음) |
| **화면 직경** | 1.43인치 (약 36.3mm) |
| **해상도** | 466 x 466 px |
| **PPI** | 326 |
| **안전 영역 (내접 정사각형)** | 약 329 x 329 px |

**레이아웃 전략**:

1. **BoxInsetLayout** (XML 기반)
   - 원형 화면의 내접 정사각형 영역에 자동 배치
   - `layout_boxedEdges="all"` 속성으로 모든 콘텐츠를 안전 영역 내에 배치
   - 간단한 레이아웃에 적합

2. **Compose for Wear OS** (권장)
   - `TransformingLazyColumn`: 원형 화면에 최적화된 스크롤 리스트 (가장자리 스케일링/투명도 효과)
   - `SwipeDismissableNavHost`: Wear OS의 스와이프-뒤로 제스처 지원
   - `ScalingLazyColumn`: 원형 화면 최적화 리스트
   - Rotary Input 기본 지원 (크라운 스크롤)

3. **WearableRecyclerView** (XML + RecyclerView 기반)
   - 곡선형 레이아웃(`isEdgeItemsCenteringEnabled`, `setCircularScrollingGestureEnabled`)
   - 원형 화면에 최적화된 스크롤 경험

4. **리소스 분리**
   - `layout-round/`: 원형 화면 전용 레이아웃
   - `values-round/dimens.xml`: 원형 화면 전용 치수 값
   - 고정 크기(px) 대신 비율 기반 크기 사용 권장

### 5.2 화면 번인(Burn-in) 방지

AMOLED 디스플레이의 번인 방지는 AOD (Always-on Display) 구현 시 필수입니다.

**방지 전략**:

```kotlin
// AmbientLifecycleObserver 콜백에서 번인 방지 처리
val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
    override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
        // ambientDetails.burnInProtectionRequired 확인
        if (ambientDetails.burnInProtectionRequired) {
            // 1. 밝은 픽셀을 최소화
            // 2. 주기적으로 콘텐츠 위치를 약간씩 이동 (pixel shifting)
            // 3. 넓은 단색 영역 피하기
            // 4. 외곽선/윤곽선 스타일 사용
        }
        // ambientDetails.deviceHasLowBitAmbient 확인
        if (ambientDetails.deviceHasLowBitAmbient) {
            // 안티앨리어싱 비활성화
            // 제한된 색상 사용
        }
    }

    override fun onExitAmbient() {
        // 풀컬러 UI 복원
    }

    override fun onUpdateAmbient() {
        // 최소 60초 간격으로 호출됨
        // 콘텐츠 위치 약간 이동 (번인 방지)
    }
}
```

**번인 방지 체크리스트**:
- [ ] Ambient 모드에서 흰색/밝은 픽셀 비율 최소화
- [ ] 10% 이하의 밝은 픽셀 비율 유지 권장
- [ ] 주기적 픽셀 시프팅 (1-2px씩 이동)
- [ ] 넓은 단색 면적 사용 금지
- [ ] 외곽선(outline) 스타일의 아이콘/텍스트 사용
- [ ] `burnInProtectionRequired` 플래그 확인 후 적용

### 5.3 배터리 최적화 전략

TicWatch Pro 5는 628mAh 대용량 배터리와 듀얼 디스플레이로 뛰어난 배터리 수명을 제공하지만, 앱 개발 시 추가 최적화가 필요합니다.

**전략**:

| 전략 | 설명 |
|------|------|
| **센서 사용 최소화** | 필요한 순간에만 센서 활성화, 사용 후 즉시 해제 |
| **배치 처리** | 데이터 전송을 모아서 한 번에 처리 |
| **WorkManager 활용** | 충전 중/Wi-Fi 연결 시에만 무거운 작업 실행 |
| **네트워크 최소화** | 오프라인 우선 설계, 필요 시에만 네트워크 사용 |
| **위치 정보** | 패시브 위치 또는 배치 위치 요청 사용 |
| **AOD 최적화** | Ambient 모드에서 업데이트 빈도 최소화 (60초 이상 간격) |
| **화면 밝기** | 시스템 자동 밝기 활용, 풀 밝기 사용 최소화 |
| **진동/소리** | 필수 알림에만 사용 |

**Snapdragon W5+ 코프로세서 활용**:
- 저전력 코프로세서가 센서 데이터 수집, AOD 갱신 등 경량 작업 처리
- 메인 SoC를 깨우지 않고도 기본 기능 유지 가능
- Essential Mode: 메인 SoC 완전 비활성화, 코프로세서만 동작

### 5.4 Always-on Display (AOD) 모드 처리

**AOD 동작 방식**:

```
사용자 상호작용 중 (Interactive Mode)
  → 풀컬러 AMOLED, 모든 기능 활성
  ↓ (손목 내리기)
앱의 Ambient 상태 (Ambiactive Mode)
  → AmbientLifecycleObserver.onEnterAmbient() 호출
  → 저전력 UI 표시 (흑백/어두운 UI)
  → onUpdateAmbient()으로 주기적 업데이트 (60초)
  ↓ (추가 시간 경과)
시스템 AOD (ULP 디스플레이)
  → AMOLED 비활성, FSTN 디스플레이로 전환
  → 앱의 제어 범위 밖
  ↓ (손목 올리기 / 터치)
다시 Interactive Mode로 복귀
```

**Wear OS 4에서의 변화**:
- Backup & Restore 지원
- Phone Transfer (공장초기화 없이 폰 교체)
- 새로운 운동 타입 25종 추가
- Strava, Adidas Running, Nike Run Club과 ULP 디스플레이 통합 (시스템 레벨)

**Wear OS 6 (향후 참고)**:
- Global AOD Experience: 앱이 Ambient 상태에서도 이전 화면 유지
- 미디어 컨트롤이 AOD에서도 표시

### 5.5 로터리 크라운 입력 처리

TicWatch Pro 5의 물리적 로터리 크라운은 다음 용도로 활용 가능합니다:

```kotlin
// Compose for Wear OS에서 Rotary Input 처리
@Composable
fun MyScreen() {
    val scrollState = rememberScalingLazyListState()
    ScalingLazyColumn(
        state = scrollState,
        modifier = Modifier
            .rotaryScrollable(
                behavior = RotaryScrollableDefaults.behavior(scrollState),
                focusRequester = rememberActiveFocusRequester()
            )
    ) {
        // 리스트 아이템
    }
}

// 기존 View 기반에서 로터리 이벤트 처리
override fun onGenericMotionEvent(event: MotionEvent): Boolean {
    if (event.action == MotionEvent.ACTION_SCROLL &&
        event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
        val delta = -event.getAxisValue(MotionEvent.AXIS_SCROLL)
        // 스크롤 처리
        return true
    }
    return super.onGenericMotionEvent(event)
}
```

**크라운 활용**:
- 리스트 스크롤
- 볼륨 조절
- 지도 확대/축소
- 값 선택 (타이머, 알람 설정 등)
- 햅틱 피드백 지원

---

## 6. TicWatch Pro 5 vs 경쟁 제품 비교

| 항목 | TicWatch Pro 5 | Pixel Watch 2 | Galaxy Watch 6 (44mm) |
|------|---------------|---------------|----------------------|
| **프로세서** | Snapdragon W5+ Gen 1 | Qualcomm SW5100 | Exynos W930 |
| **디스플레이** | 1.43" AMOLED + ULP | 1.2" AMOLED | 1.5" Super AMOLED |
| **해상도** | 466x466 (326ppi) | 450x450 (320ppi) | 480x480 |
| **RAM / ROM** | 2GB / 32GB | 2GB / 32GB | 2GB / 16GB |
| **배터리** | 628mAh | 306mAh | 425mAh |
| **OS** | Wear OS 3 -> 4 | Wear OS 4 | Wear OS 4 |
| **특이 기능** | 듀얼 디스플레이, Essential Mode | Google 생태계 통합 | Samsung 생태계, LTE |

---

## 7. 개발 환경 설정 권장사항

### 7.1 개발 도구

```groovy
// build.gradle (app-level)
android {
    compileSdk 34
    defaultConfig {
        minSdk 30        // Wear OS 3 지원
        targetSdk 33     // Wear OS 4 기준
    }
}

dependencies {
    // Compose for Wear OS
    implementation "androidx.wear.compose:compose-material3:1.x.x"
    implementation "androidx.wear.compose:compose-foundation:1.x.x"
    implementation "androidx.wear.compose:compose-navigation:1.x.x"

    // Health Services
    implementation "androidx.health:health-services-client:1.x.x"

    // 워치페이스
    implementation "androidx.wear.watchface:watchface:1.x.x"
    implementation "androidx.wear.watchface:watchface-complications-data-source:1.x.x"
}
```

### 7.2 에뮬레이터 설정

- **Android Studio**: Wear OS 에뮬레이터 사용
- **원형 디바이스 프로필**: API 33, 원형 화면 선택
- **ADB 디버깅**: Bluetooth 또는 Wi-Fi를 통한 ADB 연결
- **Ambient Mode 테스트**: `adb shell input keyevent KEYCODE_SLEEP` / `KEYCODE_WAKEUP`

### 7.3 실기기 디버깅

```bash
# Wi-Fi ADB 연결
adb connect <watch-ip>:5555

# 앱 설치
adb install app-debug.apk

# Ambient Mode 테스트
adb shell input keyevent KEYCODE_SLEEP    # Ambient 진입
adb shell input keyevent KEYCODE_WAKEUP   # Interactive 복귀
```

---

## 8. 참고 자료

### 공식 문서
- [Mobvoi TicWatch Pro 5 공식 페이지](https://www.mobvoi.com/pages/ticwatchpro5)
- [Wear OS 개발 시작 가이드](https://developer.android.com/training/wearables)
- [Compose for Wear OS](https://developer.android.com/training/wearables/compose)
- [Always-on 앱 및 Ambient Mode](https://developer.android.com/training/wearables/always-on)
- [원형 화면 레이아웃 처리](https://developer.android.com/training/wearables/views/layouts)
- [Wear OS 디자인 원칙](https://developer.android.com/training/wearables/principles)

### Mobvoi 개발자 리소스
- [TicDesign GitHub](https://github.com/mobvoi/ticdesign)
- [TicDesign 디자인 문서](http://ticdesign.chumenwenwen.com/en/design/)

### 참고 리뷰/기사
- [GSMArena - TicWatch Pro 5 발표](https://www.gsmarena.com/mobvoi_ticwatch_5_pro_announced_with_new_soc_improved_health_tracking-news-58678.php)
- [9to5Google - TicWatch Pro 5 Wear OS 4 업데이트](https://9to5google.com/2024/09/03/ticwatch-pro-5-wear-os-4/)
- [CNET - TicWatch Pro 5 리뷰](https://www.cnet.com/tech/mobile/ticwatch-pro-5-review-big-wearos-watch-with-battery-life-tricks/)
- [Pocketnow - Snapdragon W5+ Gen 1 스펙](https://pocketnow.com/qualcomm-snapdragon-w5-plus-gen-1/)
- [Gadgetoid - TicWatch Pro 5 Enduro 리뷰 (FSTN 디스플레이 상세)](https://gadgetoid.com/2024/07/08/ticwatch-pro-5-enduro-reviewed/)
- [Droid Life - Snapdragon W5+ 스펙/성능](https://www.droid-life.com/2022/07/19/qualcomm-snapdragon-w5-specs-performance/)
- [XDA Forums - TicWatch Pro 5 개발/해킹](https://xdaforums.com/t/ticwatch-5-pro-development-hacking.4620943/)
- [TicWatch Pro 5 User Guide (PDF)](https://m.media-amazon.com/images/I/B13dZp8Ds1L.pdf)

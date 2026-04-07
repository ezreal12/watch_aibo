# Wear OS 4 워치페이스/런처/AOD/부팅 커스터마이징 리서치

> 조사일: 2026-04-02
> 대상 디바이스: TicWatch Pro 5 Enduro (Wear OS 4, Android 13 API 33)

---

## 1. Wear OS 4 ���치페이스 API

### Watch Face Format (WFF) vs 기존 WatchFaceService API

| 항목 | WFF (Watch Face Format) | WatchFaceService (Jetpack) | 기존 WearableSupport WatchFaceService |
|------|------------------------|---------------------------|--------------------------------------|
| 상태 | **현재 표준 (필수)** | **Deprecated (2026.01부터 신규 등록 불가)** | **Deprecated (2.9.0에서 전면 폐기)** |
| 코드 포함 | 불가 (hasCode="false") | 가능 (Kotlin/Java) | 가능 |
| 형식 | 선언형 XML | 프로그래밍 방식 | 프로그래밍 방식 |
| 렌더링 | 시스템이 처리 | 앱이 직접 렌더링 | 앱이 직접 렌더링 |
| Play Store | 2026.01.14부터 WFF만 허용 | 2025.01.27부터 신규 등록 불가 | 완전 폐기 |

### 프로그래밍 방식으로 워치페이스 설정 가능 여부

- **Watch Face Push API** (Wear OS 6+ 전용): 앱에서 프로그래밍 방식으로 워치페이스 설치/교체/활성화 가능
  - `WatchFacePushManager.listWatchFaces()`, `updateWatchFace()`, `setWatchFaceAsActive()`
  - **제한: Wear OS 6 이상 필요** - TicWatch Pro 5 Enduro (Wear OS 4)에서는 사용 불가
  - `SET_PUSHED_WATCH_FACE_AS_ACTIVE` 런타임 퍼미션 필요
- **Wear OS 4에서는**: 프로그래밍 방식으로 워치페��스를 활성화하는 공식 API 없음
  - 사용자가 직접 워치페이스 갤러리에서 선택해야 함

### 앱에서 워치페이스 번들링

- **WFF**: APK/AAB에 XML + 리소스를 패키징하여 워치페이스로 배포 가능
- **Watch Face Push** (Wear OS 6+): 마켓플레이스 앱이 `assets/default_watchface.apk`로 기본 워치페이스 번들 가능
- **Wear OS 4에서는**: 별도 워치페이스 APK를 빌드하여 설치는 가능하나, 프로그��밍 방식으로 "활성화"는 불가

---

## 2. Wear OS 잠금화면 커스터마이징

### 잠금화면 커스터마이징 API

- **공식 API 없음**: Wear OS에는 잠금화면(Lock Screen) 커스터마이징을 ���한 공식 API가 존재��지 않음
- Wear OS의 잠금화면은 시스템 Keyguard가 관리하며, 서드파티 앱이 대체하거나 커스터마이징할 방법 없음

### DreamService (화면보호기)

- Android의 `DreamService`는 화면보호기(Screen Saver) 기능
- **Wear OS에서 미지원**: Wear OS는 DreamService를 사용하지 않음. 워치에는 화면보호기 개념 자체가 없고, 대신 AOD(Always-On Display)와 Ambient Mode가 그 역할을 대신함
- Android 13에서 DreamOverlayService 등 새 코드가 추가되었으나, 이는 태블릿/허브용이며 Wear OS에는 적용되지 않음

### 키가드(Keyguard) 위 표시 방법

- **FLAG_SHOW_WHEN_LOCKED / FLAG_DISMISS_KEYGUARD**: Android API에서 제공하지만 **Deprecated** (API 27+)
  - 대체: `Activity.setShowWhenLocked(true)`, `Activity.setTurnScreenOn(true)` (API 27+)
  - Wear OS 4 (API 33)에서 이론적으로 사용 가능하나, Keyguard 위에 액티비티를 표시하는 것은 **보안 잠금이 설정되지 않은 경우에만** 효과적
  - 보안 잠금(PIN/패턴/비밀번호) 설정 시, 키가드를 해제(dismiss)할 수 없음
- **DevicePolicyManager**: Device Owner/Profile Owner 권한으로 키가드 비활성화 가능하나, 일반 앱으로는 불가

---

## 3. 재부팅 후 자동 실행

### BOOT_COMPLETED 브로드캐스트

- **Wear OS 4 (Android 13)에서 동작함** - 단, 다음 조건 충족 필요:
  1. `<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />` 선언
  2. 매니페스트에 BroadcastReceiver + intent-filter 등록
  3. **앱이 "stopped" 상태가 아닐 것** (Android 3.1+: 설치 후 최소 한 번은 수동 실행 필요)
  4. **Android 13 특별 제한**: 사용자가 앱을 "제한됨(restricted)" 배터리 사용 상태로 설정하면, `BOOT_COMPLETED`가 전달되지 않음

### 부팅 후 자동 전면 표시 (Activity 시작)

- **Android 10+ (API 29+) 백그라운드 활동 시작 제한**: 
  - 백그라운드에서 Activity를 직접 시작하는 것이 **차단됨**
  - `BOOT_COMPLETED` 리시버에서 Activity를 직접 `startActivity()`하면 **BAL (Background Activity Launch) 블록**에 걸릴 수 있음
  - **예외**: `BOOT_COMPLETED` 리시버에서는 포그라운드 서비스를 시작할 수 있는 면제가 있음 (Android 13 기준)
  - **권장 접근법**: BOOT_COMPLETED → Foreground Service 시작 → Full-screen Intent Notification으로 Activity 표시
- **실질적 방법**:
  - `BOOT_COMPLETED` 에서 포그라운드 서비스 시작
  - `FOREGROUND_SERVICE` 타입의 서비스가 `startActivity()`를 호출하면 BAL 면제 가능 (visible window가 있는 경우)
  - 또는 Full-screen Intent가 있는 Notification을 띄워 사용자를 Activity로 유도

---

## 4. Always-On Display (AOD)

### Wear OS 4 AOD 커스터마이징

- **AmbientLifecycleObserver**: 현재 권장 API
  - `AmbientLifecycleObserver.AmbientLifecycleCallback` 인터페이스 구현
  - `onEnterAmbient()`: 저전력 UI로 전환 (색상 감소, 비필수 요소 숨김)
  - `onExitAmbient()`: 전체 UI 복원
  - `onUpdateAmbient()`: 주기적 업데이트 (약 1분 간격)
- **기존 `AmbientModeSupport`**: Deprecated, `AmbientLifecycleObserver`로 대체됨
- **기존 `WearableActivity.setAmbientEnabled()`**: Deprecated

### AOD와 워치페이스의 관계

- **워치페이스의 AOD**: WFF에서 `AmbientMode` 섹션에 저전력 레이아웃 정의 (XML 선언형)
- **앱의 AOD (Ambiactive Mode)**: 앱이 포그라운드에 있을 때, Ambient 상태에서도 앱 UI를 계속 표시
  - 기본 동작: Wear OS 5+에서는 사용자 비활동 시 시스템이 워치페이스로 돌아감
  - **Wear OS 4에서는**: 앱이 Ambient 모드에서 자신의 UI를 계속 표시 가능 (ambiactive mode)
  - OngoingActivity API를 사용하면 앱을 "진행 중" 상태로 표시하여 시스템이 워치페이스로 전환하는 것을 방지
- **AOD 활성화 확인**: `Settings.Global.getInt(getContentResolver(), "ambient_enabled") == 1`

### AOD에서 워치페이스처럼 보이기

- 앱이 AmbientLifecycleObserver를 사용하면 Ambient 상태에서 커스텀 UI를 표시할 수 있음
- 하지만 일정 시간 후 시스템이 워치페이스로 전환할 수 있음 (특히 Wear OS 5+)
- OngoingActivity + Foreground Service 조합으로 앱을 더 오래 전면에 유지 ��능

---

## 5. 런처 앱에서 워치페이스처럼 동작하는 방법

### 런처 앱이 잠금화면에서도 보이게 하는 방법

- **직접적인 방법 없음**: Wear OS에서 런처 앱은 앱 목록(App Drawer)만 대체 가능
- **LauncherN 사례** (실제 Wear OS 런처 앱):
  - Wear OS 시스템 제한으로 홈 버튼은 앱 목록만 열 수 있음 (워치페이스로 돌아가지 않음)
  - 워치페이스는 시스템이 관리하며 런처 앱으로 대체 불가
  - Galaxy Watch에서는 앱 목록이 홈 스크린의 일부이므로 추가 제한 있음

### 기본 워치페이스를 대체하는 방법

- **공식 방법**: WFF 형식의 워치페이스를 만들어 설치하는 것이 유일한 공식 방법
  - WFF는 코드 실행 불가 (hasCode="false") → 로봇 눈 같은 동적 렌더링 불가
- **Jetpack WatchFaceService** (Deprecated): 코드 기반 워치페이스 가능했으나, 2026.01부터 Play Store 배포 불가
  - 사이드로딩(ADB 설치)은 여전히 가능
  - TicWatch Pro 5 Enduro (Wear OS 4)에서는 Jetpack WatchFaceService 기반 워치페이스가 아직 동작할 수 있음
- **대안 전략**:
  1. WFF 워치페이스 + 컴패니언 앱 조합 (WFF의 제한된 표현력 내에서)
  2. 사이드로딩용 Jetpack WatchFaceService (Play Store 외 배포)
  3. 런처 앱 + OngoingActivity + Ambient Mode (워치페이스 위에서 항상 전면 유지 시도)

### Overlay/System Alert Window 접근법

- **SYSTEM_ALERT_WINDOW**: Wear OS에서 사용 가능하지만 **매우 제한적**
  - Wear OS에서 `ACTION_MANAGE_OVERLAY_PERMISSION` 인텐트로 권한 페이지 이동이 비-삼성 워치에서 실패하는 보고 있음 ("Not available - The System Overlay Permission is not available")
  - 수동으로 설정 > 앱 > 앱 정보 > 고급 > 다른 앱 위에 표시로 설정해야 할 수 있음
  - **Wear OS 4**: `SYSTEM_ALERT_WINDOW`를 사용하려면 `ACTION_MANAGE_OVERLAY_PERMISSION`으로 사용자 설정 유도, 앱이 잠금화면/워치페이스 위에 오버레이 표시가 가능할 수 있으나, Wear OS 4 (Android 13)에서는 이 인텐트가 항상 최상위 설정 화면으로 이동함 (특정 앱 지정 불가)
  - **실용성**: 배터리 소모가 매우 크고, 시스템이 오버레이를 강제 종료할 수 있음

---

## 6. TicWatch Pro 5 Enduro 특수 기능

### 듀얼 디스플레이 (FSTN/ULP)

- **하드웨어 구성**: OLED(메인) + Ultra-Low-Power Display(ULP, FSTN 유형) 이중 레이어
- **ULP 디스플레이 기능**:
  - 시간, 날짜, 심박수, 걸음 수, 혈중 산소, 배터리, 블루투스 상태, NFC, 나침반 표시
  - 18가지 백라이트 색상 선택 가능
  - 운동 중 심박수 존 기반 백라이트 색상 자동 변경
  - 로테이팅 크라운으로 ULP 타일 전환 가능

### 서드파티 개발자 API

- **공식 API 없음**: Mobvoi는 ULP/FSTN 디스플레이를 제어하는 공개 API/SDK를 제공하지 않음
- **ULP 디스플레이는 시스템 전용**: 
  - 표시 내용은 Mobvoi의 시스템 소프트웨어가 결정
  - 서드파티 앱이 ULP에 커스텀 콘���츠를 표시할 수 없음
  - 일부 피트니스 앱(Strava, Nike Run Club 등)이 운동 데이터를 ULP에 표시할 수 있지만, 이는 Mobvoi가 시스템 레벨에서 통합한 것
- **Essential Mode**: ULP만 사용하는 모드 (최대 45일 배터리)
  - Smart Mode에서는 OLED AOD 또는 ULP 중 선택 가능
  - Essential Mode에서는 ULP만 가능

### Mobvoi 특유의 커스터마이징 옵션

- **TimeShow 앱**: Mobvoi 공식 워치페이스 마켓 (10,000+ 디자인)
- **Mobvoi Health 앱**: 폰에서 워치페이스 변경/커스터마이징
- **TicDesign**: Mobvoi의 개발자 플랫폼 (워치페이스 제작 도구) - 현재는 WFF로 전환 중
- **ULP 백라이트 커스터마이징**: 설정에서 색상/날짜 형식 변경 가능 (시스템 설정으로만)

---

## 종합 요약: Watch Aibo 프로젝트 관점

### 가능한 것
1. **BOOT_COMPLETED로 서비스 자동 시작**: 가능 (조건 충족 시)
2. **Ambient Mode에서 커스텀 UI 표시**: 가능 (AmbientLifecycleObserver)
3. **OngoingActivity로 전면 유지**: 가능 (일정 시간)
4. **WFF 워치페이스 제작**: 가능 (선언형 XML만, 동적 렌더링 불���)
5. **Jetpack WatchFaceService 사이드로딩**: 가능 (Play Store 외, ADB 설치)
6. **SYSTEM_ALERT_WINDOW 오버레이**: 기술적으로 가능하나 실용성 의문

### 불가능하거나 매우 어려운 것
1. **프로그래밍 방식 워치페이스 활성화**: 불가 (Wear OS 6+ 필요)
2. **잠금화면 커스터마이징**: 불가 (공식 API 없음)
3. **DreamService**: Wear OS에서 미지원
4. **ULP/FSTN 디스플레이 제어**: 불가 (공개 API 없음)
5. **워치페이스를 런처 앱으로 대체**: 불가 (시스템 관리)
6. **WFF에서 동적 렌더링**: 불가 (코드 실행 불가)

### 권장 전략 (Watch Aibo 로봇 눈 런처)
1. **현재 접근법 유지**: 런처 앱 + Ambient Mode + OngoingActivity
2. **BOOT_COMPLETED로 자동 시작**: 부팅 시 서비스 시작 → Full-screen Notification으로 Activity 띄우기
3. **워치페이스 보완**: WFF 기반 간단한 동반 워치페이스 제작 (정적 로봇 눈 디자인)
4. **AOD 대응**: AmbientLifecycleObserver로 Ambient 상태에서 간소화된 로봇 눈 표시
5. **ULP는 포기**: Mobvoi 전용, 서드파티 제어 불가

# 배터리 최적화 구현 플랜

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 눈이 항상 화면에 보이면서 배터리 소모를 최소화하는 Ambient Mode + 동적 프레임 제어 + 배터리 적응형 시스템 구현

**Architecture:** AmbientLifecycleObserver로 Interactive/Ambient 모드 전환을 관리하고, PowerProfile이 배터리 레벨별 글로우/fps/센서 정책을 결정하며, FrameRateController가 동적으로 프레임 간격을 조절한다. Ambient 모드에서는 AmbientEyeRenderer가 글로우 없는 윤곽선 눈을 표시하고, 번인 보호를 위해 위치를 주기적으로 이동한다.

**Tech Stack:** Kotlin, Jetpack Compose for Wear OS, AmbientLifecycleObserver (androidx.wear), Horologist AmbientAware (선택적)

---

## Phase 1: 빌드 설정 + 독립 모듈 (병렬 가능)

### Task 1: build.gradle.kts 의존성 추가

**Files:**
- Modify: `app/build.gradle.kts`

**변경 내용:**
```kotlin
// Wear OS Core - 버전 업그레이드 (AmbientLifecycleObserver 포함)
implementation("androidx.wear:wear:1.4.0")

// Wear Ongoing Activity (watch face 복귀 방지)
implementation("androidx.wear:wear-ongoing:1.1.0")

// Horologist Compose Layout (AmbientAware composable)
implementation("com.google.android.horologist:horologist-compose-layout:0.6.20")
```

현재 `androidx.wear:wear:1.3.0` → `1.4.0`으로 업그레이드.

**Commit:** `feat: add Wear Ambient and Horologist dependencies`

---

### Task 2: PowerProfile.kt 생성 (배터리 적응형 프로필)

**Files:**
- Create: `app/src/main/java/com/watchaibo/power/PowerProfile.kt`

**설계:**
```kotlin
package com.watchaibo.power

// 애니메이션 수준
enum class AnimationLevel {
    FULL,       // 모든 애니메이션 (깜빡임, 시선, 바운스, 어지러움)
    REDUCED,    // 바운스/어지러움 제거, 시선+깜빡임만
    MINIMAL,    // 깜빡임만
    STATIC,     // 정적 (애니메이션 없음)
    DEAD        // DEAD 표정 고정
}

// 센서 정책
enum class SensorPolicy {
    ALL,        // 모든 센서 활성
    NO_STEP,    // 걸음 센서 비활성
    ACCEL_ONLY, // 가속도계만
    NONE        // 모두 비활성
}

// 전력 프로필
data class PowerProfile(
    val maxFpsMs: Long,              // 활성 프레임 간격 (ms)
    val idleFpsMs: Long,             // 대기 프레임 간격 (ms)
    val glowIntensity: Float,        // 글로우 강도 (0~1)
    val animationLevel: AnimationLevel,
    val sensorPolicy: SensorPolicy,
    val brightnessMultiplier: Float  // 밝기 배율 (0~1)
)

// 배터리 적응형 컨트롤러
class PowerProfileManager {
    var currentProfile: PowerProfile (private set)
    var batteryLevel: Int (private set)
    var isCharging: Boolean (private set)

    fun updateBattery(level: Int, isCharging: Boolean)
    // 배터리별 5단계 프로필 결정
    // >50%: 60fps/15fps, 글로우 100%, FULL, ALL
    // 20-50%: 30fps/10fps, 글로우 70%, REDUCED, NO_STEP
    // 10-20%: 15fps/5fps, 글로우 40%, MINIMAL, ACCEL_ONLY
    // 5-10%: 5fps, 글로우 20%, STATIC, NONE
    // <5%: 1fps, 글로우 10%, DEAD, NONE
    // 충전 중: 항상 FULL 프로필
}
```

**Commit:** `feat: add PowerProfile battery-adaptive controller`

---

### Task 3: FrameRateController.kt 생성 (동적 프레임 제어)

**Files:**
- Create: `app/src/main/java/com/watchaibo/power/FrameRateController.kt`

**설계:**
```kotlin
package com.watchaibo.power

// 동적 프레임 레이트 컨트롤러
class FrameRateController {
    var isAnimating: Boolean  // 현재 애니메이션 진행 중 여부
    var isAmbient: Boolean    // Ambient 모드 여부

    // PowerProfile로부터 fps 설정 반영
    fun updateFromProfile(profile: PowerProfile)

    // 현재 프레임을 스킵해야 하는지 결정
    // withFrameMillis 안에서 호출
    fun shouldSkipFrame(): Boolean

    // 다음 프레임까지 대기 시간 (ms)
    // 프레임 루프에서 delay()에 사용
    fun getDelayMs(): Long

    // 애니메이션 상태 업데이트 (깜빡임, 시선, 감정 전환 등)
    fun setAnimating(animating: Boolean)

    // Ambient 모드: 1000ms 간격 (1fps)
    // Interactive + idle: profile.idleFpsMs
    // Interactive + animating: profile.maxFpsMs
}
```

**Commit:** `feat: add FrameRateController for dynamic fps management`

---

### Task 4: AmbientEyeRenderer.kt 생성 (Ambient 모드 렌더러)

**Files:**
- Create: `app/src/main/java/com/watchaibo/renderer/AmbientEyeRenderer.kt`

**설계:**
```kotlin
package com.watchaibo.renderer

// Ambient 모드 전용 간소화 렌더러
// - 글로우 효과 없음 (BlurMaskFilter 제거)
// - 흰색/밝은 회색 윤곽선만 표시
// - 안티앨리어싱 선택적 (lowBitAmbient 대응)
// - 번인 보호: 매 업데이트마다 눈 위치를 ±10px 랜덤 이동
@Composable
fun AmbientEyeRenderer(
    eyeState: EyeState,
    burnInOffset: Offset,         // 번인 보호 오프셋
    isLowBitAmbient: Boolean      // 저비트 모드
)

// 내부: 눈 윤곽선을 Stroke로 그리기 (Fill 대신)
// drawRoundRect(style = Stroke(width = 2f))
// 색상: Color.White 또는 Color(0xFFAAAAAA)
// 특수 이펙트: 모두 무시 (HEART, STAR, DEAD → 기본 사각형)
```

**Commit:** `feat: add AmbientEyeRenderer for low-power ambient display`

---

## Phase 2: 기존 파일 수정 (Phase 1 완료 후 병렬 가능)

### Task 5: SensorHandler.kt 전력 관리 추가

**Files:**
- Modify: `app/src/main/java/com/watchaibo/input/SensorHandler.kt`

**변경 내용:**
- `applySensorPolicy(policy: SensorPolicy)` 메서드 추가
- SensorPolicy에 따라 센서 개별 활성/비활성 제어
  - ALL: 가속도계 + 걸음 + 배터리 (현재 그대로)
  - NO_STEP: 가속도계 + 배터리 (걸음 해제)
  - ACCEL_ONLY: 가속도계만 (걸음 + 배터리 해제)
  - NONE: 모두 해제
- `isCharging` 상태를 배터리 리시버에서 감지하여 외부에 노출
- `SensorEventListener`에 `onChargingStateChanged(isCharging: Boolean)` 추가

**Commit:** `feat: add sensor power policy management to SensorHandler`

---

### Task 6: MainActivity.kt Ambient 라이프사이클 추가

**Files:**
- Modify: `app/src/main/java/com/watchaibo/MainActivity.kt`

**변경 내용:**
- `FLAG_KEEP_SCREEN_ON` 제거
- `AmbientLifecycleObserver` 추가 및 lifecycle에 등록
- `isAmbient`, `isLowBitAmbient`, `burnInProtectionRequired` 상태를 MutableState로 관리
- Compose에 `isAmbient` 상태 전달: `RobotEyeScreen(isAmbient, ambientDetails)`
- onEnterAmbient/onExitAmbient 콜백에서 상태 전환 + 로깅
- onDestroy에서 observer 해제

**Commit:** `feat: add AmbientLifecycleObserver, remove FLAG_KEEP_SCREEN_ON`

---

## Phase 3: 통합 (Phase 2 완료 후 순차)

### Task 7: RobotEyeScreen.kt 전체 통합

**Files:**
- Modify: `app/src/main/java/com/watchaibo/ui/RobotEyeScreen.kt`

**변경 내용:**

1. **파라미터 추가**: `isAmbient: Boolean`, `isLowBitAmbient: Boolean`, `burnInProtectionRequired: Boolean`

2. **PowerProfileManager 통합**:
   - `remember { PowerProfileManager() }` 생성
   - 배터리 콜백에서 `powerProfileManager.updateBattery()` 호출
   - `glowIntensity`를 `profile.glowIntensity`로 동적 변경

3. **FrameRateController 통합**:
   - `remember { FrameRateController() }` 생성
   - 프레임 루프에서 `frameRateController.shouldSkipFrame()` 체크
   - 프레임 루프 끝에 `delay(frameRateController.getDelayMs())`

4. **Ambient 모드 분기**:
   - `isAmbient == true` → `AmbientEyeRenderer` 사용
   - `isAmbient == false` → 기존 `EyeRenderer` 사용

5. **센서 정책 반영**:
   - `sensorHandler.applySensorPolicy(profile.sensorPolicy)`

6. **번인 보호**:
   - Ambient 진입 시 랜덤 오프셋 생성
   - `onUpdateAmbient()` 콜백 시 오프셋 갱신

7. **애니메이션 레벨 반영**:
   - `AnimationLevel.REDUCED`: 바운스/어지러움 비활성
   - `AnimationLevel.MINIMAL`: 시선 이동 비활성, 깜빡임만
   - `AnimationLevel.STATIC`: 모든 애니메이션 중지
   - `AnimationLevel.DEAD`: DEAD 감정 고정

**Commit:** `feat: integrate battery optimization into RobotEyeScreen`

---

## Phase 4: 빌드 + 배포 + 테스트

### Task 8: 빌드 및 디바이스 배포

**절차:**
1. `./gradlew :app:assembleDebug` 빌드
2. `adb -s 192.168.0.94:5555 install -r app/build/outputs/apk/debug/app-debug.apk`
3. 앱 실행 확인

**Commit:** (빌드 에러 수정 시)

---

### Task 9: Mobile MCP 검증 테스트

**테스트 항목:**
1. Interactive 모드: 눈 정상 렌더링 + 네온 글로우 확인
2. Ambient 진입: `adb shell input keyevent KEYCODE_SLEEP` → 윤곽선 눈 확인
3. Interactive 복귀: `adb shell input keyevent KEYCODE_WAKEUP` → 풀 글로우 복원 확인
4. 터치 반응: 탭 → 놀람 → 기쁨 전환 확인
5. 프레임 레이트: 아이들 시 로그로 fps 확인

**증거 수집:**
- `docs/test-evidence/battery_opt_interactive.png`
- `docs/test-evidence/battery_opt_ambient.png`
- `docs/test-evidence/battery_opt_wakeup.png`

---

## 병렬 실행 계획

```
Phase 1 (병렬):
  Agent A: Task 1 (build.gradle.kts)
  Agent B: Task 2 (PowerProfile.kt)
  Agent C: Task 3 (FrameRateController.kt)
  Agent D: Task 4 (AmbientEyeRenderer.kt)

Phase 2 (Phase 1 완료 후, 병렬):
  Agent E: Task 5 (SensorHandler.kt)
  Agent F: Task 6 (MainActivity.kt)

Phase 3 (Phase 2 완료 후, 순차):
  Main: Task 7 (RobotEyeScreen.kt 통합)

Phase 4 (Phase 3 완료 후, 순차):
  Main: Task 8 (빌드 + 배포)
  Main: Task 9 (테스트)
```

## 파일 변경 요약

| 파일 | 작업 | Task |
|------|------|------|
| `app/build.gradle.kts` | 의존성 추가 | 1 |
| `app/src/.../power/PowerProfile.kt` | **신규** | 2 |
| `app/src/.../power/FrameRateController.kt` | **신규** | 3 |
| `app/src/.../renderer/AmbientEyeRenderer.kt` | **신규** | 4 |
| `app/src/.../input/SensorHandler.kt` | 수정 | 5 |
| `app/src/.../MainActivity.kt` | 수정 | 6 |
| `app/src/.../ui/RobotEyeScreen.kt` | 수정 | 7 |

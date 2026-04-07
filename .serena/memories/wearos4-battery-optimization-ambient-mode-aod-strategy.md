# Wear OS 4 배터리 최적화 - Ambient Mode / AOD / Wake Lock 전략 조사 (2026-03-26)

## 1. Ambient Mode / Always-On Display (AOD)

### AmbientLifecycleObserver (현재 권장 API)
- `AmbientLifecycleObserver` + `AmbientLifecycleCallback` 사용
- 콜백: `onEnterAmbient()`, `onExitAmbient()`, `onUpdateAmbient()` (분당 1회)
- `AmbientDetails`에 `deviceHasLowBitAmbient`와 `burnInProtectionRequired` 정보 포함
- Horologist 라이브러리의 `AmbientAware` Composable로 Compose에서 쉽게 사용 가능

### Compose에서 AmbientAware 사용법
```kotlin
// Horologist AmbientAware
AmbientAware(lifecycle = LocalLifecycleOwner.current.lifecycle) { ambientState ->
    when (ambientState) {
        is AmbientState.Ambient -> // 저전력 UI
        is AmbientState.Interactive -> // 풀 UI
    }
}
```

### FLAG_KEEP_SCREEN_ON vs Ambient Mode
- `FLAG_KEEP_SCREEN_ON`: Interactive 상태 유지, 배터리 심각 소모
- Ambient Mode: 저전력으로 계속 표시, 배터리 효율적
- Google 권장: "Use this with extreme caution as it severely impacts battery life"

### Wear OS 6 변경사항
- "Force Global AOD Experience" 도입 (Wear OS 5.1 Developer Option)
- Wear OS 6에서 기본 지원: 마지막 앱이 resumed 상태로 ambient에서도 표시
- Ongoing Activity API로 watch face 복귀 방지 가능

## 2. 프레임 레이트 최적화
- `withFrameMillis`는 시스템 프레임 레이트에 맞춰 동작 (60fps 기본)
- 프레임 스킵: `delay()`를 사용하여 의도적으로 프레임 건너뛰기 가능
- `rememberInfiniteTransition()`이 커스텀 애니메이션보다 28.7% CPU 감소
- Compose 내장 애니메이션이 커스텀보다 41.3% 에너지 효율적

## 3. AMOLED 최적화
- 검은 픽셀 = 꺼짐 → 전력 0
- 15% 이하 픽셀만 켜는 것이 Ambient Mode 가이드라인 (Wear OS App Quality)
- 순수 검정(#000000)과 다크 그레이(#1A1A1A) 간 배터리 차이 미미
- 글로우 효과: 밝은 픽셀 수 제한이 핵심

## 4. 배터리 관련 API
- `BatteryManager`: Intent.ACTION_BATTERY_CHANGED 로 배터리 레벨 수신
- `EXTRA_BATTERY_LOW`: 배터리 부족 상태 boolean
- `BATTERY_PROPERTY_CAPACITY`: 잔량 퍼센트

## 5. ADB 테스트 명령어
```bash
adb shell input keyevent KEYCODE_SLEEP  # ambient 모드 진입
adb shell input keyevent KEYCODE_WAKEUP  # interactive 모드 복귀
```

## 출처
- https://developer.android.com/training/wearables/always-on
- https://developer.android.com/training/wearables/apps/power
- https://google.github.io/horologist/compose-layout/#ambientaware-composable
- https://developer.samsung.com/sdp/blog/en/2024/05/07/optimizing-watch-face-battery-usage-by-reducing-on-pixel-ratio

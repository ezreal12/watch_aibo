# Wear OS 3 터치 이벤트 및 제스처 핸들링 가이드

## 핵심 요약

### Compose 제스처 API 계층
- 높은 수준: `clickable`, `draggable`, `scrollable` 모디파이어
- 중간 수준: `detectTapGestures`, `detectDragGestures` 등
- 낮은 수준: `awaitEachGesture` + `awaitPointerEvent` (원시 포인터)

### 탭 vs 스와이프 구분
- `detectTapGestures`는 내부적으로 터치 슬롭(기본 8dp)을 체크하여 자동 구분
- 하나의 `pointerInput`에 여러 `detect*` 함수 사용 불가 → 별도 `pointerInput`으로 체이닝 필수
- 또는 `coroutineScope { launch { ... } launch { ... } }` 패턴 사용

### 커스텀 런처 제스처 공존 (가장 안정적 패턴)
```
HorizontalPager (스와이프 처리)
  └─ Page: Box
      ├─ RobotEyeCanvas (렌더링)
      └─ Box + detectTapGestures (탭만 소비, 스와이프 자동 전달)
```
- `detectTapGestures`는 탭이 아닌 경우 이벤트를 소비하지 않음
- HorizontalPager가 자연스럽게 스와이프 처리
- `PagerDefaults.gestureInclusion(state)`로 swipe-to-dismiss 영역 확보

### Wear OS 전용 컴포넌트
- `SwipeDismissableNavHost`: 좌→우 스와이프로 뒤로가기
- `HorizontalPager` (Wear Foundation): 페이지 전환 + gestureInclusion 지원
- `AppScaffold` + `ScreenScaffold`: 로터리 스크롤 자동 지원

### 입력 방식
- 터치: `pointerInput` + `detectTapGestures`
- 로터리: `onRotaryScrollEvent` + `focusable()`
- 물리 버튼: `onKeyDown()` + `KEYCODE_STEM_1/2/3`
- 손목 제스처: 시스템 레벨 (앱 커스텀 불가)

### 햅틱 피드백
- 권장: `view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)` (권한 불필요)
- Compose: `LocalHapticFeedback.current.performHapticFeedback()`
- Vibrator API: `VIBRATE` 권한 필요

### 참고 문서
- 상세 리서치: `docs/research/04_wear_os3_touch_gesture_handling.md`
- 공식: https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures
- Wear OS Compose: https://developer.android.com/training/wearables/compose

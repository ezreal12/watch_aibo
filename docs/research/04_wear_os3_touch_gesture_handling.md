# Wear OS 3 터치 이벤트 및 제스처 핸들링 리서치

## 목차
1. [Wear OS 3 터치 이벤트 시스템](#1-wear-os-3-터치-이벤트-시스템)
2. [탭 vs 스와이프 구분](#2-탭-vs-스와이프-구분)
3. [Wear OS 기본 스와이프 내비게이션](#3-wear-os-기본-스와이프-내비게이션)
4. [커스텀 런처에서의 제스처 공존 전략](#4-커스텀-런처에서의-제스처-공존-전략)
5. [터치 반응 인터랙션 구현](#5-터치-반응-인터랙션-구현)
6. [Wear OS 3 입력 관련 API](#6-wear-os-3-입력-관련-api)
7. [로봇 눈 인터랙션 구현 설계](#7-로봇-눈-인터랙션-구현-설계)
8. [참고 링크](#8-참고-링크)

---

## 1. Wear OS 3 터치 이벤트 시스템

### 1.1 Android 터치 이벤트 기본 (MotionEvent)

Android의 터치 이벤트는 `MotionEvent` 객체를 통해 전달된다. 주요 액션 타입:

| 액션 | 설명 |
|------|------|
| `ACTION_DOWN` | 첫 번째 손가락이 화면에 닿음 |
| `ACTION_MOVE` | 손가락이 화면 위에서 이동 |
| `ACTION_UP` | 마지막 손가락이 화면에서 떨어짐 |
| `ACTION_CANCEL` | 부모가 터치 이벤트를 가로챔 |

### 1.2 터치 이벤트 전달 흐름 (View 시스템)

```
Activity.dispatchTouchEvent()
  └─> ViewGroup.dispatchTouchEvent()
        ├─> ViewGroup.onInterceptTouchEvent()  ← 부모가 가로챌지 결정
        │     └─> true 반환 시 → 자식에게 ACTION_CANCEL 전달, 부모가 처리
        │     └─> false 반환 시 → 자식에게 전달 계속
        └─> Child.dispatchTouchEvent()
              └─> Child.onTouchEvent()
                    └─> true 반환 시 → 이벤트 소비 (부모에게 전달 안 함)
                    └─> false 반환 시 → 부모의 onTouchEvent()로 전달
```

**핵심 메서드 비교:**

| 메서드 | 역할 | 반환값 의미 |
|--------|------|------------|
| `onInterceptTouchEvent()` | 부모가 자식의 이벤트를 가로챌지 결정 | `true` = 가로챔 |
| `onTouchEvent()` | 실제 터치 이벤트 처리 | `true` = 소비 완료 |
| `dispatchTouchEvent()` | 이벤트 분배 (보통 오버라이드하지 않음) | - |

### 1.3 Jetpack Compose의 터치 이벤트 시스템

Compose에서는 View 시스템의 `onTouchEvent`/`onInterceptTouchEvent` 대신 **`pointerInput` 모디파이어**를 사용한다.

**3단계 이벤트 전달 (PointerEventPass):**

```
1. Initial Pass (위 → 아래)
   - View의 onInterceptTouchEvent에 해당
   - 부모가 먼저 이벤트를 확인

2. Main Pass (아래 → 위)
   - View의 onTouchEvent에 해당
   - 자식이 먼저 이벤트를 처리

3. Final Pass (위 → 아래)
   - 소비(consumed) 상태를 확인하는 단계
   - 다른 곳에서 소비된 이벤트를 볼 수 있음
```

**AndroidComposeView 브릿지:**
- `AndroidComposeView.dispatchTouchEvent()`에서 `MotionEvent`를 Compose의 `PointerInputEvent`로 변환
- `MotionEventAdapter`를 사용하여 변환 수행
- 반환값 `Boolean`으로 이벤트 소비 여부를 Android 프레임워크에 전달

### 1.4 Compose 제스처 API 계층 구조

```
높은 수준 (간편)     ←─── clickable, draggable, scrollable 모디파이어
  │
중간 수준            ←─── detectTapGestures, detectDragGestures 등
  │
낮은 수준 (유연)     ←─── awaitEachGesture + awaitPointerEvent (원시 포인터)
```

**Compose 제스처 감지 함수 목록:**

| 함수 | 용도 |
|------|------|
| `detectTapGestures` | 탭, 더블탭, 롱프레스, 프레스 감지 |
| `detectDragGestures` | 드래그 감지 (모든 방향) |
| `detectHorizontalDragGestures` | 수평 드래그만 감지 |
| `detectVerticalDragGestures` | 수직 드래그만 감지 |
| `detectDragGesturesAfterLongPress` | 롱프레스 후 드래그 감지 |
| `detectTransformGestures` | 회전, 핀치줌, 팬 감지 |

---

## 2. 탭 vs 스와이프 구분

### 2.1 GestureDetector.SimpleOnGestureListener (View 시스템)

전통적인 View 시스템에서 탭과 스와이프를 구분하는 방법:

```kotlin
class RobotEyeGestureListener(
    private val context: Context,
    private val onTap: (x: Float, y: Float) -> Unit,
    private val onSwipe: (direction: SwipeDirection) -> Unit
) : GestureDetector.SimpleOnGestureListener() {

    // 터치 슬롭: 탭으로 인정되는 최대 이동 거리 (px)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    // 최소 플링 속도 (px/s)
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    // 최소 스와이프 거리 (px)
    private val minSwipeDistance = 120

    // 필수: true를 반환해야 다른 제스처가 동작함
    override fun onDown(e: MotionEvent): Boolean = true

    // 확정된 싱글탭 (더블탭이 아님을 확인 후 호출)
    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        onTap(e.x, e.y)
        return true
    }

    // 플링(빠른 스와이프) 감지
    override fun onFling(
        e1: MotionEvent?, e2: MotionEvent,
        velocityX: Float, velocityY: Float
    ): Boolean {
        e1 ?: return false
        val deltaX = e2.x - e1.x
        val deltaY = e2.y - e1.y

        if (abs(deltaX) > abs(deltaY) && abs(deltaX) > minSwipeDistance
            && abs(velocityX) > minFlingVelocity) {
            // 수평 스와이프
            onSwipe(if (deltaX > 0) SwipeDirection.RIGHT else SwipeDirection.LEFT)
            return true
        }
        if (abs(deltaY) > abs(deltaX) && abs(deltaY) > minSwipeDistance
            && abs(velocityY) > minFlingVelocity) {
            // 수직 스와이프
            onSwipe(if (deltaY > 0) SwipeDirection.DOWN else SwipeDirection.UP)
            return true
        }
        return false
    }

    override fun onDoubleTap(e: MotionEvent): Boolean {
        // 더블탭 처리 (예: 특별 애니메이션)
        return true
    }

    override fun onLongPress(e: MotionEvent) {
        // 롱프레스 처리 (예: 설정 메뉴 표시)
    }
}

enum class SwipeDirection { LEFT, RIGHT, UP, DOWN }
```

### 2.2 onSingleTapConfirmed vs onSingleTapUp

| 메서드 | 호출 시점 | 용도 |
|--------|----------|------|
| `onSingleTapUp` | UP 이벤트 즉시 (더블탭 가능성 있음) | 빠른 반응이 필요할 때 |
| `onSingleTapConfirmed` | 더블탭이 아닌 것이 확실해진 후 | 정확한 싱글탭만 필요할 때 |

**로봇 눈 인터랙션에서의 선택:**
- 눈동자 이동 → `onSingleTapUp` 사용 (빠른 반응 우선)
- 특정 기능 트리거 → `onSingleTapConfirmed` 사용 (오동작 방지)

### 2.3 터치 슬롭 (Touch Slop)

터치 슬롭은 탭과 드래그를 구분하는 핵심 임계값이다.

```
Touch Slop = 탭으로 인정되는 최대 손가락 이동 거리 (픽셀)
```

**Android 기본값:**
- 일반적으로 **8dp** (디바이스 밀도에 따라 픽셀값 변환)
- Wear OS 원형 화면에서는 터치 정확도가 낮으므로 약간 넓게 잡는 것이 좋음

```kotlin
// View 시스템에서 터치 슬롭 가져오기
val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
val pagingTouchSlop = ViewConfiguration.get(context).scaledPagingTouchSlop

// Compose에서 터치 슬롭 참조
Modifier.pointerInput(Unit) {
    // PointerInputScope 내에서 viewConfiguration 접근 가능
    val slop = viewConfiguration.touchSlop
}
```

### 2.4 Compose에서 탭 vs 스와이프 구분

**방법 1: 별도의 pointerInput 체이닝 (권장)**

```kotlin
@Composable
fun TapAndSwipeDetector(
    onTap: (Offset) -> Unit,
    onSwipe: (SwipeDirection) -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            // 탭 감지용 pointerInput
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset -> onTap(offset) },
                    onDoubleTap = { /* 더블탭 처리 */ },
                    onLongPress = { /* 롱프레스 처리 */ }
                )
            }
            // 드래그/스와이프 감지용 별도 pointerInput
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    // 스와이프 방향 판단 로직
                }
            }
    ) {
        content()
    }
}
```

**중요:** 하나의 `pointerInput` 블록에서 여러 `detect*` 함수를 호출하면 첫 번째만 실행된다. 반드시 별도의 `pointerInput` 모디파이어로 체이닝해야 한다.

**방법 2: coroutineScope + launch (동시 감지)**

```kotlin
Modifier.pointerInput(Unit) {
    coroutineScope {
        launch {
            detectTapGestures { offset ->
                // 탭 처리
            }
        }
        launch {
            detectHorizontalDragGestures { _, _ ->
                // 스와이프 처리
            }
        }
    }
}
```

**방법 3: 원시 포인터 이벤트로 직접 구분**

```kotlin
Modifier.pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop

    awaitEachGesture {
        val down = awaitFirstDown()
        val downPosition = down.position
        val downTime = down.uptimeMillis

        var isTap = true
        var totalDrag = Offset.Zero

        do {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: break

            if (change.pressed) {
                val dragDistance = change.position - downPosition
                totalDrag = dragDistance

                // 터치 슬롭을 넘으면 스와이프로 판단
                if (dragDistance.getDistance() > touchSlop) {
                    isTap = false
                    // 스와이프 이벤트를 부모에게 전달 (consume하지 않음)
                    break
                }
            }
        } while (event.changes.any { it.pressed })

        if (isTap) {
            // 탭으로 확정 → 이벤트 소비
            val upChange = event.changes.firstOrNull()
            upChange?.consume()
            onTap(downPosition)
        }
        // 스와이프인 경우 → 이벤트를 소비하지 않아 부모(시스템)가 처리
    }
}
```

---

## 3. Wear OS 기본 스와이프 내비게이션

### 3.1 시스템 스와이프 동작

Wear OS 3의 기본 런처에서 스와이프 방향별 동작:

| 방향 | 동작 | 설명 |
|------|------|------|
| 좌 → 우 (Swipe Right) | **뒤로 가기 / 앱 닫기** | 가장 중요한 시스템 제스처 |
| 우 → 좌 (Swipe Left) | 타일 목록 | 빠른 정보 확인 |
| 위 → 아래 (Swipe Down) | 빠른 설정 패널 | 밝기, 비행기 모드 등 |
| 아래 → 위 (Swipe Up) | 알림 패널 | 미읽은 알림 확인 |

### 3.2 SwipeDismissFrameLayout (View 시스템)

Wear OS에서 좌→우 스와이프로 화면을 닫는 기본 컨테이너:

```kotlin
// Fragment에서 사용
class MyFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val swipeLayout = SwipeDismissFrameLayout(requireContext())

        swipeLayout.addCallback(object : SwipeDismissFrameLayout.Callback() {
            override fun onDismissed(layout: SwipeDismissFrameLayout) {
                // 스와이프로 닫힐 때
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        })

        val contentView = inflater.inflate(R.layout.my_layout, swipeLayout, false)
        swipeLayout.addView(contentView)
        return swipeLayout
    }
}
```

### 3.3 SwipeDismissableNavHost (Compose for Wear OS)

Compose에서의 스와이프 닫기 + 내비게이션:

```kotlin
@Composable
fun WearApp() {
    val navController = rememberSwipeDismissableNavController()

    AppScaffold {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = "home"
        ) {
            composable("home") {
                ScreenScaffold {
                    // 홈 화면 (로봇 눈)
                    RobotEyeScreen(
                        onTap = { /* 탭 반응 */ },
                        onNavigate = { navController.navigate("settings") }
                    )
                }
            }
            composable("settings") {
                ScreenScaffold {
                    SettingsScreen()
                    // 좌→우 스와이프 시 자동으로 뒤로 가기
                }
            }
        }
    }
}
```

### 3.4 HorizontalPager / VerticalPager (Wear OS Compose Foundation)

Wear OS에 최적화된 페이저 컴포넌트:

```kotlin
@Composable
fun WearLauncherPager() {
    val pagerState = rememberPagerState(
        initialPage = 1,  // 중앙(홈) 페이지부터 시작
        pageCount = { 3 }
    )

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        // Wear OS 전용: 첫 페이지 왼쪽 가장자리에서
        // swipe-to-dismiss를 위한 영역 확보
        gestureInclusion = PagerDefaults.gestureInclusion(pagerState)
    ) { page ->
        when (page) {
            0 -> TilesPage()         // 좌측: 타일
            1 -> RobotEyeHomePage()  // 중앙: 로봇 눈 (홈)
            2 -> RecentAppsPage()    // 우측: 최근 앱
        }
    }
}
```

**`gestureInclusion` 파라미터 (Wear OS 전용):**
- 첫 페이지의 왼쪽 가장자리에서는 페이저 스와이프가 아닌 시스템의 swipe-to-dismiss가 동작하도록 예외 영역 설정
- `PagerDefaults.gestureInclusion(state)`로 기본 동작 적용

---

## 4. 커스텀 런처에서의 제스처 공존 전략

### 4.1 핵심 문제

커스텀 런처에서 로봇 눈 화면을 구현할 때 해결해야 할 제스처 충돌:

```
문제: 같은 화면에서 여러 제스처가 경쟁
  - 탭 → 로봇 눈 반응 (이것만 소비)
  - 좌우 스와이프 → 페이지 전환 (시스템/부모에 전달)
  - 상하 스와이프 → 빠른 설정/알림 (시스템에 전달)
  - 좌→우 빠른 스와이프 → 앱 닫기 (시스템에 전달)
```

### 4.2 전략 1: 탭만 소비, 스와이프는 전달 (Compose - 권장)

```kotlin
/**
 * 로봇 눈 컴포넌트: 탭 이벤트만 소비하고 스와이프는 부모에게 전달
 */
@Composable
fun RobotEyeInteractiveLayer(
    onTap: (Offset) -> Unit,
    onLongPress: (Offset) -> Unit,
    onDoubleTap: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    var moved = false
                    var longPressTriggered = false
                    var waitingForSecondTap = false

                    // 롱프레스 타이머
                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis

                    val upOrCancel = withTimeoutOrNull(longPressTimeout) {
                        var event: PointerEvent
                        do {
                            event = awaitPointerEvent()
                            val change = event.changes.first()

                            // 터치 슬롭을 넘으면 스와이프로 판단 → 소비하지 않고 종료
                            if ((change.position - downPos).getDistance() > touchSlop) {
                                moved = true
                                break
                            }
                        } while (event.changes.any { it.pressed })

                        if (!moved) {
                            event.changes.first()
                        } else {
                            null
                        }
                    }

                    when {
                        moved -> {
                            // 스와이프: 아무것도 소비하지 않음 → 부모(HorizontalPager)가 처리
                        }
                        upOrCancel == null -> {
                            // 롱프레스 타임아웃 도달
                            longPressTriggered = true
                            onLongPress(downPos)
                            // 이후 UP 이벤트까지 대기하며 소비
                            waitForUpOrCancellation()?.consume()
                        }
                        else -> {
                            // 정상 탭 → 이벤트 소비
                            upOrCancel.consume()
                            onTap(downPos)
                        }
                    }
                }
            }
    )
}
```

### 4.3 전략 2: HorizontalPager + 오버레이 탭 영역 (가장 안정적)

```kotlin
@Composable
fun RobotEyeLauncherScreen() {
    val pagerState = rememberPagerState(
        initialPage = 1,
        pageCount = { 3 }
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // 하위 레이어: 페이저 (스와이프 처리)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                0 -> TilesPage()
                1 -> RobotEyeContent()  // 순수 표시용 (제스처 없음)
                2 -> RecentAppsPage()
            }
        }

        // 상위 레이어: 탭 감지 오버레이 (현재 페이지가 홈일 때만)
        if (pagerState.currentPage == 1) {
            RobotEyeTapOverlay(
                onTap = { offset ->
                    // 눈 탭 반응
                },
                onDoubleTap = { offset ->
                    // 더블탭 반응
                }
            )
        }
    }
}

@Composable
fun RobotEyeTapOverlay(
    onTap: (Offset) -> Unit,
    onDoubleTap: (Offset) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap(it) },
                    onDoubleTap = { onDoubleTap(it) }
                )
            }
    )
}
```

**이 전략의 장점:**
- `HorizontalPager`가 스와이프를 자연스럽게 처리
- `detectTapGestures`는 탭만 소비하므로 스와이프와 충돌하지 않음
- Compose의 기본 제스처 우선순위가 자동으로 적용됨

### 4.4 전략 3: NestedScroll 연동 (복잡한 경우)

```kotlin
@Composable
fun RobotEyeWithNestedScroll() {
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // 모든 스크롤/스와이프를 부모에게 전달 (0 소비)
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                return Offset.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        RobotEyeContent()
        RobotEyeInteractiveLayer(
            onTap = { /* 탭 처리 */ },
            onLongPress = { /* 롱프레스 처리 */ },
            onDoubleTap = { /* 더블탭 처리 */ }
        )
    }
}
```

### 4.5 전략 비교

| 전략 | 복잡도 | 안정성 | 유연성 | 추천 |
|------|--------|--------|--------|------|
| 탭만 소비 (원시 포인터) | 높음 | 중간 | 높음 | 세밀한 제어가 필요할 때 |
| HorizontalPager + 오버레이 | 낮음 | 높음 | 중간 | **일반적인 경우 권장** |
| NestedScroll 연동 | 중간 | 높음 | 높음 | 스크롤 컨테이너와 공존할 때 |

---

## 5. 터치 반응 인터랙션 구현

### 5.1 터치 위치에 따른 눈동자 이동

```kotlin
@Composable
fun RobotEye(
    modifier: Modifier = Modifier
) {
    var eyeOffset by remember { mutableStateOf(Offset.Zero) }
    var isAnimating by remember { mutableStateOf(false) }

    // 부드러운 애니메이션
    val animatedOffsetX by animateFloatAsState(
        targetValue = eyeOffset.x,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "eyeX"
    )
    val animatedOffsetY by animateFloatAsState(
        targetValue = eyeOffset.y,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "eyeY"
    )

    val screenSize = remember { mutableStateOf(Size.Zero) }
    val maxEyeMovement = 20f  // dp 단위 최대 이동 범위

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                screenSize.value = Size(size.width.toFloat(), size.height.toFloat())
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tapPosition ->
                        val center = Offset(
                            screenSize.value.width / 2f,
                            screenSize.value.height / 2f
                        )
                        // 탭 위치에서 중심까지의 방향 계산
                        val direction = tapPosition - center
                        val maxRadius = maxEyeMovement.dp.toPx()

                        // 최대 범위 내로 제한
                        val distance = direction.getDistance()
                        val normalizedDirection = if (distance > 0f) {
                            direction / distance * minOf(distance, maxRadius)
                        } else {
                            Offset.Zero
                        }

                        eyeOffset = normalizedDirection
                    }
                )
            }
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val eyeRadius = size.minDimension * 0.15f
        val pupilRadius = eyeRadius * 0.5f

        // 눈 외곽 (흰색)
        drawCircle(
            color = Color.White,
            radius = eyeRadius,
            center = center
        )

        // 눈동자 (검은색) - 애니메이션 적용
        drawCircle(
            color = Color.Black,
            radius = pupilRadius,
            center = center + Offset(animatedOffsetX, animatedOffsetY)
        )
    }
}
```

### 5.2 터치 시 반응 애니메이션 트리거

```kotlin
@Composable
fun RobotEyeWithReaction() {
    var reactionState by remember { mutableStateOf(ReactionState.IDLE) }

    // 깜빡임 애니메이션
    val blinkAnimation = remember { Animatable(1f) }

    LaunchedEffect(reactionState) {
        when (reactionState) {
            ReactionState.BLINK -> {
                // 눈 감기 → 열기
                blinkAnimation.animateTo(0f, tween(100))
                blinkAnimation.animateTo(1f, tween(100))
                reactionState = ReactionState.IDLE
            }
            ReactionState.SURPRISED -> {
                // 눈 커지기
                blinkAnimation.animateTo(1.3f, spring(
                    dampingRatio = Spring.DampingRatioHighBouncy
                ))
                delay(500)
                blinkAnimation.animateTo(1f, tween(300))
                reactionState = ReactionState.IDLE
            }
            ReactionState.HAPPY -> {
                // 눈 좁히기 (웃는 표정)
                blinkAnimation.animateTo(0.6f, tween(200))
                delay(1000)
                blinkAnimation.animateTo(1f, tween(300))
                reactionState = ReactionState.IDLE
            }
            else -> { /* IDLE */ }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { reactionState = ReactionState.BLINK },
                    onDoubleTap = { reactionState = ReactionState.SURPRISED },
                    onLongPress = { reactionState = ReactionState.HAPPY }
                )
            }
    ) {
        // blinkAnimation.value를 눈 높이 스케일에 적용
        RobotEyeCanvas(eyeScale = blinkAnimation.value)
    }
}

enum class ReactionState {
    IDLE, BLINK, SURPRISED, HAPPY
}
```

### 5.3 햅틱 피드백 (진동) 연동

```kotlin
@Composable
fun RobotEyeWithHaptics() {
    val view = LocalView.current
    val hapticFeedback = LocalHapticFeedback.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        // 방법 1: Compose HapticFeedback API
                        hapticFeedback.performHapticFeedback(
                            HapticFeedbackType.TextHandleMove
                        )
                    },
                    onLongPress = {
                        // 방법 2: View의 performHapticFeedback (더 다양한 옵션)
                        view.performHapticFeedback(
                            HapticFeedbackConstants.LONG_PRESS
                        )
                    },
                    onDoubleTap = {
                        // 방법 3: Vibrator API 직접 사용 (VIBRATE 권한 필요)
                        // val vibrator = context.getSystemService(Vibrator::class.java)
                        // vibrator?.vibrate(
                        //     VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE)
                        // )

                        // 권장: performHapticFeedback (권한 불필요)
                        view.performHapticFeedback(
                            HapticFeedbackConstants.CONFIRM
                        )
                    }
                )
            }
    ) {
        RobotEyeCanvas()
    }
}
```

**햅틱 피드백 상수 가이드:**

| 상수 | 용도 | 설명 |
|------|------|------|
| `LONG_PRESS` | 롱프레스 반응 | 꾸욱 누를 때 진동 |
| `VIRTUAL_KEY` | 가상 키 터치 | 가벼운 클릭 진동 |
| `KEYBOARD_TAP` | 키보드 터치 | 매우 가벼운 진동 |
| `CONFIRM` | 성공/확인 | 확인 진동 패턴 |
| `REJECT` | 실패/거부 | 거부 진동 패턴 |
| `GESTURE_START` | 제스처 시작 | 제스처 인식 시작 |
| `CLOCK_TICK` | 시계 틱 | 미세한 진동 |

**주의사항:**
- `View.performHapticFeedback()`은 `VIBRATE` 권한 불필요
- `Vibrator` API 직접 사용 시 `VIBRATE` 권한 필요
- Wear OS에서는 진동 모터가 작으므로 과도한 진동 패턴 지양

---

## 6. Wear OS 3 입력 관련 API

### 6.1 로터리 입력 (Rotary Input) - 크라운/베젤

Wear OS 디바이스의 물리적 회전 입력 3가지 소스:
1. **회전 사이드 버튼 (RSB)**: 대부분의 시계에 존재
2. **물리적 베젤**: 삼성 Galaxy Watch 시리즈
3. **터치 베젤**: 화면 주위 원형 터치 영역

```kotlin
@Composable
fun RobotEyeWithRotaryInput() {
    var brightness by remember { mutableFloatStateOf(1f) }

    // 스크롤 상태
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 로터리 입력으로 밝기 조절
            .onRotaryScrollEvent { event ->
                val delta = event.verticalScrollPixels
                brightness = (brightness + delta * 0.01f).coerceIn(0.1f, 1f)
                true  // 이벤트 소비
            }
            .focusRequester(rememberFocusRequester())
            .focusable()
    ) {
        RobotEyeCanvas(brightness = brightness)
    }
}
```

**Wear OS Compose Foundation의 로터리 스크롤 지원:**

```kotlin
// ScalingLazyColumn, TransformingLazyColumn, Picker는
// AppScaffold + ScreenScaffold 내에서 자동으로 로터리 스크롤 지원

@Composable
fun SettingsWithRotaryScroll() {
    AppScaffold {
        ScreenScaffold(
            scrollState = rememberTransformingLazyColumnState()
        ) {
            TransformingLazyColumn(
                state = it
            ) {
                // 로터리 입력으로 자연스러운 스크롤
                items(settingsList) { setting ->
                    SettingItem(setting)
                }
            }
        }
    }
}
```

### 6.2 물리 버튼 이벤트

```kotlin
class MainActivity : ComponentActivity() {

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            // 멀티펑션 버튼 1 (보통 상단 버튼)
            KeyEvent.KEYCODE_STEM_1 -> {
                // 로봇 눈 표정 변경
                toggleExpression()
                true
            }
            // 멀티펑션 버튼 2
            KeyEvent.KEYCODE_STEM_2 -> {
                // 설정 화면 열기
                navigateToSettings()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}
```

**사용 가능한 버튼 수 확인:**

```kotlin
val buttonCount = WearableButtons.getButtonCount(context)
// buttonCount > 1이면 멀티펑션 버튼이 존재
// 첫 번째 버튼(인덱스 0)은 항상 전원 버튼

// 버튼 위치 정보 (커스텀 가이드 표시용)
val buttonInfo = WearableButtons.getButtonInfo(activity, KeyEvent.KEYCODE_STEM_1)
buttonInfo?.let {
    val x = it.x  // 화면상 위치
    val y = it.y
}
```

### 6.3 손목 제스처 (Wrist Gesture) API

Wear OS의 시스템 레벨 손목 제스처 (앱에서 직접 제어 불가):

| 제스처 | 동작 | 설명 |
|--------|------|------|
| 손목 아래로 밀기 | 다음 항목/액션 선택 | 알림의 첫 번째 액션 실행 |
| 손목 위로 올리기 | 뒤로 가기 | 이전 화면으로 돌아가기 |
| 손목 흔들기 | 홈으로 가기 | 워치페이스로 복귀 |
| 느리게 돌린 후 빠르게 되돌리기 | 설정 메뉴 | 워치페이스에서만 동작 |

**참고:** 손목 제스처는 시스템 수준에서 처리되며, 앱에서 커스텀 손목 제스처를 정의할 수는 없다. 사용자가 시스템 설정에서 활성화/비활성화할 수 있다.

---

## 7. 로봇 눈 인터랙션 구현 설계

### 7.1 최종 아키텍처

```
[커스텀 런처 액티비티]
  └─ AppScaffold
      └─ HorizontalPager (3페이지: 타일 | 홈 | 최근앱)
          └─ Page 1 (홈): Box
              ├─ RobotEyeCanvas (눈 렌더링 레이어)
              └─ GestureDetectorOverlay (탭 감지 오버레이)
                  ├─ onTap → 눈동자 이동 + 깜빡임 + 햅틱
                  ├─ onDoubleTap → 놀란 표정 + 햅틱
                  ├─ onLongPress → 행복 표정 + 설정 접근
                  └─ 스와이프 → 소비 안 함 → HorizontalPager가 처리
```

### 7.2 통합 구현 코드

```kotlin
@Composable
fun AiboLauncherScreen() {
    val pagerState = rememberPagerState(
        initialPage = 1,  // 홈(로봇 눈)에서 시작
        pageCount = { 3 }
    )

    AppScaffold {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            gestureInclusion = PagerDefaults.gestureInclusion(pagerState)
        ) { page ->
            when (page) {
                0 -> TilesPage()
                1 -> RobotEyeHomePage()
                2 -> RecentAppsPage()
            }
        }
    }
}

@Composable
fun RobotEyeHomePage() {
    val view = LocalView.current
    val hapticFeedback = LocalHapticFeedback.current

    // 눈동자 상태
    var pupilOffset by remember { mutableStateOf(Offset.Zero) }
    var reactionState by remember { mutableStateOf(ReactionState.IDLE) }
    var screenCenter by remember { mutableStateOf(Offset.Zero) }

    // 애니메이션
    val animatedPupilX by animateFloatAsState(
        targetValue = pupilOffset.x,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pupilX"
    )
    val animatedPupilY by animateFloatAsState(
        targetValue = pupilOffset.y,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pupilY"
    )

    val eyeScale = remember { Animatable(1f) }

    // 반응 애니메이션 처리
    LaunchedEffect(reactionState) {
        when (reactionState) {
            ReactionState.BLINK -> {
                eyeScale.animateTo(0.1f, tween(80))
                eyeScale.animateTo(1f, tween(120))
                reactionState = ReactionState.IDLE
            }
            ReactionState.SURPRISED -> {
                eyeScale.animateTo(1.4f, spring(
                    dampingRatio = Spring.DampingRatioHighBouncy,
                    stiffness = Spring.StiffnessHigh
                ))
                delay(400)
                eyeScale.animateTo(1f, tween(300))
                reactionState = ReactionState.IDLE
            }
            ReactionState.HAPPY -> {
                eyeScale.animateTo(0.5f, tween(200))
                delay(1500)
                eyeScale.animateTo(1f, tween(300))
                reactionState = ReactionState.IDLE
            }
            ReactionState.IDLE -> { /* 대기 */ }
        }
    }

    // 일정 시간 후 눈동자 중앙 복귀
    LaunchedEffect(pupilOffset) {
        if (pupilOffset != Offset.Zero) {
            delay(2000)  // 2초 후 복귀
            pupilOffset = Offset.Zero
        }
    }

    ScreenScaffold {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    screenCenter = Offset(
                        size.width / 2f,
                        size.height / 2f
                    )
                }
        ) {
            // 로봇 눈 캔버스
            RobotEyeCanvas(
                pupilOffset = Offset(animatedPupilX, animatedPupilY),
                eyeScale = eyeScale.value,
                modifier = Modifier.fillMaxSize()
            )

            // 제스처 감지 오버레이
            // detectTapGestures는 탭만 소비하고 스와이프는 자동으로 부모에게 전달됨
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { tapPosition ->
                                // 1. 눈동자 이동
                                val direction = tapPosition - screenCenter
                                val maxMovement = 20.dp.toPx()
                                val distance = direction.getDistance()
                                pupilOffset = if (distance > 0f) {
                                    direction / distance * minOf(distance, maxMovement)
                                } else {
                                    Offset.Zero
                                }

                                // 2. 깜빡임 반응
                                reactionState = ReactionState.BLINK

                                // 3. 햅틱 피드백
                                view.performHapticFeedback(
                                    HapticFeedbackConstants.VIRTUAL_KEY
                                )
                            },
                            onDoubleTap = { tapPosition ->
                                reactionState = ReactionState.SURPRISED
                                view.performHapticFeedback(
                                    HapticFeedbackConstants.CONFIRM
                                )
                            },
                            onLongPress = { tapPosition ->
                                reactionState = ReactionState.HAPPY
                                view.performHapticFeedback(
                                    HapticFeedbackConstants.LONG_PRESS
                                )
                            }
                        )
                    }
            )
        }
    }
}

@Composable
fun RobotEyeCanvas(
    pupilOffset: Offset,
    eyeScale: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val eyeRadius = size.minDimension * 0.25f * eyeScale
        val pupilRadius = eyeRadius * 0.45f
        val irisRadius = eyeRadius * 0.7f

        // 배경
        drawCircle(
            color = Color(0xFF1A1A2E),
            radius = size.minDimension / 2f,
            center = center
        )

        // 눈 외곽 (흰색)
        drawCircle(
            color = Color.White,
            radius = eyeRadius,
            center = center
        )

        // 홍채 (색상)
        drawCircle(
            color = Color(0xFF4A9BD9),
            radius = irisRadius,
            center = center + pupilOffset
        )

        // 눈동자 (검은색)
        drawCircle(
            color = Color.Black,
            radius = pupilRadius,
            center = center + pupilOffset
        )

        // 하이라이트 (반사광)
        drawCircle(
            color = Color.White.copy(alpha = 0.7f),
            radius = pupilRadius * 0.3f,
            center = center + pupilOffset + Offset(
                -pupilRadius * 0.3f,
                -pupilRadius * 0.3f
            )
        )
    }
}
```

### 7.3 제스처 공존 동작 원리

```
사용자가 화면을 터치했을 때의 이벤트 흐름:

[터치 다운]
  └─ HorizontalPager의 pointerInput (Initial Pass)
      └─ GestureDetectorOverlay의 pointerInput (Main Pass)
          ├─ 이동 거리 < touchSlop → "탭"으로 판단
          │   └─ detectTapGestures가 onTap 호출
          │   └─ 이벤트 소비 (consume)
          │   └─ HorizontalPager는 스와이프 시작 안 함
          │
          └─ 이동 거리 >= touchSlop → "스와이프"로 판단
              └─ detectTapGestures가 탭 취소
              └─ 이벤트 미소비 → HorizontalPager가 스와이프 처리
              └─ 페이지 전환 발생
```

**핵심 포인트:**
- `detectTapGestures`는 내부적으로 터치 슬롭을 체크하여 탭인지 스와이프인지 자동으로 판단
- 탭이 아닌 경우 이벤트를 소비하지 않으므로 부모 컴포넌트(HorizontalPager)가 처리
- 이는 Compose의 기본 제스처 우선순위 시스템과 완벽하게 호환됨

---

## 8. 참고 링크

### 공식 문서
- [Understand gestures | Jetpack Compose](https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures)
- [Pointer input in Compose](https://developer.android.com/develop/ui/compose/touch-input/pointer-input)
- [Drag, swipe, and fling | Jetpack Compose](https://developer.android.com/develop/ui/compose/touch-input/pointer-input/drag-swipe-fling)
- [Touch and input in Compose](https://developer.android.com/develop/ui/compose/touch-input)
- [Detect common gestures (View)](https://developer.android.com/develop/ui/views/touch-and-input/gestures/detector)
- [Use Jetpack Compose on Wear OS](https://developer.android.com/training/wearables/compose)
- [Navigation with Compose for Wear OS](https://developer.android.com/training/wearables/compose/navigation)
- [Rotary input with Compose | Wear OS](https://developer.android.com/training/wearables/compose/rotary-input)
- [Physical buttons | Wear OS](https://developer.android.com/training/wearables/user-input/physical-buttons)
- [Exit full-screen activities on Wear | Wear OS](https://developer.android.com/training/wearables/views/exit)
- [Navigation | Wear OS Design](https://developer.android.com/design/ui/wear/guides/m2-5/behaviors-and-patterns/navigation)
- [Add haptic feedback to events](https://developer.android.com/develop/ui/views/haptics/haptic-feedback)
- [Android haptics API reference](https://developer.android.com/develop/ui/views/haptics/haptics-apis)
- [Nested scrolling modifiers](https://developer.android.com/develop/ui/compose/touch-input/scroll/nested-scroll-modifiers)

### Wear OS Compose Foundation API
- [HorizontalPager (Wear Foundation)](https://composables.com/docs/androidx.wear.compose/compose-foundation/composable-functions/HorizontalPager)

### 커뮤니티 & 라이브러리
- [Compose Extended Gestures (GitHub)](https://github.com/SmartToolFactory/Compose-Extended-Gestures) - onTouchEvent 대응 제스처 라이브러리
- [HorizontalPager + SwipeDismissableNavHost 충돌 이슈](https://github.com/google/accompanist/issues/994)
- [How Gestures Work in Jetpack Compose (ProAndroidDev)](https://proandroiddev.com/android-touch-system-part-5-how-gestures-work-in-jetpack-compose-ef7e74703b6a)
- [Nested Scrolling in Jetpack Compose (Android Developers Medium)](https://medium.com/androiddevelopers/understanding-nested-scrolling-in-jetpack-compose-eb57c1ea0af0)
- [Swipeable and NestedScroll modifiers (ProAndroidDev)](https://proandroiddev.com/how-to-master-swipeable-and-nestedscroll-modifiers-in-compose-bb0635d6a760)
- [Navigate your watch with wrist gestures](https://support.google.com/wearos/answer/6312406)

### Stack Overflow 참고
- [Combine detectTapGestures and detectDragGesturesAfterLongPress](https://stackoverflow.com/questions/72897579/combine-detecttapgestures-and-detectdraggesturesafterlongpress)
- [Multiple gestures in same Compose view](https://stackoverflow.com/questions/72972390/how-can-i-use-multiple-gesture-in-the-same-android-compose-view)
- [Best practice for Compose Wear OS navigation](https://stackoverflow.com/questions/77097445/best-practice-for-compose-wear-os-app-navigation)
- [Touch slop system-wide calibration](https://android.stackexchange.com/questions/208191/fine-tune-calibrate-system-wide-tap-vs-swipe-detection)

---

## 요약: 로봇 눈 인터랙션 핵심 설계 결론

1. **제스처 구분**: `detectTapGestures`를 사용하면 Compose가 내부적으로 터치 슬롭을 기반으로 탭과 스와이프를 자동 구분함
2. **스와이프 공존**: HorizontalPager + 탭 오버레이 패턴이 가장 안정적. 탭만 소비하고 스와이프는 자연스럽게 부모에게 전달됨
3. **반응 애니메이션**: `spring()` 애니메이션 + `Animatable`로 자연스러운 눈동자 이동 및 표정 변화 구현
4. **햅틱 피드백**: `View.performHapticFeedback()`으로 권한 없이 터치 반응 진동 제공
5. **추가 입력**: 로터리 입력(밝기/모드 조절), 물리 버튼(표정 전환)도 활용 가능

# Wear OS Canvas 기반 실시간 애니메이션 렌더링 리서치

> **목적**: Wear OS 원형 디스플레이에서 실시간 로봇 눈 애니메이션을 부드럽게 렌더링하기 위한 기술적 방법 조사
> **작성일**: 2026-03-26

---

## 목차
1. [Jetpack Compose Canvas API (Wear OS)](#1-jetpack-compose-canvas-api-wear-os)
2. [실시간 애니메이션 기법](#2-실시간-애니메이션-기법)
3. [성능 최적화](#3-성능-최적화)
4. [원형 디스플레이 최적화](#4-원형-디스플레이-최적화)
5. [Android View Canvas vs Compose Canvas](#5-android-view-canvas-vs-compose-canvas)
6. [Watch Face vs Launcher Activity 렌더링 차이](#6-watch-face-vs-launcher-activity-렌더링-차이)
7. [애니메이션 구현 패턴 비교표](#7-애니메이션-구현-패턴-비교표)
8. [로봇 눈 애니메이션 구현 전략 (종합 권장)](#8-로봇-눈-애니메이션-구현-전략-종합-권장)
9. [참고 링크](#9-참고-링크)

---

## 1. Jetpack Compose Canvas API (Wear OS)

### 1.1 Canvas 기본 사용법

Jetpack Compose의 `Canvas` 컴포저블은 `DrawScope`를 통해 2D 그래픽을 그린다. Wear OS에서도 동일한 API를 사용할 수 있다.

```kotlin
@Composable
fun RobotEyeCanvas() {
    Canvas(
        modifier = Modifier.fillMaxSize()
    ) {
        // DrawScope 내부에서 그리기 연산 수행
        // size.width, size.height로 캔버스 크기 접근
        val centerX = size.width / 2f
        val centerY = size.height / 2f
    }
}
```

### 1.2 기본 도형 그리기

| API | 용도 | 로봇 눈 활용 |
|-----|------|------------|
| `drawCircle()` | 원 그리기 | 눈동자, 홍채 |
| `drawOval()` | 타원 그리기 | 눈 외곽, 눈꺼풀 |
| `drawArc()` | 호 그리기 | 눈썹, 감정 표현 곡선 |
| `drawPath()` | 경로 그리기 | 복잡한 눈 형상 |
| `drawRect()` | 사각형 그리기 | 배경, 마스킹 영역 |
| `drawLine()` | 선 그리기 | 눈 테두리 디테일 |

```kotlin
Canvas(modifier = Modifier.fillMaxSize()) {
    val centerX = size.width / 2f
    val centerY = size.height / 2f

    // 눈 배경 (흰색 타원)
    drawOval(
        color = Color.White,
        topLeft = Offset(centerX - 80f, centerY - 50f),
        size = Size(160f, 100f)
    )

    // 홍채 (컬러 원)
    drawCircle(
        color = Color(0xFF2196F3),
        radius = 35f,
        center = Offset(centerX, centerY)
    )

    // 눈동자 (검은 원)
    drawCircle(
        color = Color.Black,
        radius = 18f,
        center = Offset(centerX, centerY)
    )

    // 하이라이트 (작은 흰색 원)
    drawCircle(
        color = Color.White,
        radius = 8f,
        center = Offset(centerX + 10f, centerY - 10f)
    )
}
```

### 1.3 Path와 베지어 커브로 복잡한 형상 그리기

로봇 눈의 유기적인 형태를 표현하려면 `Path`와 `cubicTo()`(3차 베지어 커브)를 활용한다.

```kotlin
Canvas(modifier = Modifier.fillMaxSize()) {
    val centerX = size.width / 2f
    val centerY = size.height / 2f

    // 눈 형상을 베지어 커브로 정의
    val eyePath = Path().apply {
        // 왼쪽 끝에서 시작
        moveTo(centerX - 100f, centerY)

        // 위쪽 곡선 (눈 위쪽 윤곽)
        cubicTo(
            x1 = centerX - 60f, y1 = centerY - 70f,  // 첫번째 제어점
            x2 = centerX + 60f, y2 = centerY - 70f,  // 두번째 제어점
            x3 = centerX + 100f, y3 = centerY          // 끝점
        )

        // 아래쪽 곡선 (눈 아래쪽 윤곽)
        cubicTo(
            x1 = centerX + 60f, y1 = centerY + 50f,
            x2 = centerX - 60f, y2 = centerY + 50f,
            x3 = centerX - 100f, y3 = centerY
        )

        close()
    }

    // 눈 형상 채우기
    drawPath(
        path = eyePath,
        color = Color.White,
        style = Fill
    )

    // 눈 테두리
    drawPath(
        path = eyePath,
        color = Color(0xFF333333),
        style = Stroke(width = 3f, cap = StrokeCap.Round)
    )
}
```

**PathParser 활용 (SVG Path Data)**:
복잡한 형상은 SVG path data 문자열로도 정의할 수 있다.

```kotlin
import androidx.compose.ui.graphics.vector.PathParser

val pathData = "M 60,100 C 60,40 140,40 140,100 C 140,140 60,140 60,100 Z"
val path = PathParser.createPathFromPathData(pathData).asComposePath()

Canvas(modifier = Modifier.fillMaxSize()) {
    drawPath(path = path, color = Color.White)
}
```

### 1.4 clipPath로 원형 마스킹

Wear OS의 원형 디스플레이에 맞추어 콘텐츠를 원형으로 클리핑한다.

```kotlin
Canvas(modifier = Modifier.fillMaxSize()) {
    val circlePath = Path().apply {
        addOval(Rect(0f, 0f, size.width, size.height))
    }

    // 원형 클리핑 적용
    clipPath(circlePath) {
        // 이 블록 내의 모든 그리기는 원형 영역에만 표시
        drawRect(color = Color.Black) // 배경

        // 눈 그리기...
        drawCircle(
            color = Color.White,
            radius = size.minDimension / 3f,
            center = Offset(size.width / 2f, size.height / 2f)
        )
    }
}
```

**drawWithContent 모디파이어를 이용한 클리핑**:

```kotlin
@Composable
fun CircularClippedContent(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                val path = Path().apply {
                    addOval(
                        Rect(
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = size.minDimension / 2f
                        )
                    )
                }
                clipPath(path) {
                    this@drawWithContent.drawContent()
                }
            }
    ) {
        content()
    }
}
```

### 1.5 그라데이션, 그림자 효과

```kotlin
Canvas(modifier = Modifier.fillMaxSize()) {
    val centerX = size.width / 2f
    val centerY = size.height / 2f

    // 방사형 그라데이션 (홍채 효과)
    val irisBrush = Brush.radialGradient(
        colors = listOf(
            Color(0xFF1565C0),  // 진한 파랑 (중심)
            Color(0xFF42A5F5),  // 중간 파랑
            Color(0xFF90CAF9)   // 연한 파랑 (가장자리)
        ),
        center = Offset(centerX, centerY),
        radius = 40f
    )

    drawCircle(
        brush = irisBrush,
        radius = 40f,
        center = Offset(centerX, centerY)
    )

    // 스윕 그라데이션 (원형 그라데이션)
    val sweepBrush = Brush.sweepGradient(
        colors = listOf(Color.Cyan, Color.Blue, Color.Magenta, Color.Cyan),
        center = Offset(centerX, centerY)
    )

    drawCircle(
        brush = sweepBrush,
        radius = 50f,
        center = Offset(centerX, centerY),
        style = Stroke(width = 4f)
    )
}
```

**그림자 효과 (drawIntoCanvas 활용)**:

```kotlin
Canvas(modifier = Modifier.fillMaxSize()) {
    drawIntoCanvas { canvas ->
        val paint = Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            // 그림자 설정
            setShadowLayer(
                12f,    // 블러 반경
                4f,     // X 오프셋
                4f,     // Y 오프셋
                android.graphics.Color.argb(80, 0, 0, 0) // 그림자 색상
            )
        }
        canvas.nativeCanvas.drawCircle(
            size.width / 2f,
            size.height / 2f,
            60f,
            paint
        )
    }
}
```

---

## 2. 실시간 애니메이션 기법

### 2.1 animateFloatAsState - 상태 기반 애니메이션

가장 간단한 방법. 상태 변화 시 자동으로 애니메이션된다.

```kotlin
@Composable
fun BlinkingEye() {
    var isBlinking by remember { mutableStateOf(false) }

    // 눈 열림 정도 (1.0 = 완전히 열림, 0.0 = 감은 상태)
    val eyeOpenness by animateFloatAsState(
        targetValue = if (isBlinking) 0f else 1f,
        animationSpec = tween(
            durationMillis = 150,
            easing = FastOutSlowInEasing
        ),
        label = "eyeOpenness"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val eyeHeight = 100f * eyeOpenness  // 눈 높이를 애니메이션

        drawOval(
            color = Color.White,
            topLeft = Offset(centerX - 80f, centerY - eyeHeight / 2f),
            size = Size(160f, eyeHeight.coerceAtLeast(2f))
        )
    }

    // 주기적 깜빡임 트리거
    LaunchedEffect(Unit) {
        while (true) {
            delay(3000L) // 3초마다
            isBlinking = true
            delay(150L)
            isBlinking = false
        }
    }
}
```

### 2.2 Animatable - 코루틴 기반 정밀 제어

더 세밀한 제어가 필요할 때. `animateTo`, `snapTo`, `animateDecay` 등을 활용한다.

```kotlin
@Composable
fun SmoothEyeMovement() {
    val pupilX = remember { Animatable(0f) }
    val pupilY = remember { Animatable(0f) }

    // 눈동자가 랜덤 위치로 이동
    LaunchedEffect(Unit) {
        while (true) {
            val targetX = Random.nextFloat() * 40f - 20f // -20 ~ +20
            val targetY = Random.nextFloat() * 30f - 15f // -15 ~ +15

            // 두 애니메이션을 동시에 실행
            launch {
                pupilX.animateTo(
                    targetValue = targetX,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                )
            }
            launch {
                pupilY.animateTo(
                    targetValue = targetY,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                )
            }

            delay(2000L) // 2초마다 새 위치
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f + pupilX.value
        val cy = size.height / 2f + pupilY.value

        // 눈 배경
        drawOval(
            color = Color.White,
            topLeft = Offset(size.width / 2f - 80f, size.height / 2f - 50f),
            size = Size(160f, 100f)
        )
        // 눈동자
        drawCircle(color = Color.Black, radius = 20f, center = Offset(cx, cy))
    }
}
```

### 2.3 rememberInfiniteTransition - 무한 반복 애니메이션

지속적으로 반복되는 애니메이션에 최적. **CPU 사용률 28.7% 감소, 메모리 압박 36.4% 감소** (커스텀 구현 대비)

```kotlin
@Composable
fun PulsatingEye() {
    val infiniteTransition = rememberInfiniteTransition(label = "eyePulse")

    // 맥박 효과 (크기 변화)
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    // 홍채 색상 변화
    val irisColor by infiniteTransition.animateColor(
        initialValue = Color(0xFF2196F3),
        targetValue = Color(0xFF1565C0),
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "color"
    )

    // 하이라이트 밝기 변화
    val highlightAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "highlight"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f

        // 맥박 스케일 적용
        scale(pulseScale) {
            drawCircle(color = irisColor, radius = 40f, center = Offset(cx, cy))
            drawCircle(color = Color.Black, radius = 18f, center = Offset(cx, cy))
        }

        // 하이라이트
        drawCircle(
            color = Color.White.copy(alpha = highlightAlpha),
            radius = 8f,
            center = Offset(cx + 12f, cy - 12f)
        )
    }
}
```

### 2.4 LaunchedEffect + withFrameMillis - 게임 루프 패턴

**가장 유연한 방식**. 프레임 단위로 상태를 직접 업데이트한다. 물리 시뮬레이션, 복잡한 연동 애니메이션에 적합하다.

```kotlin
@Composable
fun GameLoopEyeAnimation() {
    // 애니메이션 상태
    var pupilX by remember { mutableFloatStateOf(0f) }
    var pupilY by remember { mutableFloatStateOf(0f) }
    var targetX by remember { mutableFloatStateOf(0f) }
    var targetY by remember { mutableFloatStateOf(0f) }
    var blinkProgress by remember { mutableFloatStateOf(1f) } // 1=열림, 0=닫힘

    // 프레임 루프
    LaunchedEffect(Unit) {
        var lastFrameTime = 0L

        while (true) {
            withFrameMillis { frameTimeMillis ->
                val deltaTime = if (lastFrameTime == 0L) {
                    16f // 첫 프레임은 ~16ms로 가정
                } else {
                    (frameTimeMillis - lastFrameTime).toFloat()
                }
                lastFrameTime = frameTimeMillis

                // 부드러운 눈동자 추적 (lerp 기반)
                val lerpFactor = (deltaTime / 200f).coerceIn(0f, 1f)
                pupilX += (targetX - pupilX) * lerpFactor
                pupilY += (targetY - pupilY) * lerpFactor
            }
        }
    }

    // 랜덤 타겟 위치 변경
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(1500, 4000))
            targetX = Random.nextFloat() * 30f - 15f
            targetY = Random.nextFloat() * 20f - 10f
        }
    }

    // 깜빡임 루프
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2000, 6000))
            // 눈 감기
            val closeAnim = Animatable(1f)
            closeAnim.animateTo(0f, tween(80))
            blinkProgress = closeAnim.value
            // 눈 뜨기
            closeAnim.animateTo(1f, tween(120))
            blinkProgress = closeAnim.value
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val eyeHeight = 100f * blinkProgress

        // 눈 외곽
        drawOval(
            color = Color.White,
            topLeft = Offset(cx - 80f, cy - eyeHeight / 2f),
            size = Size(160f, eyeHeight.coerceAtLeast(2f))
        )

        if (blinkProgress > 0.1f) {
            // 눈동자 (클리핑 적용)
            val eyeClip = Path().apply {
                addOval(
                    Rect(
                        offset = Offset(cx - 80f, cy - eyeHeight / 2f),
                        size = Size(160f, eyeHeight)
                    )
                )
            }
            clipPath(eyeClip) {
                drawCircle(
                    color = Color(0xFF2196F3),
                    radius = 35f,
                    center = Offset(cx + pupilX, cy + pupilY)
                )
                drawCircle(
                    color = Color.Black,
                    radius = 18f,
                    center = Offset(cx + pupilX, cy + pupilY)
                )
            }
        }
    }
}
```

### 2.5 withFrameNanos를 이용한 정밀 프레임 동기화

```kotlin
LaunchedEffect(Unit) {
    var previousNanos = 0L

    while (true) {
        withFrameNanos { currentNanos ->
            val deltaNanos = if (previousNanos == 0L) 0L
                            else currentNanos - previousNanos
            previousNanos = currentNanos

            val deltaSeconds = deltaNanos / 1_000_000_000f

            // 물리 기반 업데이트
            // velocity += acceleration * deltaSeconds
            // position += velocity * deltaSeconds
            updatePhysics(deltaSeconds)
        }
    }
}
```

### 2.6 60fps 유지 전략

| 전략 | 설명 | 효과 |
|------|------|------|
| `Modifier.graphicsLayer{}` 사용 | draw phase에서만 실행 | 리컴포지션 건너뜀 |
| 상태 읽기 지연 (deferred reads) | 람다 내부에서 상태 읽기 | 불필요한 리컴포지션 방지 |
| `remember`로 객체 캐싱 | Path, Paint 등 재사용 | 객체 할당 제거 |
| 프레임 타임 기반 보간 | deltaTime 기반 업데이트 | 프레임 드롭 대응 |

```kotlin
// graphicsLayer 활용 - draw phase만 트리거
Box(
    modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
            // 이 블록은 draw phase에서만 실행됨
            scaleX = animatedScale.value
            scaleY = animatedScale.value
            alpha = animatedAlpha.value
        }
)
```

---

## 3. 성능 최적화

### 3.1 Wear OS에서의 GPU 가속

Wear OS 기기에서 하드웨어 가속 캔버스를 사용하면 렌더링 성능이 크게 향상된다.

- **Android 9 (API 28) 이상**: Wear OS에서 하드웨어 가속 사용 가능
- **표준 View**: 자동으로 하드웨어 가속
- **Watch Face Canvas**: 기본적으로 소프트웨어 렌더링 (명시적 설정 필요)
- **Compose Canvas**: 기본적으로 하드웨어 가속

```kotlin
// 하드웨어 가속 확인
Canvas(modifier = Modifier.fillMaxSize()) {
    drawIntoCanvas { canvas ->
        val isHwAccelerated = canvas.nativeCanvas.isHardwareAccelerated
        // true이면 GPU 가속 사용 중
    }
}
```

**하드웨어 가속에서 지원되지 않는 연산**:
- 일부 `PorterDuff.Mode`
- 특정 `PathEffect`
- 복잡한 `Shader` 조합

> **Tip**: `Canvas.isHardwareAccelerated()` 로 확인하고, 지원되지 않는 연산은 대체 구현을 준비한다.

### 3.2 Canvas 렌더링 성능 팁

```kotlin
@Composable
fun OptimizedEyeCanvas() {
    // Path 객체 캐싱 (매 프레임 재생성 방지)
    val eyePath = remember { Path() }
    val clipPath = remember { Path() }
    val paint = remember { Paint() }

    // Brush 캐싱
    val irisBrush = remember {
        Brush.radialGradient(
            colors = listOf(Color(0xFF1565C0), Color(0xFF42A5F5)),
            center = Offset.Zero, // 나중에 translate로 이동
            radius = 40f
        )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        // Path 재사용 (reset 후 재구성)
        eyePath.reset()
        eyePath.addOval(
            Rect(center = center, radius = 80f)
        )

        drawPath(path = eyePath, color = Color.White)
    }
}
```

### 3.3 불필요한 리컴포지션 방지

```kotlin
// BAD: 매 프레임 리컴포지션 발생
@Composable
fun BadExample(animationProgress: Float) {
    // animationProgress가 바뀔 때마다 전체 리컴포지션
    Box(
        modifier = Modifier
            .size((100 * animationProgress).dp) // layout phase 변경!
    )
}

// GOOD: draw phase에서만 변경
@Composable
fun GoodExample(animationProgress: State<Float>) {
    Box(
        modifier = Modifier
            .size(100.dp)
            .graphicsLayer {
                // composition/layout 건너뛰고 draw phase만 실행
                scaleX = animationProgress.value
                scaleY = animationProgress.value
            }
    )
}

// BEST: Canvas + 상태 읽기 지연
@Composable
fun BestExample(animationProgress: State<Float>) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Canvas의 onDraw 람다는 draw phase에서만 실행
        val progress = animationProgress.value
        drawCircle(
            color = Color.Blue,
            radius = 50f * progress
        )
    }
}
```

### 3.4 메모리 관리

```kotlin
@Composable
fun MemoryEfficientEye() {
    // 비트맵 캐싱 (한 번만 로드)
    val eyeTexture = remember {
        // 비트맵 로드는 Composition 시 한 번만
        BitmapFactory.decodeResource(resources, R.drawable.eye_texture)
    }

    // ImageBitmap으로 변환 (캐싱)
    val imageBitmap = remember(eyeTexture) {
        eyeTexture.asImageBitmap()
    }

    // drawWithCache 활용 - 사이즈 변경 시에만 재계산
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                // 이 블록은 사이즈가 변경될 때만 실행
                val path = Path().apply {
                    addOval(Rect(0f, 0f, size.width, size.height))
                }

                onDrawBehind {
                    // 이 블록은 매 프레임 실행 (가볍게 유지)
                    clipPath(path) {
                        drawImage(imageBitmap)
                    }
                }
            }
    )
}
```

### 3.5 배터리 소모 최소화

| 전략 | 절감 효과 | 구현 방법 |
|------|----------|----------|
| 30fps 제한 | ~50% 전력 절감 (vs 60fps) | `interactiveDrawModeUpdateDelayMillis = 33L` |
| Ambient 모드 애니메이션 중단 | 높음 | `AmbientLifecycleCallback` 활용 |
| 부분 invalidate | 중간 | 변경 영역만 다시 그리기 |
| Paint 필터링 비활성화 (Ambient) | 낮음 | `paint.isFilterBitmap = false` |
| OLED 검은 배경 활용 | 높음 | 검은 픽셀은 전력 소모 없음 |
| 불필요한 센서 폴링 제거 | 높음 | 필요시에만 센서 접근 |

```kotlin
@Composable
fun BatteryEfficientEye(isAmbient: Boolean) {
    val frameDelay = if (isAmbient) {
        // Ambient: 1분 단위 업데이트 (거의 정적)
        Long.MAX_VALUE
    } else {
        // Interactive: 30fps (33ms 간격)
        33L
    }

    if (!isAmbient) {
        // Interactive 모드에서만 애니메이션 실행
        LaunchedEffect(Unit) {
            while (true) {
                withFrameMillis { /* 애니메이션 업데이트 */ }
            }
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        if (isAmbient) {
            // Ambient: 최소한의 렌더링 (흰색 윤곽만)
            drawCircle(
                color = Color.White,
                radius = 40f,
                center = center,
                style = Stroke(width = 2f)
            )
        } else {
            // Interactive: 풀 렌더링
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF2196F3), Color(0xFF1565C0))
                ),
                radius = 40f,
                center = center
            )
        }
    }
}
```

### 3.6 Ambient Mode 대응

```kotlin
class MainActivity : ComponentActivity() {
    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            // 애니메이션 중단, 저전력 렌더링으로 전환
            isAmbientMode.value = true
        }

        override fun onExitAmbient() {
            // 애니메이션 재개, 풀 렌더링으로 전환
            isAmbientMode.value = false
        }

        override fun onUpdateAmbient() {
            // Ambient 모드에서 주기적 업데이트 (1분 단위)
        }
    }

    private val ambientObserver = AmbientLifecycleObserver(this, ambientCallback)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
    }
}
```

### 3.7 성능 벤치마크 수치

| 항목 | 수치 | 출처 |
|------|------|------|
| 목표 프레임 렌더링 시간 | < 16ms (60fps), < 33ms (30fps) | Android 공식 |
| `AnimatedVisibility` 에너지 효율 | 커스텀 대비 41.3% 절감 | Research 논문 |
| `rememberInfiniteTransition` CPU 효율 | 커스텀 대비 28.7% 절감 | Research 논문 |
| `rememberInfiniteTransition` 메모리 효율 | 커스텀 대비 36.4% 절감 | Research 논문 |
| 스톡 워치페이스 Ambient 전력 | 8.3 ~ 11.7 mW | Google 2023 |
| 3rd party 워치페이스 Ambient 전력 | > 15.2 mW (68%) | Google 2023 |
| AOD OPR (On-Pixel Ratio) 제한 | 15% 이하 | Google Play 요구사항 |

---

## 4. 원형 디스플레이 최적화

### 4.1 원형 클리핑 (Circular Clipping)

```kotlin
@Composable
fun CircularDisplay() {
    // 방법 1: clip 모디파이어
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
    ) {
        // 원형으로 클리핑된 콘텐츠
        EyeAnimationContent()
    }

    // 방법 2: Canvas 내부에서 clipPath
    Canvas(modifier = Modifier.fillMaxSize()) {
        val circleClip = Path().apply {
            addOval(Rect(0f, 0f, size.width, size.height))
        }
        clipPath(circleClip) {
            // 원형 영역 내 그리기
            drawRect(color = Color.Black)
            // ... 눈 애니메이션
        }
    }
}
```

### 4.2 원형 화면에서의 좌표 계산

```kotlin
Canvas(modifier = Modifier.fillMaxSize()) {
    val screenRadius = size.minDimension / 2f
    val centerX = size.width / 2f
    val centerY = size.height / 2f

    // 극좌표 → 직교좌표 변환
    fun polarToCartesian(
        angle: Float,     // 각도 (라디안)
        distance: Float   // 중심으로부터의 거리
    ): Offset {
        return Offset(
            x = centerX + cos(angle) * distance,
            y = centerY + sin(angle) * distance
        )
    }

    // 원형 화면 내접 사각형 계산
    val insetRadius = screenRadius * 0.707f // sqrt(2)/2
    val safeRect = Rect(
        left = centerX - insetRadius,
        top = centerY - insetRadius,
        right = centerX + insetRadius,
        bottom = centerY + insetRadius
    )

    // 안전 영역 내에서 콘텐츠 배치
    drawRect(
        color = Color.DarkGray.copy(alpha = 0.3f),
        topLeft = Offset(safeRect.left, safeRect.top),
        size = Size(safeRect.width, safeRect.height),
        style = Stroke(width = 1f)
    )
}
```

### 4.3 Chin(턱) 있는 원형 디스플레이 대응

일부 Wear OS 기기는 하단에 "chin" (플랫 타이어)이 있다.

```kotlin
@Composable
fun ChinAwareEyeDisplay() {
    val chinSize = remember { mutableIntStateOf(0) }

    // WindowInsets로 chin 크기 감지
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { /* 크기 정보 */ }
    ) {
        // chin 크기를 고려한 콘텐츠 배치
        AndroidView(
            factory = { context ->
                FrameLayout(context).apply {
                    setOnApplyWindowInsetsListener { _, insets ->
                        chinSize.intValue = insets.systemWindowInsetBottom
                        insets
                    }
                }
            }
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val effectiveHeight = size.height - chinSize.intValue
            val centerY = effectiveHeight / 2f

            // chin을 고려한 중심점 사용
            drawCircle(
                color = Color.White,
                radius = 40f,
                center = Offset(size.width / 2f, centerY)
            )
        }
    }
}
```

### 4.4 WindowInsets 처리 (Compose for Wear OS)

```kotlin
@Composable
fun WearOSEyeScreen() {
    // Wear OS에서의 안전 영역
    Scaffold(
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    WindowInsets.systemBars
                        .only(WindowInsetsSides.All)
                        .asPaddingValues()
                ),
            contentAlignment = Alignment.Center
        ) {
            // 눈 애니메이션 캔버스
            RobotEyeCanvas()
        }
    }
}
```

### 4.5 원형 디스플레이 실전 팁

| 팁 | 설명 |
|----|------|
| 중심 기준 레이아웃 | 모든 요소를 화면 중심 기준으로 배치 |
| 가장자리 여백 | 원형 테두리에서 최소 5% 여백 유지 |
| 내접 사각형 활용 | 텍스트는 내접 사각형(70.7% 크기) 안에 배치 |
| 극좌표 계산 | 원형 배치 시 극좌표 → 직교좌표 변환 활용 |
| chin 대응 | `WindowInsets.systemWindowInsetBottom` 으로 chin 크기 감지 |
| 가장자리 콘텐츠 회피 | 원형 가장자리의 곡률로 인한 왜곡 고려 |

---

## 5. Android View Canvas vs Compose Canvas

### 5.1 비교표

| 특성 | SurfaceView | TextureView | Custom View (onDraw) | Compose Canvas |
|------|-------------|-------------|---------------------|---------------|
| **렌더링 스레드** | 별도 스레드 | UI 스레드/GPU | UI 스레드 | UI 스레드 |
| **하드웨어 가속** | 소프트웨어만 | GPU 컴포지팅 | API 11+ 하드웨어 | 기본 하드웨어 |
| **알파/회전** | 제한적 | 우수 | 보통 | 우수 |
| **오버레이** | 하드웨어 오버레이 | GPU 합성 | 뷰 계층 | Compose 계층 |
| **성능** | 높음 (별도 스레드) | 중간 | 중간 | 중간~높음 |
| **개발 편의성** | 낮음 | 낮음 | 중간 | 높음 |
| **Wear OS 호환** | 가능 | 가능 | 가능 | 권장 |
| **애니메이션 API** | 수동 | 수동 | 수동/Animator | Compose Animation |
| **리컴포지션 영향** | 없음 | 없음 | 없음 | 있음 (최적화 가능) |

### 5.2 SurfaceView / TextureView 방식

```kotlin
// SurfaceView: 별도 스레드에서 캔버스 렌더링
class EyeSurfaceView(context: Context) : SurfaceView(context),
    SurfaceHolder.Callback, Runnable {

    private var running = false
    private var renderThread: Thread? = null

    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        running = true
        renderThread = Thread(this).apply { start() }
    }

    override fun run() {
        while (running) {
            val canvas = holder.lockCanvas() ?: continue
            try {
                // 별도 스레드에서 그리기 (항상 소프트웨어 렌더링)
                canvas.drawColor(Color.BLACK)
                drawEye(canvas)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
            Thread.sleep(33) // ~30fps
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        running = false
        renderThread?.join()
    }
}
```

### 5.3 Custom View의 onDraw() 방식

```kotlin
class EyeView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    }
    private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
    }

    private var pupilOffsetX = 0f
    private var pupilOffsetY = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2000L
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            pupilOffsetX = sin(it.animatedFraction * 2 * PI.toFloat()) * 20f
            invalidate() // 다시 그리기 요청
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f

        // 하드웨어 가속 활용 (API 11+)
        canvas.drawOval(cx - 80f, cy - 50f, cx + 80f, cy + 50f, eyePaint)
        canvas.drawCircle(cx + pupilOffsetX, cy + pupilOffsetY, 20f, pupilPaint)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
```

### 5.4 어떤 방식이 Wear OS 애니메이션에 적합한가?

| 사용 사례 | 권장 방식 | 이유 |
|-----------|----------|------|
| **일반 Activity 내 애니메이션** | **Compose Canvas** | 하드웨어 가속, 선언적 API, 애니메이션 통합 |
| **Watch Face 서비스** | **CanvasRenderer (View Canvas)** | WatchFaceService 요구사항, 시스템 통합 |
| **고성능 게임급 렌더링** | **SurfaceView** | 별도 스레드, UI 블로킹 없음 |
| **복잡한 합성 효과** | **TextureView** | GPU 합성, 알파/변환 지원 |

**로봇 눈 애니메이션 권장**: **Compose Canvas** (Activity 기반)
- 이유: 선언적 애니메이션 API와 자연스러운 통합, 하드웨어 가속 기본 지원, 상태 관리 용이

---

## 6. Watch Face vs Launcher Activity 렌더링 차이

### 6.1 비교표

| 특성 | Watch Face Service | Launcher Activity |
|------|-------------------|-------------------|
| **기반 클래스** | `WatchFaceService` | `ComponentActivity` |
| **렌더러** | `Renderer.CanvasRenderer` | Compose Canvas |
| **생명주기** | 서비스 (항시 실행) | Activity (필요시) |
| **AOD 지원** | 내장 (Ambient 콜백) | `AmbientLifecycleObserver` 필요 |
| **프레임 제어** | `interactiveDrawModeUpdateDelayMillis` | `withFrameMillis` / 애니메이션 API |
| **시스템 통합** | Complications, 설정 에디터 | 없음 |
| **사용자 접근** | 워치페이스 선택 | 앱 런처에서 실행 |
| **배터리 영향** | 높음 (항시 실행) | 낮음 (필요시만) |
| **2026년 요구사항** | Watch Face Format (XML) 필수 | 변화 없음 |
| **커스텀 렌더링 자유도** | 높음 (Canvas 직접 제어) | 매우 높음 (Compose 전체) |

### 6.2 Watch Face Service에서의 Canvas 렌더링

```kotlin
class RobotEyeWatchFace : WatchFaceService() {

    override fun createUserStyleSchema() = UserStyleSchema(emptyList())

    override fun createComplicationSlotsManager(
        currentUserStyleRepository: CurrentUserStyleRepository
    ) = ComplicationSlotsManager(emptyList(), currentUserStyleRepository)

    override suspend fun createWatchFace(
        surfaceHolder: SurfaceHolder,
        watchState: WatchState,
        complicationSlotsManager: ComplicationSlotsManager,
        currentUserStyleRepository: CurrentUserStyleRepository
    ): WatchFace {
        val renderer = RobotEyeRenderer(
            context = applicationContext,
            surfaceHolder = surfaceHolder,
            watchState = watchState,
            complicationSlotsManager = complicationSlotsManager,
            currentUserStyleRepository = currentUserStyleRepository,
            canvasType = CanvasType.HARDWARE // 하드웨어 가속
        )
        return WatchFace(WatchFaceType.DIGITAL, renderer)
    }
}

class RobotEyeRenderer(
    private val context: Context,
    surfaceHolder: SurfaceHolder,
    watchState: WatchState,
    complicationSlotsManager: ComplicationSlotsManager,
    currentUserStyleRepository: CurrentUserStyleRepository,
    canvasType: Int
) : Renderer.CanvasRenderer(
    surfaceHolder = surfaceHolder,
    currentUserStyleRepository = currentUserStyleRepository,
    watchState = watchState,
    canvasType = canvasType,
    interactiveDrawModeUpdateDelayMillis = 33L // ~30fps
) {
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pupilX = 0f
    private var pupilY = 0f

    override fun render(
        canvas: Canvas,
        bounds: Rect,
        zonedDateTime: ZonedDateTime
    ) {
        val cx = bounds.centerX().toFloat()
        val cy = bounds.centerY().toFloat()
        val isAmbient = renderParameters.drawMode == DrawMode.AMBIENT

        // 배경
        canvas.drawColor(
            if (isAmbient) android.graphics.Color.BLACK
            else android.graphics.Color.DKGRAY
        )

        if (isAmbient) {
            // Ambient: 최소 렌더링
            eyePaint.color = android.graphics.Color.WHITE
            eyePaint.style = Paint.Style.STROKE
            eyePaint.strokeWidth = 2f
            canvas.drawCircle(cx, cy, 40f, eyePaint)
        } else {
            // Interactive: 풀 렌더링
            eyePaint.color = android.graphics.Color.WHITE
            eyePaint.style = Paint.Style.FILL
            canvas.drawOval(cx - 80f, cy - 50f, cx + 80f, cy + 50f, eyePaint)

            // 눈동자 애니메이션
            updatePupilPosition(zonedDateTime)
            pupilPaint.color = android.graphics.Color.BLACK
            canvas.drawCircle(cx + pupilX, cy + pupilY, 20f, pupilPaint)
        }
    }

    override fun renderHighlightLayer(
        canvas: Canvas,
        bounds: Rect,
        zonedDateTime: ZonedDateTime
    ) {
        // Complication 하이라이트 렌더링
    }

    private fun updatePupilPosition(time: ZonedDateTime) {
        val seconds = time.second + time.nano / 1_000_000_000f
        pupilX = sin(seconds * 0.5f) * 15f
        pupilY = cos(seconds * 0.3f) * 10f
    }
}
```

### 6.3 Launcher Activity에서의 Canvas 렌더링

```kotlin
class RobotEyeActivity : ComponentActivity() {
    private val isAmbient = mutableStateOf(false)

    private val ambientCallback = object :
        AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            isAmbient.value = true
        }
        override fun onExitAmbient() {
            isAmbient.value = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(AmbientLifecycleObserver(this, ambientCallback))

        setContent {
            RobotEyeScreen(isAmbient = isAmbient.value)
        }
    }
}

@Composable
fun RobotEyeScreen(isAmbient: Boolean) {
    val pupilX = remember { Animatable(0f) }
    val pupilY = remember { Animatable(0f) }

    if (!isAmbient) {
        // Interactive 모드에서만 애니메이션
        LaunchedEffect(Unit) {
            while (true) {
                launch {
                    pupilX.animateTo(
                        Random.nextFloat() * 30f - 15f,
                        spring(stiffness = Spring.StiffnessLow)
                    )
                }
                launch {
                    pupilY.animateTo(
                        Random.nextFloat() * 20f - 10f,
                        spring(stiffness = Spring.StiffnessLow)
                    )
                }
                delay(2000)
            }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape) // 원형 클리핑
    ) {
        // 배경
        drawRect(color = if (isAmbient) Color.Black else Color(0xFF1A1A2E))

        val cx = size.width / 2f
        val cy = size.height / 2f

        if (isAmbient) {
            // Ambient: 윤곽선만
            drawCircle(
                color = Color.White,
                radius = 40f,
                center = Offset(cx, cy),
                style = Stroke(2f)
            )
        } else {
            // Interactive: 풀 렌더링 + 애니메이션
            drawOval(
                color = Color.White,
                topLeft = Offset(cx - 80f, cy - 50f),
                size = Size(160f, 100f)
            )
            drawCircle(
                color = Color(0xFF2196F3),
                radius = 35f,
                center = Offset(cx + pupilX.value, cy + pupilY.value)
            )
            drawCircle(
                color = Color.Black,
                radius = 18f,
                center = Offset(cx + pupilX.value, cy + pupilY.value)
            )
        }
    }
}
```

### 6.4 Always-on Display (AOD) 모드

```kotlin
// AOD 핵심 규칙:
// 1. OPR(On-Pixel Ratio) 15% 이하 유지
// 2. 초 단위 애니메이션 금지
// 3. 밝은 색상 최소화
// 4. 번인 방지 (OLED): 콘텐츠 위치 주기적 이동

@Composable
fun AODEyeDisplay(isAmbient: Boolean) {
    // 번인 방지용 오프셋
    var burnInOffsetX by remember { mutableIntStateOf(0) }
    var burnInOffsetY by remember { mutableIntStateOf(0) }

    if (isAmbient) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000) // 1분마다
                burnInOffsetX = Random.nextInt(-5, 6)
                burnInOffsetY = Random.nextInt(-5, 6)
            }
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f + burnInOffsetX
        val cy = size.height / 2f + burnInOffsetY

        if (isAmbient) {
            // AOD: 단색 흰색 윤곽선, 최소 픽셀
            drawCircle(
                color = Color.White,
                radius = 30f,
                center = Offset(cx, cy),
                style = Stroke(width = 1f)
            )
            // 작은 점으로 눈동자 표시
            drawCircle(
                color = Color.White,
                radius = 5f,
                center = Offset(cx, cy)
            )
        }
    }
}
```

### 6.5 WatchFaceService vs 일반 Activity 선택 기준

| 기준 | Watch Face Service | Launcher Activity |
|------|-------------------|-------------------|
| **목적** | 시계 배경 UI | 독립 앱 |
| **항시 표시** | O | 설정 필요 (Always-on) |
| **Compose 사용** | X (View Canvas) | O |
| **애니메이션 자유도** | 제한적 (성능/배터리 고려) | 높음 |
| **배포** | Watch Face 마켓 | Play Store 앱 |
| **2026년 제약** | Watch Face Format 필수 | 제약 없음 |
| **로봇 눈 적합도** | 낮음 (WFF 제약) | **높음 (권장)** |

> **결론**: 로봇 눈 애니메이션처럼 복잡한 실시간 애니메이션은 **Launcher Activity + Compose Canvas** 방식이 가장 적합하다. Watch Face Format(2026.01~)은 XML 선언적 형식이므로 복잡한 프로그래밍 기반 애니메이션에 제약이 크다.

---

## 7. 애니메이션 구현 패턴 비교표

### 7.1 애니메이션 API 비교

| API | 복잡도 | 유연성 | 성능 | 사용 사례 |
|-----|--------|--------|------|----------|
| `animateFloatAsState` | 낮음 | 낮음 | 높음 | 단순 상태 전환 (깜빡임 on/off) |
| `Animatable` | 중간 | 높음 | 높음 | 코루틴 기반 정밀 제어 (눈동자 이동) |
| `rememberInfiniteTransition` | 낮음 | 중간 | **최고** | 무한 반복 (맥박, 빛남 효과) |
| `updateTransition` | 중간 | 높음 | 높음 | 다중 속성 동시 전환 (감정 변화) |
| `LaunchedEffect + withFrameMillis` | 높음 | **최고** | 중간 | 게임 루프, 물리 시뮬레이션 |

### 7.2 렌더링 방식 비교

| 방식 | 하드웨어 가속 | 별도 스레드 | Compose 통합 | 권장 상황 |
|------|-------------|-----------|-------------|----------|
| Compose Canvas | O | X | 완전 통합 | **일반 앱 UI (권장)** |
| Custom View onDraw | O (API 11+) | X | AndroidView 래핑 | 레거시 코드 |
| SurfaceView | X | O | 제한적 | 고성능 게임급 |
| TextureView | O | O | 제한적 | 비디오/복잡 합성 |
| CanvasRenderer | O (설정시) | 서비스 스레드 | X | Watch Face |

### 7.3 로봇 눈 애니메이션별 권장 API

| 애니메이션 효과 | 권장 API | 이유 |
|----------------|----------|------|
| 눈 깜빡임 | `Animatable` | 빠른 open/close 전환, 정밀 타이밍 |
| 눈동자 이동 | `Animatable` + `spring()` | 자연스러운 물리 기반 이동 |
| 홍채 색상 변화 | `rememberInfiniteTransition` | 지속적 색상 순환, 에너지 효율 |
| 감정 표현 전환 | `updateTransition` | 눈 형태+크기+색상 동시 변경 |
| 맥박/호흡 효과 | `rememberInfiniteTransition` | 무한 반복 스케일 변화 |
| 시선 추적 (센서) | `LaunchedEffect + withFrameMillis` | 실시간 센서 데이터 반영 |
| 복합 애니메이션 | `LaunchedEffect + withFrameMillis` | 여러 효과 동시 제어 |

---

## 8. 로봇 눈 애니메이션 구현 전략 (종합 권장)

### 8.1 아키텍처 권장

```
[Activity (Compose)]
    └── [RobotEyeScreen Composable]
         ├── [AnimationController] - 애니메이션 상태 관리
         │    ├── BlinkController (Animatable)
         │    ├── PupilController (Animatable + spring)
         │    ├── EmotionController (updateTransition)
         │    └── AmbientEffects (rememberInfiniteTransition)
         │
         └── [RobotEyeCanvas] - 렌더링
              ├── Background Layer
              ├── Eye Shape Layer (Path + clipPath)
              ├── Iris Layer (Brush.radialGradient)
              ├── Pupil Layer
              ├── Highlight Layer
              └── Eyelid Layer (감정 표현)
```

### 8.2 핵심 구현 예제 (통합)

```kotlin
@Composable
fun RobotEyeScreen(isAmbient: Boolean = false) {
    // 애니메이션 상태
    val blinkProgress = remember { Animatable(1f) }
    val pupilX = remember { Animatable(0f) }
    val pupilY = remember { Animatable(0f) }

    // 무한 반복 효과
    val infiniteTransition = rememberInfiniteTransition(label = "ambient")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            tween(2000, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val highlightAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(1500),
            RepeatMode.Reverse
        ),
        label = "highlight"
    )

    // 깜빡임 루프 (Interactive만)
    if (!isAmbient) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2500, 5000))
                blinkProgress.animateTo(0f, tween(80))
                blinkProgress.animateTo(1f, tween(120))
            }
        }

        // 시선 이동 루프
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(1500, 3500))
                launch {
                    pupilX.animateTo(
                        Random.nextFloat() * 24f - 12f,
                        spring(stiffness = Spring.StiffnessLow)
                    )
                }
                launch {
                    pupilY.animateTo(
                        Random.nextFloat() * 16f - 8f,
                        spring(stiffness = Spring.StiffnessLow)
                    )
                }
            }
        }
    }

    // 캐싱된 Path 객체
    val eyeShapePath = remember { Path() }
    val clipCirclePath = remember { Path() }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val screenR = size.minDimension / 2f

        // 배경
        drawRect(color = if (isAmbient) Color.Black else Color(0xFF0D1117))

        if (isAmbient) {
            // === AOD 모드 ===
            drawCircle(
                color = Color.White,
                radius = screenR * 0.25f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f)
            )
            drawCircle(
                color = Color.White,
                radius = 4f,
                center = Offset(cx, cy)
            )
            return@Canvas
        }

        // === Interactive 모드 ===
        val blink = blinkProgress.value
        val eyeW = screenR * 0.7f
        val eyeH = screenR * 0.45f * blink

        // 눈 형상 (베지어 커브)
        eyeShapePath.reset()
        eyeShapePath.moveTo(cx - eyeW, cy)
        eyeShapePath.cubicTo(
            cx - eyeW * 0.6f, cy - eyeH,
            cx + eyeW * 0.6f, cy - eyeH,
            cx + eyeW, cy
        )
        eyeShapePath.cubicTo(
            cx + eyeW * 0.6f, cy + eyeH * 0.7f,
            cx - eyeW * 0.6f, cy + eyeH * 0.7f,
            cx - eyeW, cy
        )
        eyeShapePath.close()

        // 눈 배경 (흰색)
        drawPath(path = eyeShapePath, color = Color.White)

        if (blink > 0.1f) {
            // 눈 형상으로 클리핑
            clipPath(eyeShapePath) {
                val px = cx + pupilX.value
                val py = cy + pupilY.value

                // 홍채 (그라데이션)
                scale(pulseScale) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF0D47A1),
                                Color(0xFF1976D2),
                                Color(0xFF42A5F5)
                            ),
                            center = Offset(px, py),
                            radius = screenR * 0.22f
                        ),
                        radius = screenR * 0.22f,
                        center = Offset(px, py)
                    )
                }

                // 눈동자
                drawCircle(
                    color = Color.Black,
                    radius = screenR * 0.11f,
                    center = Offset(px, py)
                )

                // 하이라이트
                drawCircle(
                    color = Color.White.copy(alpha = highlightAlpha),
                    radius = screenR * 0.05f,
                    center = Offset(px + screenR * 0.06f, py - screenR * 0.06f)
                )

                // 두번째 작은 하이라이트
                drawCircle(
                    color = Color.White.copy(alpha = highlightAlpha * 0.5f),
                    radius = screenR * 0.025f,
                    center = Offset(px - screenR * 0.08f, py + screenR * 0.04f)
                )
            }
        }

        // 눈 테두리
        drawPath(
            path = eyeShapePath,
            color = Color(0xFF333333),
            style = Stroke(width = 2f, cap = StrokeCap.Round)
        )
    }
}
```

### 8.3 최종 권장사항

1. **렌더링 방식**: Compose Canvas (Activity 기반) - 하드웨어 가속, 풍부한 API
2. **애니메이션 조합**:
   - 기본 루프: `rememberInfiniteTransition` (맥박, 빛남)
   - 이벤트 기반: `Animatable` (깜빡임, 눈동자 이동)
   - 복합 상태: `updateTransition` (감정 전환)
3. **성능 전략**:
   - 30fps 목표 (배터리 절약)
   - Path/Paint 객체 `remember`로 캐싱
   - `graphicsLayer`로 리컴포지션 최소화
   - Ambient 모드에서 애니메이션 완전 중단
4. **원형 디스플레이**: `CircleShape` 클리핑, 중심 기준 좌표, chin 대응
5. **배터리**: OLED 검은 배경, AOD 모드 OPR 15% 이하, 번인 방지

---

## 9. 참고 링크

### 공식 문서
- [Graphics in Compose (Canvas API)](https://developer.android.com/develop/ui/compose/graphics/draw/overview)
- [Brush: gradients and shaders](https://developer.android.com/develop/ui/compose/graphics/draw/brush)
- [Add shadows in Compose](https://developer.android.com/develop/ui/compose/graphics/draw/shadows)
- [Value-based animations](https://developer.android.com/develop/ui/compose/animation/value-based)
- [Quick guide to Animations in Compose](https://developer.android.com/develop/ui/compose/animation/quick-guide)
- [Optimize watch faces](https://developer.android.com/training/wearables/watch-faces/performance)
- [Hardware acceleration for watch faces](https://developer.android.com/training/wearables/watch-faces/hardware-acceleration)
- [Draw a watch face](https://developer.android.com/training/wearables/watch-faces/drawing)
- [Always-on apps and system ambient mode](https://developer.android.com/training/wearables/always-on)
- [Handle different watch shapes](https://developer.android.com/training/wearables/views/layouts)
- [Conserve power and battery](https://developer.android.com/training/wearables/apps/power)

### 기술 블로그/튜토리얼
- [Jetpack Compose Animations in Real Time](https://proandroiddev.com/compose-animations-in-real-time-6068f10595ba) - withFrameMillis 활용 실시간 물리 애니메이션
- [Asteroids in Compose for Desktop](https://sebi.io/posts/2021-05-06-asteroids-in-compose-for-desktop/) - withFrameNanos 게임 루프 패턴
- [Animation APIs in Jetpack Compose](https://abuzaid.me/posts/jetpack-compose-animation) - 전체 애니메이션 API 개요
- [Mastering Canvas in Jetpack Compose](https://medium.com/@mohamad.alemicode/mastering-canvas-in-jetpack-compose-drawing-shapes-part-1-1491e03a3959) - Canvas 도형 마스터
- [Circular Reveal Animations](https://scottpierce.dev/posts/circular-reveal-animations-in-compose/) - clipPath 활용
- [Optimizing Performance and Energy in Compose](https://blog.devgenius.io/optimizing-performance-and-energy-consumption-in-jetpack-compose-apps-d2eff2b08a6f)
- [6 Jetpack Compose Performance Guidelines](https://proandroiddev.com/6-jetpack-compose-guidelines-to-optimize-your-app-performance-be18533721f9)
- [Build beautifully for round screens (API 23)](https://android-developers.googleblog.com/2016/04/build-beautifully-for-android-wear.html) - chin 대응
- [Optimizing Watch Face Battery (OPR)](https://developer.samsung.com/sdp/blog/en/2024/05/07/optimizing-watch-face-battery-usage-by-reducing-on-pixel-ratio)
- [SurfaceView vs View Canvas (SO)](https://stackoverflow.com/questions/27225338/what-to-use-for-drawing-in-android-view-or-surfaceview)
- [Upcoming changes to Wear OS watch faces](https://android-developers.googleblog.com/2025/06/upcoming-changes-to-wear-os-watch-faces.html)
- [Wear OS 6 AOD changes](https://9to5google.com/2025/05/29/wear-os-6-aod/)

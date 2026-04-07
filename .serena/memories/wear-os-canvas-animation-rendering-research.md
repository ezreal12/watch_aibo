# Wear OS Canvas 기반 실시간 애니메이션 렌더링 리서치

## 1. Jetpack Compose Canvas API
- DrawScope: drawCircle, drawOval, drawPath, drawArc, drawRect, drawPoints 제공
- Path: moveTo, lineTo, cubicTo(베지어 커브) 지원
- clipPath: 원형 마스킹 가능
- Brush: LinearGradient, RadialGradient, SweepGradient, SolidColor
- Shadow: dropShadow(), innerShadow() 모디파이어 (Compose 최신)
- drawIntoCanvas: 네이티브 Canvas 접근 가능
- 변환: scale(), translate(), rotate(), inset()

## 2. 실시간 애니메이션 기법
- animateFloatAsState: 상태 변화에 따른 단일 값 애니메이션
- Animatable: 코루틴 기반 저수준 API, animateTo/snapTo
- rememberInfiniteTransition: 무한 반복 애니메이션 (CPU 28.7% 감소, 메모리 36.4% 감소)
- LaunchedEffect + withFrameMillis/withFrameNanos: 게임 루프 패턴
- AnimatedVisibility: 41.3% 에너지 효율적 (커스텀 대비)
- Modifier.graphicsLayer: draw phase에서만 실행 → 리컴포지션 방지

## 3. 성능 최적화
- Render.CanvasRenderer.render(): 최소한의 작업만
- 비트맵 로딩/리사이징 render 밖에서
- 객체 할당 최소화
- 30fps 권장 (60fps보다 배터리 절약)
- Paint.setFilterBitmap(): Ambient 모드에서 비활성화
- hardware-accelerated canvas (Android 9+ Wear OS)
- Canvas.isHardwareAccelerated() 체크
- Modifier.graphicsLayer{} 사용 → draw phase만 변경
- invalidate() 최소화 (부분 영역 invalidate)

## 4. 원형 디스플레이
- BoxInsetLayout: 원형 화면 내접 사각형 영역
- WindowInsets: chin(턱) 크기 감지 (insets.getSystemWindowInsetBottom())
- -round 리소스 한정자 (API 23+)
- CurvedLayout: Compose for Wear OS 곡선 레이아웃
- WearableRecyclerView: 원형 최적화 리스트

## 5. View Canvas vs Compose Canvas
- View Canvas (SurfaceView): 항상 소프트웨어 렌더링
- View Canvas (Custom View): API 11+ 하드웨어 가속 가능
- Compose Canvas: 기본 하드웨어 가속, graphicsLayer 최적화
- TextureView: GPU 컴포지팅, SurfaceView보다 알파/회전 나음
- SurfaceView: 별도 컴포지션 레이어, 하드웨어 오버레이

## 6. Watch Face vs Activity
- WatchFaceService + CanvasRenderer: 시계 전용, AOD 지원
- interactiveDrawModeUpdateDelayMillis: 프레임 간격 제어
- render(canvas, bounds, zonedDateTime): 매 프레임 호출
- Ambient Mode: 1분 단위 업데이트, 색상 제한
- Watch Face Format (2026.01~): 필수, XML 선언적 형식
- 일반 Activity: Compose UI 사용 가능, 더 자유로운 렌더링
- Always-on Activity: AmbientLifecycleCallback 사용
- OPR 15% 제한 (AOD 모드에서 켜진 픽셀 비율)

## 참고 URL
- https://developer.android.com/develop/ui/compose/graphics/draw/overview
- https://developer.android.com/develop/ui/compose/animation/value-based
- https://developer.android.com/training/wearables/watch-faces/performance
- https://developer.android.com/training/wearables/watch-faces/hardware-acceleration
- https://developer.android.com/training/wearables/watch-faces/drawing
- https://developer.android.com/training/wearables/always-on

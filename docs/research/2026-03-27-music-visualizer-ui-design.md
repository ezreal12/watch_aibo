# 음악 비주얼라이저 UI/UX 디자인 리서치

**작성일**: 2026-03-27
**대상 디바이스**: TicWatch Pro 5 Enduro (466x466 원형 AMOLED, Wear OS 4)
**목적**: 로봇 눈 위에 반투명하게 표시될 음악 비주얼라이저 UI 설계

---

## 목차

1. [음악 비주얼라이저 UI 패턴 조사](#1-음악-비주얼라이저-ui-패턴-조사)
2. [Jetpack Compose Canvas 구현 기법](#2-jetpack-compose-canvas-구현-기법)
3. [기존 프로젝트 네온 스타일과 조화](#3-기존-프로젝트-네온-스타일과-조화)
4. [원형 화면 최적화 비주얼라이저 레이아웃](#4-원형-화면-최적화-비주얼라이저-레이아웃)
5. [로봇 눈 음악 반응 모드](#5-로봇-눈-음악-반응-모드)
6. [오디오 데이터 수집 방법](#6-오디오-데이터-수집-방법)
7. [성능 최적화](#7-성능-최적화)
8. [최종 추천 디자인](#8-최종-추천-디자인)

---

## 1. 음악 비주얼라이저 UI 패턴 조사

### 1.1 오디오 바(Audio Bar) 스타일 - 이퀄라이저

```
  ┌─────────────────────────┐
  │  ▐█  ▐█                 │
  │  ▐█  ▐█  ▐█             │
  │  ▐█  ▐█  ▐█  ▐█        │
  │  ▐█  ▐█  ▐█  ▐█  ▐█    │
  │  ▐█  ▐█  ▐█  ▐█  ▐█  ▐█│
  └─────────────────────────┘
```

- **특징**: 세로 막대가 주파수 밴드별 크기로 상하 움직임
- **장점**: 직관적, 구현 간단, 클래식한 시각적 매력
- **단점**: 직선 형태라 원형 화면에서 공간 비효율적
- **적합도**: 원형 화면 하단에 아크형으로 변형 시 유용

### 1.2 파형(Waveform) 스타일

```
  ┌─────────────────────────┐
  │                         │
  │    ╱╲    ╱╲             │
  │───╱──╲──╱──╲──╱╲───────│
  │       ╲╱    ╲╱  ╲╱     │
  │                         │
  └─────────────────────────┘
```

- **특징**: 시간 영역 오디오 데이터를 물결 모양 선으로 표현
- **장점**: 유기적이고 부드러운 느낌, 음악 흐름 시각화에 우수
- **단점**: 세밀한 주파수 구분이 어려움
- **적합도**: 눈 주변에 은은하게 표시하기 좋음

### 1.3 원형(Circular/Radial) 스타일

```
         ╱ │ ╲
       ╱   │   ╲
     ╱─────○─────╲
       ╲   │   ╱
         ╲ │ ╱
```

- **특징**: 원 중심에서 방사형으로 바/파형 배치
- **장점**: 원형 화면에 완벽하게 최적화, 공간 효율 극대화
- **단점**: 구현 복잡도 높음 (삼각함수 계산 필요)
- **적합도**: 원형 AMOLED 디스플레이에 최고 적합

### 1.4 파티클(Particle) 이펙트

```
  ┌─────────────────────────┐
  │    *   .  *    .        │
  │  .   *    .  *   .      │
  │     .  *   .    *  .    │
  │  *   .    *  .    *     │
  │    .  *     .   *  .    │
  └─────────────────────────┘
```

- **특징**: 음악 강도에 따라 입자들이 확산/수축
- **장점**: 유기적이고 몰입감 있음, 시각적으로 풍부
- **단점**: GPU 부하 높음, 배터리 소모 큼
- **적합도**: Wear OS에서는 입자 수 제한 필요 (20~40개 이하)

### 1.5 글로우/네온 이펙트

```
  ┌─────────────────────────┐
  │                         │
  │    ░░▓▓████▓▓░░         │
  │   ░▓██████████▓░        │
  │    ░░▓▓████▓▓░░         │
  │                         │
  └─────────────────────────┘
```

- **특징**: 발광 효과, 블러 처리된 네온 라인/도형
- **장점**: 현재 로봇 눈의 네온 스타일과 완벽 통일
- **단점**: BlurMaskFilter 사용 시 렌더링 비용
- **적합도**: 프로젝트 디자인 언어와 100% 일치

---

## 2. Jetpack Compose Canvas 구현 기법

### 2.1 핵심 Canvas API

현재 프로젝트에서 이미 사용 중인 기법 기반으로 확장:

```kotlin
// --- 바 이퀄라이저 (drawLine 활용) ---
Canvas(modifier = Modifier.fillMaxSize()) {
    val barCount = 32
    val angleStep = 360f / barCount

    audioData.forEachIndexed { index, amplitude ->
        val angle = index * angleStep - 90f  // 12시 방향부터 시작
        val radians = Math.toRadians(angle.toDouble())
        val innerRadius = radius * 0.75f
        val outerRadius = innerRadius + amplitude * maxBarHeight

        val startX = center.x + innerRadius * cos(radians).toFloat()
        val startY = center.y + innerRadius * sin(radians).toFloat()
        val endX = center.x + outerRadius * cos(radians).toFloat()
        val endY = center.y + outerRadius * sin(radians).toFloat()

        drawLine(
            color = neonGreen.copy(alpha = 0.6f),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = barWidth,
            cap = StrokeCap.Round
        )
    }
}
```

```kotlin
// --- 파형 (drawPath 활용) ---
Canvas(modifier = Modifier.fillMaxSize()) {
    val waveformPath = Path().apply {
        waveformData.forEachIndexed { index, amplitude ->
            val angle = (index.toFloat() / waveformData.size) * 360f - 90f
            val radians = Math.toRadians(angle.toDouble())
            val r = baseRadius + amplitude * waveAmplitude
            val x = center.x + r * cos(radians).toFloat()
            val y = center.y + r * sin(radians).toFloat()

            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    drawPath(
        path = waveformPath,
        color = neonGreen.copy(alpha = 0.4f),
        style = Stroke(width = 2f, cap = StrokeCap.Round)
    )
}
```

```kotlin
// --- 원형 글로우 이퀄라이저 (drawArc 활용) ---
Canvas(modifier = Modifier.fillMaxSize()) {
    val bandCount = 8
    val sweepPerBand = 360f / bandCount
    val gapAngle = 4f

    audioData.take(bandCount).forEachIndexed { index, amplitude ->
        val startAngle = index * sweepPerBand - 90f + gapAngle / 2f
        val sweepAngle = sweepPerBand - gapAngle
        val arcRadius = radius * 0.85f + amplitude * 20f

        drawArc(
            color = neonGreen.copy(alpha = 0.3f + amplitude * 0.4f),
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2, arcRadius * 2),
            style = Stroke(width = 6f, cap = StrokeCap.Round)
        )
    }
}
```

### 2.2 네온 글로우 렌더링 (프로젝트 기존 패턴 활용)

현재 `EyeRenderer.kt`에서 사용하는 `BlurMaskFilter` + `nativeCanvas` 패턴을 그대로 활용:

```kotlin
// 비주얼라이저 바에 네온 글로우 적용 (기존 프로젝트 패턴)
val glowPaint = remember {
    Paint().also { paint ->
        paint.asFrameworkPaint().apply {
            isAntiAlias = true
        }
    }
}

// 매 프레임: 글로우 Paint 업데이트
glowPaint.asFrameworkPaint().apply {
    color = neonColor.copy(alpha = 0.5f).toArgb()
    maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
    style = android.graphics.Paint.Style.STROKE
    strokeWidth = barWidth * 1.5f
    strokeCap = android.graphics.Paint.Cap.ROUND
}

// nativeCanvas로 글로우 바 그리기
drawContext.canvas.nativeCanvas.drawLine(
    startX, startY, endX, endY,
    glowPaint.asFrameworkPaint()
)

// 그 위에 선명한 본체 바 그리기
drawLine(
    color = neonColor,
    start = Offset(startX, startY),
    end = Offset(endX, endY),
    strokeWidth = barWidth * 0.6f,
    cap = StrokeCap.Round
)
```

### 2.3 BlendMode를 활용한 반투명 오버레이

```kotlin
// 비주얼라이저 레이어를 눈 위에 반투명하게 오버레이
Canvas(modifier = Modifier.fillMaxSize()) {
    // 방법 1: graphicsLayer로 alpha 제어
    // Modifier.graphicsLayer { alpha = 0.5f }

    // 방법 2: 색상 자체에 alpha 적용 (현재 프로젝트 방식)
    val visualizerAlpha = 0.35f  // 눈을 가리지 않을 정도
    drawLine(
        color = neonGreen.copy(alpha = visualizerAlpha),
        ...
    )

    // 방법 3: BlendMode.Screen으로 밝은 부분만 합성
    drawPath(
        path = waveformPath,
        color = neonGreen.copy(alpha = 0.4f),
        blendMode = BlendMode.Screen  // 밝은 부분이 더 밝아지는 효과
    )
}
```

### 2.4 애니메이션 프레임 제어

현재 프로젝트의 `withFrameMillis` 게임 루프 패턴에 자연스럽게 통합:

```kotlin
// RobotEyeScreen.kt의 메인 프레임 루프에 추가
LaunchedEffect(Unit) {
    while (true) {
        withFrameMillis { frameTimeMs ->
            // ... 기존 눈 업데이트 로직 ...

            // 비주얼라이저 데이터 업데이트 (음악 재생 중일 때만)
            if (isMusicPlaying) {
                visualizerController.update(deltaTimeMs)
            }
        }

        val delayMs = frameRateController.getDelayMs()
        if (delayMs > 0L) delay(delayMs)
    }
}
```

---

## 3. 기존 프로젝트 네온 스타일과 조화

### 3.1 현재 프로젝트 컬러 팔레트

| 감정 | 색상 코드 | 색상명 |
|------|----------|--------|
| NEUTRAL | `#7EE8FA` | 소프트 스카이블루 |
| HAPPY | `#98FB98` | 파스텔 그린 |
| LOVE | `#FFABCB` | 베이비 핑크 |
| SURPRISED | `#FFF176` | 소프트 레몬 옐로우 |
| CURIOUS | `#A0E7E5` | 민트 |
| STAR | `#FFE082` | 소프트 골드 |

### 3.2 비주얼라이저 컬러 전략

**전략 A: 감정 색상 연동 (추천)**
- 비주얼라이저 색상 = 현재 감정의 `glowColor`
- 이미 `EyeState.glowColor`로 감정별 색상이 관리됨
- 추가 작업 없이 자연스러운 통일감

```kotlin
// 비주얼라이저도 현재 감정 색상 사용
val visualizerColor = eyeState.glowColor.copy(alpha = 0.35f)
val visualizerGlowColor = eyeState.glowColor.copy(alpha = 0.2f)
```

**전략 B: 음악 전용 네온 컬러**
- 음악 모드 진입 시 고유 색상 사용
- 예: 네온 시안(`#00FFFF`) 또는 네온 그린(`#00FF41`)
- 눈 색상과 구분되어 "음악 모드"임을 직관적으로 표현

**전략 C: 비트 강도별 색상 변화**
- 조용한 구간: 현재 감정 색상 (dim)
- 중간 구간: 밝아지며 약간 색조 이동
- 강한 비트: 화이트에 가까운 밝은 글로우

```kotlin
// 비트 강도에 따른 색상 보간
val beatIntensity = audioAmplitude.coerceIn(0f, 1f)
val baseColor = eyeState.glowColor
val peakColor = Color.White
val visualizerColor = lerp(
    baseColor.copy(alpha = 0.2f),
    peakColor.copy(alpha = 0.6f),
    beatIntensity
)
```

### 3.3 반투명도(Alpha) 가이드라인

```
Alpha 레벨별 시각 효과:
  0.15 ~ 0.25  : 매우 은은한 배경 글로우 (눈 완전 보임)
  0.25 ~ 0.40  : 적당한 오버레이 (눈과 비주얼라이저 공존) ← 추천
  0.40 ~ 0.60  : 눈에 띄는 비주얼라이저 (눈 약간 가려짐)
  0.60+        : 비주얼라이저 우세 (눈 많이 가려짐, 비추천)
```

### 3.4 Z-Order / 레이어 배치 전략

```
렌더링 순서 (아래부터 위로):
  Layer 0: 검정 배경 (OLED)
  Layer 1: 비주얼라이저 배경 글로우 (alpha 0.15, 전체 화면)
  Layer 2: 로봇 눈 글로우 (기존)
  Layer 3: 로봇 눈 본체 (기존)
  Layer 4: 비주얼라이저 전경 바/파형 (alpha 0.35, 화면 가장자리)
  Layer 5: 특수 이펙트 (HEART_EYES 등, 기존)
```

구현 시 `Box`로 레이어 스택:

```kotlin
Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
    // Layer 1: 비주얼라이저 배경 글로우
    if (isMusicPlaying) {
        MusicVisualizerBackground(eyeState = eyeState, audioData = audioData)
    }

    // Layer 2-3: 기존 로봇 눈
    EyeRenderer(eyeState = eyeState, onEyeBoundsCalculated = { ... })

    // Layer 4: 비주얼라이저 전경
    if (isMusicPlaying) {
        MusicVisualizerForeground(eyeState = eyeState, audioData = audioData)
    }
}
```

---

## 4. 원형 화면 최적화 비주얼라이저 레이아웃

### 4.1 레이아웃 옵션 비교

#### Option A: 하단 아크 이퀄라이저

```
       ╭─────────────────╮
      │                   │
     │    ┌──┐   ┌──┐     │
     │    │  │   │  │     │
     │    └──┘   └──┘     │
     │    (로봇 눈)        │
     │                     │
      │  ▐█ ▐█ ▐█ ▐█ ▐█  │
       ╰─▐█─▐█─▐█─▐█─▐█─╯
           (하단 아크 바)
```

- **배치**: 화면 하단 180도 아크 영역
- **장점**: 눈을 전혀 가리지 않음, 시계의 하단 정보 영역처럼 자연스러움
- **단점**: 시각적 임팩트 제한적, 절반 화면만 활용
- **복잡도**: 낮음

#### Option B: 원형 가장자리 방사형 바

```
          ╱│╲  │  ╱│╲
        ╱  │  ╲│╱  │  ╲
       │───┘   ○   └───│
        ╲  │  ╱│╲  │  ╱
          ╲│╱  │  ╲│╱
```

상세 ASCII:
```
       ╭────────────────────╮
      │ ╷ ╷   ╷   ╷ ╷   ╷  │
     │  ╽ ╽   ╽   ╽ ╽   ╽   │
     │                       │
     │      ┌──┐  ┌──┐      │
     │      │  │  │  │      │
     │      └──┘  └──┘      │
     │                       │
     │  ╿ ╿   ╿   ╿ ╿   ╿   │
      │ ╵ ╵   ╵   ╵ ╵   ╵  │
       ╰────────────────────╯
```

- **배치**: 화면 가장자리 360도 전체를 따라 방사형 바 배치
- **장점**: 원형 화면 최대 활용, 시각적 임팩트 최대
- **단점**: 구현 복잡도 높음 (삼각함수), 눈 영역과 겹칠 수 있음
- **복잡도**: 중간

#### Option C: 동심원 파형 (추천)

```
       ╭────────────────────╮
      │  ░░░░░░░░░░░░░░░░░  │
     │ ░                  ░  │
     │░    ┌──┐  ┌──┐     ░ │
     │░    │  │  │  │     ░ │
     │░    └──┘  └──┘     ░ │
     │ ░                  ░  │
      │  ░░░░░░░░░░░░░░░░░  │
       ╰────────────────────╯
      (동심원 글로우 맥동)
```

- **배치**: 화면 전체에 동심원 형태의 글로우가 음악에 맞춰 맥동
- **장점**: 눈을 가리지 않으면서 몰입감 극대화, AMOLED 특성 활용
- **단점**: 미묘한 효과라 인지하기 어려울 수 있음
- **복잡도**: 낮음

#### Option D: 하이브리드 (추천 - 최종 선택)

```
       ╭──╷─╷───╷───╷─╷──╮
      │  ╽ ╽   ╽   ╽ ╽    │
     │ ░                 ░  │
     │░    ┌──┐  ┌──┐    ░ │
     │░    │♪ │  │♪ │    ░ │
     │░    └──┘  └──┘    ░ │
     │ ░                 ░  │
      │  ╿ ╿   ╿   ╿ ╿   │
       ╰──╵─╵───╵───╵─╵──╯
```

- **구성**:
  1. 배경: 동심원 글로우 맥동 (alpha 0.15)
  2. 가장자리: 방사형 네온 바 (alpha 0.35, 화면 외곽 20% 영역)
  3. 전경: 눈 반응 (비트에 맞춰 눈 크기/글로우 변화)
- **장점**: 3개 레이어가 조화롭게 동작, 눈은 완전히 보이면서 음악 분위기 전달
- **복잡도**: 중간~높음

### 4.2 상세 레이아웃 치수 (466x466px 기준)

```
화면 전체 반지름: 233px

영역 분할:
  내부 원 (눈 영역):    반지름 0 ~ 140px (60%)  ← 비주얼라이저 침범 금지
  전환 영역:            반지름 140 ~ 170px (60~73%) ← 은은한 글로우만
  비주얼라이저 영역:     반지름 170 ~ 233px (73~100%) ← 바/파형 배치

방사형 바 파라미터:
  바 개수: 32 ~ 48개
  바 너비: 4 ~ 6px
  바 최소 높이: 3px (무음 시)
  바 최대 높이: 50px (최대 음량)
  바 시작점: 반지름 175px
  바 끝점: 반지름 175 + height (최대 225px)

동심원 글로우:
  기본 반지름: 160px
  맥동 범위: 155 ~ 180px (비트에 따라)
  글로우 블러: 20px
  Alpha: 0.10 ~ 0.25 (비트 강도에 따라)
```

---

## 5. 로봇 눈 음악 반응 모드

### 5.1 비트 동기 눈 크기 변화 (Eye Pulse)

음악의 저주파(베이스) 강도에 따라 눈이 "쿵쿵" 커졌다 작아지는 효과:

```kotlin
// ExpressionCompositor에 musicBeatScale 추가
fun compositeWithMusic(
    base: EyeExpression,
    beatIntensity: Float,  // 0.0 ~ 1.0
    // ... 기존 파라미터
): EyeExpression {
    val beatScale = 1.0f + beatIntensity * 0.08f  // 최대 8% 확대
    return base.copy(
        eyeWidth = base.eyeWidth * beatScale,
        eyeHeight = base.eyeHeight * beatScale
    )
}
```

**효과**: 저음이 강할 때 눈이 살짝 커지고, 약해지면 원래로 돌아옴. 심장 박동처럼 자연스러운 리듬감.

### 5.2 리듬에 맞춘 좌우 흔들림 (Eye Sway)

비트 타이밍에 맞춰 눈이 좌우로 살짝 흔들리는 효과:

```kotlin
// GazeCompositor에 musicRhythm 레이어 추가
class MusicGazeLayer : GazeLayer {
    private var swayPhase = 0f
    private var swayAmplitude = 0f

    fun updateFromBeat(beatIntensity: Float, deltaTimeMs: Long) {
        swayAmplitude = beatIntensity * 0.15f  // 최대 15% 범위 흔들림
        swayPhase += deltaTimeMs * 0.003f  // 자연스러운 속도
    }

    fun getSwayX(): Float = sin(swayPhase) * swayAmplitude
    fun getSwayY(): Float = sin(swayPhase * 0.7f) * swayAmplitude * 0.3f
}
```

**효과**: 음악 리듬에 맞춰 눈이 좌우로 살짝 흔들리며 "음악을 듣고 있음"을 표현.

### 5.3 음표/하트 파티클 이펙트

음악 재생 중 눈 주변에서 작은 음표나 하트가 떠오르는 효과:

```kotlin
// 음표 파티클 데이터
data class MusicParticle(
    var x: Float,
    var y: Float,
    var velocityY: Float = -1f,     // 위로 떠오름
    var alpha: Float = 1f,
    var rotation: Float = 0f,
    var scale: Float = 1f,
    val type: ParticleType           // NOTE, HEART, STAR
)

enum class ParticleType { NOTE, HEART, STAR }

// 음표 모양 Path
fun createNotePath(cx: Float, cy: Float, size: Float): Path {
    return Path().apply {
        // 음표 기둥
        moveTo(cx + size * 0.3f, cy - size * 0.5f)
        lineTo(cx + size * 0.3f, cy + size * 0.2f)
        // 음표 머리 (타원)
        addOval(Rect(
            cx - size * 0.1f, cy + size * 0.05f,
            cx + size * 0.35f, cy + size * 0.35f
        ))
    }
}
```

**효과**: 비트가 강할 때 눈 위에서 작은 음표가 1~2개 생성되어 위로 떠올라 사라짐. 귀엽고 재미있는 시각적 피드백.

### 5.4 글로우 강도 연동 (Glow Pulse)

가장 간단하면서 효과적인 방법. 기존 `glowIntensity`를 음악 강도와 연동:

```kotlin
// 음악 재생 시 글로우 강도를 비트와 연동
val musicGlowBoost = beatIntensity * 0.4f  // 기본 강도에 40%까지 추가
eyeState = eyeState.copy(
    glowIntensity = (profile.glowIntensity + musicGlowBoost).coerceAtMost(1.5f)
)
```

**효과**: 비트가 강할 때 눈의 네온 글로우가 더 밝아지고, 조용할 때 은은해짐.

### 5.5 바운스 연동 (Music Bounce)

기존 걸음 감지 바운스 메커니즘을 음악 비트와 연동:

```kotlin
// 비트 감지 시 작은 바운스 트리거
if (beatDetected && !bounceAnimatable.isRunning) {
    bounceAnimatable.animateTo(
        targetValue = -8f,  // 걸음 바운스(-15f)보다 작게
        animationSpec = tween(durationMillis = 150)
    )
    bounceAnimatable.animateTo(
        targetValue = 0f,
        animationSpec = tween(durationMillis = 150)
    )
}
```

**효과**: 강한 비트마다 눈이 통통 튀어오름. 기존 바운스 인프라 재활용.

### 5.6 추천 조합: 음악 반응 모드 구성

```
음악 반응 모드 (Music Mode) 활성화 시:

  항상 활성:
    - 글로우 강도 연동 (5.4) ← 가장 기본, 항상 ON
    - 비트 눈 크기 변화 (5.1) ← 미세하지만 효과적

  FULL 애니메이션 레벨:
    - 좌우 흔들림 (5.2) ← 리듬감 표현
    - 음표 파티클 (5.3) ← 강한 비트 시에만 (빈도 제한)
    - 바운스 연동 (5.5) ← 강한 비트 시에만

  REDUCED 애니메이션 레벨:
    - 글로우 연동만 (5.4)
    - 눈 크기 변화 (5.1)

  STATIC / DEAD:
    - 음악 반응 비활성화
```

---

## 6. 오디오 데이터 수집 방법

### 6.1 Android Visualizer API

가장 표준적인 접근. `android.media.audiofx.Visualizer` 클래스 사용:

```kotlin
class AudioVisualizerHelper {
    private var visualizer: Visualizer? = null

    // 필요 권한: RECORD_AUDIO, MODIFY_AUDIO_SETTINGS
    fun start(audioSessionId: Int = 0) {
        visualizer = Visualizer(audioSessionId).apply {
            captureSize = Visualizer.getCaptureSizeRange()[1] // 최대 1024
            scalingMode = Visualizer.SCALING_MODE_NORMALIZED

            setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int
                    ) {
                        waveform?.let { processWaveform(it) }
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int
                    ) {
                        fft?.let { processFFT(it) }
                    }
                },
                Visualizer.getMaxCaptureRate() / 2,  // 절반 캡처 레이트 (성능)
                true,   // waveform 캡처
                true    // FFT 캡처
            )
            enabled = true
        }
    }

    private fun processFFT(fft: ByteArray) {
        // FFT -> 주파수 밴드별 크기(magnitude) 변환
        val magnitudes = FloatArray(fft.size / 2)
        for (k in 1 until fft.size / 2) {
            val i = k * 2
            val real = fft[i].toFloat()
            val imag = fft[i + 1].toFloat()
            magnitudes[k] = sqrt(real * real + imag * imag) / 128f
        }
        // magnitudes를 비주얼라이저에 전달
    }

    fun stop() {
        visualizer?.enabled = false
        visualizer?.release()
        visualizer = null
    }
}
```

**주의**: `audioSessionId = 0`은 글로벌 오디오 출력을 캡처하며, `RECORD_AUDIO` 권한이 필요함.

### 6.2 NotificationListenerService (Wear OS 대안)

Wear OS에서 `Visualizer` API가 제한적일 수 있으므로, 음악 재생 감지용 대안:

```kotlin
// 음악 재생 중인지만 감지 (비주얼라이저 데이터 없음)
class MusicDetectionService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            // 음악 재생 중으로 판단 → 시뮬레이션 비주얼라이저 활성화
        }
    }
}
```

### 6.3 시뮬레이션 비주얼라이저 (권한 불필요 - 폴백)

실제 오디오 데이터 없이 음악적 패턴을 시뮬레이션:

```kotlin
class SimulatedVisualizerData {
    private val random = Random(System.currentTimeMillis())
    private val smoothedBands = FloatArray(32) { 0f }

    fun update(deltaTimeMs: Long): FloatArray {
        val timeSeconds = System.currentTimeMillis() / 1000.0

        for (i in smoothedBands.indices) {
            // 낮은 주파수는 강하고 느리게, 높은 주파수는 약하고 빠르게
            val frequency = 0.5 + i * 0.3
            val amplitude = (1.0 - i.toDouble() / smoothedBands.size) * 0.7
            val noise = random.nextFloat() * 0.3f

            val target = (sin(timeSeconds * frequency) * amplitude + noise)
                .toFloat().coerceIn(0f, 1f)

            // 부드러운 보간
            val smoothing = 0.15f
            smoothedBands[i] += (target - smoothedBands[i]) * smoothing
        }

        return smoothedBands
    }
}
```

### 6.4 추천 접근 방식

```
우선순위:
  1. Visualizer API 시도 (RECORD_AUDIO 권한 있을 때)
     → 실제 오디오 FFT/파형 데이터 사용

  2. 권한 거부 시 → AudioManager.isMusicActive() 체크
     → 음악 재생 감지만 하고 시뮬레이션 비주얼라이저 사용

  3. 최소 폴백 → 시뮬레이션 비주얼라이저
     → 권한 없이도 눈의 음악 반응 모드 시연 가능
```

---

## 7. 성능 최적화

### 7.1 Wear OS 60fps 유지 전략

현재 프로젝트의 `FrameRateController`와 연동:

| 항목 | 최적화 방법 |
|------|-----------|
| **객체 할당** | Paint, Path 객체를 `remember`로 캐싱 (매 프레임 재생성 금지) |
| **삼각함수** | sin/cos 결과를 룩업 테이블로 캐싱 (32~48개 바의 각도는 고정) |
| **글로우 렌더링** | BlurMaskFilter는 비용이 높으므로 2~3프레임마다 업데이트 |
| **프레임 레이트** | 비주얼라이저는 30fps면 충분 (눈 애니메이션 60fps와 독립) |
| **graphicsLayer** | 비주얼라이저 레이어를 `Modifier.graphicsLayer`로 분리하여 리컴포지션 방지 |

```kotlin
// 삼각함수 룩업 테이블 캐싱
val barCount = 32
val cosTable = remember {
    FloatArray(barCount) { i ->
        cos(Math.toRadians((i * 360.0 / barCount) - 90.0)).toFloat()
    }
}
val sinTable = remember {
    FloatArray(barCount) { i ->
        sin(Math.toRadians((i * 360.0 / barCount) - 90.0)).toFloat()
    }
}

// Path 객체 재사용
val waveformPath = remember { Path() }

// 매 프레임: Path 초기화 후 재사용
waveformPath.reset()
audioData.forEachIndexed { index, amplitude ->
    val r = baseRadius + amplitude * waveAmplitude
    val x = center.x + r * cosTable[index % cosTable.size]
    val y = center.y + r * sinTable[index % sinTable.size]
    if (index == 0) waveformPath.moveTo(x, y) else waveformPath.lineTo(x, y)
}
waveformPath.close()
```

### 7.2 배터리 소모 최소화

```
PowerProfile 연동:

  FULL 모드 (배터리 50%+):
    - 비주얼라이저 전체 기능 활성
    - 방사형 바 32개 + 글로우 + 파티클
    - Visualizer API 캡처 레이트: 최대/2

  REDUCED 모드 (배터리 20~50%):
    - 방사형 바 16개, 글로우만 (파티클 없음)
    - Visualizer 캡처 레이트: 최대/4

  MINIMAL 모드 (배터리 10~20%):
    - 글로우 맥동만 (바/파형 없음)
    - 눈 크기 변화만 유지

  STATIC / DEAD 모드 (배터리 10% 이하):
    - 비주얼라이저 완전 비활성화
```

### 7.3 AMOLED 최적화

- 검정 배경 = 픽셀 OFF = 전력 소모 없음 (현재 프로젝트 방식 유지)
- 비주얼라이저 바의 밝기를 제한 (alpha 0.35 이하)
- 글로우 블러 영역의 총 켜진 픽셀이 화면의 15% 이내 유지
- Ambient 모드 진입 시 비주얼라이저 즉시 비활성화

### 7.4 비주얼라이저 활성화/비활성화 전환

```kotlin
class MusicVisualizerController {
    var isEnabled = false
        private set

    private var fadeAlpha = Animatable(0f)

    suspend fun activate() {
        isEnabled = true
        fadeAlpha.animateTo(1f, animationSpec = tween(500))
    }

    suspend fun deactivate() {
        fadeAlpha.animateTo(0f, animationSpec = tween(300))
        isEnabled = false
    }

    // 현재 비주얼라이저 투명도 (페이드 인/아웃)
    val currentAlpha: Float get() = fadeAlpha.value
}
```

---

## 8. 최종 추천 디자인

### 8.1 디자인명: "Neon Pulse" (네온 펄스)

로봇 눈의 기존 네온 스타일과 완벽히 어울리는, 원형 화면에 최적화된 음악 비주얼라이저.

### 8.2 구성 요소

```
╭────────────────────────────────────╮
│                                    │
│    ╷ ╷   ╷     ╷   ╷ ╷            │  ← 방사형 네온 바 (32개)
│   ╽ ╽   ╽     ╽   ╽ ╽             │     화면 가장자리 73~100% 영역
│  ░                          ░      │  ← 동심원 글로우 맥동
│ ░    ┌──────┐  ┌──────┐      ░    │     alpha 0.10~0.25
│ ░    │  ♪   │  │  ♪   │      ░    │  ← 눈 비트 반응 (크기/글로우)
│ ░    │      │  │      │      ░    │
│ ░    └──────┘  └──────┘      ░    │
│  ░                          ░      │
│   ╿ ╿   ╿     ╿   ╿ ╿             │
│    ╵ ╵   ╵     ╵   ╵ ╵            │
│                                    │
╰────────────────────────────────────╯
```

### 8.3 3-레이어 구조

| 레이어 | 요소 | Alpha | 설명 |
|--------|------|-------|------|
| **배경 글로우** | 동심원 RadialGradient | 0.10~0.25 | 비트 강도에 따라 반지름이 맥동 |
| **방사형 바** | 32개 네온 라인 + 글로우 | 0.30~0.50 | FFT 주파수 밴드별 높이 변화 |
| **눈 반응** | 크기/글로우/흔들림 | 기존 유지 | 비트에 맞춘 미세한 반응 |

### 8.4 상세 구현 스펙

#### 배경 글로우 레이어

```kotlin
@Composable
fun MusicPulseBackground(
    beatIntensity: Float,  // 0.0 ~ 1.0
    glowColor: Color,      // eyeState.glowColor
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.35f
        val pulseRadius = baseRadius + beatIntensity * size.minDimension * 0.05f

        // 동심원 글로우 (RadialGradient)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    glowColor.copy(alpha = 0.20f * beatIntensity),
                    glowColor.copy(alpha = 0.08f * beatIntensity),
                    Color.Transparent
                ),
                center = center,
                radius = pulseRadius
            ),
            center = center,
            radius = pulseRadius
        )
    }
}
```

#### 방사형 네온 바 레이어

```kotlin
@Composable
fun RadialNeonBars(
    audioData: FloatArray,    // 32개 주파수 밴드 (0.0~1.0)
    glowColor: Color,
    visualizerAlpha: Float,   // 전체 투명도
    modifier: Modifier = Modifier
) {
    val glowPaint = remember {
        Paint().also { paint ->
            paint.asFrameworkPaint().apply { isAntiAlias = true }
        }
    }

    val barCount = audioData.size
    val cosTable = remember(barCount) {
        FloatArray(barCount) { i ->
            cos(Math.toRadians((i * 360.0 / barCount) - 90.0)).toFloat()
        }
    }
    val sinTable = remember(barCount) {
        FloatArray(barCount) { i ->
            sin(Math.toRadians((i * 360.0 / barCount) - 90.0)).toFloat()
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val innerRadius = size.minDimension * 0.365f  // 73% / 2
        val maxBarHeight = size.minDimension * 0.12f   // 최대 바 높이
        val barWidth = 4f

        // 글로우 Paint 설정
        glowPaint.asFrameworkPaint().apply {
            color = glowColor.copy(alpha = 0.4f * visualizerAlpha).toArgb()
            maskFilter = BlurMaskFilter(8f, BlurMaskFilter.Blur.NORMAL)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = barWidth * 2f
            strokeCap = android.graphics.Paint.Cap.ROUND
        }

        audioData.forEachIndexed { index, amplitude ->
            val barHeight = 3f + amplitude * maxBarHeight  // 최소 3px

            val startX = center.x + innerRadius * cosTable[index]
            val startY = center.y + innerRadius * sinTable[index]
            val endX = center.x + (innerRadius + barHeight) * cosTable[index]
            val endY = center.y + (innerRadius + barHeight) * sinTable[index]

            // 1. 글로우 (nativeCanvas)
            drawContext.canvas.nativeCanvas.drawLine(
                startX, startY, endX, endY,
                glowPaint.asFrameworkPaint()
            )

            // 2. 바 본체
            drawLine(
                color = glowColor.copy(alpha = visualizerAlpha),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}
```

#### 눈 반응 통합

```kotlin
// RobotEyeScreen.kt 프레임 루프에 추가할 로직
// 비트 감지 → 눈 반응
if (isMusicPlaying) {
    val bassIntensity = musicVisualizerController.getBassIntensity()

    // 1. 글로우 강도 증가
    val musicGlowBoost = bassIntensity * 0.3f

    // 2. 눈 크기 미세 확대
    val musicScaleBoost = 1f + bassIntensity * 0.06f

    // 3. EyeState에 반영
    eyeState = eyeState.copy(
        glowIntensity = (profile.glowIntensity + musicGlowBoost).coerceAtMost(1.3f)
    )

    // ExpressionCompositor에서 musicScaleBoost 적용
}
```

### 8.5 아키텍처 통합 방안

```
새로 추가할 파일:
  com.watchaibo.music/
    MusicVisualizerController.kt   -- 비주얼라이저 상태 관리 + 오디오 데이터 처리
    AudioCaptureHelper.kt          -- Visualizer API 래퍼
    SimulatedVisualizer.kt         -- 권한 없을 때 시뮬레이션 데이터

  com.watchaibo.renderer/
    MusicVisualizerRenderer.kt     -- Canvas 렌더링 (방사형 바 + 배경 글로우)

수정할 파일:
  RobotEyeScreen.kt               -- MusicVisualizerController 통합
  EyeState.kt                     -- musicBeatIntensity 필드 추가 (선택)
  ExpressionCompositor.kt         -- 음악 비트 스케일 합성
  model/SpecialEffect.kt          -- MUSIC_MODE 추가 (선택)
```

### 8.6 구현 우선순위

```
Phase 1 (MVP - 가장 빠르게 눈에 보이는 효과):
  1. MusicVisualizerController 기본 구조
  2. SimulatedVisualizer (권한 없이 테스트 가능)
  3. 눈 글로우 강도 연동 (가장 간단한 반응)
  4. 눈 크기 비트 연동
  → 코드 변경 최소, 기존 인프라 활용

Phase 2 (비주얼라이저 렌더링):
  5. MusicVisualizerRenderer (방사형 네온 바)
  6. 배경 글로우 맥동
  7. RobotEyeScreen에 레이어 통합
  → 시각적 완성도 대폭 향상

Phase 3 (오디오 캡처):
  8. AudioCaptureHelper (Visualizer API)
  9. 권한 요청 플로우
  10. 실제 FFT 데이터 → 비주얼라이저 연동
  → 실제 음악과 동기화

Phase 4 (폴리시):
  11. 음표 파티클 이펙트
  12. 좌우 흔들림 (Eye Sway)
  13. 배터리 레벨별 최적화
  14. Ambient 모드 전환 처리
  → 최종 완성
```

### 8.7 핵심 원칙 요약

1. **눈이 주인공**: 비주얼라이저는 보조 역할. 눈을 가리지 않아야 함
2. **네온 통일**: 비주얼라이저 색상 = 현재 감정의 glowColor
3. **원형 활용**: 방사형 레이아웃으로 원형 화면의 가장자리를 활용
4. **성능 우선**: 30fps 비주얼라이저 + 60fps 눈 = 독립적 프레임 레이트
5. **점진적 구현**: Phase 1~4로 나누어 MVP부터 빠르게 확인

---

## 참고 자료

- [Compose Audio Waveform 라이브러리](https://github.com/lincollincol/compose-audiowaveform)
- [Jetpack Compose 오디오 비주얼라이저 튜토리얼](https://www.glureau.com/2021/09/03/Compose-Sound-Visualizer/)
- [CircleMusicWaveform (원형 파형)](https://github.com/yozyyyqls/CircleMusicWaveform)
- [Compose Canvas 네온 글로우 효과](https://github.com/SmartToolFactory/Jetpack-Compose-Tutorials)
- [Android Visualizer API 문서](https://developer.android.com/reference/android/media/audiofx/Visualizer)
- [Wear OS 배터리 최적화](https://developer.android.com/training/wearables/apps/power)
- [Samsung 원형 UX 디자인 스토리](https://design.samsung.com/global/contents/circular_ux/)
- [Wear OS MediaSession/NotificationListener](https://stackoverflow.com/questions/76105978/find-currently-playing-song-on-wear-os)
- [AGSL 커스텀 셰이더](https://blog.kinto-technologies.com/posts/2024-12-15-AGSL/)
- [Compose BlendMode / 글로우 보더](https://medium.com/@yuriyskul/shadow-halo-effect-with-transparent-outline-borders-for-circular-shapes-in-jetpack-compose-using-c2d03562e17b)

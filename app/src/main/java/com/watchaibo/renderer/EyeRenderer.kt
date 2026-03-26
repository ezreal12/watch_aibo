package com.watchaibo.renderer

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.watchaibo.model.EyeState
import com.watchaibo.model.SpecialEffect
import com.watchaibo.util.WatchAiboLogger

// 로봇 눈 Compose Canvas 렌더러 - TicWatch Pro 5 (466x466 원형 AMOLED) 전용

private const val TAG = "EyeRenderer"
private const val DEFAULT_GLOW_BLUR_RADIUS = 28f   // 글로우 블러 기본 반경 (px)
private const val PUPIL_MAX_TRAVEL_RATIO = 0.25f    // 동공 최대 이동 범위 (눈 너비 대비)
private const val HIGHLIGHT_SIZE_RATIO = 0.3f       // 하이라이트 크기 (동공 대비)
private const val HIGHLIGHT_OFFSET_RATIO = -0.25f   // 하이라이트 오프셋 (동공 대비)
private const val DEAD_X_STROKE_RATIO = 0.06f       // DEAD_EYES X 선 두께 (눈 너비 대비)
private const val STAR_POINTS = 5                   // 별 꼭짓점 개수
private const val STAR_INNER_RATIO = 0.4f           // 별 안쪽 반지름 비율

/**
 * EyeState를 입력받아 두 눈을 Canvas에 렌더링하는 Composable.
 *
 * 렌더링 순서:
 * 1. 배경 검정
 * 2. 원형 클리핑 (Wear OS 원형 디스플레이)
 * 3. 글로우 레이어 (blur된 눈 형태)
 * 4. 눈 본체 (RoundRect)
 * 5. 동공 (검정 원)
 * 6. 하이라이트 (흰 반짝임 점)
 * 7. 특수 이펙트 오버레이
 */
@Composable
fun EyeRenderer(eyeState: EyeState) {
    // Paint 객체 캐싱 - 매 프레임 재생성 방지
    val glowPaint = remember {
        Paint().also { paint ->
            paint.asFrameworkPaint().apply {
                isAntiAlias = true
            }
        }
    }
    val bodyPaint = remember {
        Paint().also { paint ->
            paint.asFrameworkPaint().apply {
                isAntiAlias = true
            }
        }
    }

    // 이전 이펙트 추적 (로깅용)
    val prevEffect = remember { mutableMapOf("effect" to SpecialEffect.NONE.name) }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        val centerX = canvasWidth / 2f
        val centerY = canvasHeight / 2f
        val radius = minOf(canvasWidth, canvasHeight) / 2f

        // --- 1. 배경 검정 ---
        drawRect(color = Color.Black, size = size)

        // --- 2. 원형 클리핑 ---
        val clipCirclePath = Path().apply {
            addOval(Rect(centerX - radius, centerY - radius, centerX + radius, centerY + radius))
        }

        clipPath(clipCirclePath) {
            // 이펙트 변경 로깅
            val currentEffect = eyeState.specialEffect
            if (prevEffect["effect"] != currentEffect.name) {
                WatchAiboLogger.d(TAG, "이펙트 변경: ${prevEffect["effect"]} → ${currentEffect.name}")
                prevEffect["effect"] = currentEffect.name
            }

            // 글로우 Paint 업데이트
            val glowBlurRadius = DEFAULT_GLOW_BLUR_RADIUS * eyeState.glowIntensity
            glowPaint.asFrameworkPaint().apply {
                color = eyeState.glowColor.copy(alpha = 0.6f * eyeState.glowIntensity).toArgb()
                maskFilter = if (eyeState.glowIntensity > 0f) {
                    BlurMaskFilter(glowBlurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
                } else {
                    null
                }
            }

            // 눈 본체 Paint 업데이트
            bodyPaint.asFrameworkPaint().apply {
                color = eyeState.glowColor.toArgb()
            }

            // 바운스 오프셋 적용
            val bounceY = eyeState.bounceOffsetY

            // DIZZY_SPIN 처리: 전체 눈을 회전
            val isDizzy = currentEffect == SpecialEffect.DIZZY_SPIN
            val dizzyAngle = if (isDizzy) eyeState.dizzyRotation else 0f

            // 회전 적용 (DIZZY 이펙트)
            if (isDizzy) {
                rotate(degrees = dizzyAngle, pivot = Offset(centerX, centerY + bounceY)) {
                    renderBothEyes(eyeState, glowPaint, bodyPaint, centerX, centerY, bounceY, radius)
                }
            } else {
                renderBothEyes(eyeState, glowPaint, bodyPaint, centerX, centerY, bounceY, radius)
            }
        }
    }
}

/** 왼쪽/오른쪽 두 눈을 모두 렌더링한다. */
private fun DrawScope.renderBothEyes(
    eyeState: EyeState,
    glowPaint: Paint,
    bodyPaint: Paint,
    centerX: Float,
    centerY: Float,
    bounceY: Float,
    displayRadius: Float
) {
    val expr = eyeState.expression
    val screenSize = minOf(size.width, size.height)

    // 눈 간격 계산 (화면 대비)
    val spacing = expr.eyeSpacing * screenSize
    val verticalOffset = expr.verticalOffset * screenSize

    // 왼쪽 눈 중심
    val leftEyeCx = centerX - spacing
    val leftEyeCy = centerY + verticalOffset + bounceY

    // 오른쪽 눈 중심
    val rightEyeCx = centerX + spacing
    val rightEyeCy = centerY + verticalOffset + bounceY

    // 왼쪽 눈
    renderSingleEye(
        eyeState = eyeState,
        glowPaint = glowPaint,
        bodyPaint = bodyPaint,
        eyeCenterX = leftEyeCx,
        eyeCenterY = leftEyeCy,
        eyeScale = expr.leftEyeScale,
        screenSize = screenSize,
        isLeftEye = true
    )

    // 오른쪽 눈
    renderSingleEye(
        eyeState = eyeState,
        glowPaint = glowPaint,
        bodyPaint = bodyPaint,
        eyeCenterX = rightEyeCx,
        eyeCenterY = rightEyeCy,
        eyeScale = expr.rightEyeScale,
        screenSize = screenSize,
        isLeftEye = false
    )
}

/** 하나의 눈을 렌더링한다. 특수 이펙트에 따라 렌더링 방식이 달라진다. */
private fun DrawScope.renderSingleEye(
    eyeState: EyeState,
    glowPaint: Paint,
    bodyPaint: Paint,
    eyeCenterX: Float,
    eyeCenterY: Float,
    eyeScale: Float,
    screenSize: Float,
    isLeftEye: Boolean
) {
    val expr = eyeState.expression
    val effect = eyeState.specialEffect

    // 눈 크기 계산 (화면 비율 → 실제 픽셀)
    val baseWidth = expr.eyeWidth * screenSize * eyeScale
    val baseHeight = expr.eyeHeight * screenSize * eyeScale

    // 깜빡임 적용: blinkProgress에 따라 높이를 줄임
    val blinkFactor = 1f - eyeState.blinkProgress
    val eyeHeight = (baseHeight * blinkFactor * expr.eyeOpenness).coerceAtLeast(2f)
    val eyeWidth = baseWidth

    // 특수 이펙트별 분기
    when (effect) {
        SpecialEffect.HEART_EYES -> {
            renderHeartEye(
                glowPaint, bodyPaint, eyeCenterX, eyeCenterY,
                eyeWidth, eyeHeight, eyeState.glowColor, eyeState.glowIntensity
            )
            return
        }
        SpecialEffect.DEAD_EYES -> {
            renderDeadEye(
                eyeCenterX, eyeCenterY, eyeWidth, eyeHeight,
                eyeState.glowColor, eyeState.glowIntensity, glowPaint
            )
            return
        }
        else -> { /* 일반 렌더링 또는 STAR_EYES 오버레이 */ }
    }

    // 모서리 둥글기 계산
    val cornerRadiusPx = expr.cornerRadius * minOf(eyeWidth, eyeHeight)

    // RoundRect 좌표 계산
    val left = eyeCenterX - eyeWidth / 2f
    val top = eyeCenterY - eyeHeight / 2f
    val right = eyeCenterX + eyeWidth / 2f
    val bottom = eyeCenterY + eyeHeight / 2f

    // --- 3. 글로우 레이어 ---
    if (eyeState.glowIntensity > 0f) {
        drawContext.canvas.nativeCanvas.drawRoundRect(
            left, top, right, bottom,
            cornerRadiusPx, cornerRadiusPx,
            glowPaint.asFrameworkPaint()
        )
    }

    // --- 4. 눈 본체 (RoundRect) ---
    drawRoundRect(
        color = eyeState.glowColor,
        topLeft = Offset(left, top),
        size = Size(eyeWidth, eyeHeight),
        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
    )

    // --- 5. 동공 ---
    if (eyeState.blinkProgress < 0.9f) {
        renderPupil(
            eyeState = eyeState,
            eyeCenterX = eyeCenterX,
            eyeCenterY = eyeCenterY,
            eyeWidth = eyeWidth,
            eyeHeight = eyeHeight
        )
    }

    // --- 6. 하이라이트 (흰 반짝임 점) ---
    if (eyeState.blinkProgress < 0.8f) {
        renderHighlight(
            eyeCenterX = eyeCenterX,
            eyeCenterY = eyeCenterY,
            eyeWidth = eyeWidth,
            eyeHeight = eyeHeight,
            pupilSize = expr.pupilSize
        )
    }

    // --- 7. STAR_EYES 오버레이 ---
    if (effect == SpecialEffect.STAR_EYES) {
        renderStarOverlay(
            eyeCenterX = eyeCenterX,
            eyeCenterY = eyeCenterY,
            eyeWidth = eyeWidth,
            eyeHeight = eyeHeight,
            glowColor = eyeState.glowColor
        )
    }
}

/** 눈 안에 검정 동공 원을 그린다. 시선(gazeX, gazeY)에 따라 동공 위치가 이동한다. */
private fun DrawScope.renderPupil(
    eyeState: EyeState,
    eyeCenterX: Float,
    eyeCenterY: Float,
    eyeWidth: Float,
    eyeHeight: Float
) {
    val expr = eyeState.expression
    val pupilRadius = expr.pupilSize * minOf(eyeWidth, eyeHeight)

    // 시선 + expression 오프셋 결합
    val gazeOffsetX = (eyeState.gazeX + expr.pupilOffsetX) * eyeWidth * PUPIL_MAX_TRAVEL_RATIO
    val gazeOffsetY = (eyeState.gazeY + expr.pupilOffsetY) * eyeHeight * PUPIL_MAX_TRAVEL_RATIO

    // 동공 중심
    val pupilCx = eyeCenterX + gazeOffsetX
    val pupilCy = eyeCenterY + gazeOffsetY

    // 동공 외곽 (진한 네이비 - 부드러운 느낌)
    drawCircle(
        color = Color(0xFF1A1A2E),
        radius = pupilRadius,
        center = Offset(pupilCx, pupilCy)
    )

    // 동공 내부 (더 진한 코어 - 깊이감)
    drawCircle(
        color = Color(0xFF0D0D1A),
        radius = pupilRadius * 0.55f,
        center = Offset(pupilCx, pupilCy)
    )
}

/** 동공 영역에 작은 흰 반짝임 점을 그려 생동감을 더한다. */
private fun DrawScope.renderHighlight(
    eyeCenterX: Float,
    eyeCenterY: Float,
    eyeWidth: Float,
    eyeHeight: Float,
    pupilSize: Float
) {
    val pupilRadius = pupilSize * minOf(eyeWidth, eyeHeight)
    val highlightRadius = pupilRadius * HIGHLIGHT_SIZE_RATIO
    val offsetX = pupilRadius * HIGHLIGHT_OFFSET_RATIO
    val offsetY = pupilRadius * HIGHLIGHT_OFFSET_RATIO

    // 메인 하이라이트 (큰 점)
    drawCircle(
        color = Color.White.copy(alpha = 0.9f),
        radius = highlightRadius,
        center = Offset(eyeCenterX + offsetX, eyeCenterY + offsetY)
    )

    // 서브 하이라이트 (작은 점, 반대편)
    drawCircle(
        color = Color.White.copy(alpha = 0.5f),
        radius = highlightRadius * 0.5f,
        center = Offset(
            eyeCenterX - offsetX * 0.8f,
            eyeCenterY - offsetY * 0.6f
        )
    )
}

/** 눈 대신 하트 모양을 Path로 그린다. */
private fun DrawScope.renderHeartEye(
    glowPaint: Paint,
    bodyPaint: Paint,
    cx: Float,
    cy: Float,
    eyeWidth: Float,
    eyeHeight: Float,
    glowColor: Color,
    glowIntensity: Float
) {
    val heartSize = minOf(eyeWidth, eyeHeight) * 0.9f

    val heartPath = createHeartPath(cx, cy, heartSize)

    // 글로우 레이어
    if (glowIntensity > 0f) {
        drawContext.canvas.nativeCanvas.drawPath(
            heartPath.asAndroidPath(),
            glowPaint.asFrameworkPaint()
        )
    }

    // 하트 본체
    drawPath(
        path = heartPath,
        color = glowColor
    )

    // 하트 안쪽 하이라이트
    val smallHighlight = heartSize * 0.12f
    drawCircle(
        color = Color.White.copy(alpha = 0.7f),
        radius = smallHighlight,
        center = Offset(cx - heartSize * 0.15f, cy - heartSize * 0.1f)
    )
}

/** 하트 모양 Path를 생성한다. */
private fun createHeartPath(cx: Float, cy: Float, heartSize: Float): Path {
    val halfSize = heartSize / 2f
    return Path().apply {
        // 하트의 아래쪽 꼭짓점에서 시작
        moveTo(cx, cy + halfSize * 0.6f)
        // 왼쪽 곡선
        cubicTo(
            cx - halfSize * 1.2f, cy - halfSize * 0.1f,
            cx - halfSize * 0.6f, cy - halfSize * 0.9f,
            cx, cy - halfSize * 0.4f
        )
        // 오른쪽 곡선
        cubicTo(
            cx + halfSize * 0.6f, cy - halfSize * 0.9f,
            cx + halfSize * 1.2f, cy - halfSize * 0.1f,
            cx, cy + halfSize * 0.6f
        )
        close()
    }
}

/** 눈 위에 별 모양 반짝임 오버레이를 그린다. */
private fun DrawScope.renderStarOverlay(
    eyeCenterX: Float,
    eyeCenterY: Float,
    eyeWidth: Float,
    eyeHeight: Float,
    glowColor: Color
) {
    val starRadius = minOf(eyeWidth, eyeHeight) * 0.35f
    val starPath = createStarPath(
        cx = eyeCenterX,
        cy = eyeCenterY,
        outerRadius = starRadius,
        innerRadius = starRadius * STAR_INNER_RATIO,
        points = STAR_POINTS
    )

    // 밝은 별 오버레이
    drawPath(
        path = starPath,
        color = Color.White.copy(alpha = 0.85f)
    )

    // 별 테두리 (글로우 색상)
    drawPath(
        path = createStarPath(
            cx = eyeCenterX,
            cy = eyeCenterY,
            outerRadius = starRadius * 1.1f,
            innerRadius = starRadius * STAR_INNER_RATIO * 1.1f,
            points = STAR_POINTS
        ),
        color = glowColor.copy(alpha = 0.4f)
    )
}

/** 별 모양 Path를 생성한다. */
private fun createStarPath(
    cx: Float,
    cy: Float,
    outerRadius: Float,
    innerRadius: Float,
    points: Int
): Path {
    val path = Path()
    val angleStep = Math.PI / points
    // 시작 각도: 위를 향하도록 -90도
    val startAngle = -Math.PI / 2.0

    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = startAngle + i * angleStep
        val x = cx + (r * kotlin.math.cos(angle)).toFloat()
        val y = cy + (r * kotlin.math.sin(angle)).toFloat()

        if (i == 0) {
            path.moveTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }
    path.close()
    return path
}

/** X_X 모양의 죽은 눈을 그린다. 두 개의 교차 선으로 X 형태를 만든다. */
private fun DrawScope.renderDeadEye(
    cx: Float,
    cy: Float,
    eyeWidth: Float,
    eyeHeight: Float,
    glowColor: Color,
    glowIntensity: Float,
    glowPaint: Paint
) {
    val xSize = minOf(eyeWidth, eyeHeight) * 0.4f
    val strokeWidth = eyeWidth * DEAD_X_STROKE_RATIO

    // 글로우용 X (블러 처리)
    if (glowIntensity > 0f) {
        val nativeCanvas = drawContext.canvas.nativeCanvas
        val linePaint = glowPaint.asFrameworkPaint().apply {
            this.strokeWidth = strokeWidth * 1.5f
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
        // 대각선 1: \ 방향
        nativeCanvas.drawLine(
            cx - xSize, cy - xSize,
            cx + xSize, cy + xSize,
            linePaint
        )
        // 대각선 2: / 방향
        nativeCanvas.drawLine(
            cx + xSize, cy - xSize,
            cx - xSize, cy + xSize,
            linePaint
        )
    }

    // X 본체
    // 대각선 1: \
    drawLine(
        color = glowColor,
        start = Offset(cx - xSize, cy - xSize),
        end = Offset(cx + xSize, cy + xSize),
        strokeWidth = strokeWidth,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
    // 대각선 2: /
    drawLine(
        color = glowColor,
        start = Offset(cx + xSize, cy - xSize),
        end = Offset(cx - xSize, cy + xSize),
        strokeWidth = strokeWidth,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}

/** Compose Path를 Android Path로 변환하는 확장 함수. */
private fun Path.asAndroidPath(): android.graphics.Path {
    val androidPath = android.graphics.Path()
    // Compose Path → Android Path 변환을 위해 nativeCanvas 활용
    // Compose의 Path 내부 구현은 Android Path를 래핑하므로 직접 접근
    try {
        val field = this::class.java.getDeclaredField("internalPath")
        field.isAccessible = true
        return field.get(this) as android.graphics.Path
    } catch (e: Exception) {
        WatchAiboLogger.w(TAG, "Path 변환 실패, 리플렉션 폴백: ${e.message}")
        // 폴백: 빈 패스 반환 (글로우만 생략)
        return androidPath
    }
}

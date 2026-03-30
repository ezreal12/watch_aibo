package com.watchaibo.renderer

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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

/**
 * 렌더링된 눈의 화면 좌표 바운딩박스.
 * TouchHandler에서 드래그 시작점이 눈 위인지 판정하는 데 사용.
 */
data class EyeBounds(
    val leftEyeRect: Rect = Rect.Zero,
    val rightEyeRect: Rect = Rect.Zero
) {
    /** 주어진 화면 좌표가 어느 한쪽 눈 영역(패딩 포함) 안에 있는지 */
    fun containsPoint(x: Float, y: Float, padding: Float = 20f): Boolean {
        val expandedLeft = Rect(
            leftEyeRect.left - padding,
            leftEyeRect.top - padding,
            leftEyeRect.right + padding,
            leftEyeRect.bottom + padding
        )
        val expandedRight = Rect(
            rightEyeRect.left - padding,
            rightEyeRect.top - padding,
            rightEyeRect.right + padding,
            rightEyeRect.bottom + padding
        )
        return expandedLeft.contains(Offset(x, y)) || expandedRight.contains(Offset(x, y))
    }
}

private const val TAG = "EyeRenderer"
private const val DEFAULT_GLOW_BLUR_RADIUS = 28f   // 글로우 블러 기본 반경 (px)
private const val GAZE_TRAVEL_RATIO = 0.18f         // 시선에 따른 눈 전체 이동 범위 (눈 크기 대비)
private const val DEAD_X_STROKE_RATIO = 0.06f       // DEAD_EYES X 선 두께 (눈 너비 대비)
private const val STAR_POINTS = 5                   // 별 꼭짓점 개수
private const val STAR_INNER_RATIO = 0.4f           // 별 안쪽 반지름 비율

/**
 * EyeState를 입력받아 두 눈을 Canvas에 렌더링하는 Composable.
 *
 * 렌더링 순서 (Cozmo/Vector 스타일 - 동공 없음):
 * 1. 배경 검정
 * 2. 원형 클리핑 (Wear OS 원형 디스플레이)
 * 3. 시선(gazeX, gazeY)에 따른 눈 위치 오프셋 계산
 * 4. 글로우 레이어 (blur된 눈 형태)
 * 5. 눈 본체 (RoundRect, 단색)
 * 6. 특수 이펙트 오버레이
 */
@Composable
fun EyeRenderer(
    eyeState: EyeState,
    onEyeBoundsCalculated: ((EyeBounds) -> Unit)? = null
) {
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

    // BlurMaskFilter 캐싱 - glowBlurRadius가 변하지 않으면 재생성하지 않음
    val cachedBlurRadius = remember { mutableFloatStateOf(-1f) }
    val cachedBlurFilter = remember { mutableStateOf<BlurMaskFilter?>(null) }

    // 원형 클리핑 Path 캐싱 - 화면 크기가 변하지 않으므로 매 프레임 재생성 불필요
    val clipCirclePath = remember { Path() }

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

        // --- 2. 원형 클리핑 (캐싱된 Path 재사용) ---
        clipCirclePath.reset()
        clipCirclePath.addOval(Rect(centerX - radius, centerY - radius, centerX + radius, centerY + radius))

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
                    val coercedRadius = glowBlurRadius.coerceAtLeast(1f)
                    // BlurMaskFilter 캐싱: radius가 변하지 않으면 이전 인스턴스 재사용
                    if (kotlin.math.abs(coercedRadius - cachedBlurRadius.floatValue) > 0.01f) {
                        val newFilter = BlurMaskFilter(coercedRadius, BlurMaskFilter.Blur.NORMAL)
                        cachedBlurRadius.floatValue = coercedRadius
                        cachedBlurFilter.value = newFilter
                        newFilter
                    } else {
                        cachedBlurFilter.value
                    }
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
            val bounds: EyeBounds
            if (isDizzy) {
                rotate(degrees = dizzyAngle, pivot = Offset(centerX, centerY + bounceY)) {
                    renderBothEyes(eyeState, glowPaint, bodyPaint, centerX, centerY, bounceY, radius)
                }
                // DIZZY 회전 시에도 바운딩박스는 회전 전 좌표 기준으로 계산
                bounds = calculateEyeBounds(eyeState, centerX, centerY, bounceY)
            } else {
                renderBothEyes(eyeState, glowPaint, bodyPaint, centerX, centerY, bounceY, radius)
                bounds = calculateEyeBounds(eyeState, centerX, centerY, bounceY)
            }

            // 눈 바운딩박스 콜백
            onEyeBoundsCalculated?.invoke(bounds)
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

/**
 * 두 눈의 바운딩박스를 계산한다.
 * renderSingleEye와 동일한 크기/위치 공식을 사용하여 정확한 영역을 산출한다.
 */
private fun DrawScope.calculateEyeBounds(
    eyeState: EyeState,
    centerX: Float,
    centerY: Float,
    bounceY: Float
): EyeBounds {
    val expr = eyeState.expression
    val screenSize = minOf(size.width, size.height)

    val spacing = expr.eyeSpacing * screenSize
    val verticalOffset = expr.verticalOffset * screenSize

    val leftEyeCx = centerX - spacing
    val leftEyeCy = centerY + verticalOffset + bounceY
    val rightEyeCx = centerX + spacing
    val rightEyeCy = centerY + verticalOffset + bounceY

    // 왼쪽 눈 크기
    val leftBaseW = expr.eyeWidth * screenSize * expr.leftEyeScale
    val leftBaseH = expr.eyeHeight * screenSize * expr.leftEyeScale
    val blinkFactor = 1f - eyeState.blinkProgress
    val leftEyeW = leftBaseW
    val leftEyeH = (leftBaseH * blinkFactor * expr.eyeOpenness).coerceAtLeast(2f)

    // 오른쪽 눈 크기
    val rightBaseW = expr.eyeWidth * screenSize * expr.rightEyeScale
    val rightBaseH = expr.eyeHeight * screenSize * expr.rightEyeScale
    val rightEyeW = rightBaseW
    val rightEyeH = (rightBaseH * blinkFactor * expr.eyeOpenness).coerceAtLeast(2f)

    // 시선 오프셋 적용
    val leftGazeOffsetX = eyeState.gazeX * leftEyeW * GAZE_TRAVEL_RATIO
    val leftGazeOffsetY = eyeState.gazeY * leftEyeH * GAZE_TRAVEL_RATIO
    val rightGazeOffsetX = eyeState.gazeX * rightEyeW * GAZE_TRAVEL_RATIO
    val rightGazeOffsetY = eyeState.gazeY * rightEyeH * GAZE_TRAVEL_RATIO

    return EyeBounds(
        leftEyeRect = Rect(
            offset = Offset(
                leftEyeCx + leftGazeOffsetX - leftEyeW / 2f,
                leftEyeCy + leftGazeOffsetY - leftEyeH / 2f
            ),
            size = Size(leftEyeW, leftEyeH)
        ),
        rightEyeRect = Rect(
            offset = Offset(
                rightEyeCx + rightGazeOffsetX - rightEyeW / 2f,
                rightEyeCy + rightGazeOffsetY - rightEyeH / 2f
            ),
            size = Size(rightEyeW, rightEyeH)
        )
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

    // --- 3. 시선에 따른 눈 전체 위치 오프셋 (Cozmo/Vector 스타일) ---
    // 동공 대신 눈 RoundRect 자체를 gazeX, gazeY 방향으로 미세하게 이동
    val gazeOffsetX = eyeState.gazeX * eyeWidth * GAZE_TRAVEL_RATIO
    val gazeOffsetY = eyeState.gazeY * eyeHeight * GAZE_TRAVEL_RATIO
    val gazeAdjustedCenterX = eyeCenterX + gazeOffsetX
    val gazeAdjustedCenterY = eyeCenterY + gazeOffsetY

    // RoundRect 좌표 계산 (시선 오프셋 적용)
    val left = gazeAdjustedCenterX - eyeWidth / 2f
    val top = gazeAdjustedCenterY - eyeHeight / 2f
    val right = gazeAdjustedCenterX + eyeWidth / 2f
    val bottom = gazeAdjustedCenterY + eyeHeight / 2f

    // --- 4. 글로우 레이어 ---
    if (eyeState.glowIntensity > 0f) {
        drawContext.canvas.nativeCanvas.drawRoundRect(
            left, top, right, bottom,
            cornerRadiusPx, cornerRadiusPx,
            glowPaint.asFrameworkPaint()
        )
    }

    // --- 5. 눈 본체 (RoundRect, 단색 - 동공 없음) ---
    drawRoundRect(
        color = eyeState.glowColor,
        topLeft = Offset(left, top),
        size = Size(eyeWidth, eyeHeight),
        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
    )

    // --- 6. STAR_EYES 오버레이 ---
    if (effect == SpecialEffect.STAR_EYES) {
        renderStarOverlay(
            eyeCenterX = gazeAdjustedCenterX,
            eyeCenterY = gazeAdjustedCenterY,
            eyeWidth = eyeWidth,
            eyeHeight = eyeHeight,
            glowColor = eyeState.glowColor
        )
    }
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

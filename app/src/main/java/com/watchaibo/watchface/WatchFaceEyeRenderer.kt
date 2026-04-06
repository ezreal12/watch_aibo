package com.watchaibo.watchface

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import com.watchaibo.model.EyeState
import com.watchaibo.model.SpecialEffect
import com.watchaibo.util.WatchAiboLogger

/**
 * android.graphics.Canvas 기반 눈 렌더러 (WatchFaceService용).
 * EyeRenderer.kt (Compose DrawScope 버전)를 Canvas API로 포팅.
 */
class WatchFaceEyeRenderer {

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var cachedBlurRadius = -1f
    private var cachedBlurFilter: BlurMaskFilter? = null
    private val clipPath = Path()
    private val heartPath = Path()
    private val starPath = Path()
    private val rectF = RectF()

    companion object {
        private const val TAG = "WFEyeRenderer"
        private const val DEFAULT_GLOW_BLUR_RADIUS = 28f
        private const val GAZE_TRAVEL_RATIO = 0.18f
        private const val DEAD_X_STROKE_RATIO = 0.06f
        private const val STAR_POINTS = 5
        private const val STAR_INNER_RATIO = 0.4f
    }

    fun render(canvas: Canvas, eyeState: EyeState) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(width, height) / 2f

        // 1. 배경 검정
        canvas.drawColor(android.graphics.Color.BLACK)

        // 2. 원형 클리핑
        clipPath.reset()
        clipPath.addCircle(centerX, centerY, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // 글로우 Paint 업데이트
        val glowBlurRadius = DEFAULT_GLOW_BLUR_RADIUS * eyeState.glowIntensity
        glowPaint.color = eyeState.glowColor.copy(alpha = 0.6f * eyeState.glowIntensity).toArgb()
        if (eyeState.glowIntensity > 0f) {
            val coercedRadius = glowBlurRadius.coerceAtLeast(1f)
            if (kotlin.math.abs(coercedRadius - cachedBlurRadius) > 0.01f) {
                cachedBlurFilter = BlurMaskFilter(coercedRadius, BlurMaskFilter.Blur.NORMAL)
                cachedBlurRadius = coercedRadius
            }
            glowPaint.maskFilter = cachedBlurFilter
        } else {
            glowPaint.maskFilter = null
        }

        // 눈 본체 Paint 업데이트
        bodyPaint.color = eyeState.glowColor.toArgb()
        bodyPaint.style = Paint.Style.FILL

        val bounceY = eyeState.bounceOffsetY
        val isDizzy = eyeState.specialEffect == SpecialEffect.DIZZY_SPIN

        if (isDizzy) {
            canvas.save()
            canvas.rotate(eyeState.dizzyRotation, centerX, centerY + bounceY)
            renderBothEyes(canvas, eyeState, centerX, centerY, bounceY, radius)
            canvas.restore()
        } else {
            renderBothEyes(canvas, eyeState, centerX, centerY, bounceY, radius)
        }

        canvas.restore() // clipPath restore
    }

    private fun renderBothEyes(
        canvas: Canvas, eyeState: EyeState,
        centerX: Float, centerY: Float, bounceY: Float, displayRadius: Float
    ) {
        val expr = eyeState.expression
        val screenSize = minOf(canvas.width.toFloat(), canvas.height.toFloat())
        val spacing = expr.eyeSpacing * screenSize
        val verticalOffset = expr.verticalOffset * screenSize

        renderSingleEye(
            canvas, eyeState,
            eyeCenterX = centerX - spacing,
            eyeCenterY = centerY + verticalOffset + bounceY,
            eyeScale = expr.leftEyeScale, screenSize = screenSize, isLeftEye = true
        )
        renderSingleEye(
            canvas, eyeState,
            eyeCenterX = centerX + spacing,
            eyeCenterY = centerY + verticalOffset + bounceY,
            eyeScale = expr.rightEyeScale, screenSize = screenSize, isLeftEye = false
        )
    }

    private fun renderSingleEye(
        canvas: Canvas, eyeState: EyeState,
        eyeCenterX: Float, eyeCenterY: Float,
        eyeScale: Float, screenSize: Float, isLeftEye: Boolean
    ) {
        val expr = eyeState.expression
        val effect = eyeState.specialEffect
        val baseWidth = expr.eyeWidth * screenSize * eyeScale
        val baseHeight = expr.eyeHeight * screenSize * eyeScale
        val blinkFactor = 1f - eyeState.blinkProgress
        val eyeHeight = (baseHeight * blinkFactor * expr.eyeOpenness).coerceAtLeast(2f)
        val eyeWidth = baseWidth

        when (effect) {
            SpecialEffect.HEART_EYES -> {
                renderHeartEye(canvas, eyeCenterX, eyeCenterY, eyeWidth, eyeHeight, eyeState)
                return
            }
            SpecialEffect.DEAD_EYES -> {
                renderDeadEye(canvas, eyeCenterX, eyeCenterY, eyeWidth, eyeHeight, eyeState)
                return
            }
            else -> { /* 일반 렌더링 */ }
        }

        val cornerRadiusPx = expr.cornerRadius * minOf(eyeWidth, eyeHeight)
        val gazeOffsetX = eyeState.gazeX * eyeWidth * GAZE_TRAVEL_RATIO
        val gazeOffsetY = eyeState.gazeY * eyeHeight * GAZE_TRAVEL_RATIO
        val cx = eyeCenterX + gazeOffsetX
        val cy = eyeCenterY + gazeOffsetY

        val left = cx - eyeWidth / 2f
        val top = cy - eyeHeight / 2f
        val right = cx + eyeWidth / 2f
        val bottom = cy + eyeHeight / 2f

        rectF.set(left, top, right, bottom)

        // 글로우 레이어
        if (eyeState.glowIntensity > 0f) {
            canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, glowPaint)
        }

        // 눈 본체
        canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, bodyPaint)

        // STAR_EYES 오버레이
        if (effect == SpecialEffect.STAR_EYES) {
            renderStarOverlay(canvas, cx, cy, eyeWidth, eyeHeight, eyeState)
        }
    }

    private fun renderHeartEye(
        canvas: Canvas, cx: Float, cy: Float,
        eyeWidth: Float, eyeHeight: Float, eyeState: EyeState
    ) {
        val heartSize = minOf(eyeWidth, eyeHeight) * 0.9f
        buildHeartPath(heartPath, cx, cy, heartSize)

        // 글로우
        if (eyeState.glowIntensity > 0f) {
            canvas.drawPath(heartPath, glowPaint)
        }

        // 본체
        canvas.drawPath(heartPath, bodyPaint)

        // 하이라이트
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(179, 255, 255, 255) // 0.7 alpha
        }
        canvas.drawCircle(
            cx - heartSize * 0.15f, cy - heartSize * 0.1f,
            heartSize * 0.12f, highlightPaint
        )
    }

    private fun buildHeartPath(path: Path, cx: Float, cy: Float, heartSize: Float) {
        val half = heartSize / 2f
        path.reset()
        path.moveTo(cx, cy + half * 0.6f)
        path.cubicTo(
            cx - half * 1.2f, cy - half * 0.1f,
            cx - half * 0.6f, cy - half * 0.9f,
            cx, cy - half * 0.4f
        )
        path.cubicTo(
            cx + half * 0.6f, cy - half * 0.9f,
            cx + half * 1.2f, cy - half * 0.1f,
            cx, cy + half * 0.6f
        )
        path.close()
    }

    private fun renderStarOverlay(
        canvas: Canvas, cx: Float, cy: Float,
        eyeWidth: Float, eyeHeight: Float, eyeState: EyeState
    ) {
        val starRadius = minOf(eyeWidth, eyeHeight) * 0.35f

        // 밝은 별
        buildStarPath(starPath, cx, cy, starRadius, starRadius * STAR_INNER_RATIO, STAR_POINTS)
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(217, 255, 255, 255) // 0.85 alpha
        }
        canvas.drawPath(starPath, whitePaint)

        // 별 테두리 (글로우 색상)
        buildStarPath(starPath, cx, cy, starRadius * 1.1f, starRadius * STAR_INNER_RATIO * 1.1f, STAR_POINTS)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = eyeState.glowColor.copy(alpha = 0.4f).toArgb()
        }
        canvas.drawPath(starPath, borderPaint)
    }

    private fun buildStarPath(
        path: Path, cx: Float, cy: Float,
        outerRadius: Float, innerRadius: Float, points: Int
    ) {
        path.reset()
        val angleStep = Math.PI / points
        val startAngle = -Math.PI / 2.0
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) outerRadius else innerRadius
            val angle = startAngle + i * angleStep
            val x = cx + (r * kotlin.math.cos(angle)).toFloat()
            val y = cy + (r * kotlin.math.sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun renderDeadEye(
        canvas: Canvas, cx: Float, cy: Float,
        eyeWidth: Float, eyeHeight: Float, eyeState: EyeState
    ) {
        val xSize = minOf(eyeWidth, eyeHeight) * 0.4f
        val strokeWidth = eyeWidth * DEAD_X_STROKE_RATIO

        // 글로우 X
        if (eyeState.glowIntensity > 0f) {
            strokePaint.apply {
                color = glowPaint.color
                this.strokeWidth = strokeWidth * 1.5f
                maskFilter = glowPaint.maskFilter
            }
            canvas.drawLine(cx - xSize, cy - xSize, cx + xSize, cy + xSize, strokePaint)
            canvas.drawLine(cx + xSize, cy - xSize, cx - xSize, cy + xSize, strokePaint)
        }

        // X 본체
        strokePaint.apply {
            color = eyeState.glowColor.toArgb()
            this.strokeWidth = strokeWidth
            maskFilter = null
        }
        canvas.drawLine(cx - xSize, cy - xSize, cx + xSize, cy + xSize, strokePaint)
        canvas.drawLine(cx + xSize, cy - xSize, cx - xSize, cy + xSize, strokePaint)
    }
}

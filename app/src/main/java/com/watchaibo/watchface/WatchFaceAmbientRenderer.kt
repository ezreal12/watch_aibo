package com.watchaibo.watchface

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.watchaibo.model.EyeState

/**
 * android.graphics.Canvas 기반 Ambient(AOD) 렌더러 (WatchFaceService용).
 * AmbientEyeRenderer.kt (Compose DrawScope 버전)를 Canvas API로 포팅.
 *
 * Wear OS Ambient 가이드라인:
 * - 전체 화면 픽셀의 15% 이하만 점등
 * - 검은 배경 + 흰색 윤곽선만
 * - 글로우 없음 (전력 절약)
 * - 특수 이펙트 무시
 */
class WatchFaceAmbientRenderer {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = AMBIENT_STROKE_WIDTH
        color = android.graphics.Color.WHITE
    }

    private val clipPath = Path()
    private val rectF = RectF()

    companion object {
        private const val GAZE_TRAVEL_RATIO = 0.18f
        private const val AMBIENT_STROKE_WIDTH = 3f
    }

    fun render(
        canvas: Canvas,
        eyeState: EyeState,
        burnInOffsetX: Float = 0f,
        burnInOffsetY: Float = 0f,
        isLowBitAmbient: Boolean = false
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(width, height) / 2f

        // 배경 검정
        canvas.drawColor(android.graphics.Color.BLACK)

        // 원형 클리핑
        clipPath.reset()
        clipPath.addCircle(centerX, centerY, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // 번인 보호 오프셋
        val offsetCX = centerX + burnInOffsetX
        val offsetCY = centerY + burnInOffsetY

        // Low-bit Ambient: 안티앨리어싱 비활성화
        strokePaint.isAntiAlias = !isLowBitAmbient

        renderBothEyes(canvas, eyeState, offsetCX, offsetCY)

        canvas.restore()
    }

    private fun renderBothEyes(
        canvas: Canvas, eyeState: EyeState,
        centerX: Float, centerY: Float
    ) {
        val expr = eyeState.expression
        val screenSize = minOf(canvas.width.toFloat(), canvas.height.toFloat())
        val spacing = expr.eyeSpacing * screenSize
        val verticalOffset = expr.verticalOffset * screenSize

        renderSingleEye(
            canvas, eyeState,
            centerX - spacing, centerY + verticalOffset,
            expr.leftEyeScale, screenSize
        )
        renderSingleEye(
            canvas, eyeState,
            centerX + spacing, centerY + verticalOffset,
            expr.rightEyeScale, screenSize
        )
    }

    private fun renderSingleEye(
        canvas: Canvas, eyeState: EyeState,
        eyeCenterX: Float, eyeCenterY: Float,
        eyeScale: Float, screenSize: Float
    ) {
        val expr = eyeState.expression
        val baseWidth = expr.eyeWidth * screenSize * eyeScale
        val baseHeight = expr.eyeHeight * screenSize * eyeScale
        val blinkFactor = 1f - eyeState.blinkProgress
        val eyeHeight = (baseHeight * blinkFactor * expr.eyeOpenness).coerceAtLeast(2f)
        val eyeWidth = baseWidth
        val cornerRadiusPx = expr.cornerRadius * minOf(eyeWidth, eyeHeight)

        val gazeOffsetX = eyeState.gazeX * eyeWidth * GAZE_TRAVEL_RATIO
        val gazeOffsetY = eyeState.gazeY * eyeHeight * GAZE_TRAVEL_RATIO
        val cx = eyeCenterX + gazeOffsetX
        val cy = eyeCenterY + gazeOffsetY

        rectF.set(cx - eyeWidth / 2f, cy - eyeHeight / 2f, cx + eyeWidth / 2f, cy + eyeHeight / 2f)

        // 윤곽선만 그리기
        canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
    }
}

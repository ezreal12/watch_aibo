package com.watchaibo.renderer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.watchaibo.model.EyeState
import com.watchaibo.util.WatchAiboLogger

private const val TAG = "AmbientEyeRenderer"

/** 시선에 따른 눈 위치 이동 비율 (EyeRenderer와 동일) */
private const val GAZE_TRAVEL_RATIO = 0.18f

/** Ambient 모드 윤곽선 두께 (px) */
private const val AMBIENT_STROKE_WIDTH = 3f

/** Ambient 모드 눈 색상 */
private val AMBIENT_EYE_COLOR = Color.White

/** Low-bit Ambient 모드 눈 색상 (안티앨리어싱 비활성시 더 밝게) */
private val AMBIENT_LOW_BIT_EYE_COLOR = Color.White

/**
 * Ambient 모드 전용 간소화 눈 렌더러.
 *
 * Interactive 모드의 EyeRenderer와 달리:
 * - 네온 글로우 효과 없음 (전력 절약)
 * - 흰색 윤곽선으로만 눈 형태 표시
 * - 특수 이펙트(하트, 별, X_X) 무시
 * - 번인 보호를 위한 위치 오프셋 적용
 *
 * Wear OS Ambient 가이드라인:
 * - 전체 화면 픽셀의 15% 이하만 점등
 * - 검은 배경 + 최소한의 밝은 픽셀
 */
@Composable
fun AmbientEyeRenderer(
    eyeState: EyeState,
    burnInOffset: Offset = Offset.Zero,
    isLowBitAmbient: Boolean = false
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        val centerX = canvasWidth / 2f
        val centerY = canvasHeight / 2f
        val radius = minOf(canvasWidth, canvasHeight) / 2f

        // 배경 검정
        drawRect(color = Color.Black, size = size)

        // 원형 클리핑 (Wear OS 원형 디스플레이)
        val clipCirclePath = Path().apply {
            addOval(Rect(centerX - radius, centerY - radius, centerX + radius, centerY + radius))
        }

        clipPath(clipCirclePath) {
            // 번인 보호 오프셋 적용
            val offsetCenterX = centerX + burnInOffset.x
            val offsetCenterY = centerY + burnInOffset.y

            renderAmbientBothEyes(
                eyeState = eyeState,
                centerX = offsetCenterX,
                centerY = offsetCenterY,
                isLowBitAmbient = isLowBitAmbient
            )
        }
    }
}

/** 양쪽 눈을 Ambient 스타일로 렌더링 */
private fun DrawScope.renderAmbientBothEyes(
    eyeState: EyeState,
    centerX: Float,
    centerY: Float,
    isLowBitAmbient: Boolean
) {
    val expr = eyeState.expression
    val screenSize = minOf(size.width, size.height)

    val spacing = expr.eyeSpacing * screenSize
    val verticalOffset = expr.verticalOffset * screenSize

    // 왼쪽 눈
    renderAmbientSingleEye(
        eyeState = eyeState,
        eyeCenterX = centerX - spacing,
        eyeCenterY = centerY + verticalOffset,
        eyeScale = expr.leftEyeScale,
        screenSize = screenSize,
        isLowBitAmbient = isLowBitAmbient
    )

    // 오른쪽 눈
    renderAmbientSingleEye(
        eyeState = eyeState,
        eyeCenterX = centerX + spacing,
        eyeCenterY = centerY + verticalOffset,
        eyeScale = expr.rightEyeScale,
        screenSize = screenSize,
        isLowBitAmbient = isLowBitAmbient
    )
}

/** 단일 눈을 Ambient 스타일(윤곽선)로 렌더링 */
private fun DrawScope.renderAmbientSingleEye(
    eyeState: EyeState,
    eyeCenterX: Float,
    eyeCenterY: Float,
    eyeScale: Float,
    screenSize: Float,
    isLowBitAmbient: Boolean
) {
    val expr = eyeState.expression

    // 눈 크기 계산
    val baseWidth = expr.eyeWidth * screenSize * eyeScale
    val baseHeight = expr.eyeHeight * screenSize * eyeScale

    // 깜빡임 적용
    val blinkFactor = 1f - eyeState.blinkProgress
    val eyeHeight = (baseHeight * blinkFactor * expr.eyeOpenness).coerceAtLeast(2f)
    val eyeWidth = baseWidth

    // 모서리 둥글기
    val cornerRadiusPx = expr.cornerRadius * minOf(eyeWidth, eyeHeight)

    // 시선에 따른 위치 오프셋
    val gazeOffsetX = eyeState.gazeX * eyeWidth * GAZE_TRAVEL_RATIO
    val gazeOffsetY = eyeState.gazeY * eyeHeight * GAZE_TRAVEL_RATIO
    val adjustedCX = eyeCenterX + gazeOffsetX
    val adjustedCY = eyeCenterY + gazeOffsetY

    // RoundRect 좌표
    val left = adjustedCX - eyeWidth / 2f
    val top = adjustedCY - eyeHeight / 2f

    // 눈 색상 선택
    val eyeColor = if (isLowBitAmbient) AMBIENT_LOW_BIT_EYE_COLOR else AMBIENT_EYE_COLOR

    // 윤곽선만 그리기 (Stroke 스타일) - 전력 절약
    drawRoundRect(
        color = eyeColor,
        topLeft = Offset(left, top),
        size = Size(eyeWidth, eyeHeight),
        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
        style = Stroke(width = AMBIENT_STROKE_WIDTH)
    )
}

package com.watchaibo.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.min

/**
 * 폰 미연결 시 두 눈 사이 이마 위치에 표시되는 Bluetooth 아이콘 오버레이.
 * BT 심볼이 펄싱하는 애니메이션으로 검색 중 느낌을 줌.
 */
@Composable
fun BtDisconnectedOverlay(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "bt_pulse")

    // 펄싱 애니메이션: 밝기가 0.2 ~ 1.0 사이 반복
    val alpha1 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bt_pulse1"
    )

    val alpha2 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1000,
                delayMillis = 300,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bt_pulse2"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height
            val baseSize = min(canvasWidth, canvasHeight)

            // 아이콘 위치: 화면 상단 중앙 (이마 위치)
            val centerX = canvasWidth / 2f
            val centerY = canvasHeight * 0.18f

            // BT 아이콘 크기 비례
            val iconScale = baseSize * 0.06f
            val strokeWidth = baseSize * 0.012f

            val btColor = Color(0xFF64B5F6) // 연한 파란색

            val pulseAlpha = (alpha1 + alpha2) / 2f

            // ── Bluetooth 심볼 (ᛒ 모양) ──
            // 세로선: 중앙 위 → 중앙 아래
            val topY = centerY - iconScale * 1.0f
            val bottomY = centerY + iconScale * 1.0f
            val midY = centerY

            drawLine(
                color = btColor.copy(alpha = pulseAlpha),
                start = Offset(centerX, topY),
                end = Offset(centerX, bottomY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )

            // 오른쪽 상단 화살표: center_top → right_mid_upper, right_mid_upper → center
            val arrowRightX = centerX + iconScale * 0.6f
            val arrowTopMidY = centerY - iconScale * 0.5f
            val arrowBottomMidY = centerY + iconScale * 0.5f

            // 위쪽 화살표 경로: top → right_mid → center
            val topArrowPath = Path().apply {
                moveTo(centerX, topY)
                lineTo(arrowRightX, arrowTopMidY)
                lineTo(centerX, midY)
            }
            drawPath(
                path = topArrowPath,
                color = btColor.copy(alpha = pulseAlpha),
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // 아래쪽 화살표 경로: bottom → right_mid → center
            val bottomArrowPath = Path().apply {
                moveTo(centerX, bottomY)
                lineTo(arrowRightX, arrowBottomMidY)
                lineTo(centerX, midY)
            }
            drawPath(
                path = bottomArrowPath,
                color = btColor.copy(alpha = pulseAlpha),
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // 왼쪽 삼각 꼭짓점 (BT 심볼의 왼쪽 화살표)
            val arrowLeftX = centerX - iconScale * 0.5f

            // 왼쪽 상단 화살표: left → center (위쪽 중간)
            drawLine(
                color = btColor.copy(alpha = pulseAlpha),
                start = Offset(arrowLeftX, arrowTopMidY),
                end = Offset(centerX, midY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )

            // 왼쪽 하단 화살표: left → center (아래쪽 중간)
            drawLine(
                color = btColor.copy(alpha = pulseAlpha),
                start = Offset(arrowLeftX, arrowBottomMidY),
                end = Offset(centerX, midY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )

            // ── X 마크 (연결 끊김 표시) - 아이콘 우측 하단 ──
            val xCenterX = centerX + iconScale * 1.2f
            val xCenterY = centerY + iconScale * 0.3f
            val xSize = iconScale * 0.35f
            val xStrokeWidth = strokeWidth * 1.2f
            val xAlpha = pulseAlpha

            // X 왼쪽 위 → 오른쪽 아래
            drawLine(
                color = Color(0xFFFF6B6B).copy(alpha = xAlpha),
                start = Offset(xCenterX - xSize, xCenterY - xSize),
                end = Offset(xCenterX + xSize, xCenterY + xSize),
                strokeWidth = xStrokeWidth,
                cap = StrokeCap.Round
            )
            // X 오른쪽 위 → 왼쪽 아래
            drawLine(
                color = Color(0xFFFF6B6B).copy(alpha = xAlpha),
                start = Offset(xCenterX + xSize, xCenterY - xSize),
                end = Offset(xCenterX - xSize, xCenterY + xSize),
                strokeWidth = xStrokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

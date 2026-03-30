package com.watchaibo.renderer

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

// 하단 이퀄라이저 바 음악 비주얼라이저 - 눈 위에 반투명 오버레이로 렌더링
// MusicModeController로부터 barAmplitudes(16개)를 받아 화면 하단에 세로 막대를 그린다.

private const val TOTAL_BAR_WIDTH_RATIO = 0.85f     // 전체 바 영역 = 화면 폭의 85%
private const val BAR_WIDTH_RATIO = 0.65f            // 각 바 너비 = 간격의 65% (나머지 35%가 바 사이 간격)
private const val MAX_BAR_HEIGHT_RATIO = 0.40f       // 바 최대 높이 = 화면 높이의 40%
private const val BAR_BASE_ALPHA = 0.18f             // 바 기본 투명도 (반투명 오버레이)
private const val GLOW_ALPHA_FACTOR = 0.6f           // 글로우 alpha = 바 alpha * 이 값
private const val GLOW_WIDTH_FACTOR = 1.8f           // 글로우 바 너비 = 바 너비 * 이 값
private const val GLOW_BLUR_RADIUS_DP = 10f          // 글로우 블러 반경 (dp)

/**
 * 하단 이퀄라이저 바 음악 비주얼라이저.
 *
 * 화면 하단 영역에 16개의 세로 막대를 수평으로 균등 배치한다.
 * 각 바는 화면 최하단(screenHeight)에서 위로 뻗어올라가며, 길이는 amplitude에 비례한다.
 * 원형 화면이므로 가장자리 바들은 원형 경계에 의해 자연스럽게 클리핑된다.
 * EyeRenderer.kt와 동일한 BlurMaskFilter + nativeCanvas 패턴으로 네온 글로우를 구현한다.
 *
 * @param barAmplitudes 16개 바의 진폭 배열 (각 값 0f ~ 1f)
 * @param glowColor 바 및 글로우 색상 (현재 감정의 글로우 색상)
 * @param transitionProgress 전체 비주얼라이저 표시 정도 (0=안 보임, 1=완전 표시)
 * @param glowIntensity 글로우 강도 (0~1). 0.5 이하이면 글로우 레이어를 스킵하여 배터리 절약. 기본값 1f.
 * @param modifier Compose Modifier
 */
@Composable
fun MusicVisualizerRenderer(
    barAmplitudes: FloatArray,
    glowColor: Color,
    transitionProgress: Float,
    glowIntensity: Float = 1f,
    modifier: Modifier = Modifier
) {
    // Paint 객체 캐싱 - 매 프레임 재생성 방지 (EyeRenderer와 동일 패턴)
    val glowPaint = remember {
        Paint().also { paint ->
            paint.asFrameworkPaint().apply {
                isAntiAlias = true
            }
        }
    }
    val barPaint = remember {
        Paint().also { paint ->
            paint.asFrameworkPaint().apply {
                isAntiAlias = true
            }
        }
    }

    // BlurMaskFilter 캐싱 - glowBlurRadius가 변하지 않으면 재생성하지 않음
    val cachedBlurRadius = remember { mutableFloatStateOf(-1f) }
    val cachedBlurFilter = remember { mutableStateOf<BlurMaskFilter?>(null) }

    // sqrt 캐싱 - 바의 X좌표 기반 원형 클리핑 결과 (화면 크기 불변 시 재계산 불필요)
    val cachedScreenSize = remember { mutableStateOf(Size.Zero) }
    val cachedMaxY = remember { FloatArray(barAmplitudes.size) }  // 원형 경계 하단 Y
    val cachedMinY = remember { FloatArray(barAmplitudes.size) }  // 원형 경계 상단 Y
    val cachedBarCenterX = remember { FloatArray(barAmplitudes.size) }  // 바 중심 X
    val cachedBarVisible = remember { BooleanArray(barAmplitudes.size) } // 바가 원 안에 있는지

    Canvas(modifier = modifier.fillMaxSize()) {
        // transitionProgress가 0이면 아무것도 그리지 않음
        if (transitionProgress <= 0f) return@Canvas

        // barAmplitudes가 모두 0이면 early return (성능 최적화)
        var hasNonZero = false
        for (amp in barAmplitudes) {
            if (amp > 0f) {
                hasNonZero = true
                break
            }
        }
        if (!hasNonZero) return@Canvas

        val screenWidth = size.width
        val screenHeight = size.height
        val barCount = barAmplitudes.size

        // 바 레이아웃 계산
        val totalBarWidth = screenWidth * TOTAL_BAR_WIDTH_RATIO
        val barSpacing = totalBarWidth / barCount
        val barWidth = barSpacing * BAR_WIDTH_RATIO
        val maxBarHeight = screenHeight * MAX_BAR_HEIGHT_RATIO
        val startX = (screenWidth - totalBarWidth) / 2f  // 중앙 정렬

        val glowBlurRadius = GLOW_BLUR_RADIUS_DP.dp.toPx()
        val baseAlpha = BAR_BASE_ALPHA * transitionProgress

        // 원형 화면 클리핑용 파라미터
        val circleCenterX = screenWidth / 2f
        val circleCenterY = screenHeight / 2f
        val circleRadius = minOf(screenWidth, screenHeight) / 2f

        // sqrt 캐시 갱신: 화면 크기가 변했을 때만 각 바의 원형 클리핑 결과를 재계산
        if (size != cachedScreenSize.value) {
            cachedScreenSize.value = size
            val radiusSquared = circleRadius * circleRadius
            for (i in 0 until barCount) {
                val cx = startX + i * barSpacing + barSpacing / 2f
                cachedBarCenterX[i] = cx
                val dx = cx - circleCenterX
                val distFromCenter = dx * dx
                if (distFromCenter >= radiusSquared) {
                    cachedBarVisible[i] = false
                } else {
                    cachedBarVisible[i] = true
                    val sqrtVal = kotlin.math.sqrt(
                        (radiusSquared - distFromCenter).toDouble()
                    ).toFloat()
                    cachedMaxY[i] = circleCenterY + sqrtVal  // 원형 경계 하단
                    cachedMinY[i] = circleCenterY - sqrtVal  // 원형 경계 상단
                }
            }
        }

        // 글로우 활성 여부 (배터리 50% 이하에서 비활성화하여 성능 절약)
        val glowEnabled = glowIntensity > 0.5f

        // 글로우 Paint 업데이트 (BlurMaskFilter + nativeCanvas 패턴) - 글로우 비활성이면 스킵
        if (glowEnabled) {
            glowPaint.asFrameworkPaint().apply {
                color = glowColor.copy(alpha = baseAlpha * GLOW_ALPHA_FACTOR).toArgb()
                // BlurMaskFilter 캐싱: radius가 변하지 않으면 이전 인스턴스 재사용
                val coercedRadius = glowBlurRadius.coerceAtLeast(1f)
                maskFilter = if (kotlin.math.abs(coercedRadius - cachedBlurRadius.floatValue) > 0.01f) {
                    val newFilter = BlurMaskFilter(coercedRadius, BlurMaskFilter.Blur.NORMAL)
                    cachedBlurRadius.floatValue = coercedRadius
                    cachedBlurFilter.value = newFilter
                    newFilter
                } else {
                    cachedBlurFilter.value
                }
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = barWidth * GLOW_WIDTH_FACTOR
                strokeCap = android.graphics.Paint.Cap.ROUND
            }
        }

        val nativeCanvas = drawContext.canvas.nativeCanvas

        barAmplitudes.forEachIndexed { index, amplitude ->
            if (amplitude <= 0f) return@forEachIndexed

            // 캐싱된 원형 클리핑 결과 사용 (sqrt 재계산 없음)
            if (!cachedBarVisible[index]) return@forEachIndexed

            val barCenterX = cachedBarCenterX[index]
            val barHeight = amplitude * maxBarHeight

            // 바 하단은 원형 경계 내부의 최하단
            val bottomY = minOf(screenHeight, cachedMaxY[index])

            // 바 상단: 하단에서 barHeight만큼 위로 (원형 경계 상단이 한계)
            val topY = (bottomY - barHeight).coerceAtLeast(cachedMinY[index])

            // 바 높이가 0 이하면 그리지 않음
            if (topY >= bottomY) return@forEachIndexed

            // 1) 글로우 레이어 (BlurMaskFilter + nativeCanvas) - 배터리 절약 시 스킵
            if (glowEnabled) {
                nativeCanvas.drawLine(
                    barCenterX, bottomY,
                    barCenterX, topY,
                    glowPaint.asFrameworkPaint()
                )
            }

            // 2) 본체 바
            drawLine(
                color = glowColor.copy(alpha = baseAlpha),
                start = Offset(barCenterX, bottomY),
                end = Offset(barCenterX, topY),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

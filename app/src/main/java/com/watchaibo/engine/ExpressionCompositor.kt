package com.watchaibo.engine

import com.watchaibo.model.EyeExpression

/**
 * 표정 레이어 합성기.
 * 상태를 갖지 않는 순수 함수형 합성기.
 *
 * 합성 순서:
 * 1. REPLACE: 감정 기반 기본 표정 (base)
 * 2. ADDITIVE: 미세 표정 오프셋 (eyeOpenness, eyeHeight) + 음악 열림 펄스 (musicOpennessPulse)
 * 3. MULTIPLY: 깜빡임 마스크 (eyeOpenness * (1 - blinkProgress))
 * 4. MULTIPLY: 크라운 스케일 + 음악 스케일 펄스 (leftEyeScale/rightEyeScale * (eyeScale + musicScalePulse))
 * 5. CLAMP: 모든 값을 유효 범위로 클램핑
 */
object ExpressionCompositor {

    fun composite(
        base: EyeExpression,
        microOpenness: Float = 0f,
        microHeight: Float = 0f,
        blinkProgress: Float = 0f,
        eyeScale: Float = 1f,
        musicScalePulse: Float = 0f,
        musicOpennessPulse: Float = 0f,
    ): EyeExpression {
        // Step 1: REPLACE - start with base expression

        // Step 2: ADDITIVE - micro-expression offsets + music pulse
        val openness = base.eyeOpenness + microOpenness + musicOpennessPulse
        val height = base.eyeHeight + microHeight

        // Step 3: MULTIPLY - blink mask on eyeOpenness
        val blinkedOpenness = openness * (1f - blinkProgress)

        // Step 4: MULTIPLY - crown scale + music scale pulse on eye scales
        val totalScale = eyeScale + musicScalePulse
        val leftScale = base.leftEyeScale * totalScale
        val rightScale = base.rightEyeScale * totalScale

        // Step 5: CLAMP - all values to valid ranges
        return base.copy(
            eyeOpenness = blinkedOpenness.coerceIn(0f, 1f),
            eyeHeight = height.coerceIn(0.05f, 0.5f),
            eyeWidth = base.eyeWidth.coerceIn(0.1f, 0.5f),
            cornerRadius = base.cornerRadius.coerceIn(0f, 0.5f),
            leftEyeScale = leftScale.coerceIn(0.3f, 2.0f),
            rightEyeScale = rightScale.coerceIn(0.3f, 2.0f),
        )
    }
}

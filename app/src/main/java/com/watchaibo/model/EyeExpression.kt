package com.watchaibo.model

/**
 * 로봇 눈의 시각적 파라미터.
 * 모든 값은 화면 크기 대비 비율(0.0~1.0)로 정규화되어 있다.
 * 이를 통해 다양한 해상도에서 일관된 렌더링이 가능하다.
 */
data class EyeExpression(
    /** 눈 너비 (화면 대비 비율) */
    val eyeWidth: Float = 0.25f,
    /** 눈 높이 (화면 대비 비율) */
    val eyeHeight: Float = 0.30f,
    /** 눈 열림 정도 (0=완전 닫힘, 1=완전 열림) */
    val eyeOpenness: Float = 1.0f,
    /** 모서리 둥글기 (0=직각, 0.5=완전 원형) */
    val cornerRadius: Float = 0.35f,
    /** 동공 크기 (눈 크기 대비 비율) */
    val pupilSize: Float = 0.18f,
    /** 동공 X 오프셋 (-1.0~1.0, 시선 방향) */
    val pupilOffsetX: Float = 0f,
    /** 동공 Y 오프셋 (-1.0~1.0, 시선 방향) */
    val pupilOffsetY: Float = 0f,
    /** 왼쪽 눈 스케일 (비대칭 표현용) */
    val leftEyeScale: Float = 1.0f,
    /** 오른쪽 눈 스케일 (비대칭 표현용) */
    val rightEyeScale: Float = 1.0f,
    /** 두 눈 사이 간격 (화면 대비 비율) - 중심에서 좌/우 오프셋 */
    val eyeSpacing: Float = 0.18f,
    /** 수직 위치 오프셋 (-0.5~0.5) */
    val verticalOffset: Float = 0f
) {
    companion object {
        val NEUTRAL = EyeExpression()

        val HAPPY = EyeExpression(
            eyeHeight = 0.20f,
            cornerRadius = 0.5f,
            eyeOpenness = 0.7f
        )

        val ANGRY = EyeExpression(
            eyeHeight = 0.18f,
            cornerRadius = 0.1f,
            eyeWidth = 0.28f,
            verticalOffset = -0.02f
        )

        val SAD = EyeExpression(
            eyeHeight = 0.35f,
            eyeWidth = 0.22f,
            cornerRadius = 0.2f,
            eyeOpenness = 0.6f
        )

        val SURPRISED = EyeExpression(
            eyeWidth = 0.30f,
            eyeHeight = 0.36f,
            cornerRadius = 0.45f,
            pupilSize = 0.12f
        )

        val SLEEPY = EyeExpression(
            eyeHeight = 0.12f,
            eyeOpenness = 0.3f,
            cornerRadius = 0.4f
        )

        val LOVE = EyeExpression(
            eyeWidth = 0.28f,
            eyeHeight = 0.28f,
            cornerRadius = 0.5f
        )

        val DIZZY = EyeExpression(
            eyeWidth = 0.25f,
            eyeHeight = 0.25f,
            cornerRadius = 0.5f
        )

        val DEAD = EyeExpression(
            eyeWidth = 0.22f,
            eyeHeight = 0.22f,
            eyeOpenness = 0.0f
        )

        val STAR = EyeExpression(
            eyeWidth = 0.28f,
            eyeHeight = 0.28f,
            cornerRadius = 0.5f
        )

        /** Emotion enum에서 대응하는 EyeExpression 프리셋을 반환 */
        fun fromEmotion(emotion: Emotion): EyeExpression = when (emotion) {
            Emotion.NEUTRAL -> NEUTRAL
            Emotion.HAPPY -> HAPPY
            Emotion.ANGRY -> ANGRY
            Emotion.SAD -> SAD
            Emotion.SURPRISED -> SURPRISED
            Emotion.SLEEPY -> SLEEPY
            Emotion.LOVE -> LOVE
            Emotion.DIZZY -> DIZZY
            Emotion.DEAD -> DEAD
            Emotion.STAR -> STAR
            Emotion.CURIOUS -> NEUTRAL.copy(eyeWidth = 0.27f, eyeHeight = 0.33f, pupilSize = 0.14f)
        }
    }
}

/** 두 EyeExpression 사이를 smoothStep으로 보간 */
fun lerpExpression(from: EyeExpression, to: EyeExpression, t: Float): EyeExpression {
    val s = smoothStep(t.coerceIn(0f, 1f))
    return EyeExpression(
        eyeWidth = lerp(from.eyeWidth, to.eyeWidth, s),
        eyeHeight = lerp(from.eyeHeight, to.eyeHeight, s),
        eyeOpenness = lerp(from.eyeOpenness, to.eyeOpenness, s),
        cornerRadius = lerp(from.cornerRadius, to.cornerRadius, s),
        pupilSize = lerp(from.pupilSize, to.pupilSize, s),
        pupilOffsetX = lerp(from.pupilOffsetX, to.pupilOffsetX, s),
        pupilOffsetY = lerp(from.pupilOffsetY, to.pupilOffsetY, s),
        leftEyeScale = lerp(from.leftEyeScale, to.leftEyeScale, s),
        rightEyeScale = lerp(from.rightEyeScale, to.rightEyeScale, s),
        eyeSpacing = lerp(from.eyeSpacing, to.eyeSpacing, s),
        verticalOffset = lerp(from.verticalOffset, to.verticalOffset, s)
    )
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)

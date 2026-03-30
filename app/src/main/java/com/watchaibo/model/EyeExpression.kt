package com.watchaibo.model

/**
 * 로봇 눈의 시각적 파라미터 (Cozmo/Vector 스타일).
 * 동공 없이 눈의 크기, 높이, 간격, 각도, 위치만으로 감정을 표현한다.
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

        /** 행복: 눈이 아래쪽 아치형 (높이 감소 + cornerRadius 증가 + 약간 위로) */
        val HAPPY = EyeExpression(
            eyeHeight = 0.18f,
            cornerRadius = 0.5f,
            eyeOpenness = 0.65f,
            verticalOffset = -0.01f
        )

        /** 화남: 위쪽이 좁아지는 사다리꼴 느낌 (cornerRadius 작게 + 약간 아래로) */
        val ANGRY = EyeExpression(
            eyeHeight = 0.16f,
            cornerRadius = 0.08f,
            eyeWidth = 0.28f,
            verticalOffset = 0.02f
        )

        /** 슬픔: 약간 작고 아래로 처진 느낌 */
        val SAD = EyeExpression(
            eyeHeight = 0.28f,
            eyeWidth = 0.20f,
            cornerRadius = 0.25f,
            eyeOpenness = 0.55f,
            verticalOffset = 0.03f
        )

        /** 놀람: 크고 둥글게 (크기 증가 + cornerRadius 증가) */
        val SURPRISED = EyeExpression(
            eyeWidth = 0.32f,
            eyeHeight = 0.38f,
            cornerRadius = 0.48f
        )

        /** 졸림: 매우 납작하게 (높이 크게 감소) */
        val SLEEPY = EyeExpression(
            eyeHeight = 0.08f,
            eyeOpenness = 0.25f,
            cornerRadius = 0.45f,
            verticalOffset = 0.02f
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

        /** 그루브: 크게 뜬 눈 (음악을 즐기는 느낌) */
        val GROOVE = EyeExpression(
            eyeWidth = 0.25f,
            eyeHeight = 0.33f,
            eyeOpenness = 0.85f,
            cornerRadius = 0.40f,
            leftEyeScale = 1.0f,
            rightEyeScale = 1.0f,
            eyeSpacing = 0.18f,
            verticalOffset = 0.0f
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
            Emotion.GROOVE -> GROOVE
            /** 호기심: 한쪽 눈이 약간 더 큰 비대칭 */
            Emotion.CURIOUS -> NEUTRAL.copy(
                eyeWidth = 0.27f,
                eyeHeight = 0.33f,
                leftEyeScale = 1.1f,
                rightEyeScale = 0.9f
            )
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
        leftEyeScale = lerp(from.leftEyeScale, to.leftEyeScale, s),
        rightEyeScale = lerp(from.rightEyeScale, to.rightEyeScale, s),
        eyeSpacing = lerp(from.eyeSpacing, to.eyeSpacing, s),
        verticalOffset = lerp(from.verticalOffset, to.verticalOffset, s)
    )
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)

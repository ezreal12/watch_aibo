package com.watchaibo.model

import androidx.compose.ui.graphics.Color

/**
 * 로봇 눈의 감정 상태.
 * 각 감정은 고유한 네온 글로우 색상과 표시 이름을 가진다.
 */
enum class Emotion(
    val glowColor: Color,
    val displayName: String,
    val autoRevertMs: Long = 3000L,
    /** 이 감정으로 전환할 때의 전환 속도 (ms) */
    val transitionInMs: Long = 400L,
    /** 이 감정에서 나갈 때의 전환 속도 (ms) */
    val transitionOutMs: Long = 400L
) {
    NEUTRAL(
        glowColor = Color(0xFF7EE8FA),  // 소프트 스카이블루 - 편안하고 부드러운 기본
        displayName = "기본",
        autoRevertMs = 0L
    ),
    HAPPY(
        glowColor = Color(0xFF98FB98),  // 파스텔 그린 - 따뜻하고 밝은 기쁨
        displayName = "기쁨",
        autoRevertMs = 4000L,
        transitionInMs = 300L,
        transitionOutMs = 600L
    ),
    ANGRY(
        glowColor = Color(0xFFFF6B6B),  // 소프트 코랄 레드 - 부드러운 화남
        displayName = "화남",
        autoRevertMs = 5000L,
        transitionInMs = 200L,
        transitionOutMs = 500L
    ),
    SAD(
        glowColor = Color(0xFF82B1FF),  // 파스텔 블루 - 차분한 슬픔
        displayName = "슬픔",
        autoRevertMs = 6000L,
        transitionInMs = 500L,
        transitionOutMs = 700L
    ),
    SURPRISED(
        glowColor = Color(0xFFFFF176),  // 소프트 레몬 옐로우 - 밝은 놀람
        displayName = "놀람",
        autoRevertMs = 2000L,
        transitionInMs = 150L,
        transitionOutMs = 250L
    ),
    SLEEPY(
        glowColor = Color(0xFFFFCC80),  // 따뜻한 피치 오렌지 - 나른한 졸림
        displayName = "졸림",
        autoRevertMs = 0L,
        transitionInMs = 600L,
        transitionOutMs = 800L
    ),
    CURIOUS(
        glowColor = Color(0xFFA0E7E5),  // 민트 - 호기심 어린 산뜻함
        displayName = "호기심",
        autoRevertMs = 3000L,
        transitionInMs = 300L,
        transitionOutMs = 400L
    ),
    LOVE(
        glowColor = Color(0xFFFFABCB),  // 베이비 핑크 - 사랑스러운 따뜻함
        displayName = "사랑",
        autoRevertMs = 3500L,
        transitionInMs = 350L,
        transitionOutMs = 500L
    ),
    DIZZY(
        glowColor = Color(0xFFD1A3FF),  // 파스텔 라벤더 - 어지러운 몽환
        displayName = "어지러움",
        autoRevertMs = 4000L,
        transitionInMs = 200L,
        transitionOutMs = 400L
    ),
    DEAD(
        glowColor = Color(0xFF8B4545),  // 어둡고 탁한 레드 - 위험 신호
        displayName = "죽음",
        autoRevertMs = 0L,
        transitionInMs = 800L,
        transitionOutMs = 1000L
    ),
    STAR(
        glowColor = Color(0xFFFFE082),  // 소프트 골드 - 반짝이는 특별함
        displayName = "별",
        autoRevertMs = 3000L,
        transitionInMs = 250L,
        transitionOutMs = 350L
    ),
    GROOVE(
        glowColor = Color(0xFF00FFFF),  // 시안 - 리드미컬한 그루브
        displayName = "그루브",
        autoRevertMs = 0L,
        transitionInMs = 800L,
        transitionOutMs = 600L
    );

    /** 이 감정이 자동으로 NEUTRAL로 복귀하는지 여부 */
    val shouldAutoRevert: Boolean get() = autoRevertMs > 0L
}

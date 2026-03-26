package com.watchaibo.model

/**
 * 로봇 눈의 전체 상태를 나타내는 데이터 클래스.
 * EyeRenderer는 이 상태만을 입력으로 받아 화면에 그린다.
 * 모든 컨트롤러(Blink, Gaze, Emotion, Behavior)가 이 상태를 업데이트한다.
 */
data class EyeState(
    /** 현재 눈 형태 파라미터 (감정 기반) */
    val expression: EyeExpression = EyeExpression.NEUTRAL,
    /** 현재 감정 */
    val emotion: Emotion = Emotion.NEUTRAL,
    /** 시선 X 위치 (-1.0=왼쪽, 0=중앙, 1.0=오른쪽) */
    val gazeX: Float = 0f,
    /** 시선 Y 위치 (-1.0=위, 0=중앙, 1.0=아래) */
    val gazeY: Float = 0f,
    /** 깜빡임 진행도 (0=열림, 1=닫힘) */
    val blinkProgress: Float = 0f,
    /** 글로우 강도 (0=꺼짐, 1=최대) */
    val glowIntensity: Float = 1.0f,
    /** 글로우 색상 (감정별로 변화) */
    val glowColor: androidx.compose.ui.graphics.Color = Emotion.NEUTRAL.glowColor,
    /** 특수 이펙트 */
    val specialEffect: SpecialEffect = SpecialEffect.NONE,
    /** 사용자 인터랙션 중인지 여부 */
    val isInteracting: Boolean = false,
    /** 눈 전체 바운스 오프셋 Y (걸음 감지 시 사용) */
    val bounceOffsetY: Float = 0f,
    /** 어지러움 회전 각도 (DIZZY 이펙트용) */
    val dizzyRotation: Float = 0f
)

/**
 * 특수 시각 이펙트.
 * 일반 감정 표현 위에 추가적인 시각 효과를 렌더링한다.
 */
enum class SpecialEffect {
    /** 없음 */
    NONE,
    /** 하트 모양 눈 (더블탭) */
    HEART_EYES,
    /** 별 모양 눈 (특수 이벤트) */
    STAR_EYES,
    /** X_X 죽은 눈 (배터리 낮음) */
    DEAD_EYES,
    /** 눈 빙글빙글 (연속 빠른 탭) */
    DIZZY_SPIN,
    /** 통통 튀기 (걸음 감지) */
    BOUNCE
}

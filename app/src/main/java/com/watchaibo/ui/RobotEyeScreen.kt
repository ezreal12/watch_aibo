package com.watchaibo.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.watchaibo.behavior.BehaviorController
import com.watchaibo.engine.BlinkController
import com.watchaibo.engine.EmotionEngine
import com.watchaibo.engine.GazeController
import com.watchaibo.engine.IdleLifeController
import com.watchaibo.input.SensorEventListener
import com.watchaibo.input.SensorHandler
import com.watchaibo.input.TouchEventListener
import com.watchaibo.input.TouchHandler
import com.watchaibo.input.watchAiboCrownInput
import com.watchaibo.input.watchAiboTouchInput
import com.watchaibo.model.Emotion
import com.watchaibo.model.EyeState
import com.watchaibo.model.SpecialEffect
import com.watchaibo.power.AnimationLevel
import com.watchaibo.power.FrameRateController
import com.watchaibo.power.PowerProfileManager
import com.watchaibo.renderer.AmbientEyeRenderer
import com.watchaibo.renderer.EyeRenderer
import com.watchaibo.util.WatchAiboLogger
import kotlinx.coroutines.delay
import kotlin.random.Random

// ──────────────────────────────────────────────────────────
// RobotEyeScreen - 모든 컴포넌트를 통합하는 메인 Composable
// ──────────────────────────────────────────────────────────

private const val TAG = "RobotEyeScreen"

/** 크라운 회전 시 눈 크기 스케일 변화 감도 */
private const val CROWN_SCALE_SENSITIVITY = 0.002f

/** 눈 크기 스케일 최소값 */
private const val MIN_EYE_SCALE = 0.5f

/** 눈 크기 스케일 최대값 */
private const val MAX_EYE_SCALE = 1.5f

/** 걸음 감지 바운스 애니메이션 높이 (정규화 값) */
private const val BOUNCE_HEIGHT = -15f

/** 걸음 감지 바운스 애니메이션 지속시간 (ms) */
private const val BOUNCE_DURATION_MS = 300

/** 걸음 감지 후 걷기 상태 유지 시간 (ms) */
private const val WALKING_TIMEOUT_MS = 3000L

/** 탭 후 놀람 → 기쁨 전환 지연 (ms) */
private const val SURPRISED_TO_HAPPY_DELAY_MS = 800L

/** 어지러움 회전 속도 (도/프레임) */
private const val DIZZY_ROTATION_SPEED = 8f

/** 어지러움 효과 최대 지속시간 (ms) */
private const val DIZZY_EFFECT_DURATION_MS = 4000L

/**
 * Watch Aibo 메인 화면 Composable.
 *
 * 모든 개별 컴포넌트(BlinkController, GazeController, EmotionEngine,
 * BehaviorController, TouchHandler, SensorHandler)를 통합하여
 * 매 프레임마다 EyeState를 합성하고 EyeRenderer에 전달한다.
 *
 * @param isAmbient Ambient 모드 여부 (WearOS Always-on Display)
 * @param isLowBitAmbient 저비트 Ambient 모드 여부
 * @param burnInProtectionRequired 번인 보호 필요 여부
 */
@Composable
fun RobotEyeScreen(
    isAmbient: Boolean = false,
    isLowBitAmbient: Boolean = false,
    burnInProtectionRequired: Boolean = false
) {
    val context = LocalContext.current

    // ── 1. 컨트롤러 초기화 ──

    val blinkController = remember { BlinkController() }
    val gazeController = remember {
        GazeController().apply {
            setIdleMode(enabled = true)
        }
    }
    val emotionEngine = remember { EmotionEngine() }
    val behaviorController = remember { BehaviorController() }

    // ── 1b. 전력 관리 컨트롤러 ──
    val powerProfileManager = remember { PowerProfileManager() }
    val frameRateController = remember { FrameRateController() }

    // ── 1c. Idle Life 컨트롤러 ──
    val idleLifeController = remember { IdleLifeController() }

    // ── 2. 합성 상태 ──

    var eyeState by remember { mutableStateOf(EyeState()) }
    var eyeScale by remember { mutableFloatStateOf(1.0f) }

    // 바운스 애니메이션 (걸음 감지용)
    val bounceAnimatable = remember { Animatable(0f) }

    // 어지러움 상태 관리
    var dizzyRotation by remember { mutableFloatStateOf(0f) }
    var isDizzyActive by remember { mutableStateOf(false) }
    var dizzyStartTimeMs by remember { mutableStateOf(0L) }

    // 걸음 감지 후 걷기 상태 유지 타이머
    var lastStepTimeMs by remember { mutableStateOf(0L) }

    // 특수 이펙트 관리
    var currentSpecialEffect by remember { mutableStateOf(SpecialEffect.NONE) }

    // 번인 보호 오프셋 (Ambient 모드)
    var burnInOffset by remember { mutableStateOf(Offset.Zero) }

    // 배터리 레벨/충전 상태를 상태 변수로 관리
    var batteryLevel by remember { mutableStateOf(100) }
    var isDeviceCharging by remember { mutableStateOf(false) }

    // ── 3. 터치 이벤트 리스너 ──

    val touchListener = remember {
        object : TouchEventListener {
            override fun onTap(x: Float, y: Float) {
                WatchAiboLogger.d(TAG, "터치 탭: ($x, $y)")
                // 시선을 탭 위치로 이동
                gazeController.lookAt(x, y)
                // 놀람 감정 설정
                emotionEngine.setEmotion(
                    emotion = Emotion.SURPRISED,
                    trigger = "화면 탭 (${"%.2f".format(x)}, ${"%.2f".format(y)})"
                )
                // 깜빡임 트리거
                blinkController.triggerBlink()
            }

            override fun onDoubleTap() {
                WatchAiboLogger.d(TAG, "더블 탭 → 하트 눈")
                emotionEngine.setEmotion(
                    emotion = Emotion.LOVE,
                    trigger = "더블 탭"
                )
                currentSpecialEffect = SpecialEffect.HEART_EYES
            }

            override fun onLongPress() {
                WatchAiboLogger.d(TAG, "롱프레스 → 졸림")
                emotionEngine.setEmotion(
                    emotion = Emotion.SLEEPY,
                    trigger = "롱프레스"
                )
                currentSpecialEffect = SpecialEffect.NONE
            }

            override fun onPetting() {
                WatchAiboLogger.d(TAG, "쓰다듬기 → 기쁨")
                emotionEngine.setEmotion(
                    emotion = Emotion.HAPPY,
                    trigger = "쓰다듬기"
                )
                currentSpecialEffect = SpecialEffect.NONE
            }

            override fun onRapidTaps(count: Int) {
                WatchAiboLogger.d(TAG, "연속 빠른 탭 ($count 회) → 어지러움")
                emotionEngine.setEmotion(
                    emotion = Emotion.DIZZY,
                    trigger = "연속 빠른 탭 (${count}회)"
                )
                currentSpecialEffect = SpecialEffect.DIZZY_SPIN
                isDizzyActive = true
                dizzyStartTimeMs = SystemClock.uptimeMillis()
                dizzyRotation = 0f
            }
        }
    }

    // ── 4. 센서 이벤트 리스너 ──

    val sensorListener = remember {
        object : SensorEventListener {
            override fun onTiltChanged(tiltX: Float, tiltY: Float) {
                // 가속도계 기울기로 시선 이동
                gazeController.lookAt(tiltX, tiltY)
            }

            override fun onStepDetected() {
                WatchAiboLogger.d(TAG, "걸음 감지 → 바운스")
                lastStepTimeMs = SystemClock.uptimeMillis()
                behaviorController.onWalking(true)
            }

            override fun onWristRaise() {
                WatchAiboLogger.d(TAG, "손목 올림")
                behaviorController.onWristRaise()
                // 깜빡임 트리거 (인사)
                blinkController.triggerDoubleBlink()
            }

            override fun onBatteryLevelChanged(level: Int) {
                WatchAiboLogger.d(TAG, "배터리 레벨: $level%")
                batteryLevel = level
            }

            override fun onChargingStateChanged(isCharging: Boolean) {
                WatchAiboLogger.d(TAG, "충전 상태: ${if (isCharging) "충전 중" else "방전 중"}")
                isDeviceCharging = isCharging
            }
        }
    }

    // ── 5. 핸들러 인스턴스 ──

    val touchHandler = remember { TouchHandler(touchListener) }
    val sensorHandler = remember { SensorHandler(context, sensorListener) }

    // ── 6. 라이프사이클: 센서 시작/정지 ──

    DisposableEffect(sensorHandler) {
        WatchAiboLogger.i(TAG, "센서 핸들러 시작 (DisposableEffect)")
        sensorHandler.start()

        onDispose {
            WatchAiboLogger.i(TAG, "센서 핸들러 정지 (onDispose)")
            sensorHandler.stop()
        }
    }

    // ── Ambient 모드 전환 처리 ──
    LaunchedEffect(isAmbient) {
        frameRateController.setAmbient(isAmbient)
        if (isAmbient) {
            WatchAiboLogger.i(TAG, "Ambient 모드 진입 → 저전력 렌더링")
            // 번인 보호 오프셋 초기화
            if (burnInProtectionRequired) {
                burnInOffset = Offset(
                    Random.nextFloat() * 20f - 10f,
                    Random.nextFloat() * 20f - 10f
                )
            }
        } else {
            WatchAiboLogger.i(TAG, "Interactive 모드 복귀 → 풀 렌더링")
            burnInOffset = Offset.Zero
        }
    }

    // ── 7. 탭 후 놀람 → 기쁨 전환 효과 ──

    LaunchedEffect(emotionEngine.currentEmotion) {
        if (emotionEngine.currentEmotion == Emotion.SURPRISED) {
            delay(SURPRISED_TO_HAPPY_DELAY_MS)
            // 아직 SURPRISED 상태이면 HAPPY로 전환
            if (emotionEngine.currentEmotion == Emotion.SURPRISED) {
                emotionEngine.setEmotion(
                    emotion = Emotion.HAPPY,
                    trigger = "놀람 → 기쁨 자동 전환",
                    priority = EmotionEngine.EmotionPriority.BEHAVIOR
                )
            }
        }
    }

    // ── 8. 바운스 애니메이션 (걸음 감지) ──

    LaunchedEffect(lastStepTimeMs) {
        if (lastStepTimeMs > 0L) {
            // 위로 튀었다가 내려오는 애니메이션
            bounceAnimatable.animateTo(
                targetValue = BOUNCE_HEIGHT,
                animationSpec = tween(durationMillis = BOUNCE_DURATION_MS / 2)
            )
            bounceAnimatable.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = BOUNCE_DURATION_MS / 2)
            )
        }
    }

    // ── 9. 메인 프레임 루프 ──

    LaunchedEffect(Unit) {
        WatchAiboLogger.i(TAG, "프레임 루프 시작")
        var previousFrameTimeMs = 0L

        while (true) {
            withFrameMillis { frameTimeMs ->
                val deltaTimeMs = if (previousFrameTimeMs == 0L) 16L
                    else (frameTimeMs - previousFrameTimeMs).coerceIn(1L, 100L)
                previousFrameTimeMs = frameTimeMs
                val currentTimeMs = SystemClock.uptimeMillis()

                // ── 배터리 프로필 업데이트 ──
                val profileChanged = powerProfileManager.updateBattery(batteryLevel, isDeviceCharging)
                if (profileChanged) {
                    frameRateController.updateFromProfile(powerProfileManager.currentProfile)
                    sensorHandler.applySensorPolicy(powerProfileManager.currentProfile.sensorPolicy)
                }
                val profile = powerProfileManager.currentProfile

                // ── 애니메이션 레벨 체크 ──
                val animLevel = profile.animationLevel

                // DEAD 모드 강제 적용
                if (animLevel == AnimationLevel.DEAD) {
                    emotionEngine.setEmotion(
                        emotion = Emotion.DEAD,
                        trigger = "배터리 EMERGENCY",
                        priority = EmotionEngine.EmotionPriority.BEHAVIOR
                    )
                    currentSpecialEffect = SpecialEffect.DEAD_EYES
                }

                // 1) 깜빡임 (STATIC/DEAD에서는 스킵)
                val blinkProgress = if (animLevel == AnimationLevel.STATIC || animLevel == AnimationLevel.DEAD) {
                    0f
                } else {
                    blinkController.update(currentTimeMs)
                }

                // 2) 시선 (MINIMAL/STATIC/DEAD에서는 스킵)
                if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                    gazeController.update(deltaTimeMs)
                }

                // 3) 감정 엔진
                val emotionState = emotionEngine.update(currentTimeMs)

                // 4) 행동 컨트롤러
                behaviorController.update(currentTimeMs)

                // 5) 행동 파라미터 반영
                val params = behaviorController.currentParams
                blinkController.setBlinkSpeed(params.blinkSpeed)
                gazeController.setSpeed(params.gazeSpeed)

                // 6) 걷기 타임아웃
                if (lastStepTimeMs > 0L && (currentTimeMs - lastStepTimeMs) > WALKING_TIMEOUT_MS) {
                    behaviorController.onWalking(false)
                }

                // 7) BehaviorController 오버라이드
                behaviorController.overrideEmotion?.let { overrideEmotion ->
                    if (overrideEmotion != emotionEngine.currentEmotion) {
                        emotionEngine.setEmotion(
                            emotion = overrideEmotion,
                            trigger = "BehaviorController 오버라이드",
                            priority = EmotionEngine.EmotionPriority.BEHAVIOR
                        )
                    }
                }

                // 8) 특수 행동 (FULL/REDUCED에서만)
                if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                    handleSpecialBehaviors(behaviorController, blinkController, emotionEngine, gazeController)
                }

                // 8.5) Idle Life 업데이트
                if (animLevel != AnimationLevel.STATIC && animLevel != AnimationLevel.DEAD) {
                    val isInEmotion = emotionEngine.currentEmotion != Emotion.NEUTRAL
                    idleLifeController.isEnabled = true
                    idleLifeController.update(
                        currentTimeMs = currentTimeMs,
                        isCurrentlyInEmotion = isInEmotion,
                        baseEmotion = params.baseEmotion
                    )

                    // MINIMAL에서는 미세 표정만, FULL/REDUCED에서는 스파크+성격 감정도
                    if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                        // 감정 스파크 소비
                        idleLifeController.consumeSparkEmotion()?.let { sparkEmotion ->
                            emotionEngine.setEmotion(
                                emotion = sparkEmotion,
                                trigger = "Idle 감정 스파크",
                                priority = EmotionEngine.EmotionPriority.BEHAVIOR
                            )
                        }

                        // 성격 감정 소비
                        idleLifeController.consumePersonalityEmotion()?.let { personalityEmotion ->
                            emotionEngine.setEmotion(
                                emotion = personalityEmotion,
                                trigger = "성격 기본 감정 (${behaviorController.currentMode.displayName})",
                                priority = EmotionEngine.EmotionPriority.BEHAVIOR
                            )
                        }
                    }
                } else {
                    idleLifeController.isEnabled = false
                }

                // 9) 어지러움 (FULL에서만)
                if (isDizzyActive && animLevel == AnimationLevel.FULL) {
                    dizzyRotation += DIZZY_ROTATION_SPEED
                    if (dizzyRotation >= 360f) dizzyRotation -= 360f
                    if ((currentTimeMs - dizzyStartTimeMs) > DIZZY_EFFECT_DURATION_MS) {
                        isDizzyActive = false
                        dizzyRotation = 0f
                        if (currentSpecialEffect == SpecialEffect.DIZZY_SPIN) {
                            currentSpecialEffect = SpecialEffect.NONE
                        }
                    }
                } else if (isDizzyActive && animLevel != AnimationLevel.FULL) {
                    // 배터리 부족 시 어지러움 즉시 해제
                    isDizzyActive = false
                    dizzyRotation = 0f
                    currentSpecialEffect = SpecialEffect.NONE
                }

                // 10) 이펙트 자동 해제
                val activeEmotion = emotionEngine.currentEmotion
                if (currentSpecialEffect == SpecialEffect.HEART_EYES && activeEmotion != Emotion.LOVE) {
                    currentSpecialEffect = SpecialEffect.NONE
                }
                if (currentSpecialEffect == SpecialEffect.DEAD_EYES && activeEmotion != Emotion.DEAD) {
                    currentSpecialEffect = SpecialEffect.NONE
                }

                // ── 애니메이션 상태 판별 ──
                val isCurrentlyAnimating = blinkProgress > 0f ||
                    !gazeController.hasArrived() ||
                    isDizzyActive ||
                    bounceAnimatable.isRunning
                frameRateController.setAnimating(isCurrentlyAnimating, currentTimeMs)

                // ── EyeState 합성 (glowIntensity를 프로필에서, 미세 표정 보정 포함) ──
                val microOpenness = idleLifeController.microOpennessOffset
                val microHeight = idleLifeController.microHeightOffset
                eyeState = EyeState(
                    expression = emotionState.expression.copy(
                        leftEyeScale = emotionState.expression.leftEyeScale * eyeScale,
                        rightEyeScale = emotionState.expression.rightEyeScale * eyeScale,
                        eyeOpenness = (emotionState.expression.eyeOpenness + microOpenness).coerceIn(0f, 1f),
                        eyeHeight = (emotionState.expression.eyeHeight + microHeight).coerceIn(0.05f, 0.5f)
                    ),
                    emotion = activeEmotion,
                    gazeX = gazeController.currentX,
                    gazeY = gazeController.currentY,
                    blinkProgress = blinkProgress,
                    glowIntensity = profile.glowIntensity,
                    glowColor = emotionState.glowColor,
                    specialEffect = currentSpecialEffect,
                    isInteracting = false,
                    bounceOffsetY = if (animLevel == AnimationLevel.FULL) bounceAnimatable.value else 0f,
                    dizzyRotation = dizzyRotation
                )
            }

            // ── 프레임 레이트 제어 ──
            val delayMs = frameRateController.getDelayMs()
            if (delayMs > 0L) {
                delay(delayMs)
            }
        }
    }

    // ── 10. UI 렌더링 ──

    // 크라운 입력을 받기 위해 포커스 필요
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .watchAiboCrownInput { scrollPixels ->
                val newScale = eyeScale + scrollPixels * CROWN_SCALE_SENSITIVITY
                eyeScale = newScale.coerceIn(MIN_EYE_SCALE, MAX_EYE_SCALE)
                WatchAiboLogger.d(TAG, "크라운 스케일 변경: ${"%.2f".format(eyeScale)}")
            }
            .focusable()
            .watchAiboTouchInput(touchHandler)
    ) {
        if (isAmbient) {
            // Ambient 모드: 저전력 윤곽선 렌더러
            AmbientEyeRenderer(
                eyeState = eyeState,
                burnInOffset = burnInOffset,
                isLowBitAmbient = isLowBitAmbient
            )
        } else {
            // Interactive 모드: 풀 네온 글로우 렌더러
            EyeRenderer(eyeState = eyeState)
        }
    }
}

// ──────────────────────────────────────────────────────────
// 내부 유틸리티 함수
// ──────────────────────────────────────────────────────────

/**
 * BehaviorController의 특수 행동(윙크, 하품, 꾸벅꾸벅)을 체크하고
 * 해당되는 애니메이션을 트리거한다.
 */
private fun handleSpecialBehaviors(
    behaviorController: BehaviorController,
    blinkController: BlinkController,
    emotionEngine: EmotionEngine,
    gazeController: GazeController
) {
    // 윙크 (PRANKSTER 모드)
    if (behaviorController.shouldWink()) {
        WatchAiboLogger.anim(TAG, "특수 행동: 윙크")
        blinkController.triggerBlink()
    }

    // 하품 (SLEEPY 모드)
    if (behaviorController.shouldYawn()) {
        WatchAiboLogger.anim(TAG, "특수 행동: 하품")
        emotionEngine.setEmotion(
            emotion = Emotion.SLEEPY,
            trigger = "하품 (SLEEPY 모드)",
            priority = EmotionEngine.EmotionPriority.BEHAVIOR
        )
        blinkController.triggerDoubleBlink()
    }

    // 꾸벅꾸벅 (SLEEPY 모드)
    if (behaviorController.shouldNodOff()) {
        WatchAiboLogger.anim(TAG, "특수 행동: 꾸벅꾸벅")
        gazeController.lookAt(0f, 0.5f) // 시선 아래로
        blinkController.triggerBlink()
    }
}

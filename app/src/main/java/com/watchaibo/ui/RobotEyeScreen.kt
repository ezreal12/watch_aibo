package com.watchaibo.ui

import android.content.Context
import android.media.AudioManager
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
import androidx.compose.runtime.mutableLongStateOf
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
import com.watchaibo.engine.ExpressionCompositor
import com.watchaibo.engine.GazeCompositor
import com.watchaibo.engine.IdleLifeController
import com.watchaibo.engine.MusicModeController
import com.watchaibo.service.MusicNotificationListener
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
import com.watchaibo.renderer.EyeBounds
import com.watchaibo.renderer.EyeRenderer
import com.watchaibo.renderer.MusicVisualizerRenderer
import com.watchaibo.util.WatchAiboLogger
import kotlinx.coroutines.delay
import kotlin.random.Random

// RobotEyeScreen - 모든 컴포넌트를 통합하는 메인 Composable

private const val TAG = "RobotEyeScreen"
private const val CROWN_SCALE_SENSITIVITY = 0.002f
private const val MIN_EYE_SCALE = 0.5f
private const val MAX_EYE_SCALE = 1.5f
private const val BOUNCE_HEIGHT = -15f
private const val BOUNCE_DURATION_MS = 300
private const val WALKING_TIMEOUT_MS = 3000L
private const val SURPRISED_TO_HAPPY_DELAY_MS = 800L
private const val DIZZY_ROTATION_SPEED = 8f
private const val DIZZY_EFFECT_DURATION_MS = 4000L
private const val SLEEP_FRAME_DELAY_MS = 500L
private const val DRAG_TIMEOUT_MS = 150L
private const val PSEUDO_AMBIENT_DELAY_MS = 300_000L  // 5분 무상호작용 시 진입

@Composable
fun RobotEyeScreen(
    isAmbient: Boolean = false,
    isLowBitAmbient: Boolean = false,
    burnInProtectionRequired: Boolean = false
) {
    val context = LocalContext.current

    // ── 1. 컨트롤러 초기화 ──
    val blinkController = remember { BlinkController() }
    val gazeCompositor = remember { GazeCompositor() }
    val emotionEngine = remember { EmotionEngine() }
    val behaviorController = remember { BehaviorController() }
    val powerProfileManager = remember { PowerProfileManager() }
    val frameRateController = remember { FrameRateController() }
    val idleLifeController = remember { IdleLifeController() }
    val musicModeController = remember { MusicModeController() }

    // ── 2. 합성 상태 ──
    var eyeState by remember { mutableStateOf(EyeState()) }
    var eyeScale by remember { mutableFloatStateOf(1.0f) }
    val bounceAnimatable = remember { Animatable(0f) }
    var dizzyRotation by remember { mutableFloatStateOf(0f) }
    var isDizzyActive by remember { mutableStateOf(false) }
    var dizzyStartTimeMs by remember { mutableStateOf(0L) }
    var lastStepTimeMs by remember { mutableStateOf(0L) }
    var currentSpecialEffect by remember { mutableStateOf(SpecialEffect.NONE) }
    var burnInOffset by remember { mutableStateOf(Offset.Zero) }
    var batteryLevel by remember { mutableStateOf(100) }
    var isDeviceCharging by remember { mutableStateOf(false) }
    var isDeviceWearing by remember { mutableStateOf(true) }
    var lastEyeBounds by remember { mutableStateOf(EyeBounds()) }

    var isScreenSleeping by remember { mutableStateOf(false) }       // OLED 블랙스크린 절전
    var tapSurprisedTimeMs by remember { mutableStateOf(0L) }       // 탭 SURPRISED→HAPPY 타이머
    var lastDragTimeMs by remember { mutableStateOf(0L) }           // 드래그 종료 감지용
    var lastInteractionTimeMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) } // Pseudo-Ambient 타이머
    var isPseudoAmbient by remember { mutableStateOf(false) }       // Pseudo-Ambient 활성 여부

    // ── 3. 터치 이벤트 리스너 ──
    val touchListener = remember {
        object : TouchEventListener {
            override fun onTap(x: Float, y: Float) {
                WatchAiboLogger.d(TAG, "터치 탭: ($x, $y)")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                gazeCompositor.tapTarget.setTarget(x, y)
                gazeCompositor.tapTarget.weight = 1f
                emotionEngine.setEmotion(
                    emotion = Emotion.SURPRISED,
                    trigger = "화면 탭 (${"%.2f".format(x)}, ${"%.2f".format(y)})"
                )
                blinkController.triggerBlink()
                tapSurprisedTimeMs = SystemClock.uptimeMillis()
            }

            override fun onDoubleTap() {
                WatchAiboLogger.d(TAG, "더블 탭 → 하트 눈")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                emotionEngine.setEmotion(
                    emotion = Emotion.LOVE,
                    trigger = "더블 탭"
                )
                currentSpecialEffect = SpecialEffect.HEART_EYES
            }

            override fun onPetting() {
                WatchAiboLogger.d(TAG, "쓰다듬기 → 기쁨")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                emotionEngine.setEmotion(
                    emotion = Emotion.HAPPY,
                    trigger = "쓰다듬기"
                )
                currentSpecialEffect = SpecialEffect.NONE
                gazeCompositor.touchDrag.weight = 0f
            }

            override fun onRapidTaps(count: Int) {
                WatchAiboLogger.d(TAG, "연속 빠른 탭 ($count 회) → 어지러움")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                emotionEngine.setEmotion(
                    emotion = Emotion.DIZZY,
                    trigger = "연속 빠른 탭 (${count}회)"
                )
                currentSpecialEffect = SpecialEffect.DIZZY_SPIN
                isDizzyActive = true
                dizzyStartTimeMs = SystemClock.uptimeMillis()
                dizzyRotation = 0f
            }

            override fun onDragGaze(x: Float, y: Float) {
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                gazeCompositor.touchDrag.setTarget(x, y)
                gazeCompositor.touchDrag.weight = 1f
                lastDragTimeMs = SystemClock.uptimeMillis()
            }
        }
    }

    // ── 4. 센서 이벤트 리스너 ──
    val sensorListener = remember {
        object : SensorEventListener {
            override fun onTiltChanged(tiltX: Float, tiltY: Float) {
                gazeCompositor.tiltOffset.setTarget(tiltX * 0.2f, tiltY * 0.2f)
            }

            override fun onStepDetected() {
                WatchAiboLogger.d(TAG, "걸음 감지 → 바운스")
                lastStepTimeMs = SystemClock.uptimeMillis()
                behaviorController.onWalking(true)
            }

            override fun onWristRaise() {
                WatchAiboLogger.d(TAG, "손목 올림")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                behaviorController.onWristRaise()
                blinkController.triggerDoubleBlink()
            }

            override fun onBatteryLevelChanged(level: Int) {
                batteryLevel = level
            }

            override fun onChargingStateChanged(isCharging: Boolean) {
                WatchAiboLogger.i(TAG, "충전 상태: ${if (isCharging) "충전 중" else "방전 중"}")
                isDeviceCharging = isCharging
            }

            override fun onHeartRateChanged(bpm: Float, accuracy: Int) {
                WatchAiboLogger.i(TAG, "심박수: ${bpm.toInt()}bpm")
                behaviorController.onHeartRateChanged(bpm)
                // HR 배율을 IdleLife 스파크 간격에도 적용
                idleLifeController.heartRateMultiplier = when {
                    bpm <= 0f -> 1.0f
                    bpm <= 60f -> 0.5f
                    bpm <= 80f -> 1.0f
                    bpm <= 110f -> 1.5f
                    else -> 2.0f
                }
            }

            override fun onWearingStateChanged(isWearing: Boolean) {
                WatchAiboLogger.i(TAG, "착용 상태: ${if (isWearing) "착용 중" else "벗음"}")
                isDeviceWearing = isWearing
            }

            override fun onShakeDetected() {
                WatchAiboLogger.d(TAG, "흔들림 → 놀람")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                emotionEngine.setEmotion(
                    emotion = Emotion.SURPRISED,
                    trigger = "흔들림 감지",
                    priority = EmotionEngine.EmotionPriority.BEHAVIOR
                )
                blinkController.triggerBlink()
            }

            override fun onQuickRotationDetected() {
                WatchAiboLogger.d(TAG, "급회전 → 어지러움")
                lastInteractionTimeMs = SystemClock.uptimeMillis()
                emotionEngine.setEmotion(
                    emotion = Emotion.DIZZY,
                    trigger = "급회전 감지",
                    priority = EmotionEngine.EmotionPriority.BEHAVIOR
                )
                isDizzyActive = true
                dizzyStartTimeMs = SystemClock.uptimeMillis()
                dizzyRotation = 0f
            }
        }
    }

    // ── 5. 핸들러 인스턴스 ──
    val touchHandler = remember {
        TouchHandler(
            listener = touchListener,
            isPointOnEye = { x, y -> lastEyeBounds.containsPoint(x, y) }
        )
    }
    val sensorHandler = remember { SensorHandler(context, sensorListener) }

    // ── 6. 라이프사이클: 센서 시작/정지 ──
    DisposableEffect(sensorHandler) {
        WatchAiboLogger.i(TAG, "센서 핸들러 시작")
        sensorHandler.start()
        onDispose {
            WatchAiboLogger.i(TAG, "센서 핸들러 정지")
            sensorHandler.stop()
        }
    }

    // ── Ambient 모드 전환 처리 ──
    LaunchedEffect(isAmbient) {
        frameRateController.setAmbient(isAmbient)
        if (isAmbient) {
            WatchAiboLogger.i(TAG, "Ambient 모드 진입")
            if (burnInProtectionRequired) {
                burnInOffset = Offset(
                    Random.nextFloat() * 20f - 10f,
                    Random.nextFloat() * 20f - 10f
                )
            }
        } else {
            burnInOffset = Offset.Zero
        }
    }

    // ── 7. 음악 재생 감지 (하이브리드: NotificationListener + AudioManager 폴백) ──
    // 동적 폴링: 음악 재생 중 3초 / 미재생 시 10초 (배터리 절약)
    LaunchedEffect(Unit) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        while (true) {
            // 1순위: NotificationListenerService (BT 폰 음악 감지)
            // 2순위: AudioManager.isMusicActive (워치 로컬 음악 감지)
            val isPlaying = MusicNotificationListener.isMusicPlaying
                || audioManager.isMusicActive
            musicModeController.setMusicPlaying(isPlaying)
            delay(if (isPlaying) 3000L else 10000L)
        }
    }

    // ── 8. 바운스 애니메이션 (걸음 감지) ──
    LaunchedEffect(lastStepTimeMs) {
        if (lastStepTimeMs > 0L) {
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

                // ── 블랙스크린 절전 판정 ──
                val shouldSleep = !isDeviceWearing && !isDeviceCharging
                if (shouldSleep != isScreenSleeping) {
                    isScreenSleeping = shouldSleep
                    WatchAiboLogger.i(TAG, if (shouldSleep) "OLED 블랙스크린 절전 진입" else "블랙스크린 절전 해제")
                }

                // 절전 모드: 최소 업데이트만
                if (isScreenSleeping) {
                    eyeState = EyeState() // 기본 상태 (렌더링 안 함)
                    return@withFrameMillis
                }

                // ── 배터리 프로필 업데이트 ──
                val profileChanged = powerProfileManager.updateBattery(batteryLevel, isDeviceCharging)
                if (profileChanged) {
                    frameRateController.updateFromProfile(powerProfileManager.currentProfile)
                    sensorHandler.applySensorPolicy(powerProfileManager.currentProfile.sensorPolicy)
                }
                val profile = powerProfileManager.currentProfile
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

                // 1) 깜빡임
                val blinkProgress = if (animLevel == AnimationLevel.STATIC || animLevel == AnimationLevel.DEAD) {
                    0f
                } else {
                    blinkController.update(currentTimeMs)
                }

                // 2) 시선 합성 (레이어 기반)
                // 드래그 타임아웃: 150ms 동안 새 드래그 이벤트 없으면 비활성
                if (lastDragTimeMs > 0L && (currentTimeMs - lastDragTimeMs) > DRAG_TIMEOUT_MS) {
                    gazeCompositor.touchDrag.weight = 0f
                    lastDragTimeMs = 0L
                }
                val (gazeX, gazeY) = if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                    gazeCompositor.composite(deltaTimeMs)
                } else {
                    Pair(0f, 0f)
                }

                // 3) 감정 엔진
                val emotionState = emotionEngine.update(currentTimeMs)

                // 4) 행동 컨트롤러
                behaviorController.update(currentTimeMs)

                // 5) 행동 파라미터 반영
                val params = behaviorController.currentParams
                blinkController.setBlinkSpeed(params.blinkSpeed)
                gazeCompositor.setSpeed(params.gazeSpeed)

                // 6) 걷기 타임아웃
                if (lastStepTimeMs > 0L && (currentTimeMs - lastStepTimeMs) > WALKING_TIMEOUT_MS) {
                    behaviorController.onWalking(false)
                }

                // 7) 탭 SURPRISED → HAPPY (탭에 의한 놀람만 전환)
                if (tapSurprisedTimeMs > 0L &&
                    (currentTimeMs - tapSurprisedTimeMs) > SURPRISED_TO_HAPPY_DELAY_MS &&
                    emotionEngine.currentEmotion == Emotion.SURPRISED
                ) {
                    emotionEngine.setEmotion(
                        emotion = Emotion.HAPPY,
                        trigger = "탭 놀람 → 기쁨",
                        priority = EmotionEngine.EmotionPriority.BEHAVIOR
                    )
                    tapSurprisedTimeMs = 0L
                }

                // 8) BehaviorController 오버라이드
                behaviorController.overrideEmotion?.let { overrideEmotion ->
                    if (overrideEmotion != emotionEngine.currentEmotion) {
                        emotionEngine.setEmotion(
                            emotion = overrideEmotion,
                            trigger = "BehaviorController 오버라이드",
                            priority = EmotionEngine.EmotionPriority.BEHAVIOR
                        )
                    }
                }

                // 9) 특수 행동 (FULL/REDUCED에서만)
                if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                    handleSpecialBehaviors(behaviorController, blinkController, emotionEngine, gazeCompositor)
                }

                // 10) Idle Life 업데이트
                if (animLevel != AnimationLevel.STATIC && animLevel != AnimationLevel.DEAD) {
                    idleLifeController.isEnabled = true
                    idleLifeController.update(
                        currentTimeMs = currentTimeMs,
                        isCurrentlyInEmotion = emotionEngine.currentEmotion != Emotion.NEUTRAL,
                        baseEmotion = params.baseEmotion
                    )

                    if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                        // 음악 모드 활성 시 스파크/성격 감정은 소비만 하고 무시
                        if (musicModeController.isActive) {
                            idleLifeController.consumeSparkEmotion()
                            idleLifeController.consumePersonalityEmotion()
                        } else {
                            idleLifeController.consumeSparkEmotion()?.let { sparkEmotion ->
                                emotionEngine.setEmotion(
                                    emotion = sparkEmotion,
                                    trigger = "Idle 감정 스파크",
                                    priority = EmotionEngine.EmotionPriority.BEHAVIOR
                                )
                            }
                            idleLifeController.consumePersonalityEmotion()?.let { personalityEmotion ->
                                emotionEngine.setEmotion(
                                    emotion = personalityEmotion,
                                    trigger = "성격 기본 감정",
                                    priority = EmotionEngine.EmotionPriority.BEHAVIOR
                                )
                            }
                        }
                    }
                } else {
                    idleLifeController.isEnabled = false
                }

                // 10.5) 음악 모드 업데이트
                musicModeController.update(currentTimeMs, deltaTimeMs)
                val currentEmotion = emotionEngine.currentEmotion
                if (musicModeController.isActive && currentEmotion == Emotion.NEUTRAL) {
                    emotionEngine.setEmotion(Emotion.GROOVE, trigger = "음악 재생 감지")
                }
                if (!musicModeController.isActive && currentEmotion == Emotion.GROOVE) {
                    emotionEngine.setEmotion(Emotion.NEUTRAL, trigger = "음악 정지")
                }
                // 음악 모드 시선 스윙
                if (musicModeController.isActive) {
                    gazeCompositor.musicSway.setTarget(musicModeController.swayX, musicModeController.swayY)
                    gazeCompositor.musicSway.weight = musicModeController.transitionProgress
                } else {
                    gazeCompositor.musicSway.weight = 0f
                }

                // 11) 어지러움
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
                } else if (isDizzyActive) {
                    isDizzyActive = false
                    dizzyRotation = 0f
                    currentSpecialEffect = SpecialEffect.NONE
                }

                // 12) 이펙트 자동 해제
                val activeEmotion = emotionEngine.currentEmotion
                if (currentSpecialEffect == SpecialEffect.HEART_EYES && activeEmotion != Emotion.LOVE) {
                    currentSpecialEffect = SpecialEffect.NONE
                }
                if (currentSpecialEffect == SpecialEffect.DEAD_EYES && activeEmotion != Emotion.DEAD) {
                    currentSpecialEffect = SpecialEffect.NONE
                }

                // ── 애니메이션 상태 판별 ──
                // blinkProgress, gazeCompositor.hasArrived() 제거:
                //   - 자동 깜빡임(3-5초 간격)이 idle 전환을 반복 차단
                //   - 센서 노이즈로 hasArrived()가 항상 false → idle 전환 불가
                val isAnimating = isDizzyActive ||
                    bounceAnimatable.isRunning ||
                    musicModeController.transitionProgress > 0f
                frameRateController.setAnimating(isAnimating, currentTimeMs)

                // ── Pseudo-Ambient 판별 ──
                val wasPseudoAmbient = isPseudoAmbient
                isPseudoAmbient = isDeviceWearing &&
                    !musicModeController.isActive &&
                    (currentTimeMs - lastInteractionTimeMs) > PSEUDO_AMBIENT_DELAY_MS
                if (isPseudoAmbient != wasPseudoAmbient) {
                    WatchAiboLogger.i(TAG, if (isPseudoAmbient) "Pseudo-Ambient 진입 (5분 무상호작용)" else "Pseudo-Ambient 해제")
                }
                frameRateController.setPseudoAmbient(isPseudoAmbient)

                // ── EyeState 합성 (ExpressionCompositor 레이어 합성) ──
                val isInTouchEmotion = activeEmotion != Emotion.NEUTRAL && activeEmotion != Emotion.GROOVE
                val compositeExpr = ExpressionCompositor.composite(
                    base = emotionState.expression,
                    microOpenness = idleLifeController.microOpennessOffset,
                    microHeight = idleLifeController.microHeightOffset,
                    blinkProgress = blinkProgress,
                    eyeScale = eyeScale,
                    musicScalePulse = if (musicModeController.isActive && !isInTouchEmotion)
                        musicModeController.eyeScalePulse else 0f,
                    musicOpennessPulse = if (musicModeController.isActive && !isInTouchEmotion)
                        musicModeController.eyeScalePulse * 0.3f else 0f
                )
                // Squint 후처리 — 비트 강박에서 눈 가늘게 감기
                val displayExpr = if (musicModeController.isSquinting && !isInTouchEmotion) {
                    compositeExpr.copy(eyeOpenness = compositeExpr.eyeOpenness * 0.35f)
                } else {
                    compositeExpr
                }
                // 글로우 펄스: 음악 비트에 맞춰 글로우 강도 증가
                val musicGlow = if (musicModeController.isActive && !isInTouchEmotion)
                    musicModeController.glowPulse else 0f
                val newState = EyeState(
                    expression = displayExpr,
                    emotion = activeEmotion,
                    gazeX = gazeX,
                    gazeY = gazeY,
                    blinkProgress = blinkProgress,
                    glowIntensity = if (isPseudoAmbient) 0f
                        else (profile.glowIntensity + musicGlow).coerceIn(0f, 1f),
                    glowColor = emotionState.glowColor,
                    specialEffect = currentSpecialEffect,
                    isInteracting = false,
                    bounceOffsetY = if (animLevel == AnimationLevel.FULL) bounceAnimatable.value else 0f,
                    dizzyRotation = dizzyRotation
                )
                if (newState != eyeState) {
                    eyeState = newState
                }
            }

            // ── 프레임 레이트 제어 ──
            val delayMs = if (isScreenSleeping) SLEEP_FRAME_DELAY_MS else frameRateController.getDelayMs()
            if (delayMs > 0L) {
                delay(delayMs)
            }
        }
    }

    // ── 10. UI 렌더링 ──
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .watchAiboCrownInput { scrollPixels ->
                val newScale = eyeScale + scrollPixels * CROWN_SCALE_SENSITIVITY
                eyeScale = newScale.coerceIn(MIN_EYE_SCALE, MAX_EYE_SCALE)
            }
            .focusable()
            .watchAiboTouchInput(touchHandler)
    ) {
        // OLED 블랙스크린 절전: 아무것도 렌더링하지 않음 (순수 검정 = OLED 픽셀 OFF)
        if (!isScreenSleeping) {
            if (isAmbient) {
                AmbientEyeRenderer(
                    eyeState = eyeState,
                    burnInOffset = burnInOffset,
                    isLowBitAmbient = isLowBitAmbient
                )
            } else {
                EyeRenderer(
                    eyeState = eyeState,
                    onEyeBoundsCalculated = { bounds -> lastEyeBounds = bounds }
                )
                // 비주얼라이저 (눈 위에 반투명 오버레이)
                if (musicModeController.transitionProgress > 0f) {
                    MusicVisualizerRenderer(
                        barAmplitudes = musicModeController.barAmplitudes,
                        glowColor = eyeState.glowColor,
                        transitionProgress = musicModeController.transitionProgress
                    )
                }
            }
        }
    }
}

// 내부 유틸리티 함수

private fun handleSpecialBehaviors(
    behaviorController: BehaviorController,
    blinkController: BlinkController,
    emotionEngine: EmotionEngine,
    gazeCompositor: GazeCompositor
) {
    if (behaviorController.shouldWink()) {
        blinkController.triggerBlink()
    }
    if (behaviorController.shouldYawn()) {
        emotionEngine.setEmotion(
            emotion = Emotion.SLEEPY,
            trigger = "하품 (SLEEPY 모드)",
            priority = EmotionEngine.EmotionPriority.BEHAVIOR
        )
        blinkController.triggerDoubleBlink()
    }
    if (behaviorController.shouldNodOff()) {
        gazeCompositor.tapTarget.setTarget(0f, 0.5f)
        gazeCompositor.tapTarget.weight = 1f
        blinkController.triggerBlink()
    }
}

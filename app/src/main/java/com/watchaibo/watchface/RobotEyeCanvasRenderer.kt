package com.watchaibo.watchface

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.media.AudioManager
import android.os.SystemClock
import android.view.SurfaceHolder
import androidx.wear.watchface.CanvasType
import androidx.wear.watchface.DrawMode
import androidx.wear.watchface.Renderer
import androidx.wear.watchface.WatchFace
import androidx.wear.watchface.WatchState
import androidx.wear.watchface.style.CurrentUserStyleRepository
import com.watchaibo.behavior.BehaviorController
import com.watchaibo.engine.BlinkController
import com.watchaibo.engine.EmotionEngine
import com.watchaibo.engine.ExpressionCompositor
import com.watchaibo.engine.GazeCompositor
import com.watchaibo.engine.IdleLifeController
import com.watchaibo.engine.MusicModeController
import com.watchaibo.input.SensorEventListener
import com.watchaibo.input.SensorHandler
import com.watchaibo.model.Emotion
import com.watchaibo.model.EyeState
import com.watchaibo.model.SpecialEffect
import com.watchaibo.power.AnimationLevel
import com.watchaibo.power.FrameRateController
import com.watchaibo.power.PowerProfileManager
import com.watchaibo.service.MusicNotificationListener
import com.watchaibo.util.WatchAiboLogger
import java.time.ZonedDateTime
import kotlin.random.Random

/**
 * CanvasRenderer2 기반 로봇 눈 렌더러.
 * RobotEyeScreen.kt의 오케스트레이션 + 프레임 루프를 WatchFaceService용으로 포팅.
 */
class RobotEyeCanvasRenderer(
    private val context: Context,
    surfaceHolder: SurfaceHolder,
    watchState: WatchState,
    currentUserStyleRepository: CurrentUserStyleRepository
) : Renderer.CanvasRenderer2<Renderer.SharedAssets>(
    surfaceHolder = surfaceHolder,
    currentUserStyleRepository = currentUserStyleRepository,
    watchState = watchState,
    canvasType = CanvasType.HARDWARE,
    interactiveDrawModeUpdateDelayMillis = 33L, // ~30fps 기본
    clearWithBackgroundTintBeforeRenderingHighlightLayer = false
), WatchFace.TapListener {

    companion object {
        private const val TAG = "RobotEyeCanvas"
        private const val GAZE_TRAVEL_RATIO = 0.18f
        private const val BOUNCE_HEIGHT = -15f
        private const val WALKING_TIMEOUT_MS = 3000L
        private const val SURPRISED_TO_HAPPY_DELAY_MS = 800L
        private const val DIZZY_ROTATION_SPEED = 8f
        private const val DIZZY_EFFECT_DURATION_MS = 4000L
        private const val PSEUDO_AMBIENT_DELAY_MS = 300_000L
        private const val MUSIC_POLL_PLAYING_MS = 3000L
        private const val MUSIC_POLL_IDLE_MS = 10000L
    }

    // 엔진 (순수 Kotlin - 변환 없이 재사용)
    private val blinkController = BlinkController()
    private val gazeCompositor = GazeCompositor()
    private val emotionEngine = EmotionEngine()
    private val behaviorController = BehaviorController()
    private val powerProfileManager = PowerProfileManager()
    private val frameRateController = FrameRateController()
    private val idleLifeController = IdleLifeController()
    private val musicModeController = MusicModeController()

    // Canvas 렌더러
    private val eyeRenderer = WatchFaceEyeRenderer()
    private val ambientRenderer = WatchFaceAmbientRenderer()

    // 상태
    private var eyeState = EyeState()
    private var currentSpecialEffect = SpecialEffect.NONE
    private var dizzyRotation = 0f
    private var isDizzyActive = false
    private var dizzyStartTimeMs = 0L
    private var lastStepTimeMs = 0L
    private var bounceOffsetY = 0f
    private var bouncePhase = 0 // 0=idle, 1=up, 2=down
    private var bounceStartTimeMs = 0L
    private var tapSurprisedTimeMs = 0L
    private var lastInteractionTimeMs = SystemClock.uptimeMillis()
    private var isPseudoAmbient = false
    private var batteryLevel = 100
    private var isDeviceCharging = false
    private var isDeviceWearing = true
    private var previousFrameTimeMs = 0L
    private var burnInOffsetX = 0f
    private var burnInOffsetY = 0f
    private var lastMusicPollMs = 0L

    // 센서
    private var sensorHandler: SensorHandler? = null
    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val sensorListener = object : SensorEventListener {
        override fun onTiltChanged(tiltX: Float, tiltY: Float) {
            gazeCompositor.tiltOffset.setTarget(tiltX * 0.2f, tiltY * 0.2f)
        }
        override fun onStepDetected() {
            lastStepTimeMs = SystemClock.uptimeMillis()
            behaviorController.onWalking(true)
            startBounce()
        }
        override fun onWristRaise() {
            lastInteractionTimeMs = SystemClock.uptimeMillis()
            behaviorController.onWristRaise()
            blinkController.triggerDoubleBlink()
        }
        override fun onBatteryLevelChanged(level: Int) { batteryLevel = level }
        override fun onChargingStateChanged(isCharging: Boolean) { isDeviceCharging = isCharging }
        override fun onHeartRateChanged(bpm: Float, accuracy: Int) {
            behaviorController.onHeartRateChanged(bpm)
            idleLifeController.heartRateMultiplier = when {
                bpm <= 0f -> 1.0f; bpm <= 60f -> 0.5f; bpm <= 80f -> 1.0f
                bpm <= 110f -> 1.5f; else -> 2.0f
            }
        }
        override fun onWearingStateChanged(isWearing: Boolean) { isDeviceWearing = isWearing }
        override fun onShakeDetected() {
            lastInteractionTimeMs = SystemClock.uptimeMillis()
            emotionEngine.setEmotion(Emotion.SURPRISED, "흔들림 감지", EmotionEngine.EmotionPriority.BEHAVIOR)
            blinkController.triggerBlink()
        }
        override fun onQuickRotationDetected() {
            lastInteractionTimeMs = SystemClock.uptimeMillis()
            emotionEngine.setEmotion(Emotion.DIZZY, "급회전 감지", EmotionEngine.EmotionPriority.BEHAVIOR)
            isDizzyActive = true; dizzyStartTimeMs = SystemClock.uptimeMillis(); dizzyRotation = 0f
        }
    }

    class EmptySharedAssets : SharedAssets {
        override fun onDestroy() {}
    }

    override suspend fun createSharedAssets(): SharedAssets = EmptySharedAssets()

    override suspend fun init() {
        super.init()
        WatchAiboLogger.i(TAG, "init - 센서 시작")
        sensorHandler = SensorHandler(context, sensorListener).also { it.start() }
    }

    override fun onDestroy() {
        WatchAiboLogger.i(TAG, "onDestroy - 센서 정지")
        sensorHandler?.stop()
        super.onDestroy()
    }

    // ── 탭 처리 ──
    override fun onTapEvent(tapType: Int, tapEvent: androidx.wear.watchface.TapEvent, complicationSlot: androidx.wear.watchface.ComplicationSlot?) {
        if (tapType == androidx.wear.watchface.TapType.UP) {
            val x = tapEvent.xPos.toFloat() / (surfaceHolder.surfaceFrame.width().toFloat() / 2f) - 1f
            val y = tapEvent.yPos.toFloat() / (surfaceHolder.surfaceFrame.height().toFloat() / 2f) - 1f
            lastInteractionTimeMs = SystemClock.uptimeMillis()
            gazeCompositor.tapTarget.setTarget(x, y)
            gazeCompositor.tapTarget.weight = 1f
            emotionEngine.setEmotion(Emotion.SURPRISED, "워치페이스 탭")
            blinkController.triggerBlink()
            tapSurprisedTimeMs = SystemClock.uptimeMillis()
        }
    }

    // ── 프레임 렌더링 ──
    override fun render(canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, sharedAssets: SharedAssets) {
        val currentTimeMs = SystemClock.uptimeMillis()
        val deltaTimeMs = if (previousFrameTimeMs == 0L) 16L
            else (currentTimeMs - previousFrameTimeMs).coerceIn(1L, 100L)
        previousFrameTimeMs = currentTimeMs

        val isAmbient = renderParameters.drawMode == DrawMode.AMBIENT

        // 배터리 프로필 업데이트
        val profileChanged = powerProfileManager.updateBattery(batteryLevel, isDeviceCharging)
        if (profileChanged) {
            frameRateController.updateFromProfile(powerProfileManager.currentProfile)
            sensorHandler?.applySensorPolicy(powerProfileManager.currentProfile.sensorPolicy)
            updateFrameDelay()
        }
        val profile = powerProfileManager.currentProfile
        val animLevel = profile.animationLevel

        // DEAD 모드
        if (animLevel == AnimationLevel.DEAD) {
            emotionEngine.setEmotion(Emotion.DEAD, "배터리 EMERGENCY", EmotionEngine.EmotionPriority.BEHAVIOR)
            currentSpecialEffect = SpecialEffect.DEAD_EYES
        }

        // 1) 깜빡임
        val blinkProgress = if (animLevel == AnimationLevel.STATIC || animLevel == AnimationLevel.DEAD)
            0f else blinkController.update(currentTimeMs)

        // 2) 시선
        val (gazeX, gazeY) = if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED)
            gazeCompositor.composite(deltaTimeMs) else Pair(0f, 0f)

        // 3) 감정
        val emotionState = emotionEngine.update(currentTimeMs)

        // 4) 행동
        behaviorController.update(currentTimeMs)
        val params = behaviorController.currentParams
        blinkController.setBlinkSpeed(params.blinkSpeed)
        gazeCompositor.setSpeed(params.gazeSpeed)

        // 5) 걷기 타임아웃
        if (lastStepTimeMs > 0L && (currentTimeMs - lastStepTimeMs) > WALKING_TIMEOUT_MS)
            behaviorController.onWalking(false)

        // 6) 탭 SURPRISED → HAPPY
        if (tapSurprisedTimeMs > 0L && (currentTimeMs - tapSurprisedTimeMs) > SURPRISED_TO_HAPPY_DELAY_MS
            && emotionEngine.currentEmotion == Emotion.SURPRISED) {
            emotionEngine.setEmotion(Emotion.HAPPY, "탭 놀람 → 기쁨", EmotionEngine.EmotionPriority.BEHAVIOR)
            tapSurprisedTimeMs = 0L
        }

        // 7) BehaviorController 오버라이드
        behaviorController.overrideEmotion?.let { override ->
            if (override != emotionEngine.currentEmotion)
                emotionEngine.setEmotion(override, "BehaviorController 오버라이드", EmotionEngine.EmotionPriority.BEHAVIOR)
        }

        // 8) 특수 행동
        if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED)
            handleSpecialBehaviors()

        // 9) Idle Life
        updateIdleLife(currentTimeMs, animLevel, params.baseEmotion)

        // 10) 음악 모드
        pollMusicState(currentTimeMs)
        musicModeController.update(currentTimeMs, deltaTimeMs)
        updateMusicMode()

        // 11) 어지러움
        updateDizzy(currentTimeMs, animLevel)

        // 12) 이펙트 자동 해제
        val activeEmotion = emotionEngine.currentEmotion
        if (currentSpecialEffect == SpecialEffect.HEART_EYES && activeEmotion != Emotion.LOVE)
            currentSpecialEffect = SpecialEffect.NONE
        if (currentSpecialEffect == SpecialEffect.DEAD_EYES && activeEmotion != Emotion.DEAD)
            currentSpecialEffect = SpecialEffect.NONE

        // 13) 바운스 업데이트
        updateBounce(currentTimeMs)

        // 14) Pseudo-Ambient
        isPseudoAmbient = isDeviceWearing && !musicModeController.isActive &&
            (currentTimeMs - lastInteractionTimeMs) > PSEUDO_AMBIENT_DELAY_MS
        frameRateController.setPseudoAmbient(isPseudoAmbient)
        frameRateController.setAmbient(isAmbient)

        // 15) 표정 합성
        val isInTouchEmotion = activeEmotion != Emotion.NEUTRAL && activeEmotion != Emotion.GROOVE
        val compositeExpr = ExpressionCompositor.composite(
            base = emotionState.expression,
            microOpenness = idleLifeController.microOpennessOffset,
            microHeight = idleLifeController.microHeightOffset,
            blinkProgress = blinkProgress,
            eyeScale = 1f,
            musicScalePulse = if (musicModeController.isActive && !isInTouchEmotion)
                musicModeController.eyeScalePulse else 0f,
            musicOpennessPulse = if (musicModeController.isActive && !isInTouchEmotion)
                musicModeController.eyeScalePulse * 0.3f else 0f
        )
        val displayExpr = if (musicModeController.isSquinting && !isInTouchEmotion)
            compositeExpr.copy(eyeOpenness = compositeExpr.eyeOpenness * 0.35f) else compositeExpr

        val musicGlow = if (musicModeController.isActive && !isInTouchEmotion) musicModeController.glowPulse else 0f
        eyeState = EyeState(
            expression = displayExpr, emotion = activeEmotion,
            gazeX = gazeX, gazeY = gazeY, blinkProgress = blinkProgress,
            glowIntensity = if (isPseudoAmbient || isAmbient) 0f
                else (profile.glowIntensity + musicGlow).coerceIn(0f, 1f),
            glowColor = emotionState.glowColor, specialEffect = currentSpecialEffect,
            bounceOffsetY = if (animLevel == AnimationLevel.FULL) bounceOffsetY else 0f,
            dizzyRotation = dizzyRotation
        )

        // 16) 렌더링
        if (isAmbient) {
            if (renderParameters.drawMode == DrawMode.AMBIENT) {
                burnInOffsetX = Random.nextFloat() * 20f - 10f
                burnInOffsetY = Random.nextFloat() * 20f - 10f
            }
            ambientRenderer.render(canvas, eyeState, burnInOffsetX, burnInOffsetY)
        } else {
            eyeRenderer.render(canvas, eyeState)
        }

        // 17) FPS 동적 조절
        val isAnimating = isDizzyActive || bouncePhase > 0 || musicModeController.transitionProgress > 0f
        frameRateController.setAnimating(isAnimating, currentTimeMs)
        updateFrameDelay()
    }

    override fun renderHighlightLayer(
        canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, sharedAssets: SharedAssets
    ) {
        canvas.drawColor(android.graphics.Color.BLACK)
    }

    // ── 헬퍼 메서드 ──

    private fun updateFrameDelay() {
        interactiveDrawModeUpdateDelayMillis = frameRateController.getDelayMs()
    }

    private fun startBounce() {
        bouncePhase = 1
        bounceStartTimeMs = SystemClock.uptimeMillis()
    }

    private fun updateBounce(currentTimeMs: Long) {
        if (bouncePhase == 0) return
        val elapsed = currentTimeMs - bounceStartTimeMs
        val halfDuration = 150L // 300ms / 2
        when {
            elapsed < halfDuration -> {
                bounceOffsetY = BOUNCE_HEIGHT * (elapsed.toFloat() / halfDuration)
                bouncePhase = 1
            }
            elapsed < halfDuration * 2 -> {
                val t = (elapsed - halfDuration).toFloat() / halfDuration
                bounceOffsetY = BOUNCE_HEIGHT * (1f - t)
                bouncePhase = 2
            }
            else -> {
                bounceOffsetY = 0f; bouncePhase = 0
            }
        }
    }

    private fun updateDizzy(currentTimeMs: Long, animLevel: AnimationLevel) {
        if (isDizzyActive && animLevel == AnimationLevel.FULL) {
            dizzyRotation += DIZZY_ROTATION_SPEED
            if (dizzyRotation >= 360f) dizzyRotation -= 360f
            if ((currentTimeMs - dizzyStartTimeMs) > DIZZY_EFFECT_DURATION_MS) {
                isDizzyActive = false; dizzyRotation = 0f
                if (currentSpecialEffect == SpecialEffect.DIZZY_SPIN) currentSpecialEffect = SpecialEffect.NONE
            }
        } else if (isDizzyActive) {
            isDizzyActive = false; dizzyRotation = 0f; currentSpecialEffect = SpecialEffect.NONE
        }
    }

    private fun handleSpecialBehaviors() {
        if (behaviorController.shouldWink()) blinkController.triggerBlink()
        if (behaviorController.shouldYawn()) {
            emotionEngine.setEmotion(Emotion.SLEEPY, "하품", EmotionEngine.EmotionPriority.BEHAVIOR)
            blinkController.triggerDoubleBlink()
        }
        if (behaviorController.shouldNodOff()) {
            gazeCompositor.tapTarget.setTarget(0f, 0.5f)
            gazeCompositor.tapTarget.weight = 1f
            blinkController.triggerBlink()
        }
    }

    private fun updateIdleLife(currentTimeMs: Long, animLevel: AnimationLevel, baseEmotion: Emotion) {
        if (animLevel != AnimationLevel.STATIC && animLevel != AnimationLevel.DEAD) {
            idleLifeController.isEnabled = true
            idleLifeController.update(currentTimeMs, emotionEngine.currentEmotion != Emotion.NEUTRAL, baseEmotion)
            if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
                if (musicModeController.isActive) {
                    idleLifeController.consumeSparkEmotion()
                    idleLifeController.consumePersonalityEmotion()
                } else {
                    idleLifeController.consumeSparkEmotion()?.let {
                        emotionEngine.setEmotion(it, "Idle 감정 스파크", EmotionEngine.EmotionPriority.BEHAVIOR)
                    }
                    idleLifeController.consumePersonalityEmotion()?.let {
                        emotionEngine.setEmotion(it, "성격 기본 감정", EmotionEngine.EmotionPriority.BEHAVIOR)
                    }
                }
            }
        } else {
            idleLifeController.isEnabled = false
        }
    }

    private fun pollMusicState(currentTimeMs: Long) {
        val interval = if (musicModeController.isActive) MUSIC_POLL_PLAYING_MS else MUSIC_POLL_IDLE_MS
        if (currentTimeMs - lastMusicPollMs >= interval) {
            lastMusicPollMs = currentTimeMs
            val isPlaying = MusicNotificationListener.isMusicPlaying || audioManager.isMusicActive
            musicModeController.setMusicPlaying(isPlaying)
        }
    }

    private fun updateMusicMode() {
        val currentEmotion = emotionEngine.currentEmotion
        if (musicModeController.isActive && currentEmotion == Emotion.NEUTRAL)
            emotionEngine.setEmotion(Emotion.GROOVE, trigger = "음악 재생 감지")
        if (!musicModeController.isActive && currentEmotion == Emotion.GROOVE)
            emotionEngine.setEmotion(Emotion.NEUTRAL, trigger = "음악 정지")
        if (musicModeController.isActive) {
            gazeCompositor.musicSway.setTarget(musicModeController.swayX, musicModeController.swayY)
            gazeCompositor.musicSway.weight = musicModeController.transitionProgress
        } else {
            gazeCompositor.musicSway.weight = 0f
        }
    }
}

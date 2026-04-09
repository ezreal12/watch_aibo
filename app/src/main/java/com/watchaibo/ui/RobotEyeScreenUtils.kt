package com.watchaibo.ui

import com.watchaibo.behavior.BehaviorController
import com.watchaibo.engine.BlinkController
import com.watchaibo.engine.EmotionEngine
import com.watchaibo.engine.GazeCompositor
import com.watchaibo.engine.IdleLifeController
import com.watchaibo.engine.MusicModeController
import com.watchaibo.model.Emotion
import com.watchaibo.power.AnimationLevel

/**
 * RobotEyeScreen에서 사용하는 유틸리티 함수.
 * 600줄 제한 준수를 위해 분리.
 */
internal fun handleSpecialBehaviors(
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

/**
 * Idle Life + Music Mode 업데이트 로직.
 * 프레임 루프에서 호출된다.
 */
internal fun updateIdleAndMusic(
    animLevel: AnimationLevel,
    idleLifeController: IdleLifeController,
    musicModeController: MusicModeController,
    emotionEngine: EmotionEngine,
    gazeCompositor: GazeCompositor,
    currentTimeMs: Long,
    deltaTimeMs: Long,
    baseEmotion: Emotion
) {
    // Idle Life 업데이트
    if (animLevel != AnimationLevel.STATIC && animLevel != AnimationLevel.DEAD) {
        idleLifeController.isEnabled = true
        idleLifeController.update(
            currentTimeMs = currentTimeMs,
            isCurrentlyInEmotion = emotionEngine.currentEmotion != Emotion.NEUTRAL,
            baseEmotion = baseEmotion
        )
        if (animLevel == AnimationLevel.FULL || animLevel == AnimationLevel.REDUCED) {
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

    // 음악 모드 업데이트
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
}

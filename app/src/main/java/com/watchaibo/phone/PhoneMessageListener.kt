package com.watchaibo.phone

import android.os.VibrationEffect
import android.os.Vibrator
import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.watchaibo.engine.EmotionEngine
import com.watchaibo.engine.EmotionEngineHolder
import com.watchaibo.model.Emotion
import com.watchaibo.notification.NotificationRepository
import com.watchaibo.util.WatchAiboLogger

/**
 * Phone에서 보낸 Wearable 메시지를 수신하는 서비스.
 * 감정 명령과 알림 메시지를 처리한다.
 */
class PhoneMessageListener : WearableListenerService() {

    companion object {
        private const val TAG = "PhoneMessageListener"
    }

    override fun onMessageReceived(event: MessageEvent) {
        WatchAiboLogger.i(TAG, "메시지 수신: path=${event.path}, " +
                "sourceNodeId=${event.sourceNodeId}, dataSize=${event.data?.size ?: 0}")

        when (event.path) {
            WatchProtocol.PATH_EMOTION -> {
                handleEmotionCommand(event.data)
            }
            WatchProtocol.PATH_NOTIFICATION -> {
                handleNotification(event.data)
            }
            else -> {
                WatchAiboLogger.d(TAG, "알 수 없는 경로 무시: ${event.path}")
            }
        }
    }

    /**
     * 감정 명령 처리 (PATH_EMOTION).
     * Phone에서 보낸 감정을 EmotionEngine에 설정한다.
     */
    private fun handleEmotionCommand(data: ByteArray) {
        val parsed = WatchProtocol.parseEmotionCommand(data)
        if (parsed == null) {
            WatchAiboLogger.w(TAG, "감정 명령 파싱 실패 - 데이터 무시")
            return
        }

        val (emotionName, trigger) = parsed
        val emotion = parseEmotionSafe(emotionName)

        val engine = EmotionEngineHolder.engine
        if (engine == null) {
            WatchAiboLogger.w(TAG, "EmotionEngine이 아직 초기화되지 않음 - 감정 명령 무시: " +
                    "${emotion.name} ($trigger)")
            return
        }

        engine.setEmotion(emotion, trigger, EmotionEngine.EmotionPriority.INTERACTION)
        WatchAiboLogger.i(TAG, "감정 설정 완료: ${emotion.name} (트리거: $trigger)")
    }

    /**
     * 알림 처리 (PATH_NOTIFICATION).
     * 감정 변경 + 진동 발생 + 메시지 저장.
     */
    private fun handleNotification(data: ByteArray) {
        val payload = WatchProtocol.parseNotification(data)
        if (payload == null) {
            WatchAiboLogger.w(TAG, "알림 파싱 실패 - 데이터 무시")
            return
        }

        // 1. 감정 변경
        val emotion = parseEmotionSafe(payload.emotion)
        val engine = EmotionEngineHolder.engine
        if (engine != null) {
            engine.setEmotion(
                emotion,
                "알림: ${payload.message.take(30)}",
                EmotionEngine.EmotionPriority.INTERACTION
            )
            WatchAiboLogger.i(TAG, "알림 감정 설정: ${emotion.name}")
        } else {
            WatchAiboLogger.w(TAG, "EmotionEngine이 아직 초기화되지 않음 - 알림 감정 무시")
        }

        // 2. 진동 발생
        if (payload.vibrate) {
            triggerVibration(payload.vibrationMs)
        }

        // 3. 메시지 저장
        NotificationRepository.addMessage(emotion.name, payload.message)
        WatchAiboLogger.i(TAG, "알림 수신: [${emotion.name}] ${payload.message.take(50)}")
    }

    /**
     * 감정 이름을 Emotion enum으로 안전하게 변환.
     * valueOf 실패 시 NEUTRAL로 폴백한다.
     */
    private fun parseEmotionSafe(emotionName: String): Emotion {
        return try {
            Emotion.valueOf(emotionName)
        } catch (e: IllegalArgumentException) {
            WatchAiboLogger.w(TAG, "알 수 없는 감정 '$emotionName' → NEUTRAL 폴백")
            Emotion.NEUTRAL
        }
    }

    /**
     * 진동 발생.
     */
    private fun triggerVibration(durationMs: Long) {
        try {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (vibrator == null) {
                WatchAiboLogger.w(TAG, "Vibrator 서비스를 가져올 수 없음")
                return
            }

            val effect = VibrationEffect.createOneShot(
                durationMs.coerceIn(50, 1000),
                VibrationEffect.DEFAULT_AMPLITUDE
            )
            vibrator.vibrate(effect)
            WatchAiboLogger.d(TAG, "진동 발생: ${durationMs}ms")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "진동 발생 실패", e)
        }
    }
}

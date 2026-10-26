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
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.watchaibo.MainActivity
import com.watchaibo.R

/**
 * Phone에서 보낸 Wearable 메시지를 수신하는 서비스.
 * 감정 명령과 알림 메시지를 처리한다.
 */
class PhoneMessageListener : WearableListenerService() {

    companion object {
        private const val TAG = "PhoneMessageListener"
        private const val CHANNEL_ID = "qwen_agent_alerts"
        private const val NOTIFICATION_ID = 4201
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

        // 4. 시스템 알림 표시
        postAlertNotification(emotion, payload.message)
    }
    /**
     * 시스템 알림을 표시한다.
     *
     * 기존 구현은 진동 + 앱 내부 저장만 수행해 사용자가 알람을 인지할 수 없었다.
     */
    private fun postAlertNotification(emotion: Emotion, message: String) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (manager == null) {
                WatchAiboLogger.w(TAG, "NotificationManager 없음 — 알림 생략")
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "에이전트 알림",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "에이전트 작업 완료 알림"
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }

            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                WatchAiboLogger.w(TAG, "POST_NOTIFICATIONS 미승인 — 알림 표시 생략")
                return
            }

            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Qwen Agent · ${emotion.name}")
                .setContentText(message.take(120))
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.take(300)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()

            manager.notify(NOTIFICATION_ID, notification)
            WatchAiboLogger.i(TAG, "알림 표시 완료: ${message.take(40)}")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "알림 표시 실패", e)
        }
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

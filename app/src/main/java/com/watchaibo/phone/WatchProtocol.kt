package com.watchaibo.phone

import com.watchaibo.util.WatchAiboLogger
import org.json.JSONObject

/**
 * Phone <-> Watch 메시지 프로토콜 정의.
 * Phone 측 WatchProtocol과 동일한 프로토콜이며,
 * Watch에서 필요한 파싱/빌드 메서드만 포함한다.
 */
object WatchProtocol {
    private const val TAG = "WatchProtocol"

    // 메시지 경로
    const val PATH_EMOTION = "/qwen-agent/emotion"
    const val PATH_NOTIFICATION = "/qwen-agent/notification"
    const val PATH_SENSOR = "/qwen-agent/sensor"
    const val PATH_STATUS = "/qwen-agent/status"

    // 유효한 감정 목록 (watch_aibo Emotion enum과 일치)
    val VALID_EMOTIONS = setOf(
        "NEUTRAL", "HAPPY", "ANGRY", "SAD", "SURPRISED",
        "SLEEPY", "CURIOUS", "LOVE", "DIZZY", "DEAD", "STAR", "GROOVE"
    )

    /**
     * 감정 명령 파싱 (Phone -> Watch에서 수신 시).
     * @return Pair(emotionName, trigger) 또는 파싱 실패 시 null
     */
    fun parseEmotionCommand(data: ByteArray): Pair<String, String>? {
        return try {
            val json = JSONObject(String(data, Charsets.UTF_8))
            if (json.optString("type") != "emotion") return null
            val emotion = json.optString("emotion", "NEUTRAL")
            val trigger = json.optString("trigger", "")
            WatchAiboLogger.d(TAG, "감정 명령 파싱: $emotion (트리거: $trigger)")
            emotion to trigger
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "감정 명령 파싱 실패", e)
            null
        }
    }

    /**
     * 알림 메시지 파싱 (Phone -> Watch에서 수신 시).
     * @return NotificationPayload 또는 파싱 실패 시 null
     */
    fun parseNotification(data: ByteArray): NotificationPayload? {
        return try {
            val json = JSONObject(String(data, Charsets.UTF_8))
            if (json.optString("type") != "notification") return null
            NotificationPayload(
                emotion = json.optString("emotion", "HAPPY"),
                message = json.optString("message", ""),
                vibrate = json.optBoolean("vibrate", true),
                vibrationMs = json.optLong("vibration_ms", 300)
            ).also {
                WatchAiboLogger.d(TAG, "알림 파싱: [${it.emotion}] ${it.message.take(50)}")
            }
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "알림 파싱 실패", e)
            null
        }
    }

    /**
     * 센서 데이터 빌드 (Watch -> Phone으로 전송).
     * @param heartRate 심박수
     * @param isWalking 걷기 여부
     * @param battery 배터리 잔량 (0-100)
     * @param emotion 현재 감정 이름
     * @return JSON 바이트 배열
     */
    fun buildSensorData(
        heartRate: Int,
        isWalking: Boolean,
        battery: Int,
        emotion: String
    ): ByteArray {
        val validEmotion = emotion.takeIf { it in VALID_EMOTIONS } ?: "NEUTRAL"
        val json = JSONObject().apply {
            put("type", "sensor")
            put("heart_rate", heartRate)
            put("is_walking", isWalking)
            put("battery", battery)
            put("current_emotion", validEmotion)
            put("timestamp", System.currentTimeMillis())
        }
        WatchAiboLogger.d(TAG, "센서 데이터 빌드: HR=$heartRate, walking=$isWalking, bat=$battery")
        return json.toString().toByteArray(Charsets.UTF_8)
    }
}

/** 알림 메시지 페이로드 */
data class NotificationPayload(
    val emotion: String,
    val message: String,
    val vibrate: Boolean,
    val vibrationMs: Long
)

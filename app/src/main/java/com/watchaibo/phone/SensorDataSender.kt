package com.watchaibo.phone

import android.content.Context
import com.google.android.gms.wearable.Wearable
import com.watchaibo.util.WatchAiboLogger
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

/**
 * 워치 센서 데이터를 Phone에 주기적으로 전송한다.
 *
 * SensorHandler/BehaviorController에서 수집되는 센서 데이터를
 * WatchProtocol 형식으로 직렬화하여 MessageClient로 전송한다.
 *
 * 전송 주기: activeIntervalMs (대화 중) / idleIntervalMs (유휴)
 * 변경이 없으면 전송하지 않음 (delta 기반).
 */
class SensorDataSender(private val context: Context) {

    companion object {
        private const val TAG = "SensorDataSender"
        private const val ACTIVE_INTERVAL_MS = 5_000L
        private const val IDLE_INTERVAL_MS = 30_000L
    }

    private var sendJob: Job? = null
    private var isActive: Boolean = false

    // 최신 센서 값 (외부에서 업데이트)
    var heartRate: Int = 0
    var isWalking: Boolean = false
    var batteryLevel: Int = -1
    var currentEmotion: String = "NEUTRAL"

    // 이전 전송 값 (delta 비교용)
    private var lastSentHeartRate: Int = -1
    private var lastSentWalking: Boolean = false
    private var lastSentBattery: Int = -1
    private var lastSentEmotion: String = ""

    /** 주기적 전송 시작 */
    fun start(scope: CoroutineScope) {
        if (sendJob != null) return
        WatchAiboLogger.i(TAG, "Sensor data sender started")

        sendJob = scope.launch {
            while (isActive) {
                val interval = if (isActive) ACTIVE_INTERVAL_MS else IDLE_INTERVAL_MS
                delay(interval)
                if (hasChanged()) {
                    sendSensorData()
                    updateLastSent()
                }
            }
        }
    }

    /** 전송 중단 */
    fun stop() {
        sendJob?.cancel()
        sendJob = null
        WatchAiboLogger.i(TAG, "Sensor data sender stopped")
    }

    /** 대화 활성 상태 설정 (전송 주기 변경) */
    fun setActive(active: Boolean) {
        isActive = active
        WatchAiboLogger.d(TAG, "Active mode: $active (interval: ${if (active) ACTIVE_INTERVAL_MS else IDLE_INTERVAL_MS}ms)")
    }

    private fun hasChanged(): Boolean {
        return heartRate != lastSentHeartRate ||
               isWalking != lastSentWalking ||
               batteryLevel != lastSentBattery ||
               currentEmotion != lastSentEmotion
    }

    private fun updateLastSent() {
        lastSentHeartRate = heartRate
        lastSentWalking = isWalking
        lastSentBattery = batteryLevel
        lastSentEmotion = currentEmotion
    }

    private suspend fun sendSensorData() {
        try {
            val data = WatchProtocol.buildSensorData(
                heartRate = heartRate,
                isWalking = isWalking,
                battery = batteryLevel,
                emotion = currentEmotion
            )
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isEmpty()) {
                WatchAiboLogger.d(TAG, "No connected phone nodes")
                return
            }
            val messageClient = Wearable.getMessageClient(context)
            for (node in nodes) {
                messageClient.sendMessage(node.id, WatchProtocol.PATH_SENSOR, data).await()
            }
            WatchAiboLogger.d(TAG, "Sensor data sent: HR=$heartRate, walking=$isWalking, bat=$batteryLevel")
        } catch (e: Exception) {
            WatchAiboLogger.e(TAG, "Failed to send sensor data: ${e.message}")
        }
    }
}

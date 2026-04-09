package com.watchaibo.phone

import android.bluetooth.BluetoothManager
import android.content.Context
import com.google.android.gms.wearable.Wearable
import com.watchaibo.util.WatchAiboLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * 폰 연결 상태를 5초 간격으로 폴링하여 StateFlow로 노출하는 싱글톤.
 * EmotionEngineHolder 패턴과 동일한 object 싱글톤.
 */
object PhoneConnectionManager {

    private const val TAG = "PhoneConnectionManager"
    private const val POLLING_INTERVAL_MS = 5000L

    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected: StateFlow<Boolean> = _isPhoneConnected.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initialized = false

    /**
     * NodeClient 기반 폴링을 시작한다.
     * 중복 호출 시 무시된다.
     */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        WatchAiboLogger.i(TAG, "PhoneConnectionManager 초기화")

        val nodeClient = Wearable.getNodeClient(context)
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter = btManager?.adapter

        scope.launch {
            while (true) {
                try {
                    val btEnabled = btAdapter?.isEnabled == true

                    if (!btEnabled) {
                        // BT OFF → 즉시 미연결 처리 (NodeClient 폴링 스킵)
                        if (_isPhoneConnected.value) {
                            _isPhoneConnected.value = false
                            WatchAiboLogger.i(TAG, "BT 꺼짐 → 폰 연결 끊김")
                        }
                        delay(POLLING_INTERVAL_MS)
                        continue
                    }

                    // BT ON → NodeClient 폴링
                    val nodes = nodeClient.connectedNodes.await()
                    val connected = nodes.isNotEmpty()
                    val previous = _isPhoneConnected.value
                    if (connected != previous) {
                        _isPhoneConnected.value = connected
                        WatchAiboLogger.i(
                            TAG,
                            if (connected) "BT 연결됨 — 폰 감지 (nodes=${nodes.size})"
                            else "BT 켜짐, 폰 노드 없음 → 연결 끊김"
                        )
                    }
                } catch (e: Exception) {
                    WatchAiboLogger.w(TAG, "폰 연결 상태 확인 실패: ${e.message}")
                    // 예외 발생 시 연결 끊김으로 처리
                    if (_isPhoneConnected.value) {
                        _isPhoneConnected.value = false
                        WatchAiboLogger.i(TAG, "폰 연결 끊김 (예외)")
                    }
                }
                delay(POLLING_INTERVAL_MS)
            }
        }
    }
}

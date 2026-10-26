package com.watchaibo.phone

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
 * 폰 연결 상태를 2초 간격으로 폴링하여 StateFlow로 노출하는 싱글톤.
 *
 * ⚠️ 판정 기준은 오직 `Node.isNearby` 다.
 * - `connectedNodes` 는 Wi-Fi/클라우드 릴레이로도 노드가 보이므로 "노드 존재"만으로는 부족하다.
 * - `Node.isNearby` 는 공식 문서상 "직접 Bluetooth 로 연결된 노드"만 true 이다.
 *   ref: https://developers.google.com/android/reference/com/google/android/gms/wearable/Node
 * - 이전 구현의 `BluetoothManager.getConnectionState(device, GATT)` 는 BLE 프로파일만 검사하므로
 *   Classic BT 로 연결된 Wear 링크를 미연결로 오판했다(실측: BT CONNECTED 인데 false).
 *
 * 권한: Wearable API 만 사용하므로 BLUETOOTH_CONNECT 등 런타임 권한이 필요 없다.
 */
object PhoneConnectionManager {

    private const val TAG = "PhoneConnectionManager"
    private const val POLLING_INTERVAL_MS = 2000L

    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected: StateFlow<Boolean> = _isPhoneConnected.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initialized = false

    /**
     * NodeClient 폴링을 시작한다. 중복 호출 시 무시된다.
     */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        WatchAiboLogger.i(TAG, "PhoneConnectionManager 초기화 (판정 기준: Node.isNearby)")

        val nodeClient = Wearable.getNodeClient(context.applicationContext)

        scope.launch {
            while (true) {
                try {
                    val nodes = nodeClient.connectedNodes.await()
                    val nearbyCount = nodes.count { it.isNearby }
                    val connected = PhoneLinkDecision.isPhoneConnected(
                        nodeCount = nodes.size,
                        anyNodeNearby = nearbyCount > 0
                    )

                    WatchAiboLogger.d(
                        TAG,
                        "poll: nodes=${nodes.size}, nearby=$nearbyCount, connected=$connected"
                    )

                    val previous = _isPhoneConnected.value
                    if (connected != previous) {
                        _isPhoneConnected.value = connected
                        WatchAiboLogger.i(
                            TAG,
                            if (connected) "폰 연결됨 (nearby=$nearbyCount/${nodes.size})"
                            else "폰 미연결 (nearby=0/${nodes.size})"
                        )
                    }
                } catch (e: Exception) {
                    WatchAiboLogger.w(TAG, "폰 연결 상태 확인 실패: ${e.message}")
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

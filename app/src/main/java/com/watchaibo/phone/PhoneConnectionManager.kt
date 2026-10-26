package com.watchaibo.phone

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
 *
 * ⚠️ 중요: Wear Data Layer 의 connectedNodes 는 **Wi-Fi/클라우드 동기화로도 노드가 보인다.**
 * 따라서 "노드가 보인다"만으로 연결됨을 판정하면, 사용자가 BT 를 끊어도 계속 연결로 남는다.
 * → BT 링크(bonded device isConnected)까지 확인해 실제 블루투스 단절을 감지한다.
 * BT 상태를 읽을 권한이 없으면(null) 기존처럼 노드 기준으로만 판정한다.
 */
object PhoneConnectionManager {

    private const val TAG = "PhoneConnectionManager"
    private const val POLLING_INTERVAL_MS = 5000L

    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected: StateFlow<Boolean> = _isPhoneConnected.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initialized = false

    /**
     * NodeClient + BT 링크 상태 폴링을 시작한다.
     * 중복 호출 시 무시된다.
     */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        WatchAiboLogger.i(TAG, "PhoneConnectionManager 초기화")

        val appContext = context.applicationContext
        val nodeClient = Wearable.getNodeClient(appContext)
        val btAdapter = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

        scope.launch {
            while (true) {
                try {
                    val nodes = nodeClient.connectedNodes.await()
                    val adapterOn = isAdapterOn(btAdapter)
                    val btLinked = isBluetoothLinked(appContext, btAdapter)

                    val reachable = nodes.isNotEmpty()
                    // BT 링크가 명확히 끊겼으면(false) 미연결로 판정한다.
                    val connected = reachable && btLinked != false

                    WatchAiboLogger.d(
                        TAG,
                        "poll: nodes=${nodes.size}, adapterOn=$adapterOn, btLinked=$btLinked, connected=$connected"
                    )

                    // BT OFF 상태에서도 노드가 보일 수 있으므로 별도로 기록한다.
                    if (reachable && btLinked == false && adapterOn == true) {
                        WatchAiboLogger.i(TAG, "BT 링크 끊김(노드는 Wi-Fi/클라우드로 보임) → 폰 미연결 처리")
                    }

                    val previous = _isPhoneConnected.value
                    if (connected != previous) {
                        _isPhoneConnected.value = connected
                        WatchAiboLogger.i(
                            TAG,
                            if (connected) "BT 연결됨 — 폰 감지 (nodes=${nodes.size})"
                            else "BT 끊김 → 폰 미연결 (nodes=${nodes.size}, btLinked=$btLinked)"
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

    /** BT 어댑터 전원 상태. 권한 없으면 null. */
    private fun isAdapterOn(adapter: BluetoothAdapter?): Boolean? {
        return try {
            adapter?.isEnabled
        } catch (e: SecurityException) {
            WatchAiboLogger.w(TAG, "BT 어댑터 상태 조회 불가: ${e.message}")
            null
        }
    }

    /**
     * 실제 블루투스 링크(페어링된 기기와 연결) 여부.
     * @return true 연결됨 / false 끊김 / null 권한 없음
     */
    private fun isBluetoothLinked(context: Context, adapter: BluetoothAdapter?): Boolean? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        return try {
            val bonded = adapter?.bondedDevices ?: emptySet()
            if (bonded.isEmpty()) {
                false
            } else {
                val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                bonded.any { device ->
                    manager?.getConnectionState(device, BluetoothProfile.GATT) ==
                        BluetoothProfile.STATE_CONNECTED
                }
            }
        } catch (e: SecurityException) {
            WatchAiboLogger.w(TAG, "BT 링크 상태 조회 불가: ${e.message}")
            null
        }
    }
}

package com.watchaibo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.wear.ambient.AmbientLifecycleObserver
import com.watchaibo.ui.RobotEyeScreen
import com.watchaibo.util.WatchAiboLogger

class MainActivity : ComponentActivity() {

    companion object {
        private const val TAG = "MainActivity"
    }

    // Ambient 상태
    private val isAmbient = mutableStateOf(false)
    private val isLowBitAmbient = mutableStateOf(false)
    private val burnInProtectionRequired = mutableStateOf(false)

    // Ambient 라이프사이클 옵저버
    private lateinit var ambientObserver: AmbientLifecycleObserver

    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            WatchAiboLogger.i(TAG, "Ambient 진입 - lowBit=${ambientDetails.deviceHasLowBitAmbient}, burnIn=${ambientDetails.burnInProtectionRequired}")
            isAmbient.value = true
            isLowBitAmbient.value = ambientDetails.deviceHasLowBitAmbient
            burnInProtectionRequired.value = ambientDetails.burnInProtectionRequired
        }

        override fun onExitAmbient() {
            WatchAiboLogger.i(TAG, "Ambient 종료 → Interactive 복귀")
            isAmbient.value = false
        }

        override fun onUpdateAmbient() {
            WatchAiboLogger.d(TAG, "Ambient 업데이트")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchAiboLogger.i(TAG, "onCreate - Watch Aibo 시작")

        ambientObserver = AmbientLifecycleObserver(this, ambientCallback)
        lifecycle.addObserver(ambientObserver)
        WatchAiboLogger.d(TAG, "AmbientLifecycleObserver 등록 완료")

        setContent {
            RobotEyeScreen(
                isAmbient = isAmbient.value,
                isLowBitAmbient = isLowBitAmbient.value,
                burnInProtectionRequired = burnInProtectionRequired.value
            )
        }
        WatchAiboLogger.i(TAG, "setContent 완료 - RobotEyeScreen 로드됨")
    }

    override fun onResume() {
        super.onResume()
        WatchAiboLogger.i(TAG, "onResume - 화면 활성화")
    }

    override fun onPause() {
        super.onPause()
        WatchAiboLogger.i(TAG, "onPause - 화면 비활성화")
    }

    override fun onDestroy() {
        WatchAiboLogger.i(TAG, "onDestroy - Watch Aibo 종료")
        lifecycle.removeObserver(ambientObserver)
        super.onDestroy()
    }
}

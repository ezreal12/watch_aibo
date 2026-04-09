package com.watchaibo

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.wear.ambient.AmbientLifecycleObserver
import com.watchaibo.phone.PhoneConnectionManager
import com.watchaibo.service.KeepAliveService
import com.watchaibo.ui.WatchAiboNavigation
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
        WatchAiboLogger.init(this)
        WatchAiboLogger.i(TAG, "onCreate - Watch Aibo 시작")

        // 화면 꺼짐 방지 - 커스텀 런처이므로 Ambient 모드 대신 FLAG_KEEP_SCREEN_ON 사용
        // (Wear OS에서 Ambient/AOD 진입 시 시스템 워치 페이스가 우리 앱을 덮으므로,
        //  화면을 항상 켜둬서 눈이 항상 보이도록 함. 배터리 절약은 동적 FPS/센서 정책으로 대응)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WatchAiboLogger.d(TAG, "FLAG_KEEP_SCREEN_ON 설정 (Ambient 대신 상시 화면 유지)")

        // KeepAliveService 시작 - 프로세스 생존율 향상 + OngoingActivity
        KeepAliveService.start(this)

        // PhoneConnectionManager 초기화 - 폰 연결 상태 폴링 시작
        PhoneConnectionManager.init(applicationContext)

        ambientObserver = AmbientLifecycleObserver(this, ambientCallback)
        lifecycle.addObserver(ambientObserver)
        WatchAiboLogger.d(TAG, "AmbientLifecycleObserver 등록 완료")

        setContent {
            WatchAiboNavigation(
                isAmbient = isAmbient.value,
                isLowBitAmbient = isLowBitAmbient.value,
                burnInProtectionRequired = burnInProtectionRequired.value
            )
        }
        WatchAiboLogger.i(TAG, "setContent 완료 - WatchAiboNavigation 로드됨")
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
        WatchAiboLogger.shutdown()
        super.onDestroy()
    }
}

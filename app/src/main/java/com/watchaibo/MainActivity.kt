package com.watchaibo

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.watchaibo.ui.RobotEyeScreen
import com.watchaibo.util.WatchAiboLogger

/**
 * Watch Aibo 메인 액티비티.
 *
 * TicWatch Pro 5 (Wear OS) 커스텀 런처의 진입점.
 * 네온 글로우 로봇 눈 화면(RobotEyeScreen)을 전체 화면으로 표시한다.
 *
 * 주요 기능:
 * - 검은 배경 테마 (AMOLED 최적화)
 * - 화면 꺼짐 방지 (FLAG_KEEP_SCREEN_ON)
 * - 라이프사이클 로깅
 */
class MainActivity : ComponentActivity() {

    companion object {
        private const val TAG = "MainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WatchAiboLogger.i(TAG, "onCreate - Watch Aibo 시작")

        // 화면 꺼짐 방지 (WakeLock 대신 FLAG_KEEP_SCREEN_ON 사용)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WatchAiboLogger.d(TAG, "FLAG_KEEP_SCREEN_ON 설정 완료")

        setContent {
            // 검은 배경 + RobotEyeScreen
            RobotEyeScreen()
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
        // FLAG_KEEP_SCREEN_ON 해제
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }
}

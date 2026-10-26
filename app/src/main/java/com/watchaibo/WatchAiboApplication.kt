package com.watchaibo

import android.app.Application
import com.watchaibo.util.WatchAiboLogger

/**
 * 앱 전역 초기화.
 *
 * MainActivity 가 아닌 프로세스 시작 시점에 실행되므로,
 * WearableListenerService(PhoneMessageListener) 같은 백그라운드 컴포넌트도
 * 파일 로그를 남길 수 있다.
 */
class WatchAiboApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        WatchAiboLogger.init(this)
        WatchAiboLogger.i("WatchAiboApp", "Application.onCreate — 파일 로깅 초기화")
    }
}

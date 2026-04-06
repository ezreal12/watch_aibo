package com.watchaibo.watchface

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.watchaibo.service.KeepAliveService
import com.watchaibo.util.WatchAiboLogger

/**
 * 부팅 완료 리시버.
 * 재부팅 후 KeepAliveService를 시작하여 앱 프로세스를 활성화하고,
 * 런처 Activity를 자동으로 전면에 표시한다.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            WatchAiboLogger.i(TAG, "BOOT_COMPLETED 수신 - KeepAliveService 시작")
            KeepAliveService.start(context)
        }
    }
}

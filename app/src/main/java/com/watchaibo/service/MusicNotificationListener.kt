package com.watchaibo.service

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.watchaibo.util.WatchAiboLogger

/**
 * 폰/워치의 미디어 재생을 감지하는 NotificationListenerService.
 *
 * Wear OS 4에서는 설정 UI에 NotificationListenerService 권한 부여 메뉴가 없어
 * ADB로 강제 허용해야 함:
 *   adb shell cmd notification allow_listener com.watchaibo/.service.MusicNotificationListener
 *
 * BluetoothMediaBrowserService가 폰 BT 음악 재생 시 워치에 MediaSession을 생성하므로,
 * MediaSessionManager.getActiveSessions()로 PlaybackState.STATE_PLAYING을 감지할 수 있다.
 */
class MusicNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "MusicListener"

        /** 음악 재생 중 여부 (외부에서 참조) */
        @Volatile
        var isMusicPlaying: Boolean = false
            private set

        /** 현재 재생 중인 트랙 제목 (옵션) */
        @Volatile
        var currentTrackTitle: String? = null
            private set

        /** 서비스 활성화 여부 */
        @Volatile
        var isServiceConnected: Boolean = false
            private set

        /** 강제 상태 갱신 요청 (RobotEyeScreen에서 호출 가능) */
        private var instance: MusicNotificationListener? = null

        fun refreshState() {
            instance?.checkActiveSessions()
        }
    }

    private var mediaSessionManager: MediaSessionManager? = null
    private var componentName: ComponentName? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            onActiveSessionsChanged(controllers)
        }

    // 각 MediaController에 등록할 콜백 (재생 상태 변경 실시간 감지)
    private val controllerCallbacks = mutableMapOf<MediaController, MediaController.Callback>()

    override fun onCreate() {
        super.onCreate()
        WatchAiboLogger.i(TAG, "서비스 생성")
        instance = this
        componentName = ComponentName(this, MusicNotificationListener::class.java)
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isServiceConnected = true
        WatchAiboLogger.i(TAG, "NotificationListener 연결됨 — MediaSession 모니터링 시작")

        try {
            mediaSessionManager?.addOnActiveSessionsChangedListener(
                sessionsChangedListener, componentName
            )
            checkActiveSessions()
        } catch (e: SecurityException) {
            WatchAiboLogger.e(TAG, "MediaSession 접근 권한 없음", e)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isServiceConnected = false
        isMusicPlaying = false
        instance = null
        unregisterAllControllerCallbacks()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {}
        WatchAiboLogger.i(TAG, "NotificationListener 연결 해제")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // 미디어 알림이 올 때도 세션 체크
        checkActiveSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        checkActiveSessions()
    }

    private fun onActiveSessionsChanged(controllers: List<MediaController>?) {
        WatchAiboLogger.d(TAG, "활성 세션 변경: ${controllers?.size ?: 0}개")
        updateControllerCallbacks(controllers)
        evaluatePlaybackState(controllers)
    }

    fun checkActiveSessions() {
        try {
            val controllers = mediaSessionManager?.getActiveSessions(componentName)
            updateControllerCallbacks(controllers)
            evaluatePlaybackState(controllers)
        } catch (e: SecurityException) {
            WatchAiboLogger.e(TAG, "getActiveSessions 실패", e)
        }
    }

    private fun evaluatePlaybackState(controllers: List<MediaController>?) {
        var foundPlaying = false
        var trackTitle: String? = null

        controllers?.forEach { controller ->
            val state = controller.playbackState
            if (state != null && state.state == PlaybackState.STATE_PLAYING) {
                foundPlaying = true
                trackTitle = controller.metadata
                    ?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
            }
        }

        val wasPlaying = isMusicPlaying
        isMusicPlaying = foundPlaying
        currentTrackTitle = trackTitle

        if (foundPlaying != wasPlaying) {
            WatchAiboLogger.i(TAG,
                if (foundPlaying) "음악 재생 감지: ${trackTitle ?: "제목 없음"}"
                else "음악 정지 감지"
            )
        }
    }

    private fun updateControllerCallbacks(controllers: List<MediaController>?) {
        // 기존 콜백 해제
        unregisterAllControllerCallbacks()

        // 새로운 콜백 등록
        controllers?.forEach { controller ->
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    checkActiveSessions()
                }
                override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                    checkActiveSessions()
                }
            }
            controller.registerCallback(callback)
            controllerCallbacks[controller] = callback
        }
    }

    private fun unregisterAllControllerCallbacks() {
        controllerCallbacks.forEach { (controller, callback) ->
            try { controller.unregisterCallback(callback) } catch (_: Exception) {}
        }
        controllerCallbacks.clear()
    }

    override fun onDestroy() {
        instance = null
        isServiceConnected = false
        unregisterAllControllerCallbacks()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {}
        WatchAiboLogger.i(TAG, "서비스 종료")
        super.onDestroy()
    }
}

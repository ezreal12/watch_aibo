# Android MediaSession 음악 재생 감지 - Wear OS 가이드

## 핵심 방법: NotificationListenerService + MediaSessionManager

### 권한 요구사항
- `MEDIA_CONTENT_CONTROL` 권한 (시스템 앱 전용) 또는
- `NotificationListenerService` 활성화 (사용자가 설정에서 수동 허용 필요)
- Wear OS 4 (Android 13)에서는 `POST_NOTIFICATIONS` 런타임 권한도 별도 필요

### 구현 패턴 (Kotlin)
```kotlin
class MusicNotificationListener : NotificationListenerService() {
    private lateinit var mediaSessionManager: MediaSessionManager
    private var mediaController: MediaController? = null

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(playbackState: PlaybackState?) {
            when (playbackState?.state) {
                PlaybackState.STATE_PLAYING -> { /* 음악 재생 중 감지 */ }
                PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED -> { /* 정지 감지 */ }
            }
        }
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            // 트랙 제목, 아티스트 등 메타데이터 변경 감지
        }
    }

    override fun onCreate() {
        mediaSessionManager = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
    }

    override fun onListenerConnected() {
        mediaSessionManager.addOnActiveSessionsChangedListener(
            { controllers -> registerActiveController(controllers) },
            ComponentName(this, MusicNotificationListener::class.java)
        )
    }

    private fun registerActiveController(controllers: List<MediaController>?) {
        controllers?.firstOrNull()?.let { controller ->
            mediaController?.unregisterCallback(mediaControllerCallback)
            mediaController = controller
            controller.registerCallback(mediaControllerCallback)
        }
    }
}
```

### AndroidManifest 설정
```xml
<service android:name=".service.MusicNotificationListener"
    android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
    android:exported="false">
    <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
    </intent-filter>
</service>
```

### Wear OS 제약사항
- NotificationListenerService는 사용자가 **설정 > 앱 > 특별한 앱 액세스 > 알림 접근**에서 수동 허용 필요
- ADB로 강제 허용 가능: `adb shell cmd notification allow_listener com.watchaibo/.service.MusicNotificationListener`
- Visualizer(FFT/파형 데이터)는 `RECORD_AUDIO` 권한 + 오디오 세션 ID 필요 → 다른 앱의 오디오 세션에 접근 어려움
- Wear OS에서는 보통 BT 헤드폰으로 음악 재생 → 워치 자체에는 오디오 출력 없을 수 있음
- 실시간 FFT 데이터 없이 "가짜 비트" 시뮬레이션이 현실적 대안

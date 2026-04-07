# Wear OS 음악 감지: AudioManager vs MediaSessionManager

## 핵심 결론
- `AudioManager.isMusicActive()` = 워치 **로컬** 오디오만 감지. 폰 BT 음악은 false 반환.
- AOSP 소스: `isMusicActive()` → `AudioSystem.isStreamActive(STREAM_MUSIC, 0)` → 로컬 오디오 트랙만 확인.
- 폰 BT 음악 감지에는 `MediaSessionManager.getActiveSessions()` + `NotificationListenerService` 필요.

## BluetoothMediaBrowserService
- 폰이 BT AVRCP로 연결되면 워치에 `com.android.bluetooth/BluetoothMediaBrowserService` MediaSession 생성됨.
- `dumpsys media_session`으로 확인 가능.
- 이 세션의 PlaybackState.STATE_PLAYING으로 음악 재생 감지 가능.

## NotificationListenerService on Wear OS 4
- Wear OS 4 설정에 NotificationListenerService 권한 UI 없음.
- ADB로 강제 허용: `adb shell cmd notification allow_listener com.watchaibo/.service.MusicNotificationListener`
- Stack Overflow 확인됨 (2023년 답변).

## 미디어 오버레이 앱
- `com.google.android.wearable.media.sessions` = 폰 MediaSession 감지 시 자동 포그라운드.
- ADB 비활성화: `adb shell pm disable-user --user 0 com.google.android.wearable.media.sessions`

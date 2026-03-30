# Wear OS 미디어 컨트롤 UI가 커스텀 런처를 덮는 문제 방지 리서치

> **작성일**: 2026-03-27
> **대상 디바이스**: TicWatch Pro 5 Enduro (Wear OS 4, Android 13, API 33)
> **관련 앱**: Watch Aibo (커스텀 런처)

---

## 목차

1. [문제 정의](#1-문제-정의)
2. [Wear OS 미디어 컨트롤 동작 방식 분석](#2-wear-os-미디어-컨트롤-동작-방식-분석)
3. [해결 방법별 상세 분석](#3-해결-방법별-상세-분석)
   - [방법 1: ADB로 Media Controls 앱 비활성화](#방법-1-adb로-media-controls-앱-비활성화-가장-쉬움)
   - [방법 2: Auto-launch Media Controls 설정 비활성화](#방법-2-auto-launch-media-controls-설정-비활성화)
   - [방법 3: NotificationListenerService로 미디어 알림 가로채기](#방법-3-notificationlistenerservice로-미디어-알림-가로채기)
   - [방법 4: 커스텀 런처 Activity 설정 강화](#방법-4-커스텀-런처-activity-설정-강화)
   - [방법 5: 포그라운드 서비스 + moveTaskToFront()](#방법-5-포그라운드-서비스--movetasktofront)
   - [방법 6: MediaSession 자체 구현 (미디어 흡수)](#방법-6-mediasession-자체-구현-미디어-흡수)
   - [방법 7: Ongoing Activity API 우선순위 확보](#방법-7-ongoing-activity-api-우선순위-확보)
   - [방법 8: TYPE_APPLICATION_OVERLAY 윈도우](#방법-8-type_application_overlay-윈도우)
4. [비교 요약 테이블](#4-비교-요약-테이블)
5. [최종 추천 전략](#5-최종-추천-전략)
6. [구현 로드맵](#6-구현-로드맵)
7. [참고 자료](#7-참고-자료)

---

## 1. 문제 정의

### 현재 상황
- Watch Aibo 앱이 커스텀 런처(`android.intent.category.HOME`)로 동작 중
- `launchMode="singleTask"`, `clearTaskOnLaunch="true"`, `stateNotNeeded="true"` 설정됨
- `taskAffinity=""` 설정으로 독립 태스크 운영
- `FLAG_KEEP_SCREEN_ON`으로 항상 화면 표시

### 문제 현상
스마트폰에서 블루투스로 음악을 재생하면 워치에 **미디어 컨트롤 UI**가 자동으로 포그라운드에 올라와 Watch Aibo의 로봇 눈 화면을 덮어씀.

### 문제의 근본 원인
Wear OS의 **"Media Controls" 시스템 앱**(`com.google.android.wearable.media.sessions`)이 폰의 `MediaSession`을 감지하고 자동으로 미디어 컨트롤 Activity를 실행함.

---

## 2. Wear OS 미디어 컨트롤 동작 방식 분석

### 2.1 미디어 컨트롤의 정체

Wear OS의 미디어 컨트롤은 **별도의 시스템 앱**임:

| 항목 | 값 |
|------|-----|
| **앱 이름** | Media Controls (Wear OS) |
| **패키지명** | `com.google.android.wearable.media.sessions` |
| **개발사** | Google LLC |
| **최소 API** | Android 13 (API 33) |
| **최신 버전** | 1.8.86.745532156 (2025-05-22 기준) |

### 2.2 동작 메커니즘

```
[폰] 음악 앱 재생 시작
  → MediaSession 생성/활성화
  → BT AVRCP 프로토콜로 세션 정보 워치에 전달

[워치] Wear OS 시스템
  → MediaSessionManager가 원격 MediaSession 감지
  → com.google.android.wearable.media.sessions 앱에 알림
  → "Auto-launch media controls" 설정이 켜져있으면 자동으로 Activity 시작
  → 미디어 컨트롤 UI가 포그라운드로 올라옴
  → 동시에 Ongoing Activity 아이콘이 워치페이스/런처에 표시됨
```

### 2.3 Ongoing Activity와의 관계

Wear OS는 **미디어 앱에 대해 자동으로 Ongoing Activity를 생성**함 (개발자 문서 확인):

> "Wear creates ongoing activities automatically for media apps."
> -- [Android Developers: Display ongoing activities](https://developer.android.com/training/wearables/notifications/ongoing-activity)

미디어 재생 시 다음이 발생:
1. **Ongoing Notification** 생성 (`MediaStyleNotificationHelper.MediaStyle`)
2. **Ongoing Activity** 자동 생성 (워치페이스에 아이콘 표시)
3. **Auto-launch 설정**이 켜져있으면 미디어 컨트롤 Activity가 자동 실행

### 2.4 "Auto-launch media controls" 설정

워치 설정 경로: `Settings > General > Auto-launch media controls`

이 설정이 **켜져있으면** 미디어 세션 감지 시 자동으로 미디어 컨트롤 화면이 포그라운드로 올라옴.
**꺼져있으면** Ongoing Activity 아이콘만 표시되고, 사용자가 탭해야 미디어 컨트롤이 열림.

---

## 3. 해결 방법별 상세 분석

---

### 방법 1: ADB로 Media Controls 앱 비활성화 (가장 쉬움)

#### 개요
미디어 컨트롤 시스템 앱 자체를 ADB로 비활성화하여 근본적으로 차단.

#### 구현 방법

```bash
# Media Controls 앱 비활성화
adb -s <DEVICE> shell pm disable-user --user 0 com.google.android.wearable.media.sessions

# 확인
adb -s <DEVICE> shell pm list packages -d | grep media

# 복원 시
adb -s <DEVICE> shell pm enable --user 0 com.google.android.wearable.media.sessions
```

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| BT 오디오 라우팅 | **영향 없음** - 오디오 라우팅은 BT A2DP/HFP 프로토콜 레벨에서 처리 |
| 폰 음악 제어 | **불가** - 워치에서 폰 음악 컨트롤 불가 (재생/일시정지/스킵 등) |
| 워치 자체 음악 앱 | **영향 있음** - 워치에 설치된 Spotify 등의 미디어 컨트롤도 비활성화될 수 있음 |
| 시스템 안정성 | **양호** - pm disable-user는 사용자 레벨 비활성화이므로 시스템 영향 최소 |
| 재부팅 시 | **유지됨** - pm disable-user 설정은 재부팅 후에도 유지 |

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O (확인됨, Reddit/XDA 사용자 검증) |
| **구현 복잡도** | 매우 낮음 (ADB 명령 1줄) |
| **위험도** | 낮음 (복원 가능) |
| **효과** | 완벽 (근본적 차단) |
| **사용자 경험** | 워치에서 음악 제어 불가가 단점 |

#### 결론
Watch Aibo가 음악 제어 기능을 필요로 하지 않는다면 **가장 간단하고 확실한 해결책**. 나중에 우리 앱 내에서 자체 미디어 컨트롤을 구현할 때까지 임시 방편으로도 적합.

---

### 방법 2: Auto-launch Media Controls 설정 비활성화

#### 개요
워치의 "Auto-launch media controls" 설정을 끄면, 미디어 재생 시 자동으로 포그라운드에 올라오지 않음.

#### 구현 방법

**수동 설정:**
```
워치 Settings > General > Auto-launch media controls > OFF
```

**ADB로 설정 (추정 - 정확한 키는 워치에서 확인 필요):**
```bash
# 설정 키 확인
adb -s <DEVICE> shell settings list secure | grep -i media
adb -s <DEVICE> shell settings list global | grep -i media
adb -s <DEVICE> shell settings list system | grep -i media

# auto_launch_media_controls 또는 유사 키를 0으로 설정
adb -s <DEVICE> shell settings put secure auto_launch_media_controls 0
```

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| 자동 실행 | **차단됨** - 미디어 재생 시 자동으로 화면 안 뜸 |
| 수동 접근 | **가능** - Ongoing Activity 아이콘 탭으로 여전히 미디어 컨트롤 접근 가능 |
| BT 오디오 | **영향 없음** |
| 알려진 버그 | Reddit 보고: 이 설정이 **자동으로 다시 켜지는 버그** 존재 |

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O |
| **구현 복잡도** | 매우 낮음 |
| **위험도** | 없음 |
| **효과** | 부분적 (자동 실행만 차단, 사용자가 아이콘 탭 시 여전히 열림) |
| **사용자 경험** | 좋음 (필요시 수동 접근 가능) |
| **신뢰성** | 낮음 (자동 재활성화 버그 보고됨) |

#### 결론
가장 안전하지만, **설정이 자동으로 다시 켜지는 버그**가 보고되어 완전한 해결책이 아님. 방법 1과 조합하여 사용 권장.

---

### 방법 3: NotificationListenerService로 미디어 알림 가로채기

#### 개요
`NotificationListenerService`를 구현하여 미디어 관련 알림을 감지하고 자동으로 dismiss 처리.

#### 구현 방법

**1. Service 구현:**
```kotlin
class MediaNotificationBlocker : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // 미디어 컨트롤 패키지의 알림 차단
        if (sbn.packageName == "com.google.android.wearable.media.sessions") {
            cancelNotification(sbn.key)
            return
        }

        // 또는 미디어 스타일 알림 전체 차단
        val notification = sbn.notification
        if (notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            cancelNotification(sbn.key)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // 필요 시 처리
    }
}
```

**2. AndroidManifest.xml 선언:**
```xml
<service
    android:name=".MediaNotificationBlocker"
    android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
    android:exported="false">
    <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
    </intent-filter>
</service>
```

**3. ADB로 권한 부여 (사용자 설정 화면 접근 불가 시):**
```bash
# NotificationListenerService 활성화
adb -s <DEVICE> shell settings put secure enabled_notification_listeners \
  com.example.watchaibo/.MediaNotificationBlocker

# 기존 값에 추가할 경우 (기존 리스너 유지)
adb -s <DEVICE> shell settings get secure enabled_notification_listeners
# 기존값:com.example.watchaibo/.MediaNotificationBlocker 형태로 append
```

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| 미디어 알림 | **차단됨** - Ongoing Activity 알림도 함께 차단 |
| 미디어 UI 자동 실행 | **부분 차단** - 알림 기반 실행은 차단되나, Activity 직접 실행은 차단 불가 |
| 다른 알림 | **영향 없음** - 패키지 필터링으로 미디어만 차단 |
| 배터리 | **미미한 영향** - Service가 상시 실행 |
| 권한 | **특수 권한 필요** - 설정 앱 또는 ADB로 부여 필수 |

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O (Android 4.3+, API 18+) |
| **구현 복잡도** | 중간 |
| **위험도** | 낮음 |
| **효과** | 중간 (알림만 차단, Activity 직접 실행 시 무력) |
| **사용자 경험** | 유연함 (선택적 차단 가능) |

#### 결론
알림 레벨에서의 차단이므로 완벽하지 않음. 하지만 **자체 미디어 컨트롤 UI 구현 시 알림 정보를 가로채서 활용**하는 용도로는 매우 유용. 방법 6과 조합 시 효과적.

---

### 방법 4: 커스텀 런처 Activity 설정 강화

#### 개요
현재 AndroidManifest.xml 설정을 더 강화하여 다른 앱이 포그라운드를 가져가기 어렵게 만듦.

#### 현재 설정 (Watch Aibo)
```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:launchMode="singleTask"
    android:clearTaskOnLaunch="true"
    android:stateNotNeeded="true"
    android:taskAffinity=""
    android:excludeFromRecents="true">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.HOME" />
        <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
</activity>
```

#### 추가 가능한 설정

```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:launchMode="singleInstance"    <!-- singleTask → singleInstance 변경 검토 -->
    android:clearTaskOnLaunch="true"
    android:stateNotNeeded="true"
    android:taskAffinity=""
    android:excludeFromRecents="true"
    android:showWhenLocked="true"          <!-- 추가: 잠금화면 위에 표시 -->
    android:turnScreenOn="true"            <!-- 추가: 화면 자동 켜기 -->
    android:windowSoftInputMode="stateAlwaysHidden">
```

#### singleTask vs singleInstance

| 속성 | singleTask | singleInstance |
|------|-----------|---------------|
| 태스크 | 같은 affinity의 기존 태스크 사용 | 항상 별도 태스크, 다른 Activity 불가 |
| 다른 앱 실행 | 같은 태스크에 push 가능 | 새 태스크 강제 생성 |
| 홈 버튼 | 태스크 복귀 | 태스크 복귀 |

> **주의**: `singleInstance`로 변경하면 다른 앱 실행 후 복귀가 부자연스러워질 수 있음. 커스텀 런처에서는 `singleTask`가 더 적합.

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O (부분적) |
| **구현 복잡도** | 매우 낮음 |
| **위험도** | 낮음 |
| **효과** | 낮음 (미디어 컨트롤 앱은 별도 태스크로 실행되므로 이 설정으로 차단 불가) |
| **사용자 경험** | singleInstance 사용 시 다른 앱 전환이 불편해질 수 있음 |

#### 결론
현재 설정은 이미 적절함. **Activity 설정만으로는 다른 앱의 포그라운드 전환을 차단할 수 없음**. 보조적 수단일 뿐.

---

### 방법 5: 포그라운드 서비스 + moveTaskToFront()

#### 개요
포그라운드 서비스에서 주기적으로 또는 이벤트 기반으로 `moveTaskToFront()`를 호출하여 우리 앱을 최상위로 유지.

#### 구현 방법

```kotlin
class KeepForegroundService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val checkInterval = 1000L // 1초마다 체크

    private val keepForegroundRunnable = object : Runnable {
        override fun run() {
            bringAppToFront()
            handler.postDelayed(this, checkInterval)
        }
    }

    private fun bringAppToFront() {
        val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val tasks = activityManager.appTasks

        // 우리 태스크가 최상위가 아니면 가져오기
        tasks.firstOrNull()?.moveToFront()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification())
        handler.post(keepForegroundRunnable)
        return START_STICKY
    }

    // ...
}
```

#### 대안: ActivityLifecycleCallbacks 활용

```kotlin
class WatchAiboApp : Application() {

    override fun onCreate() {
        super.onCreate()

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityPaused(activity: Activity) {
                // 우리 앱이 백그라운드로 가면 즉시 복귀
                if (activity is MainActivity) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                        am.appTasks.firstOrNull()?.moveToFront()
                    }, 100) // 100ms 딜레이
                }
            }
            // ... 다른 콜백
        })
    }
}
```

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| 배터리 | **부정적** - 주기적 체크로 배터리 소모 증가 |
| UX | **부정적** - 다른 앱 사용이 불가능해짐 (항상 Watch Aibo로 돌아옴) |
| 시스템 | **경고** - Android가 배터리 최적화로 서비스를 kill할 수 있음 |
| 실효성 | **불확실** - 미디어 컨트롤이 먼저 열리고 우리 앱이 덮을 때 깜빡임 발생 |

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O (기술적으로 가능) |
| **구현 복잡도** | 중간 |
| **위험도** | 중간 (배터리, UX 영향) |
| **효과** | 중간 (깜빡임 발생 가능) |
| **사용자 경험** | 나쁨 (다른 앱 사용 차단됨) |

#### 결론
**비추천**. 사용자가 다른 앱을 사용할 수 없게 되고, 화면 깜빡임이 발생. 키오스크 모드처럼 동작하게 되어 일반 사용에 부적합.

---

### 방법 6: MediaSession 자체 구현 (미디어 흡수)

#### 개요
Watch Aibo 앱 내에서 `MediaSessionManager`를 사용하여 원격 미디어 세션을 감지하고, 자체 미디어 컨트롤 UI를 로봇 눈 화면 위에 오버레이로 표시. Media Controls 앱은 비활성화.

#### 구현 방법

**1. 원격 MediaSession 감지:**
```kotlin
class MediaSessionTracker(private val context: Context) {

    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        controllers?.let { handleActiveSessions(it) }
    }

    fun startTracking(notificationListenerComponent: ComponentName) {
        mediaSessionManager.addOnActiveSessionsChangedListener(
            sessionListener,
            notificationListenerComponent
        )
        // 현재 활성 세션도 확인
        val activeSessions = mediaSessionManager.getActiveSessions(notificationListenerComponent)
        handleActiveSessions(activeSessions)
    }

    private fun handleActiveSessions(controllers: List<MediaController>) {
        val activeController = controllers.firstOrNull()
        if (activeController != null) {
            // 미디어 재생 중 - 미니 컨트롤 표시
            val metadata = activeController.metadata
            val playbackState = activeController.playbackState

            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING

            // UI 업데이트 이벤트 발행
            MediaControlEvent.emit(MediaInfo(title, artist, isPlaying, activeController))
        } else {
            // 미디어 없음 - 컨트롤 숨기기
            MediaControlEvent.emit(null)
        }
    }

    fun stopTracking() {
        mediaSessionManager.removeOnActiveSessionsChangedListener(sessionListener)
    }
}
```

**2. 자체 미디어 컨트롤 UI (로봇 눈 화면 내):**
```kotlin
@Composable
fun RobotEyeScreen(/* ... */) {
    Box(modifier = Modifier.fillMaxSize()) {
        // 기존 로봇 눈 렌더링
        RobotEyeCanvas(/* ... */)

        // 미디어 재생 중이면 하단에 미니 컨트롤 표시
        val mediaInfo by mediaControlState.collectAsState()
        if (mediaInfo != null) {
            MiniMediaControl(
                mediaInfo = mediaInfo!!,
                modifier = Modifier.align(Alignment.BottomCenter),
                onPlayPause = {
                    mediaInfo?.controller?.transportControls?.let {
                        if (mediaInfo!!.isPlaying) it.pause() else it.play()
                    }
                },
                onNext = { mediaInfo?.controller?.transportControls?.skipToNext() },
                onPrevious = { mediaInfo?.controller?.transportControls?.skipToPrevious() }
            )
        }
    }
}
```

**3. 필요 권한:**
- `NotificationListenerService` 권한 (MediaSessionManager.getActiveSessions에 필요)
- ADB로 부여: `settings put secure enabled_notification_listeners ...`

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| 음악 제어 | **완전 대체** - 우리 앱 내에서 모든 미디어 컨트롤 가능 |
| UX | **향상** - 로봇 눈 화면을 유지하면서 미디어 정보 표시 |
| 배터리 | **미미한 영향** - 이벤트 기반이므로 폴링 없음 |
| 복잡도 | **높음** - MediaSession API 이해와 UI 구현 필요 |

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O |
| **구현 복잡도** | 높음 |
| **위험도** | 낮음 |
| **효과** | 완벽 (방법 1과 조합 시) |
| **사용자 경험** | 최상 (로봇 눈 + 미디어 컨트롤 통합) |

#### 결론
**장기적 최선의 해결책**. 방법 1(Media Controls 앱 비활성화)과 조합하여:
1. 기본 Media Controls 앱을 비활성화
2. Watch Aibo 내에서 자체 미디어 컨트롤 제공

이렇게 하면 사용자는 로봇 눈 화면을 유지하면서도 음악 제어가 가능.

---

### 방법 7: Ongoing Activity API 우선순위 확보

#### 개요
Watch Aibo도 자체 Ongoing Activity를 등록하여 시스템 내 우선순위를 확보.

#### 구현 방법

```kotlin
// Foreground Service에서 Ongoing Activity 생성
val ongoingActivity = OngoingActivity.Builder(
    applicationContext,
    NOTIFICATION_ID,
    notificationBuilder
)
    .setStaticIcon(Icon.createWithResource(this, R.drawable.ic_robot_eye))
    .setTouchIntent(activityPendingIntent)
    .setCategory(NotificationCompat.CATEGORY_SERVICE)
    .build()

ongoingActivity.apply(applicationContext)
```

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| 포그라운드 유지 | **간접적 도움** - Ongoing Activity가 있으면 시스템이 앱을 덜 kill |
| 미디어 UI 차단 | **불가** - Ongoing Activity는 우선순위 시스템이 아님, 미디어 앱의 포그라운드 전환을 차단하지 않음 |
| 워치페이스 | **표시** - 워치페이스 화면에 Watch Aibo 아이콘 표시 |

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | O |
| **구현 복잡도** | 낮음 |
| **위험도** | 없음 |
| **효과** | 낮음 (미디어 UI 차단 불가) |
| **사용자 경험** | 양호 (앱 복귀 아이콘 제공) |

#### 결론
미디어 UI 차단 목적으로는 효과 없음. 다만 **앱 생존성 향상과 사용자 복귀 편의성**을 위해 별도로 구현 가치 있음.

---

### 방법 8: TYPE_APPLICATION_OVERLAY 윈도우

#### 개요
`TYPE_APPLICATION_OVERLAY` 윈도우를 사용하여 다른 앱 위에 항상 표시되는 오버레이 생성.

#### 구현 방법

```kotlin
// SYSTEM_ALERT_WINDOW 권한 필요
val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
val params = WindowManager.LayoutParams(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
    PixelFormat.TRANSLUCENT
)

val overlayView = // 로봇 눈 뷰 생성
windowManager.addView(overlayView, params)
```

#### 부작용 분석
| 항목 | 영향 |
|------|------|
| **Wear OS 제약** | 🔴 **심각** - Wear OS에서 SYSTEM_ALERT_WINDOW 권한을 일반 앱에 부여하기 어려움 |
| **Overlay 경고** | 🔴 **심각** - Wear OS 3/4에서 오버레이 사용 시 영구 경고 알림 표시 (Bubble Cloud 개발자 확인) |
| 터치 처리 | **복잡** - 오버레이가 터치 이벤트를 가로채는 문제 |
| 성능 | **부정적** - 추가 윈도우 레이어로 렌더링 부하 |
| Google Play | 🔴 **위험** - SYSTEM_ALERT_WINDOW 사용 앱은 Play Store 심사에서 제한 |

#### TicWatch 특수 상황

Bubble Cloud 개발자의 확인에 따르면:
> "Mobvoi TicWatch Pro 5는 오버레이 경고 알림을 숨길 수 있는 설정을 유지하고 있음. Pixel Watch와 Samsung Galaxy Watch는 이를 차단."

따라서 TicWatch Pro 5 Enduro에서는 오버레이 경고를 숨길 수 있을 가능성이 있지만, 그래도 **추천하지 않는 방법**.

#### 평가

| 항목 | 평가 |
|------|------|
| **가능 여부** | 제한적 (권한 부여 어려움) |
| **구현 복잡도** | 높음 |
| **위험도** | 높음 (영구 경고 알림, Play Store 심사) |
| **효과** | 높음 (모든 앱 위에 표시) |
| **사용자 경험** | 나쁨 (경고 알림, 터치 문제) |

#### 결론
**비추천**. Wear OS에서 오버레이는 근본적으로 좋지 않은 접근. 영구 경고 알림과 Play Store 심사 문제로 실용적이지 않음.

---

## 4. 비교 요약 테이블

| 방법 | 가능 | 효과 | 복잡도 | 위험도 | UX | 추천 |
|------|:----:|:----:|:------:|:------:|:---:|:----:|
| **1. ADB pm disable** | O | 완벽 | 매우 낮음 | 낮음 | 음악제어불가 | **1순위 (즉시)** |
| **2. Auto-launch OFF** | O | 부분 | 매우 낮음 | 없음 | 좋음 | **2순위 (보조)** |
| **3. NotificationListener** | O | 중간 | 중간 | 낮음 | 유연 | 3순위 (방법6 전제) |
| **4. Activity 설정 강화** | O | 낮음 | 매우 낮음 | 낮음 | 무영향 | 보조적 |
| **5. moveTaskToFront** | O | 중간 | 중간 | 중간 | 나쁨 | 비추천 |
| **6. MediaSession 자체구현** | O | 완벽 | 높음 | 낮음 | 최상 | **최종 목표** |
| **7. Ongoing Activity** | O | 낮음 | 낮음 | 없음 | 양호 | 보조적 |
| **8. Overlay 윈도우** | 제한 | 높음 | 높음 | 높음 | 나쁨 | 비추천 |

---

## 5. 최종 추천 전략

### Phase 1: 즉시 적용 (개발 0시간)

**방법 1 + 방법 2 조합**

```bash
# 1. Media Controls 앱 비활성화
adb -s <DEVICE> shell pm disable-user --user 0 com.google.android.wearable.media.sessions

# 2. Auto-launch 설정도 끄기 (방어적)
# 워치 Settings > General > Auto-launch media controls > OFF
```

이것만으로 **미디어 컨트롤 UI가 우리 앱을 덮는 문제는 100% 해결됨**.
단점: 워치에서 폰 음악 제어 불가.

### Phase 2: 자체 미디어 컨트롤 구현 (개발 2-3일)

**방법 1 + 방법 3 + 방법 6 조합**

1. `NotificationListenerService` 구현
2. `MediaSessionManager`로 원격 미디어 세션 감지
3. Watch Aibo 로봇 눈 화면 내에 미니 미디어 컨트롤 UI 통합
4. 기본 Media Controls 앱은 비활성화 유지

**결과**: 로봇 눈 화면 유지 + 미디어 재생 정보 표시 + 재생/일시정지/스킵 컨트롤

### Phase 3: 고급 통합 (선택사항)

**방법 7 추가**

- Ongoing Activity 등록으로 앱 생존성 향상
- 워치페이스에서의 빠른 복귀 지원

---

## 6. 구현 로드맵

```
[Phase 1] 즉시 (ADB 명령)
├── pm disable-user com.google.android.wearable.media.sessions
├── Auto-launch media controls OFF
└── watch_adb_keepalive.sh에 pm disable 체크 추가 (선택)

[Phase 2] 자체 미디어 컨트롤 (2-3일)
├── NotificationListenerService 구현
│   ├── AndroidManifest.xml 선언
│   └── ADB로 권한 부여 스크립트 작성
├── MediaSessionTracker 구현
│   ├── MediaSessionManager 연동
│   ├── 원격 세션 감지/추적
│   └── 콜백 이벤트 시스템
├── MiniMediaControl UI 구현
│   ├── 로봇 눈 화면 하단에 오버레이
│   ├── 곡 제목/아티스트 표시
│   ├── 재생/일시정지/이전/다음 버튼
│   └── 로봇 눈 감정과 연동 (음악 재생 시 행복 표정 등)
└── 통합 테스트

[Phase 3] 고급 (선택, 1일)
├── Ongoing Activity 등록
├── 앱 설치 스크립트에 pm disable + 권한 설정 자동화
└── 설정 화면에서 미디어 컨트롤 on/off 토글
```

---

## 7. 참고 자료

### 공식 문서
- [Android Developers: Display ongoing activities (Wear OS)](https://developer.android.com/training/wearables/notifications/ongoing-activity)
- [Android Developers: Media controls](https://developer.android.com/media/implement/surfaces/mobile)
- [Android Developers: NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService)
- [Android Developers: Ongoing Activity Codelab](https://developer.android.com/codelabs/ongoing-activity)

### APK Mirror (패키지명 확인)
- [Media Controls (Wear OS) - APKMirror](https://www.apkmirror.com/apk/google-inc/media-controls-wear-os/) - 패키지명: `com.google.android.wearable.media.sessions`

### 커뮤니티 레퍼런스
- [Reddit: I found a way to completely disable Media Controls (Pixel Watch)](https://www.reddit.com/r/PixelWatch/comments/186c25i/i_found_a_way_to_completely_disable_media_controls/)
- [Reddit: Totally disable media control feature (Wear OS)](https://www.reddit.com/r/WearOS/comments/bqxz05/totally_disable_media_control_feature/)
- [XDA: WearOS Watch ADB Commands](https://xdaforums.com/t/wearos-watch-adb-commands-disable-enable-uninstall-restore-system-app-install-pull-apps.4324063/)
- [Bubble Cloud: Overlay notification on WearOS 3/4](https://bubble.dynalogix.eu/is-it-still-possible-to-hide-the-permanent-overlay-notification-on-wearos-4-0/)
- [Google Support: Turn off media controls on my watch](https://support.google.com/googlepixelwatch/thread/218138378)
- [Stack Overflow: Controlling Media on phone from WearOS Watch](https://stackoverflow.com/questions/73701889/controlling-media-on-phone-from-wearos-watch)
- [Stack Overflow: Using MediaSessionManager.OnActiveSessionsChangedListener on AndroidTV](https://stackoverflow.com/questions/30842780/using-mediasessionmanager-onactivesessionschangedlistener-on-androidtv)

### Bubble Cloud (경쟁 분석)
- Bubble Cloud는 오버레이 모드(`TYPE_APPLICATION_OVERLAY`)를 사용하지만, Wear OS 4에서 영구 경고 알림 문제를 겪고 있음
- TicWatch Pro 5에서는 경고 알림 숨기기가 가능하지만 Pixel/Samsung에서는 불가
- Bubble Cloud는 비오버레이 모드(타일 런처)도 지원하여 이 문제를 우회

### ADB 명령어 정리

```bash
# 미디어 컨트롤 앱 비활성화
adb -s <DEVICE> shell pm disable-user --user 0 com.google.android.wearable.media.sessions

# 미디어 컨트롤 앱 활성화 (복원)
adb -s <DEVICE> shell pm enable --user 0 com.google.android.wearable.media.sessions

# 미디어 관련 설정 값 확인
adb -s <DEVICE> shell settings list secure | grep -i media
adb -s <DEVICE> shell settings list global | grep -i media

# NotificationListenerService 권한 부여
adb -s <DEVICE> shell settings put secure enabled_notification_listeners <기존값>:<패키지명>/<서비스클래스>

# 워치에 설치된 미디어 관련 패키지 확인
adb -s <DEVICE> shell pm list packages | grep media
```

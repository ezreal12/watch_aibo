# Wear OS에서 스마트폰 음악 오디오 데이터 접근 방법 리서치

> **날짜**: 2026-03-27
> **대상 디바이스**: TicWatch Pro 5 Enduro (Wear OS 4, Android 13 API 33)
> **목적**: 연결된 스마트폰에서 재생 중인 음악의 오디오 데이터(볼륨/주파수)에 워치에서 접근하여 로봇 눈 비주얼라이저 구현

---

## 목차

1. [MediaSession / MediaController API](#1-mediasession--mediacontroller-api)
2. [오디오 시각화 데이터 (Visualizer API)](#2-오디오-시각화-데이터-visualizer-api)
3. [Wear OS Data Layer API](#3-wear-os-data-layer-api)
4. [AudioManager 볼륨 정보](#4-audiomanager-볼륨-정보)
5. [MediaRouter / Bluetooth A2DP / AVRCP](#5-mediarouter--bluetooth-a2dp--avrcp)
6. [제약 사항 및 권한](#6-제약-사항-및-권한)
7. [폴백: 재생 상태 감지 + 랜덤 비주얼라이저](#7-폴백-재생-상태-감지--랜덤-비주얼라이저)
8. [방법별 비교 요약표](#8-방법별-비교-요약표)
9. [최종 추천 아키텍처](#9-최종-추천-아키텍처)

---

## 1. MediaSession / MediaController API

### 1.1 개요

Android의 `MediaSession` / `MediaController` 프레임워크는 미디어 재생 앱과 외부 컨트롤러 간 통신의 표준 방식이다. Wear OS 시스템 미디어 컨트롤도 이 API를 기반으로 동작한다.

### 1.2 워치에서 폰의 MediaSession 접근 가능 여부

**결론: 직접 접근 불가능**

- `MediaSessionManager.getActiveSessions()`는 **로컬 디바이스**의 활성 MediaSession만 반환한다.
- 워치에서 호출하면 워치에서 재생 중인 세션만 보이고, 폰에서 재생 중인 세션은 보이지 않는다.
- 이 API를 사용하려면 `MEDIA_CONTENT_CONTROL` (시스템 권한) 또는 `NotificationListenerService` 활성화가 필요하다.

### 1.3 NotificationListenerService를 통한 접근

**결론: Wear OS에서 사실상 불가능**

- `MediaSessionManager.getActiveSessions()`에 `NotificationListenerService`의 `ComponentName`을 전달하면 권한 대체 가능하다.
- **그러나 Wear OS 4에는 설정 앱에서 NotificationListenerService 권한을 부여할 수 있는 UI가 존재하지 않는다.**
- `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS` 인텐트를 실행하면 `ActivityNotFoundException`이 발생한다 (Galaxy Watch 4, TicWatch 등에서 확인).
- ADB로 강제 허용 가능: `adb shell cmd notification allow_listener <component>` (개발용으로는 활용 가능하나 일반 사용자 배포 불가).

### 1.4 Wear OS 내장 미디어 컨트롤이 동작하는 원리

Wear OS의 내장 미디어 컨트롤 UI는 **폰의 MediaSession에 직접 연결하는 것이 아니라**, 다음 방식으로 동작한다:

1. **Bluetooth AVRCP** 프로토콜을 통해 페어링된 폰의 미디어 제어 명령(play/pause/next/prev)을 전송
2. **미디어 알림 브리징**: 폰에서 생성된 미디어 알림이 Wear OS로 자동 브리징되어 표시

이 메커니즘은 시스템 레벨 기능이며, 서드파티 앱에서는 동일하게 활용할 수 없다.

### 1.5 가져올 수 있는 데이터

직접 접근이 불가능하므로 해당 없음. 단, Data Layer API를 통해 **Companion App이 중계**하면 아래 정보를 전달 가능:

| 데이터 | 접근 가능 여부 |
|--------|--------------|
| 재생 상태 (play/pause) | Companion App 경유 시 가능 |
| 곡 제목/아티스트 | Companion App 경유 시 가능 |
| 앨범 아트 | Companion App 경유 시 가능 |
| 볼륨 레벨 | Companion App 경유 시 가능 |
| FFT/주파수 데이터 | Companion App + Visualizer API 경유 시 가능 |
| 파형(waveform) 데이터 | Companion App + Visualizer API 경유 시 가능 |

---

## 2. 오디오 시각화 데이터 (Visualizer API)

### 2.1 Android Visualizer API 개요

`android.media.audiofx.Visualizer` 클래스는 오디오 출력의 실시간 FFT(주파수 분석) 및 waveform(파형) 데이터를 캡처하는 API이다.

```kotlin
// 기본 사용법 (폰 앱에서)
val visualizer = Visualizer(audioSessionId) // 0 = global output mix
visualizer.captureSize = Visualizer.getCaptureSizeRange()[1] // max capture size
visualizer.setDataCaptureListener(
    object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(
            visualizer: Visualizer, waveform: ByteArray, samplingRate: Int
        ) {
            // waveform: 진폭 데이터 (-128 ~ 127)
        }
        override fun onFftDataCapture(
            visualizer: Visualizer, fft: ByteArray, samplingRate: Int
        ) {
            // fft: real/imaginary 쌍으로 구성된 주파수 데이터
        }
    },
    Visualizer.getMaxCaptureRate(), // 최대 캡처 레이트 (~20fps)
    true,  // waveform 캡처 여부
    true   // FFT 캡처 여부
)
visualizer.enabled = true
```

### 2.2 Wear OS에서의 사용 가능 여부

**결론: 워치에서 직접 사용 시 폰의 오디오에 접근 불가**

- `Visualizer` API는 **로컬 디바이스의 오디오 출력**만 캡처한다.
- 워치에서 `Visualizer(0)` (글로벌 오디오 출력)을 생성하면, **워치 자체의 오디오 출력**만 캡처된다.
- 폰에서 재생 중인 음악의 오디오 스트림에는 접근할 수 없다.

### 2.3 폰의 Companion App에서 Visualizer 실행

**결론: 가능 (핵심 전략)**

폰에서 Companion App을 실행하고:
1. `Visualizer(0)` 또는 특정 `audioSessionId`로 글로벌 오디오 출력 캡처
2. FFT/waveform 데이터를 가공하여 Data Layer API로 워치에 전송

**필요 권한 (폰 앱):**
- `android.permission.RECORD_AUDIO` (필수, 런타임 권한)
- `android.permission.MODIFY_AUDIO_SETTINGS` (선택, 일부 디바이스에서 필요)

**주의사항:**
- `Visualizer(0)`으로 글로벌 출력을 캡처할 때 `RECORD_AUDIO` 권한이 반드시 필요
- 특정 앱의 `audioSessionId`를 사용하면 해당 앱의 오디오만 캡처 가능하나, 다른 앱의 세션 ID를 얻기 어려움
- Android 10+ AudioPlaybackCapture API는 `MediaProjection`이 필요하여 사용자 동의 UI가 뜸

### 2.4 워치 마이크를 통한 오디오 캡처

**결론: 기술적으로 가능하나 비실용적**

- TicWatch Pro 5 Enduro에는 마이크가 내장되어 있음
- `AudioRecord` API로 마이크 입력을 캡처하여 직접 FFT 분석 가능
- **문제점:**
  - 주변 소음이 섞임 (음악만 분리 불가)
  - 워치 스피커가 아닌 폰/이어폰에서 음악 재생 시 캡처 불가
  - 배터리 소모가 큼
  - 상시 마이크 권한 요청은 사용자 신뢰 저하

### 2.5 Visualizer 캡처 크기 및 주파수 해상도

```
getCaptureSizeRange(): [128, 1024] (일반적)
getMaxCaptureRate(): ~20000 mHz (약 20fps)

FFT 데이터 구조 (captureSize = 1024 기준):
- 512개의 주파수 빈 (real/imaginary 쌍)
- 각 빈의 주파수 = (samplingRate * binIndex) / captureSize
- 예: 44100Hz 샘플링, 1024 캡처 → 각 빈 = ~43Hz 간격
```

---

## 3. Wear OS Data Layer API

### 3.1 클라이언트 타입 비교

| 특성 | DataClient | MessageClient | ChannelClient |
|------|-----------|--------------|--------------|
| 통신 방식 | 양방향 동기화 | 단방향/요청-응답 | 양방향 스트림 |
| 데이터 크기 | 100KB 이하 (DataItem) | 100KB 이하 | 무제한 |
| 자동 동기화 | O (변경 시) | X | X |
| 연결 필요 | X (오프라인 큐잉) | O | O |
| 지연 시간 | 변동 (수초 가능) | 낮음 (~100ms) | 낮음 |
| 실시간 적합성 | 낮음 | 중간 | 높음 |

### 3.2 실시간 오디오 데이터 전송에 적합한 클라이언트

**ChannelClient 또는 MessageClient 권장**

#### MessageClient 방식 (추천)

```kotlin
// === 폰 Companion App (송신) ===
class AudioVisualizerSender(private val context: Context) {
    private val messageClient = Wearable.getMessageClient(context)

    fun sendVisualizerData(bands: FloatArray) {
        val nodeClient = Wearable.getNodeClient(context)
        nodeClient.connectedNodes.addOnSuccessListener { nodes ->
            for (node in nodes) {
                // FloatArray → ByteArray 변환
                val buffer = ByteBuffer.allocate(bands.size * 4)
                bands.forEach { buffer.putFloat(it) }

                messageClient.sendMessage(
                    node.id,
                    "/audio/visualizer",
                    buffer.array()
                )
            }
        }
    }
}

// === 워치 앱 (수신) ===
class AudioVisualizerReceiver : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path == "/audio/visualizer") {
            val buffer = ByteBuffer.wrap(messageEvent.data)
            val bands = FloatArray(messageEvent.data.size / 4) { buffer.getFloat() }
            // bands를 비주얼라이저 UI에 전달
        }
    }
}
```

#### ChannelClient 방식 (대용량/저지연)

```kotlin
// === 폰 Companion App ===
val channelClient = Wearable.getChannelClient(context)
channelClient.openChannel(nodeId, "/audio/stream").addOnSuccessListener { channel ->
    val outputStream = channelClient.getOutputStream(channel).result
    // Visualizer 데이터를 연속 스트림으로 전송
    visualizer.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
        override fun onFftDataCapture(v: Visualizer, fft: ByteArray, rate: Int) {
            outputStream.write(fft)
            outputStream.flush()
        }
        override fun onWaveFormDataCapture(v: Visualizer, wav: ByteArray, rate: Int) {}
    }, Visualizer.getMaxCaptureRate(), false, true)
}
```

### 3.3 지연(Latency) 분석

| 전송 경로 | 예상 지연 |
|-----------|----------|
| Bluetooth (BT Classic) | 50~200ms |
| Wi-Fi (동일 네트워크) | 20~100ms |
| Visualizer 캡처 자체 | ~50ms (20fps) |
| **총 예상 지연** | **100~300ms** |

- 음악 비주얼라이저에서 100~300ms 지연은 **체감상 허용 가능** (완전한 동기화가 아닌 "분위기 반영" 수준)
- 정확한 비트 동기화는 어려움

### 3.4 데이터 최적화 전략

FFT 1024 바이트를 매 프레임 전송하는 것은 비효율적이므로 가공이 필요:

```kotlin
// 폰에서: FFT 원본 → 8개 주파수 대역 에너지로 축약
fun processFFT(fft: ByteArray): FloatArray {
    val bands = FloatArray(8) // 8개 대역
    val bandSize = fft.size / 2 / 8

    for (i in 0 until 8) {
        var sum = 0f
        for (j in 0 until bandSize) {
            val idx = (i * bandSize + j) * 2
            val real = fft[idx].toFloat()
            val imaginary = fft[idx + 1].toFloat()
            sum += Math.sqrt((real * real + imaginary * imaginary).toDouble()).toFloat()
        }
        bands[i] = sum / bandSize
    }
    return bands // 32바이트만 전송 (8 * 4bytes)
}
```

---

## 4. AudioManager 볼륨 정보

### 4.1 워치에서 폰 볼륨 접근

**결론: 직접 접근 불가**

```kotlin
// 워치에서 실행 시
val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) // 워치의 볼륨만 반환
val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
```

- `AudioManager`는 **로컬 디바이스의 오디오 상태**만 관리한다.
- 워치에서 `getStreamVolume()`을 호출하면 워치의 미디어 볼륨이 반환된다.
- 폰의 볼륨을 알고 싶으면 Companion App에서 Data Layer API로 전송해야 한다.

### 4.2 Companion App을 통한 볼륨 전달

```kotlin
// === 폰 Companion App ===
val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

// 볼륨 변경 감지
val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
    override fun onChange(selfChange: Boolean) {
        val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val normalizedVolume = volume.toFloat() / maxVolume.toFloat()
        // Data Layer API로 워치에 전송
        sendVolumeToWatch(normalizedVolume)
    }
}
contentResolver.registerContentObserver(
    Settings.System.CONTENT_URI, true, volumeObserver
)
```

---

## 5. MediaRouter / Bluetooth A2DP / AVRCP

### 5.1 AVRCP (Audio/Video Remote Control Profile)

AVRCP는 Bluetooth를 통해 미디어 제어 명령과 메타데이터를 전달하는 프로토콜이다.

**워치에서 접근 가능한 AVRCP 데이터:**

| 데이터 | AVRCP 지원 | 접근 가능 여부 |
|--------|-----------|--------------|
| 재생/일시정지 상태 | O | 시스템만 가능 |
| 곡 제목/아티스트 | O (AVRCP 1.3+) | 시스템만 가능 |
| 재생 위치 | O (AVRCP 1.3+) | 시스템만 가능 |
| 볼륨 절대값 | O (AVRCP 1.4+) | 시스템만 가능 |
| FFT/주파수 데이터 | X | 불가능 |

### 5.2 BluetoothMediaBrowserService

Wear OS에서 `BluetoothMediaBrowserService`를 통해 폰의 미디어 세션에 연결하려는 시도가 있으나:

```kotlin
// 시도했지만 실패하는 코드
val comp = ComponentName(
    "com.android.bluetooth",
    "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService"
)
val mediaBrowser = MediaBrowserCompat(context, comp, connectionCallbacks, null)
mediaBrowser.connect() // 연결 실패!
```

- `BluetoothMediaBrowserService`는 **Bluetooth Sink 역할**(예: 자동차 헤드유닛)에서만 사용 가능
- 워치는 BT Sink가 아니므로 이 서비스가 존재하지 않음 (`service not found` 오류)
- Wear OS 시스템의 미디어 컨트롤은 이 경로가 아닌 별도 시스템 채널을 사용

### 5.3 결론

**AVRCP/A2DP를 통한 접근은 시스템 레벨 기능으로, 서드파티 앱에서는 활용 불가.**
오디오 주파수 데이터는 BT 프로토콜로 전달되지 않으므로, 비주얼라이저 구현에는 부적합.

---

## 6. 제약 사항 및 권한

### 6.1 각 방법별 필요 권한

| 방법 | 워치 권한 | 폰 권한 | 비고 |
|------|---------|---------|------|
| MediaSessionManager | MEDIA_CONTENT_CONTROL (시스템) 또는 NotificationListener | - | Wear OS에서 불가 |
| Visualizer (워치 로컬) | RECORD_AUDIO, MODIFY_AUDIO_SETTINGS | - | 폰 오디오 접근 불가 |
| Visualizer (폰 Companion) | - | RECORD_AUDIO, MODIFY_AUDIO_SETTINGS | **실용적** |
| Data Layer API | - | - | 추가 권한 불필요 |
| AudioManager (워치) | - | - | 워치 볼륨만 접근 |
| 마이크 캡처 (워치) | RECORD_AUDIO | - | 비실용적 |

### 6.2 Wear OS 4 (Android 13) 특유의 제한

1. **NotificationListenerService 권한 부여 UI 없음**: Wear OS 설정 앱에 해당 메뉴가 없어 사용자가 권한을 부여할 수 없음
2. **알림 런타임 권한**: Android 13에서 `POST_NOTIFICATIONS` 런타임 권한이 추가됨
3. **배터리 제한**: Wear OS의 공격적인 배터리 최적화로 백그라운드 서비스 제한
4. **처리 능력**: Snapdragon W5+ Gen 1 칩셋은 실시간 FFT 연산에 충분하나, 무거운 렌더링과 동시 처리 시 주의
5. **Bluetooth + Wi-Fi 동시 사용 문제**: COMPANION_PROXY가 Wi-Fi를 끌 수 있어 Data Layer API 전송 경로에 영향

### 6.3 배터리 영향 분석

| 방법 | 워치 배터리 영향 | 폰 배터리 영향 |
|------|----------------|--------------|
| Companion App FFT 전송 | 중간 (BT 수신) | 높음 (FFT + BT 전송) |
| 재생 상태만 감지 + 랜덤 시각화 | **낮음** | 없음~낮음 |
| 마이크 캡처 | 높음 | 없음 |

---

## 7. 폴백: 재생 상태 감지 + 랜덤 비주얼라이저

### 7.1 왜 이 방법이 현실적인가

실시간 오디오 데이터 접근의 제약:
- **Companion App 없이는** 폰의 FFT/waveform 데이터에 접근할 수 없다
- Companion App을 만들어도 사용자가 설치하고 권한을 부여해야 하는 진입 장벽이 있다
- BT 전송 지연(100~300ms)으로 정확한 비트 동기화가 어렵다

**따라서 "재생 중" 상태만 감지하고, 음악 느낌의 자연스러운 랜덤 비주얼라이저를 워치에서 자체 생성하는 것이 가장 실용적인 1차 구현 방법이다.**

### 7.2 재생 상태 감지 방법

워치에서 Companion App 없이 "음악 재생 중" 상태를 감지하는 방법:

#### 방법 A: AudioManager.isMusicActive() (가장 단순)

```kotlin
val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
val isMusicPlaying = audioManager.isMusicActive // 워치 로컬 재생만 감지
```

**한계**: 워치 자체에서 재생 중인 음악만 감지. 폰에서 재생 중인 음악은 감지 불가.

#### 방법 B: Data Layer API로 재생 상태만 전달 (Companion App 최소화)

```kotlin
// 폰 Companion App (최소 구현)
class PlaybackStateService : WearableListenerService() {
    private lateinit var mediaSessionManager: MediaSessionManager

    override fun onCreate() {
        super.onCreate()
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager

        // 주기적으로 재생 상태 확인 (볼륨 정보 포함)
        mediaSessionManager.addOnActiveSessionsChangedListener({ controllers ->
            controllers?.firstOrNull()?.let { controller ->
                val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                val metadata = controller.metadata
                sendPlaybackStateToWatch(isPlaying, metadata)
            }
        }, ComponentName(this, NotificationListener::class.java))
    }
}
```

#### 방법 C: Companion App 없이, AVRCP 브리징된 알림 감지 (제한적)

Wear OS가 브리징하는 미디어 알림의 존재 여부로 간접 감지할 수 있으나, 프로그래밍적으로 접근하려면 여전히 NotificationListener 권한이 필요.

### 7.3 Perlin Noise 기반 음악 비주얼라이저 시뮬레이션

**핵심 아이디어**: 실제 FFT 데이터 대신 Perlin noise로 자연스러운 주파수 대역 시뮬레이션 생성

```kotlin
class MusicVisualizerSimulator {
    private var time = 0f
    private val bandCount = 8  // 시뮬레이션할 주파수 대역 수

    // 각 대역의 Perlin noise 파라미터
    private val bandOffsets = FloatArray(bandCount) { it * 100f } // 대역별 위상 분리

    // 음악의 "에너지" 수준 (0.0 ~ 1.0)
    var energy = 0.7f

    // 각 대역의 "기본 볼륨" (저음이 보통 더 강함)
    private val bandBaseAmplitudes = floatArrayOf(
        0.9f, 0.85f, 0.7f, 0.6f, 0.5f, 0.45f, 0.4f, 0.35f
    )

    /**
     * 프레임마다 호출하여 시뮬레이션된 주파수 대역 값 생성
     * @param deltaTime 프레임 간격 (초)
     * @return 각 대역의 진폭 (0.0 ~ 1.0)
     */
    fun update(deltaTime: Float): FloatArray {
        time += deltaTime

        val bands = FloatArray(bandCount)
        for (i in 0 until bandCount) {
            // 1차 Perlin noise: 느린 변화 (음악의 구조적 변화)
            val slow = perlinNoise1D(time * 0.5f + bandOffsets[i]) * 0.3f

            // 2차 Perlin noise: 빠른 변화 (비트/리듬 시뮬레이션)
            val fast = perlinNoise1D(time * 3.0f + bandOffsets[i] + 500f) * 0.5f

            // 3차: 아주 빠른 펄스 (충격적 비트)
            val pulse = perlinNoise1D(time * 8.0f + bandOffsets[i] + 1000f)
            val pulsed = if (pulse > 0.6f) (pulse - 0.6f) * 2.5f else 0f

            // 최종 합산
            val raw = bandBaseAmplitudes[i] * energy * (0.3f + slow + fast + pulsed * 0.2f)
            bands[i] = raw.coerceIn(0f, 1f)
        }

        return bands
    }

    /**
     * 1D Perlin noise (간소화 구현)
     */
    private fun perlinNoise1D(x: Float): Float {
        val xi = x.toInt()
        val xf = x - xi
        val u = fade(xf)

        val a = hash(xi)
        val b = hash(xi + 1)

        return lerp(a, b, u)
    }

    private fun fade(t: Float): Float = t * t * t * (t * (t * 6 - 15) + 10)
    private fun lerp(a: Float, b: Float, t: Float): Float = a + t * (b - a)

    private fun hash(x: Int): Float {
        var h = x
        h = h xor (h shr 16)
        h *= 0x45d9f3b
        h = h xor (h shr 16)
        return (h and 0xFF) / 255f
    }
}
```

### 7.4 향상된 시뮬레이션: 비트 패턴 생성기

```kotlin
class BeatPatternGenerator {
    // BPM 범위 (자연스러운 음악 범위)
    private var bpm = 120f
    private var beatPhase = 0f

    // 비트 강도 변조
    private var intensity = 0.7f

    fun update(deltaTime: Float): Float {
        beatPhase += deltaTime * (bpm / 60f)
        if (beatPhase >= 1f) beatPhase -= 1f

        // 비트의 "킥" 느낌: 빠른 어택, 느린 디케이
        val beatCurve = if (beatPhase < 0.1f) {
            1f - (beatPhase / 0.1f)  // 급격한 하강
        } else {
            0f
        }

        // Perlin noise로 BPM 자연스럽게 변조 (±10 BPM)
        bpm = 120f + perlinNoise1D(System.currentTimeMillis() / 10000f) * 20f

        return beatCurve * intensity
    }

    private fun perlinNoise1D(x: Float): Float { /* 위와 동일 */ }
}
```

### 7.5 비주얼라이저 모드 전환

```kotlin
enum class VisualizerMode {
    IDLE,           // 음악 없음 → 기본 눈 애니메이션
    SIMULATED,      // 음악 재생 중 (상태만 감지) → Perlin noise 비주얼라이저
    REAL_DATA       // Companion App에서 FFT 데이터 수신 → 실제 데이터 비주얼라이저
}
```

---

## 8. 방법별 비교 요약표

| 방법 | 실현 가능성 | Companion App 필요 | 데이터 정확도 | 배터리 영향 | 구현 난이도 | 추천도 |
|------|-----------|-------------------|-------------|-----------|-----------|--------|
| MediaSession 직접 접근 | **불가** | - | - | - | - | - |
| NotificationListener | **사실상 불가** | X | - | - | - | - |
| Visualizer (워치 로컬) | 가능하나 무의미 | X | 워치 오디오만 | 중간 | 낮음 | X |
| **Visualizer (폰) + Data Layer** | **가능** | **O** | **높음** | 중간 | **높음** | **2순위** |
| AudioManager (워치) | 가능하나 무의미 | X | 워치 볼륨만 | 없음 | 낮음 | X |
| AVRCP/A2DP | **불가** (시스템만) | - | - | - | - | - |
| 마이크 캡처 | 비실용적 | X | 낮음 | 높음 | 중간 | X |
| **재생 감지 + Perlin noise** | **가능** | **X/최소** | **시뮬레이션** | **낮음** | **낮음** | **1순위** |

---

## 9. 최종 추천 아키텍처

### Phase 1: 자체 시뮬레이션 (Companion App 불필요) - 즉시 구현 가능

```
[워치 단독]
├── MusicVisualizerSimulator (Perlin noise 기반)
│   ├── 8개 주파수 대역 시뮬레이션
│   ├── BeatPatternGenerator (비트 리듬 생성)
│   └── energy/mood 파라미터로 분위기 조절
│
├── VisualizerEyeRenderer
│   ├── 주파수 대역 → 눈 크기/색상/떨림 매핑
│   ├── 비트에 맞춘 눈 펄스 애니메이션
│   └── 네온 글로우 강도 연동
│
└── 트리거
    ├── 사용자 수동 활성화 (더블탭 등)
    └── (선택) audioManager.isMusicActive로 워치 로컬 재생 감지
```

**장점:**
- Companion App 불필요, 즉시 구현 가능
- 배터리 효율적
- 자연스러운 랜덤 비주얼라이저로 충분한 시각적 효과

**단점:**
- 실제 음악과 동기화되지 않음

### Phase 2: Companion App 연동 (선택적 향상)

```
[폰 Companion App]                    [워치]
├── Visualizer(0)                      ├── AudioDataReceiver
│   └── FFT 캡처 (~20fps)             │   └── WearableListenerService
├── FFT → 8밴드 에너지 축약            ├── VisualizerMode.REAL_DATA
│   (1024B → 32B)                      │   └── 실제 FFT 데이터로 렌더링
├── MessageClient.sendMessage()        └── 폴백
│   └── "/audio/visualizer" 경로           └── 연결 끊김 시 → Phase 1 시뮬레이션
└── PlaybackState 전송
    └── "/audio/state" 경로
```

**장점:**
- 실제 음악의 주파수에 반응
- 비트 동기화 (100~300ms 지연 있으나 체감 가능)

**단점:**
- Companion App 개발/유지 필요
- 사용자가 폰 앱 설치 + RECORD_AUDIO 권한 허용 필요
- BT/Wi-Fi 연결 의존성

### Phase 3: 하이브리드 (최종 목표)

```kotlin
class VisualizerController {
    private val simulator = MusicVisualizerSimulator()
    private var realData: FloatArray? = null
    private var mode = VisualizerMode.IDLE

    fun onRealDataReceived(bands: FloatArray) {
        realData = bands
        mode = VisualizerMode.REAL_DATA
    }

    fun onConnectionLost() {
        mode = VisualizerMode.SIMULATED
    }

    fun getBands(deltaTime: Float): FloatArray {
        return when (mode) {
            VisualizerMode.REAL_DATA -> realData ?: simulator.update(deltaTime)
            VisualizerMode.SIMULATED -> simulator.update(deltaTime)
            VisualizerMode.IDLE -> FloatArray(8) { 0f }
        }
    }
}
```

---

## 부록: 참고 자료

- [Android Visualizer API 공식 문서](https://developer.android.com/reference/android/media/audiofx/Visualizer)
- [Wear OS Data Layer API](https://developer.android.com/training/wearables/data/overview)
- [Wear OS Play Audio Guide](https://developer.android.com/training/wearables/apps/audio)
- [MediaSession Control Playback](https://developer.android.com/media/media3/session/control-playback)
- [Wear OS 4 Behavior Changes](https://developer.android.com/training/wearables/versions/4/changes)
- [Choose Data Layer Client Type](https://developer.android.com/training/wearables/data/client-types)
- [Stack Overflow: Find currently playing song on Wear OS](https://stackoverflow.com/questions/76105978/find-currently-playing-song-on-wear-os)
- [Stack Overflow: Control music playback on phone from WearOS](https://stackoverflow.com/questions/74946550/how-to-control-music-playback-on-the-phone-from-wearos-watch)

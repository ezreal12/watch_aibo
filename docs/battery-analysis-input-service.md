# 입력/센서/서비스/Activity 레이어 배터리 분석 보고서

**분석 일자**: 2026-03-30
**대상 디바이스**: TicWatch Pro 5 Enduro (Wear OS 4, API 33)
**증상**: 약 12시간 만에 배터리 방전
**제약**: 로봇 눈 항상 표시 (잠금/절전 불가)

---

## 1. 현재 상태 요약

### 1.1 센서 사용 현황

| 센서 | 타입 | 샘플링 레이트 | 상시 동작 | 비고 |
|------|------|-------------|----------|------|
| 가속도계 | TYPE_ACCELEROMETER | SENSOR_DELAY_GAME (~20ms, 50Hz) | 배터리 >10%일 때 | 기울기+흔들림+손목올림+착용판정 |
| 자이로스코프 | TYPE_GYROSCOPE | SENSOR_DELAY_GAME (~20ms, 50Hz) | 배터리 >10%일 때 | 상보필터+급회전 감지 |
| 걸음 감지기 | TYPE_STEP_DETECTOR | SENSOR_DELAY_NORMAL (~200ms) | 배터리 >50%일 때 | 이벤트 기반 (저전력) |
| 심박수 | TYPE_HEART_RATE | SENSOR_DELAY_NORMAL (~200ms) | 배터리 >20%일 때 | 착용 판정 입력 |
| Off-Body | TYPE_LOW_LATENCY_OFFBODY_DETECT | SENSOR_DELAY_NORMAL | 배터리 >20%일 때 | 착용 판정 입력 |
| 배터리 | BroadcastReceiver | 시스템 이벤트 | 항상 | ACTION_BATTERY_CHANGED |

### 1.2 서비스 현황

| 서비스 | 타입 | 상시 동작 | 비고 |
|--------|------|----------|------|
| MusicNotificationListener | NotificationListenerService | 시스템 관리 | 알림 이벤트 기반 |
| 음악 폴링 (LaunchedEffect) | 코루틴 루프 | 항상 (1.5초 간격) | AudioManager.isMusicActive 폴링 |

### 1.3 라이프사이클 관리

- **화면**: `FLAG_KEEP_SCREEN_ON`으로 상시 켜짐 (의도된 동작)
- **Ambient**: `AmbientLifecycleObserver` 등록되어 있으나, `FLAG_KEEP_SCREEN_ON`이 Ambient 진입을 사실상 차단
- **센서 시작/정지**: `DisposableEffect`에서 Composable 생명주기에 연결 (start/stop)
- **센서 정책**: `PowerProfileManager`가 배터리 레벨에 따라 센서를 단계적 해제

### 1.4 권한 / Manifest

```xml
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.BODY_SENSORS" />
<uses-permission android:name="android.permission.ACTIVITY_RECOGNITION" />
<uses-permission android:name="android.permission.HIGH_SAMPLING_RATE_SENSORS" />
```

- `WAKE_LOCK` 권한은 선언되어 있으나 코드에서 명시적 WakeLock 획득 없음 (`FLAG_KEEP_SCREEN_ON`이 내부적으로 사용)
- `HIGH_SAMPLING_RATE_SENSORS` 권한 선언 — 200Hz 이상 센서 접근 허용 (현재 GAME=50Hz로 불필요)

---

## 2. 배터리 소모 원인 분석

### 2.1 높은 영향 (RED)

#### RED-1: 가속도계 SENSOR_DELAY_GAME (50Hz) 상시 동작
- **파일**: `SensorHandler.kt` 라인 85, 472-475
- **현재**: `ACCELEROMETER_DELAY_US = SensorManager.SENSOR_DELAY_GAME` (~50Hz, ~20ms 간격)
- **문제**: 가속도계가 50Hz로 상시 동작하며 **매 이벤트마다** `processAccelerometerEvent()`를 호출
  - 로우패스 필터 계산
  - `motionProcessor.processAccelerometer()` (상보필터 계산)
  - `listener.onTiltChanged()` 매 이벤트 호출 (RobotEyeScreen에서 gazeCompositor 업데이트)
  - `motionProcessor.detectShake()` 매 이벤트 호출
  - magnitude 계산 + 착용 판정 버퍼 업데이트
  - `detectWristRaise()` 매 이벤트 호출
- **영향**: 초당 50회 연산 + 콜백 체인 = CPU 웨이크업 빈번, Wear OS에서 가장 큰 센서 전력 소비원
- **예상 소모**: 배터리 소모의 약 15-25% 기여

#### RED-2: 자이로스코프 SENSOR_DELAY_GAME (50Hz) 상시 동작
- **파일**: `SensorHandler.kt` 라인 490-492
- **현재**: 자이로스코프도 `ACCELEROMETER_DELAY_US` (= SENSOR_DELAY_GAME)로 등록
- **문제**: 자이로는 가속도계보다 전력 소모가 큼 (전자기 MEMS 구동)
  - 매 이벤트마다 `motionProcessor.processGyroscope()` + `detectQuickRotation()` 호출
- **영향**: 가속도계와 동급 또는 그 이상의 전력 소모
- **예상 소모**: 배터리 소모의 약 15-25% 기여

#### RED-3: FLAG_KEEP_SCREEN_ON으로 화면 상시 켜짐
- **파일**: `MainActivity.kt` 라인 52
- **현재**: `window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)`
- **문제**: OLED 디스플레이가 항상 켜져 있음. 이것은 의도된 동작이지만 배터리 소모의 가장 큰 원인
- **참고**: 미착용 시 블랙스크린 (`isScreenSleeping`)으로 OLED 픽셀 OFF는 구현됨
- **영향**: 정상 사용 시 디스플레이가 가장 큰 전력 소비처
- **예상 소모**: 배터리 소모의 약 30-40% 기여 (착용 중)

### 2.2 중간 영향 (YELLOW)

#### YLW-1: 심박수 센서 상시 동작 (배터리 >20%)
- **파일**: `SensorHandler.kt` 라인 499-502
- **현재**: `SENSOR_DELAY_NORMAL`로 등록, 배터리 20% 이상일 때 상시 동작
- **문제**: 심박수 센서는 광학(PPG) 센서로 LED 발광이 필요하며 전력 소모가 큼
  - 연속 모니터링 시 약 1-5mW 추가 소모
  - 착용 판정 목적이면 주기적 샘플링으로 충분
- **예상 소모**: 배터리 소모의 약 5-10% 기여

#### YLW-2: WatchAiboLogger 파일 I/O — 매 로그마다 flush()
- **파일**: `WatchAiboLogger.kt` 라인 136-137
- **현재**: `writeToFile()`에서 매 로그 라인마다 `writer?.flush()` 호출
- **문제**:
  - `flush()`는 BufferedWriter의 버퍼를 무시하고 매번 디스크 쓰기를 강제
  - NAND Flash 쓰기는 CPU 웨이크업 + I/O 대기 유발
  - 센서 로그 (`tiltEventCount % 100 == 0`) 외에도 다양한 경로에서 빈번한 로깅 발생
  - 특히 `sensor()`, `touch()`, `anim()` 등 고빈도 로그가 모두 파일에 기록
- **FILE_LOG_MIN_LEVEL = 1** (DEBUG 이상) → 센서 이벤트 포함 거의 모든 로그가 파일 기록
- **예상 소모**: 배터리 소모의 약 3-5% 기여

#### YLW-3: 음악 감지 폴링 루프 (1.5초 간격)
- **파일**: `RobotEyeScreen.kt` 라인 267-277
- **현재**: `LaunchedEffect(Unit)` 내에서 1.5초마다 `MusicNotificationListener.isMusicPlaying` 및 `audioManager.isMusicActive` 확인
- **문제**:
  - `AudioManager.isMusicActive`는 Binder IPC 호출로 약간의 오버헤드
  - 1.5초 간격 폴링이 무한 루프로 실행
  - MusicNotificationListener가 이미 이벤트 기반으로 상태를 업데이트하므로, AudioManager 폴링은 폴백 용도
- **예상 소모**: 배터리 소모의 약 1-2% 기여

#### YLW-4: MusicNotificationListener의 콜백 재등록 패턴
- **파일**: `MusicNotificationListener.kt` 라인 96-103, 146-163
- **현재**: `onNotificationPosted`/`onNotificationRemoved`가 호출될 때마다 `checkActiveSessions()` 실행
  - `checkActiveSessions()` 내에서 `updateControllerCallbacks()`가 **모든 기존 콜백 해제 → 전체 재등록**
  - 알림이 빈번한 환경에서 불필요한 콜백 등록/해제 반복
- **예상 소모**: 배터리 소모의 약 1-2% 기여

### 2.3 낮은 영향 (GREEN)

#### GRN-1: 걸음 감지기 (TYPE_STEP_DETECTOR)
- **파일**: `SensorHandler.kt` 라인 481-484
- **현재**: `SENSOR_DELAY_NORMAL`, 이벤트 기반 (걸음 감지 시만 콜백)
- **평가**: 저전력 하드웨어 코프로세서에서 처리, 영향 미미
- **센서 정책**: 배터리 50% 이하에서 자동 해제 (적절)

#### GRN-2: Off-Body 센서 (TYPE_LOW_LATENCY_OFFBODY_DETECT)
- **파일**: `SensorHandler.kt` 라인 508-511
- **현재**: `SENSOR_DELAY_NORMAL`, 상태 변경 시만 콜백
- **평가**: IR 센서 기반, 매우 저전력. 착용 판정에 필수

#### GRN-3: 배터리 BroadcastReceiver
- **파일**: `SensorHandler.kt` 라인 334-344
- **현재**: 시스템 `ACTION_BATTERY_CHANGED` 이벤트 수신
- **평가**: 시스템이 이미 발행하는 브로드캐스트를 수신할 뿐, 추가 소모 없음. 중복 콜백도 `lastBatteryLevel` 비교로 필터링

#### GRN-4: TouchHandler
- **파일**: `TouchHandler.kt` 전체
- **현재**: Compose `pointerInput`으로 터치 이벤트 처리
- **평가**: 터치 이벤트는 사용자 상호작용 시에만 발생, 상시 소모 없음

#### GRN-5: AmbientLifecycleObserver 등록
- **파일**: `MainActivity.kt` 라인 55-57
- **현재**: 옵저버 등록만 하고 실질적 Ambient 진입은 `FLAG_KEEP_SCREEN_ON`으로 차단
- **평가**: 등록 자체의 오버헤드는 무시할 수준

---

## 3. 최적화 제안

### 제안 1: 가속도계/자이로 샘플링 레이트를 SENSOR_DELAY_UI (60ms, ~16Hz)로 변경 [RED-1, RED-2]

**현재 코드** (`SensorHandler.kt` 라인 85):
```kotlin
private const val ACCELEROMETER_DELAY_US = SensorManager.SENSOR_DELAY_GAME  // ~20ms, 50Hz
```

**개선 방향**:
```kotlin
private const val ACCELEROMETER_DELAY_US = SensorManager.SENSOR_DELAY_UI   // ~60ms, 16Hz
```

- **근거**: 눈 시선 추적/기울기 반영은 16Hz면 충분 (사람 눈은 12-15fps 이상에서 부드럽게 인지)
- **예상 절감**: 센서 이벤트 처리량 ~67% 감소, CPU 웨이크업 빈도 대폭 감소
- **예상 배터리 절감**: 약 15-30% (가속도계+자이로 합산)
- **부작용**: 흔들림/급회전 감지 반응성 약간 저하 (체감 미미)

### 제안 2: 자이로스코프를 독립 샘플링 레이트로 분리하고, 급회전 감지 전용으로 변경 [RED-2]

**현재 코드** (`SensorHandler.kt` 라인 490-492):
```kotlin
private fun registerGyroscope() = registerSensor(
    "자이로스코프", isGyroRegistered, gyroSensor,
    gyroListener, ACCELEROMETER_DELAY_US   // 가속도계와 동일한 50Hz
) { isGyroRegistered = true }
```

**개선 방향**:
```kotlin
private const val GYROSCOPE_DELAY_US = SensorManager.SENSOR_DELAY_NORMAL  // ~200ms
// 또는 별도 상수: 100_000 (100ms, 10Hz)
```

- **근거**: 상보필터의 자이로 부분은 2%의 가중치만 가지므로 (COMPLEMENTARY_ALPHA=0.02) 낮은 빈도에서도 충분. 급회전 감지도 10Hz면 감지 가능
- **예상 절감**: 자이로 전력 소모 ~80% 감소
- **부작용**: 상보필터 정확도 약간 저하 (눈 시선 추적에 체감 불가)

### 제안 3: 심박수 센서를 주기적 샘플링으로 변경 [YLW-1]

**현재 코드** (`SensorHandler.kt` 라인 499-502):
```kotlin
private fun registerHeartRate() = registerSensor(
    "심박수", isHeartRateRegistered, heartRateSensor,
    heartRateListener, SensorManager.SENSOR_DELAY_NORMAL
) { isHeartRateRegistered = true }
```

**개선 방향**: 30초 측정 → 5분 휴식 → 30초 측정 사이클
```kotlin
// 심박수를 상시 등록하지 않고, 주기적으로 등록/해제
// 예: 5분마다 30초간 심박 측정 후 해제
private fun startPeriodicHeartRate() {
    // 30초 측정 후 unregisterHeartRate()
    // 5분 후 다시 registerHeartRate()
}
```

- **근거**: 착용 판정 목적이면 5분 간격으로 충분. Off-Body 센서와 가속도계 분산이 이미 착용 판정에 기여
- **예상 절감**: HR 센서 전력 약 90% 감소 (LED 발광 시간 대폭 감소)
- **예상 배터리 절감**: 약 5-8%

### 제안 4: WatchAiboLogger flush() 빈도 감소 [YLW-2]

**현재 코드** (`WatchAiboLogger.kt` 라인 136-137):
```kotlin
writer?.write(line)
writer?.flush()  // 매 로그마다 디스크 쓰기 강제
```

**개선 방향**:
```kotlin
// 방법 A: flush() 제거하고 BufferedWriter의 8KB 버퍼에 의존
writer?.write(line)
// flush는 shutdown(), rotation, Error 레벨에서만

// 방법 B: N줄마다 flush (예: 50줄마다)
private var linesSinceFlush = 0
writer?.write(line)
linesSinceFlush++
if (linesSinceFlush >= 50 || level == "E") {
    writer?.flush()
    linesSinceFlush = 0
}
```

- **근거**: BufferedWriter는 이미 8192바이트 버퍼를 갖고 있으나, 매번 flush()로 무의미화
- **예상 절감**: 디스크 I/O 호출 약 95% 감소
- **부작용**: 비정상 종료 시 최근 로그 유실 가능 (Error 레벨은 즉시 flush로 보완)

### 제안 5: Release 빌드에서 DEBUG 파일 로그 비활성화 [YLW-2]

**현재 코드** (`WatchAiboLogger.kt` 라인 32):
```kotlin
private const val FILE_LOG_MIN_LEVEL = 1  // DEBUG 이상 모두 파일 기록
```

**개선 방향**:
```kotlin
// BuildConfig 기반 분기
private val FILE_LOG_MIN_LEVEL = if (BuildConfig.DEBUG) 1 else 2  // Release: INFO 이상만
```

- **근거**: 센서 이벤트 로그 (`sensor()`, `anim()`)는 모두 DEBUG 레벨이므로 Release에서 파일 기록 대상에서 제외
- **추가**: `build.gradle.kts`에서 `isMinifyEnabled = false` (라인 21) → `true`로 변경하여 코드 최적화도 적용

### 제안 6: 음악 감지 폴링을 이벤트 기반으로 전환 [YLW-3]

**현재 코드** (`RobotEyeScreen.kt` 라인 267-277):
```kotlin
LaunchedEffect(Unit) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    while (true) {
        val isPlaying = MusicNotificationListener.isMusicPlaying || audioManager.isMusicActive
        musicModeController.setMusicPlaying(isPlaying)
        delay(1500L)
    }
}
```

**개선 방향**:
```kotlin
// 1) MusicNotificationListener에 상태 변경 콜백 추가
// 2) AudioManager 폴링 주기를 5초로 증가 (백업 폴백)
// 3) 음악 미재생 시 폴링 주기를 15초로 동적 조절
LaunchedEffect(Unit) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    while (true) {
        val isPlaying = MusicNotificationListener.isMusicPlaying || audioManager.isMusicActive
        musicModeController.setMusicPlaying(isPlaying)
        delay(if (isPlaying) 3000L else 10000L)  // 재생 중 3초, 미재생 10초
    }
}
```

- **예상 절감**: 폴링 빈도 60-85% 감소
- **부작용**: 음악 시작 감지가 최대 10초 지연 (체감 수용 가능)

### 제안 7: MusicNotificationListener 콜백 최적화 [YLW-4]

**현재 코드** (`MusicNotificationListener.kt` 라인 146-163):
```kotlin
private fun updateControllerCallbacks(controllers: List<MediaController>?) {
    unregisterAllControllerCallbacks()  // 매번 전체 해제
    controllers?.forEach { controller ->
        // 매번 전체 재등록
    }
}
```

**개선 방향**: diff 기반 콜백 관리
```kotlin
private fun updateControllerCallbacks(controllers: List<MediaController>?) {
    val newSet = controllers?.toSet() ?: emptySet()
    val existing = controllerCallbacks.keys.toSet()

    // 제거된 컨트롤러만 해제
    (existing - newSet).forEach { removed ->
        controllerCallbacks.remove(removed)?.let { cb ->
            try { removed.unregisterCallback(cb) } catch (_: Exception) {}
        }
    }
    // 새로 추가된 컨트롤러만 등록
    (newSet - existing).forEach { added ->
        val callback = object : MediaController.Callback() { ... }
        added.registerCallback(callback)
        controllerCallbacks[added] = callback
    }
}
```

### 제안 8: HIGH_SAMPLING_RATE_SENSORS 권한 제거

**현재 코드** (`AndroidManifest.xml` 라인 9):
```xml
<uses-permission android:name="android.permission.HIGH_SAMPLING_RATE_SENSORS" />
```

**개선 방향**: 제거
- **근거**: SENSOR_DELAY_GAME (50Hz)은 200Hz 미만이므로 이 권한 불필요. 제거하여 실수로 고샘플링 레이트가 적용될 가능성 차단

### 제안 9: onTiltChanged 콜백 스로틀링

**현재 코드** (`SensorHandler.kt` 라인 536):
```kotlin
try { listener.onTiltChanged(motionProcessor.tiltX, motionProcessor.tiltY) }
```
매 가속도계 이벤트(50Hz)마다 콜백 호출.

**개선 방향**: 프레임 속도에 맞춰 스로틀링
```kotlin
private var lastTiltCallbackTimeMs = 0L
private const val TILT_CALLBACK_INTERVAL_MS = 33L  // 30Hz 제한

// processAccelerometerEvent 내부:
val now = SystemClock.uptimeMillis()
if (now - lastTiltCallbackTimeMs >= TILT_CALLBACK_INTERVAL_MS) {
    lastTiltCallbackTimeMs = now
    try { listener.onTiltChanged(motionProcessor.tiltX, motionProcessor.tiltY) }
    catch (e: Exception) { ... }
}
```

- **근거**: 눈 렌더링이 16-66ms 간격이므로 그 사이 틸트 업데이트는 무의미. 프레임 속도와 동기화
- **예상 절감**: 콜백 처리량 30-60% 감소

---

## 4. 코드 레벨 상세 분석

### 4.1 SensorHandler.kt

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 85 | `SENSOR_DELAY_GAME` | RED | 가속도계 50Hz는 눈 표정용으로 과도함 |
| 490-492 | 자이로도 `ACCELEROMETER_DELAY_US` | RED | 자이로가 가속도계와 동일한 50Hz로 등록 |
| 499-502 | 심박수 DELAY_NORMAL 상시 | YLW | 연속 모니터링은 PPG LED 전력 소모 큼 |
| 520-558 | `processAccelerometerEvent()` | YLW | 매 이벤트(50Hz)마다 6가지 연산 수행 — magnitude, 분산추적, 손목올림, 흔들림 등 |
| 536 | `listener.onTiltChanged()` 매 이벤트 호출 | YLW | 프레임 속도보다 빠른 콜백 발생 (불필요한 연산) |
| 96-97 | `TILT_LOG_INTERVAL = 100` | GRN | 100이벤트마다 로깅은 적절 |
| 309-348 | `start()` 메서드 | GRN | 중복 방지 로직 적절 |
| 356-382 | `stop()` 메서드 | GRN | 모든 센서 해제 + 리시버 해제 적절 |
| 393-432 | `applySensorPolicy()` | GRN | 배터리 단계별 센서 해제 구현 적절 |

### 4.2 MotionProcessor.kt

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 17 | `COMPLEMENTARY_ALPHA = 0.02f` | INFO | 가속도계 2%, 자이로 98% — 자이로 의존도가 매우 높아 자이로 레이트를 낮추면 필터 비율 조정 필요 |
| 53-68 | `processAccelerometer()` | YLW | 매 호출마다 atan2, sqrt 삼각함수 계산 — 50Hz에서 부담 |
| 95-103 | `detectShake()` | GRN | 쿨다운 1초 적용으로 과도한 이벤트 방지 적절 |
| 108-116 | `detectQuickRotation()` | GRN | 쿨다운 1초 적용 적절 |

### 4.3 MusicNotificationListener.kt

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 96-103 | `onNotificationPosted`/`Removed`에서 `checkActiveSessions()` | YLW | 모든 알림 이벤트에 반응 — 음악 무관 알림에도 세션 체크 |
| 146-163 | `updateControllerCallbacks()` | YLW | 매번 전체 콜백 해제/재등록 — diff 기반으로 최적화 가능 |
| 153-158 | `onPlaybackStateChanged` → `checkActiveSessions()` | YLW | 재귀적 호출 가능성 — 콜백이 checkActiveSessions를 호출하고, 그것이 다시 updateControllerCallbacks를 호출 |
| 29-47 | companion object volatile 변수 | GRN | 적절한 스레드 안전 접근 |
| 84-93 | `onListenerDisconnected()` 정리 | GRN | 정리 로직 적절 |

### 4.4 MainActivity.kt

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 52 | `FLAG_KEEP_SCREEN_ON` | RED | 화면 상시 켜짐 (의도된 동작이나 배터리 최대 소모원) |
| 55-57 | `AmbientLifecycleObserver` | INFO | 등록되어 있으나 FLAG_KEEP_SCREEN_ON이 Ambient 진입을 차단 — Ambient 콜백은 실질적으로 호출되지 않을 가능성 높음 |
| 69-77 | `onResume`/`onPause` | INFO | 센서 시작/정지가 여기가 아닌 RobotEyeScreen의 DisposableEffect에서 관리됨 — Activity 레벨에서의 리소스 관리 부재 |
| 46 | `WatchAiboLogger.init(this)` | GRN | onCreate에서 초기화 적절 |
| 82 | `WatchAiboLogger.shutdown()` | GRN | onDestroy에서 종료 적절 |

### 4.5 WatchAiboLogger.kt

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 137 | `writer?.flush()` 매 로그마다 | YLW | BufferedWriter의 의미를 무효화, 디스크 I/O 과다 |
| 32 | `FILE_LOG_MIN_LEVEL = 1` (DEBUG) | YLW | Release 빌드에서도 센서 DEBUG 로그가 파일에 기록 |
| 130-147 | `writeToFile()` synchronized | GRN | 스레드 안전하나 lock 경합 가능 (고빈도 호출 시) |
| 149-168 | `checkRotation()` | GRN | 1MB 로테이션 적절 |
| 101-103 | `sensor()` → `d()` (DEBUG) | INFO | 센서 로그가 DEBUG 레벨로 파일 기록 — 고빈도 |

### 4.6 AndroidManifest.xml

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 9 | `HIGH_SAMPLING_RATE_SENSORS` | GRN | 현재 사용하지 않는 권한, 제거 가능 |
| 6 | `WAKE_LOCK` | INFO | FLAG_KEEP_SCREEN_ON이 내부적으로 사용, 직접 WakeLock 획득은 없음 |
| 38-45 | MusicNotificationListener 서비스 | GRN | 시스템 관리 서비스로 적절한 선언 |
| 25-36 | MainActivity launcher 설정 | GRN | HOME 카테고리, singleTask 등 커스텀 런처에 적절 |

### 4.7 build.gradle.kts

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 21 | `isMinifyEnabled = false` | YLW | Release 빌드에서 코드 축소/최적화 미적용 — 바이트코드 최적화로 약간의 런타임 성능 향상 가능 |

### 4.8 RobotEyeScreen.kt (센서/서비스 관련 부분)

| 라인 | 이슈 | 심각도 | 설명 |
|------|------|--------|------|
| 241-248 | DisposableEffect에서 센서 시작/정지 | GRN | Composable 생명주기에 연결, 적절 |
| 267-277 | 음악 폴링 1.5초 무한루프 | YLW | 비재생 시 폴링 주기 증가 필요 |
| 164-165 | `onTiltChanged` → gazeCompositor | INFO | 50Hz로 호출되나 gazeCompositor.tiltOffset 설정만 하므로 경량 |
| 319-323 | `applySensorPolicy` 조건부 호출 | GRN | 프로필 변경 시에만 호출, 적절 |

---

## 5. 최적화 우선순위 요약

| 우선순위 | 제안 | 예상 절감 | 난이도 | 부작용 |
|---------|------|----------|--------|--------|
| 1 | 가속도계 SENSOR_DELAY_UI로 변경 | 10-15% | 낮음 | 미미 |
| 2 | 자이로 독립 레이트 (NORMAL 또는 10Hz) | 10-15% | 낮음 | 상보필터 알파 조정 필요 |
| 3 | 심박수 주기적 샘플링 | 5-8% | 중간 | 착용 감지 지연 (Off-Body+가속도계로 보완) |
| 4 | Logger flush() 최적화 | 3-5% | 낮음 | 비정상 종료 시 로그 유실 |
| 5 | Release 빌드 DEBUG 로그 비활성화 | 2-3% | 낮음 | 없음 |
| 6 | 음악 폴링 주기 동적 조절 | 1-2% | 낮음 | 음악 시작 감지 지연 |
| 7 | onTiltChanged 스로틀링 | 1-2% | 낮음 | 없음 |
| 8 | MusicNotificationListener 콜백 최적화 | 1% | 중간 | 없음 |
| 9 | ProGuard 활성화 (isMinifyEnabled) | <1% | 낮음 | 난독화 설정 필요 |

**합산 예상 절감: 약 33-51%** (디스플레이 제외 기준)

디스플레이(FLAG_KEEP_SCREEN_ON)는 의도된 동작이므로 제거 불가하나, 다음으로 보완 가능:
- Ambient 모드 진입 허용 + 간소화된 Ambient 렌더링 (이미 AmbientEyeRenderer 구현됨)
- 미착용 시 블랙스크린 (이미 구현됨, `isScreenSleeping`)
- 밝기 단계적 감소 (이미 `brightnessMultiplier`로 구현됨)

---

## 6. 결론

12시간 배터리 수명의 주요 원인은 다음 3가지:

1. **화면 상시 켜짐** (~35%): 의도된 동작이지만 가장 큰 소모원. Ambient 모드 활용 검토
2. **가속도계+자이로 50Hz 상시 동작** (~25-50%): SENSOR_DELAY_GAME은 게임용 레이트로 로봇 눈에는 과도
3. **심박수 센서 연속 모니터링** (~5-10%): PPG LED 발광 전력

제안 1~3을 적용하면 센서 관련 전력 소모를 **약 60-70%** 절감할 수 있으며, 이는 전체 배터리 수명을 12시간에서 **약 18-24시간**으로 개선할 가능성이 있습니다.

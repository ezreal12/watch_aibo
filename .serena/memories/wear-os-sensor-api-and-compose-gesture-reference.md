# Wear OS 센서 API + Compose 제스처 API 레퍼런스 (2026-03-27)

## 1. Compose detectDragGestures API

```kotlin
Modifier.pointerInput(Unit) {
    detectDragGestures(
        onDragStart = { offset -> /* 드래그 시작 위치 */ },
        onDrag = { change, dragAmount ->
            // change.position.x/y = 현재 손가락 절대 위치
            // dragAmount = 이전 프레임 대비 이동량
            change.consume()
        },
        onDragEnd = { /* 손가락 뗌 */ },
        onDragCancel = { /* 다른 제스처가 가로챔 */ }
    )
}
```

- `detectDragGestures`는 touch slop(최소 이동 거리) 이후 연속 위치 업데이트 제공
- `detectTapGestures`와 **같은 pointerInput 블록에서 동시 사용 불가** (하나만 소비)
- 별도 pointerInput 블록으로 분리하거나, `awaitEachGesture`로 직접 구현 필요

## 2. Off-Body Detection (TYPE_LOW_LATENCY_OFFBODY_DETECT)

```kotlin
val offBodySensor = sensorManager.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT)
// null이면 디바이스가 이 센서를 지원하지 않음 → 방어 코드 필요

// 콜백:
override fun onSensorChanged(event: SensorEvent) {
    if (event.sensor.type == Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT) {
        val isOnBody = event.values[0] == 1.0f  // 1.0 = 착용, 0.0 = 미착용
    }
}
```

- API 26+ (Android 8.0+) 표준 센서
- `BODY_SENSORS` 퍼미션 필요 (watch_aibo에 이미 선언됨)
- Galaxy Watch 4+에서 확인됨, TicWatch Pro 5 Enduro에서는 **미확인** → null 체크 필수
- 배터리 영향 매우 낮음 (하드웨어 기반 감지)

## 3. Heart Rate Monitoring

### Option A: SensorManager (단순, 직접)
```kotlin
val hrSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE)
sensorManager.registerListener(listener, hrSensor, SensorManager.SENSOR_DELAY_NORMAL)

// 콜백:
override fun onSensorChanged(event: SensorEvent) {
    val bpm = event.values[0]  // 심박수 (float)
    val accuracy = event.accuracy  // 0=unreliable, 1=low, 2=medium, 3=high
}
```

- 포그라운드 앱에서 직접 사용 가능 (watch_aibo는 런처라 항상 포그라운드)
- 배터리 영향: "Medium" (Android 공식 문서)
- SENSOR_DELAY_NORMAL (~200ms) 이면 배터리 합리적
- BODY_SENSORS 퍼미션 필요 (이미 선언됨)

### Option B: Health Services API (권장이지만 복잡)
- `androidx.health.services.client` 의존성 필요
- PassiveMonitoringClient로 백그라운드 모니터링 가능
- 배터리 최적화가 더 나음 (배치 처리)
- 구현 복잡도 높음

### 결론: 우리 앱은 포그라운드 런처이므로 Option A (SensorManager) 사용
- 심박수는 행동 모듈레이션용 (정밀도 불필요)
- 5초 간격 샘플링이면 배터리 영향 최소

## 4. Gyroscope + Complementary Filter

```
angle = α * accel_angle + (1 - α) * (prev_angle + gyro_rate * Δt)
```

- α = 0.02 (2% 가속도계 + 98% 자이로) - 드리프트 보정 + 낮은 노이즈
- 자이로: 각속도(rad/s) 제공, 적분하여 각도 계산
- 가속도계: 중력 벡터로 절대 각도 계산 (정적일 때만 정확)
- 상보필터: 자이로의 드리프트를 가속도계로 보정

```kotlin
// 가속도계에서 틸트 각도 계산
val accelPitch = atan2(accelY, sqrt(accelX*accelX + accelZ*accelZ))
val accelRoll = atan2(-accelX, accelZ)

// 자이로에서 각도 변화 적분
val gyroPitch = prevPitch + gyroX * dt
val gyroRoll = prevRoll + gyroY * dt

// 상보필터 적용
val alpha = 0.02f
val pitch = alpha * accelPitch + (1 - alpha) * gyroPitch
val roll = alpha * accelRoll + (1 - alpha) * gyroRoll
```

## 5. FLAG_KEEP_SCREEN_ON 동적 제어

```kotlin
// 화면 켜기
window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
// 화면 끄기 허용
window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
```

- UI 스레드에서 호출해야 함
- Activity의 window 객체 필요 → RobotEyeScreen에서 직접 접근 불가
- LocalContext.current를 통해 Activity 참조 필요
- 또는 콜백 패턴으로 MainActivity에 전달

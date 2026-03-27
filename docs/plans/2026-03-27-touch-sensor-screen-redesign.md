# 터치 재설계 + 센서 확장 + 화면 ON/OFF + 성격 단순화 플랜

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 롱프레스 제거, 드래그 시선/쓰다듬기 분리, 자이로/심박/Off-Body 센서 추가, 시간대 성격 제거, 미착용+미충전 시 화면 OFF

**Architecture:** TouchHandler를 눈 바운딩박스 기반 드래그 분기로 재설계, SensorHandler에 자이로+심박+오프바디 추가(상보필터), BehaviorController에서 시간대 성격 제거 후 심박 배율 레이어 추가, MainActivity에서 동적 FLAG_KEEP_SCREEN_ON 제어

**Tech Stack:** Kotlin, Jetpack Compose, Android SensorManager, Wear OS 4

---

## Phase 1: 독립 변경 (병렬 4개)

### Task 1: EyeRenderer 바운딩박스 노출

**Files:** Modify `app/src/main/java/com/watchaibo/renderer/EyeRenderer.kt`

EyeRenderer의 `renderEye()` 함수에서 계산하는 왼쪽/오른쪽 눈의 Rect를 외부에서 읽을 수 있도록 노출.

- Composable 외부에서 접근 가능한 상태 홀더 필요
- `EyeBounds` data class 생성: `leftEyeRect: Rect, rightEyeRect: Rect`
- Canvas 렌더링 시 계산된 좌표를 EyeBounds에 저장
- RobotEyeScreen에서 `remember { mutableStateOf(EyeBounds()) }`로 관리

**Commit:** `feat: expose eye bounding boxes from EyeRenderer`

---

### Task 2: TouchHandler 재설계

**Files:** Modify `app/src/main/java/com/watchaibo/input/TouchHandler.kt`

#### 변경 사항:
1. `TouchEventListener`에서 `onLongPress()` 제거, `onDragGaze(x, y)` 추가
2. `detectTapGestures`에서 `onLongPress` 파라미터 제거
3. 기존 `awaitEachGesture` 블록을 `detectDragGestures`로 교체:
   - `onDragStart`: 시작점 기록
   - `onDrag`: 매 프레임 `change.position` → 눈 영역이면 쓰다듬기 카운트, 아니면 시선 추적
   - `onDragEnd`: 쓰다듬기 판정 마무리
4. 눈 영역 판정을 위해 `eyeBoundsProvider: () -> EyeBounds?` 파라미터 추가

#### 드래그 분기 로직:
```
드래그 시작점이 눈 바운딩박스(+패딩 20dp) 안이면 → petting 모드
드래그 시작점이 눈 바운딩박스 밖이면 → gaze 모드
```

**Commit:** `feat: redesign TouchHandler - remove long press, add drag gaze/petting split`

---

### Task 3: SensorHandler 센서 추가

**Files:** Modify `app/src/main/java/com/watchaibo/input/SensorHandler.kt`

현재 560줄 → 600줄 제한 고려. 새 센서 로직은 별도 파일로 분리 검토.

#### 3-1. SensorEventListener 인터페이스 확장
```kotlin
fun onHeartRateChanged(bpm: Float, accuracy: Int)
fun onWearingStateChanged(isWearing: Boolean)
fun onShakeDetected()        // 가속도계 급변
fun onQuickRotationDetected() // 자이로 급회전
```

#### 3-2. 자이로스코프 등록 + 상보필터
- `TYPE_GYROSCOPE` 등록 (SensorPolicy에 따라 on/off)
- 가속도계+자이로 상보필터: `α=0.02`
- 결과를 `onTiltChanged()`에 반영 (기존 콜백 재사용)

#### 3-3. 심박수 등록
- `TYPE_HEART_RATE` 등록 (SENSOR_DELAY_NORMAL)
- 정확도 체크 (`accuracy >= SENSOR_STATUS_ACCURACY_LOW`)
- `onHeartRateChanged(bpm, accuracy)` 콜백

#### 3-4. Off-Body 등록
- `TYPE_LOW_LATENCY_OFFBODY_DETECT` (null이면 무시)
- `onWearingStateChanged(isWearing)` 콜백

#### 3-5. 흔들림/급회전 감지
- 가속도계: 3축 합성 가속도 > 20 m/s² → `onShakeDetected()` (2초 쿨다운)
- 자이로: 각속도 > 5 rad/s → `onQuickRotationDetected()` (2초 쿨다운)

**파일 분리:** SensorHandler가 600줄 초과 시 `MotionProcessor.kt` (상보필터+제스처감지)로 분리

**Commit:** `feat: add gyroscope, heart rate, off-body sensors with complementary filter`

---

### Task 4: BehaviorController 단순화 + HR 배율

**Files:** Modify `app/src/main/java/com/watchaibo/behavior/BehaviorController.kt`

#### 4-1. 시간대 성격 제거
- `getPersonalityForTime()` 삭제
- `checkTimeBasedPersonality()` 삭제
- `getCurrentHour()` 삭제
- `currentMode` 초기화를 고정값으로: 새 `NEUTRAL_BASE` 모드
- 또는 단순히 고정 파라미터 사용

#### 4-2. 고정 중립 파라미터
```kotlin
val NEUTRAL_BASE = BehaviorParams(
    blinkSpeed = 1.0f,
    gazeSpeed = 1.0f,
    gazeFrequency = 1.0f,
    idleEyeOpenness = 0.85f,
    reactionIntensity = 1.0f,
    baseEmotion = Emotion.NEUTRAL
)
```

#### 4-3. 심박수 배율 메서드 추가
```kotlin
fun onHeartRateChanged(bpm: Float) {
    heartRateMultiplier = when {
        bpm <= 60f -> 0.5f
        bpm <= 80f -> 1.0f
        bpm <= 110f -> 1.5f
        else -> 2.0f
    }
}
```

`computeCurrentParams()`에서 heartRateMultiplier를 blinkSpeed, gazeSpeed, reactionIntensity에 곱함.

#### 4-4. 유지할 기능
- 손목 올림 반응 (onWristRaise)
- 걷기 오버라이드 (onWalking)
- 오래 안봄 감지 (checkLongAbsence)
- 유휴 보간 (CALM_CAT → 고정 idle 파라미터)

**Commit:** `feat: remove time-based personality, add heart rate multiplier`

---

## Phase 2: 통합 (Phase 1 완료 후)

### Task 5: MainActivity 화면 ON/OFF

**Files:** Modify `app/src/main/java/com/watchaibo/MainActivity.kt`

- `onScreenStateChanged` 콜백을 RobotEyeScreen에서 받을 수 있도록
- `updateScreenState(shouldBeOn: Boolean)` 메서드 추가
- `shouldBeOn = isWearing OR isCharging`
- 동적 `FLAG_KEEP_SCREEN_ON` add/clear

**Commit:** `feat: dynamic screen ON/OFF based on wearing and charging state`

---

### Task 6: RobotEyeScreen 통합

**Files:** Modify `app/src/main/java/com/watchaibo/ui/RobotEyeScreen.kt`

- 새 센서 콜백 구현 (HR, wearing, shake, rotation)
- 눈 바운딩박스를 TouchHandler에 전달
- 심박수 → BehaviorController.onHeartRateChanged() 연결
- 착용 상태 + 충전 상태 → 화면 ON/OFF 로직
- 흔들림 → SURPRISED 스파크, 급회전 → DIZZY
- IdleLifeController 스파크 간격을 HR 배율로 조절

**Commit:** `feat: integrate new sensors and touch redesign into RobotEyeScreen`

---

## Phase 3: 빌드 + 테스트

### Task 7: 빌드 및 배포
### Task 8: 테스트 검증

---

## 병렬 실행 계획

```
Phase 1 (병렬 4개):
  Agent A: Task 1 (EyeRenderer 바운딩박스)
  Agent B: Task 2 (TouchHandler 재설계)
  Agent C: Task 3 (SensorHandler 센서 추가)
  Agent D: Task 4 (BehaviorController 단순화)

Phase 2 (Phase 1 후, 순차):
  Main: Task 5 (MainActivity 화면 제어)
  Main: Task 6 (RobotEyeScreen 통합)

Phase 3 (Phase 2 후):
  Main: Task 7 (빌드)
  Main: Task 8 (테스트)
```

# 레이어드 합성 아키텍처 재설계 + 센서/스파크 튜닝

**Goal:** 시선·표정·감정이 독립 레이어로 동시 합성되도록 아키텍처 재설계, 센서 임계값 조정, 화면 OFF, 스파크 빈도 개선, 로그 정리

**Architecture:** GazeCompositor(REPLACE/ADDITIVE 레이어) + ExpressionCompositor(REPLACE/ADDITIVE/MULTIPLY 레이어) + OLED 블랙스크린 절전

---

## 승인된 결정 요약

| 항목 | 결정 |
|------|------|
| 시선 제어 | 레이어드 합성 (idle=REPLACE, tilt=ADDITIVE, drag=REPLACE priority) |
| Shake 임계값 | 20 → **12 m/s²** |
| Rotation 임계값 | 5 → **2 rad/s** |
| 제스처 쿨다운 | 2초 → **1초** |
| 화면 OFF | FLAG 해제 대신 **OLED 블랙스크린 렌더링** (PIN 문제 회피) |
| 미착용 대기 | **1분** (가속도계 분산 + Off-Body OR) |
| 스파크 간격 | 20-45초 → **8-20초** |
| 스파크 지속 | 1.2초 → **1.5-2초** |
| SURPRISED→HAPPY | 전역 LaunchedEffect **제거**, 탭 리스너 내부에서만 처리 |
| 스파크 감정 풀 | 3개 → **6개** [CURIOUS, SURPRISED, HAPPY, SAD, LOVE, STAR] |
| HR배율 → 스파크 | 스파크 간격에 HR배율 적용 (간격 ÷ HR배율) |
| 로그 정리 | 값 변경 시에만 로깅, 반복 스팸 제거 |

---

## Phase 1: 레이어드 합성 아키텍처 (병렬 2개)

### Task 1: GazeCompositor 생성

**Files:** New `app/src/main/java/com/watchaibo/engine/GazeCompositor.kt`

GazeController를 대체하는 레이어 기반 시선 합성기.

#### 1-1. GazeBlendMode enum
```kotlin
enum class GazeBlendMode { REPLACE, ADDITIVE }
```

#### 1-2. GazeLayerController class
- `currentX`, `currentY`: 현재 보간 위치
- `targetX`, `targetY`: 목표 위치
- `weight`: 0=비활성, 1=활성 (weight decay 지원)
- `blendMode`: REPLACE or ADDITIVE
- `priority`: REPLACE 레이어 간 우선순위
- `lerpSpeed`: 레이어별 독립 보간 속도
- `update(deltaTimeMs)`: 독립적 lerp 보간

#### 1-3. GazeCompositor class
내장 레이어 4개:
- `idleGaze`: REPLACE, priority=0, weight=항상 1.0
  - 내부 타이머로 1.5~4초 간격 randomLook (기존 GazeController idle 로직 이동)
  - Idle 간격에 speedMultiplier 적용
- `tiltOffset`: ADDITIVE, weight=항상 1.0
  - 가속도계 값 × 0.2 스케일로 미세 오프셋
- `tapTarget`: REPLACE, priority=5
  - 탭 후 weight=1.0, 2초에 걸쳐 weight decay → 0
- `touchDrag`: REPLACE, priority=10
  - 드래그 중 weight=1.0, 종료 시 즉시 weight=0

`composite(deltaTimeMs) → Pair<Float, Float>`:
1. 모든 레이어 개별 update
2. weight > 0인 REPLACE 중 최고 priority → base
3. ADDITIVE 레이어 합산
4. 클램핑 (-1~1)

`setSpeed(multiplier)`: idle 간격 조절용

**GazeController.kt는 삭제하지 않고 GazeCompositor로 대체 사용.**

**Commit:** `feat: add GazeCompositor with layered blend (replace/additive)`

---

### Task 2: ExpressionCompositor 생성

**Files:** New `app/src/main/java/com/watchaibo/engine/ExpressionCompositor.kt`

표정 합성을 명시적 레이어 스택으로 처리.

`composite()` 메서드:
```
Input:
  - emotionExpression: EyeExpression  (REPLACE base)
  - microOpenness: Float              (ADDITIVE)
  - microHeight: Float                (ADDITIVE)
  - blinkProgress: Float              (MULTIPLY mask on eyeOpenness)
  - eyeScale: Float                   (MULTIPLY on leftEyeScale/rightEyeScale)

Output: EyeExpression

순서:
  1. base = emotionExpression
  2. + microOpenness → eyeOpenness
  3. + microHeight → eyeHeight
  4. × (1 - blinkProgress) → eyeOpenness
  5. × eyeScale → leftEyeScale, rightEyeScale
  6. clamp all values
```

이 클래스는 상태를 갖지 않는 순수 함수형 합성기.

**Commit:** `feat: add ExpressionCompositor for layered expression blending`

---

## Phase 2: 센서 + 스파크 튜닝 (병렬 3개)

### Task 3: MotionProcessor 임계값 조정

**Files:** Modify `app/src/main/java/com/watchaibo/input/MotionProcessor.kt`

- `SHAKE_THRESHOLD`: 20f → **12f**
- `QUICK_ROTATION_THRESHOLD`: 5f → **2f**
- `GESTURE_COOLDOWN_MS`: 2000L → **1000L**
- `System.currentTimeMillis()` → `SystemClock.uptimeMillis()` (일관성)

**Commit:** `feat: lower shake/rotation thresholds for better detection`

---

### Task 4: IdleLifeController 스파크 튜닝

**Files:** Modify `app/src/main/java/com/watchaibo/engine/IdleLifeController.kt`

#### 4-1. 스파크 간격/지속 변경
- `SPARK_MIN_INTERVAL_MS`: 20000 → **8000**
- `SPARK_MAX_INTERVAL_MS`: 45000 → **20000**
- `SPARK_DURATION_MS`: 1200 → **1800** (1.5~2초 사이, 고정 1.8초)

#### 4-2. 스파크 감정 풀 확장
```kotlin
private val SPARK_EMOTIONS = listOf(
    Emotion.CURIOUS,
    Emotion.SURPRISED,
    Emotion.HAPPY,
    Emotion.SAD,
    Emotion.LOVE,
    Emotion.STAR
)
```

#### 4-3. HR 배율 적용
- `heartRateMultiplier: Float` 프로퍼티 추가
- 스파크 간격 계산 시: `interval = randomRange(min, max) / heartRateMultiplier`
- 성격 감정 간격도 동일 적용

**Commit:** `feat: tune spark frequency, expand emotion pool, apply HR multiplier`

---

### Task 5: OLED 블랙스크린 절전 + 가속도계 미착용 감지

**Files:** Modify `SensorHandler.kt`, `RobotEyeScreen.kt`

#### 5-1. SensorHandler: 가속도계 분산 기반 미착용 추정
- 최근 60초간 가속도계 magnitude의 분산(variance) 추적
- 슬라이딩 윈도우: 1초 간격으로 magnitude 평균 저장 (60개 샘플)
- 분산 < 임계값(0.1 m/s²) + 60초 지속 → `onWearingStateChanged(false)` 호출
- 분산 > 임계값 → `onWearingStateChanged(true)` 호출

#### 5-2. RobotEyeScreen: 블랙스크린 모드
- `isScreenSleeping` 상태 변수 추가
- 조건: `!isDeviceWearing && !isDeviceCharging` → `isScreenSleeping = true`
- `isScreenSleeping` 시:
  - EyeRenderer/AmbientEyeRenderer 숨김 (순수 Color.Black만 표시)
  - 프레임 루프 delay를 500ms로 증가 (~2 FPS)
  - IdleLife/BehaviorController 업데이트 스킵
- 복귀 조건: `isDeviceWearing || isDeviceCharging` → 즉시 `isScreenSleeping = false`

#### 5-3. MainActivity: FLAG_KEEP_SCREEN_ON 항상 유지
- `updateScreenKeepOn()` 메서드 제거 (더 이상 FLAG 해제하지 않음)
- `onScreenStateChanged` 콜백 제거
- FLAG_KEEP_SCREEN_ON은 onCreate에서 한 번만 설정

**Commit:** `feat: OLED black screen sleep mode with accelerometer idle detection`

---

## Phase 3: 통합 + 로그 정리

### Task 6: RobotEyeScreen 통합

**Files:** Modify `app/src/main/java/com/watchaibo/ui/RobotEyeScreen.kt`

#### 6-1. GazeController → GazeCompositor 교체
- `gazeController` 제거, `gazeCompositor` 사용
- `onTiltChanged` → `gazeCompositor.tiltOffset.setTarget(tiltX * 0.2f, tiltY * 0.2f)`
- `onDragGaze` → `gazeCompositor.touchDrag.setTarget(x, y); weight=1.0`
- `onTap` → `gazeCompositor.tapTarget.setTarget(x, y); weight=1.0`
- 프레임 루프: `val (gazeX, gazeY) = gazeCompositor.composite(deltaTimeMs)`

#### 6-2. ExpressionCompositor 사용
- EyeState 합성부를 `expressionCompositor.composite()` 호출로 교체

#### 6-3. SURPRISED→HAPPY 전역 LaunchedEffect 제거
- `LaunchedEffect(emotionEngine.currentEmotion)` 블록 삭제
- 대신 `touchListener.onTap()` 내부에서 코루틴으로 처리:
  ```kotlin
  onTap → SURPRISED → 800ms delay → HAPPY (INTERACTION priority)
  ```

#### 6-4. HR 배율 → IdleLife 연결
- `onHeartRateChanged` 콜백에서 `idleLifeController.heartRateMultiplier = behaviorController의 배율` 설정

#### 6-5. 블랙스크린 모드 통합
- `isScreenSleeping` 상태에 따라 렌더링/업데이트 분기

**Commit:** `feat: integrate compositors, remove SURPRISED→HAPPY global chain`

---

### Task 7: 로그 정리

**Files:** 여러 파일 (BlinkController, GazeCompositor, PowerProfileManager, BehaviorController 등)

원칙:
- 값이 실제로 **변경된 경우에만** 로깅 (`if (newValue != oldValue)`)
- 매 프레임 반복 로그 **제거** (PowerProfile 매 프레임 로깅 등)
- `D` (debug) 레벨의 매 프레임 로그 → 필요한 것만 남기고 제거
- 센서 기울기 로그: 30이벤트마다 → **100이벤트마다** 또는 값 변화 시에만

**Commit:** `refactor: reduce log spam, log only on actual value changes`

---

## Phase 4: 빌드 + 테스트

### Task 8: 빌드 및 배포
### Task 9: 테스트 검증

---

## 병렬 실행 계획

```
Phase 1 (병렬 2개):
  Agent A: Task 1 (GazeCompositor)
  Agent B: Task 2 (ExpressionCompositor)

Phase 2 (Phase 1 후, 병렬 3개):
  Agent C: Task 3 (MotionProcessor 임계값)
  Agent D: Task 4 (IdleLife 스파크 튜닝)
  Agent E: Task 5 (블랙스크린 + 미착용 감지)

Phase 3 (Phase 2 후, 순차):
  Main: Task 6 (RobotEyeScreen 통합)
  Main: Task 7 (로그 정리)

Phase 4 (Phase 3 후):
  Main: Task 8 (빌드)
  Main: Task 9 (테스트)
```

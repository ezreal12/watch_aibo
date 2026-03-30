# Robot Eye Music Mode Architecture Research

> 작성일: 2026-03-27
> 주제: 음악 감지 → 로봇 눈 음악 반응 모드 + 기존 아키텍처 통합

---

## 1. 현재 아키텍처 분석

### 1.1 핵심 컴포넌트 관계도 (ASCII)

```
┌─────────────────────────────────────────────────────────────────┐
│                     RobotEyeScreen (메인 프레임 루프)              │
│                                                                 │
│  ┌──────────────┐  ┌──────────────┐  ┌───────────────────────┐  │
│  │ BlinkCtrl    │  │ EmotionEngine│  │ BehaviorController    │  │
│  │ (깜빡임)     │  │ (감정 전환)  │  │ (행동 파라미터)       │  │
│  └──────┬───────┘  └──────┬───────┘  └───────────┬───────────┘  │
│         │                 │                      │              │
│         │    ┌────────────┼──────────────────────┤              │
│         │    │            │                      │              │
│         ▼    ▼            ▼                      ▼              │
│  ┌─────────────────────────────────────────────────────────┐    │
│  │              ExpressionCompositor (표정 합성)            │    │
│  │  base(EmotionState) + microOffsets(IdleLife)             │    │
│  │  + blink(BlinkCtrl) + scale(Crown)                      │    │
│  └────────────────────────┬────────────────────────────────┘    │
│                           │                                     │
│  ┌────────────────────────┼──────────────────────────────────┐  │
│  │         GazeCompositor (시선 합성)                         │  │
│  │  Layers: idleGaze(p0) | tiltOffset(ADD) |                 │  │
│  │          tapTarget(p5) | touchDrag(p10)                   │  │
│  │  합성: 최고 priority REPLACE → ADDITIVE 합산 → clamp      │  │
│  └────────────────────────┬──────────────────────────────────┘  │
│                           │                                     │
│  ┌────────────────────────┼──────────────────────────────────┐  │
│  │      IdleLifeController (생명감)                           │  │
│  │  microOpenness/Height + 감정 스파크 + 성격 감정             │  │
│  └────────────────────────┬──────────────────────────────────┘  │
│                           │                                     │
│                           ▼                                     │
│                    EyeState → EyeRenderer                       │
└─────────────────────────────────────────────────────────────────┘
```

### 1.2 데이터 플로우 (현재)

```
센서/터치 입력
    │
    ├→ SensorHandler ──→ GazeCompositor.tiltOffset
    │                 ──→ BehaviorController.onWalking/onWristRaise/onHeartRate
    │
    ├→ TouchHandler  ──→ GazeCompositor.tapTarget/touchDrag
    │                ──→ EmotionEngine.setEmotion()
    │
    ▼
RobotEyeScreen 프레임 루프 (매 프레임):
    │
    ├─ 1) BlinkController.update() → blinkProgress
    ├─ 2) GazeCompositor.composite() → (gazeX, gazeY)
    ├─ 3) EmotionEngine.update() → EmotionState(expression, glowColor)
    ├─ 4) BehaviorController.update() → params(blinkSpeed, gazeSpeed, baseEmotion)
    ├─ 5) IdleLifeController.update() → microOffsets, sparkEmotion, personalityEmotion
    │
    ├─ ExpressionCompositor.composite(base, micro, blink, scale)
    │     → 최종 EyeExpression
    │
    └─ EyeState 합성 → EyeRenderer
```

### 1.3 핵심 확장 포인트

1. **GazeCompositor**: `allLayers` 리스트에 새 레이어 추가 가능 (priority 기반 합성)
2. **ExpressionCompositor**: 순수 함수형 → 새 파라미터 추가 용이
3. **EmotionEngine**: `setEmotion()` + 우선순위 시스템 → 새 감정 추가 가능
4. **IdleLifeController**: `isEnabled` 플래그로 비활성화 가능
5. **EyeState**: data class → 새 필드 추가 가능
6. **Emotion enum**: 새 감정 추가 시 `EyeExpression.fromEmotion()` 매핑 필요

---

## 2. 음악 재생 감지 방법

### 2.1 방법 비교

| 방법 | 장점 | 단점 | Wear OS 적합성 |
|------|------|------|---------------|
| **NotificationListenerService + MediaSessionManager** | 다른 앱 재생 감지, 메타데이터 접근 | 사용자 수동 권한 허용 필요 | **최적** |
| `MEDIA_CONTENT_CONTROL` 권한 | 직접적 MediaSession 접근 | 시스템 앱 전용 (서드파티 불가) | 불가 |
| `AudioManager.isMusicActive()` | 가장 간단, 권한 불필요 | boolean만 반환, 메타데이터 없음 | **간편 폴백** |
| `Visualizer` (AudioEffect) | 실시간 FFT/파형 데이터 | `RECORD_AUDIO` 필요, 세션 ID 필요, 다른 앱 접근 어려움 | 제한적 |

### 2.2 추천: 2-Tier 접근

**Tier 1 (최소 구현 - 즉시 가능)**: `AudioManager.isMusicActive()`
- 권한 불필요
- 폴링 방식 (1~2초 간격)
- 재생 여부만 감지 (true/false)
- 메타데이터 없음

```kotlin
val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
val isPlaying = audioManager.isMusicActive() // 권한 불필요!
```

**Tier 2 (풀 구현 - NotificationListenerService)**:
- 재생 상태 변화 콜백
- 트랙 메타데이터 (제목, 아티스트)
- 재생/일시정지/정지 상태 구분
- 사용자가 **설정 > 알림 접근**에서 수동 허용 필요
- ADB로 강제 허용 가능:
  ```bash
  adb shell cmd notification allow_listener \
    com.watchaibo/.service.MusicNotificationListener
  ```

### 2.3 AndroidManifest 변경사항

```xml
<!-- Tier 1: 추가 권한 불필요 (AudioManager.isMusicActive()) -->

<!-- Tier 2: NotificationListenerService -->
<service
    android:name=".service.MusicNotificationListener"
    android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
    android:exported="false">
    <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
    </intent-filter>
</service>
```

### 2.4 Wear OS 특수 고려사항

1. **음악 재생 주체**: Wear OS에서 음악은 주로 BT 헤드폰으로 스트리밍. 워치 자체 재생(Spotify, YouTube Music Wear 앱) 또는 폰에서 워치로 미러링된 MediaSession 모두 감지 가능.
2. **배터리**: NotificationListenerService는 시스템 서비스로 상시 구동 → 배터리 영향 최소. 다만 MusicModeController의 프레임 업데이트 빈도가 배터리에 영향.
3. **Visualizer 불가**: 다른 앱의 오디오 세션 ID를 얻을 수 없어 실시간 FFT/파형 데이터 접근 사실상 불가. → "가짜 비트" 시뮬레이션이 현실적 대안.

---

## 3. MusicModeController 설계

### 3.1 클래스 다이어그램

```
┌──────────────────────────────────────────────────────┐
│                  MusicModeController                  │
├──────────────────────────────────────────────────────┤
│ - isActive: Boolean                                  │
│ - rhythmEngine: RhythmSimulationEngine               │
│ - transitionProgress: Float  (0=off, 1=full music)   │
│ - enterStartTimeMs: Long                             │
│ - exitStartTimeMs: Long                              │
│                                                      │
│ + isMusicPlaying: Boolean          (외부 감지 결과)   │
│ + beatIntensity: Float             (0~1, 비트 강도)   │
│ + swayX: Float                     (-1~1, 좌우 흔들) │
│ + swayY: Float                     (-1~1, 상하 바운스)│
│ + eyeScalePulse: Float             (0~0.15, 크기 펄스)│
│ + glowPulse: Float                 (0~0.3, 글로우 펄스│
│                                                      │
│ + update(currentTimeMs, deltaTimeMs)                 │
│ + onMusicStarted()                                   │
│ + onMusicStopped()                                   │
│ + setMusicPlaying(isPlaying: Boolean)                │
├──────────────────────────────────────────────────────┤
│              RhythmSimulationEngine                   │
├──────────────────────────────────────────────────────┤
│ - currentBPM: Float           (80~140 범위)          │
│ - beatPhase: Float            (0~1, 현재 비트 위치)  │
│ - perlinTime: Float           (Perlin noise 시간축)  │
│ - accentPattern: IntArray     (강세 패턴)            │
│ - accentIndex: Int                                   │
│                                                      │
│ + update(deltaTimeMs): RhythmState                   │
│ + changeBPM()                 (자연스러운 BPM 변경)  │
│ + getPerlinValue(offset): Float                      │
├──────────────────────────────────────────────────────┤
│                   RhythmState                         │
├──────────────────────────────────────────────────────┤
│ + beatIntensity: Float        (0~1)                  │
│ + isOnBeat: Boolean                                  │
│ + isAccent: Boolean           (강박)                 │
│ + swayPhase: Float            (0~2PI)                │
│ + energy: Float               (전체 에너지 0~1)      │
└──────────────────────────────────────────────────────┘
```

### 3.2 기존 컨트롤러와의 관계

```
┌─────────────────────────────────────────────────────────────┐
│                     RobotEyeScreen                           │
│                                                             │
│  ┌──────────────────┐    ┌──────────────────┐               │
│  │ IdleLifeCtrl     │    │ MusicModeCtrl    │               │
│  │ (평상시 생명감)   │    │ (음악 반응 모드) │               │
│  └────────┬─────────┘    └────────┬─────────┘               │
│           │                       │                          │
│           │   ┌───────────────────┘                          │
│           │   │                                              │
│           ▼   ▼                                              │
│  ┌──────────────────────────────────────────┐                │
│  │       우선순위 분기 (프레임 루프 내)       │                │
│  │                                          │                │
│  │  if (musicMode.isActive) {               │                │
│  │    // IdleLife 스파크 일시 중지           │                │
│  │    // MusicMode 출력값 사용              │                │
│  │  } else {                                │                │
│  │    // 기존 IdleLife 로직 유지            │                │
│  │  }                                       │                │
│  └──────────────────┬───────────────────────┘                │
│                     │                                        │
│                     ▼                                        │
│           GazeCompositor + ExpressionCompositor               │
└─────────────────────────────────────────────────────────────┘
```

**우선순위 규칙**:
- 음악 모드 활성 시: IdleLifeController의 **감정 스파크/성격 감정은 일시 중지**, 미세 표정(microOpenness/Height)은 유지
- 음악 모드 중 터치/흔들기 등 **인터랙션 이벤트는 음악 모드를 일시 중단** (INTERACTION 우선순위가 더 높음)
- 인터랙션 감정의 autoRevert 후 → 음악 모드로 자연스럽게 복귀

### 3.3 MusicModeController 핵심 코드 설계

```kotlin
class MusicModeController {
    companion object {
        private const val ENTER_TRANSITION_MS = 1500L  // 음악 모드 진입 전환
        private const val EXIT_TRANSITION_MS = 2000L   // 음악 모드 퇴장 전환
        private const val MUSIC_CHECK_INTERVAL_MS = 1500L // AudioManager 폴링 간격
    }

    var isActive: Boolean = false; private set
    var transitionProgress: Float = 0f; private set  // 0=off, 1=fully in music mode

    // 출력값 (프레임 루프에서 참조)
    var beatIntensity: Float = 0f; private set
    var swayX: Float = 0f; private set
    var swayY: Float = 0f; private set
    var eyeScalePulse: Float = 0f; private set
    var glowPulse: Float = 0f; private set

    private val rhythmEngine = RhythmSimulationEngine()
    private var isMusicPlaying: Boolean = false

    fun setMusicPlaying(playing: Boolean) {
        if (playing == isMusicPlaying) return
        isMusicPlaying = playing
        if (playing) onMusicStarted() else onMusicStopped()
    }

    fun update(currentTimeMs: Long, deltaTimeMs: Long) {
        // 1) 전환 보간 업데이트
        updateTransition(currentTimeMs)

        // 2) 음악 모드 비활성이면 출력 0
        if (transitionProgress <= 0f) {
            resetOutputs()
            return
        }

        // 3) 리듬 시뮬레이션 업데이트
        val rhythm = rhythmEngine.update(deltaTimeMs)

        // 4) 전환 진행도에 따라 출력값 스케일링
        val t = transitionProgress
        beatIntensity = rhythm.beatIntensity * t
        swayX = sin(rhythm.swayPhase) * 0.3f * t
        swayY = abs(sin(rhythm.swayPhase * 2f)) * 0.15f * t
        eyeScalePulse = rhythm.beatIntensity * 0.12f * t
        glowPulse = rhythm.beatIntensity * 0.25f * t
    }
}
```

---

## 4. 오디오 데이터 없이 자연스러운 음악 반응 구현

### 4.1 RhythmSimulationEngine 설계

실시간 FFT/볼륨 데이터를 얻을 수 없으므로, 다음 3가지 기법을 조합하여 자연스러운 "가짜 비트"를 생성한다.

#### 기법 1: BPM 기반 비트 생성

```
beatPhase = (elapsedMs % beatIntervalMs) / beatIntervalMs

여기서:
  beatIntervalMs = 60000 / currentBPM
  currentBPM = 80~140 범위에서 랜덤 선택 (매 16~32비트마다 자연스럽게 변경)

beatIntensity = beatCurve(beatPhase)

beatCurve(phase):
  0.0~0.1: 급상승 (attack)   → phase / 0.1
  0.1~0.3: 감쇠 (decay)      → 1.0 - (phase - 0.1) / 0.2 * 0.4
  0.3~1.0: 서스테인+릴리스    → 0.6 * (1.0 - (phase - 0.3) / 0.7)
```

#### 기법 2: 강세 패턴 (Accent Pattern)

```
4/4 박자 시뮬레이션:
  accentPattern = [1.0, 0.4, 0.7, 0.4]  // 강-약-중-약

강세에 따라 beatIntensity에 곱셈:
  finalBeatIntensity = beatIntensity * accentPattern[currentBeatIndex]

패턴 변형 (랜덤하게 전환):
  PATTERN_BASIC   = [1.0, 0.4, 0.7, 0.4]  // 기본 4비트
  PATTERN_SYNCO   = [1.0, 0.3, 0.5, 0.8]  // 싱코페이션
  PATTERN_HALF    = [1.0, 0.2, 1.0, 0.2]  // 하프타임
  PATTERN_BUILDUP = [0.5, 0.6, 0.7, 1.0]  // 빌드업
```

#### 기법 3: Perlin Noise 오버레이

```
perlinTime += deltaTimeMs * 0.001  // 천천히 진행

// 비트 인텐시티에 Perlin 변조
energyNoise = perlin1D(perlinTime * 0.3) * 0.3 + 0.7   // 0.4~1.0 범위
finalBeatIntensity *= energyNoise

// 좌우 흔들림에 Perlin 적용
swayNoise = perlin1D(perlinTime * 0.5 + 100) * 0.4      // -0.4~0.4
swayX = sin(swayPhase) * (0.3 + swayNoise)

// BPM 미세 변동
bpmDrift = perlin1D(perlinTime * 0.1 + 200) * 5          // -5~+5 BPM
effectiveBPM = currentBPM + bpmDrift
```

### 4.2 Simplified Perlin Noise (Kotlin)

```kotlin
/**
 * 1D Perlin-like smooth noise.
 * 전체 Perlin 구현 대신 간소화된 해시+보간 방식 사용.
 * Wear OS의 제한된 리소스에 적합.
 */
object SimplePerlinNoise {
    private val PERM = IntArray(512)

    init {
        val base = IntArray(256) { it }
        base.shuffle()
        for (i in 0 until 512) PERM[i] = base[i % 256]
    }

    fun noise1D(x: Float): Float {
        val xi = x.toInt().let { if (x < 0) it - 1 else it }
        val xf = x - xi
        val u = fade(xf)

        val a = PERM[xi and 255]
        val b = PERM[(xi + 1) and 255]

        val ga = grad1D(a, xf)
        val gb = grad1D(b, xf - 1f)

        return lerp(ga, gb, u)
    }

    private fun fade(t: Float): Float = t * t * t * (t * (t * 6f - 15f) + 10f)
    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    private fun grad1D(hash: Int, x: Float): Float = if (hash and 1 == 0) x else -x
}
```

### 4.3 BPM 변경 알고리즘

```
BPM 전환 규칙:
  - 매 16~32비트마다 새 BPM 결정 (약 7~24초 간격)
  - 새 BPM = currentBPM + Random(-20, 20), clamp(80, 140)
  - 전환: 4비트에 걸쳐 선형 보간 (급격한 변화 방지)
  - Perlin drift가 추가로 +-5 BPM 미세 변동

자연스러움을 위한 추가 규칙:
  - 연속 2회 같은 방향 변경 제한 (올렸으면 다음은 내리거나 유지)
  - 극단값(80, 140) 근처에서는 중앙(110)으로 회귀 경향
```

---

## 5. GazeCompositor / ExpressionCompositor 통합

### 5.1 GazeCompositor: musicSway 레이어 추가

```kotlin
// GazeCompositor.kt 변경사항

class GazeCompositor {
    // 기존 레이어들
    val idleGaze = GazeLayerController(lerpSpeed = 0.06f, blendMode = GazeBlendMode.REPLACE, priority = 0)
    val tiltOffset = GazeLayerController(lerpSpeed = 0.15f, blendMode = GazeBlendMode.ADDITIVE, priority = 0)
    val tapTarget = GazeLayerController(lerpSpeed = 0.12f, blendMode = GazeBlendMode.REPLACE, priority = 5)
    val touchDrag = GazeLayerController(lerpSpeed = 0.25f, blendMode = GazeBlendMode.REPLACE, priority = 10)

    // ★ 새로운 음악 모드 레이어
    val musicSway = GazeLayerController(
        lerpSpeed = 0.20f,         // 부드럽지만 리듬감 있는 속도
        blendMode = GazeBlendMode.ADDITIVE,  // 기존 시선에 합산
        priority = 0               // 낮은 우선순위 (터치/탭에 의해 덮임)
    )

    // allLayers에 musicSway 포함
    private val allLayers = listOf(idleGaze, tiltOffset, tapTarget, touchDrag, musicSway)
    // ... 나머지는 동일 (합성 로직 변경 불필요)
}
```

**musicSway 레이어 동작**:
- `weight = 0f` (기본, 음악 모드 비활성)
- 음악 모드 진입 시: `weight`를 0→1로 전환 (transitionProgress에 연동)
- MusicModeController가 매 프레임마다 `musicSway.setTarget(swayX, swayY)` 호출
- ADDITIVE 모드이므로 idleGaze/tapTarget 등 기존 REPLACE 레이어 위에 합산
- 결과: 기존 시선 + 리듬에 맞춘 미세 좌우/상하 흔들림

### 5.2 ExpressionCompositor: 음악 모드 오프셋 추가

```kotlin
// ExpressionCompositor.kt 변경사항

object ExpressionCompositor {

    fun composite(
        base: EyeExpression,
        microOpenness: Float = 0f,
        microHeight: Float = 0f,
        blinkProgress: Float = 0f,
        eyeScale: Float = 1f,
        // ★ 새로운 음악 모드 파라미터
        musicScalePulse: Float = 0f,   // 비트에 맞춘 크기 펄스 (0~0.15)
        musicOpennessPulse: Float = 0f // 비트에 맞춘 열림 펄스 (0~0.1)
    ): EyeExpression {
        // Step 1: REPLACE - base
        // Step 2: ADDITIVE - micro-expression + music pulse
        val openness = base.eyeOpenness + microOpenness + musicOpennessPulse
        val height = base.eyeHeight + microHeight

        // Step 3: MULTIPLY - blink
        val blinkedOpenness = openness * (1f - blinkProgress)

        // Step 4: MULTIPLY - crown scale + music pulse
        val totalScale = eyeScale + musicScalePulse
        val leftScale = base.leftEyeScale * totalScale
        val rightScale = base.rightEyeScale * totalScale

        // Step 5: CLAMP
        return base.copy(
            eyeOpenness = blinkedOpenness.coerceIn(0f, 1f),
            eyeHeight = height.coerceIn(0.05f, 0.5f),
            eyeWidth = base.eyeWidth.coerceIn(0.1f, 0.5f),
            cornerRadius = base.cornerRadius.coerceIn(0f, 0.5f),
            leftEyeScale = leftScale.coerceIn(0.3f, 2.0f),
            rightEyeScale = rightScale.coerceIn(0.3f, 2.0f),
        )
    }
}
```

### 5.3 기존 레이어와의 공존 규칙

| 레이어 | 음악 모드 OFF | 음악 모드 ON |
|--------|-------------|------------|
| idleGaze | weight=1.0 (정상) | weight=0.3 (줄임, 음악 sway가 주도) |
| tiltOffset | weight=1.0 (정상) | weight=1.0 (유지, 물리 기울기) |
| tapTarget | weight=감쇠 (정상) | weight=감쇠 (유지, 터치 우선) |
| touchDrag | weight=이벤트 기반 | weight=이벤트 기반 (유지) |
| **musicSway** | weight=0.0 (비활성) | weight=transitionProgress (0→1) |

---

## 6. 음악 전용 감정/표정

### 6.1 새로운 Emotion 추가: `Emotion.GROOVE`

```kotlin
// Emotion.kt 추가

GROOVE(
    glowColor = Color(0xFFE040FB),  // 비비드 매젠타/퍼플 - 음악의 에너지
    displayName = "그루브",
    autoRevertMs = 0L,              // 자동 복귀 없음 (음악 모드가 직접 관리)
    transitionInMs = 800L,          // 부드러운 진입
    transitionOutMs = 1200L         // 느린 퇴장
)
```

**GROOVE 전용 EyeExpression**:
```kotlin
// EyeExpression.kt 추가

val GROOVE = EyeExpression(
    eyeWidth = 0.26f,       // 약간 넓은 눈
    eyeHeight = 0.28f,      // 살짝 낮은 높이 (릴랙스)
    eyeOpenness = 0.85f,    // 약간 게을러 보이는 열림 (리듬에 취한 느낌)
    cornerRadius = 0.40f,   // 부드러운 둥글기
    verticalOffset = -0.01f // 미세하게 위로 (여유로운 느낌)
)
```

### 6.2 감정 사용 전략

음악 모드에서 감정을 고정하지 않고 **비트에 따라 미세하게 변화**시킨다:

```
음악 모드 기본 감정: GROOVE
  ↓
비트 강세(accent)에서: 랜덤으로 잠깐 전환
  - 강한 비트 → HAPPY (20%) / STAR (15%)
  - 빌드업 패턴 → CURIOUS (10%)
  - 일반 비트 → GROOVE 유지

전환 규칙:
  - accent 감정은 1~2비트만 유지 후 GROOVE로 복귀
  - EmotionEngine의 autoRevert가 아닌 MusicModeController가 직접 관리
  - 인터랙션(터치 등)에 의한 감정은 INTERACTION 우선순위 → 음악 감정 덮어씀
```

### 6.3 글로우 색상 비트 펄스

```
기본: GROOVE.glowColor (매젠타/퍼플)
비트 시: glowIntensity를 0.7 → 1.0으로 펄스
강세 비트 시: 글로우 색상을 잠깐 밝게 (saturation boost)

구현:
  EyeState.glowIntensity = baseGlow + musicMode.glowPulse
  // glowPulse는 비트에 맞춰 0~0.3 범위로 펄스
```

---

## 7. 상태 전환 설계

### 7.1 상태 머신

```
             음악 시작 감지
  [INACTIVE] ──────────────→ [ENTERING]
      ▲                         │
      │                         │ 1500ms 전환
      │                         ▼
      │     음악 정지 감지   [ACTIVE]
      ├──── [EXITING] ◄─────────┤
      │        │                │
      │        │ 2000ms 전환    │ 인터랙션 이벤트
      │        ▼                ▼
      └────────────────── [INTERRUPTED]
                               │
                               │ 인터랙션 감정 autoRevert
                               ▼
                            [ACTIVE] (음악이 아직 재생 중이면)
```

### 7.2 전환 애니메이션

**음악 시작 (INACTIVE → ENTERING → ACTIVE)**:
```
0ms~1500ms (ENTERING):
  transitionProgress: 0.0 → 1.0 (smoothStep 보간)

  눈 변화:
    - 현재 감정 → GROOVE로 서서히 전환 (EmotionEngine.setEmotion)
    - musicSway weight: 0 → 1 (transitionProgress 연동)
    - idleGaze weight: 1.0 → 0.3
    - eyeScalePulse: 0 → 정상 펄스 범위
    - glowColor: 현재 → GROOVE 매젠타 (EmotionEngine이 자동 보간)

  시각 효과:
    - 눈이 살짝 커졌다가 리듬에 맞춰 펄스 시작
    - 처음 1~2비트는 약하게, 이후 점점 강해짐
```

**음악 정지 (ACTIVE → EXITING → INACTIVE)**:
```
0ms~2000ms (EXITING):
  transitionProgress: 1.0 → 0.0 (smoothStep 보간)

  눈 변화:
    - GROOVE → NEUTRAL로 서서히 전환
    - musicSway weight: 1 → 0
    - idleGaze weight: 0.3 → 1.0 (원래 대로)
    - 모든 펄스 점점 약해짐
    - IdleLife 스파크 재개

  시각 효과:
    - 리듬 펄스가 점점 약해지다 사라짐
    - 마지막에 작은 "깜빡임" (만족스러운 종료)
```

**인터랙션 중단 (ACTIVE → INTERRUPTED → ACTIVE)**:
```
INTERRUPTED 진입:
  - 터치/흔들기 등으로 인터랙션 감정 발생
  - musicSway weight를 빠르게 0.5로 줄임 (완전 제거 X, 리듬감 유지)
  - 인터랙션 감정이 우선 (INTERACTION > BEHAVIOR)

ACTIVE 복귀:
  - 인터랙션 감정의 autoRevert 완료 후
  - musicSway weight 0.5 → 1.0 복구 (500ms)
  - GROOVE 감정 재설정
```

### 7.3 프레임 루프 통합 위치

```kotlin
// RobotEyeScreen.kt 프레임 루프 내 변경사항 (주석으로 위치 표시)

// ── 기존 10) 직후, 11) 직전에 삽입 ──

// 10.5) 음악 모드 업데이트
if (animLevel != AnimationLevel.STATIC && animLevel != AnimationLevel.DEAD) {
    // 음악 재생 상태 감지 (Tier 1: AudioManager 폴링)
    // (실제로는 별도 LaunchedEffect에서 1.5초마다 체크하여 상태 업데이트)
    musicModeController.update(currentTimeMs, deltaTimeMs)

    if (musicModeController.isActive) {
        // IdleLife 스파크 억제 (미세 표정은 유지)
        idleLifeController.suppressSparks = true

        // musicSway 시선 레이어 업데이트
        gazeCompositor.musicSway.setTarget(
            musicModeController.swayX,
            musicModeController.swayY
        )
        gazeCompositor.musicSway.weight = musicModeController.transitionProgress

        // idleGaze weight 감소
        gazeCompositor.idleGaze.weight = 1.0f - 0.7f * musicModeController.transitionProgress
    } else {
        idleLifeController.suppressSparks = false
        gazeCompositor.musicSway.weight = 0f
        gazeCompositor.idleGaze.weight = 1.0f
    }
}

// ── EyeState 합성 시 music 파라미터 추가 ──
val compositeExpr = ExpressionCompositor.composite(
    base = emotionState.expression,
    microOpenness = idleLifeController.microOpennessOffset,
    microHeight = idleLifeController.microHeightOffset,
    blinkProgress = blinkProgress,
    eyeScale = eyeScale,
    // ★ 음악 모드 펄스
    musicScalePulse = musicModeController.eyeScalePulse,
    musicOpennessPulse = musicModeController.beatIntensity * 0.08f
)
```

---

## 8. 전체 데이터 플로우 (음악 모드 포함)

```
                    ┌──────────────────┐
                    │  AudioManager    │
                    │  .isMusicActive()│  (Tier 1, 1.5초 폴링)
                    └────────┬─────────┘
                             │ boolean
                    ┌────────▼─────────┐
                    │ MusicModeCtrl    │
                    │                  │
                    │ RhythmSimEngine  │ (가짜 비트 생성)
                    │  ├ BPM generator │
                    │  ├ Accent pattern│
                    │  └ Perlin noise  │
                    │                  │
                    │ 출력:            │
                    │  beatIntensity   │
                    │  swayX, swayY    │
                    │  eyeScalePulse   │
                    │  glowPulse       │
                    │  transitionProg  │
                    └──┬───┬───┬───┬───┘
                       │   │   │   │
        ┌──────────────┘   │   │   └──────────────┐
        ▼                  ▼   ▼                  ▼
 GazeCompositor    ExpressionComp    EmotionEngine    EyeState
 .musicSway        .musicScalePulse  .setEmotion      .glowIntensity
 .setTarget()      .musicOpenness    (GROOVE)         += glowPulse
 .weight = tProg
        │                  │              │              │
        └──────────┬───────┘──────────────┘──────────────┘
                   ▼
             EyeState 합성
                   │
                   ▼
              EyeRenderer
```

---

## 9. 파일 구조 계획

```
app/src/main/java/com/watchaibo/
├── engine/
│   ├── GazeCompositor.kt          # 수정: musicSway 레이어 추가
│   ├── ExpressionCompositor.kt    # 수정: musicScalePulse, musicOpennessPulse 파라미터
│   ├── IdleLifeController.kt      # 수정: suppressSparks 플래그 추가
│   └── EmotionEngine.kt           # 변경 없음 (기존 API로 GROOVE 설정)
│
├── music/                          # ★ 새 패키지
│   ├── MusicModeController.kt     # 음악 모드 상태 관리, 출력값 계산
│   ├── RhythmSimulationEngine.kt  # 가짜 비트 생성 (BPM + Accent + Perlin)
│   ├── SimplePerlinNoise.kt       # 경량 1D Perlin noise
│   └── MusicDetector.kt           # 음악 재생 감지 (Tier1: AudioManager)
│
├── model/
│   ├── Emotion.kt                 # 수정: GROOVE 추가
│   ├── EyeExpression.kt           # 수정: GROOVE 표정 + fromEmotion 매핑
│   └── EyeState.kt                # 변경 없음
│
├── ui/
│   └── RobotEyeScreen.kt          # 수정: MusicModeController 통합
│
└── service/                        # ★ Tier 2 (향후)
    └── MusicNotificationListener.kt  # NotificationListenerService 기반 감지
```

---

## 10. 구현 우선순위 및 단계

### Phase 1: 최소 기능 (MVP)
1. `MusicDetector` - `AudioManager.isMusicActive()` 폴링
2. `SimplePerlinNoise` - 경량 1D Perlin
3. `RhythmSimulationEngine` - BPM + Accent + Perlin 조합
4. `MusicModeController` - 상태 관리, 출력값 계산
5. `Emotion.GROOVE` + `EyeExpression.GROOVE` 추가
6. `GazeCompositor.musicSway` 레이어 추가
7. `ExpressionCompositor` 음악 파라미터 추가
8. `RobotEyeScreen` 통합

### Phase 2: 향상
1. `MusicNotificationListener` (Tier 2 감지)
2. 재생/일시정지 상태 구분
3. 트랙 메타데이터 활용 (제목 표시 등)
4. 음악 장르 추정에 따른 BPM 범위 조정

### Phase 3: 폴리시
1. 비트에 맞춘 깜빡임 타이밍 조정
2. 강세 비트에서 감정 스파크 (HAPPY, STAR)
3. 배터리 프로필에 따른 음악 모드 제한
4. 음악 모드 진입/퇴장 사운드 이펙트 (햅틱 피드백)

---

## 11. 배터리/성능 고려사항

| 항목 | 영향 | 완화 방법 |
|------|------|---------|
| AudioManager 폴링 (1.5초) | 매우 낮음 | 단순 boolean 체크 |
| Perlin noise 계산 | 낮음 | 1D만 사용, 룩업 테이블 |
| musicSway LERP | 낮음 | 기존 레이어와 동일 비용 |
| eyeScalePulse 계산 | 매우 낮음 | 단순 곱셈 |
| GROOVE 감정 전환 | 낮음 | 기존 EmotionEngine 활용 |
| NotificationListener (Tier 2) | 낮음 | 시스템 서비스, 이벤트 기반 |

**배터리 프로필 연동**:
- `AnimationLevel.FULL`: 모든 음악 모드 기능 활성
- `AnimationLevel.REDUCED`: 비트 펄스만 (sway 제거)
- `AnimationLevel.STATIC` / `DEAD`: 음악 모드 비활성

---

## 12. 최종 추천 아키텍처 요약

1. **감지**: Tier 1 (`AudioManager.isMusicActive()`)로 시작, Tier 2 (NotificationListenerService)로 확장
2. **비트 생성**: `RhythmSimulationEngine` (BPM + Accent Pattern + Perlin Noise 3겹 조합)
3. **시선**: `GazeCompositor.musicSway` ADDITIVE 레이어로 기존 시선에 리듬 합산
4. **표정**: `ExpressionCompositor`에 `musicScalePulse` / `musicOpennessPulse` 파라미터 추가
5. **감정**: `Emotion.GROOVE` 신규 추가, 강세 비트에서 잠깐 HAPPY/STAR 스파크
6. **전환**: smoothStep 보간, 진입 1.5초 / 퇴장 2초, 인터랙션 중 일시 중단 후 자동 복귀
7. **우선순위**: 인터랙션 > 음악 모드 > IdleLife 스파크, 미세 표정은 항상 유지
8. **배터리**: 폴링 1.5초, 계산 경량화, AnimationLevel 연동으로 저전력 시 비활성

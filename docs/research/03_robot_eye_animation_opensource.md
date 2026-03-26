# 오픈소스 로봇 눈 애니메이션 프로젝트 리서치

> 작성일: 2026-03-26
> 목적: Wear OS 원형 디스플레이에 적용 가능한 로봇 눈 애니메이션 구현 방법 조사

---

## 목차

1. [주요 오픈소스 프로젝트 조사](#1-주요-오픈소스-프로젝트-조사)
2. [로봇 눈 애니메이션 기법](#2-로봇-눈-애니메이션-기법)
3. [디자인 패턴 및 스타일](#3-디자인-패턴-및-스타일)
4. [기술적 구현 세부사항](#4-기술적-구현-세부사항)
5. [Android/Kotlin Canvas 포팅 전략](#5-androidkotlin-canvas-포팅-전략)
6. [Wear OS 원형 디스플레이 적용 시 고려사항](#6-wear-os-원형-디스플레이-적용-시-고려사항)
7. [결론 및 권장 접근법](#7-결론-및-권장-접근법)

---

## 1. 주요 오픈소스 프로젝트 조사

### 1.1 FluxGarage RoboEyes (가장 추천)

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/FluxGarage/RoboEyes |
| **Stars** | 628+ |
| **라이선스** | MIT |
| **플랫폼** | Arduino / ESP32 |
| **디스플레이** | OLED (SSD1306 등, Adafruit GFX 호환) |

**주요 특징:**
- `fillRoundRect` 기반의 벡터 렌더링 방식
- 커스터마이즈 가능한 눈 형태 (너비, 높이, 테두리 반경, 눈 간격)
- 4가지 감정 표현: `DEFAULT`, `HAPPY`, `TIRED`, `ANGRY`
- 부드러운 전환(smooth transition) 모든 상태 변화에 적용
- 매크로 애니메이터: 자동 깜빡임(`autoblinker`), 랜덤 시선(`idle mode`)
- 원샷 애니메이션: `laugh()`, `confused()` (떨림/혼란 표현)

**핵심 API 설계 패턴:**
```
// 눈 형태 정의
setWidth(left, right)
setHeight(left, right)
setBorderradius(left, right)
setSpacebetween(pixels)

// 감정 표현
setMood(HAPPY / TIRED / ANGRY / DEFAULT)
setCuriosity(level)          // 호기심 수준
setPosition(x, y)           // 시선 방향

// 애니메이션
setAutoblinker(ON, interval, variation)
setIdleMode(ON, interval, variation)
blink()
anim_laugh()
anim_confused()
open() / close()
```

**Wear OS 적용 관점:**
- 벡터 기반이므로 해상도 독립적 스케일링 가능
- 상태 머신 기반 감정 시스템을 Kotlin으로 직접 포팅 가능
- `fillRoundRect` -> Compose Canvas `drawRoundRect`로 1:1 매핑

---

### 1.2 playfultechnology/esp32-eyes (Cozmo 스타일)

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/playfultechnology/esp32-eyes |
| **플랫폼** | Arduino / ESP8266 / ESP32 |
| **디스플레이** | 128x64 OLED (SSD1306) |
| **영감** | Anki Cozmo 로봇 |

**주요 특징:**
- 정교한 객체지향 설계 (C++)
- 감정 시스템: 0.0~1.0 사이의 강도(intensity) 제어
- 독립적인 눈 구성: 왼쪽/오른쪽 별도 파라미터

**아키텍처 (핵심 클래스):**
```
Face
  ├── Eye (left, right)
  │   ├── EyeBlink         // 깜빡임 관리
  │   ├── EyeTransformation // 형태 변환
  │   ├── EyeTransition     // 전환 효과
  │   └── EyeVariation      // 변형 관리
  ├── FaceBehavior          // 행동 제어
  │   ├── BlinkAssistant    // 자동 깜빡임
  │   └── LookAssistant     // 자동 시선
  ├── FaceExpression        // 표현 관리
  └── FaceEmotions          // 감정 열거형
```

**핵심 API:**
```cpp
face->Behavior.SetEmotion(eEmotions::Anger, 0.5);  // 감정 설정 (강도 0~1)
face->RandomLook = true;                             // 랜덤 시선
face->Look.LookAt(x, y);                            // 특정 위치 응시
face->Look.Timer.SetIntervalMillis(ms);             // 시선 변경 간격
```

**Wear OS 적용 관점:**
- 가장 체계적인 아키텍처 -> Kotlin 클래스 설계의 직접적인 참고 자료
- 감정 강도(0~1) 시스템은 애니메이션 보간에 이상적
- 상속/컴포지션 패턴을 Compose State로 변환 가능

---

### 1.3 Adafruit Uncanny Eyes (사실적 눈)

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/adafruit/Uncanny_Eyes |
| **Stars** | 다수 (Adafruit 공식) |
| **플랫폼** | Teensy 3.x, Adafruit M0/M4 |
| **디스플레이** | 1.5" OLED / 1.44" TFT LCD |

**주요 특징:**
- 사실적인(realistic) 눈 렌더링
- 비트맵 합성 방식: 공막(sclera) + 홍채(iris) + 동공(pupil) 레이어
- Python 그래픽 변환 도구 포함 (이미지 -> 헤더 파일)
- 다양한 눈 디자인: Human, Dragon, No_Sclera

**이미지 합성 구조:**
```
[배경/공막 이미지 160x160]
   + [홍채 이미지 128x128]  <- 시선 방향에 따라 오프셋
   + [동공 (홍채 중심)]
   + [상부 눈꺼풀 마스크]   <- 깜빡임 시 이동
   + [하부 눈꺼풀 마스크]

총 메모리: ~130KB (플래시)
```

**Wear OS 적용 관점:**
- 사실적 스타일이 필요한 경우 참고
- 비트맵 합성 방식은 Android에서 `Canvas.drawBitmap` + 마스킹으로 구현 가능
- 다만 원형 디스플레이에서는 카툰/미니멀 스타일이 더 적합할 수 있음

---

### 1.4 ggldnl/Procedural-Expression-Library (프로시저럴 방식)

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/ggldnl/Procedural-Expression-Library |
| **영감** | Vector / Cozmo 로봇 |
| **방식** | 프로시저럴 생성 (이미지 시퀀스 미사용) |

**핵심 개념 - 8점 폴리곤 기반 눈 표현:**
```
각 눈 = 8개 꼭짓점으로 정의된 폴리곤
좌표 범위: [0, 1] (정규화)

표현 전환 = 폴리곤 꼭짓점 보간(interpolation)
깜빡임 = 현재 폴리곤 -> 얇은 직사각형으로 보간 -> 원래로 복원

비대칭 표현 가능 (왼쪽/오른쪽 별도 폴리곤)
```

**작동 원리:**
1. 사용자가 8점 폴리곤으로 원하는 눈 표현을 정의
2. [0,1] 좌표계 -> 스크린 크기에 비례 스케일링
3. 시선 이동: 폴리곤을 로봇이 바라보는 지점으로 이동(translate)
4. 표현 전환: 현재 폴리곤의 각 점 -> 목표 폴리곤의 대응 점으로 선형 보간
5. 깜빡임: 폴리곤 -> 얇은 수평 직사각형 -> 원래 폴리곤으로 보간
6. 렌더링: 폴리곤 내부 픽셀만 점등

**Wear OS 적용 관점:**
- 가장 유연한 접근법, 새로운 표현 추가가 매우 쉬움
- `Path`와 `Canvas.drawPath`로 직접 구현 가능
- 정규화 좌표([0,1])는 다양한 디스플레이 크기에 자동 적응
- **원형 디스플레이에 가장 적합한 방식으로 강력 추천**

---

### 1.5 digital-dream-labs/vector-animations-build (공식 Vector)

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/digital-dream-labs/vector-animations-build |
| **라이선스** | Apache 2.0 |
| **로봇** | Anki Vector (Digital Dream Labs) |

**주요 특징:**
- 공식 Vector 로봇 애니메이션 에셋 + 수정 도구
- `modifyEyes.py`: 눈 파라미터 프로그래밍 변형 스크립트
- FlatBuffers 형식으로 애니메이션 데이터 직렬화

**눈 파라미터 시스템:**
```
EyeScaleX, EyeScaleY        -- 눈 크기
EyeCenterX, EyeCenterY      -- 눈 위치
LeftEye, RightEye            -- 개별 눈 제어

변형 방식:
  - scale: 배율 조정
  - add: 오프셋 추가
  - set: 직접 값 설정
```

**Vector의 눈 애니메이션 제어 축 (4축 시스템):**
1. **Worry vs Curiosity** (걱정 <-> 호기심)
2. **Mad vs Happy** (화남 <-> 기쁨)
3. **Blink rate** (깜빡임 빈도: 느림 <-> 빠름)
4. **Gaze direction** (시선 방향: 왼쪽 <-> 오른쪽)

각 축의 양 끝에 눈 파라미터 템플릿을 정의하고, 슬라이더 위치에 따라 보간하는 방식.

**Wear OS 적용 관점:**
- 4축 감정 시스템은 매우 직관적이고 구현 가능
- 감정 공간(emotion space)을 2D 좌표로 매핑하면 터치 제어와 연동 가능
- FlatBuffers 형식의 키프레임 애니메이션 시스템 참고 가치

---

### 1.6 intellar/Dual_Display_ESP32 (원형 TFT)

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/intellar/Dual_Display_ESP32 |
| **Stars** | 5 |
| **플랫폼** | ESP32-S3 |
| **디스플레이** | 240x240 원형 TFT (GC9A01) x 2 |

**주요 특징:**
- **원형 디스플레이에서 사실적인 눈 애니메이션** (Wear OS와 가장 유사한 하드웨어)
- VL53L5CX ToF 센서로 실시간 시선 추적
- TFT_eSPI 라이브러리 기반
- 상태 기반 애니메이션 루프

**작동 방식:**
```
main loop():
  1. update_tof_sensor_data()  -- 센서 데이터 갱신
  2. process_measurement_data() -- 사람 위치 계산
  3. Gaze Logic                 -- 시선 방향 결정
  4. draw_eye_at_target()       -- 목표 위치에 눈 렌더링
  5. Display                    -- 화면 업데이트

핵심 파라미터:
  - MAX_2D_OFFSET_PIXELS: 시선 이동 최대 범위
  - LERP_SPEED: 시선 이동 속도 (보간 계수)
  - MAX_DIST_TOF: 센서 감지 최대 거리
```

**Wear OS 적용 관점:**
- 240x240 원형 TFT는 Wear OS 디스플레이와 거의 동일한 사양
- LERP 기반 시선 이동 로직을 직접 참고 가능
- 센서 대신 가속도계/터치 입력으로 대체 가능

---

### 1.7 기타 주목할 프로젝트

| 프로젝트 | GitHub | 특징 |
|----------|--------|------|
| **orji123/Irisoled** | https://github.com/orji123/Irisoled | 비트맵 기반 + 비차단 애니메이션, millis() 기반 |
| **SukunDev/ESP32-Pet-Robot** | https://github.com/SukunDev/ESP32-Pet-Robot | 인터랙티브 펫 로봇, 터치/소리/모션 반응 |
| **AsutoshPati/Ani-Emo-Eye** | https://github.com/AsutoshPati/Ani-Emo-Eye | 텍스트 감정 분석 -> 눈 표현 매핑 (LSTM) |
| **zayfod/pycozmo** | https://github.com/zayfod/pycozmo | Python Cozmo SDK, 프로시저럴 얼굴 생성 포함 |
| **rhortensius/gaze_blink** | https://github.com/rhortensius/gaze_blink | Cozmo 시선/깜빡임 연구, 비트맵 시퀀스 |
| **karthick965938/robot-face-animations** | GitHub Topics 발견 | ESP32용 Lerp 기반 얼굴 시스템 |
| **M5Stack Money Eyes Robot** | https://github.com/yokoyan-robotics/m5stack-money-eyes-robot | M5Stack 기반, 감정+사운드 연동 |

---

## 2. 로봇 눈 애니메이션 기법

### 2.1 깜빡임(Blinking) 구현

#### 자연스러운 깜빡임의 특성 (Disney Research 참고)
- 인간의 자연스러운 깜빡임 간격: **4~10초**
- 깜빡임 한 사이클 소요 시간: **약 150~400ms**
- 닫히는 속도가 열리는 속도보다 빠름 (비대칭)
- 인지 상태에 따라 빈도 변화 (집중 시 감소, 긴장 시 증가)

#### 구현 의사코드 (Kotlin)
```kotlin
class BlinkController(
    private val minInterval: Long = 3000L,  // 최소 깜빡임 간격 (ms)
    private val maxInterval: Long = 8000L,  // 최대 깜빡임 간격 (ms)
    private val blinkDuration: Long = 150L  // 깜빡임 소요 시간 (ms)
) {
    private var lastBlinkTime = 0L
    private var nextBlinkInterval = randomInterval()
    private var blinkProgress = 0f  // 0=열림, 1=닫힘
    private var isBlinking = false

    fun update(currentTime: Long): Float {
        if (!isBlinking) {
            // 깜빡임 시작 여부 판단
            if (currentTime - lastBlinkTime > nextBlinkInterval) {
                isBlinking = true
                lastBlinkTime = currentTime
                nextBlinkInterval = randomInterval()
            }
            return 0f  // 눈 완전히 열림
        }

        // 깜빡임 진행 중
        val elapsed = currentTime - lastBlinkTime
        blinkProgress = if (elapsed < blinkDuration / 2) {
            // 닫히는 단계 (빠름) - ease-in 적용
            val t = elapsed.toFloat() / (blinkDuration / 2)
            easeIn(t)
        } else if (elapsed < blinkDuration) {
            // 열리는 단계 (느림) - ease-out 적용
            val t = (elapsed - blinkDuration / 2).toFloat() / (blinkDuration / 2)
            1f - easeOut(t)
        } else {
            isBlinking = false
            0f
        }

        return blinkProgress
    }

    private fun randomInterval() =
        minInterval + (Math.random() * (maxInterval - minInterval)).toLong()

    private fun easeIn(t: Float) = t * t
    private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t)
}
```

### 2.2 시선 이동(Eye Movement) 구현

#### 시선 이동의 두 가지 유형
1. **Saccade (급속 이동):** 빠르고 급격한 시선 이동 (한 지점 -> 다른 지점)
2. **Smooth Pursuit (부드러운 추적):** 움직이는 대상을 따라가는 느린 이동

#### LERP 기반 시선 이동 (가장 일반적)
```kotlin
class EyeMovement(
    private val lerpSpeed: Float = 0.1f  // 보간 속도 (0~1)
) {
    var currentX = 0f
    var currentY = 0f
    private var targetX = 0f
    private var targetY = 0f

    fun lookAt(x: Float, y: Float) {
        targetX = x.coerceIn(-1f, 1f)  // 정규화된 좌표
        targetY = y.coerceIn(-1f, 1f)
    }

    fun update() {
        // Linear Interpolation (LERP)
        currentX += (targetX - currentX) * lerpSpeed
        currentY += (targetY - currentY) * lerpSpeed
    }

    fun randomLook() {
        targetX = (Math.random() * 2 - 1).toFloat() * 0.7f
        targetY = (Math.random() * 2 - 1).toFloat() * 0.3f
    }
}
```

#### 자동 시선 이동 (Idle 모드)
```kotlin
class IdleLookController(
    private val minInterval: Long = 1500L,
    private val maxInterval: Long = 4000L
) {
    private var lastLookTime = 0L
    private var nextLookInterval = randomInterval()

    fun update(currentTime: Long, eyeMovement: EyeMovement) {
        if (currentTime - lastLookTime > nextLookInterval) {
            eyeMovement.randomLook()
            lastLookTime = currentTime
            nextLookInterval = randomInterval()
        }
    }

    private fun randomInterval() =
        minInterval + (Math.random() * (maxInterval - minInterval)).toLong()
}
```

### 2.3 감정 표현(Emotion) 시스템

#### 매개변수 기반 감정 표현 (Vector 스타일)
```kotlin
data class EyeExpression(
    val eyeWidth: Float,       // 눈 너비 (0~1)
    val eyeHeight: Float,      // 눈 높이 (0~1)
    val eyeOpenness: Float,    // 눈 열림 정도 (0=닫힘, 1=완전 열림)
    val pupilSize: Float,      // 동공 크기
    val browAngle: Float,      // 눈썹 각도 (-1=슬픔, 0=기본, 1=화남)
    val cornerRadius: Float,   // 모서리 둥글기
    val squint: Float          // 눈 찡그림 정도
)

enum class Emotion {
    NEUTRAL, HAPPY, SAD, ANGRY, SURPRISED, SLEEPY, CURIOUS, LOVE
}

val emotionPresets = mapOf(
    Emotion.NEUTRAL   -> EyeExpression(0.7f, 0.8f, 1.0f, 0.4f, 0.0f, 0.3f, 0.0f),
    Emotion.HAPPY     -> EyeExpression(0.8f, 0.5f, 0.8f, 0.3f, 0.0f, 0.5f, 0.3f),
    Emotion.SAD       -> EyeExpression(0.6f, 0.9f, 0.7f, 0.5f, -0.5f, 0.2f, 0.0f),
    Emotion.ANGRY     -> EyeExpression(0.9f, 0.4f, 0.9f, 0.3f, 0.7f, 0.1f, 0.2f),
    Emotion.SURPRISED -> EyeExpression(0.9f, 1.0f, 1.0f, 0.6f, 0.0f, 0.4f, 0.0f),
    Emotion.SLEEPY    -> EyeExpression(0.6f, 0.3f, 0.3f, 0.3f, -0.2f, 0.4f, 0.0f),
    Emotion.CURIOUS   -> EyeExpression(0.8f, 0.9f, 1.0f, 0.5f, 0.2f, 0.3f, 0.0f),
    Emotion.LOVE      -> EyeExpression(0.8f, 0.8f, 0.9f, 0.5f, 0.0f, 0.5f, 0.1f)
)
```

#### 감정 전환 보간
```kotlin
fun interpolateExpression(
    from: EyeExpression,
    to: EyeExpression,
    progress: Float  // 0~1
): EyeExpression {
    val t = smoothStep(progress)  // 부드러운 전환을 위한 이징
    return EyeExpression(
        eyeWidth = lerp(from.eyeWidth, to.eyeWidth, t),
        eyeHeight = lerp(from.eyeHeight, to.eyeHeight, t),
        eyeOpenness = lerp(from.eyeOpenness, to.eyeOpenness, t),
        pupilSize = lerp(from.pupilSize, to.pupilSize, t),
        browAngle = lerp(from.browAngle, to.browAngle, t),
        cornerRadius = lerp(from.cornerRadius, to.cornerRadius, t),
        squint = lerp(from.squint, to.squint, t)
    )
}

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun smoothStep(t: Float) = t * t * (3f - 2f * t)
```

### 2.4 프레임 기반 vs 벡터 기반 렌더링

| 방식 | 장점 | 단점 | 대표 프로젝트 |
|------|------|------|--------------|
| **프레임/비트맵** | 사실적, 디테일 높음 | 메모리 사용량 큼, 스케일링 어려움 | Adafruit Uncanny Eyes, Irisoled |
| **벡터/프로시저럴** | 경량, 스케일링 자유, 유연함 | 사실적 표현 한계 | RoboEyes, esp32-eyes, Procedural-Expression |
| **하이브리드** | 양쪽 장점 결합 | 구현 복잡도 | Dual_Display_ESP32 |

**Wear OS 추천:** 벡터/프로시저럴 방식
- 원형 디스플레이 적응이 쉬움
- 메모리 효율적
- Compose Canvas API와 자연스럽게 호환

---

## 3. 디자인 패턴 및 스타일

### 3.1 귀여운(Kawaii) 스타일

```
특징:
- 크고 둥근 눈 (화면 면적의 60~80%)
- 단순한 형태 (원형 또는 둥근 사각형)
- 동공이 크고 반짝이는 하이라이트
- 과장된 감정 표현
- 부드럽고 느린 움직임

시각적 구성:
  ┌─────────────────┐
  │   ╭─────╮       │
  │   │ ●  ○│       │  ← 동공 + 하이라이트
  │   │     │       │
  │   ╰─────╯       │
  │        (하나의 큰 눈) │
  └─────────────────┘

원형 디스플레이에서:
  - 전체 화면을 하나의 눈으로 활용
  - 또는 화면을 반으로 나누어 두 눈 표현
```

적합한 프로젝트 참고: FluxGarage RoboEyes, ESP32-Pet-Robot

### 3.2 미니멀리스트 스타일

```
특징:
- 단순한 기하학적 형태 (선, 원, 사각형)
- 흑백 또는 제한된 색상
- 작고 절제된 움직임
- 표현력은 형태 변화로 전달

시각적 구성 (원형 디스플레이):
  ○ ← 기본: 단순한 원형 동공
  ─ ← 닫힘: 수평선
  ◕ ← 시선: 동공 오프셋
  ▼ ← 슬픔: 삼각형/처진 형태
```

적합한 프로젝트 참고: intellar/oled_eye_display

### 3.3 Pixar/Cozmo 스타일 (표현력 중심)

```
특징:
- 사각형 기반의 눈 (둥근 모서리)
- 눈 크기/형태 변화로 풍부한 감정 전달
- 눈썹(eyebrow) 효과 (상단 마스킹)
- 비대칭 표현 가능 (윙크, 의심 등)

시각적 구성:
  기본:    화남:     기쁨:     놀람:
  ┌───┐   ╲───┐   ╰───╯   ┌───┐
  │   │   │   │   │   │   │   │
  └───┘   └───╱   └───┘   │   │
                           └───┘
  (RoundRect) (상단 대각선) (하단 곡선) (세로 확장)
```

적합한 프로젝트 참고: esp32-eyes, Procedural-Expression-Library, Vector

### 3.4 원형 디스플레이 최적화 디자인 제안

```
Wear OS 원형 디스플레이(약 450x450)에 최적화된 접근법:

방안 A: 단일 눈 (전체 화면)
  ╭───────────╮
  │           │
  │   ╭───╮   │    <- 원형 클리핑 영역 내에 하나의 눈
  │   │ ●○│   │    <- 동공 + 하이라이트
  │   ╰───╯   │
  │           │
  ╰───────────╯

  장점: 디테일 표현 가능, 사실적 가능
  단점: 로봇 "얼굴" 느낌 약함

방안 B: 두 눈 (화면 분할) - 추천
  ╭───────────╮
  │ ╭──╮ ╭──╮ │
  │ │● │ │ ●│ │    <- 좌우 두 눈
  │ ╰──╯ ╰──╯ │
  │           │
  ╰───────────╯

  장점: 로봇 캐릭터성 강함, 감정 표현 풍부
  단점: 개별 눈 크기 제한

방안 C: 하이브리드 (눈 + 표정 요소)
  ╭───────────╮
  │  ╲    ╱   │    <- 눈썹 (감정 표현)
  │ ╭──╮ ╭──╮ │
  │ │● │ │ ●│ │    <- 두 눈
  │ ╰──╯ ╰──╯ │
  │   ╰──╯    │    <- 입 (옵션)
  ╰───────────╯

  장점: 가장 풍부한 표현력
  단점: 요소가 많아 복잡
```

---

## 4. 기술적 구현 세부사항

### 4.1 눈 형상의 수학적 모델링

#### 둥근 사각형(RoundRect) 방식 (RoboEyes 스타일)
```kotlin
// 가장 일반적이고 구현이 간단한 방식
fun drawEye(
    canvas: Canvas,
    centerX: Float,
    centerY: Float,
    width: Float,
    height: Float,
    cornerRadius: Float,
    openness: Float  // 0~1, 깜빡임에 사용
) {
    val actualHeight = height * openness
    val rect = RectF(
        centerX - width / 2,
        centerY - actualHeight / 2,
        centerX + width / 2,
        centerY + actualHeight / 2
    )
    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, eyePaint)
}
```

#### 8점 폴리곤 방식 (Procedural-Expression-Library 스타일)
```kotlin
// 가장 유연한 방식 - 다양한 형태 표현 가능
data class EyeShape(
    val points: List<PointF>  // 8개 꼭짓점, 정규화된 좌표 [0,1]
)

fun drawPolygonEye(
    canvas: Canvas,
    shape: EyeShape,
    screenWidth: Float,
    screenHeight: Float,
    offsetX: Float,  // 시선 오프셋
    offsetY: Float
) {
    val path = Path()
    val scaledPoints = shape.points.map { p ->
        PointF(
            p.x * screenWidth + offsetX,
            p.y * screenHeight + offsetY
        )
    }

    // 부드러운 곡선을 위한 큐빅 베지어 보간
    path.moveTo(scaledPoints[0].x, scaledPoints[0].y)
    for (i in scaledPoints.indices) {
        val next = scaledPoints[(i + 1) % scaledPoints.size]
        val cp1x = scaledPoints[i].x + (next.x - scaledPoints[i].x) * 0.5f
        val cp1y = scaledPoints[i].y
        val cp2x = scaledPoints[i].x + (next.x - scaledPoints[i].x) * 0.5f
        val cp2y = next.y
        path.cubicTo(cp1x, cp1y, cp2x, cp2y, next.x, next.y)
    }
    path.close()
    canvas.drawPath(path, eyePaint)
}
```

#### 타원+마스크 방식 (눈꺼풀 시뮬레이션)
```kotlin
// 사실적인 눈 표현에 적합
fun drawEyeWithLids(
    canvas: Canvas,
    eyeCenterX: Float,
    eyeCenterY: Float,
    eyeRadiusX: Float,
    eyeRadiusY: Float,
    upperLidY: Float,  // 상단 눈꺼풀 위치
    lowerLidY: Float   // 하단 눈꺼풀 위치
) {
    // 1. 눈 전체 (타원)
    canvas.save()
    val eyePath = Path().apply {
        addOval(RectF(
            eyeCenterX - eyeRadiusX,
            eyeCenterY - eyeRadiusY,
            eyeCenterX + eyeRadiusX,
            eyeCenterY + eyeRadiusY
        ), Path.Direction.CW)
    }
    canvas.clipPath(eyePath)

    // 2. 공막 (흰자) 배경
    canvas.drawColor(Color.WHITE)

    // 3. 홍채 + 동공
    canvas.drawCircle(eyeCenterX + pupilOffsetX, eyeCenterY + pupilOffsetY,
                      irisRadius, irisPaint)
    canvas.drawCircle(eyeCenterX + pupilOffsetX, eyeCenterY + pupilOffsetY,
                      pupilRadius, pupilPaint)

    // 4. 눈꺼풀 마스킹 (위/아래)
    canvas.drawRect(0f, 0f, canvas.width.toFloat(), upperLidY, lidPaint)
    canvas.drawRect(0f, lowerLidY, canvas.width.toFloat(), canvas.height.toFloat(), lidPaint)

    canvas.restore()
}
```

### 4.2 애니메이션 상태 머신 설계

```kotlin
enum class EyeState {
    IDLE,           // 기본 대기 상태
    BLINKING,       // 깜빡임 중
    LOOKING,        // 시선 이동 중
    TRANSITIONING,  // 감정 전환 중
    SLEEPING,       // 수면 상태
    SPECIAL_ANIM    // 특수 애니메이션 (웃음, 혼란 등)
}

class EyeStateMachine {
    private var currentState = EyeState.IDLE
    private var currentEmotion = Emotion.NEUTRAL
    private var transitionProgress = 1f  // 1=전환 완료

    private val blinkController = BlinkController()
    private val lookController = IdleLookController()
    private val eyeMovement = EyeMovement()

    fun update(deltaTime: Float) {
        when (currentState) {
            EyeState.IDLE -> {
                // 자동 깜빡임 체크
                if (blinkController.shouldBlink()) {
                    currentState = EyeState.BLINKING
                }
                // 자동 시선 이동
                lookController.update(eyeMovement)
                eyeMovement.update()
            }
            EyeState.BLINKING -> {
                val progress = blinkController.update(deltaTime)
                if (progress == 0f && blinkController.isComplete()) {
                    currentState = EyeState.IDLE
                }
            }
            EyeState.TRANSITIONING -> {
                transitionProgress += deltaTime * TRANSITION_SPEED
                if (transitionProgress >= 1f) {
                    transitionProgress = 1f
                    currentState = EyeState.IDLE
                }
            }
            EyeState.SLEEPING -> {
                // 느린 호흡 애니메이션만 적용
            }
            EyeState.SPECIAL_ANIM -> {
                // 특수 애니메이션 프레임 진행
            }
            EyeState.LOOKING -> {
                eyeMovement.update()
                if (eyeMovement.isAtTarget()) {
                    currentState = EyeState.IDLE
                }
            }
        }
    }

    fun setEmotion(emotion: Emotion) {
        if (emotion != currentEmotion) {
            currentEmotion = emotion
            transitionProgress = 0f
            currentState = EyeState.TRANSITIONING
        }
    }
}
```

### 4.3 랜덤 깜빡임 타이밍 알고리즘

```kotlin
/**
 * 자연스러운 깜빡임 패턴 생성
 *
 * 연구 근거:
 * - 평균 깜빡임 빈도: 15~20회/분 (성인)
 * - 집중 시: 3~4회/분으로 감소
 * - 대화 시: 26회/분까지 증가
 * - 깜빡임은 포아송 분포에 가까움
 */
class NaturalBlinkTimer(
    private var baseRate: Float = 15f  // 분당 깜빡임 횟수
) {
    private val random = Random()

    // 다음 깜빡임까지의 간격 (ms) 생성
    fun nextInterval(): Long {
        // 지수 분포 (포아송 과정의 간격 분포)
        val meanInterval = 60000f / baseRate  // ms 단위 평균 간격
        val interval = -meanInterval * ln(1f - random.nextFloat())

        // 너무 짧거나 긴 간격 방지
        return interval.toLong().coerceIn(1000L, 15000L)
    }

    // 감정에 따른 깜빡임 빈도 조정
    fun adjustForEmotion(emotion: Emotion) {
        baseRate = when (emotion) {
            Emotion.NEUTRAL  -> 15f
            Emotion.HAPPY    -> 18f
            Emotion.SAD      -> 12f
            Emotion.ANGRY    -> 10f
            Emotion.SURPRISED -> 5f   // 놀라면 깜빡임 감소
            Emotion.SLEEPY   -> 25f   // 졸리면 깜빡임 증가
            Emotion.CURIOUS  -> 8f    // 호기심 -> 주시 -> 깜빡임 감소
            Emotion.LOVE     -> 20f   // 설렘 -> 깜빡임 증가
        }
    }
}
```

### 4.4 터치/센서 반응 로직

```kotlin
/**
 * Wear OS에서 사용 가능한 입력 소스와 눈 반응 매핑
 */
class InputReactionController(
    private val eyeStateMachine: EyeStateMachine,
    private val eyeMovement: EyeMovement
) {
    // 1. 터치 입력 -> 시선 추적
    fun onTouch(x: Float, y: Float, screenWidth: Float, screenHeight: Float) {
        // 터치 좌표를 정규화된 시선 좌표로 변환
        val normalizedX = (x / screenWidth) * 2f - 1f  // -1 ~ 1
        val normalizedY = (y / screenHeight) * 2f - 1f
        eyeMovement.lookAt(normalizedX, normalizedY)
    }

    // 2. 화면 탭 -> 깜빡임 트리거
    fun onTap() {
        eyeStateMachine.triggerBlink()
    }

    // 3. 더블 탭 -> 감정 변경
    fun onDoubleTap() {
        eyeStateMachine.cycleEmotion()
    }

    // 4. 가속도계 -> 시선 추적 (기기 기울기 기반)
    fun onAccelerometerUpdate(x: Float, y: Float) {
        // 가속도계 값을 시선 방향으로 매핑
        val lookX = (-x / 9.8f).coerceIn(-1f, 1f)
        val lookY = (y / 9.8f).coerceIn(-1f, 1f)
        eyeMovement.lookAt(lookX * 0.5f, lookY * 0.3f)
    }

    // 5. 손목 회전(Rotary Input) -> 감정 강도
    fun onRotaryInput(delta: Float) {
        eyeStateMachine.adjustEmotionIntensity(delta)
    }
}
```

---

## 5. Android/Kotlin Canvas 포팅 전략

### 5.1 C++/Arduino -> Kotlin/Compose 매핑 표

| Arduino (C++ / Adafruit GFX) | Android Canvas | Jetpack Compose Canvas |
|------|------|------|
| `display.fillRoundRect(x,y,w,h,r,color)` | `canvas.drawRoundRect(rect, rx, ry, paint)` | `drawRoundRect(color, topLeft, size, cornerRadius)` |
| `display.fillCircle(x,y,r,color)` | `canvas.drawCircle(cx, cy, r, paint)` | `drawCircle(color, center, radius)` |
| `display.fillRect(x,y,w,h,color)` | `canvas.drawRect(rect, paint)` | `drawRect(color, topLeft, size)` |
| `display.drawLine(x1,y1,x2,y2,color)` | `canvas.drawLine(x1,y1,x2,y2,paint)` | `drawLine(color, start, end)` |
| `display.clearDisplay()` | `canvas.drawColor(Color.BLACK)` | `drawRect(Color.Black)` |
| `millis()` | `System.currentTimeMillis()` | `withFrameMillis {}` / `LaunchedEffect` |
| `delay(ms)` (blocking) | `Handler.postDelayed` | `delay(ms)` (coroutine, non-blocking) |

### 5.2 Jetpack Compose Canvas 기반 구현 예제

```kotlin
@Composable
fun RobotEyeView(
    emotion: Emotion = Emotion.NEUTRAL,
    modifier: Modifier = Modifier
) {
    // 애니메이션 상태
    val eyeState = remember { RobotEyeState() }

    // 프레임 애니메이션 루프
    LaunchedEffect(Unit) {
        while (true) {
            withFrameMillis { frameTimeMillis ->
                eyeState.update(frameTimeMillis)
            }
        }
    }

    // 감정 변경 반응
    LaunchedEffect(emotion) {
        eyeState.setEmotion(emotion)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // 원형 클리핑 (Wear OS 원형 디스플레이)
        clipPath(Path().apply {
            addOval(Rect(Offset.Zero, size))
        }) {
            // 배경
            drawRect(color = Color.Black)

            val expression = eyeState.currentExpression
            val blinkProgress = eyeState.blinkProgress
            val lookX = eyeState.lookX
            val lookY = eyeState.lookY

            // 왼쪽 눈
            drawEye(
                centerX = size.width * 0.35f + lookX * 15f,
                centerY = size.height * 0.45f + lookY * 10f,
                width = size.width * 0.25f * expression.eyeWidth,
                height = size.height * 0.35f * expression.eyeHeight * (1f - blinkProgress),
                cornerRadius = size.minDimension * 0.05f * expression.cornerRadius,
                color = Color.White
            )

            // 오른쪽 눈
            drawEye(
                centerX = size.width * 0.65f + lookX * 15f,
                centerY = size.height * 0.45f + lookY * 10f,
                width = size.width * 0.25f * expression.eyeWidth,
                height = size.height * 0.35f * expression.eyeHeight * (1f - blinkProgress),
                cornerRadius = size.minDimension * 0.05f * expression.cornerRadius,
                color = Color.White
            )
        }
    }
}

private fun DrawScope.drawEye(
    centerX: Float,
    centerY: Float,
    width: Float,
    height: Float,
    cornerRadius: Float,
    color: Color
) {
    if (height < 2f) {
        // 닫힌 눈 - 수평선으로 표현
        drawLine(
            color = color,
            start = Offset(centerX - width / 2, centerY),
            end = Offset(centerX + width / 2, centerY),
            strokeWidth = 3f
        )
    } else {
        drawRoundRect(
            color = color,
            topLeft = Offset(centerX - width / 2, centerY - height / 2),
            size = Size(width, height),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius)
        )
    }
}
```

### 5.3 성능 고려사항 (60fps 유지)

```
60fps를 위한 핵심 전략:

1. 매 프레임 작업 최소화
   - 상태 변경이 있을 때만 재계산
   - 불필요한 객체 생성 방지 (remember 활용)
   - Path 객체 재사용

2. Compose Canvas 최적화
   - graphicsLayer 사용으로 GPU 가속
   - drawWithCache로 정적 요소 캐싱
   - remember { Path() }로 Path 재사용

3. 애니메이션 정밀도
   - withFrameMillis로 프레임 동기화
   - deltaTime 기반 업데이트 (프레임 독립적)
   - 부동소수점 연산 최소화

4. 메모리 관리
   - 비트맵 사용 시 재사용 (inBitmap)
   - Paint 객체 캐싱
   - GC 압력 최소화

5. Wear OS 특수 고려사항
   - Ambient 모드에서 애니메이션 중지
   - 배터리 절약을 위한 프레임레이트 조절
   - Always-on Display에서는 정적 이미지 사용
```

---

## 6. Wear OS 원형 디스플레이 적용 시 고려사항

### 6.1 디스플레이 특성

| 항목 | 일반적인 Wear OS 스펙 |
|------|---------------------|
| 해상도 | 396x396 ~ 466x466 |
| 형태 | 원형 |
| 크기 | 1.2" ~ 1.5" |
| 밀도 | ~320 DPI |
| 색상 | AMOLED (풀컬러) |

### 6.2 원형 디스플레이 고유 과제

```
1. 클리핑 영역
   - 원형 디스플레이는 사각형의 약 21%를 잘라냄
   - 모서리 영역을 활용하지 않는 디자인 필요
   - 핵심 UI 요소는 중앙 영역에 배치

2. 시각적 균형
   - 두 눈 배치 시 수평 중심선 기준 대칭
   - 원형 경계와 눈 형태의 조화 고려
   - 상단/하단 여백은 눈썹/입 등 부가 요소 공간

3. 터치 영역
   - 원형 터치 감지 영역
   - 가장자리 터치의 정확도 낮음
   - 시선 추적용 터치는 중앙 영역 위주

4. Always-on Display (AOD) 모드
   - OLED 번인(burn-in) 방지 필요
   - 정적 이미지 또는 매우 느린 애니메이션
   - 밝기 대폭 감소 (흰색 최소화)
   - 잠든 눈(sleeping eyes) 표현이 자연스러움
```

### 6.3 배터리 최적화 전략

```kotlin
class BatteryAwareAnimator {
    enum class PowerMode {
        FULL,      // 60fps, 모든 애니메이션 활성
        REDUCED,   // 30fps, 간소화된 애니메이션
        AMBIENT    // 정적 이미지, 1분 간격 업데이트
    }

    fun getFrameDelay(mode: PowerMode): Long = when (mode) {
        PowerMode.FULL -> 16L      // ~60fps
        PowerMode.REDUCED -> 33L   // ~30fps
        PowerMode.AMBIENT -> 60000L // 1분
    }

    fun shouldAnimate(mode: PowerMode): Boolean =
        mode != PowerMode.AMBIENT

    // Ambient 모드에서의 표시 (AOD)
    fun getAmbientExpression(): EyeExpression {
        return EyeExpression(
            eyeWidth = 0.5f,
            eyeHeight = 0.1f,  // 거의 닫힌 눈
            eyeOpenness = 0.1f,
            pupilSize = 0f,
            browAngle = 0f,
            cornerRadius = 0.5f,
            squint = 0f
        )
    }
}
```

### 6.4 Wear OS Scaffold 통합

```kotlin
@Composable
fun RobotEyeWatchFace() {
    Scaffold(
        timeText = {
            // TimeText는 눈 위에 오버레이로 표시하거나 숨김
        },
        vignette = {
            Vignette(vignettePosition = VignettePosition.TopAndBottom)
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 로봇 눈 애니메이션
            RobotEyeView(
                emotion = currentEmotion,
                modifier = Modifier.fillMaxSize()
            )

            // 시간 표시 (눈 사이 또는 하단)
            Text(
                text = currentTime,
                style = MaterialTheme.typography.caption1,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp),
                color = Color.White.copy(alpha = 0.7f)
            )
        }
    }
}
```

---

## 7. 결론 및 권장 접근법

### 7.1 최적 구현 전략 요약

| 측면 | 권장 사항 | 참고 프로젝트 |
|------|----------|--------------|
| **렌더링 방식** | 벡터/프로시저럴 (RoundRect + Path) | RoboEyes, Procedural-Expression |
| **아키텍처** | 상태 머신 + 감정 보간 시스템 | esp32-eyes, Vector |
| **눈 디자인** | 두 눈 (Cozmo/Kawaii 스타일) | RoboEyes, esp32-eyes |
| **애니메이션 API** | Jetpack Compose Animatable + Canvas | Android 공식 문서 |
| **깜빡임** | 지수 분포 랜덤 + 비대칭 이징 | Disney Research, RoboEyes |
| **감정 표현** | 매개변수 프리셋 + 선형 보간 | Vector (4축 시스템) |
| **입력 반응** | 터치 + 가속도계 + 로터리 입력 | Dual_Display_ESP32 |

### 7.2 구현 우선순위

```
Phase 1: 기본 렌더링
  ├── Compose Canvas 기반 눈 그리기 (RoundRect)
  ├── 원형 클리핑 적용
  └── 기본 색상/크기 설정

Phase 2: 핵심 애니메이션
  ├── 깜빡임 (자동 랜덤)
  ├── 시선 이동 (LERP 기반)
  └── Idle 모드 (랜덤 시선)

Phase 3: 감정 시스템
  ├── 감정 프리셋 정의 (8개)
  ├── 감정 전환 보간
  └── 감정별 깜빡임 빈도 조정

Phase 4: 인터랙션
  ├── 터치 반응 (시선 추적)
  ├── 가속도계 반응 (기기 기울기)
  └── 특수 애니메이션 (웃음, 혼란 등)

Phase 5: Wear OS 최적화
  ├── AOD 모드 대응
  ├── 배터리 최적화
  └── 시간 표시 통합
```

### 7.3 핵심 참고 리소스

| 리소스 | URL | 용도 |
|--------|-----|------|
| FluxGarage RoboEyes | https://github.com/FluxGarage/RoboEyes | 기본 API 설계 참고 |
| esp32-eyes | https://github.com/playfultechnology/esp32-eyes | 아키텍처 패턴 참고 |
| Procedural-Expression | https://github.com/ggldnl/Procedural-Expression-Library | 폴리곤 보간 방식 참고 |
| Vector Animations | https://github.com/digital-dream-labs/vector-animations-build | 감정 파라미터 시스템 참고 |
| Dual_Display_ESP32 | https://github.com/intellar/Dual_Display_ESP32 | 원형 TFT 구현 참고 |
| Adafruit Uncanny Eyes | https://github.com/adafruit/Uncanny_Eyes | 사실적 눈 렌더링 참고 |
| Compose Canvas 공식 문서 | https://developer.android.com/develop/ui/compose/graphics/draw/overview | Android Canvas API |
| Disney Research - Eye Blinks | 논문 PDF | 깜빡임 역학 연구 |
| Disney Research - Robot Gaze | 논문 PDF | 로봇 시선 행동 설계 |

---

> **결론:** Wear OS 원형 디스플레이에서 로봇 눈 애니메이션을 구현하기 위한 가장 효과적인 접근법은 **FluxGarage RoboEyes의 벡터 렌더링 방식 + esp32-eyes의 객체지향 아키텍처 + Vector의 매개변수 기반 감정 시스템 + Procedural-Expression의 폴리곤 보간 기법**을 결합하여, Jetpack Compose Canvas API 위에 구현하는 것이다. 이 조합은 유연한 표현력, 부드러운 전환, 그리고 원형 디스플레이에 대한 자연스러운 적응을 제공한다.

# Music Mode 설계 문서

> **날짜**: 2026-03-27
> **목적**: 스마트폰 음악 재생 감지 → 방사형 네온 바 비주얼라이저 + 로봇 눈 음악 반응 모드

---

## 1. 핵심 결정 사항

| 항목 | 결정 |
|------|------|
| 오디오 데이터 소스 | Perlin Noise + 가짜 BPM (워치 단독, Companion App 불필요) |
| 비주얼라이저 스타일 | 방사형 네온 바 (Radial Bars) 32개 |
| 바 배치 영역 | 30~100% (눈 위까지 덮음) |
| 투명도 전략 | 균일 alpha 0.15~0.20 |
| 눈 반응 동작 | 크기 펄스 + 좌우 스윙 + 글로우 변화 |
| 음악 전용 감정 | Emotion.GROOVE (네온 시안 #00FFFF) |
| GROOVE 눈 모양 | 큰 눈 베이스 (열림 0.85) + 2~3비트 중 1번 가늘게 감기 |
| 터치 이벤트 처리 | 눈만 터치 감정 전환, 비주얼라이저 계속 재생, autoRevert 후 GROOVE 복귀 |
| 음악 감지 방법 | AudioManager.isMusicActive() 1.5초 폴링 |

---

## 2. 아키텍처

```
AudioManager.isMusicActive() (1.5초 폴링)
    │
    ▼
MusicModeController
    ├── RhythmSimulationEngine (Perlin Noise + BPM 80~140)
    │     ├── beatIntensity (0~1)
    │     ├── swayX/swayY
    │     ├── eyeScalePulse
    │     ├── glowPulse
    │     └── squintTrigger (2~3비트 중 1회)
    │
    ├──→ GazeCompositor.musicSway (ADDITIVE)
    ├──→ ExpressionCompositor (scalePulse, glowPulse)
    ├──→ EmotionEngine.setEmotion(GROOVE)
    └──→ MusicVisualizerRenderer (방사형 네온 바)

터치 이벤트:
    ├── 비주얼라이저: 계속 재생 (영향 없음)
    ├── 눈: 터치 감정 + 펄스/스윙 일시 중단
    └── autoRevert 후: GROOVE 복귀 + 펄스/스윙 재개
```

---

## 3. 새로 만들 파일

### 3.1 MusicModeController.kt
- 위치: `app/src/main/java/com/watchaibo/engine/MusicModeController.kt`
- 역할: 음악 모드 상태 관리, 리듬 시뮬레이션, 출력값 제공
- 내부 클래스: RhythmSimulationEngine, SimplePerlinNoise
- 출력: beatIntensity, swayX, swayY, eyeScalePulse, glowPulse, squintTrigger
- 전환: ENTER_TRANSITION 1.5초, EXIT_TRANSITION 2초

### 3.2 MusicVisualizerRenderer.kt
- 위치: `app/src/main/java/com/watchaibo/ui/MusicVisualizerRenderer.kt`
- 역할: 방사형 네온 바 32개 Canvas 렌더링
- 바 영역: 반지름 30~100%
- 투명도: 균일 alpha 0.15~0.20
- 네온 글로우: BlurMaskFilter + nativeCanvas (기존 EyeRenderer 패턴)
- 색상: 현재 감정의 glowColor 연동

---

## 4. 수정할 파일

### 4.1 Emotion.kt
- GROOVE 추가 (displayName="그루브")

### 4.2 EyeExpression.kt
- GROOVE 매핑: 열림 0.85, 높이 0.55, 글로우 색상 #00FFFF

### 4.3 GazeCompositor.kt
- musicSway 레이어 추가 (ADDITIVE, priority 0, lerpSpeed 0.20)

### 4.4 ExpressionCompositor.kt
- musicScalePulse, musicOpennessPulse 파라미터 추가

### 4.5 RobotEyeScreen.kt
- MusicModeController 인스턴스 생성
- AudioManager.isMusicActive() 폴링 (1.5초)
- 프레임 루프에 음악 모드 업데이트 통합
- MusicVisualizerRenderer 호출 (눈 렌더링 후 오버레이)
- 터치 감정 중 GROOVE 펄스/스윙 일시 중단 로직
- autoRevert 후 GROOVE 자동 복귀

---

## 5. RhythmSimulationEngine 상세

### BPM 시뮬레이션
- 범위: 80~140 BPM
- 변경 주기: 16~32비트마다 (약 7~24초)
- 전환: 4비트에 걸쳐 선형 보간
- Perlin drift: ±5 BPM 미세 변동

### 비트 곡선 (ADSR)
- Attack (0~10%): 급상승
- Decay (10~30%): 감쇠
- Sustain+Release (30~100%): 서서히 사라짐

### 강세 패턴
- BASIC: [1.0, 0.4, 0.7, 0.4]
- SYNCO: [1.0, 0.3, 0.5, 0.8]
- HALF: [1.0, 0.2, 1.0, 0.2]
- BUILDUP: [0.5, 0.6, 0.7, 1.0]
- 패턴 전환: 16~32비트마다 랜덤

### 가늘게 감기 (Squint)
- 빈도: 2~3비트 중 1번 (강박 시)
- 눈 열림: 0.85 → 0.3 (0.15초) → 0.85 (0.4초)
- beatIntensity > 0.7 && 강박일 때 트리거

---

## 6. MusicVisualizerRenderer 상세

### 방사형 네온 바
- 개수: 32개
- 배치: 중심에서 방사형, 12시 방향부터 시계방향
- 시작 반지름: 화면 반지름 * 0.30
- 끝 반지름: 화면 반지름 * 0.30 + amplitude * maxBarHeight
- maxBarHeight: 화면 반지름 * 0.65
- 바 너비: 4~5dp
- 글로우 반경: 8~12dp

### 오디오 데이터 → 바 매핑
- 32개 바에 8밴드 에너지를 보간하여 매핑
- 인접 바 간 스무딩으로 자연스러운 파형

### 색상
- 현재 감정의 glowColor 사용
- GROOVE 모드: 네온 시안 #00FFFF
- 터치 감정 시: 해당 감정의 glowColor로 자연스럽게 전환

---

## 7. 터치 이벤트 처리 플로우

```
음악 재생 중 (GROOVE 활성)
    │
    ├── 탭 → EmotionEngine.setEmotion(SURPRISED)
    │     ├── 눈: SURPRISED 표정
    │     ├── 비주얼라이저: 계속 재생
    │     ├── 크기 펄스/스윙: 일시 중단
    │     └── 2~3초 후 autoRevert → NEUTRAL
    │           └── 프레임 루프: NEUTRAL + 음악재생중 → GROOVE 재설정
    │                 └── 펄스/스윙 재개
    │
    ├── 더블탭 → EmotionEngine.setEmotion(LOVE)
    │     └── (동일 플로우)
    │
    └── 롱프레스 → EmotionEngine.setEmotion(SLEEPY)
          └── (동일 플로우)
```

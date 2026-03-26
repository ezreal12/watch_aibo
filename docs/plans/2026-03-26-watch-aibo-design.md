# Watch Aibo - 디자인 문서

> 작성일: 2026-03-26
> 상태: 확정

---

## 1. 프로젝트 개요

**Watch Aibo**는 TicWatch Pro 5 (Wear OS 3/4)에서 동작하는 커스텀 런처 앱이다. 홈 화면에 네온 글로우 스타일의 로봇 눈이 실시간으로 깜빡이고, 주변을 둘러보고, 터치/센서에 반응하며, 시간대와 상황에 따라 성격이 변하는 살아있는 반려 로봇.

### 핵심 결정사항

| 항목 | 결정 |
|------|------|
| 눈 스타일 | Cozmo/Vector 스타일 두 눈 |
| 렌더링 방식 | RoundRect 기반 (보조: Path/베지어) |
| 비주얼 | 네온/글로우 스타일 (AMOLED 검정 배경) |
| 색상 | 감정별 색상 변화 (시안/녹색/빨강/파랑/핑크/노랑/주황) |
| 성격 | 상태 적응형 (시간/센서에 따라 변화) |
| 내비게이션 | 홈 화면 전체 = 로봇 눈, 스와이프는 시스템 기본 유지 |
| 배포 | 개인용 사이드로딩 (Play Store 미출시) |
| 배터리 | 최적화 미고려, 애니메이션 상시 구동 |
| 로깅 | 모든 소스코드에 철저한 로깅 적용 필수 |

---

## 2. 기술 스택

```
Language:     Kotlin
UI:           Jetpack Compose for Wear OS
렌더링:       Compose Canvas (drawRoundRect + blur glow)
애니메이션:    Animatable + rememberInfiniteTransition
빌드:         compileSdk 34, minSdk 30, targetSdk 34
런처 등록:    HOME + DEFAULT intent-filter
설치:         ADB 사이드로딩
```

---

## 3. 앱 아키텍처

```
MainActivity (HOME launcher, singleTask)
  └── RobotEyeScreen (Composable)
        ├── EyeRenderer        — Canvas 렌더링 (RoundRect + glow)
        ├── EmotionEngine      — 감정 상태 관리 + 색상 매핑
        ├── BehaviorController — Idle 행동, 상태 적응형 성격
        ├── BlinkController    — 자동 깜빡임
        ├── GazeController     — 시선 이동 (LERP)
        ├── TouchHandler       — 탭/롱프레스/더블탭/쓰다듬기 인식
        └── SensorHandler      — 가속도계, 걸음감지, 크라운 입력
```

### 파일 구조

```
app/src/main/java/com/watchaibo/
├── MainActivity.kt
├── model/
│   ├── Emotion.kt          — 감정 enum + 색상 매핑
│   ├── EyeExpression.kt    — 눈 파라미터 데이터 클래스
│   └── EyeState.kt         — 전체 눈 상태 (위치, 깜빡임, 감정)
├── engine/
│   ├── EmotionEngine.kt    — 감정 상태 머신 + 전환 로직
│   ├── BlinkController.kt  — 자동 깜빡임 타이밍
│   └── GazeController.kt   — LERP 시선 이동
├── input/
│   ├── TouchHandler.kt     — 제스처 인식
│   └── SensorHandler.kt    — 하드웨어 센서
├── behavior/
│   └── BehaviorController.kt — 상태 적응형 성격 시스템
├── renderer/
│   └── EyeRenderer.kt      — Canvas 기반 렌더링
├── ui/
│   └── RobotEyeScreen.kt   — 통합 Composable
└── util/
    └── WatchAiboLogger.kt   — 로깅 유틸리티
```

---

## 4. 감정 시스템

### 감정 목록 + 색상 매핑

| 감정 | 글로우 색상 | 트리거 |
|------|-----------|--------|
| NEUTRAL | 시안 #00FFFF | 기본 상태 |
| HAPPY | 녹색 #39FF14 | 탭 반응, 쓰다듬기 |
| ANGRY | 빨강 #FF1744 | (예약) |
| SAD | 파랑 #448AFF | 오래 안봄 → 삐짐 |
| SURPRISED | 노랑 #FFEA00 | 탭 즉시 반응 |
| SLEEPY | 주황 #FF9100 | 밤시간, 롱프레스 |
| CURIOUS | 시안 밝은 #18FFFF | 호기심 시선 |
| LOVE | 핑크 #FF4081 | 더블탭 (하트 눈) |
| DIZZY | 보라 #E040FB | 연속 빠른 탭 |
| DEAD | 어두운 빨강 #B71C1C | 배터리 매우 낮음 |
| STAR | 금색 #FFD740 | 특수 이벤트 |

### 감정 전환

모든 감정 전환은 `animateFloatAsState` + smoothStep 이징으로 300ms~500ms에 걸쳐 부드럽게 보간.

---

## 5. 인터랙션 기능 목록

### 기본 동작 (상시)
1. 랜덤 자동 깜빡임 (3~8초 간격, 비대칭 속도)
2. 랜덤 시선 이동 (Idle 모드, LERP)
3. 터치 위치 따라 눈동자 이동

### 터치 반응
4. 탭 → 놀람 → 기쁨 전환
5. 연속 빠른 탭 → 어지러움 (눈 빙글빙글)
6. 롱프레스 → 졸림 (눈 천천히 감김)
7. 쓰다듬기 (짧은 스와이프 반복) → 행복

### 센서 연동
8. 손목 기울기 → 시선 이동 (가속도계)
9. 걸음 감지 → 눈 통통 튀기
10. 크라운 회전 → 눈 크기 변화

### 시간 기반
11. 밤시간 → 졸림/꾸벅꾸벅
12. 오래 안봄 → 삐짐 → 기쁨

### 특수 애니메이션
13. 더블탭 → 하트 눈
14. 별 눈 이펙트
15. X_X 죽은 눈 (배터리 낮음)

---

## 6. 상태 적응형 성격 시스템

```
시간대별 성격:
  06:00~12:00 (아침): 호기심 강아지 - 활발, 빈번한 시선 이동, 빠른 깜빡임
  12:00~18:00 (낮):   장난꾸러기 - 에너지, 윙크, 과장 리액션
  18:00~22:00 (저녁): 차분한 고양이 - 느긋, 느린 시선, 반쯤 감은 눈
  22:00~06:00 (밤):   졸림 모드 - 꾸벅꾸벅, 하품

센서 기반 오버라이드:
  걷는 중 (걸음 감지): 활발 모드 강제
  가만히 5분+: 점점 차분해짐
  시계 들어올림 (wrist raise): 반가움 반응
```

---

## 7. Google Play 정책 우회

개인용 사이드로딩이므로 다음 정책을 무시:
- 시간 표시 의무 없음 → 로봇 눈만 표시
- targetSdk 제약 없음 (하지만 34 사용 권장)
- 앱 품질 기준 WO-P1~P8 불필요
- 검은색 배경은 자연스럽게 충족 (AMOLED + 네온 글로우)

설치 방법:
```bash
adb connect <watch-ip>:5555
adb install app-debug.apk
adb shell cmd package set-home-activity com.watchaibo/.MainActivity
```

---

## 8. 로깅 정책

**모든 소스코드에 철저한 로깅을 적용한다.**

```kotlin
// 로깅 유틸리티 (WatchAiboLogger.kt)
object WatchAiboLogger {
    fun d(tag: String, message: String)  // Debug
    fun i(tag: String, message: String)  // Info
    fun w(tag: String, message: String)  // Warning
    fun e(tag: String, message: String, throwable: Throwable? = null)  // Error
}
```

로깅 적용 기준:
- 컴포넌트 초기화/해제 시 로그
- 감정 전환 시 로그 (이전 → 이후)
- 터치/센서 이벤트 수신 시 로그
- 성격 모드 변경 시 로그
- 에러 발생 시 즉시 로그 + 스택트레이스
- 애니메이션 상태 변화 시 디버그 로그

# Watch Aibo 배터리 최적화 종합 계획

> **현재 상태**: ~12시간 배터리 (TicWatch Pro 5 Enduro, 628mAh)
> **목표**: 18-24시간 배터리 (잠금/절전 없이 로봇 눈 상시 표시)
> **작성일**: 2026-03-30

---

## 종합 분석 요약

4개 영역(렌더링, 엔진, 입력/서비스, 베스트 프랙티스) 병렬 조사 결과,
배터리 12시간 방전의 핵심 원인은 다음 5가지로 수렴:

| # | 원인 | 예상 기여도 | 근거 |
|---|------|-----------|------|
| 1 | **FULL_POWER 60fps + idle 전환 실패** | ~25-30% | 센서 노이즈로 `isAnimating`이 거의 항상 true → 60fps 상시 유지 |
| 2 | **가속도계+자이로 50Hz 상시 동작** | ~20-30% | SENSOR_DELAY_GAME = 게임용. 매 이벤트마다 6가지 연산 체인 |
| 3 | **BlurMaskFilter 매 프레임 재생성** | ~10-15% | GPU 셰이더 객체를 캐싱 없이 60fps로 재생성 |
| 4 | **매 프레임 객체 대량 생성 (GC 압력)** | ~5-10% | Path, EyeState, BehaviorParams, 정렬 리스트 등 |
| 5 | **심박수 센서 + 로거 flush** | ~5-10% | PPG LED 상시 + 매 로그 디스크 쓰기 |

---

## 최적화 항목 (우선순위순)

### 🔴 Phase 1: 즉시 적용 (코드 변경 최소, 효과 최대)

#### 1-1. Active FPS 30fps 제한 + Idle FPS 대폭 감소
- **파일**: `PowerProfile.kt`
- **변경**:
  - FULL_POWER: active 16ms→33ms (60→30fps), idle 66ms→200ms (15→5fps)
  - MODERATE: active 33ms 유지, idle 100ms→250ms (10→4fps)
- **예상 효과**: 렌더링 부하 40-50% 감소

#### 1-2. isAnimating 판별 조건 완화
- **파일**: `RobotEyeScreen.kt`
- **변경**:
  - `!gazeCompositor.hasArrived()` 조건 제거 (센서 노이즈로 항상 true)
  - 깜빡임은 idle 판별에서 제외 (예측 가능한 자동 동작)
  - idle 전환 지연: 2000ms→500ms
- **예상 효과**: idle 상태 체류 시간 80%+ 증가

#### 1-3. 센서 샘플링 레이트 감소
- **파일**: `SensorHandler.kt`
- **변경**:
  - 가속도계: SENSOR_DELAY_GAME(50Hz)→SENSOR_DELAY_UI(16Hz)
  - 자이로: 독립 상수, SENSOR_DELAY_NORMAL(5Hz) 또는 100ms(10Hz)
- **예상 효과**: 센서 전력 60-70% 감소

#### 1-4. BlurMaskFilter 캐싱
- **파일**: `EyeRenderer.kt`, `MusicVisualizerRenderer.kt`
- **변경**: glowIntensity 변경 시에만 BlurMaskFilter 재생성, 나머지 프레임은 캐싱된 인스턴스 재사용
- **예상 효과**: GPU 셰이더 설정 비용 90%+ 감소

**Phase 1 합산 예상 효과**: 12시간 → 18-20시간

---

### 🟡 Phase 2: 중간 난이도 최적화

#### 2-1. 심박수 센서 주기적 샘플링
- **파일**: `SensorHandler.kt`
- **변경**: 연속 모니터링 → 5분마다 30초 측정 사이클
- **예상 효과**: HR 센서 전력 90% 감소

#### 2-2. GazeCompositor 정렬 캐싱
- **파일**: `GazeCompositor.kt`
- **변경**: `sortedByDescending` 결과를 캐싱 (레이어 priority는 고정값)
- **예상 효과**: 매 프레임 리스트 할당 제거

#### 2-3. BehaviorController dirty flag
- **파일**: `BehaviorController.kt`
- **변경**: 입력 변경 시에만 `computeCurrentParams()` 호출 (dirty flag 패턴)
- **예상 효과**: 초당 180개 단기 객체 제거

#### 2-4. IdleLifeController sin() 주기 감소
- **파일**: `IdleLifeController.kt`
- **변경**: 매 프레임 → 150ms 간격으로 sin() 계산 (출력 범위 ±0.04로 시각 차이 없음)
- **예상 효과**: 삼각함수 호출 89% 감소

#### 2-5. Path 객체 캐싱
- **파일**: `EyeRenderer.kt`, `AmbientEyeRenderer.kt`
- **변경**: 클리핑 Path를 `remember`로 캐싱, 하트/별 Path도 조건부 캐싱
- **예상 효과**: GC 압력 감소

#### 2-6. Logger 최적화
- **파일**: `WatchAiboLogger.kt`
- **변경**:
  - `flush()` 제거, 50줄마다 또는 ERROR 레벨에서만 flush
  - Release 빌드: FILE_LOG_MIN_LEVEL = INFO (2)
- **예상 효과**: 디스크 I/O 95% 감소

#### 2-7. 음악 폴링 주기 동적 조절
- **파일**: `RobotEyeScreen.kt`
- **변경**: 재생 중 3초, 미재생 10초로 동적 조절
- **예상 효과**: 폴링 빈도 70% 감소

**Phase 2 합산 예상 효과**: 18-20시간 → 20-24시간

---

### 🟢 Phase 3: 구조적 개선 (선택적)

#### 3-1. EyeState 변경 감지 최적화
- 매 프레임 data class 생성 → 변경 시에만 대입

#### 3-2. 음악 비주얼라이저 경량화
- 바 개수: 32→16, 배터리 50% 이하에서 글로우 비활성화

#### 3-3. 글로우 효과 경량화
- BlurMaskFilter → 반투명 확대 RoundRect로 시뮬레이션 (GPU 비용 80% 감소)

#### 3-4. onTiltChanged 콜백 스로틀링
- 프레임레이트에 맞춰 콜백 빈도 제한 (30Hz 상한)

#### 3-5. ProGuard/R8 활성화
- `isMinifyEnabled = true` + 난독화 설정

#### 3-6. OLED 색상 최적화
- 파란색 최소화 (R:G:B 전력비 = 1:1:3.5)
- 네온 시안(#00FFFF) → 네온 그린(#00FF00) 대안 검토

#### 3-7. Pseudo-Ambient 모드
- 착용 중 정적 5분 이상 → 글로우 끄기 + 윤곽선만 + 2fps

#### 3-8. TYPE_ROTATION_VECTOR 사용
- 가속도계+자이로 대신 하드웨어 퓨전 센서 사용 (CPU 33% 절감)

**Phase 3 합산 예상 효과**: 24시간 → 24-30시간+

---

## 구현 순서 권장

```
Phase 1 (즉시 적용, 1-2시간 작업)
├── 1-1 PowerProfile FPS 조정
├── 1-2 isAnimating 조건 완화
├── 1-3 센서 샘플링 레이트 감소
└── 1-4 BlurMaskFilter 캐싱
    → 빌드 & 테스트 → 배터리 측정

Phase 2 (중간 최적화, 2-3시간 작업)
├── 2-1 심박수 주기적 샘플링
├── 2-2 GazeCompositor 정렬 캐싱
├── 2-3 BehaviorController dirty flag
├── 2-4 IdleLifeController sin() 주기
├── 2-5 Path 객체 캐싱
├── 2-6 Logger 최적화
└── 2-7 음악 폴링 주기 조절
    → 빌드 & 테스트 → 배터리 측정

Phase 3 (선택적 구조 개선)
├── 필요에 따라 선별 적용
└── 배터리 목표 달성 후 중단 가능
```

---

## 발견된 버그

1. **MusicModeController 시간 기준 혼용**
   - `System.currentTimeMillis()`와 `SystemClock.uptimeMillis()`를 혼용
   - 시스템 시간 변경(NTP, 시간대) 시 타이밍 오류 가능
   - `SystemClock.elapsedRealtime()` 또는 `uptimeMillis()`로 통일 권장

---

## 상세 분석 보고서 참조

| 보고서 | 파일 |
|--------|------|
| 렌더링/UI/전력 | `docs/battery-analysis-rendering.md` |
| 엔진/컨트롤러 | `docs/battery-analysis-engine.md` |
| 입력/센서/서비스 | `docs/battery-analysis-input-service.md` |
| 베스트 프랙티스 | `docs/battery-analysis-best-practices.md` |

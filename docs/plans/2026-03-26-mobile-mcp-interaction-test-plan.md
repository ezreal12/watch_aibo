# Watch Aibo - Mobile MCP 인터랙션 테스트 플랜

> 작성일: 2026-03-26
> 디바이스: TicWatch Pro 5 Enduro (192.168.0.94:5555)
> 테스트 도구: Mobile MCP (mcp__mobile-mcp__)

---

## 테스트 전제조건

```
1. 워치가 ADB 연결된 상태 (adb connect IP:5555)
2. keepalive 스크립트 실행 중 (pgrep -f watch_adb_keepalive)
3. Watch Aibo 앱이 설치 및 실행 중
4. 앱이 포그라운드 화면에 로봇 눈이 표시된 상태
```

## 증거 수집 규칙

```
🔴 필수: 모든 테스트 케이스마다 최소 1개 이상의 스크린샷을 증거로 저장
- 저장 경로: docs/test-evidence/
- 파일명 규칙: test{번호}_{설명}_{시간}.png
  예: test02_tap_surprised_before.png, test02_tap_surprised_after.png
- 로그도 함께 수집: adb logcat -d -t 30 | grep WatchAibo
- 테스트 결과를 스크린샷 + 로그로 검증한 후에만 PASS/FAIL 판정
```

---

## 테스트 시나리오 목록

### Test 1: 기본 렌더링 검증
**목표**: 앱이 정상적으로 로봇 눈을 렌더링하는지 확인
**MCP 도구**: `mobile_take_screenshot`
**절차**:
1. 앱 실행 상태에서 스크린샷 촬영
2. 두 눈이 분리되어 보이는지 확인
3. 글로우 효과가 적용되었는지 확인
4. 동공과 하이라이트가 보이는지 확인
**예상 결과**: 파스텔 스카이블루 네온 글로우 두 눈, 적절한 간격, 진한 동공

### Test 2: 단일 탭 → 놀람 반응
**목표**: 화면 탭 시 눈이 놀람(SURPRISED) 표정으로 변하는지 확인
**MCP 도구**: `mobile_click_on_screen_at_coordinates` + `mobile_take_screenshot`
**절차**:
1. 화면 중앙 (233, 233) 탭
2. 즉시 (0.5초 이내) 스크린샷 촬영
3. 눈이 커지고 색상이 소프트 레몬 옐로우로 변했는지 확인
4. 2초 후 스크린샷 → HAPPY(파스텔 그린)으로 전환 확인
5. 5초 후 스크린샷 → NEUTRAL(스카이블루)로 복귀 확인
**예상 결과**: SURPRISED(노란) → HAPPY(녹색) → NEUTRAL(스카이블루) 전환

### Test 3: 더블탭 → 하트 눈
**목표**: 더블탭 시 LOVE 감정 + HEART_EYES 이펙트 확인
**MCP 도구**: `mobile_double_tap_on_screen` + `mobile_take_screenshot`
**절차**:
1. 화면 중앙 더블탭
2. 즉시 스크린샷 촬영
3. 하트 모양 눈 + 베이비 핑크 글로우 확인
4. 4초 후 → 일반 눈으로 복귀 확인
**예상 결과**: 하트 모양 눈이 핑크색 글로우로 표시

### Test 4: 롱프레스 → 졸림
**목표**: 롱프레스 시 SLEEPY 감정으로 전환 확인
**MCP 도구**: `mobile_long_press_on_screen_at_coordinates` + `mobile_take_screenshot`
**절차**:
1. 화면 중앙 (233, 233) 롱프레스
2. 1초 후 스크린샷
3. 눈이 반쯤 감기고 피치 오렌지 글로우 확인
**예상 결과**: 눈 높이 감소, 따뜻한 주황색 글로우

### Test 5: 스와이프 패스스루
**목표**: 스와이프 제스처가 시스템에 전달되는지 확인 (런처 기본 동작)
**MCP 도구**: `mobile_swipe_on_screen` + `mobile_take_screenshot`
**절차**:
1. 위→아래 스와이프 (빠른 설정 패널 열기)
2. 스크린샷으로 빠른 설정 패널이 열렸는지 확인
3. 아래→위 스와이프로 복귀
4. 좌→우 스와이프 (타일 전환)
5. 스크린샷으로 타일 화면 또는 앱 변경 확인
**예상 결과**: 시스템 스와이프 제스처가 정상 동작

### Test 6: 탭 위치에 따른 시선 이동
**목표**: 화면 터치 위치에 따라 눈동자가 해당 방향을 바라보는지 확인
**MCP 도구**: `mobile_click_on_screen_at_coordinates` + `mobile_take_screenshot`
**절차**:
1. 화면 왼쪽 상단 (100, 100) 탭 → 스크린샷 (동공이 왼쪽 위 이동)
2. 화면 오른쪽 하단 (366, 366) 탭 → 스크린샷 (동공이 오른쪽 아래 이동)
3. 화면 중앙 (233, 233) 탭 → 스크린샷 (동공이 중앙 복귀)
**예상 결과**: 동공 위치가 탭 방향으로 이동

### Test 7: 연속 빠른 탭 → 어지러움
**목표**: 빠른 연속 탭(3회+) 시 DIZZY + DIZZY_SPIN 이펙트 확인
**MCP 도구**: `mobile_click_on_screen_at_coordinates` x 4 (빠르게) + `mobile_take_screenshot`
**절차**:
1. 화면 중앙을 0.1초 간격으로 4회 빠르게 탭
2. 즉시 스크린샷
3. 눈이 회전하고 라벤더색 글로우 확인
**예상 결과**: DIZZY_SPIN 회전 이펙트 + 파스텔 라벤더 글로우

### Test 8: 자동 깜빡임 관찰
**목표**: 3~8초 간격으로 자동 깜빡임이 발생하는지 확인
**MCP 도구**: `mobile_start_screen_recording` + `mobile_stop_screen_recording`
**절차**:
1. 화면 녹화 시작
2. 15초간 대기 (터치 없이)
3. 녹화 종료
4. 녹화 영상에서 최소 1회 이상 깜빡임 확인
**예상 결과**: 15초 내 최소 2회 자동 깜빡임

### Test 9: 앱 실행/종료 안정성
**목표**: 앱 실행/종료가 안정적인지 확인
**MCP 도구**: `mobile_terminate_app` + `mobile_launch_app` + `mobile_take_screenshot`
**절차**:
1. 앱 종료 (terminate_app)
2. 2초 대기
3. 앱 재실행 (launch_app)
4. 스크린샷으로 정상 렌더링 확인
5. 3회 반복
**예상 결과**: 매번 정상적으로 로봇 눈 표시

### Test 10: 크라운 회전 (수동 확인)
**목표**: 크라운 회전 시 눈 크기가 변하는지 확인
**MCP 도구**: 해당 없음 (Mobile MCP에 크라운 입력 없음)
**대안**: 사용자가 직접 크라운을 돌리고 스크린샷으로 확인
**절차**:
1. 사용자가 크라운을 시계 방향으로 회전
2. `mobile_take_screenshot`으로 눈 크기 증가 확인
3. 반시계 방향 회전
4. 스크린샷으로 눈 크기 감소 확인
**예상 결과**: 눈 크기가 크라운 방향에 따라 변화

---

## Mobile MCP 도구 매핑 요약

| 기능 | Mobile MCP 도구 | 테스트 가능 |
|------|----------------|-----------|
| 스크린샷 | `mobile_take_screenshot` | ✅ |
| 단일 탭 | `mobile_click_on_screen_at_coordinates` | ✅ |
| 더블탭 | `mobile_double_tap_on_screen` | ✅ |
| 롱프레스 | `mobile_long_press_on_screen_at_coordinates` | ✅ |
| 스와이프 | `mobile_swipe_on_screen` | ✅ |
| 화면 녹화 | `mobile_start/stop_screen_recording` | ✅ |
| 앱 실행/종료 | `mobile_launch_app` / `mobile_terminate_app` | ✅ |
| 크라운 회전 | N/A | ❌ (수동 필요) |
| 쓰다듬기 | `mobile_swipe_on_screen` (짧은 거리 반복) | ⚠️ 시도 가능 |
| 가속도계/기울기 | N/A | ❌ (실제 기울여야 함) |
| 걸음 감지 | N/A | ❌ (실제 걸어야 함) |

## 테스트 불가 항목 (수동 확인 필요)

| 기능 | 이유 |
|------|------|
| 크라운 회전 → 눈 크기 | MCP에 로터리 입력 없음 |
| 손목 기울기 → 시선 | 실제 가속도계 필요 |
| 걸음 감지 → 바운스 | 실제 걸음 필요 |
| 손목 올림 → 반가움 | 실제 손목 동작 필요 |
| 밤시간 졸림 | 시간대 변경 필요 (adb shell date로 가능) |
| 오래 안봄 → 삐짐 | 10분 이상 대기 필요 |
| 배터리 낮음 → 죽은 눈 | 배터리 레벨 시뮬레이션 어려움 |

## 필수 규칙: 모든 업무는 Claude Code Skills 기반 개발 필수
**사용자가 한국인임을 고려하여 모든 답변은 한국어로 작성합니다.**

### 규칙 우선순위
**CLAUDE.md > .claude/rules/ > Skills. 충돌 시 상위 규칙이 우선합니다.**

---

### 1. 모든 업무 시작 전 스킬 탐색 필수

```
올바른 방식:
  1. 업무 분석 (무엇을 해야 하는가?)
  2. 서브 에이전트로 나누어서 동시 작업이 가능한가?
  3. 스킬 탐색 (관련된 Claude Code 스킬이 있는가?)
  4. 스킬 사용 (스킬이 있으면 반드시 사용)
  5. 업무 실행

규칙: "No skill search, no task start"
      스킬 탐색 없이는 업무 시작 금지
      동시 작업 가능한 작업은 스킬을 이용하여 서브 에이전트 운용
```

### 2. 핵심 3가지 스킬 필수 사용

| 스킬 | 강제성 | 사용 시점 |
|------|-------|---------|
| **dispatching-parallel-agents** | 필수 | 병렬 가능한 모든 작업 (단계/모듈 분리 가능한 경우) |
| **subagent-driven-development** | 필수 | 순차적으로 작업해야 하는 경우 |
| **using-superpowers** | 필수 | 모든 업무 시작 전 + 업무 단계 변화 시 (스킬 탐색) |

**선택 기준**:
- **독립적 문제 + 공유 상태 없음** → `dispatching-parallel-agents` (병렬)
- **단계별 순차 + 코드 리뷰 필요** → `subagent-driven-development` (순차)

### 3. 서브 에이전트도 동일하게 스킬 탐색 필수

```
서브 에이전트 생성 시 반드시 포함할 지시사항:

"이 작업을 시작하기 전에:
 1. using-superpowers 스킬로 관련된 Claude Code 스킬 확인
 2. 찾은 스킬 전부 사용
 3. 스킬 사용 결과를 명확히 보고
 4. 그 후에 실제 작업 수행

디버깅/검증 시 필수 원칙:
 - 모든 오류는 '고객에게 실제로 제공할 수 있는 상태인가?'로 판단
 - '예상된 오류'라는 이유로 오류를 무시하거나 정상으로 간주 금지
 - 고객이 바로 사용할 수 없는 상태라면 반드시 수정 필요

웹 검색이 필요한 경우:
 1. Memory MCP search_nodes()로 메모리 먼저 확인
 2. 메모리에 없을 때만 mcp__tavily__ 도구로 검색 (WebSearch/WebFetch 절대 금지)
 3. 검색 완료 즉시 Memory MCP create_entities()로 메모리에 백업"
```

**예시**: dispatching-parallel-agents로 3개 버그 수정 시
```
Task 1 (버그 1 수정):
  → "이 버그 수정 전에 using-superpowers로 스킬 찾기"
  → 적절한 스킬 적용 (systematic-debugging 등)
  → 스킬 사용 결과 보고 후 버그 수정

Task 2 (버그 2 수정):
  → 동일하게 스킬 탐색 → 적용 → 보고 → 수정

Task 3 (버그 3 수정):
  → 동일하게 스킬 탐색 → 적용 → 보고 → 수정
```

---

### 스킬 탐색 체크리스트 (모든 업무마다 필수)

- [ ] **Step 1**: 업무 유형 파악 (새 기능? 버그? 리팩토링? 등)
- [ ] **Step 2**: `using-superpowers` 개념으로 관련 스킬 탐색
- [ ] **Step 3**: 찾은 모든 스킬 나열
- [ ] **Step 4**: 각 스킬 사용 순서 결정
- [ ] **Step 5**: **병렬 가능한 작업 분석** (이 단계가 가장 중요!)
  - 업무를 세부 단계/모듈로 분리할 수 있는가?
  - 각 단계/모듈이 독립적으로 수행 가능한가?
  - 병렬 수행 가능한 부분이 있는가?
  - → 있으면 `dispatching-parallel-agents` + 각 에이전트에서 Step 1-8 반복
- [ ] **Step 6**: 스킬 사용 시작 (사용 공지 필수)
- [ ] **Step 7**: 스킬 적용 결과 명확히 보고
- [ ] **Step 8**: 실제 업무 수행

---

### 업무 단계 변화 시 필수 검토 (최우선 규칙)

**모든 업무 단계가 바뀌거나 새로운 업무를 지시받을 때마다 다음 2가지를 반드시 검토:**

#### 검토 1: 현재 단계에 적합한 스킬이 있는가?

```
업무 단계 변화 시:
  1. 현재 단계 분석
  2. using-superpowers로 적합한 스킬 탐색 필수
  3. 스킬이 있으면 반드시 사용
  4. 없으면 코드 수행
```

#### 검토 2: 현재 단계를 병렬로 수행할 수 있는 방법이 있는가?

```
업무 단계 변화 시:
  1. 현재 단계를 세부 작업으로 분리할 수 있는가?
  2. 각 작업이 독립적인가?
  3. 병렬 수행이 가능한가?
  → 2개의 독립적 부분도 병렬 가능!
```

**구체적 예시**:
```
무거운 업무: "배너 기능 개발"

올바른 처리:
  1. 업무 분석 → 3개 독립 단계 발견
     - 단계 A: DB 스키마 설계
     - 단계 B: API 구현
     - 단계 C: UI 개발

  2. using-superpowers로 각 단계의 스킬 탐색

  3. 병렬 가능성 검토 → A, B 병렬 가능 (C는 B 완료 후)

  4. dispatching-parallel-agents 사용:
     - 에이전트 1: 단계 A 수행
     - 에이전트 2: 단계 B 수행
     [A, B 동시 실행]

  5. A, B 완료 후 에이전트 3: 단계 C 수행

  6. 통합 테스트 (verification-before-completion)
```

---

### 시나리오별 스킬 사용 가이드

**새 기능 개발 (백엔드)**:
```
using-superpowers → brainstorming → writing-plans
→ test-driven-development → verification-before-completion
```

**새 기능 개발 (프론트엔드)**:
```
using-superpowers → brainstorming → writing-plans
→ devtools-mcp-testing (필수!) → verification-before-completion
```

**버그 수정 (독립적)**:
```
dispatching-parallel-agents (각 버그마다 에이전트)
→ systematic-debugging → verification-before-completion
```

**버그 수정 (의존성 있는)**:
```
subagent-driven-development (단계별 순차)
→ systematic-debugging → verification-before-completion
```

**리팩토링**:
```
using-superpowers → refactoring-workflow
→ test-driven-development → verification-before-completion
```

---

### 스킬 맵 (빠른 참조)

| 상황 | 스킬 |
|------|------|
| 버그 수정 | systematic-debugging, root-cause-tracing |
| 새 기능 설계 | brainstorming → writing-plans |
| TDD | test-driven-development |
| 리팩토링 | refactoring-workflow |
| 프론트엔드 테스트 | devtools-mcp-testing |
| API 설계 | api-design |
| 검증 (사전) | confidence-check |
| 검증 (사후) | verification-before-completion |
| 컨텍스트 관리 | strategic-compact |
| 새 프로젝트 분석 | codebase-onboarding |
| 아키텍처 결정 | architecture-decision-records |

> 이 맵은 빠른 참조용. using-superpowers가 동적 탐색으로 더 정확한 스킬을 찾을 수 있음.

---

## 전체 프로젝트 공통 규칙

### 소스코드 관리
- 각 소스코드 파일은 최대 **600줄** 유지
- 파일 길어지면 별도 파일로 분리
- 재사용 가능한 코드는 모듈화

### 디버깅/검증 최상위 원칙: "고객 제공 수준의 완성도"

**"예상된 오류"라는 이유로 오류를 무시하거나 정상으로 간주하는 것을 금지합니다.**

```
올바른 예시:
  1. 오류가 발생했다.
  2. 원인이 무엇인가?
  3. 고객이 바로 이용할 수 있으려면 이 오류는 없어야 한다.
  4. 반드시 수정한다.
```

**핵심 질문**: "이 상태 그대로 고객에게 제공할 수 있는가?"
- **"아니오"** → 오류 수정 필수
- **"예"** → 통과

### 작업 완료 조건
- 프론트엔드/UI 수정 후 반드시 Chrome DevTools MCP로 검증 완료 필수
- 백엔드: curl 또는 테스트 프레임워크로 검증
- 모든 검증은 증거 기반 (테스트 결과, 스크린샷 등)

### 데이터 진실성
- 실제 데이터만 사용 (Virtual, Mock, Fake 금지)
- 모든 결과 보고/에러 추적은 로그 기반

### 개발 프로세스
- 순차적 단계별 개발
- 가장 중요한 작업부터 시작
- 테스트 완료 후 사용자 승인 대기
- TDD 원칙: 테스트 먼저 작성 → 구현 → 리팩토링 (Red-Green-Refactor)

### 로깅 및 에러 처리
- 상세한 로그 작성
- 하드코딩된 예외 처리 금지
- 에러 메시지 정상 출력이 표준

### 웹 검색 규칙 (Tavily MCP 전용)

**핵심 원칙: "Memory first, Tavily second, Always backup"**

```
1. Memory MCP search_nodes()로 관련 엔티티 먼저 검색
2. 있으면 open_nodes()로 상세 읽기 → 웹 검색 불필요
3. 없으면 mcp__tavily__tavily_search()로 웹 검색
4. 결과를 Memory MCP create_entities()로 즉시 저장
   - 엔티티명 규칙: 소문자-하이픈-연결 (예: "fastapi-websocket-guide")

사용 가능: mcp__tavily__tavily_search, tavily_extract, tavily_crawl
사용 금지: Claude 기본 WebSearch, WebFetch
```

**이 규칙은 메인 에이전트와 서브 에이전트 모두 예외 없이 강제 적용됩니다.**
```
---

## 🔴🔴🔴 TicWatch Pro 5 Enduro ADB 연결 가이드 (최우선 참조)

### 디바이스 정보
- **모델**: TicWatch Pro 5 Enduro (코드명: dace)
- **OS**: Wear OS 4 (Android 13, API 33)
- **ADB 디바이스 ID**: `192.168.0.94` (Wi-Fi 환경에 따라 변동)
- **ADB 연결 방식**: 무선 디버깅(Wireless Debugging) **전용** (USB 데이터 포트 없음)

### 🔴🔴 Wi-Fi / Bluetooth 동시 사용 불가 — 디버깅 핵심 제약

**ADB(Wi-Fi) 연결 중에는 Bluetooth를 꺼야 하고, Bluetooth 테스트 중에는 ADB 연결이 불가능합니다.**
따라서 BT 관련 기능(음악 재생 감지, 폰 연동 등)을 테스트할 때는:
1. Wi-Fi를 끄고 Bluetooth를 켜서 테스트
2. 테스트 완료 후 Bluetooth를 끄고 Wi-Fi/ADB를 복구
3. **파일 로그(`adb pull`)를 회수하여 분석** (logcat은 이 시점에 유실됨)

```
adb pull /data/data/com.watchaibo/files/watchaibo_log.txt ./
adb pull /data/data/com.watchaibo/files/watchaibo_log_prev.txt ./
```

**이 제약을 무시하고 "logcat이 비어있다"며 로그 분석을 건너뛰는 것은 금지됩니다.**

### ⚠️ 핵심 제약사항 (반드시 숙지)

1. **Wear OS 4에서는 "무선 디버깅(Wireless debugging)"만 존재**
   - 구형 "Debug over Wi-Fi" (5555 고정 포트) 옵션은 **Wear OS 4에서 제거됨**
   - "무선 디버깅"은 매번 랜덤 포트를 사용하며, 페어링이 필요

2. **무선 디버깅 자동 꺼짐 (알려진 버그)**
   - Google Issue Tracker #270105913에 보고된 알려진 버그
   - 세션 중 랜덤하게 꺼짐 (수초~수분 이내)
   - 블루투스 COMPANION_PROXY가 Wi-Fi를 끄면서 더 심함

3. **🔴🔴 Wi-Fi 끊김 근본 원인: COMPANION_PROXY (2026-03-26 확인)**
   - **블루투스가 켜져 있으면** Wear OS가 폰과 COMPANION_PROXY(BT 프록시)로 연결됨
   - 이 프록시가 INTERNET capability를 제공 → 시스템이 "Wi-Fi 불필요" 판단 → **Wi-Fi 자동 끔**
   - **워치 Quick Settings에서 BT를 꺼도 Companion 서비스가 자동으로 다시 켬!**
   - **반드시 ADB로 `svc bluetooth disable`을 실행해야 BT가 완전히 꺼짐**
   - `auto_wifi`, `wifi_sleep_policy` 등 설정을 바꿔도 **BT가 켜져 있으면 무의미**
   - **5GHz Wi-Fi 미지원** (2.4GHz만)

### 🟢 APK 설치 절차 (빠르게 수행해야 함!)

```
=== 워치 준비 (사용자) ===
Step 1: 워치를 충전기 위에 올려놓기
Step 2: 개발자 옵션 → "충전 중 화면 켜진 상태 유지(Stay awake)" 켜기
Step 3: 개발자 옵션 → 무선 디버깅 켜기
Step 4: "페어링 코드로 기기 페어링" 탭 → 6자리 코드 + 페어링 IP:포트 확인

=== ADB 연결 (Claude) - 즉시 실행! ===
Step 5: adb pair <페어링IP>:<페어링포트> <6자리코드>
Step 6: adb connect <연결IP>:<연결포트>    ← 무선 디버깅 메인 화면의 포트
Step 7: adb -s <DEVICE> tcpip 5555         ← 🔴 핵심! 고정 포트 전환
Step 8: adb connect <IP>:5555              ← 고정 포트로 재연결

=== 🔴 Wi-Fi 안정화 (tcpip 전환 직후 반드시 실행!) ===
Step 9:  adb -s <IP>:5555 shell svc bluetooth disable
Step 10: adb -s <IP>:5555 shell settings put global bluetooth_on 0
Step 11: adb -s <IP>:5555 shell svc wifi enable
Step 12: adb -s <IP>:5555 shell settings put global auto_wifi 0
Step 13: adb -s <IP>:5555 shell settings put global wifi_power_save 0
Step 14: adb -s <IP>:5555 shell settings put global wifi_sleep_policy 2
  ※ Step 9-10이 가장 중요! BT를 끄지 않으면 COMPANION_PROXY가 Wi-Fi를 끔

=== APK 설치 ===
Step 15: adb -s <IP>:5555 push app.apk /data/local/tmp/
Step 16: adb -s <IP>:5555 shell pm install -r /data/local/tmp/app.apk
```

### 🔴 `adb tcpip 5555` 가 핵심인 이유

무선 디버깅으로 연결 → `adb tcpip 5555` 실행 → ADB 데몬이 5555 포트로 리스닝 시작.
**이후 무선 디버깅 토글이 꺼져도 ADB 연결이 유지됨.**
워치가 재부팅되지 않는 한 5555 포트가 유지되므로 안정적으로 작업 가능.

**⚠️ 단, tcpip 5555는 ADB 데몬 포트만 열 뿐 Wi-Fi 자체를 유지하지 않음.**
Wi-Fi가 꺼지면 TCP 연결도 끊기므로, 반드시 아래 조건을 충족해야 함:
- 충전기 위에 올려놓기
- **🔴 ADB로 `svc bluetooth disable` 실행 (Quick Settings에서 끄는 것만으로는 불충분!)**
- ADB로 Wi-Fi 절전 설정 전부 비활성화 (위 Step 9-14 참조)
- "충전 중 화면 켜진 상태 유지(Stay awake)" ON

### 🟢🟢🟢 keepalive 스크립트 (필수 실행!)

**tcpip 5555 전환 후 반드시 keepalive 스크립트를 백그라운드로 실행한다.**
이 스크립트는 5초마다 연결 상태를 체크하고 끊기면 자동 재연결한다.

```bash
# 실행 방법 (tcpip 5555 전환 완료 후):
nohup /home/siusiu/watch_aibo/scripts/watch_adb_keepalive.sh > /tmp/watch_keepalive.log 2>&1 &

# 스크립트 위치: scripts/watch_adb_keepalive.sh
# 로그 확인: tail -f /tmp/watch_keepalive.log
# 중지: kill $(pgrep -f watch_adb_keepalive)
```

**Claude가 ADB 작업을 시작할 때 keepalive가 실행 중인지 먼저 확인하고, 미실행이면 즉시 시작할 것.**

### 📋 연결 끊김 시 복구

```
1. keepalive 스크립트가 자동 재연결 시도 (5초 간격)
2. 자동 복구 실패 시 → 워치 화면 터치하여 깨우기
3. 그래도 실패 → 워치에서 무선 디버깅 다시 켜기 → 페어링 → tcpip 5555 → keepalive 재시작
4. IP가 바뀌었으면 → 워치 Wi-Fi 설정에서 IP 확인 → keepalive 스크립트 IP 수정
```

### 📋 Mobile MCP 활용

```
디바이스 연결 후 Mobile MCP로 가능한 작업:
- mobile_install_app: APK 설치 (단, Wi-Fi 전송 타임아웃 주의 → ADB 직접 설치 권장)
- mobile_take_screenshot: 로봇 눈 렌더링 결과 스크린샷 검증
- mobile_click_on_screen: 탭 인터랙션 테스트
- mobile_double_tap_on_screen: 더블탭 → 하트 눈 테스트
- mobile_long_press_on_screen: 롱프레스 → 졸림 테스트
- mobile_swipe_on_screen: 스와이프 패스스루 검증
- mobile_launch_app / mobile_terminate_app: 앱 실행/종료
- mobile_start_screen_recording: 애니메이션 영상 녹화
```
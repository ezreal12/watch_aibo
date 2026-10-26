## 안드로이드 / Wear OS 변경 검증 규칙

> 2026-10-26 사고(폰 연결 오판 → 분노 표정 고정, 런처 미기동)에서 도출.
> 적용 범위: watch_aibo, qwen-sandbox-agent 및 기기(폰/워치)에서 동작을 검증하는 모든 변경.

### Rule 1 — 플랫폼 API 동작은 추측하지 않고 1차 문서로 먼저 확인한다
- API의 반환 의미가 "판정 근거"가 되는 순간, 코드 작성 전에 공식 문서를 인용해 확인한다.
- 실패 사례
  - `Node.isNearby` = **직접 Bluetooth 로 연결된 노드** (Wearable API, 런타임 권한 불필요)
  - `BluetoothManager.getConnectionState(device, GATT)` = **BLE GATT 전용** →
    Wear 폰↔워치의 Classic BT 링크는 항상 `STATE_DISCONNECTED`
- 결과: 문서 확인 없이 넣은 프로브 하나가 "BT 연결됨 = 미연결" 오판을 만들어 표정이 분노에 고정됐다.
- 근거: `developers.google.com/.../wearable/Node`, AOSP `FindMyPhone` 샘플의 `if (node.isNearby())`

### Rule 2 — 수정 전에 **RED 되는 피드백 루프**를 먼저 만든다
- "실제 상태(ground truth)"와 "앱 판정"을 비교하는 스크립트를 만든다.
  - 예: `scripts/verify-phone-link.ps1` → `dumpsys bluetooth_manager` ↔ `logcat poll: connected=`
- **루프가 실제로 FAIL(exit 1) 하는 것을 보여준 뒤에만** 코드를 수정한다.
- 루프는 ① 결정적 ② 수 초 내 ③ 사람 개입 없이 실행 가능해야 한다.

### Rule 3 — 상태 변화는 **양방향**으로 검증한다
- A→B(끊김) 뿐 아니라 **B→A(복구)** 까지 확인한다.
- 이번 사고: BT 끊김(ANGRY)만 확인하고 복구(HAPPY)를 검증하지 않아 회귀(GATT 오판)를 놓쳤다.
- 체크리스트: `ON→OFF`, `OFF→ON`, 각 전환 후 ① 앱 판정 ② UI 상태(감정/오버레이) 로그.

### Rule 4 — uninstall / reinstall 은 부작용을 동반한다 (사전 확인 필수)
- 서명이 다르면 `install -r` 불가 → **uninstall 필요** → 아래가 사라진다.
  | 소실 항목 | 복구 방법 |
  |---|---|
  | 커스텀 런처 HOME 역할 | `adb shell cmd role add-role-holder android.app.role.HOME com.watchaibo` |
  | 런타임 권한 | `adb shell pm grant <pkg> <permission>` |
  | 앱 데이터 | 사전 `adb exec-out run-as <pkg> tar -cf - files > backup.tar` → 복원 |
- 서명 변경이 필요하면 **공용 keystore 를 먼저 적용**한다. 같은 서명이면 `install -r` 로 역할·데이터가 보존된다.

### Rule 5 — 런처(HOME) 앱은 부팅 시 권한 다이얼로그를 띄우지 않는다
- `MainActivity.onCreate` 에서 `requestPermissions` 금지 → 다이얼로그가 홈 화면을 덮는다.
- 사용자가 **명시적으로 진입한 화면**(예: 알림 목록)에서 1회만 요청한다.

### Rule 6 — 판정 규칙은 순수 함수로 분리하고 단위 테스트로 고정한다
- 예: `PhoneLinkDecision.isPhoneConnected(nodeCount, anyNodeNearby)` + 테스트 5개
- 플랫폼 콜백에 직접 의존하는 판정 로직은 테스트가 불가능해 **같은 회귀가 반복**된다.

### Rule 7 — 기기 검증 없이 "수정됨"이라고 말하지 않는다
- 근거는 다음 중 최소 1개: 실기기 로그, 스크린샷, `dumpsys`, 검증 스크립트의 PASS/FAIL.
- 이번 세션 통과 증거: `poll: nodes=1, nearby=1, connected=true` / `감정 전환 완료: HAPPY`

# Wear OS Wi-Fi 끊김 근본 원인 및 해결방법 (TicWatch Pro 5 Enduro)

## 근본 원인: COMPANION_PROXY (블루투스 → 폰 프록시)

**블루투스가 켜져 있으면**, Wear OS는 폰과 **COMPANION_PROXY**로 연결된다.
이 프록시가 INTERNET capability를 제공하므로, 시스템은 **"Wi-Fi가 불필요"**라고 판단하고 끈다.

### 증거 (dumpsys connectivity):
```
NetworkAgentInfo{COMPANION_PROXY CONNECTED Transports: BLUETOOTH 
Capabilities: NOT_METERED&INTERNET&NOT_RESTRICTED&TRUSTED&VALIDATED}
```

- `com.mobvoi.wear.refsysui` (Mobvoi System UI)가 INTERNET을 BLUETOOTH로 요청
- 시스템이 BT 프록시로 만족시키므로 Wi-Fi를 끔
- `auto_wifi=0`, `wifi_sleep_policy=2` 등 설정을 바꿔도 **BT가 켜져 있으면 무의미**

### 사용자가 "블루투스를 껐다"고 해도 꺼지지 않는 이유:
- 워치 Quick Settings에서 BT를 끄면 잠시 후 Companion 서비스가 자동으로 다시 켤 수 있음
- 또는 무선 디버깅 활성화 과정에서 BT가 자동 재활성화될 수 있음

## 해결 방법 (ADB로 강제 적용)

### 필수 (연결 직후 즉시 실행):
```bash
# 1. 블루투스 강제 비활성화 (가장 중요!)
adb shell svc bluetooth disable
adb shell settings put global bluetooth_on 0

# 2. Wi-Fi 강제 활성화
adb shell svc wifi enable

# 3. Wi-Fi 절전 전부 비활성화
adb shell settings put global auto_wifi 0
adb shell settings put global wifi_power_save 0
adb shell settings put global wifi_sleep_policy 2
adb shell settings put global wifi_scan_always_enabled 1
adb shell settings put global wifi_wakeup_enabled 1

# 4. 고정 포트 전환
adb tcpip 5555
adb connect <IP>:5555
```

### 검증:
```bash
# COMPANION_PROXY가 사라졌는지 확인
adb shell dumpsys connectivity | grep COMPANION_PROXY
# WIFI CONNECTED가 주 네트워크인지 확인
adb shell dumpsys connectivity | grep 'WIFI CONNECTED'
```

## Wi-Fi 관련 설정값 정리

| 설정 | 값 | 의미 |
|------|---|------|
| auto_wifi | 0 | 자동 Wi-Fi 전환 비활성 |
| wifi_power_save | 0 | Wi-Fi 절전 비활성 |
| wifi_sleep_policy | 2 | 화면 꺼져도 Wi-Fi 유지 |
| wifi_scan_always_enabled | 1 | 항상 스캔 |
| wifi_wakeup_enabled | 1 | 자동 재연결 |
| bluetooth_on | 0 | BT 끔 (핵심!) |

## CLAUDE.md 가이드 업데이트 필요 사항
기존 가이드에서 "블루투스 끄기"만 언급했으나, 실제로는:
- Quick Settings에서 끄는 것만으로는 불충분
- **ADB로 `svc bluetooth disable` + `settings put global bluetooth_on 0` 필수**
- 연결 직후 바로 실행해야 함 (무선 디버깅 페어링 → 연결 → tcpip 5555 → BT 끄기)

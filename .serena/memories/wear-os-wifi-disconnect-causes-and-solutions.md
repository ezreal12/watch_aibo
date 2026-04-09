# Wear OS Wi-Fi 끊김 원인 및 해결방법 (TicWatch Pro 5 Enduro)

> **2026-04-09 업데이트**: WiFi + BT 동시 사용 가능 확인. COMPANION_PROXY가 WiFi를 꺼버린다는
> 이전 기록은 Wear OS 4 (Android 13)에서 재현되지 않음. 아래 내용은 참고용으로 보존.

## Wi-Fi 끊김 가능 원인 (Wear OS 4에서의 일반적 원인)

1. **화면 잠금/절전 모드**: 화면이 꺼지면 Wi-Fi가 절전에 들어갈 수 있음
2. **Wi-Fi 자동 전환 설정**: `auto_wifi` 설정이 활성화되어 있으면 불안정할 수 있음
3. **무선 디버깅 토글 자동 꺼짐**: Google Issue Tracker #270105913 알려진 버그

## ~~COMPANION_PROXY 관련 (이전 기록 — 2026-04-09 재현 불가)~~

이전에 "BT COMPANION_PROXY가 WiFi를 끈다"고 기록했으나, 2026-04-09 실측에서
BT Connected + WiFi Connected 동시 작동이 확인됨. COMPANION_PROXY가 WiFi를 강제로
끄는 동작은 Wear OS 4에서 재현되지 않음.

## 해결 방법 (Wi-Fi 안정성 향상)

### 권장 (연결 안정성 향상용):
```bash
# 1. Wi-Fi 강제 활성화
adb shell svc wifi enable

# 2. Wi-Fi 절전 비활성화
adb shell settings put global auto_wifi 0
adb shell settings put global wifi_power_save 0
adb shell settings put global wifi_sleep_policy 2
adb shell settings put global wifi_scan_always_enabled 1
adb shell settings put global wifi_wakeup_enabled 1

# 3. 고정 포트 전환 (무선 디버깅 토글과 무관하게 ADB 유지)
adb tcpip 5555
adb connect <IP>:5555
```

### 물리적 조건:
- 충전기 위에 올려놓기
- "충전 중 화면 켜진 상태 유지(Stay awake)" ON

### ~~BT 강제 비활성화~~ → 불필요 (2026-04-09 확인)
BT를 끌 필요 없음. WiFi + BT 동시 사용 가능.

## Wi-Fi 관련 설정값 정리

| 설정 | 값 | 의미 |
|------|---|------|
| auto_wifi | 0 | 자동 Wi-Fi 전환 비활성 |
| wifi_power_save | 0 | Wi-Fi 절전 비활성 |
| wifi_sleep_policy | 2 | 화면 꺼져도 Wi-Fi 유지 |
| wifi_scan_always_enabled | 1 | 항상 스캔 |
| wifi_wakeup_enabled | 1 | 자동 재연결 |

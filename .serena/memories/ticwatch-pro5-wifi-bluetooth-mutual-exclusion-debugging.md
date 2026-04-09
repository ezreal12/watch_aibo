# TicWatch Pro 5: Wi-Fi + BT 동시 사용 가능 (2026-04-09 실측 확인)

## ~~제약 사항~~ → 수정됨 (2026-04-09)

**이전 기록 (잘못됨)**: "ADB(Wi-Fi)와 Bluetooth는 동시 사용 불가능"
**실측 결과 (정정)**: Wear OS 4 (Android 13) 기반 TicWatch Pro 5 Enduro에서 **WiFi + BT 동시 사용 가능**

### 실측 증거 (2026-04-09)
- `dumpsys wifi`: WifiState=1, SSID "Frameout_SKT_2G", IP 192.168.0.94 — **Connected**
- `dumpsys bluetooth_manager`: state=ON, "희수의 S25 Ultra" — **Connected**
- `settings get global bluetooth_on`: **1**
- `adb -s 192.168.0.94:5555 shell echo "alive"`: **응답 정상**
- BT + WiFi + ADB 무선 디버깅 **모두 동시 작동**

### "BT ON → WiFi OFF"는 구형 Wear OS 동작
- **Wear OS 1.x/2.x**: WiFi가 BT 프록시로 동작하여, BT 연결 시 WiFi 자동 꺼짐
- **Wear OS 3+ (Android 11+)**: 독립적인 WiFi 스택. WiFi + BT 동시 사용 가능

## 파일 로깅은 여전히 유용
- `WatchAiboLogger`가 logcat + 파일 듀얼 출력
- 파일 위치: `/data/data/com.watchaibo/files/watchaibo_log.txt`
- 이전 파일: `/data/data/com.watchaibo/files/watchaibo_log_prev.txt`
- logcat RAM 버퍼 유실 대비 파일 로그가 유용
- ADB 연결이 끊겼다가 복구된 후 `adb pull`로 회수

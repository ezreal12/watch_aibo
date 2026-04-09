# TicWatch Pro 5 Enduro ADB 영구 연결 유지 방법

## adb tcpip 5555 이후에도 끊어지는 이유
1. 화면 잠금/절전 모드 진입 시 Wi-Fi 끊김
2. tcpip 5555는 ADB 데몬 포트만 열어둘 뿐, Wi-Fi 자체를 유지하지 않음
3. Wi-Fi가 끊기면 TCP 연결도 끊김 → adb offline

> **2026-04-09 정정**: "Wear OS가 BT 우선 정책으로 Wi-Fi를 꺼버린다"는 이전 기록은
> Wear OS 4에서 재현되지 않음. WiFi + BT 동시 사용 가능 확인됨.

## 영구 유지를 위한 필수 설정 (워치에서)
1. 개발자 옵션 → "충전 중 화면 켜진 상태 유지(Stay awake)" ON
2. Wi-Fi 절전 설정 비활성화 (auto_wifi=0, wifi_power_save=0, wifi_sleep_policy=2)
3. 충전기 위에 올려놓기 (Wi-Fi 항상 켜짐 보장)

> ~~블루투스 OFF~~ → 불필요. WiFi + BT 동시 사용 가능 (2026-04-09 실측 확인)

## PC에서 자동 재연결 스크립트
```bash
#!/bin/bash
WATCH_IP="192.168.0.94"
while true; do
  state=$(adb -s $WATCH_IP:5555 get-state 2>/dev/null)
  if [ "$state" != "device" ]; then
    adb connect $WATCH_IP:5555 >/dev/null 2>&1
  fi
  sleep 5
done
```

## 가장 실용적인 개발 워크플로우
1. 충전기 위 + Stay awake ON (BT 상태 무관)
2. 무선 디버깅 → 페어링 → adb tcpip 5555
3. PC에서 자동 재연결 스크립트 백그라운드 실행
4. 끊겨도 스크립트가 자동 복구
5. BT 기능(폰 연동, Wearable Data Layer 등) 테스트와 ADB 디버깅 동시 수행 가능

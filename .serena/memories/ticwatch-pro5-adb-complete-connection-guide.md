# TicWatch Pro 5 Enduro ADB 연결 완전 가이드 (keepalive 포함)

## 디바이스: TicWatch Pro 5 Enduro (dace), Wear OS 4, Android 13
## IP: 192.168.0.94 (변동 가능)

## 연결 절차
1. 충전기 위 + Stay awake ON (BT를 끌 필요 없음 — WiFi + BT 동시 사용 가능)
2. 무선 디버깅 → 페어링 코드로 기기 페어링 탭
3. adb pair IP:페어링포트 코드
4. adb connect IP:연결포트
5. adb -s DEVICE tcpip 5555
6. adb connect IP:5555
7. keepalive 스크립트 실행: nohup scripts/watch_adb_keepalive.sh > /tmp/watch_keepalive.log 2>&1 &

## 핵심 사항
- tcpip 5555는 ADB 데몬 포트만 열어둘 뿐 Wi-Fi를 유지하지 않음
- Wi-Fi 유지 조건: 충전기 위 + Stay awake ON + Wi-Fi 절전 비활성화
- **WiFi + BT 동시 사용 가능** (2026-04-09 실측 확인) — BT를 끌 필요 없음
- keepalive 스크립트(scripts/watch_adb_keepalive.sh)가 5초마다 체크+자동 재연결
- Claude가 ADB 작업 시작 시 keepalive 실행 여부를 먼저 확인할 것

## APK 설치
- adb install로 스트리밍 설치 (5555 고정 포트에서는 안정적)
- 실패 시: adb push → adb shell pm install -r 방식

## 디폴트 런처 설정
- adb shell cmd package set-home-activity com.watchaibo/.MainActivity

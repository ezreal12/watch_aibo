# TicWatch Pro 5: Wi-Fi/BT 동시 사용 불가 — 디버깅 핵심 제약

## 제약 사항
- ADB는 Wi-Fi 무선 디버깅으로만 가능 (USB 데이터 포트 없음)
- BT COMPANION_PROXY가 Wi-Fi를 자동으로 끔 → ADB 연결 불가
- 따라서 **ADB(Wi-Fi)와 Bluetooth는 동시 사용 불가능**

## 영향
- BT 기능 테스트(음악 재생 감지, 폰 연동) 중 logcat 수집 불가
- logcat RAM 순환 버퍼 → Wi-Fi 복구 시점에 이미 유실

## 해결: 파일 로깅
- `WatchAiboLogger`가 logcat + 파일 듀얼 출력
- 파일 위치: `/data/data/com.watchaibo/files/watchaibo_log.txt`
- 이전 파일: `/data/data/com.watchaibo/files/watchaibo_log_prev.txt`
- 사이즈 로테이션: 1MB × 2파일 = 총 2MB
- ADB 재연결 후 `adb pull`로 회수

## 디버깅 규칙
1. BT 기능 디버깅 시 logcat이 비면 → **반드시 파일 로그 pull**
2. "로그가 없다"는 이유로 디버깅 포기 금지
3. 파일 로그 pull 명령:
   ```
   adb pull /data/data/com.watchaibo/files/watchaibo_log.txt ./
   adb pull /data/data/com.watchaibo/files/watchaibo_log_prev.txt ./
   ```

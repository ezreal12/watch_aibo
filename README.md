# Watch Aibo

Last updated: 2026-12-20

Wear OS용 로봇 눈 커스텀 런처/워치페이스 앱. 홈 화면과 워치페이스에 네온 글로우 스타일 로봇 눈을 표시하고, 터치·센서·음악 재생·폰 메시지에 반응한다.

## 주요 기능

- **로봇 눈 커스텀 런처**: `MainActivity`가 `HOME`/`DEFAULT` intent-filter로 등록되어 홈 화면에 로봇 눈을 표시한다. Jetpack Compose for Wear OS와 Canvas 기반 렌더러(`renderer/EyeRenderer.kt`)를 사용한다.
- **감정과 표정**: `model/Emotion.kt`에 `NEUTRAL`, `HAPPY`, `ANGRY`, `SAD`, `SURPRISED`, `SLEEPY`, `CURIOUS`, `LOVE`, `DIZZY`, `DEAD`, `STAR`, `GROOVE` 감정이 정의되어 있고, 감정별 글로우 색상과 전환 시간을 가진다. 자동 깜빡임(`BlinkController`), 시선 이동(`GazeController`), 대기 행동(`IdleLifeController`)이 포함된다.
- **터치·센서 입력**: 탭·더블탭·드래그(눈 영역 드래그는 쓰다듬기, 그 외는 시선 추적)를 처리한다(`input/TouchHandler.kt`). 가속도계·자이로스코프·심박수·착용(off-body) 센서와 크라운 입력을 사용한다(`input/SensorHandler.kt`, `RobotEyeScreen.kt`).
- **음악 모드**: `MusicNotificationListener`가 미디어 재생 상태를 감지하면 `MusicModeController`와 `MusicVisualizerRenderer`가 Perlin Noise 기반 리듬 시뮬레이션으로 방사형 네온 바와 눈의 펄스/스윙을 표시한다. 오디오 데이터를 직접 읽지 않고 워치 단독으로 동작한다.
- **알림·메시지**: Wearable Data Layer 경로 `/qwen-agent/emotion`, `/qwen-agent/notification`, `/qwen-agent/sensor`, `/qwen-agent/status`로 폰과 메시지를 주고받는다(`phone/WatchProtocol.kt`). 수신 알림은 메시지 목록/상세 화면과 안읽음 배지로 표시된다(`ui/MessageListScreen.kt`, `ui/MessageDetailScreen.kt`, `NotificationRepository`).
- **워치페이스**: `RobotEyeWatchFaceService`가 Wear OS Watch Face API(`androidx.wear.watchface`) 기반으로 잠금화면/AOD/재부팅 후에도 로봇 눈을 표시한다. `BootCompletedReceiver`가 부팅 완료 이벤트를 처리한다.
- **상시 유지**: `FLAG_KEEP_SCREEN_ON`과 포그라운드 `KeepAliveService`(OngoingActivity 포함)로 프로세스를 유지하고, `power/FrameRateController.kt`와 `PowerProfile.kt`로 상태별 프레임 레이트/절전 프로필을 적용한다.
- **로깅**: `WatchAiboLogger`가 logcat과 파일에 동시 기록한다. 파일은 `/data/data/com.watchaibo/files/watchaibo_log.txt`이며 1MB 도달 시 `watchaibo_log_prev.txt`로 로테이션된다.

## 요구사항

- Android Gradle Plugin `8.7.3`, Kotlin `2.0.21`, Gradle `8.9`(wrapper), JDK `17`
- `compileSdk = 35`, `minSdk = 30`, `targetSdk = 34` (`app/build.gradle.kts`)
- Wear OS 기기 및 ADB. 개발 문서와 운영 규칙은 TicWatch Pro 5 Enduro(Wear OS 4, Android 13) 환경을 기준으로 작성되어 있다(`CLAUDE.md`).
- 이 저장소에는 워치 앱 모듈(`:app`)만 포함되어 있다.

## 빌드 및 실행

빌드:

```bash
./gradlew :app:assembleDebug
```

ADB 무선 디버깅 연결 후 APK 설치 (`<IP>:5555`는 연결된 워치 주소):

```bash
adb -s <IP>:5555 push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/
adb -s <IP>:5555 shell pm install -r /data/local/tmp/app-debug.apk
```

음악 모드용 알림 리스너 권한 부여 (Wear OS 4에는 설정 UI 메뉴가 없어 ADB로 허용):

```bash
adb shell cmd notification allow_listener com.watchaibo/.service.MusicNotificationListener
```

로그 파일 회수:

```bash
adb pull /data/data/com.watchaibo/files/watchaibo_log.txt ./
adb pull /data/data/com.watchaibo/files/watchaibo_log_prev.txt ./
```

폰 연결 상태 판정 검증 스크립트:

```powershell
powershell -File scripts/verify-phone-link.ps1 [-Device 192.168.0.94:37247]
```

- 위 ADB 설치/로그/무선 디버깅 절차와 `scripts/verify-phone-link.ps1` 사용법은 `CLAUDE.md`, `docs/plans/` 문서와 스크립트 주석에 기록된 내용이다.
- `scripts/watch_adb_keepalive.sh`는 `192.168.0.94:5555`를 5초 간격으로 재연결 확인하는 스크립트다. IP/포트는 스크립트 상단 상수이므로 환경에 맞게 확인한 뒤 사용한다.

### 서명 관련

`local.properties`에 `shared.keystore`, `shared.storePassword`, `shared.keyAlias`, `shared.keyPassword`가 설정되어 있으면 `shared` 서명 설정으로 debug/release를 서명한다. 설정이 없거나 파일이 없으면 기본 debug 키로 서명되며, 폰 앱과 서명이 일치하지 않으면 Wear Data Layer 메시지 전달이 실패할 수 있다는 경고가 빌드 시 출력된다(`app/build.gradle.kts`).

## 저장소 구조

```text
app/
  build.gradle.kts               # 앱 모듈 설정 (namespace/applicationId com.watchaibo)
  src/main/AndroidManifest.xml   # 런처, 워치페이스, 메시지 수신, 부팅 리시버 등록
  src/main/java/com/watchaibo/
    MainActivity.kt              # HOME 런처 Activity
    WatchAiboApplication.kt      # 앱 초기화 및 파일 로깅 초기화
    behavior/                    # 상태 적응형 행동 제어
    engine/                      # 감정, 깜빡임, 시선, 표현 합성, 음악 모드, 리듬 시뮬레이션
    input/                       # 터치/센서/크라운 입력 처리
    model/                       # Emotion, EyeState, EyeExpression 모델
    notification/                # 알림 메시지 저장소 및 모델
    phone/                       # Wearable Data Layer 연결/프로토콜/센서 전송
    power/                       # 프레임 레이트 및 전원 프로필
    renderer/                    # 로봇 눈/앰비언트/뮤직 비주얼라이저 렌더러
    service/                     # KeepAliveService, MusicNotificationListener
    ui/                          # 로봇 눈 화면, 메시지 목록/상세, 내비게이션
    util/                        # WatchAiboLogger
    watchface/                   # 워치페이스 서비스, Canvas 렌더러, 부팅 리시버
  src/test/java/com/watchaibo/   # PhoneLinkDecision 회귀 테스트
docs/
  plans/                         # 설계/구현/리디자인 계획 문서
  research/                      # Wear OS, 하드웨어, 음악 모드, 렌더링 리서치
  battery-analysis-*.md          # 배터리 분석 문서
scripts/
  watch_adb_keepalive.sh         # ADB 연결 유지 스크립트
  verify-phone-link.ps1          # BT 연결 상태와 앱 판정 비교 스크립트
gradle/, gradlew                 # Gradle 8.9 wrapper
build.gradle.kts                 # 플러그인 버전 선언
settings.gradle.kts              # rootProject.name = "WatchAibo", include(":app")
CLAUDE.md                        # 개발 규칙 및 TicWatch ADB 연결 가이드
```

## 주의사항

- 홈 화면을 대체하는 커스텀 런처(`android.intent.category.HOME`)이므로 설치 후 기본 홈 앱으로 동작한다.
- 오디오 시각화는 실제 오디오 입력/마이크가 아니라 Perlin Noise와 가짜 BPM 기반 시뮬레이션이다(`docs/plans/2026-03-27-music-mode-design.md`).
- Wear OS 4 워치는 무선 디버깅만 제공되며, 연결 유지를 위해 `adb tcpip 5555` 전환과 `scripts/watch_adb_keepalive.sh` 실행을 권장한다(`CLAUDE.md`). TicWatch Pro 5 Enduro는 2.4GHz Wi-Fi만 지원한다고 기록되어 있다.
- `docs/`의 문서는 설계/계획 및 분석 기록이며, 일부 내용은 현재 구현과 다를 수 있다.

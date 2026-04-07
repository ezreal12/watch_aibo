# Wear OS 4 미디어 컨트롤 오버레이 방지 전략

## 문제
폰에서 음악 재생 시 워치의 Media Controls 앱(`com.google.android.wearable.media.sessions`)이 자동으로 포그라운드에 올라와 커스텀 런처를 덮음.

## 핵심 정보
- **미디어 컨트롤 패키지명**: `com.google.android.wearable.media.sessions`
- **개발사**: Google LLC
- **Auto-launch 설정**: Settings > General > Auto-launch media controls
- Wear OS는 미디어 앱에 대해 자동으로 Ongoing Activity 생성

## 추천 전략 (3단계)

### Phase 1: 즉시 (ADB)
```bash
adb shell pm disable-user --user 0 com.google.android.wearable.media.sessions
```
- 100% 효과, 재부팅 후에도 유지
- 단점: 워치에서 음악 제어 불가

### Phase 2: 자체 미디어 컨트롤 구현
1. NotificationListenerService 구현 (ADB로 권한 부여)
2. MediaSessionManager로 원격 미디어 세션 감지
3. 로봇 눈 화면 내에 미니 미디어 컨트롤 UI 통합

### Phase 3: Ongoing Activity 등록 (선택)
- 앱 생존성 향상 목적

## 상세 문서
`/home/siusiu/watch_aibo/docs/research/2026-03-27-prevent-media-app-overlay.md`

## 참고: Auto-launch 설정 자동 재활성화 버그
Reddit에서 보고된 버그: "automatically launch media controls" 토글이 자동으로 다시 켜지는 현상 있음.
→ pm disable이 더 신뢰성 있는 해결책.

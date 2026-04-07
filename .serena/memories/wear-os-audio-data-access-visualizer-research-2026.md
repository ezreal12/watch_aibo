# Wear OS 오디오 데이터 접근 방법 리서치 결과 요약

## 날짜: 2026-03-27
## 대상: TicWatch Pro 5 Enduro (Wear OS 4, Android 13 API 33)

## 핵심 결론

### 직접 접근 불가능한 방법들
1. **MediaSession/MediaController**: 워치에서 폰의 MediaSession에 직접 접근 불가. `getActiveSessions()`는 로컬 디바이스만.
2. **NotificationListenerService**: Wear OS 4에 권한 부여 UI 없음. `ActivityNotFoundException` 발생.
3. **AVRCP/A2DP**: 시스템 레벨 기능으로 서드파티 접근 불가. FFT 데이터는 BT 프로토콜로 전달 안됨.
4. **AudioManager**: 워치 로컬 볼륨만 반환. 폰 볼륨 접근 불가.
5. **Visualizer (워치 로컬)**: 워치 자체 오디오만 캡처. 폰 오디오 불가.

### 가능한 방법
1. **Companion App (폰) Visualizer + Data Layer API**: 폰에서 `Visualizer(0)` 캡처 → MessageClient/ChannelClient로 전송. RECORD_AUDIO 권한 필요. 지연 100~300ms.
2. **Perlin Noise 시뮬레이션 (워치 단독)**: 재생 상태만 감지하고 Perlin noise로 자연스러운 비주얼라이저 생성. Companion App 불필요.

### 추천 구현 순서
- Phase 1: Perlin noise 시뮬레이션 (워치 단독, 즉시 구현)
- Phase 2: Companion App FFT 전송 (선택적 향상)
- Phase 3: 하이브리드 (실데이터 우선, 폴백으로 시뮬레이션)

### 데이터 최적화
- FFT 1024바이트 → 8밴드 에너지 32바이트로 축약하여 전송
- MessageClient로 20fps 전송 가능

### 주요 권한
- 폰 Companion: RECORD_AUDIO, MODIFY_AUDIO_SETTINGS
- 워치: 특별한 권한 불필요 (시뮬레이션 모드)

## 상세 문서 위치
`/home/siusiu/watch_aibo/docs/research/2026-03-27-wear-os-audio-data-access.md`

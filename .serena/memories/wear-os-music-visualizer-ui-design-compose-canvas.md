# Wear OS 음악 비주얼라이저 UI 디자인 리서치 (2026-03-27)

## 핵심 결론: "Neon Pulse" 디자인
- 3-레이어 구조: 배경 글로우 맥동 + 방사형 네온 바 + 눈 반응
- 원형 화면 가장자리(73~100% 영역)에 32개 방사형 바 배치
- 눈 영역(0~60%)은 비주얼라이저 침범 금지

## 오디오 데이터 수집
1. Android Visualizer API (`android.media.audiofx.Visualizer`)
   - `RECORD_AUDIO` + `MODIFY_AUDIO_SETTINGS` 권한 필요
   - `audioSessionId = 0`으로 글로벌 오디오 캡처
   - FFT 데이터 → 주파수 밴드별 magnitude 변환
   - `captureSize` 최대 1024, 캡처 레이트 `getMaxCaptureRate()/2`
2. Wear OS 제한: NotificationListenerService로 음악 재생 감지 가능
   - `adb shell cmd notification allow_listener <component>` 필요
3. 폴백: SimulatedVisualizer (권한 없이 시뮬레이션)

## Canvas 구현 기법
- 방사형 바: `drawLine` + 삼각함수 룩업 테이블 캐싱
- 네온 글로우: `BlurMaskFilter` + `nativeCanvas` (기존 EyeRenderer 패턴)
- 반투명 오버레이: alpha 0.25~0.40 권장 (눈 가림 방지)
- BlendMode.Screen: 밝은 부분만 합성하는 효과

## 눈 음악 반응
- 글로우 강도 연동: beatIntensity * 0.3f 추가
- 눈 크기 비트 변화: 최대 8% 확대 (eyeWidth/eyeHeight * beatScale)
- 좌우 흔들림: sin(phase) * amplitude (GazeCompositor 레이어)
- 바운스: 강한 비트에 -8f 바운스 (기존 걸음 바운스 활용)
- 음표 파티클: 강한 비트 시 1~2개 생성 → 위로 떠올라 사라짐

## 성능 최적화
- 비주얼라이저 30fps (눈 60fps와 독립)
- Paint/Path 객체 `remember`로 캐싱
- 삼각함수 룩업 테이블 (32~48개 고정각도)
- BlurMaskFilter 2~3프레임마다 업데이트
- 배터리 레벨별 단계: FULL(32바+글로우+파티클) → REDUCED(16바) → MINIMAL(글로우만)
- AMOLED: 켜진 픽셀 15% 이내, Ambient 모드에서 비활성화

## 참고 라이브러리/예제
- compose-audiowaveform: github.com/lincollincol/compose-audiowaveform
- CircleMusicWaveform: github.com/yozyyyqls/CircleMusicWaveform
- Compose Sound Visualizer: glureau.com/2021/09/03/Compose-Sound-Visualizer/
- Neon Glow 예제: SmartToolFactory/Jetpack-Compose-Tutorials

## 상세 문서
- `/home/siusiu/watch_aibo/docs/research/2026-03-27-music-visualizer-ui-design.md`

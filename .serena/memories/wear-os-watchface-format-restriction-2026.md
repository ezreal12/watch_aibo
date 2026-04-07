# Wear OS Watch Face Format (WFF) 강제 적용 - 2026년 1월 14일부터

## 핵심 사실
- **2026년 1월 14일부터 모든 Wear OS 디바이스에서 WFF(Watch Face Format)만 허용**
- Wear OS 4, 5, 6 모두 해당 (전체 Wear OS 디바이스)
- Jetpack WatchFaceService (CanvasRenderer2 등)는 "레거시 워치페이스"로 분류됨
- Play Store뿐 아니라 사이드로딩도 제한됨

## WFF 제약사항
- `hasCode="false"` 필수 — 코드 실행 불가
- 순수 선언형 XML만 가능
- Canvas 렌더링, 센서 접근, 동적 애니메이션 로직 불가
- 이미지/폰트 기반 정적 워치페이스만 가능

## 실험 결과 (2026-04-02, TicWatch Pro 5 Enduro, Wear OS 4)
- Jetpack WatchFaceService를 사이드로딩하면 워치페이스 갤러리에 표시됨
- 선택 시 WallpaperManagerService가 바인딩 시도하지만 실패/차단됨
- Java FATAL EXCEPTION은 발생하지 않음 (시스템 레벨에서 조용히 거부)

## 대안
1. WFF로 정적 워치페이스 (제한적)
2. Wear OS 6 + Watch Face Push API (Wear OS 6 전용)
3. 런처 앱 강화 (OngoingActivity + Foreground Service)

## 출처
- https://developer.android.com/jetpack/androidx/releases/wear-watchface
- https://developer.android.com/training/wearables/wff
- https://android-developers.googleblog.com/2025/06/upcoming-changes-to-wear-os-watch-faces.html

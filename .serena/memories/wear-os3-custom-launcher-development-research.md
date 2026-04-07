# Wear OS 3 커스텀 런처 개발 리서치 요약

## 타겟 디바이스: TicWatch Pro 5
- OS: Wear OS 3 (3.5 업데이트 가능)
- 칩셋: Snapdragon W5+ Gen 1
- RAM: 2GB / ROM: 32GB
- 디스플레이: 1.43" 466x466 AMOLED + FSTN 이중 디스플레이
- 배터리: 628mAh

## 커스텀 런처 구현 방법
- AndroidManifest.xml에 HOME + DEFAULT 카테고리 선언
- launchMode="singleTask", clearTaskOnLaunch="true", stateNotNeeded="true"
- PackageManager.queryIntentActivities()로 설치된 앱 목록 가져오기
- ADB: `cmd package set-home-activity` 으로 기본 런처 변경

## 제약사항
- 워치페이스 대체 불가 (별도 시스템)
- 타일 시스템 제어 불가
- 상단/하단 스와이프 시스템 제스처 커스터마이즈 불가
- 홈 버튼 누르면 앱 목록만 열림 (워치페이스 복귀 X) - LauncherN 개발자 확인
- Galaxy Watch에서 앱 목록이 홈 화면 일부라 상단 버튼으로만 커스텀 런처 열림

## 개발 환경
- compileSdk: 34, targetSdk: 34, minSdk: 30
- Compose for Wear OS + Material3 권장
- 주요 라이브러리: compose-material3:1.5.0, compose-foundation:1.5.0, compose-navigation:1.5.0
- SwipeDismissableNavHost, TransformingLazyColumn, HorizontalPager 사용

## Google Play 정책
- 검은색 배경 필수
- 시간 표시 필수 (화면 상단)
- targetSdk 34 필수 (2025.08.31부터)
- AOD 15% 이하 픽셀만 점등

## 오픈소스 참고 프로젝트
- Flattery (github.com/agronick/Flattery) - Apple Watch 스타일, Kotlin
- LauncherN - Play Store 출시, 다양한 레이아웃
- Bubble Cloud - 1M+ 다운로드, 워치페이스+런처 통합
- Google 공식 샘플: github.com/android/wear-os-samples

## 상세 문서 위치
/home/siusiu/watch_aibo/docs/research/01_wear_os3_custom_launcher.md

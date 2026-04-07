# Wear OS 배터리 최적화 베스트 프랙티스 종합 (2026-03-30)

## 핵심 수치/데이터

### OLED 색상별 전력 비율
- R:G:B = 1:1:3.5 (빨강 기준, 파랑이 3.5배)
- 검정 = 0 전력, 흰색 = R+G+B = 약 5.5x
- APL 5%(다크 메뉴) -> OLED 180mW vs LCD 650mW = 72% 절감
- AOD 2nit + 순수 검정 배경 = 약 5mW

### 워치페이스 실측 전력
- Google 기본: Ambient 9.8mW, Interactive 32.1mW
- 최적화 안된 3rd-party: Ambient 16.3mW, Interactive 48.7mW
- 효율적 커스텀: Ambient 7.1mW, Interactive 26.4mW

### OPR(On-Pixel Ratio) 제한
- Ambient: 15% 이하 필수 (Google Play 거부 기준)
- 권장: 5% 이하 (Google 개발자 가이드)

### FPS 권장
- Interactive: 최대 30fps (Google 공식)
- Ambient: 분당 1회 (onUpdateAmbient)
- WFF: 최대 15fps 제한

### Compose 최적화 효과
- rememberInfiniteTransition: CPU 28.7% 감소, 메모리 36.4% 감소
- AnimatedVisibility: 에너지 41.3% 절감 (커스텀 대비)
- Modifier.graphicsLayer: draw phase만 실행 → 리컴포지션 방지

### 센서 배터리 영향
- GPS: 매우 높음 → 사용 금지
- 심박수: 중간 → 5초 간격 권장
- 가속도계: 낮음~중간
- Off-Body: 매우 낮음 (하드웨어 기반)
- TYPE_ROTATION_VECTOR: 가속도+자이로 대비 CPU 33% 절감

### TicWatch Pro 5 Enduro
- 628mAh, Smart Mode 90시간, Essential Mode 45일
- FSTN 디스플레이: 서드파티 API 없음
- Snapdragon W5+ Gen 1: 코프로세서로 AOD 처리

## 출처
- developer.android.com/training/wearables/apps/power
- developer.android.com/training/wearables/watch-faces/performance
- Samsung OPR 블로그 (2024/05)
- MobiCom 2016 논문
- ComposeOClock (github.com/Splitties/ComposeOClock)

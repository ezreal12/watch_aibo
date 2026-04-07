# TicWatch Pro 5 하드웨어 스펙 및 개발 가이드

## 기본 하드웨어 스펙
- **프로세서**: Snapdragon W5+ Gen 1 (4nm SoC + 22nm 코프로세서)
  - CPU: 4x Cortex-A53 1.7GHz
  - GPU: A702 1GHz
  - ML: ARM Ethos-U55
- **RAM**: 2GB LPDDR4
- **ROM**: 32GB
- **배터리**: 628mAh (typical)
- **디스플레이**: 1.43인치 466x466 326ppi AMOLED + Ultra-low-power (FSTN) 듀얼 디스플레이
- **보호 유리**: Corning Gorilla Anti-fingerprint Cover Glass
- **크기**: 50.1(H) x 48.0(L) x 12.2(D) mm
- **무게**: 44.3g
- **연결**: Bluetooth 5.2, Wi-Fi 2.4GHz
- **GNSS**: GPS+Beidou+Glonass+Galileo+QZSS
- **NFC**: Google Pay (13.56MHz)
- **방수**: 5ATM, MIL-STD-810H

## 센서
- 가속도계 (Accelerometer)
- 자이로 센서 (Gyro Sensor)
- HD PPG 심박수 센서 (Heart Rate Sensor)
- SpO2 센서 (혈중 산소)
- 피부 온도 센서 (Skin Temperature Sensor)
- 저지연 오프바디 센서 (Low Latency Off-Body Sensor)
- 기압계 (Barometer)
- 나침반 (Compass)

## 듀얼 디스플레이 시스템
- **AMOLED**: 메인 디스플레이, 풀컬러, 466x466, 326ppi
- **ULP (FSTN)**: 초저전력 보조 디스플레이, 세그먼트 스타일
  - AMOLED 위에 물리적으로 위치 (투명해짐)
  - 18가지 백라이트 컬러 선택 가능
  - 심박수, 혈중산소, 칼로리, 나침반, 걸음수 등 표시
  - Essential Mode에서는 ULP만 동작
  - 개발자가 ULP를 직접 제어하는 공개 API 없음 (Mobvoi 자체 앱만)

## OS 버전
- 출시 시: Wear OS 3
- 업데이트: Wear OS 4 (2024년 9월부터 배포)
- Android 기반: Android 13 (API level 33)
- 호환 폰: Android 8.0 이상

## Mobvoi 개발자 리소스
- TicDesign: GitHub 오픈소스 UI 라이브러리 (github.com/mobvoi/ticdesign)
- 주로 Wear OS 표준 API 사용
- ULP 디스플레이 제어는 서드파티 개발자에게 공개되지 않음

## 개발 고려사항
- 원형 화면: BoxInsetLayout 또는 Compose for Wear OS 사용
- 번인 방지: AmbientLifecycleObserver 사용, burnInProtectionRequired 확인
- AOD: AMOLED AOD + ULP AOD 모두 지원
- 배터리: Essential Mode 활용, 센서 사용 최소화

출처: mobvoi.com, gsmarena.com, 9to5google.com, developer.android.com, pocketnow.com, cnet.com

# 오픈소스 로봇 눈 애니메이션 프로젝트 리서치 결과

## 주요 프로젝트 목록

### 1. FluxGarage RoboEyes (628+ stars)
- GitHub: https://github.com/FluxGarage/RoboEyes
- Arduino/ESP32 OLED 디스플레이용 로봇 눈 라이브러리
- Adafruit GFX 기반, 부드러운 전환 애니메이션
- 기능: 커스터마이즈 가능한 눈 형태, 감정 표현(happy, tired, angry, default), 자동 깜빡임, idle 모드
- fillRoundRect 기반 렌더링

### 2. playfultechnology/esp32-eyes
- GitHub: https://github.com/playfultechnology/esp32-eyes
- Anki Cozmo 영감 받은 표현력 있는 눈 애니메이션
- 감정 시스템: Anger, Happy 등 0~1 사이 강도
- 구조: Eye, EyeBlink, EyeTransformation, EyeTransition, Face, FaceBehavior, FaceExpression
- RandomLook, LookAt(x,y), SetEmotion API

### 3. Adafruit Uncanny Eyes
- GitHub: https://github.com/adafruit/Uncanny_Eyes
- Teensy 3.x, Adafruit M0/M4 보드용
- 사실적인 눈 렌더링 (TFT/OLED)
- 비트맵 기반 이미지(홍채, 공막, 동공) 합성
- Python으로 그래픽 헤더 생성 도구 포함

### 4. intellar/oled_eye_display
- GitHub: https://github.com/intellar/oled_eye_display
- Arduino Nano 기반, USB 명령 수신
- 3가지 감정(Normal, Sleep, Smile), 다중 시선 방향
- U8G2/Adafruit 라이브러리 지원

### 5. intellar/Dual_Display_ESP32 (5 stars)
- GitHub: https://github.com/intellar/Dual_Display_ESP32
- ESP32-S3 + 240x240 원형 TFT (GC9A01) 2개
- VL53L5CX ToF 센서로 시선 추적
- TFT_eSPI 라이브러리 사용
- 사실적인 눈 애니메이션 + 상태 기반 루프

### 6. ggldnl/Procedural-Expression-Library
- GitHub: https://github.com/ggldnl/Procedural-Expression-Library
- Vector/Cozmo 영감, 프로시저럴 방식
- 8점 폴리곤으로 눈 표현 정의 (좌표 [0,1] 범위)
- 보간(interpolation)으로 표현 전환 및 깜빡임
- 스크린 크기에 비례 스케일링

### 7. digital-dream-labs/vector-animations-build
- GitHub: https://github.com/digital-dream-labs/vector-animations-build
- 공식 Vector 로봇 애니메이션 에셋 + 도구
- modifyEyes.py 스크립트로 눈 변형
- 매개변수: EyeScaleX, EyeScaleY, EyeCenterX, EyeCenterY

### 8. orji123/Irisoled
- GitHub: https://github.com/orji123/Irisoled
- SSD1306/SH1106용 로봇 눈 표현 라이브러리
- 비트맵 기반 + 비차단(non-blocking) 애니메이션
- IrisoledAnimation: millis() 기반, delay() 미사용

### 9. SukunDev/ESP32-Pet-Robot
- GitHub: https://github.com/SukunDev/ESP32-Pet-Robot
- ESP32 인터랙티브 펫 로봇
- FluxGarage_RoboEyes.h 사용
- 터치, 소리, MPU6050 센서 반응
- 자동 수면 모드, 다양한 감정 표현

### 10. karthick965938/robot-face-animations
- GitHub Topics에서 발견
- ESP32/Arduino용 모던 애니메이션 얼굴 시스템
- 선형 보간(Lerp)으로 부드러운 전환

## 애니메이션 기법

### 깜빡임(Blinking)
- 인간: 4~10초 간격으로 자연스러운 깜빡임
- 구현: 눈 높이를 점진적으로 0에 가깝게 줄인 후 다시 복원
- 랜덤 타이밍: random(3000, 8000) ms 간격
- Disney Research: 300fps 비디오 분석 기반 깜빡임 프로파일

### 시선 이동(Eye Movement)
- Saccade: 빠른 점프 이동 (한 지점에서 다른 지점으로)
- Smooth Pursuit: 느린 추적 이동
- 구현: lerp(현재위치, 목표위치, speed) 매 프레임 호출

### 감정 표현
- 폴리곤 보간: 현재 표현의 폴리곤 → 목표 표현 폴리곤으로 점 보간
- 매개변수 기반: 눈 너비/높이, 눈썹 각도, 눈 간격 등
- 상태 머신: Idle → Emotion → Transition → Idle

### Wear OS / Android Canvas 적용
- Jetpack Compose Canvas: drawCircle, drawOval, drawArc, drawRoundRect
- Animatable API: 코루틴 기반 애니메이션
- 원형 디스플레이: clipPath로 원형 영역 클리핑
- 성능: 60fps 달성 가능, graphicsLayer로 최적화

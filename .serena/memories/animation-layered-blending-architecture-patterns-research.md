# 애니메이션 레이어드 블렌딩 아키텍처 패턴 리서치

## 조사 일자: 2026-03-27

## 1. 게임 엔진의 애니메이션 블렌딩 패턴

### Unreal Engine Layered Animation System
- **Layered blend per bone**: 특정 본(bone)부터 시작하여 애니메이션 레이어를 합성
- **Additive blending**: 기본 포즈에 "차이값"을 더하는 방식 (weighted bias / alpha)
- **Animation Montage + Slot**: 특정 슬롯에 할당된 애니메이션을 기존 위에 레이어링
- **Blend Tree**: 여러 입력을 가중치로 혼합하는 트리 구조
- **Priority Blend Tree**: 우선순위에 따라 레이어 효과를 적용

### MechWarrior 엔진 (GameDev.net 기사)
- **2가지 메인 시스템**: 애니메이션 재생 시스템 + 블렌더 시스템
- **계층적 블렌딩(Hierarchical Blending)**: 블렌더 노드가 블렌드 트리의 레이어를 표현
- **Multi-axis blending**: 여러 축의 값을 동시에 블렌딩하면서 IK 정확도 유지
- **Priority blend tree**: 전환 애니메이션 + 프로시저럴 애니메이션 레이어링

### Blender NLA (Non-Linear Animation)
- **Add mode**: 기본 값에 현재 레이어 값을 더함 (additive offset)
- **Subtract mode**: 기본 값에서 빼기
- **Multiply mode**: 곱하기 (0인 값은 변하지 않음, "부스트" 효과)
- **Replace mode**: 기존 값을 완전 대체

### Game AI Pro: Separation of Concerns
- AI와 애니메이션의 관심사를 분리하는 아키텍처
- "게임플레이가 더 이상 애니메이션 완료를 기다리거나 상태 전환 방법을 걱정할 필요 없음"
- 컨트롤러/행동 레벨에서 모든 전환 처리

## 2. 디지털 페이셜 애니메이션 블렌딩

### FACS (Facial Action Coding System) + Blend Shapes
- 여러 표정을 동시에 합성할 수 있는 구조
- **3단계 합성 파이프라인**:
  1. Expression Maps: 표현 맵에서 기본 neutral displacement를 빼기 (이중 효과 방지)
  2. Masks: blend shape weight로 마스크 on/off
  3. Compile: 블렌딩된 맵들을 기본 displacement와 합산

### Blend Mode 수학 (Porter-Duff 1984 기반)
- Normal: 단순 덮어쓰기
- Add: 각 채널 값을 더함 (result = base + layer)
- Multiply: 각 채널 값을 곱함 (result = base * layer)
- Screen: 밝은 쪽 선택 (result = 1 - (1-base)*(1-layer))

## 3. 로봇 표정 시스템

### SERA Ecosystem (AAAI 논문)
- CGI 애니메이션 워크플로우에서 영감
- **혼합 파이프라인**: 애니메이터 제작 애니메이션 + 프로시저럴 컨트롤러 블렌딩
- "모션의 여러 소스를 혼합": 스크립트 애니메이션 + 기능적 제스처(시선 고정) + 프로시저럴 표현(호흡, 깜빡임)
- 행동 아키텍트가 다양한 자율성 레벨 + 모션 소스 연결을 조합

### Anki Vector/Cozmo
- ~940개 애니메이션 스크립트 (Cozmo)
- 프레임 보간: 키프레임 간 부드러운 전환
- 눈 파라미터: EyeScaleX, EyeScaleY, EyeCenterX, EyeCenterY + 수십 가지 세부 파라미터
- 비선형 애니메이션: 입력 → 반응 결정 트리 → 적절한 애니메이션 트리거
- 프로시저럴 + 스크립트 혼합 방식

### Procedural Expression Library (Cozmo/Vector 영감)
- 8점 폴리곤으로 눈 표현 정의
- 좌표 [0,1] 범위로 화면 크기에 비례 스케일링
- 보간(interpolation)으로 표현 전환 및 깜빡임 자동 처리
- 시선(lookAt) 좌표로 폴리곤 평행이동

## 4. 핵심 아키텍처 패턴 요약

### Pattern A: Additive Layer Stack
```
finalValue = baseValue + layer1_offset + layer2_offset + ...
```
- 각 레이어가 독립적으로 오프셋 값 제공
- 서로 간섭 없이 합산

### Pattern B: Channel Separation
```
gazeX = idleGaze.x + tilt.x + touchDrag.x (additive)
eyeHeight = emotion.height * microExpr.heightMult (multiply)
glowColor = emotion.color (replace)
```
- 각 프로퍼티(채널)마다 독립적인 제어 소스

### Pattern C: Priority Override with Blend
```
if (touchActive) gaze = touchGaze (replace, priority=HIGH)
else gaze = idleGaze + tiltOffset (additive, priority=LOW)
```
- 우선순위 기반 대체 + 낮은 레이어에서 additive

### Pattern D: Blend Tree (가중치 기반)
```
finalGaze = weight_idle * idleGaze + weight_tilt * tiltGaze + weight_touch * touchGaze
where sum(weights) = 1.0
```
- 가중치를 동적으로 조절하여 전환

## 참고 URL
- https://dev.epicgames.com/documentation/en-us/unreal-engine/using-layered-animations-in-unreal-engine
- https://www.gamedeveloper.com/programming/animation-blending-achieving-inverse-kinematics-and-more
- http://www.gameaipro.com/GameAIPro2/GameAIPro2_Chapter12_Separation_of_Concerns_Architecture_for_AI_and_Animation.pdf
- https://cdn.aaai.org/ocs/12748/12748-56129-1-PB.pdf (SERA Ecosystem)
- https://adamspring.co.uk/2020/05/25/facs-rigging-texture-blending-digital-humans/
- https://blenderartists.org/t/nla-additive-animation-layers-add-subtract-multiply/1100149
- https://randym32.github.io/Vector-TRM.pdf (Anki Vector Technical Reference)

# Wear OS 3 커스텀 런처 앱 개발 리서치

> 작성일: 2026-03-26
> 대상 디바이스: TicWatch Pro 5 (Wear OS 3, Snapdragon W5+ Gen 1)

---

## 목차

1. [타겟 디바이스 스펙](#1-타겟-디바이스-스펙)
2. [Wear OS 3 런처의 기본 동작 구조](#2-wear-os-3-런처의-기본-동작-구조)
3. [커스텀 런처(홈 앱) 만드는 방법](#3-커스텀-런처홈-앱-만드는-방법)
4. [개발 환경 설정](#4-개발-환경-설정)
5. [Wear OS 3 런처 관련 제약사항](#5-wear-os-3-런처-관련-제약사항)
6. [기존 오픈소스 프로젝트 분석](#6-기존-오픈소스-프로젝트-분석)
7. [권장 아키텍처 및 구현 전략](#7-권장-아키텍처-및-구현-전략)
8. [참고 링크](#8-참고-링크)

---

## 1. 타겟 디바이스 스펙

### TicWatch Pro 5

| 항목 | 사양 |
|------|------|
| **OS** | Wear OS 3 (Wear OS 3.5로 업데이트 가능) |
| **칩셋** | Snapdragon W5+ Gen 1 (4nm SoC + 22nm 코프로세서) |
| **RAM** | 2GB |
| **저장공간** | 32GB |
| **디스플레이** | 1.43" AMOLED, 466x466px, 326ppi |
| **배터리** | 628mAh |
| **연결** | Bluetooth 5.2, Wi-Fi 2.4GHz, NFC |
| **센서** | 가속도계, 자이로, PPG 심박, SpO2, 피부온도, 기압계, 나침반 |
| **특수 기능** | 이중 디스플레이 (AMOLED + FSTN 초저전력 디스플레이) |
| **호환 폰** | Android 8.0 이상 |

### 핵심 개발 고려사항
- **원형 디스플레이**: 466x466px 원형 화면에 최적화된 UI 필요
- **Wear OS 3 기반**: Android 11 (API 30) 기반
- **높은 성능**: W5+ Gen 1은 현존 Wear OS 칩 중 최고 성능급
- **이중 디스플레이**: FSTN 저전력 디스플레이는 Mobvoi 독점 API로 제어

---

## 2. Wear OS 3 런처의 기본 동작 구조

### 2.1 시스템 내비게이션 구조

Wear OS 3의 내비게이션은 **워치페이스를 중심으로** 4방향 스와이프 기반으로 구성됩니다:

```
                    [알림 패널]
                    (아래→위 스와이프)
                         ↑
[타일들] ← 좌/우 스와이프 → [워치페이스] ← 좌/우 스와이프 → [타일들]
                         ↓
                    [빠른 설정]
                    (위→아래 스와이프)

[앱 서랍] ← 크라운 버튼 또는 위로 스와이프 (OEM별 다름)
```

### 2.2 주요 Surface 계층

| Surface | 설명 | 접근 방법 |
|---------|------|----------|
| **워치페이스** | 시계 표시, 컴플리케이션 포함 | 홈 화면 |
| **타일(Tiles)** | 워치페이스 좌/우 스와이프 | ProtoLayout 라이브러리로 구현 |
| **앱 서랍(App Drawer)** | 설치된 앱 목록 | 크라운 버튼 (Button 1) |
| **알림** | 하단에서 상단으로 스와이프 | 시스템 자동 브릿징 |
| **빠른 설정** | 상단에서 하단으로 스와이프 | 시스템 UI |
| **앱(Overlay)** | 전체 화면 앱 | 타일, 컴플리케이션, 앱 서랍에서 실행 |

### 2.3 타일(Tiles) 시스템

- 워치페이스에서 **좌/우 스와이프**로 접근
- **ProtoLayout 라이브러리**로 선언적 UI 구축 (Compose와 별도)
- 시스템 UI의 일부로 렌더링 (앱 컨테이너가 아님)
- `TileService`를 통해 레이아웃과 콘텐츠 제공
- 빠른 로딩과 저전력에 최적화

### 2.4 앱 서랍(App Drawer)

- **리스트 뷰** 또는 **그리드 뷰** (Wear OS 5부터 그리드 기반 런처)
- 최근 사용 앱이 상단에 표시
- 모든 설치된 앱이 알파벳 순으로 나열
- **OEM별 접근 방식이 다름**:
  - TicWatch: 크라운 버튼으로 앱 서랍 열기
  - Galaxy Watch: 워치페이스에서 위로 스와이프 (홈 화면의 일부)

### 2.5 워치페이스와 런처의 관계

- **워치페이스**: Watch Face Format(WFF) 또는 Canvas API로 구현
- **런처(홈 앱)**: 워치페이스와 앱 서랍을 포함하는 시스템 앱
- Wear OS에서는 워치페이스와 런처가 **분리된 시스템 구성요소**
- 커스텀 런처를 만들어도 **워치페이스 자체를 교체하는 것은 아님**
- 런처는 주로 **앱 서랍(앱 목록)** 부분을 커스터마이즈

---

## 3. 커스텀 런처(홈 앱) 만드는 방법

### 3.1 AndroidManifest.xml 설정

커스텀 런처의 핵심은 `AndroidManifest.xml`에서 HOME 카테고리를 선언하는 것입니다:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.example.watchlauncher">

    <!-- 설치된 앱 목록 조회 권한 (Android 11+) -->
    <queries>
        <intent>
            <action android:name="android.intent.action.MAIN" />
            <category android:name="android.intent.category.LAUNCHER" />
        </intent>
    </queries>

    <application
        android:allowBackup="true"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.WatchLauncher">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:launchMode="singleTask"
            android:clearTaskOnLaunch="true"
            android:stateNotNeeded="true"
            android:theme="@style/Theme.WatchLauncher">

            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.HOME" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

### 3.2 핵심 Intent Filter 카테고리 설명

| 카테고리 | 역할 |
|---------|------|
| `android.intent.category.HOME` | **필수** - 이 앱이 홈 화면(런처)임을 시스템에 알림 |
| `android.intent.category.DEFAULT` | **필수** - 기본 런처로 선택 가능하게 함 |
| `android.intent.category.LAUNCHER` | 앱 서랍에도 표시 (선택사항) |

### 3.3 Activity 속성 설명

| 속성 | 값 | 역할 |
|------|---|------|
| `launchMode` | `singleTask` | 런처는 항상 단일 인스턴스로 실행 |
| `clearTaskOnLaunch` | `true` | 런처로 돌아올 때 태스크 스택 정리 |
| `stateNotNeeded` | `true` | 시스템 리소스 부족 시 상태 저장 없이 종료 가능 |
| `exported` | `true` | 외부에서 실행 가능 |

### 3.4 설치된 앱 목록 가져오기 (Kotlin)

```kotlin
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: Drawable?,
    val activityName: String
)

fun getInstalledApps(packageManager: PackageManager): List<AppInfo> {
    val intent = Intent(Intent.ACTION_MAIN, null).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
    }

    val flags = PackageManager.ResolveInfoFlags.of(
        PackageManager.MATCH_ALL.toLong()
    )

    val activities: List<ResolveInfo> = packageManager.queryIntentActivities(intent, flags)

    return activities.map { resolveInfo ->
        AppInfo(
            label = resolveInfo.loadLabel(packageManager).toString(),
            packageName = resolveInfo.activityInfo.packageName,
            icon = resolveInfo.loadIcon(packageManager),
            activityName = resolveInfo.activityInfo.name
        )
    }.sortedBy { it.label.lowercase() }
}
```

### 3.5 앱 실행하기

```kotlin
fun launchApp(context: Context, packageName: String) {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName)
    if (intent != null) {
        context.startActivity(intent)
    }
}

// 또는 특정 Activity를 직접 실행
fun launchActivity(context: Context, packageName: String, activityName: String) {
    val intent = Intent().apply {
        setClassName(packageName, activityName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
```

### 3.6 기본 런처로 설정하는 방법

#### 방법 1: 시스템 설정 (사용자 수동)
앱 설치 후 홈 버튼을 누르면 시스템이 런처 선택 다이얼로그를 표시합니다.

#### 방법 2: ADB 명령어 (개발/사이드로딩)
```bash
# 기본 홈 앱 변경
adb shell cmd package set-home-activity com.example.watchlauncher/.MainActivity

# 현재 기본 런처 확인
adb shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN
```

#### 방법 3: 버튼 바인딩 (TicWatch 전용)
TicWatch Pro 5에서는 물리적 버튼에 앱을 바인딩할 수 있습니다.
설정 > 버튼 설정에서 크라운 버튼 또는 보조 버튼에 커스텀 런처를 할당합니다.

---

## 4. 개발 환경 설정

### 4.1 필요한 SDK 및 도구 버전

| 항목 | 버전 | 비고 |
|------|------|------|
| **Android Studio** | Ladybug 이상 | Wear OS 에뮬레이터 포함 |
| **compileSdk** | 34 (Android 14) | 최신 API 사용 |
| **targetSdk** | 34 | Google Play 정책 요구사항 (2025.08.31부터 필수) |
| **minSdk** | 30 (Android 11) | Wear OS 3 최소 요구사항 |
| **Kotlin** | 2.0+ | 최신 안정 버전 |
| **AGP (Android Gradle Plugin)** | 8.5+ | compileSdk 34 지원 |
| **Gradle** | 8.7+ | AGP 8.5 호환 |

### 4.2 Compose for Wear OS 의존성 (build.gradle.kts)

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.watchlauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.watchlauncher"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    // Compose BOM (Bill of Materials) - 버전 통합 관리
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)

    // 기본 Compose 의존성
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Wear OS 전용 Compose 의존성 (모바일 버전 대신 사용)
    implementation("androidx.wear.compose:compose-material3:1.5.0")
    implementation("androidx.wear.compose:compose-foundation:1.5.0")
    implementation("androidx.wear.compose:compose-ui-tooling:1.5.0")

    // Wear OS 전용 네비게이션 (모바일 navigation-compose 대신)
    implementation("androidx.wear.compose:compose-navigation:1.5.0")

    // Wear OS 기본 라이브러리
    implementation("androidx.wear:wear:1.3.0")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.0")

    // 미리보기 및 디버깅
    debugImplementation("androidx.compose.ui:ui-tooling")
}
```

### 4.3 Wear OS vs 모바일 라이브러리 비교

| Wear OS 라이브러리 | 대체 대상 (모바일) | 비고 |
|---|---|---|
| `androidx.wear.compose:compose-material3` | `androidx.compose.material3:material3` | Wear 전용 Material3 컴포넌트 |
| `androidx.wear.compose:compose-navigation` | `androidx.navigation:navigation-compose` | SwipeDismissableNavHost 포함 |
| `androidx.wear.compose:compose-foundation` | `androidx.compose.foundation:foundation` | **추가 사용** (대체가 아님) |

### 4.4 Compose for Wear OS vs 기존 View 시스템

| 기준 | Compose for Wear OS | View 시스템 |
|------|-------------------|------------|
| **권장 여부** | Google 공식 권장 | 레거시 |
| **개발 속도** | 빠름 | 느림 |
| **성능** | 최적화됨 | 양호 |
| **원형 화면 지원** | 네이티브 (`ScreenScaffold`) | 수동 처리 필요 |
| **스와이프 제스처** | `SwipeDismissableNavHost` 내장 | `SwipeDismissFrameLayout` 수동 설정 |
| **타임 텍스트** | `TimeText` 컴포넌트 | 수동 구현 |
| **커뮤니티/샘플** | 풍부함 | 감소 중 |

**결론: Compose for Wear OS 사용을 강력 권장**

### 4.5 에뮬레이터 설정

```
Android Studio > Device Manager > Create Virtual Device
> Wear OS > Wear OS Large Round (API 33 이상)
```

또는 실제 TicWatch Pro 5에서 개발 시:
```bash
# 워치에서 개발자 옵션 활성화
# 설정 > 시스템 > 정보 > 빌드 번호 7회 탭

# 무선 디버깅 활성화
# 설정 > 개발자 옵션 > 무선 디버깅

# ADB 연결
adb connect <워치_IP_주소>:<포트>

# 앱 설치
adb install app-debug.apk
```

---

## 5. Wear OS 3 런처 관련 제약사항

### 5.1 시스템 런처 교체의 현실적 한계

Wear OS에서 커스텀 런처를 만드는 것은 **가능하지만 완전한 교체에는 한계**가 있습니다:

#### 가능한 것
- HOME intent-filter를 통해 홈 앱으로 등록
- 설치된 앱 목록 표시 및 실행 (앱 서랍 대체)
- ADB를 통한 기본 홈 앱 변경
- 물리적 버튼에 바인딩 (TicWatch)

#### 제한되는 것
- **워치페이스 교체 불가**: 런처와 워치페이스는 별개 시스템
- **타일 시스템 제어 불가**: 타일은 시스템 UI가 관리
- **상단/하단 스와이프 시스템 제스처**: 빠른 설정과 알림 패널은 시스템이 통제
- **홈 버튼 동작 제한**: LauncherN 개발자 언급 - "Wear OS 시스템 제한으로 인해 홈 버튼을 누르면 앱 목록만 열리고 워치페이스로 돌아가지 않음. 워치페이스로 가려면 뒤로 제스처 필요"
- **Galaxy Watch 특수 제한**: 앱 목록이 홈 화면의 일부여서 위로 스와이프 시 기본 앱 목록이 표시됨 (상단 버튼으로만 커스텀 런처 열림)

### 5.2 Google Play 정책

| 정책 | 내용 |
|------|------|
| **타겟 API 레벨** | 2025년 8월 31일부터 새 앱/업데이트는 API 34 (Android 14) 필수 |
| **검은색 배경 필수** | 모든 Wear OS 3 앱은 검은색 배경 사용 필수 (AMOLED 최적화) |
| **시간 표시 필수** | 홈 화면과 액티비티 화면 상단에 시간 표시 필수 |
| **상태 보존** | 백그라운드로 전환 시 상태 보존 필수, 데이터 손실 금지 |
| **폰트 크기** | 필수 텍스트는 최소 12sp |
| **앱 품질 기준** | WO-P1~P8 품질 요구사항 충족 필수 |

### 5.3 성능 및 배터리 제약

#### 배터리 최적화 규칙
- **검은색 배경 사용**: AMOLED 패널에서 검은 픽셀은 전력 소모 없음
- **Always-on Display 제한**: AOD 모드에서 15% 이하 픽셀만 점등
- **Wake Lock 사용 금지**: 시스템 Doze 모드 방해 금지
- **Foreground Service 제한**: Android 12+ 백그라운드 포그라운드 서비스 시작 제한
- **메모리 예산**: AOD 모드 10MB, 인터랙티브 모드 100MB

#### 성능 최적화 팁
```kotlin
// 앱 아이콘 로딩 최적화 - 캐싱 필수
// loadLabel()과 loadIcon()은 파일 시스템 I/O를 발생시킴
class AppRepository(private val context: Context) {
    private val cachedApps = mutableListOf<AppInfo>()

    suspend fun getApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        if (cachedApps.isEmpty()) {
            cachedApps.addAll(loadAppsFromSystem())
        }
        cachedApps.toList()
    }

    private fun loadAppsFromSystem(): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return pm.queryIntentActivities(intent, 0).map { ri ->
            AppInfo(
                label = ri.loadLabel(pm).toString(),
                packageName = ri.activityInfo.packageName,
                icon = ri.loadIcon(pm),
                activityName = ri.activityInfo.name
            )
        }.sortedBy { it.label.lowercase() }
    }
}
```

### 5.4 권한(Permissions) 요구사항

커스텀 런처에 필요한 주요 권한:

```xml
<!-- 필수 아님: 설치된 앱 목록은 queries 태그로 대체 -->
<!-- <uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" /> -->

<!-- queries 태그 사용 (Android 11+ 권장) -->
<queries>
    <intent>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent>
</queries>

<!-- 선택적 권한 -->
<uses-permission android:name="android.permission.WAKE_LOCK" /> <!-- Ambient 모드 -->
<uses-permission android:name="android.permission.VIBRATE" /> <!-- 햅틱 피드백 -->
```

> **주의**: `QUERY_ALL_PACKAGES` 권한은 Google Play 정책상 사용 제한이 있음.
> 대신 `<queries>` 태그를 사용하여 특정 인텐트로 필터링하는 것을 권장합니다.

---

## 6. 기존 오픈소스 프로젝트 분석

### 6.1 Flattery

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/agronick/Flattery |
| **설명** | Apple Watch 스타일 런처 (허니콤 그리드 레이아웃) |
| **언어** | Kotlin 76.6%, Java 23.4% |
| **대상** | Galaxy Watch 4 등 Wear OS 디바이스 |
| **상태** | 활발 (최근 릴리즈: 2025-02-02, v0.0.13) |
| **Stars** | 92 |
| **설치** | 사이드로딩 전용 (Play Store 미등록) |

**참고할 점**:
- Apple Watch 스타일의 원형 허니콤 앱 그리드 구현
- 앱 재정렬(Reordering) 기능 포함
- 물리적 버튼 바인딩 방식

### 6.2 LauncherN

| 항목 | 내용 |
|------|------|
| **플랫폼** | Google Play Store (프로덕션 출시) |
| **설명** | Wear OS용 커스터마이징 가능한 런처 대체 앱 |
| **레이아웃** | Apple 스타일 (수평+수직 스크롤), Apple 2 스타일 (수직 전용), 3x/2x 그리드 |
| **기능** | 앱 이름 표시/숨김, 큰 아이콘, 부드러운 스크롤 |
| **제한사항** | 홈 버튼으로 앱 목록만 열림 (워치페이스 X), Galaxy Watch에서 기본 앱 목록 표시 문제 |

**참고할 점**:
- 다양한 레이아웃 옵션 제공
- Wear OS 시스템 제한사항을 명시적으로 안내
- 실제 프로덕션에서의 제약사항 경험

### 6.3 Bubble Cloud Wear OS Launcher

| 항목 | 내용 |
|------|------|
| **Google Play** | https://play.google.com/store/apps/details?id=dyna.logix.bookmarkbubbles |
| **설명** | 버블(원형) 클라우드 스타일의 런처/워치페이스 |
| **다운로드** | 1M+ |
| **평점** | 3.9 |
| **기능** | 앱/연락처/북마크를 원형 버블로 배치, 워치페이스 모드 + 타일 런처 모드 |
| **특징** | Wear OS 2~4 지원, 워치페이스와 런처 통합 |

**참고할 점**:
- 워치페이스와 런처를 통합한 접근 방식
- 높은 커스터마이징 수준
- Wear OS 3/4에서의 타일 엔진 호환성 해결 경험

### 6.4 ONE-WearOS ButtonLauncher

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/ONE-WearOS/OneOS_Wear_ButtonLauncher |
| **설명** | OneOS Wear 커스텀 ROM용 버튼 런처 |
| **Commits** | 61 |

### 6.5 Google 공식 샘플

| 항목 | 내용 |
|------|------|
| **GitHub** | https://github.com/android/wear-os-samples |
| **포함 샘플** | ComposeStarter, DataLayer, WatchFaceFormat, WearTilesKotlin 등 |
| **특히 참고** | ComposeStarter - 기본 Compose for Wear OS 프로젝트 구조 |

---

## 7. 권장 아키텍처 및 구현 전략

### 7.1 전체 아키텍처

```
com.example.watchlauncher/
├── MainActivity.kt                    # HOME Activity (런처 진입점)
├── ui/
│   ├── WatchLauncherApp.kt           # 메인 Composable (AppScaffold)
│   ├── screens/
│   │   ├── HomeScreen.kt             # 홈 화면 (앱 그리드/리스트)
│   │   ├── AppDetailScreen.kt        # 앱 상세/옵션
│   │   └── SettingsScreen.kt         # 런처 설정
│   ├── components/
│   │   ├── AppGrid.kt                # 그리드 레이아웃 앱 표시
│   │   ├── AppList.kt                # 리스트 레이아웃 앱 표시
│   │   ├── AppIcon.kt                # 개별 앱 아이콘 컴포넌트
│   │   └── SearchBar.kt              # 앱 검색
│   └── theme/
│       └── Theme.kt                  # Wear OS Material3 테마
├── data/
│   ├── AppRepository.kt              # 앱 목록 관리 (캐싱)
│   └── SettingsRepository.kt         # 런처 설정 관리
├── viewmodel/
│   └── LauncherViewModel.kt          # UI 상태 관리
└── util/
    └── AppInstallReceiver.kt         # 앱 설치/삭제 감지
```

### 7.2 메인 Activity 구현 예시

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WatchLauncherApp()
        }
    }
}

@Composable
fun WatchLauncherApp() {
    val navController = rememberSwipeDismissableNavController()

    AppScaffold {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = "home"
        ) {
            composable("home") {
                HomeScreen(
                    onAppClick = { app -> launchApp(app) },
                    onSettingsClick = { navController.navigate("settings") }
                )
            }
            composable("settings") {
                SettingsScreen()
            }
        }
    }
}
```

### 7.3 홈 화면 (앱 그리드) 구현 예시

```kotlin
@Composable
fun HomeScreen(
    viewModel: LauncherViewModel = viewModel(),
    onAppClick: (AppInfo) -> Unit
) {
    val apps by viewModel.apps.collectAsState()
    val columnState = rememberTransformingLazyColumnState()

    ScreenScaffold(scrollState = columnState) { contentPadding ->
        TransformingLazyColumn(
            state = columnState,
            contentPadding = contentPadding
        ) {
            // 시간 표시 (Wear OS 정책 필수)
            item {
                ListHeader {
                    Text(
                        text = "앱",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }

            // 앱 그리드 표시
            items(apps.chunked(3)) { rowApps ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    rowApps.forEach { app ->
                        AppIcon(
                            app = app,
                            onClick = { onAppClick(app) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppIcon(app: AppInfo, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        // Drawable을 Compose에서 표시
        Image(
            painter = rememberDrawablePainter(drawable = app.icon),
            contentDescription = app.label,
            modifier = Modifier.size(36.dp)
        )
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(48.dp)
        )
    }
}
```

### 7.4 앱 설치/삭제 감지

```kotlin
class AppInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_REPLACED -> {
                // 앱 목록 갱신 트리거
                // ViewModel이나 Repository에 알림
            }
        }
    }
}
```

```xml
<!-- AndroidManifest.xml -->
<receiver
    android:name=".util.AppInstallReceiver"
    android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.PACKAGE_ADDED" />
        <action android:name="android.intent.action.PACKAGE_REMOVED" />
        <action android:name="android.intent.action.PACKAGE_REPLACED" />
        <data android:scheme="package" />
    </intent-filter>
</receiver>
```

### 7.5 HorizontalPager를 활용한 스와이프 내비게이션

워치페이스와 유사한 좌/우 스와이프 페이지를 구현하려면:

```kotlin
@Composable
fun PagerBasedLauncher() {
    val pagerState = rememberPagerState(
        initialPage = 1, // 중앙 페이지 (홈)
        pageCount = { 3 } // 좌측 페이지, 홈, 우측 페이지
    )

    AppScaffold {
        HorizontalPagerScaffold(pagerState = pagerState) {
            HorizontalPager(
                state = pagerState
            ) { page ->
                AnimatedPage(pageIndex = page, pagerState = pagerState) {
                    when (page) {
                        0 -> FavoritesPage()  // 좌측: 즐겨찾기
                        1 -> AppGridPage()    // 중앙: 앱 그리드
                        2 -> SettingsPage()   // 우측: 설정
                    }
                }
            }
        }
    }
}
```

### 7.6 Ambient (Always-on) 모드 지원

```kotlin
class MainActivity : ComponentActivity() {
    private val ambientObserver = AmbientLifecycleObserver(
        this,
        object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                // AOD 모드 진입: 검은 배경, 최소 UI, 15% 이하 픽셀
            }
            override fun onExitAmbient() {
                // 활성 모드 복귀: 전체 UI 표시
            }
            override fun onUpdateAmbient() {
                // AOD 모드에서 주기적 업데이트 (시간 표시 등)
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
        // ...
    }
}
```

---

## 8. 참고 링크

### 공식 문서
- [Wear OS 개발 시작하기](https://developer.android.com/training/wearables/get-started/creating)
- [Compose for Wear OS 사용](https://developer.android.com/training/wearables/compose)
- [Wear OS UI 가이드](https://developer.android.com/training/wearables/user-interfaces)
- [Wear OS 내비게이션](https://developer.android.com/training/wearables/views/navigation)
- [Compose for Wear OS 내비게이션](https://developer.android.com/training/wearables/compose/navigation)
- [Wear OS Material 3 마이그레이션](https://developer.android.com/training/wearables/compose/migrate-to-material3)
- [Wear OS 앱 품질 기준](https://developer.android.com/docs/quality-guidelines/wear-app-quality)
- [Google Play 타겟 API 요구사항](https://support.google.com/googleplay/android-developer/answer/11926878)
- [Wear OS 개발 원칙](https://developer.android.com/training/wearables/principles)

### Jetpack 라이브러리 릴리즈
- [Wear Compose Material 3 릴리즈 노트](https://developer.android.com/jetpack/androidx/releases/wear-compose-m3)

### 오픈소스 프로젝트
- [Flattery - Apple Watch 스타일 런처](https://github.com/agronick/Flattery)
- [OneOS Wear ButtonLauncher](https://github.com/ONE-WearOS/OneOS_Wear_ButtonLauncher)
- [Google 공식 Wear OS 샘플](https://github.com/android/wear-os-samples)
- [Awesome Wear OS (큐레이션 목록)](https://github.com/WearOSCommunity/awesome-wear-os)
- [오픈소스 Wear OS 앱 목록](https://github.com/MaaxGr/open-source-wear-os-apps)

### 커스텀 런처 앱 (참고)
- [LauncherN - Play Store](https://www.reddit.com/r/WearOS/comments/1pqavn7/launchern_customisable_launcher_replacement_for/)
- [Bubble Cloud Wear OS Launcher - Play Store](https://play.google.com/store/apps/details?id=dyna.logix.bookmarkbubbles)

### 안드로이드 런처 개발 가이드
- [Custom Android Launcher 개발 가이드 (Medium)](https://medium.com/paradox-cat-tech-hub/custom-android-launcher-why-and-how-do-i-build-one-6a1b3af89d43)
- [Wear OS 3 소개 (에뮬레이터 없이)](https://medium.com/androiddevelopers/get-familiar-with-wear-os-3-without-a-physical-device-e7962c97f02b)

### TicWatch 관련
- [TicWatch Pro 5 공식 스펙](https://www.mobvoi.com/ca/pages/ticwatchpro5)
- [TicSystem 비활성화 (XDA)](https://xdaforums.com/t/make-your-ticwatch-smoother-than-ever-disabling-ticsystem-via-adb.3951734/)

---

## 요약 및 핵심 결론

### 커스텀 런처 개발 가능 여부: **가능 (단, 제한적)**

1. **앱 서랍(App Drawer) 대체**: 완전히 가능. HOME intent-filter로 등록하면 기본 런처로 설정 가능
2. **워치페이스 대체**: 불가능. 워치페이스는 별도의 Watch Face Format/API로 관리됨
3. **타일 시스템 제어**: 불가능. 시스템 UI가 관리
4. **시스템 제스처**: 상단/하단 스와이프는 시스템이 통제하므로 커스터마이즈 불가

### 권장 개발 전략

1. **Compose for Wear OS** + **Material 3** 사용
2. 앱 목록 캐싱으로 **성능 최적화** (loadIcon/loadLabel I/O 최소화)
3. **검은색 배경** 필수 (AMOLED + Google Play 정책)
4. **시간 표시** 필수 (Google Play 정책)
5. **HorizontalPager**로 좌/우 스와이프 페이지 구현
6. **TransformingLazyColumn**으로 앱 목록 표시
7. 사이드로딩 + ADB로 기본 런처 변경하여 테스트
8. TicWatch Pro 5의 물리적 버튼 바인딩 활용

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 공용 서명 키 (폰 앱과 동일 인증서) — Wear Data Layer 전달에 필수
val keystoreProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val sharedKeystorePath: String? = keystoreProps.getProperty("shared.keystore")
val hasSharedKey = !sharedKeystorePath.isNullOrBlank() && file(sharedKeystorePath).exists()
if (!hasSharedKey) {
    logger.warn("[watchaibo] 공용 keystore 미설정 → 기본 debug 키로 서명됩니다. '서명 불일치'로 워치 메시지 전달이 실패할 수 있습니다.")
}

android {
    namespace = "com.watchaibo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.watchaibo"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }
    signingConfigs {
        if (hasSharedKey) {
            create("shared") {
                storeFile = file(sharedKeystorePath!!)
                storePassword = keystoreProps.getProperty("shared.storePassword")
                keyAlias = keystoreProps.getProperty("shared.keyAlias")
                keyPassword = keystoreProps.getProperty("shared.keyPassword")
            }
        }
    }


    buildTypes {
        debug {
            if (hasSharedKey) signingConfig = signingConfigs.getByName("shared")
        }
        release {
            if (hasSharedKey) signingConfig = signingConfigs.getByName("shared")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)

    // Core
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")

    // Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")

    // Wear OS Compose
    implementation("androidx.wear.compose:compose-material3:1.0.0-alpha27")
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    implementation("androidx.wear.compose:compose-navigation:1.4.1")

    // Wear OS Core
    implementation("androidx.wear:wear:1.4.0")
    implementation("androidx.wear:wear-ongoing:1.1.0")
    implementation("com.google.android.horologist:horologist-compose-layout:0.6.20")

    // Wear OS Watch Face
    implementation("androidx.wear.watchface:watchface:1.2.1")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")

    // Wearable Data Layer
    implementation("com.google.android.gms:play-services-wearable:18.2.0")

    // 단위 테스트
    testImplementation("junit:junit:4.13.2")

    // Coroutines Play Services (Task.await())
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // Debug
    debugImplementation("androidx.compose.ui:ui-tooling")
}

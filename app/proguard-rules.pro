# Watch Aibo ProGuard Rules

# ── 기본 설정 ──
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature
-keepattributes InnerClasses,EnclosingMethod

# ── Compose ──
-dontwarn androidx.compose.**
-keep class androidx.compose.** { *; }

# ── Kotlin Coroutines ──
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# ── Wear OS ──
-keep class com.watchaibo.** { *; }

# ── Android Wear Compose ──
-dontwarn androidx.wear.compose.**
-keep class androidx.wear.compose.** { *; }

# ── Horologist ──
-dontwarn com.google.android.horologist.**
-keep class com.google.android.horologist.** { *; }

# ── Lifecycle ──
-keep class androidx.lifecycle.** { *; }
-keepclassmembers class * implements androidx.lifecycle.LifecycleObserver {
    <methods>;
}

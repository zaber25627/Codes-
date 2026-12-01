# NEXA CODE STUDIO ProGuard / R8 Keep Rules

-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Preserve WebView @JavascriptInterface bridges (Editor NexaBridge & Generated Web Apps)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

# Preserve Kotlin Coroutines & Serialization / Reflection
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Preserve Firestore POJOs (CloudProjectSnapshot, CloudBuildSnapshot, CloudUserProfile)
-keepclassmembers class com.example.data.cloud.** {
    *;
}
-keep class com.example.data.cloud.** { *; }

# Preserve Room entities & database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *

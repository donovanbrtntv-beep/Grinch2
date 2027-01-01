-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class fr.grinchtv.app.** { *; }
-keep class kotlinx.serialization.** { *; }

# Keep Media3 / ExoPlayer classes, extractors, datasources, Guava, and UI views in release builds
-keep class androidx.media3.** { *; }
-keepclassmembers class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }
-keep class com.google.common.** { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.common.**

# Keep OkHttp & Okio networking classes (used by Media3 OkHttpDataSource & StreamExtractor)
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }
-keep interface okio.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keepclassmembers class fr.grinchtv.app.data.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

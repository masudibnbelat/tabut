-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-dontwarn org.slf4j.**
-keep class com.example.app.data.model.** { *; }
# Room database + entities (first minified release build insurance)
-keep class com.example.app.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Tink references Error Prone annotations that are not on the
# classpath; they are compile-time only, safe to ignore.
-dontwarn com.google.errorprone.annotations.**
# Tink + Bouncy Castle crypto used by the E2EE engine. Let R8
# shrink them to what the app actually references (blanket keeps
# cost several MB); keep only the JCA provider entry point.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-dontwarn org.bouncycastle.**
-dontwarn com.google.crypto.tink.**
# WebRTC native + JNI surface (standard org.webrtc build,
# io.github.webrtc-sdk:android; no third-party call SDK).
# CRITICAL (v4.4.0): the WebRTC AAR ships NO
# consumer-rules.pro, and no Java class references
# org.jni_zero — only the native library does (JNI init
# looks up org.jni_zero.JniZero). Keeping only org.webrtc
# let R8 strip/rename jni_zero in release builds, so
# loading the native library aborted the whole process
# (SIGABRT, uncatchable) ~2s into every call, audio and
# video. Keep BOTH trees.
-keep class org.webrtc.** { *; }
-keep class org.jni_zero.** { *; }
-dontwarn org.webrtc.**
-dontwarn org.jni_zero.**
# OkHttp + kotlinx.serialization runtime.
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes *Annotation*
-keepclassmembers class ** {
    @kotlinx.serialization.SerialName <fields>;
}
# kotlinx.serialization: the generated $$serializer classes and
# the serializer() lookups are reflective — without these rules
# a release build throws "Serializer for class ... is not found"
# at runtime even though the class is @Serializable.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class **$$serializer { *; }
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**
# Tink's KeysDownloader (unused here) references the Google HTTP
# client and Joda-Time, which are not bundled. Compile-time only.
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**
# Other optional annotation/runtime references from crypto libs.
-dontwarn com.google.common.**
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
-dontwarn com.google.j2objc.**
-dontwarn org.jspecify.**
-dontwarn sun.misc.**
# Media3 Transformer (video -> MP4 conversion).
-dontwarn androidx.media3.**
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.common.** { *; }

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Closed-app push (FCM) activates when google-services.json is
// present in this folder (Firebase project buraq-69, Android
// app registered for package com.example.app). Without the
// file the build is unchanged and FCM calls fail soft.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Build-time server config (no Kotlin edit needed to point the app at
// your own Buraq server): pass -PSERVER_BASE_URL=https://your-domain or
// set SERVER_BASE_URL in local.properties / gradle.properties. Falls
// back to the app's existing default so nothing changes if unset.
// SERVER_WS_URL defaults to BASE_URL with http(s) swapped for ws(s)
// and /ws appended, same as the server's own /ws route.
val serverBaseUrl: String = (project.findProperty("SERVER_BASE_URL") as String?)
    ?.trim()?.takeIf { it.isNotEmpty() }
    ?: "https://tabut.onrender.com"
val serverWsUrl: String = (project.findProperty("SERVER_WS_URL") as String?)
    ?.trim()?.takeIf { it.isNotEmpty() }
    ?: (serverBaseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://").trimEnd('/') + "/ws")

android {
    namespace = "com.example.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 333
        versionName = "3.12.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }

    // One small APK per phone architecture instead of one big APK
    // carrying every architecture's native call libraries.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    // CI (GitHub Actions) signs with the keystore from repository
    // secrets so auto-update APKs carry the same signature as the
    // installed app. Local builds keep using the debug key.
    signingConfigs {
        val ciKeystorePath = System.getenv("TABUT_KEYSTORE_FILE")
        if (!ciKeystorePath.isNullOrBlank()) {
            create("ciRelease") {
                storeFile = file(ciKeystorePath)
                storePassword = System.getenv("TABUT_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("TABUT_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("TABUT_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "LIVEKIT_TOKEN_PATH", "\"/calls/token\"")
            buildConfigField("String", "LIVEKIT_URL", "\"\"")
            buildConfigField("String", "SERVER_BASE_URL", "\"$serverBaseUrl\"")
            buildConfigField("String", "SERVER_WS_URL", "\"$serverWsUrl\"")
            buildConfigField("String", "GITHUB_UPDATE_REPO", "\"masudibnbelat/tabut\"")
        }
        release {
            buildConfigField("String", "LIVEKIT_TOKEN_PATH", "\"/calls/token\"")
            buildConfigField("String", "LIVEKIT_URL", "\"\"")
            buildConfigField("String", "SERVER_BASE_URL", "\"$serverBaseUrl\"")
            buildConfigField("String", "SERVER_WS_URL", "\"$serverWsUrl\"")
            buildConfigField("String", "GITHUB_UPDATE_REPO", "\"masudibnbelat/tabut\"")
            isMinifyEnabled = true
            isShrinkResources = true
            // Personal build: sign release with the debug key so
            // `installRelease` works on your own phone. The release
            // build is dramatically faster than debug. On CI the
            // secret keystore takes over (see signingConfigs above).
            signingConfig = if (!System.getenv("TABUT_KEYSTORE_FILE").isNullOrBlank()) {
                signingConfigs.getByName("ciRelease")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        // Media3 AARs declare a desugaring requirement; enable it
        // so checkAarMetadata cannot fail the build on it.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-process:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Closed-app push wake-up (see PushRegistrar). Harmless
    // without google-services.json: registration fails soft.
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("io.livekit:livekit-android:2.5.0")
    // Video conversion to lightweight MP4 before upload (chat + story).
    implementation("androidx.media3:media3-transformer:1.4.1")
    implementation("androidx.media3:media3-effect:1.4.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

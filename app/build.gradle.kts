plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ronaldo.translog"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ronaldo.translog"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.2.2"

        // Hanya prosesor HP (ARM) supaya APK lebih kecil; emulator x86 tidak didukung.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Keystore debug tetap (disimpan di repo) supaya setiap build CI bisa
    // di-install sebagai update tanpa harus uninstall dulu. Hanya untuk debug.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // On-device translation
    implementation("com.google.mlkit:translate:17.0.3")

    // Tone-marked pinyin for Chinese words
    implementation("com.belerweb:pinyin4j:2.5.1")
}

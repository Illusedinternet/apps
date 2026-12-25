plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.liquid.gallery"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.liquid.gallery"
        minSdk = 30
        targetSdk = 37
        versionCode = 2
        versionName = "1.1"
    }
    buildTypes {
        release {
            // Подписано отладочным ключом, чтобы APK сразу ставился. Для магазина нужен свой ключ.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }
    buildFeatures { compose = true }
    lint { checkReleaseBuilds = false }
}

dependencies {
    val compose = "1.13.0"
    implementation("org.jetbrains.compose.foundation:foundation:$compose")
    implementation("org.jetbrains.compose.ui:ui:$compose")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")

    implementation("io.github.kyant0:backdrop:2.0.2")
    implementation("io.github.kyant0:shapes:1.2.1")

    val media3 = "1.11.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-transformer:$media3")

    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")
    testImplementation("junit:junit:4.13.2")
}

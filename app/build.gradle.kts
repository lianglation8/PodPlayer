plugins {
    id("com.android.application") version "8.1.4"
    id("org.jetbrains.kotlin.android") version "1.8.22"
}

android {
    namespace = "com.example.podplayer"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.example.podplayer"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 2
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.activity:activity:1.8.2")

    // ========== ✅ 音频播放引擎：ExoPlayer 2.19.1（ExoPlayer 2.x 最终版） ==========
    // exoplayer-core 内置平台 MediaCodec 解码器与常见容器提取器，无需额外依赖即可播放：
    //   MP3 / M4A(MP4 容器) / AAC(ADTS) / FLAC / OGG / WAV / MKV 等格式。
    // 注意：WMA 不在 Android 平台解码器支持范围内（ExoPlayer 官方 FFmpeg 扩展未发布
    //   Maven 二进制、需 NDK 源码编译），故暂不支持 WMA 解码，播放失败时会有明确错误提示。
    // ========== ✅ 锁屏/通知栏媒体控制支持（MediaSessionCompat + MediaStyle 通知） ==========
    implementation("androidx.media:media:1.7.0")

    implementation("com.google.android.exoplayer:exoplayer-core:2.19.1")
    implementation("com.google.android.exoplayer:exoplayer-dash:2.19.1")
    implementation("com.google.android.exoplayer:exoplayer-hls:2.19.1")
    implementation("com.google.android.exoplayer:exoplayer-ui:2.19.1")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

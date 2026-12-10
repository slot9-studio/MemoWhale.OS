plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ryuulee.memowhale"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.ryuulee.memowhale"
        minSdk = 26
        targetSdk = 35
        versionCode = 4152
        versionName = "1.2.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources { excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE", "META-INF/NOTICE") }
    }
    buildTypes { release { isMinifyEnabled = false } }
}

dependencies {
    // 2026-11-29 轻量版：已移�?sherpa.aar (47MB) �?model-cn.zip (228MB)，全量纯 Java/Kotlin 零原生库
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// В GitHub Actions номер сборки приходит из GITHUB_RUN_NUMBER: по нему приложение понимает, что вышла новая версия.
val runNumber = (System.getenv("BUILD_NUMBER") ?: System.getenv("GITHUB_RUN_NUMBER"))?.toIntOrNull() ?: 0

android {
    namespace = "com.yuneko.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.yuneko.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1000 + runNumber
        versionName = "1.5." + runNumber
        buildConfigField("String", "UPDATE_REPO", "\"" + (System.getenv("GITHUB_REPOSITORY") ?: "") + "\"")
        buildConfigField("int", "BUILD_NUMBER", runNumber.toString())
    }
    // Постоянный ключ подписи: без него Android не поставит обновление поверх старой сборки.
    signingConfigs {
        create("ci") {
            storeFile = file("yuneko-ci.jks")
            storePassword = "yuneko-ci"
            keyAlias = "yuneko"
            keyPassword = "yuneko-ci"
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.getByName("ci") }
        debug { signingConfig = signingConfigs.getByName("ci") }
    }
    lint { checkReleaseBuilds = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}

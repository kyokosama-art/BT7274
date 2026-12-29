plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// BT7274 — Better TIM
android {
    namespace = "com.bt7274"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bt7274"
        minSdk = 26
        targetSdk = 34
        versionCode = 39
        versionName = "5.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // 本地编译期桩（stub-src 由 javac 打成 jar）；运行期由 LSPosed 框架提供真实实现
    compileOnly(fileTree("libs") { include("xposed-api-stub*.jar") })
    // Round 2：纯 JVM 策略/校验器单元测试（不引入 AndroidX/Compose/运行时第三方依赖）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}

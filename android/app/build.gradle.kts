plugins {
    id("com.android.application")
}

android {
    namespace = "cn.edu.nuaa.notice"
    compileSdk = 34

    defaultConfig {
        applicationId = "cn.edu.nuaa.notice"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "2.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

// 纯 framework 实现，无任何第三方依赖

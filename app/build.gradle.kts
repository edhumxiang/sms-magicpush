plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.edx.smsforwarder"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.edx.smsforwarder"
        minSdk = 29
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"
        // 应用仅中文，剔除依赖库自带的其它语言资源
        resourceConfigurations += listOf("zh")
    }

    buildTypes {
        release {
            // R8 压缩：代码混淆 + 资源收缩（v1 是占位关闭，v2 开启）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // v1 侧载包：release 直接复用 debug 签名，方便真机安装更新
            signingConfig = signingConfigs.getByName("debug")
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}

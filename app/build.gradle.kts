plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.weartemp"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.weartemp"
        minSdk = 30          // Samsung Health Sensor SDK 要求 Wear OS 3（Galaxy Watch4）起
        targetSdk = 34
        versionCode = 4
        versionName = "1.1.0"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        // 与 BusWatch 同一份 debug 证书，方便两个 App 都用 adb / 文件管理器侧载
        create("sideload") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("sideload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    lint {
        // Wear 工程不引 fragment，lint 因此判定 registerForActivityResult 用不了；
        // 实际宿主是 ComponentActivity（activity 1.9.2），该规则在此为误报。
        disable += "InvalidFragmentVersionForActivityResult"
        // release 构建不因 lint 中止
        checkReleaseBuilds = false
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        resources.excludes += "/META-INF/*.kotlin_module"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.wear.compose:compose-material:1.4.0")
    implementation("androidx.wear.compose:compose-foundation:1.4.0")
    implementation("androidx.wear:wear:1.3.0")

    // 表盘 complication 数据源 + 主动请求更新
    //
    // 它 POM 里声明了 androidx.preference，但 aar 的 17 个类里一处都没用到
    // （AndroidX 历史遗留）。不排除的话会把 appcompat + fragment + recyclerview
    // 整套拖进来：APK 从 1.4 MB 涨到 2.3 MB，其中 200 KB 是纯资源表。
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1") {
        exclude(group = "androidx.preference")
    }

    // 显式压到 1.8.1：Compose 1.7 默认拉 1.7.3，本地缓存里没有
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // 三星 Health Sensor SDK 1.4.1，本地 aar（官方仅提供登录下载，不进 Maven）
    implementation(files("libs/samsung-health-sensor-api.aar"))

    debugImplementation("androidx.compose.ui:ui-tooling")
}

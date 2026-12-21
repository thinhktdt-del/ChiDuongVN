import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// URL thư mục chứa dữ liệu (vietnam.pmtiles, valhalla_tiles.tar, alerts.json).
// Workflow build-apk.yml tự truyền vào; có thể đổi trong app khi chạy.
val dataBaseUrl: String = (project.findProperty("dataBaseUrl") as String?)
    ?: "https://github.com/OWNER/REPO/releases/download/data/"

android {
    namespace = "vn.chiduong.navi"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.chiduong.navi"
        minSdk = 29          // Android 10 trở lên
        targetSdk = 35       // KHÔNG đặt maxSdk: cài được trên mọi Android mới hơn
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "DATA_BASE_URL", "\"$dataBaseUrl\"")
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.maplibre.gl:android-sdk:11.8.0")           // bản đồ vector + PMTiles
    implementation("io.github.rallista:valhalla-mobile:0.6.1")     // chỉ đường offline (Valhalla)
    implementation("com.squareup.moshi:moshi-kotlin:1.15.1")
    implementation("org.jetbrains.kotlin:kotlin-reflect:2.3.0")
}

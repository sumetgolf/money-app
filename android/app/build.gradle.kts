plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// กุญแจเซ็นแอพมาจาก GitHub Secrets เท่านั้น ไม่เก็บใน repo
val keystorePath: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "app.jodngern"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.jodngern"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "1.0.$versionCode"
        // มือถือทั่วไป ตัดชิปที่ใช้ในเครื่องจำลองออกเพื่อให้ไฟล์เล็กลง
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // ตัวทดลองติดตั้งแยกจากตัวจริง ข้อมูลไม่ปนกัน
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-test"
            resValue("string", "app_name", "จดเงิน (ทดลอง)")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            resValue("string", "app_name", "จดเงิน")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
        )
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.zxing:core:3.5.3")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.8.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

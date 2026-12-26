plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.ululazq.gowescompanion"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.ululazq.gowescompanion"
        minSdk = 26
        targetSdk = 37
        versionCode = 11
        versionName = "0.10.0"

        // Peta jalan membawa kode mesin per jenis prosesor. HP 32-bit x86 sudah tidak ada.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    // Hanya GitHub Actions yang mengisi variabel ini. Build lokal tetap memakai kunci debug bawaan.
    val signingKey = providers.environmentVariable("SIGNING_KEY_FILE").orNull
    if (signingKey != null) {
        signingConfigs.getByName("debug") {
            storeFile = file(signingKey)
            storeType = "pkcs12"
            storePassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").get()
            keyAlias = "gowes"
            keyPassword = storePassword
        }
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

    buildFeatures {
        compose = true
    }

    // Kode mesin peta dipadatkan di dalam APK, supaya unduhannya tidak tiga kali lebih besar
    packaging { jniLibs.useLegacyPackaging = true }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.maplibre)
    // Dipakai MapLibre untuk mengunduh peta. Disebut di sini supaya nama pengirimnya bisa diganti.
    implementation(libs.okhttp)
    // BRouter tidak ada di Maven, jadi JAR rilisnya disimpan di repo. Lihat licenses/BRouter-MIT.txt.
    implementation(files("libs/brouter-1.7.11-ro.jar"))

    testImplementation(libs.junit)
    // android.jar di unit test hanya berisi kerangka org.json, jadi butuh versi aslinya
    testImplementation(libs.json)
}

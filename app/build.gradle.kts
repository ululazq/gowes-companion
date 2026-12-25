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
        versionCode = 5
        versionName = "0.4.1"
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

    testImplementation(libs.junit)
    // android.jar di unit test hanya berisi kerangka org.json, jadi butuh versi aslinya
    testImplementation(libs.json)
}

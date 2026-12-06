plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.floatinghub"
    compileSdk = 34

            defaultConfig {
            applicationId = "com.example.floatinghub"
            minSdk = 24
            targetSdk = 34
            versionCode = 4       // Naikkan kodenya dari 3 ke 4
            versionName = "1.5"   // Ubah versinya jadi "1.5"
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
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}

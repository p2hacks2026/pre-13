plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)

    // chaquopy を利用するための記述
    id("com.chaquo.python")
}

android {
    namespace = "com.example.myapplication"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.myapplication"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.firebase.crashlytics.buildtools)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)

        // すでに書かれている他の行はそのままでOK

        implementation("org.osmdroid:osmdroid-android:6.1.20")
        implementation("com.google.android.gms:play-services-location:21.4.0")
        implementation("io.coil-kt:coil-compose:2.7.0")
}


// chaquopy を利用するための記述
android {
    flavorDimensions += "pyVersion"
    defaultConfig {
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
            abiFilters += listOf("armeabi-v7a", "x86")
        }
    }
    productFlavors {
        create("py310") { dimension = "pyVersion" }
    }
}

chaquopy {
    defaultConfig {
        version = "3.10"
//        buildPython("src/main/.venv/Scripts/python.exe")
        // Kotlin DSL (build.gradle.kts) の場合
        buildPython("py", "-3.10")

        pip {
            install("numpy")
            install("opencv-python-headless")
        }
    }
    productFlavors {
        getByName("py310") { version = "3.10" }
    }
}
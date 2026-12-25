import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // AGP 9 compiles Kotlin by itself; no separate kotlin-android plugin here.
    id("com.android.application")
    id("com.chaquo.python")
}

val ort = "1.24.1"

android {
    namespace = "uz.nurbek.surfbot"
    compileSdk = 36
    defaultConfig {
        applicationId = "uz.nurbek.surfbot"
        minSdk = 29
        targetSdk = 35
        versionCode = 20
        versionName = "2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    flavorDimensions += "tur"
    productFlavors {
        create("telefon") { dimension = "tur"; ndk { abiFilters += "arm64-v8a" } }
        create("sinov") { dimension = "tur"; ndk { abiFilters += "x86_64" } }      // emulator tests only
    }
    // One fixed key for every build, so a new APK installs over the old one.
    signingConfigs {
        create("fixed") {
            storeFile = file("surfbot.keystore")
            storePassword = "surfbot123"
            keyAlias = "surfbot"
            keyPassword = "surfbot123"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("fixed") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("fixed") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources { noCompress += listOf("onnx", "png") }
    packaging {
        jniLibs {
            useLegacyPackaging = true      // the NPU driver loads its libraries from disk
            excludes += listOf("**/libQnnHtpV68*", "**/libQnnHtpV69*", "**/libQnnGpu*", "**/libQnnCpu*", "**/libQnnSaver*")
        }
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

chaquopy {
    defaultConfig {
        version = "3.10"
        pip {
            install("numpy==1.26.2")
            install("opencv-python==4.5.1.48")
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.github.pedroSG94.RootEncoder:library:2.8.2")
    "telefonImplementation"("com.microsoft.onnxruntime:onnxruntime-android-qnn:$ort")
    "sinovImplementation"("com.microsoft.onnxruntime:onnxruntime-android:$ort")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}

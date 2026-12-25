import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Emulator tests only: a portrait-locked stand-in for the game that shows a recorded run and logs swipes.
plugins { id("com.android.application") }

android {
    namespace = "uz.nurbek.soxta"
    compileSdk = 36
    defaultConfig { applicationId = "com.kiloo.subwaysurf"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    androidResources { noCompress += "mp4" }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

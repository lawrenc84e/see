plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val ciVersionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull() ?: 2

android {
    namespace = "com.lawrencedepp.see"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.lawrencedepp.see"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = "0.2.$ciVersionCode"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.0")
}
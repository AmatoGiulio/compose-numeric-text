plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.numerictext.sample"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.numerictext.sample"
        minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "0.1.0-dev"
        manifestPlaceholders["appLabel"] = "Numeric Text"
    }
    buildTypes {
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
            manifestPlaceholders["appLabel"] = "Numeric Text Benchmark"
        }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":numeric-text"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    // This Expressive release still targets the demo's API 35 toolchain.
    implementation("androidx.compose.material3:material3:1.5.0-alpha13")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.0")
    testImplementation("junit:junit:4.13.2")
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}
android {
    namespace = "com.shop.pos"
    compileSdk = 34
    defaultConfig { applicationId = "com.shop.pos"; minSdk = 24; targetSdk = 34; versionCode = 34; versionName = "6.0" }
    signingConfigs { getByName("debug") {
        storeFile = file("debug.p12"); storeType = "pkcs12"
        storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
    } }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.zxing:core:3.5.3")
    ksp("androidx.room:room-compiler:2.6.1")
}

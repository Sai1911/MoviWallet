plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "pe.moviwallet.reader"
    compileSdk = 36
    defaultConfig {
        applicationId = "pe.moviwallet.reader"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.4.0-local"
        manifestPlaceholders["cleartext"] = "false"
    }
    buildTypes { getByName("debug") { manifestPlaceholders["cleartext"] = "true" } }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
}

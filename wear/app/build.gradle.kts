import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional build-time defaults for the sync server (see pacer.properties.example).
val pacerProps = Properties().apply {
    val f = rootProject.file("pacer.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun quoted(key: String) = "\"" + (pacerProps.getProperty(key) ?: "").trim().removeSurrounding("\"").trim().replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.the12414.pacer.wear"
    compileSdk = 36

    defaultConfig {
        // Same id as the phone app, so the two can be paired later (Data Layer).
        applicationId = "com.the12414.pacer"
        minSdk = 30          // Wear OS 3+
        targetSdk = 36
        versionCode = 1
        versionName = "0.1-wear"
        buildConfigField("String", "DEFAULT_API_URL", quoted("apiUrl"))
        buildConfigField("String", "DEFAULT_API_KEY", quoted("apiKey"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Sideload-only for now: sign release with the debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.wear.compose:compose-material3:1.5.0")
    implementation("androidx.wear.compose:compose-foundation:1.5.0")
    implementation("androidx.wear.compose:compose-navigation:1.5.0")
    implementation("androidx.wear:wear:1.3.0")
    implementation("androidx.wear:wear-ongoing:1.0.0")
    implementation("androidx.wear:wear-input:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

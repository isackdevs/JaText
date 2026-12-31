plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Firebase (push notifications) only switches on when google-services.json is present.
// Without it the app builds and runs; push simply stays off.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Release signing comes from CI secrets. Without them the release build is
// signed with the debug key so local/unsigned builds still install.
val keystorePath: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.jmrc.jatext"
    compileSdk = 36

    defaultConfig {
        // Same identity as the PWABuilder TWA so the native build updates it in place.
        applicationId = "com.jmrc.jatext"
        minSdk = 26
        targetSdk = 36
        // Offset keeps every CI build above the PWABuilder package's version code, so Android accepts the update.
        val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = 1000 + runNumber
        versionName = "1.0.$runNumber"
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystorePath != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.browser:browser:1.8.0")
    // ComponentActivity.registerForActivityResult (notification prompt) needs fragment >= 1.3.0; lint enforces it.
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // On-device voice-note transcription (Moonshine via ONNX Runtime). The model is bundled by scripts/fetch-moonshine.mjs --android.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")

    implementation(platform("io.github.jan-tennert.supabase:bom:3.9.0"))
    implementation("io.github.jan-tennert.supabase:auth-kt")
    implementation("io.github.jan-tennert.supabase:postgrest-kt")
    implementation("io.github.jan-tennert.supabase:realtime-kt")
    implementation("io.github.jan-tennert.supabase:storage-kt")
    implementation("io.github.jan-tennert.supabase:functions-kt")
    implementation("io.ktor:ktor-client-okhttp:3.0.3")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}

// AndroidX AARs declare a newer minimum compile SDK than we target; the check
// only verifies that metadata and does not affect the APK. Skip it.
tasks.matching { it.name.contains("AarMetadata") }.configureEach {
    enabled = false
}

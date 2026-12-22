plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing key, from the environment (CI sets these from repository secrets).
// Every release must use the same key, or Android refuses to install the update over the old app.
val releaseKeystore: File? = System.getenv("HOVIS_KEYSTORE")?.let(::file)?.takeIf { it.isFile }

android {
    namespace = "io.github.tetrarobot.hovis"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.tetrarobot.hovis"
        minSdk = 24
        targetSdk = 36
        versionCode = 5
        versionName = "1.2.1"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("HOVIS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HOVIS_KEY_ALIAS")
                keyPassword = System.getenv("HOVIS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Without the release key (a local build) the APK is signed with the debug key so it still installs.
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":protocol"))

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.github.mik3y:usb-serial-for-android:3.12.0")

    testImplementation("junit:junit:4.13.2")
}

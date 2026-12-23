plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.uekala.kehraus"
    // 37.1: Das verlangt Compose 1.13 (BOM 2026.12.00).
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "de.uekala.kehraus"
        minSdk = 30
        targetSdk = 35
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        // Version steht in gradle.properties (appVersion); ein Release-Tag mobile-vX.Y.Z muss dazu passen.
        versionName = providers.gradleProperty("appVersion").get()
        // Nur fürs eigene Handy: ein 64-Bit-ARM-Gerät. Hält die Texterkennung klein.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Bleibt unsigniert: Die CI signiert mit Schlüsselrotation (tools/sign-release.sh).
        }
        debug {
            // Testversion: eigene App neben der echten, mit dem Debug-Schlüssel – überschreibt sie nie.
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources {
        // Das Bildmodell ungepackt lassen, dann lädt es schneller.
        noCompress += "tflite"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = true
        // Versionen von Abhängigkeiten und Werkzeugen hält Dependabot aktuell.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
        // Fehlalarm: Lint erkennt „value = withContext(...)“ in produceState nicht als Zuweisung.
        disable += "ProduceStateDoesNotAssignValue"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Texterkennung für Belege, läuft komplett auf dem Gerät (Modell in der App enthalten).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Gleiches Motiv: Bildmodell (MobileNet V3 small, assets/motiv) über MediaPipe, läuft auf dem Gerät.
    implementation("com.google.mediapipe:tasks-vision:1.4.0")

    // Videos auf dem Gerät verkleinern.
    val media3 = "1.11.2"
    implementation("androidx.media3:media3-common:$media3")
    implementation("androidx.media3:media3-container:$media3")
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-transformer:$media3")

    testImplementation("junit:junit:4.13.2")
}

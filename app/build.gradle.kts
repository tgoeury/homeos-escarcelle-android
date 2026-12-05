plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.tgoeury.escarcelle"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.tgoeury.escarcelle"
        minSdk = 29 // Android 10 (ADR-006)
        targetSdk = 37
        versionCode = 11
        versionName = "0.11.0"
    }

    buildTypes {
        release {
            // Téléphones uniquement (ARM) : les bibliothèques natives d'ML Kit pour x86 ne servent
            // qu'à l'émulateur et doubleraient la taille de l'APK.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signature fournie par la CI (variables ESC_KEYSTORE_*) ; absente, l'APK n'est pas signé.
            val keystore = System.getenv("ESC_KEYSTORE_FILE")
            if (keystore != null) {
                signingConfig = signingConfigs.create("release") {
                    storeFile = file(keystore)
                    storePassword = System.getenv("ESC_KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("ESC_KEY_ALIAS")
                    keyPassword = System.getenv("ESC_KEY_PASSWORD")
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // Langues proposées dans les réglages Android de l'app (ADR-010).
        generateLocaleConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work)
    implementation(libs.androidx.datastore)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.play.code.scanner)
    // OCR sur l'appareil, modèle latin embarqué dans l'APK : aucun téléchargement (ADR-007).
    implementation(libs.mlkit.text)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// --- Moteur Stockfish -------------------------------------------------------
// Le binaire officiel Android (arm64) est téléchargé automatiquement au premier build
// puis embarqué comme « libstockfish.so » pour pouvoir être exécuté par l'app.
val stockfishTag = "sf_17.1"
val stockfishJniDir = layout.buildDirectory.dir("stockfish/jniLibs")

val downloadStockfish by tasks.registering {
    description = "Télécharge Stockfish pour Android"
    val outDir = stockfishJniDir
    outputs.dir(outDir)
    doLast {
        val dest = outDir.get().file("arm64-v8a/libstockfish.so").asFile
        if (dest.exists() && dest.length() > 1_000_000) return@doLast
        dest.parentFile.mkdirs()
        val tar = File(temporaryDir, "stockfish-android-armv8.tar")
        val url = "https://github.com/official-stockfish/Stockfish/releases/download/$stockfishTag/stockfish-android-armv8.tar"
        logger.lifecycle("Téléchargement de Stockfish : $url")
        URI(url).toURL().openStream().use { input -> tar.outputStream().use { input.copyTo(it) } }
        val binary = project.tarTree(tar).matching { include("**/stockfish-android-armv8") }.singleFile
        binary.copyTo(dest, overwrite = true)
        dest.setExecutable(true)
    }
}
tasks.named("preBuild") { dependsOn(downloadStockfish) }

android {
    namespace = "com.chessreview"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chessreview"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    sourceSets["main"].jniLibs.srcDir(stockfishJniDir)

    packaging {
        // Indispensable : le binaire doit être extrait sur le disque pour être exécuté.
        jniLibs { useLegacyPackaging = true }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signé avec la clé de debug pour pouvoir installer l'APK directement.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(files("libs/chesslib-1.3.4.jar"))
    implementation("org.apache.commons:commons-lang3:3.14.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

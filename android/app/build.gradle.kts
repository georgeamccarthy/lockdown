import java.util.Properties
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// Release signing, only if configured: keystore.properties next to this file (gitignored) with
// storeFile, storePassword, keyAlias, keyPassword. Without it, build the debug APK (./gradlew assembleDebug).
val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}

android {
    namespace = "dev.georgeamccarthy.lockdown"
    compileSdk = 36
    defaultConfig { applicationId = "dev.georgeamccarthy.lockdown"; minSdk = 33; targetSdk = 36; versionCode = 11; versionName = "1.2.2" }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore.getProperty("storeFile")); storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias"); keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes { release { isMinifyEnabled = false; if (keystore != null) signingConfig = signingConfigs.getByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
}
kotlin { jvmToolchain(21) }

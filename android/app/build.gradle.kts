plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
// Bedtime window shared with the laptop (my-configs-omarchy/lockdown/bedtime.conf).
val bed = file(System.getProperty("user.home") + "/my-configs-omarchy/lockdown/bedtime.conf").readLines()
    .mapNotNull { Regex("^(START|END)=(\\d\\d:\\d\\d)").find(it)?.groupValues }.associate { it[1] to it[2] }

android {
    namespace = "dev.georgeamccarthy.lockdown"
    compileSdk = 36
    defaultConfig { applicationId = "dev.georgeamccarthy.lockdown"; minSdk = 33; targetSdk = 36; versionCode = 2; versionName = "1.1"
        buildConfigField("String", "BED_START", "\"${bed.getValue("START")}\"")
        buildConfigField("String", "BED_END", "\"${bed.getValue("END")}\"") }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
}
kotlin { jvmToolchain(21) }

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "ro.massive.alarma"
    compileSdk = 35
    defaultConfig {
        applicationId = "ro.massive.alarma"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }
    // shortcut: key committed in a private repo so updates install over the old app; move to GitHub secrets if the repo goes public
    signingConfigs { create("rel") { storeFile = file("alarma.jks"); storePassword = "alarma123"; keyAlias = "alarma"; keyPassword = "alarma123" } }
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("rel") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

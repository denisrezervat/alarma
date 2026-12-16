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
    // key comes from GitHub secrets (see workflow); same key on every build so updates install over the old app
    signingConfigs { create("rel") {
        storeFile = file("release.jks"); keyAlias = "alarma"
        storePassword = System.getenv("ALARMA_PASS"); keyPassword = System.getenv("ALARMA_PASS")
    } }
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("rel") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

dependencies { testImplementation("junit:junit:4.13.2") }

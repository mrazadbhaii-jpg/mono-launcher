plugins { id("com.android.application") }
android {
    namespace = "com.pixelnest.monolauncher"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.pixelnest.monolauncher"
        minSdk = 29
        targetSdk = 34
        versionCode = 13
        versionName = "13.0"
    }
    signingConfigs {
        create("fixed") {
            storeFile = file(System.getenv("MONO_KEYSTORE_PATH") ?: "mono-release.p12")
            storePassword = System.getenv("MONO_KEYSTORE_PASSWORD")
            keyAlias = "mono"
            keyPassword = System.getenv("MONO_KEY_PASSWORD")
            storeType = "PKCS12"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("fixed") }
        release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.getByName("fixed") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

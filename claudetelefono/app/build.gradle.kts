plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "it.vincenzo.claudetelefono"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.vincenzo.claudetelefono"
        minSdk = 30   // il Debug Wi-Fi esiste da Android 11
        targetSdk = 35
        versionCode = 23
        versionName = "0.3.10"
    }

    // La chiave sta nel repository (keystore.b64, decodificata dalla workflow): il repo e' pubblico e l'APK serve solo a Vincenzo.
    // Senza KEYSTORE_PATH l'APK di release esce non firmato: serve solo a verificare la build.
    val ks = System.getenv("KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (ks != null) create("release") {
            storeFile = ks
            storeType = "pkcs12"
            storePassword = "claudetelefono-vincenzo"
            keyAlias = "claudetelefono"
            keyPassword = "claudetelefono-vincenzo"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures { buildConfig = true }

    // La build gira senza che io possa vederla: un avviso di lint non deve bloccare l'APK
    lint { checkReleaseBuilds = false }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("com.github.MuntashirAkon:sun-security-android:1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    testImplementation("junit:junit:4.13.2")
}

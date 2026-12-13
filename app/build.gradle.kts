plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

/** The relay keeps every API key on the server: the APK only knows its address. */
val relayRelease = "https://serein-relay.meme-war-server.workers.dev"
/** Debug builds talk to the relay on the computer, through `adb reverse tcp:3120 tcp:3120`. */
val relayDebug = (findProperty("serein.relay") as String?) ?: "http://localhost:3120"

/**
 * Release signing. The key lives outside the project (~/.keystores/serein-release.jks by default) and
 * its password is typed when building (build-release.ps1): it is never written to a file.
 * Without the key or the password, the release APK comes out unsigned, never debug-signed.
 */
val releaseKeystore = file(
    (findProperty("serein.keystore") as String?) ?: System.getenv("SEREIN_KEYSTORE")
        ?: "${System.getProperty("user.home")}/.keystores/serein-release.jks",
)
val releasePassword = (findProperty("serein.keystorePassword") as String?) ?: System.getenv("SEREIN_KEYSTORE_PASSWORD")

android {
    namespace = "app.serein.wallet"
    compileSdk = 37

    // Serein is in English only, whatever the phone's language: libraries' other translations stay out of the APK.
    androidResources { localeFilters += listOf("en") }

    defaultConfig {
        applicationId = "app.serein.wallet"
        minSdk = 31
        targetSdk = 36
        versionCode = 3
        versionName = "1.1.1"
    }

    signingConfigs {
        if (releaseKeystore.exists() && !releasePassword.isNullOrEmpty()) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releasePassword
                keyAlias = "serein"
                // A PKCS12 key shares the keystore password.
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "RELAY_URL", "\"$relayDebug\"")
            // Debug only: lets adb take screenshots of every screen to check them.
            // `-Pserein.secure=true` builds a debug that blocks them like the release, to check the blocking itself.
            buildConfigField("boolean", "ALLOW_SCREENSHOTS", "${findProperty("serein.secure") != "true"}")
            // -Pserein.demo=true: a made-up wallet for the store screenshots (see demo/Demo.kt).
            buildConfigField("boolean", "DEMO", "${findProperty("serein.demo") == "true"}")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "RELAY_URL", "\"$relayRelease\"")
            buildConfigField("boolean", "ALLOW_SCREENSHOTS", "false")
            buildConfigField("boolean", "DEMO", "false")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Every dependency version is fixed and recorded in gradle.lockfile: a build never picks up a newer one silently.
dependencyLocking { lockAllConfigurations() }

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core) // draws the Receive QR code
    implementation(libs.zxing.cpp) // reads QR codes from the camera, including dotted and white-on-black ones
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // Every connection and signature goes through Seeker Connect (Mobile Wallet Adapter underneath):
    // Seed Vault Wallet on the Seeker, any MWA wallet elsewhere.
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    implementation(libs.multimult)
    implementation(libs.web3.solana)
    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

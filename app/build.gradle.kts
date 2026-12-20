import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) load(f.inputStream())
}

// Fork "Appels urgents": persistent signing key kept outside the repository.
// Read from the environment (CI) or local.properties (local builds).
fun forkSigning(name: String): String? =
    System.getenv("APPELSURGENTS_$name") ?: localProps.getProperty("APPELSURGENTS_$name")
val forkKeystore = forkSigning("KEYSTORE")?.let { file(it) }?.also {
    // A wrong path would silently sign with the debug key, and the APK could not update the installed one.
    require(it.isFile) { "APPELSURGENTS_KEYSTORE points to a missing file: $it" }
}

android {
    namespace = "com.lorenzomarci.sosring"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.lorenzomarci.sosring"
        minSdk = 29
        targetSdk = 34
        versionCode = 66
        versionName = "2.25.1"

        ndk {
            abiFilters.add("arm64-v8a")
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    flavorDimensions += "distribution"

    productFlavors {
        create("internal") {
            dimension = "distribution"
            applicationIdSuffix = ".internal"
            buildConfigField("String", "UPDATE_URL", "\"${localProps.getProperty("UPDATE_URL", "")}\"")
            buildConfigField("String", "APP_SECRET", "\"${localProps.getProperty("APP_SECRET", "")}\"")
            buildConfigField("String", "NTFY_SERVER", "\"${localProps.getProperty("NTFY_SERVER", "")}\"")
            buildConfigField("String", "NTFY_AUTH_TOKEN", "\"${localProps.getProperty("NTFY_AUTH_TOKEN", "")}\"")
            buildConfigField("boolean", "CALL_RAMP_DEFAULT", "false")
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("String", "UPDATE_URL", "\"\"")
            buildConfigField("String", "APP_SECRET", "\"\"")
            buildConfigField("String", "NTFY_SERVER", "\"\"")
            buildConfigField("String", "NTFY_AUTH_TOKEN", "\"\"")
            buildConfigField("boolean", "CALL_RAMP_DEFAULT", "true")
        }
        // Fork "Appels urgents": F-Droid sources, own package so it installs beside SOS Ring.
        create("custom") {
            dimension = "distribution"
            applicationId = "fr.selrak.appelsurgents"
            versionNameSuffix = "-custom"
            buildConfigField("String", "UPDATE_URL", "\"\"")
            buildConfigField("String", "APP_SECRET", "\"\"")
            buildConfigField("String", "NTFY_SERVER", "\"\"")
            buildConfigField("String", "NTFY_AUTH_TOKEN", "\"\"")
            buildConfigField("boolean", "CALL_RAMP_DEFAULT", "true")
        }
    }

    sourceSets {
        getByName("custom") {
            java.srcDir("src/fdroid/java")
            res.srcDir("src/fdroid/res")
            manifest.srcFile("src/fdroid/AndroidManifest.xml")
        }
        getByName("testCustom") {
            java.srcDir("src/testFdroid/java")
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file("../sosring-release.jks")
            storePassword = localProps.getProperty("STORE_PASSWORD", "")
            keyAlias = "sosring"
            keyPassword = localProps.getProperty("KEY_PASSWORD", "")
        }
        if (forkKeystore != null) {
            create("fork") {
                storeFile = forkKeystore
                storePassword = forkSigning("STORE_PASSWORD")
                keyAlias = forkSigning("KEY_ALIAS") ?: "appelsurgents"
                keyPassword = forkSigning("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            vcsInfo {
                include = false
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// The debug build type pins the debug key, which wins over a flavor's signingConfig:
// force the fork key on every "custom" variant (debug included) when it is available.
androidComponents {
    onVariants(selector().withFlavor("distribution" to "custom")) { variant ->
        android.signingConfigs.findByName("fork")?.let { variant.signingConfig.setConfig(it) }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")

    "internalImplementation"("com.google.android.gms:play-services-location:21.3.0")

    // HTTP client for ntfy
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")

    implementation("org.maplibre.gl:android-sdk:13.3.0")

    // QR code generation for security passphrase display
    implementation("com.google.zxing:core:3.5.3")

    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")

    "fdroidImplementation"("org.unifiedpush.android:connector:3.3.3")
    "customImplementation"("org.unifiedpush.android:connector:3.3.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

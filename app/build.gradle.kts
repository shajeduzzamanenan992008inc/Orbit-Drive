plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val releaseKeystorePath = System.getenv("ORBITDRIVE_KEYSTORE_PATH")
val releaseKeystorePassword = System.getenv("ORBITDRIVE_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("ORBITDRIVE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("ORBITDRIVE_KEY_PASSWORD")
val releaseKeystoreFile = releaseKeystorePath?.takeIf { it.isNotBlank() }?.let { file(it) }
val missingReleaseSigningVars = buildList {
    if (releaseKeystorePath.isNullOrBlank()) add("ORBITDRIVE_KEYSTORE_PATH")
    if (releaseKeystorePassword.isNullOrBlank()) add("ORBITDRIVE_KEYSTORE_PASSWORD")
    if (releaseKeyAlias.isNullOrBlank()) add("ORBITDRIVE_KEY_ALIAS")
    if (releaseKeyPassword.isNullOrBlank()) add("ORBITDRIVE_KEY_PASSWORD")
}
val hasValidReleaseKeystore = releaseKeystoreFile != null &&
    releaseKeystoreFile.isFile &&
    releaseKeystoreFile.length() > 0L
val hasCompleteReleaseSigning = missingReleaseSigningVars.isEmpty() && hasValidReleaseKeystore

android {
    namespace = "ai.orbitdrive.agent"
    compileSdk = 36

    // Opt-in screen-control build flag (default false = Play-safe, no AccessibilityService or restricted permissions).
    // Explicitly opt in with: ./gradlew :app:assembleDebug -Porbitdrive.enableScreenControl=true
    val enableScreenControl = providers.gradleProperty("orbitdrive.enableScreenControl")
        .orNull?.equals("true", ignoreCase = true) == true

    defaultConfig {
        applicationId = "ai.orbitdrive"
        minSdk = 26
        targetSdk = 36
        versionCode = 70
        versionName = "4.6.3"

        // Google Play compliant defaults (bundled native runtime, opt-in screen control only)
        buildConfigField("boolean", "ALLOW_DYNAMIC_SO_DOWNLOAD", "false")
        buildConfigField("boolean", "ENABLE_SCREEN_CONTROL", enableScreenControl.toString())

        // Universal 64-bit + 32-bit Android support (arm64-v8a, armeabi-v7a, x86_64, x86)
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        }

        testInstrumentationRunner = "ai.orbitdrive.agent.DeviceProbe"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            if (hasCompleteReleaseSigning) {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Production release builds MUST NEVER fall back to debug signing.
            signingConfig = if (hasCompleteReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debugConfig")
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
        disable += "AutoboxingStateCreation"
    }

    // Android 15+ 16 KB page-size ZIP alignment readiness for Google Play publishing
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // Separate, explicitly authorized screen-control manifest overlay (NEVER merged in default Play-safe builds).
    if (enableScreenControl) {
        sourceSets {
            getByName("debug").manifest.srcFile("src/sideload/AndroidManifest.xml")
            getByName("release").manifest.srcFile("src/sideload/AndroidManifest.xml")
            getByName("debug").assets.srcDir("src/sideload/assets")
            getByName("release").assets.srcDir("src/sideload/assets")
        }
    }
}

gradle.taskGraph.whenReady {
    val signingRequiredTasks = setOf(
        "assembleRelease",
        "bundleRelease",
        "packageRelease",
        "packageReleaseBundle",
        "signReleaseBundle",
        "validateSigningRelease",
    )
    val requestedReleasePackaging = allTasks.any { task ->
        task.project.path == project.path && task.name in signingRequiredTasks
    }
    if (requestedReleasePackaging && !hasCompleteReleaseSigning) {
        val details = buildList {
            if (missingReleaseSigningVars.isNotEmpty()) {
                add("missing env vars: ${missingReleaseSigningVars.joinToString(", ")}")
            }
            if (!releaseKeystorePath.isNullOrBlank() && !hasValidReleaseKeystore) {
                add("ORBITDRIVE_KEYSTORE_PATH does not point to an existing non-empty file")
            }
        }.joinToString("; ")
        throw GradleException(
            "Production release signing is not configured ($details). " +
                "Refusing to fall back to debug signing. Configure production upload keystore env vars, " +
                "or run :app:assembleDebug for an explicitly named debug/test build."
        )
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.01.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // On-device AI Brain (Google AI Edge LiteRT-LM — same engine as AntiGem's On-device agent!)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.0")

    // On-device $0 offline background removal & bilingual OCR (Latin + Devanagari)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("com.google.guava:guava:33.8.0-jre")
    testImplementation("org.bouncycastle:bcprov-jdk18on:1.87")
    testImplementation("androidx.test:core:1.6.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

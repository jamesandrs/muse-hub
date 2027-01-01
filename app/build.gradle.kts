plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

kotlin { jvmToolchain(21) }

android {
    namespace = "com.bidunnn.musehub"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.bidunnn.musehub"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-alpha.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += "arm64-v8a" }
    }

    val ksPath = System.getenv("ANDROID_KEYSTORE_PATH")
    val ksPass = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    val kAlias = System.getenv("ANDROID_KEY_ALIAS")
    val kPass  = System.getenv("ANDROID_KEY_PASSWORD")
    val hasSigning = !ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() &&
        !kAlias.isNullOrBlank() && !kPass.isNullOrBlank()

    signingConfigs {
        if (hasSigning) {
            // Shared CI identity for debug + release: stable installs across CI artifacts.
            // Secrets come from GitHub Actions env in CI, or local env for manual builds.
            // V4 intentionally not enabled (only V1+V2+V3 requested).
            create("cicd") {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
            if (hasSigning) signingConfig = signingConfigs.getByName("cicd")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasSigning) signingConfig = signingConfigs.getByName("cicd")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*")
        jniLibs.excludes += setOf("**/libwg.so", "**/libwg-quick.so")
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:security"))
    implementation(project(":core:ui"))
    implementation(project(":core:network-vpn"))
    implementation(project(":core:webview-engine"))
    implementation(project(":core:automation"))
    implementation(project(":core:backup"))

    implementation(project(":feature:hub"))
    implementation(project(":feature:workspace"))
    implementation(project(":feature:queue"))
    implementation(project(":feature:network"))
    implementation(project(":feature:spoof"))
    implementation(project(":feature:vault"))
    implementation(project(":feature:more"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    testImplementation(libs.junit)
}

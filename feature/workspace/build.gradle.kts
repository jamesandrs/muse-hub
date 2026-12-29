plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

kotlin { jvmToolchain(21) }

android {
    namespace = "com.bidunnn.musehub.feature.workspace"
    compileSdk = 36
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
}

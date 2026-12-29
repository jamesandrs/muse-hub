plugins {
    alias(libs.plugins.android.library)
}

kotlin { jvmToolchain(21) }

android {
    namespace = "com.bidunnn.musehub.core.webviewengine"
    compileSdk = 37
    defaultConfig { minSdk = 29 }
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}

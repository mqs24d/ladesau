plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "de.ladesau.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "de.ladesau.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Der einzige Ort, der alle Bausteine kennt und zusammensteckt.
dependencies {
    implementation(project(":source-ocpdb"))
    implementation(project(":source-tariffs"))
    implementation(project(":presentation"))
    implementation(project(":ui-phone"))
    implementation(project(":ui-car"))
    implementation(libs.androidx.core)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

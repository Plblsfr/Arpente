plugins {
    alias(libs.plugins.android.test)
}

android {
    namespace = "fr.plbls.arpente.e2e"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    targetProjectPath = ":app"

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    experimentalProperties["android.experimental.self-instrumenting"] = true
}

dependencies {
    implementation(project(":moteur"))
    implementation(project(":simulateur"))
    implementation(libs.test.runner)
    implementation(libs.test.junit)
    implementation(libs.uiautomator)
}

plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
}

/** Drives the installed app from outside, like a person: the app and its accessibility service run untouched. */
android {
    namespace = "com.socialreset.journeys"
    compileSdk = 35
    targetProjectPath = ":app"
    // In its own process. Otherwise Android stops the app for the test and switches its service off.
    experimentalProperties["android.experimental.self-instrumenting"] = true

    defaultConfig {
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
}

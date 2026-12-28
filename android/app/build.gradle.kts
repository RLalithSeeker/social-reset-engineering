import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/** From `-Pname=value`, or from local.properties, which git ignores. */
val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
fun setting(name: String): String? = providers.gradleProperty(name).orNull ?: local.getProperty(name)?.takeIf { it.isNotBlank() }

/** Where release builds look for the relay: `relayHost=relay.example.org`. Without it, everything about friends is left out. */
val relayHost = setting("relayHost")

android {
    namespace = "com.socialreset.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.socialreset.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "2.4.0-test5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Relay base URL. Overridden per build type; never a secret.
        buildConfigField("String", "RELAY_BASE_URL", "\"http://localhost:8099\"")
        buildConfigField("String", "RELAY_WS_URL", "\"ws://localhost:8099\"")
        buildConfigField("boolean", "FRIENDS", "true")
        // The Firebase project that may wake phones. These are in every copy of an app that uses one; they are no secret.
        for ((field, name) in listOf(
            "FCM_PROJECT_ID" to "fcmProjectId", "FCM_APP_ID" to "fcmAppId", "FCM_API_KEY" to "fcmApiKey", "FCM_SENDER_ID" to "fcmSenderId",
        )) buildConfigField("String", field, "\"${setting(name).orEmpty()}\"")
    }

    signingConfigs {
        // The real key lives outside the repository. Losing it means no more updates for anybody who installed the app.
        System.getenv("SR_KEYSTORE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("SR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SR_KEY_ALIAS") ?: "social-reset"
                keyPassword = System.getenv("SR_KEY_PASSWORD") ?: System.getenv("SR_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // localhost reaches the computer after `adb reverse tcp:8099 tcp:8099`, on emulators and real phones alike.
        }
        release {
            isMinifyEnabled = true
            // The debug key is good enough to hand a build to a friend. Google Play refuses it.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "RELAY_BASE_URL", "\"https://${relayHost ?: "relay.invalid"}\"")
            buildConfigField("String", "RELAY_WS_URL", "\"wss://${relayHost ?: "relay.invalid"}\"")
            buildConfigField("boolean", "FRIENDS", "${relayHost != null}")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // Nothing in the app reads these; they only tell build tools and debuggers about the libraries.
        resources.excludes += listOf("/META-INF/*.version", "/META-INF/version-control-info.textproto", "/DebugProbesKt.bin", "/kotlin-tooling-metadata.json")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.tink.android)
    implementation(libs.zxing.core)
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.view)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.room.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

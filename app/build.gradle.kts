plugins {
    id("com.android.application")
}

android {
    namespace = "app.driveauth"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.driveauth"
        minSdk = 30
        targetSdk = 37
        versionCode = 2
        versionName = "0.1.0"
    }

    signingConfigs {
        // A fixed debug key kept in the repository so every CI build installs over the previous one.
        // It protects nothing; release builds will use a separate secret key.
        getByName("debug") {
            storeFile = file("driveauth-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // Bouncy Castle (via Kadb) ships the same notice files in several jars.
        resources.merges += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Wireless-debugging pairing and ADB shell to the phone itself (Apache-2.0)
    implementation("com.flyfishxu:kadb:2.1.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    // Access to hidden framework APIs needed for the car desktop (Apache-2.0)
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
    testImplementation("junit:junit:4.13.2")
}

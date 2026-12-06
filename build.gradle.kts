buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Kadb is built with Kotlin 2.4; the Kotlin bundled in AGP 9 cannot read its metadata, so pin KGP here.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}

plugins {
    id("com.android.application") version "9.4.1" apply false
}

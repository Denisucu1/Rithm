// Standalone build for android/sensors (feat/sensors).
//
// The Android Gradle root in android/ belongs to Person 1. This build lets :sensors compile and
// test on its own and hosts the demo app. It writes nothing outside android/sensors/: the
// contract sources of android/core and the version catalog are only read. Plugin versions below
// match android/gradle/libs.versions.toml.
//
// Usage (from android/sensors/standalone):  ./gradlew :sensors:testDebugUnitTest
//                                          ./gradlew :demo:installDebug
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.library") version "9.4.1"
        id("com.android.application") version "9.4.1"
        id("org.jetbrains.kotlin.jvm") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
        id("com.google.devtools.ksp") version "2.3.15"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
}

rootProject.name = "ritm-sensors-standalone"

include(":core")
project(":core").projectDir = file("core-shim")

include(":sensors")
project(":sensors").projectDir = file("..")

// Small app for testing :sensors on a phone before android/app exists. Not part of the product.
include(":demo")

// Standalone build for android/sensors (feat/sensors).
//
// The Android Gradle root in android/ belongs to Person 1 and may not exist yet on this branch.
// This build lets :sensors compile and test on its own. It writes nothing outside
// android/sensors/: the contract sources of android/core are only read (see core-shim/).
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
        id("com.android.library") version "9.5.3"
        id("com.android.application") version "9.5.3"
        id("org.jetbrains.kotlin.jvm") version "2.5.0"
        id("org.jetbrains.kotlin.plugin.compose") version "2.5.0"
        id("com.google.devtools.ksp") version "2.3.15"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ritm-sensors-standalone"

include(":core")
project(":core").projectDir = file("core-shim")

include(":sensors")
project(":sensors").projectDir = file("..")

// Small app for testing :sensors on a phone before android/app exists. Not part of the product.
include(":demo")

// Root build file for the Ritm Android project (owner: Person 1, see AGENTS.md).
buildscript {
    dependencies {
        // AGP 9 ships built-in Kotlin support; pin the Kotlin Gradle plugin to the version used by
        // the Compose and serialization compiler plugins below.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

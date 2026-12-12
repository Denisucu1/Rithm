// Stand-in for :core in the standalone build only. It compiles the frozen contract files
// (android/core/src/main/kotlin/app/ritm/core/contract/) in place, read-only. The real :core
// module (Person 1) replaces this as soon as the Android Gradle root is on main.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

sourceSets {
    main {
        kotlin.srcDir("../../../core/src/main/kotlin/app/ritm/core/contract")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Keep build output inside android/sensors/ so nothing is written under android/core/.
layout.buildDirectory.set(file("build"))

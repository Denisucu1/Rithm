// android/sensors: passive sensing library (Person 2, branch feat/sensors).
//
// Plugin ids are declared without versions: the versions come from the Android Gradle root
// (android/settings.gradle.kts, owned by Person 1) or, until that lands, from the standalone
// build in android/sensors/standalone/.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// FakeSensorRepository reads the contract fixture itself, so it never drifts from docs/.
// Only docs/examples/metrics_sample.json is copied into a generated assets folder (ritm/).
abstract class CopyFixtureAssets : DefaultTask() {
    @get:InputFile
    abstract val fixture: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile.resolve("ritm")
        target.mkdirs()
        fixture.get().asFile.copyTo(target.resolve("metrics_sample.json"), overwrite = true)
    }
}

val copyFixtures = tasks.register<CopyFixtureAssets>("copyRitmFixtures") {
    fixture.set(file("../../docs/examples/metrics_sample.json"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyFixtures, CopyFixtureAssets::outputDir)
    }
}

android {
    namespace = "app.ritm.sensors"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(project(":core"))

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("com.google.android.gms:play-services-location:21.4.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("com.networknt:json-schema-validator:1.5.9")
}

// android/sensors: passive sensing library (Person 2, branch feat/sensors).
//
// Plugin ids are declared without versions and library versions come from the shared catalog
// android/gradle/libs.versions.toml (owned by Person 1), so :sensors compiles with exactly the
// versions :app uses. The standalone build in android/sensors/standalone/ reads the same catalog.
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
    compileSdk = 37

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

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Not in the shared catalog: only :sensors uses them.
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("com.google.android.gms:play-services-location:21.4.0")

    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.json.schema.validator)
}

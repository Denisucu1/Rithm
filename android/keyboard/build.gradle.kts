plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.ritm.keyboard"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
}

dependencies {
    implementation(project(":core"))
}

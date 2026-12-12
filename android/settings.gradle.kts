pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ritm"

include(":core", ":keyboard", ":app")

// :sensors is owned by Person 2 (feat/sensors). It is included as soon as its build file exists,
// so this root works on every branch without anyone editing another person's folder.
if (file("sensors/build.gradle.kts").exists()) {
    include(":sensors")
}

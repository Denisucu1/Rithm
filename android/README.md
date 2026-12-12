# android/

Gradle multi-module Android project for the Ritm phone app.

| Module | Owner | Branch |
|---|---|---|
| `app/` | Person 1 | `feat/keyboard` |
| `core/` | Person 1 (contract files: Person 4, on `main` only) | `feat/keyboard` |
| `keyboard/` | Person 1 | `feat/keyboard` |
| `sensors/` | Person 2 | `feat/sensors` |

Gradle root files (`settings.gradle.kts`, `build.gradle.kts`, `gradle/`, wrapper) are owned by
Person 1, who merges them to `main` in the first hour via `chore/android-gradle` with all four
modules included (see `docs/contract.md` section 9). Open this folder in Android Studio.

Module dependencies: `app -> core, keyboard, sensors`; `keyboard -> core`; `sensors -> core`.
`keyboard` and `sensors` never depend on each other or on `app`.

## Build and test

Requires a full JDK 17+ (with `javac`) and the Android SDK with platform `android-37.0`.

```bash
cd android
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # once; not committed
./gradlew testDebugUnitTest      # unit tests of :core, :keyboard and :app
./gradlew :app:assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug      # on a connected device or emulator
```

Versions live in `gradle/libs.versions.toml` (AGP 9.4.1, Gradle 9.8.1, Kotlin 2.4.21, Compose BOM
2026.09.00, the newest that compiles against android-37.0). `:sensors` is included automatically
once `sensors/build.gradle.kts` exists, and `:app` then depends on it.

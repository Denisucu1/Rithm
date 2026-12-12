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

# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

### Building and Running
- `./gradlew build` - Build the entire project
- `./gradlew clean` - Clean the build directory
- `./gradlew :app:assembleDebug` - Build debug APK
- `./gradlew :app:assembleRelease` - Build release APK
- `./gradlew :app:installDebug` - Install debug APK on connected device/emulator
- `./gradlew :app:run` - Run the app on a connected device/emulator

### Testing
- `./gradlew test` - Run all unit tests
- `./gradlew :app:testDebugUnitTest` - Run debug unit tests
- `./gradlew :app:testDebugUnitTest --tests "com.noma.vrchatosc.ExampleUnitTest.addition_isCorrect"` - Run a specific unit test
- `./gradlew connectedAndroidTest` - Run instrumented tests on connected device/emulator
- `./gradlew :app:connectedAndroidTest` - Same as above

### Linting
- `./gradlew lint` - Run lint checks on all modules
- `./gradlew :app:lint` - Run lint checks on the app module

### Other Useful Tasks
- `./gradlew :app:dependencies` - View dependency tree for the app module
- `./gradlew :app:dependencyUpdates` - Check for dependency updates (if the version catalog plugin is applied)

## Project Structure

This is an Android Studio project using Kotlin and Jetpack Compose.

### Source Code
- `app/src/main/java/com/noma/vrchatosc/` - Contains the main application code
  - `MainActivity.kt` - The main activity that sets up the Compose UI
  - `ui/theme/` - Contains theming files (`Theme.kt`, `Color.kt`, `Type.kt`)
- `app/src/main/res/` - Android resources
  - `values/` - Strings, colors, themes
  - `drawable/` - Icons and drawables
  - `mipmap/` - Launcher icons
  - `xml/` - Backup and data extraction rules
- `app/src/test/java/` - Unit tests (JUnit)
- `app/src/androidTest/java/` - Instrumented tests (using Compose Test and Espresso)

### Architecture
- Single Activity architecture using Jetpack Compose
- The UI is defined composably in `MainActivity.kt`
- Theme is defined using Material3 with custom colors and typography
- The app targets Android SDK 34 (min) and 36 (target)

### Dependencies
- Uses Gradle Version Catalog (`gradle/libs.versions.toml`) for dependency management
- Core dependencies include:
  - AndroidX Activity Compose
  - Jetpack Compose Material3, UI, UI Graphics, UI Tooling Preview
  - AndroidX Core KTX
  - AndroidX Lifecycle Runtime KTX
  - JUnit for testing
  - Jetpack Compose BOM for testing
  - Espresso and JUnit for instrumented tests

### Development Notes
- The app uses Edge-to-Edge enabling (`enableEdgeToEdge()`) in the activity
- The UI uses a Scaffold with a simple greeting text
- Preview composables are available for quick UI iteration in Android Studio

# Android defaults

These apply to every Android app. If a project has its own CLAUDE.md, that file wins.

## How to work with me
- Tell me everything before you start: what you will build, the flow, the files or modules, and anything you need from me. Then wait for my OK.
- If I say "just tell me", only explain. Do not change any file.
- Use short answers and simple words.
- Do not ask me about config. Use what is written here.

## No tests
- Do not write or run unit tests, UI tests or any other tests.
- Do not start an emulator or install on my phone.
- Only check that the code compiles. Tell me what was not checked.

## New app setup
- Copy the build setup from `D:/Monis/Work/AndroidCode/MadeWithAI/MadeWithClaude/BaseTemplate`: `build-logic/`, `gradle/`, `gradlew`, `gradlew.bat`, `gradle.properties`, `build.gradle.kts`, `.editorconfig`, `.gitignore`.
- Never change BaseTemplate itself unless I ask.
- Rename the plugin prefix `ih.` to a short name for the new app.
- Set `<prefix>.basePackage` and `<prefix>.applicationId` in `gradle.properties`.
- Set `rootProject.name` and the module list in `settings.gradle.kts`.
- Remove libraries the app does not use from `libs.versions.toml`.
- `local.properties`: `sdk.dir=D\:\\AndroidSdk`. API keys and client IDs also go here, never in code.

## Kotlin and Gradle config
BaseTemplate's `gradle/libs.versions.toml` is the source of truth. If it differs from this table, use the file.

| Item | Version |
|---|---|
| compileSdk / targetSdk | 35 |
| minSdk | 26 |
| Java / JVM target | 17 |
| Gradle | 8.11.1 |
| Android Gradle Plugin | 8.9.0 |
| Kotlin | 2.1.20 |
| KSP | 2.1.20-2.0.1 |
| Hilt | 2.57.1 |
| Compose BOM | 2025.09.01 |
| Navigation Compose | 2.9.5 |
| Lifecycle | 2.9.4 |
| Room | 2.8.1 |
| DataStore | 1.1.7 |
| Retrofit / OkHttp | 3.0.0 / 5.1.0 |
| Coroutines | 1.10.2 |
| Kotlinx Serialization | 1.9.0 |
| Coil | 3.3.0 |

- Gradle files use Kotlin DSL (`.gradle.kts`) and the version catalog. No versions inside module files.
- Shared build config lives in `build-logic` plugins: `android.application`, `android.library`, `android.feature`, `android.compose`, `android.hilt`, `android.room`, `jvm.library`, `kotlin.serialization`.
- Do not upgrade versions unless I ask.

## App structure
- Kotlin, Jetpack Compose and Material 3. No XML layouts.
- Modules: `:app`, `:core:*`, `:feature:*`.
- Features depend only on `core:data`, `core:designsystem` and `core:model`. A feature never depends on another feature.
- `core:model` is pure Kotlin.
- Source folder is `src/main/kotlin`.
- Each screen has a Screen (stateless), a ViewModel (`@HiltViewModel`, `StateFlow`) and a UiState.
- Flow: Screen -> ViewModel -> Repository -> network or database.
- Format: ktlint official style, 4 spaces, 120 characters per line.

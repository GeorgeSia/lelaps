# Lelaps — instructions for Claude

Android anti-scam + privacy app. Kotlin, Compose, Android 10+ (minSdk 29, targetSdk 36, compileSdk 37). Google Play only.

## Read first
- `plan.md`: product plan (features F1–F29).
- `development-steps.md`: phases and steps. Work in this order. Mark progress in `docs/progress.md`.

## Environment (must)
- Every shell: `source /c/Users/giorg/lelaps-env/env.sh` before `./gradlew`, `adb`, `emulator`.
- Never change system `PATH`/`JAVA_HOME`, `~/.gradle`, `~/.android`, the old SDK, or Android Studio 4.2. Details: `docs/dev-env.md`.

## Commands
- Build: `./gradlew assembleDebug`
- Check: `./gradlew ktlintCheck lintDebug test`
- Format: `./gradlew ktlintFormat`
- One module: `./gradlew :core:link:test`
- Emulator UI tests: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest` (emulator running; the serial keeps the real phone out). Debug and release use different keys: uninstall a release build from the emulator first. CI runs them on API 34.

## Module rules
- `core/common`, `core/lists`, `core/link`, `core/text`, `core/rules`: pure Kotlin (JVM). No Android imports. Put logic here when possible: fast tests.
- `core/ui`, `core/data`, `core/alerts`: Android libraries shared by features.
- `feature/*`: one feature area each. Features never depend on other features.
- `app`: navigation, DI wiring, Android services/receivers that join features.
- Build config lives in `build-logic/convention` plugins: `lelaps.jvm.library`, `lelaps.android.library`, `lelaps.android.compose`, `lelaps.hilt`. Versions only in `gradle/libs.versions.toml`.

## Code patterns
- Package = `eu.lelaps.<module path>`, e.g. `eu.lelaps.core.link`.
- Errors: return `Outcome<T>` (`core/common`). No exceptions across module borders. Never swallow errors silently; log with `Log` from `core/common` (no user data: no numbers, message text, URLs with paths, emails).
- Coroutines: inject `DispatcherProvider`; never hard-code `Dispatchers.IO` in logic.
- Tests: JUnit4 + MockK + Turbine; Robolectric for Android units. Test names in backticks: `` `blocks parent domain` ``. Emulator tests (`androidTest`) use camelCase names: Android 10 does not allow spaces in method names.
- TDD: write test first, then code. 1 commit per step, Conventional Commits.

## Product rules
- No user data leaves the phone unless listed in `development-steps.md` §2.
- UI text: Greek + English string resources only. No technical words ("DNS", "VPN", "hash") in normal screens.
- Every alert: one level (SAFE / CAUTION / DANGER) + one clear action.
- Never call the app an "ad blocker" in UI or store text.

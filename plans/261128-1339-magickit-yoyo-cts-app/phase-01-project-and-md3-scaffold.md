# Phase 1: Project & MD3 Design Scaffold

## Context

- Workspace: `d:\Dev\MagicKit` (currently empty except `plans/`).
- Environment verified: OpenJDK 17, `ANDROID_HOME=C:\Users\hongducdev\AppData\Local\Android\Sdk`, `platforms/android-35`, `build-tools/35.0.0`, no NDK.
- UI kit source: `C:\Users\hongducdev\.agents\skills\md3-design\scripts\install_essentials_ui.py` and `references/integration-checklist.md`.

## Requirements

- Create a clean Gradle Kotlin DSL Android project (`settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, Gradle wrapper).
- Application ID & namespace: `labs.hongducdev.magickit`; App name: `MagicKit`.
- SDK config: `compileSdk = 35`, `minSdk = 30` (Android 11+ required for Wireless Debugging TLS), `targetSdk = 35`.
- Configure repositories: `google()`, `mavenCentral()`, and `maven("https://jitpack.io")` for `libadb-android`.
- Add dependencies: Compose BOM, `androidx.compose.material3:material3` (`>= 1.4.0-alpha08` for Expressive APIs), `material-icons-extended`, `activity-compose`, `foundation`, `kotlinx-coroutines-android`, `datastore-preferences`, `com.github.MuntashirAkon:libadb-android:3.1.1`, `org.conscrypt:conscrypt-android:2.5.3`, and JUnit 4 for unit tests.
- Run `python C:\Users\hongducdev\.agents\skills\md3-design\scripts\install_essentials_ui.py --module app --package labs.hongducdev.magickit --app-name MagicKit` to install the `sameerasw/essentials` UI kit (theme, Google Sans Flex font, 24dp grouped cards, pull-title header, floating pill toolbar, pager shell, haptics).
- Wire `MainActivity` with `enableEdgeToEdge()`, `MagicKitTheme`, and `EssentialsAppShell`, plus `VIBRATE` and `POST_NOTIFICATIONS` / `INTERNET` permissions in `AndroidManifest.xml`.

## Files to Create

- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`
- `app/build.gradle.kts`, `app/proguard-rules.pro`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/values/strings.xml`, `app/src/main/res/values/themes.xml`
- `app/src/main/java/labs/hongducdev/magickit/MainActivity.kt`
- `app/src/main/java/labs/hongducdev/magickit/ui/**` + `app/src/main/res/font/**` (via `install_essentials_ui.py`)

## Todo Checklist

- [ ] Initialize Gradle wrapper and root Kotlin DSL build files with version catalog.
- [ ] Configure `app/build.gradle.kts` with Compose, Material3 Expressive, `libadb-android:3.1.1`, and `conscrypt-android:2.5.3`.
- [ ] Run `install_essentials_ui.py --dry-run` then install into `app` for `labs.hongducdev.magickit` (`MagicKit`).
- [ ] Wire `MainActivity.kt` with `enableEdgeToEdge()`, `MagicKitTheme`, and `EssentialsAppShell` placeholder tabs.
- [ ] Add SIL Open Font License notice for Google Sans Flex.
- [ ] Build debug APK (`.\gradlew.bat assembleDebug`) and install/launch on connected Honor Magic7 Pro (`PTP-AN10`).

## Success Criteria

- `.\gradlew.bat assembleDebug` exits 0 with zero missing dependency errors (including JitPack `libadb-android`).
- App installs and launches on `PTP-AN10` showing the pitch-black `MagicKit` Material 3 Expressive shell with Google Sans Flex font and floating pill toolbar.

## Risks & Mitigations

- **JitPack resolution flake or AGP/Compose version mismatch:** Pin tested compatible AGP 8.7.x + Kotlin 2.1.x + Material3 `1.4.0-alpha08` (or latest 1.4.x alpha/beta) and verify with `assembleDebug` before Phase 2.

# ONEVIEW — Native Build Status (Milestone 1.3)

Last updated: **2026-12-29**

## Genuine Status Summary

| Check | Status | Evidence |
| :--- | :--- | :--- |
| Source & resource audit | **PASSED** (`Static review completed`) | All Kotlin files, `AndroidManifest.xml`, adaptive icons, `values/*.xml`, and Gradle scripts verified; no `INTERNET`, `MANAGE_EXTERNAL_STORAGE`, or legacy `kotlin.android`/`kapt` plugins. |
| Gradle Wrapper | **PASSED** (genuine files committed) | `android/gradlew` (8,656 B), `android/gradlew.bat` (2,848 B), `android/gradle/wrapper/gradle-wrapper.jar` (48,462 B, SHA-256 `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`), `gradle-wrapper.properties` pinned to Gradle `9.6.0` (dist SHA-256 `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`). Previously verified via `./gradlew --version` and `./gradlew projects` (`BUILD SUCCESSFUL`). |
| Dependency & metadata resolution | **PASSED** (`Dependency resolution verified`) | Verified POM and `.module` metadata on `dl.google.com` and `repo1.maven.org`. Note: `ksp:2.3.15` embeds `kotlin-stdlib:2.3.20` while `agp:9.5.0` bundles KGP `2.2.10`; KSP `2.2.10-2.0.2` failed AGP 9 `kotlin.sourceSets` validation. |
| Persistent CI configuration | **PASSED** (config only — not triggered) | `.github/workflows/android-ci.yml` validates wrapper, installs JDK 17 + SDK 36, compiles `:app:compileDebugKotlin`, builds `:app:assembleDebug`, runs `:app:testDebugUnitTest` + `:app:lintDebug`, verifies offline manifest, and uploads APK + logs + reports. |
| Local sandbox compilation (`:app:compileDebugKotlin` / `:app:assembleDebug`) | **BLOCKED** | Sandbox is ephemeral gVisor (`overlay` `/` and `/tmp`), has no `.git`, no `gh`, no preinstalled JDK/SDK/Gradle (`ERROR: JAVA_HOME is not set`), and resets `/tmp` whenever a long KSP command times out. |
| Unit tests (`:app:testDebugUnitTest`) | **BLOCKED** | 3 JVM test suites implemented (`FormatRegistryTest`, `SignatureSnifferTest`, `TextStreamDecoderTest`); not executed yet. |
| Android Lint (`:app:lintDebug`) | **BLOCKED** | Not executed yet. |
| Debug APK artifact | **BLOCKED** | Not generated yet. |
| Emulator / physical-device runtime & intent tests | **BLOCKED** | No Android emulator, device, or `adb` available in this environment. |

## Why This Sandbox Cannot Run Autonomous Android CI Yet
- Workspace is **not** a Git repository (no `.git` directory or remote).
- No GitHub CLI (`gh`), token, Docker, Podman, Nix, or `apt-get` is installed.
- Both `/` and `/tmp` are ephemeral overlay mounts with no preinstalled JDK or Android SDK.

## Single Action Needed to Enable Autonomous CI Builds
Connect/sync this project to a GitHub repository using the AI Studio **GitHub** panel. Once linked, `.github/workflows/android-ci.yml` runs automatically on push (or via `workflow_dispatch`) on persistent `ubuntu-latest` runners with full logs, unit test XML/HTML, lint reports, and downloadable `app-debug.apk`.

# ONEVIEW — Dependencies & Engine Research

All Android dependency POMs and Gradle `.module` metadata were directly verified against `https://dl.google.com/dl/android/maven2/` and `https://repo1.maven.org/maven2/` on **2026-12-28** (`Dependency resolution verified`).

## Android Build Tooling Alignment Note (Milestone 1.2 Fix)
Inspection of `com.android.tools.build:gradle:9.5.0` `.module` metadata showed that AGP `9.5.0` requires **Gradle 9.6.0**, bundles built-in **Kotlin 2.2.10** (`org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.10`), and constrains **KSP** to `2.2.10-2.0.2`. In Milestone 1.2, `libs.versions.toml` was realigned from `kotlin 2.5.0` / `ksp 2.3.15` / `coil 3.7.0` (which required Kotlin `2.5.0` metadata) to exact binary-compatible versions so Gradle sync and Kotlin compilation align cleanly.

## Android Runtime & Build Dependencies (`/android/gradle/libs.versions.toml`)

| Dependency | Version | Purpose | License | Verification Notes |
| :--- | :--- | :--- | :--- | :--- |
| Gradle Wrapper Target | `9.6.0` | Build runner | Apache-2.0 | Genuine wrapper committed (`gradle-wrapper.jar` SHA-256 `497c8c2a...`, dist SHA-256 `bbaeb2fe...`) |
| Android Gradle Plugin | `9.5.0` | Build system (built-in Kotlin 2.2.10) | Apache-2.0 | HTTP 200 POM + `.module` verified; do NOT apply `org.jetbrains.kotlin.android` |
| Kotlin (Compose/Serialization plugins) | `2.2.10` | Compose compiler + serialization | Apache-2.0 | HTTP 200 POM verified; matches AGP 9.5.0 KGP |
| KSP | `2.3.15` | Annotation processing (Room) | Apache-2.0 | **Verified passing** `:app:compileDebugKotlin` (including Room KSP) in GitHub Actions run `#52571739273` |
| Jetpack Compose BOM | `2026.04.01` | UI toolkit alignment (`material3:1.4.0`, `material-icons-extended:1.7.8`) | Apache-2.0 | HTTP 200 POM + `.module` + `minCompileSdk <= 35` verified |
| `androidx.core:core-ktx` | `1.18.0` | Kotlin Android extensions | Apache-2.0 | `minCompileSdk=36` verified (pinned from `1.20.0`, which required `37`) |
| `androidx.core:core-splashscreen` | `1.2.0` | Instant splash screen API | Apache-2.0 | `minCompileSdk=35` verified |
| `androidx.activity:activity-compose` | `1.13.1` | Edge-to-edge & SAF launchers | Apache-2.0 | `minCompileSdk=36` verified (declares `core-ktx:1.18.0`) |
| `androidx.lifecycle:lifecycle-*-compose` | `2.10.0` | Lifecycle-aware state collection | Apache-2.0 | `minCompileSdk=35` verified (pinned from `2.11.1`, which required `37`) |
| `androidx.navigation:navigation-compose` | `2.9.8` | Navigation support | Apache-2.0 | `minCompileSdk=35` verified (pinned from `2.10.2`, which required `37`) |
| `org.tukaani:xz` + `commons-compress` | see catalog | 7-Zip, TAR, AR, CPIO, ARJ and compressed streams | 0BSD / Apache-2.0 | Exercised by unit tests |
| `org.videolan.android:libvlc-all` | `3.6.5` | Audio and video Android cannot decode | LGPL-2.1-or-later | Exercised on the Android 14 emulator. The licence notice and a link to the source are shown under Settings > Open-source licences (`assets/third_party_notices.txt`); update them together with the version. |
| `io.github.awxkee:jxl-coder` | `2.6.1` | JPEG XL pictures | Apache-2.0 / BSD-3-Clause | Native code for four processor types |
| `com.healthmarketscience.jackcess:jackcess` | `4.0.8` | Access databases | Apache-2.0 | Brings `commons-lang3` and `commons-logging` |
| `com.pff:java-libpst` | `0.9.3` | Outlook data files | Apache-2.0 | |
| `com.github.luben:zstd-jni` (`@aar`) | `1.5.7-6` | Zstandard archives | BSD-2-Clause | `1.5.7-29` needs `compileSdk 37` |
| `androidx.room:room-*` | `2.8.5` | Local DB (recents/favorites/pos) | Apache-2.0 | HTTP 200 POM + `.module` verified; KSP compiler |
| `androidx.datastore:datastore-preferences` | `1.3.0` | Theme & reading settings | Apache-2.0 | HTTP 200 POM + `.module` verified |
| `kotlinx-coroutines-android` / `-test` | `1.10.2` | Background I/O & unit test dispatchers | Apache-2.0 | HTTP 200 `.module` verified (Kotlin `2.1.0` stdlib floor) |
| `kotlinx-serialization-json` | `1.9.0` | Structured metadata | Apache-2.0 | HTTP 200 POM + `.module` verified (Kotlin `2.2.0` stdlib) |
| `io.coil-kt.coil3:coil-compose` | `3.3.0` | Local image decoding | Apache-2.0 | HTTP 200 `.module` verified (Kotlin `2.2.0` stdlib; `3.7.0` rejected due to Kotlin `2.5.0` metadata) |
| `junit:junit` | `4.13.2` | JVM unit testing | EPL-1.0 | HTTP 200 POM verified (`testImplementation`) |

## Web Companion Dependencies (`/package.json`)

| Dependency | Version | Purpose | License |
| :--- | :--- | :--- | :--- |
| `react` / `react-dom` | `^19.0.1` | UI framework | MIT |
| `tailwindcss` / `@tailwindcss/vite` | `^4.3.3` | Utility styling + `@custom-variant dark` | MIT |
| `lucide-react` | `^0.546.0` | Clean outline icons | ISC |
| `pdfjs-dist` | `^6.5.438` | Real offline PDF rendering (bundled local worker) | Apache-2.0 |
| `jszip` | `^3.10.2` | Real ZIP/CBZ entry inspection | MIT / GPLv3 dual |

## Document Engine Feasibility Comparison

| Domain | Candidate | Offline? | Android Embed | License | Decision |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **PDF** | `android.graphics.pdf.PdfRenderer` | Yes | Native API 21+ (password API 35+) | Android SDK | **Selected (Milestone 1)** |
| **PDF** | `androidx.pdf` (`PdfViewerFragment`) | Yes | API 31 + SDK ext 13+ | Apache-2.0 | Planned upgrade for search/selection |
| **Office** | Collabora / LibreOfficeKit | Yes | Very high complexity (NDK `.so` binaries, large APK) | MPL-2.0 | Staged recommendation (Phase 6) |
| **Office** | ONLYOFFICE mobile WebView | Partial/Web bundle | Medium (`WebView` wrapper) | AGPLv3 / Commercial | Evaluated alternative (Phase 6) |
| **Office** | Apache POI | Yes | Poor UI story (headless Java API, high memory, XML parser conflicts) | Apache-2.0 | Not suitable as a visual viewer alone |
| **eBooks** | Readium Kotlin Toolkit (`3.4.0`) | Yes | Maven Central (`org.readium.kotlin-toolkit`) | BSD-3-Clause | **Selected for Phase 8** |

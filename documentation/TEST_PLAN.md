# ONEVIEW — Test Plan & Verification Matrix

Strict status labels: `Implemented`, `Static review completed`, `Dependency resolution verified`, `Compiled`, `Unit tested`, `Instrumentation tested`, `Emulator tested`, `Physical-device tested`, `Pending verification`, `Blocked`, `N/A`.

## Feature & Platform Verification Matrix

| Test | Web | Android | Notes / Evidence |
| :--- | :--- | :--- | :--- |
| Dependency & Gradle alignment | `Compiled` (M1.1) | `Dependency resolution verified` | Verified all POMs & Kotlin `.module` metadata on Google Maven / Maven Central; Gradle `9.6.0` + AGP `9.5.0`. |
| Home UI | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | Phone bottom bar, Tablet rail, Desktop drawer; contextual row menu added. |
| Files UI | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | Category filters, sort, list/grid toggle, contextual row menu. |
| Saved UI | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | Bookmark persistence in Room DB (`observeAll`). |
| Settings UI | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | Theme (System/Dark/Light), Accent, reading position, clear recents/temp cache. |
| Dark / Light / System mode | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | Preserves white PDF page canvas in Dark mode. |
| Mobile layout | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | `< 600dp` compact layout with `NavigationBar` and horizontal category row. |
| PDF opening (`sample.pdf`) | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | `PdfDocumentEngine` (aspect-safe scaling, `pageCount <= 0` guard, API 35+ password support). |
| Encrypted PDF handling | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | Password prompt on API 35+; honest OS requirement notice on API < 35. |
| TXT / BOM opening (`sample.txt`) | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | `TextStreamDecoder` unit tests written (`TextStreamDecoderTest.kt`). |
| Markdown / CSV / JSON / XML | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | Opened via `TextDocumentEngine` with line search, wrap toggle, and truncation banner. |
| Image opening (`sample.png`, `.bmp`) | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | `ImageDocumentEngine` + Coil `3.3.0`; zoom, pan, rotate, fit. |
| Magic-byte sniffing (`sample_misnamed_pdf.bin`) | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | Pure JVM tests in `SignatureSnifferTest.kt`. |
| Unsupported DOCX (`unsupported_sample.docx`) | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | Honest Level 0 fallback with preserved filename, MIME, and details dialog. |
| Corrupt PDF (`corrupt.pdf`) | `Compiled` · `Pending verification` | `Implemented` · `Blocked` | Honest `CorruptedDocument` fallback with preserved metadata. |
| External `ACTION_VIEW` / `ACTION_SEND` / `SEND_MULTIPLE` | N/A | `Implemented` · `Blocked` | `AndroidManifest.xml` filters + `MainActivity` `ClipData` fallback; skips Home cleanly. |
| Expired permission recovery | `Implemented` (IDB) | `Implemented` · `Blocked` | `ViewerScreen` offers `Open file again` and `Remove from history`. |
| Rotation & process recreation | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | `rememberSaveable` in `OneViewNavHost`. |
| Offline operation | `Compiled` · `Pending verification` | `Static review completed` · `Blocked` | Zero `INTERNET` and zero `MANAGE_EXTERNAL_STORAGE` permissions. |

## Unit Test Suites (`/android/app/src/test/kotlin/com/oneview/app/`)
- `FormatRegistryTest.kt` — PDF Level 1, `application/octet-stream` rejection, OOXML/ODF/EPUB Level 0 checks, MIME charset parameter normalization.
- `SignatureSnifferTest.kt` — `%PDF-`, PNG, JPEG, GIF, WEBP, BMP, ZIP (`PK`), OLE2 sniffing; misnamed `.bin` PDF resolution; OOXML/EPUB container disambiguation.
- `TextStreamDecoderTest.kt` — UTF-8 BOM stripping, UTF-16 LE BOM decoding, exact character-limit truncation flag.
- **Execution status:** `Implemented` · `Blocked` locally (requires JDK 17 / Gradle `9.6.0` in CI or Android Studio).

## Safe Test Document Bundle (`/test-samples/`)
Push `/test-samples/` to an Android device or emulator (see `/documentation/NATIVE_BUILD_GUIDE.md`):
- `sample.pdf` — Valid minimal 1-page PDF
- `sample_misnamed_pdf.bin` — Valid PDF header inside `.bin` extension
- `corrupt.pdf` — Truncated invalid PDF body
- `sample.txt`, `sample.md`, `sample.csv`, `sample.json`, `sample.xml`
- `sample.png`, `sample.bmp`
- `unsupported_sample.docx` — Valid minimal OOXML ZIP package for Level 0 verification

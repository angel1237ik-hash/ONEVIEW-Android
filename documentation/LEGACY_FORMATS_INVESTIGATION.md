# ONEVIEW — Legacy Binary Formats & Archive Investigation (Milestone 3)

Last updated: **2026-12-29**

This document evaluates whether legacy binary Office (`.doc`, `.xls`, `.ppt`) and proprietary/compressed archives (`.rar`, `.7z`) can be added safely and offline to ONEVIEW without destabilizing the current **19.3 MB** APK or adding unsafe licenses.

| Format | Current Status | Best Offline Candidate | License | Android Compatibility | Est. APK Impact | Safety & Risk | Recommendation |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`.7z` (7-Zip)** | Level 0 (detected) | `org.apache.commons:commons-compress` `SevenZFile` (+ `org.tukaani:xz` for LZMA/LZMA2) | **Apache-2.0** (permissive, commercial-safe) | Requires `minSdk >= 24` (`SeekableByteChannel`); ONEVIEW is `minSdk 26` ✅ | ~1.2 MB | Requires copying stream to bounded temp file (`SeekableByteChannel`) + strict entry/byte caps (Zip-Bomb/Zip-Slip). | **Best next candidate** (Milestone 4, low risk, pure Java, clean license). |
| **`.rar` (RAR4 / RAR5)** | Level 0 (detected) | `com.github.junrar:junrar` (RAR4 only; newer forks/native unrar needed for RAR5) or native RARLAB UnRAR | **UnRAR License** (not OSI/Apache/GPL; forbids compression algorithm reuse & competing archivers) | Pure Java (RAR4) or NDK C++ (RAR5) | ~0.5–1.5 MB | License terms require bundling full UnRAR notice; older `junrar` lacks RAR5 support. | **Defer until legal/RAR5 review** — keep Level 0 external handoff for now. |
| **`.doc` / `.xls` / `.ppt` (OLE2 97–2003)** | Level 0 (detected) | **LibreOfficeKit** (full rendering) vs **Apache POI Scratchpad** (text extraction only) | **MPL-2.0** (LibreOfficeKit) / **Apache-2.0** (POI) | LibreOfficeKit needs heavy NDK C++ cross-compile; POI pulls AWT/desktop deps that break on Android without major trimming | **+80–230 MB** (LibreOfficeKit) / **+25–45 MB** (POI) | High binary complexity, security surface, and huge APK bloat (+4× to +12× current 19.3 MB size). | **Keep Level 0** unless an optional downloadable module / Play Feature Delivery is planned later. |

## Summary Recommendation
1. **Milestone 4 (Safe & High-Value):** Add read-only offline **`.7z` archive browsing** using Apache Commons Compress (`SevenZFile`, Apache-2.0) + XZ decoder inside a bounded temporary file with the same Zip-Slip/size caps already protecting ZIP/TAR.
2. **Keep Honest Level 0 Boundaries for Now:** Continue detecting `.doc`, `.xls`, `.ppt`, `.rar` cleanly by magic bytes (`OLE2`, `Rar!`), showing honest unsupported messages and handing off cleanly to installed apps — never fake rendering or inflate the APK by 80–230 MB unexpectedly.

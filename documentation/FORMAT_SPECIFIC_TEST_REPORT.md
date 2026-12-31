# ONEVIEW Android — Format-Specific Test Report

**Date:** 2026-12-31  
**Execution Status:** **NOT EXECUTED IN THIS CONTAINER** (no JDK/Gradle/ADB available)

## Environment Reality

| Tool | Status in Container |
|---|---|
| `java` / `javac` | Not installed |
| `gradle` / Android SDK | Not installed |
| `adb` / Android emulator | Not installed |
| `gh` CLI / `.git` remote | Not present (`/app/applet` is not a git repo) |
| `python3` static lexer | Available — executed across all `59` `.kt` files (`main` + `test`) |

## Static Verification Actually Executed

1. **Custom Kotlin-aware lexer balance check across all 59 `.kt` files (`main` + `test`):**
   - **Result:** `0` failures after fixing 3 real syntax bugs caught during inspection (`""""` raw string terminators in `OfficeParsers.kt` and `StructuredTreeAndOverhaulTest.kt`, and 6-element `List` destructuring in `StructuredParsers.kt`).
2. **Import & icon reference trap scan across all modified engines and viewer files:**
   - **Result:** `0` duplicate imports, `0` missing `Icons.Outlined.*` / `Icons.AutoMirrored.Outlined.*` imports, `0` missing Compose foundation/runtime/material3 imports for checked symbols, `0` bad `calculateZoom(event)` / `calculatePan(event)` calls.
3. **Excel 1900-epoch date formula cross-check (`python3`):**
   - `date(1899, 12, 30) + timedelta(days=45658) == 2025-01-01` (matches `StructuredTreeAndOverhaulTest.xlsxParsesStylesNumberFormatsFormulasAndMergeCells`).

## New JVM Regression Test Suite Added (Pending Execution)

**File:** `android/app/src/test/kotlin/com/oneview/app/StructuredTreeAndOverhaulTest.kt` (8 `@Test` methods)

| Test Method | Validates | Status |
|---|---|---|
| `jsonTreeParsesExpandsSearchesAndDetectsKinds` | JSON tree root collapse, depth-1 expansion, `JsonValueKind` classification, auto-expand search | Written — **Pending Gradle** |
| `jsonTreeReturnsFailureOnMalformedSyntax` | Graceful `Result.failure` on broken JSON syntax | Written — **Pending Gradle** |
| `xmlTreeParsesNamespacesAttributesXPathsAndBlocksXxe` | Namespace URI, attributes, XPath generation, search, XXE DTD rejection | Written — **Pending Gradle** |
| `markdownRendersCodeLanguageHeaderAndSafeInlineDataImagesOnly` | `.ov-code-lang` header, `data:image/` allowed, remote `https://` image blocked | Written — **Pending Gradle** |
| `rtfAppliesColorTableFontSizesAndImmediateParagraphAlignment` | `\colortbl`/`\cf1`, `\fs32`, immediate `\qc` & `\qr` paragraph alignment | Written — **Pending Gradle** |
| `wrapOfflineHtmlSupportsLightSepiaAndDarkReaderThemes` | Sepia (`#F8F1E3`), Light (`#FFFFFF`), `max-width: 720px` CSS | Written — **Pending Gradle** |
| `docxPreservesHeaderFooterAlignmentColorsSizesShadingAndColspan` | `word/header1.xml`, `word/footer1.xml`, `w:jc`, `w:color`, `w:sz`, `w:shd`, `w:gridSpan` | Written — **Pending Gradle** |
| `xlsxParsesStylesNumberFormatsFormulasAndMergeCells` | `xl/styles.xml`, `25%`, `2025-01-01`, `$1,234.50`, `=SUM(D2:E2)`, `colSpan=3` | Written — **Pending Gradle** |
| `pptxExtractsAspectRatioBackgroundColorSubtitleAndParagraphVsBullets` | `4:3` `sldSz`, `#0F172A` `bg`, `#38BDF8` run color, `<p>` vs `<ul>` | Written — **Pending Gradle** |

## Pre-Existing Test Suites Retained (Unmodified)

All 11 existing JVM test suites remain intact:
`EpubParserTest.kt`, `FilenameAndEdgeCaseTest.kt`, `FormatRegistryTest.kt`, `OfficeParsersTest.kt`, `PdfRenderMathTest.kt`, `QaRegressionTest.kt`, `RealFixturesIntegrationTest.kt`, `SafeZipAndXmlTest.kt`, `SignatureSnifferTest.kt`, `StructuredParsersTest.kt`, `TextStreamDecoderTest.kt`.

## Command to Verify Once Pushed / On Local JDK

```bash
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug
```

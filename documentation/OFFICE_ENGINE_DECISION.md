# ONEVIEW — Office Engine Decision Record (Phase 6 Research)

**Status:** Research & recommendation only — no Office rendering dependency added in Milestone 1.1.

## Evaluation Criteria & Candidate Matrix

| Criterion | Collabora / LibreOfficeKit (Android) | ONLYOFFICE (Mobile WebView Integration) | Apache POI / Docx4j | Conversion-Based Preview (Server) | Lightweight Format-Specific Parsers |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Standalone app vs embeddable SDK** | Embeddable via JNI/LOK C++ core (same core as Collabora Office Android) | WebView canvas bundle (mobile editors available; server edition is separate) | Embeddable JVM library (headless — **no UI renderer**) | Requires remote conversion server | Embeddable per format |
| **Offline operation** | **Yes** — 100% on-device | Possible with bundled local web assets (web-runtime core) | Yes (data parsing only) | **No** — requires network & breaks privacy promise | Yes |
| **Licensing / commercial use** | **MPL-2.0** (copyleft per-file; commercial distribution allowed with notices/source for modified MPL files) | **AGPLv3** (open-source requires sharing app source) or **Commercial license** | **Apache-2.0** | Server infra + third-party SLA | Varies (MIT/Apache/BSD) |
| **Build complexity** | **Very high** (Android NDK cross-compilation of massive C++ tree) | Medium (local JS/HTML bundle inside hardened `WebView`) | Medium (Android StAX/XML exclusions, shading, OOM risk) | Low client complexity, high backend ops | Low–Medium per format |
| **Native binaries / APK size** | **Very large** (~80–150+ MB per ABI `.so` bundle) | Medium–Large (JS editor assets + fonts) | ~10–25 MB JARs (plus custom renderer) | Small APK | Small (~1–5 MB per parser) |
| **Memory usage** | High (desktop engine tiled renderer) | Moderate–High (Chromium WebView heap) | High for large XLSX/PPTX DOMs | Low client memory | Low |
| **DOCX / XLSX / PPTX fidelity** | **Very high** (closest offline parity to desktop Office) | **Very high** | Low (data extraction only unless you build a layout engine) | High (depends on LibreOffice/etc. server) | Low–Medium (often breaks tables, charts, pagination) |
| **ODT / ODS / ODP support** | **Native** | Limited compared to OOXML | No (OOXML/OLE2 only) | High via LibreOffice | Separate parsers needed |
| **Viewing & editing** | Viewing + full editing | Viewing + full editing | Programmatic read/write only | Viewing (PDF output) | Viewing / basic text only |
| **Security considerations** | Disable macros & external links; isolate native process | Must disable unrestricted JS bridges & remote resource loading | XXE / zip-bomb protection required | **Unacceptable privacy risk** for offline-first sensitive docs | Sanitize HTML/XML/ZIP |
| **Maintenance burden** | Very high (syncing NDK builds with upstream LibreOffice) | Medium | Medium | High (server cost, uptime, abuse) | High (maintaining many partial renderers) |

## Honest Recommendation for ONEVIEW
1. **Do NOT use Apache POI or Docx4j as the visual Office viewer** — they are headless document APIs, not mobile layout renderers, and building a reliable Word/Excel/PowerPoint renderer on top of them would take years while breaking complex formatting.
2. **Do NOT use a remote conversion server** — it violates ONEVIEW's offline-first privacy requirement and requires internet access.
3. **Recommended Phase 6 path (staged):**
   - Keep `OfficeEngineBoundary` at **Level 0** until the native Android foundation is compiled and verified on physical devices.
   - **Primary long-term offline candidate:** **Collabora / LibreOfficeKit (MPL-2.0)** packaged as an optional ABI-split build or dynamic feature module (`:office_engine`) so the core ONEVIEW APK stays lightweight (~10–20 MB) for users who don't need Office editing, while delivering true 100% offline DOCX/XLSX/PPTX/ODT/ODS/ODP fidelity without AGPLv3 restrictions.
   - **Commercial alternative:** Evaluate **ONLYOFFICE mobile commercial licensing** only if a paid distribution model is planned and avoiding NDK LibreOfficeKit maintenance justifies the license cost.
   - **Interim lightweight win (optional later):** Evaluate pure-Kotlin CSV/TSV table rendering (already live in web companion) before tackling full XLSX/DOCX/PPTX.

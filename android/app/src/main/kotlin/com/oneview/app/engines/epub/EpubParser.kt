package com.oneview.app.engines.epub

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.attrLocal
import com.oneview.app.core.io.SafeXmlParser.childElements
import com.oneview.app.core.io.SafeXmlParser.descendantsByLocalName
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.structured.StructuredParsers
import java.io.InputStream
import java.util.Base64

data class EpubTocItem(
    val title: String,
    val chapterIndex: Int
)

data class EpubChapter(
    val index: Int,
    val title: String,
    val entryPath: String,
    val bodyHtml: String
)

data class EpubBook(
    val title: String,
    val author: String?,
    val language: String?,
    val publisher: String?,
    val chapters: List<EpubChapter>,
    val toc: List<EpubTocItem>,
    val isDrmProtected: Boolean = false
)

class EpubDrmException(message: String) : SecurityException(message)

/**
 * Pure JVM-testable offline EPUB 2 & EPUB 3 parser supporting:
 * - META-INF/container.xml → OPF package discovery
 * - DRM / encryption.xml detection (allows font obfuscation, blocks encrypted chapters)
 * - EPUB 3 NAV and EPUB 2 NCX Table of Contents
 * - Safe Zip-Slip-checked local image inlining as base64 data URIs
 * - Sanitized XHTML body extraction
 */
object EpubParser {

    private const val MAX_INLINE_IMAGE_BYTES = 2 * 1024 * 1024
    private val ALLOWED_IMAGE_MIMES = setOf("image/png", "image/jpeg", "image/gif", "image/webp", "image/svg+xml")

    fun parse(input: InputStream, fallbackTitle: String = "EPUB Book"): EpubBook {
        val entries = SafeZipReader.readZipEntriesFromStream(
            input = input,
            filter = { path ->
                val lower = path.lowercase()
                lower == "mimetype" ||
                    lower.startsWith("meta-inf/") ||
                    lower.endsWith(".opf") ||
                    lower.endsWith(".ncx") ||
                    lower.endsWith(".xhtml") ||
                    lower.endsWith(".html") ||
                    lower.endsWith(".htm") ||
                    lower.endsWith(".xml") ||
                    lower.endsWith(".png") ||
                    lower.endsWith(".jpg") ||
                    lower.endsWith(".jpeg") ||
                    lower.endsWith(".gif") ||
                    lower.endsWith(".webp") ||
                    lower.endsWith(".svg")
            },
            maxEntryBytes = 8L * 1024L * 1024L,
            maxTotalBytes = 48L * 1024L * 1024L,
            optional = SafeZipReader::isImagePath,
            maxOptionalEntryBytes = MAX_INLINE_IMAGE_BYTES.toLong()
        )

        // Check DRM (skip standard font obfuscation)
        val encBytes = entries.entries.firstOrNull { it.key.equals("META-INF/encryption.xml", ignoreCase = true) }?.value
        if (encBytes != null) {
            val isDrm = detectContentEncryption(encBytes)
            if (isDrm) {
                throw EpubDrmException("This EPUB is protected with DRM encryption and cannot be opened in ONEVIEW.")
            }
        }

        val containerBytes = entries.entries.firstOrNull { it.key.equals("META-INF/container.xml", ignoreCase = true) }?.value
            ?: throw IllegalArgumentException("Invalid EPUB: missing META-INF/container.xml")

        val containerDoc = SafeXmlParser.parse(containerBytes)
        val rootfile = containerDoc.documentElement.descendantsByLocalName("rootfile").firstOrNull()
            ?: throw IllegalArgumentException("Invalid EPUB: missing rootfile in container.xml")
        val opfPathRaw = rootfile.attrLocal("full-path")?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Invalid EPUB: missing OPF full-path")
        val opfPath = SafeZipReader.sanitizeEntryPath(opfPathRaw)

        val opfBytes = findEntryIgnoreCase(entries, opfPath)
            ?: throw IllegalArgumentException("Invalid EPUB: missing OPF package at $opfPath")
        val opfDoc = SafeXmlParser.parse(opfBytes)
        val pkgEl = opfDoc.documentElement

        val metadataEl = pkgEl.firstChildLocal("metadata")
        val bookTitle = metadataEl?.descendantsByLocalName("title")?.firstOrNull()?.textContent?.trim()?.ifBlank { null } ?: fallbackTitle
        val author = metadataEl?.descendantsByLocalName("creator")?.firstOrNull()?.textContent?.trim()?.ifBlank { null }
        val language = metadataEl?.descendantsByLocalName("language")?.firstOrNull()?.textContent?.trim()?.ifBlank { null }
        val publisher = metadataEl?.descendantsByLocalName("publisher")?.firstOrNull()?.textContent?.trim()?.ifBlank { null }

        data class ManifestItem(val id: String, val path: String, val mediaType: String, val properties: String)
        val manifest = LinkedHashMap<String, ManifestItem>()
        pkgEl.firstChildLocal("manifest")?.childElements("item")?.forEach { item ->
            val id = item.attrLocal("id") ?: return@forEach
            val href = item.attrLocal("href") ?: return@forEach
            val mime = item.attrLocal("media-type") ?: SafeZipReader.guessMimeFromPath(href)
            val props = item.attrLocal("properties") ?: ""
            val resolved = runCatching { SafeZipReader.resolveRelativePath(opfPath, href) }.getOrNull() ?: return@forEach
            manifest[id] = ManifestItem(id, resolved, mime.lowercase(), props.lowercase())
        }

        val spineEl = pkgEl.firstChildLocal("spine")
            ?: throw IllegalArgumentException("Invalid EPUB: missing spine")
        val spineIds = spineEl.childElements("itemref").mapNotNull { it.attrLocal("idref") }
        if (spineIds.isEmpty()) {
            throw IllegalArgumentException("Invalid EPUB: spine contains no chapters")
        }

        val pathToChapterIdx = LinkedHashMap<String, Int>()
        val rawChapters = mutableListOf<Pair<String, ManifestItem>>()
        spineIds.forEach { id ->
            val item = manifest[id] ?: return@forEach
            if (item.path !in pathToChapterIdx) {
                pathToChapterIdx[item.path] = rawChapters.size
                rawChapters.add(item.id to item)
            }
        }

        // Parse TOC from EPUB 3 NAV first, falling back to EPUB 2 NCX
        val tocTitleByChapterIdx = LinkedHashMap<Int, String>()
        val toc = mutableListOf<EpubTocItem>()
        val navItem = manifest.values.firstOrNull { it.properties.split(Regex("\\s+")).contains("nav") }
        if (navItem != null) {
            findEntryIgnoreCase(entries, navItem.path)?.let { navBytes ->
                parseNavToc(navBytes, navItem.path, pathToChapterIdx, toc, tocTitleByChapterIdx)
            }
        }
        if (toc.isEmpty()) {
            val ncxId = spineEl.attrLocal("toc")
            val ncxItem = (ncxId?.let { manifest[it] }) ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
            if (ncxItem != null) {
                findEntryIgnoreCase(entries, ncxItem.path)?.let { ncxBytes ->
                    parseNcxToc(ncxBytes, ncxItem.path, pathToChapterIdx, toc, tocTitleByChapterIdx)
                }
            }
        }

        // Build chapter bodies with sanitized HTML and inlined local images
        val chapters = rawChapters.mapIndexed { idx, (_, item) ->
            val chapterBytes = findEntryIgnoreCase(entries, item.path)
            val body = if (chapterBytes != null) {
                extractSanitizedChapterBody(
                    rawXhtml = chapterBytes.toString(Charsets.UTF_8),
                    chapterPath = item.path,
                    entries = entries
                )
            } else {
                "<p>(Chapter file missing inside EPUB container)</p>"
            }
            val title = tocTitleByChapterIdx[idx]
                ?: extractTitleFromXhtml(chapterBytes?.toString(Charsets.UTF_8) ?: "")
                ?: "Chapter ${idx + 1}"
            EpubChapter(index = idx, title = title, entryPath = item.path, bodyHtml = body)
        }

        val finalToc = if (toc.isNotEmpty()) toc else chapters.map { EpubTocItem(it.title, it.index) }

        return EpubBook(
            title = bookTitle,
            author = author,
            language = language,
            publisher = publisher,
            chapters = chapters,
            toc = finalToc
        )
    }

    private fun detectContentEncryption(encBytes: ByteArray): Boolean {
        val doc = runCatching { SafeXmlParser.parse(encBytes) }.getOrNull() ?: return false
        val encDataList = doc.documentElement.descendantsByLocalName("EncryptedData")
        for (ed in encDataList) {
            val method = ed.descendantsByLocalName("EncryptionMethod").firstOrNull()?.attrLocal("Algorithm").orEmpty()
            val isFontObf = method.contains("font-obfuscation", ignoreCase = true) ||
                method.contains("idpf.org/2008/embedding", ignoreCase = true) ||
                method.contains("ns.adobe.com/pdf/enc#RC", ignoreCase = true)
            if (!isFontObf) return true
        }
        return false
    }

    private fun parseNavToc(
        bytes: ByteArray,
        navPath: String,
        pathToIdx: Map<String, Int>,
        toc: MutableList<EpubTocItem>,
        titles: MutableMap<Int, String>
    ) {
        val doc = runCatching { SafeXmlParser.parse(bytes) }.getOrNull() ?: return
        val anchors = doc.documentElement.descendantsByLocalName("nav")
            .firstOrNull { nav ->
                val type = nav.attrLocal("type") ?: ""
                type.isEmpty() || type.contains("toc", ignoreCase = true)
            }
            ?.descendantsByLocalName("a")
            ?: return
        for (a in anchors) {
            val href = a.attrLocal("href") ?: continue
            val label = a.textContent?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val resolved = runCatching { SafeZipReader.resolveRelativePath(navPath, href) }.getOrNull() ?: continue
            val idx = pathToIdx.entries.firstOrNull { it.key.equals(resolved, ignoreCase = true) }?.value ?: continue
            toc.add(EpubTocItem(label, idx))
            titles.putIfAbsent(idx, label)
        }
    }

    private fun parseNcxToc(
        bytes: ByteArray,
        ncxPath: String,
        pathToIdx: Map<String, Int>,
        toc: MutableList<EpubTocItem>,
        titles: MutableMap<Int, String>
    ) {
        val doc = runCatching { SafeXmlParser.parse(bytes) }.getOrNull() ?: return
        val navPoints = doc.documentElement.descendantsByLocalName("navPoint")
        for (np in navPoints) {
            val label = np.firstChildLocal("navLabel")?.firstChildLocal("text")?.textContent?.trim()
                ?.takeIf { it.isNotEmpty() } ?: continue
            val src = np.firstChildLocal("content")?.attrLocal("src") ?: continue
            val resolved = runCatching { SafeZipReader.resolveRelativePath(ncxPath, src) }.getOrNull() ?: continue
            val idx = pathToIdx.entries.firstOrNull { it.key.equals(resolved, ignoreCase = true) }?.value ?: continue
            toc.add(EpubTocItem(label, idx))
            titles.putIfAbsent(idx, label)
        }
    }

    private fun extractTitleFromXhtml(raw: String): String? {
        val h1 = Regex("""<h[1-2]\b[^>]*>(.*?)</h[1-2]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(raw)?.groupValues?.get(1)
        val cleaned = h1?.replace(Regex("<[^>]+>"), "")
            ?.replace("&amp;", "&")
            ?.replace("&lt;", "<")
            ?.replace("&gt;", ">")
            ?.replace("&quot;", "\"")
            ?.replace("&#39;", "'")
            ?.replace("&nbsp;", " ")
            ?.trim()
        return cleaned?.takeIf { it.isNotEmpty() && it.length <= 120 }
    }

    private fun extractSanitizedChapterBody(
        rawXhtml: String,
        chapterPath: String,
        entries: Map<String, ByteArray>
    ): String {
        val bodyMatch = Regex("""<body\b[^>]*>(.*?)</body>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(rawXhtml)
        var body = bodyMatch?.groupValues?.get(1) ?: rawXhtml
        // Inline local images safely as base64 data URIs
        // (<img src> plus the SVG <image xlink:href> wrapper most EPUB covers use)
        body = Regex("""(<(?:img\b[^>]*\bsrc|image\b[^>]*\bhref)\s*=\s*["'])([^"']+)(["'])""", RegexOption.IGNORE_CASE).replace(body) { m ->
            val src = m.groupValues[2]
            if (src.startsWith("data:")) return@replace m.value
            val resolved = runCatching { SafeZipReader.resolveRelativePath(chapterPath, src) }.getOrNull()
                ?: return@replace "${m.groupValues[1]}#blocked${m.groupValues[3]}"
            val imgBytes = findEntryIgnoreCase(entries, resolved)
            val mime = SafeZipReader.guessMimeFromPath(resolved)
            if (imgBytes != null && imgBytes.size <= MAX_INLINE_IMAGE_BYTES && mime in ALLOWED_IMAGE_MIMES) {
                val b64 = Base64.getEncoder().encodeToString(imgBytes)
                "${m.groupValues[1]}data:$mime;base64,$b64${m.groupValues[3]}"
            } else {
                "${m.groupValues[1]}#missing${m.groupValues[3]}"
            }
        }
        return StructuredParsers.sanitizeHtmlForOfflineView(body)
    }

    private fun findEntryIgnoreCase(entries: Map<String, ByteArray>, path: String): ByteArray? =
        entries[path] ?: entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value
}

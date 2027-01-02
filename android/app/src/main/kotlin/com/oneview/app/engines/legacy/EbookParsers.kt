package com.oneview.app.engines.legacy

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.engines.office.OfficeEncryptedException
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayOutputStream

/** FictionBook (.fb2) and unprotected Kindle/Mobipocket (.mobi, .azw, .azw3, .prc) books. */
object EbookParsers {

    private const val MAX_TEXT_BYTES = 6 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024

    fun parseFb2(bytes: ByteArray): ParsedOfficeDocument.RichHtml {
        val declared = Regex("encoding=[\"']([\\w-]+)").find(String(bytes.slice(0, 200), Charsets.ISO_8859_1))?.groupValues?.get(1)
        val charset = declared?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
        val xml = if (charset == Charsets.UTF_8) bytes else String(bytes, charset).toByteArray()
        val root = SafeXmlParser.parse(xml).documentElement
        require(root.name() == "FictionBook") { "Not a FictionBook file" }
        var budget = MAX_IMAGE_BYTES
        val images = root.elements().filter { it.name() == "binary" }.associate { el ->
            el.getAttribute("id") to (el.getAttribute("content-type") to el.textContent.filterNot { it.isWhitespace() })
        }
        fun render(node: Node, out: StringBuilder, depth: Int) {
            if (node.nodeType == Node.TEXT_NODE) { out.append(escapeHtml(node.nodeValue.orEmpty())); return }
            if (node !is Element) return
            val tag = when (node.name()) {
                "p", "subtitle", "text-author" -> "p"
                "v" -> "div"
                "title" -> { out.append("<h${(depth + 1).coerceIn(2, 5)}>"); node.elements().forEachIndexed { i, p -> if (i > 0) out.append("<br>"); p.kids().forEach { render(it, out, depth) } }; out.append("</h${(depth + 1).coerceIn(2, 5)}>"); return }
                "emphasis" -> "i"; "strong" -> "b"; "strikethrough" -> "s"; "sub" -> "sub"; "sup" -> "sup"; "code" -> "code"
                "epigraph", "cite", "poem" -> "blockquote"
                "table" -> "table"; "tr" -> "tr"; "td" -> "td"; "th" -> "th"
                "empty-line" -> { out.append("<br>"); return }
                "image" -> {
                    val id = (0 until node.attributes.length).map { node.attributes.item(it) }.firstOrNull { it.nodeName.endsWith("href") }?.nodeValue?.removePrefix("#")
                    images[id]?.let { (mime, data) -> if (mime.startsWith("image/") && data.length < budget && data.all { c -> c.isLetterOrDigit() || c in "+/=" }) { budget -= data.length; out.append("<img src=\"data:${escapeHtml(mime)};base64,$data\" alt=\"\">") } }
                    return
                }
                else -> null
            }
            tag?.let { out.append("<$it>") }
            node.kids().forEach { render(it, out, if (node.name() == "section") depth + 1 else depth) }
            tag?.let { out.append("</$it>") }
        }
        val html = StringBuilder()
        root.descendant("title-info")?.let { info ->
            info.descendant("book-title")?.let { html.append("<h1>").append(escapeHtml(it.textContent.trim())).append("</h1>") }
            info.elements().filter { it.name() == "author" }.joinToString(", ") { a -> a.elements().filter { it.name().endsWith("name") }.joinToString(" ") { it.textContent.trim() } }
                .takeIf { it.isNotBlank() }?.let { html.append("<p><i>").append(escapeHtml(it)).append("</i></p>") }
            info.descendant("coverpage")?.let { render(it, html, 1) }
        }
        root.elements().filter { it.name() == "body" }.forEach { render(it, html, 1) }
        return ParsedOfficeDocument.RichHtml("FB2", "FictionBook e-book: text, chapters and pictures.", html.toString())
    }

    private fun Element.name() = localName ?: tagName.substringAfter(':')
    private fun Node.kids() = (0 until childNodes.length).map { childNodes.item(it) }
    private fun Element.elements() = kids().filterIsInstance<Element>()
    private fun Element.descendant(tag: String): Element? = elements().firstNotNullOfOrNull { if (it.name() == tag) it else it.descendant(tag) }

    private fun ByteArray.be16(at: Int) = (u8(at) shl 8) or u8(at + 1)
    private fun ByteArray.be32(at: Int) = (be16(at) shl 16) or be16(at + 2)

    fun parseMobi(data: ByteArray): ParsedOfficeDocument.RichHtml {
        val count = data.be16(76)
        val offsets = IntArray(count + 1) { if (it < count) data.be32(78 + it * 8) else data.size }
        fun record(i: Int) = if (i in 0 until count) data.slice(offsets[i], offsets[i + 1] - offsets[i]) else ByteArray(0)
        val head = record(0)
        val compression = head.be16(0)
        if (head.be16(12) != 0) throw OfficeEncryptedException("This Kindle book is protected by DRM and can only be read in its own app.")
        require(compression == 1 || compression == 2) { "This Kindle book uses an unsupported compression method" }
        val isMobi = String(head.slice(16, 4), Charsets.ISO_8859_1) == "MOBI"
        val charset = if (isMobi && head.be32(28) == 65001) Charsets.UTF_8 else WINDOWS_1252
        val firstImage = if (isMobi) head.be32(108) else 0
        val extraFlags = if (isMobi && head.be32(20) >= 228) head.be16(242) else 0

        val text = ByteArrayOutputStream()
        for (i in 1..head.be16(8)) {
            val raw = withoutTrailers(record(i), extraFlags)
            text.write(if (compression == 2) palmDoc(raw) else raw)
            if (text.size() > MAX_TEXT_BYTES) break
        }
        var html = text.toString(charset.name())
        if (!html.contains('<')) html = html.split('\n').joinToString("") { "<p>${escapeHtml(it)}</p>" }
        var budget = MAX_IMAGE_BYTES
        html = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE).replace(html) { m ->
            val index = Regex("recindex=[\"']?(\\d+)", RegexOption.IGNORE_CASE).find(m.value)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("kindle:embed:([0-9A-V]+)", RegexOption.IGNORE_CASE).find(m.value)?.groupValues?.get(1)?.toIntOrNull(32)
            val image = index?.let { record(firstImage + it - 1) } ?: ByteArray(0)
            if (image.isEmpty() || image.size > budget) "" else inlineImage(image, 0, image.size)?.also { budget -= image.size }.orEmpty()
        }.replace(Regex("<mbp:pagebreak[^>]*>", RegexOption.IGNORE_CASE), "<hr>")
        val body = Regex("</?(?:html|head|body|guide|mbp:\\w+|reference)\\b[^>]*>", RegexOption.IGNORE_CASE).replace(html, "")
        val title = if (isMobi) String(head.slice(head.be32(84), head.be32(88).coerceIn(0, 500)), charset) else ""
        return ParsedOfficeDocument.RichHtml(
            "MOBI",
            "Kindle/Mobipocket e-book: text and pictures${if (title.isBlank()) "" else " of “$title”"}. DRM-protected books cannot be opened.",
            StructuredParsers.sanitizeHtmlForOfflineView(body)
        )
    }

    /** Records can end with index data whose size is stored backwards in the last bytes. */
    private fun withoutTrailers(record: ByteArray, flags: Int): ByteArray {
        var end = record.size
        for (bit in 15 downTo 1) {
            if (flags shr bit and 1 == 0) continue
            var size = 0
            for (i in 0 until 4) {
                val b = record.u8(end - 1 - i)
                size = size or ((b and 0x7F) shl (7 * i))
                if (b and 0x80 != 0) break
            }
            end -= size
        }
        if (flags and 1 != 0) end -= (record.u8(end - 1) and 3) + 1
        return record.slice(0, end.coerceAtLeast(0))
    }

    internal fun palmDoc(input: ByteArray): ByteArray {
        var out = ByteArray(8192)
        var size = 0
        fun put(b: Int) {
            if (size == out.size) out = out.copyOf(size * 2)
            out[size++] = b.toByte()
        }
        var at = 0
        while (at < input.size) {
            val c = input.u8(at++)
            when {
                c in 1..8 -> repeat(c) { put(input.u8(at++)) }
                c < 0x80 -> put(c)
                c >= 0xC0 -> { put(0x20); put(c xor 0x80) }
                else -> {
                    val pair = ((c shl 8) or input.u8(at++)) and 0x3FFF
                    val distance = pair shr 3
                    if (distance in 1..size) repeat((pair and 7) + 3) { put(out[size - distance].toInt()) }
                }
            }
        }
        return out.copyOf(size)
    }
}

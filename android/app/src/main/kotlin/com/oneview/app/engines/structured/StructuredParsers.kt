package com.oneview.app.engines.structured

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.ByteArrayOutputStream
import java.io.StringWriter
import java.nio.charset.Charset
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import com.oneview.app.core.io.SafeXmlParser

data class ParsedTableData(
    val sheetName: String,
    val rows: List<List<String>>,
    val maxColumns: Int,
    val isTruncated: Boolean,
    val delimiterLabel: String = ",",
    val cellMeta: Map<Pair<Int, Int>, SpreadsheetCellMeta> = emptyMap(),
    val frozenRows: Int = 1,
    val frozenCols: Int = 0
)

data class FormattedResult(
    val content: String,
    val warning: String? = null
)

/**
 * Pure JVM-testable offline parsers, formatters, and HTML sanitizers for:
 * Markdown, CSV/TSV, JSON, XML, RTF, HTML, and SVG.
 */
object StructuredParsers {

    fun escapeHtml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (c in raw) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /**
     * Defense-in-depth HTML sanitizer for offline WebView rendering.
     * Strips script/iframe/object/embed/applet/form/base/meta-refresh elements,
     * removes inline event handlers (on*), and neutralizes javascript:/vbscript:/file: URLs.
     * Note: WebView itself also runs with JavaScript disabled, file access disabled,
     * and network loads blocked.
     */
    fun sanitizeHtmlForOfflineView(rawHtml: String): String {
        var html = rawHtml
        // Remove dangerous container elements with content
        val containerTags = listOf("script", "iframe", "object", "embed", "applet", "noscript", "base", "form")
        for (tag in containerTags) {
            html = Regex("""<$tag\b[^>]*>.*?</$tag>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .replace(html, "")
            html = Regex("""<$tag\b[^>]*/>""", RegexOption.IGNORE_CASE).replace(html, "")
            html = Regex("""<$tag\b[^>]*>""", RegexOption.IGNORE_CASE).replace(html, "")
        }
        // Remove meta refresh / CSP overrides
        html = Regex("""<meta\b[^>]*http-equiv\s*=\s*["']?(?:refresh|content-security-policy)["']?[^>]*>""", RegexOption.IGNORE_CASE)
            .replace(html, "")
        // Remove inline event handler attributes including slash-separated forms (<img/onerror=...>)
        html = stripEventHandlers(html)
        // Remove dangerous URI schemes in href / src / xlink:href / action / poster
        html = Regex("""(\b(?:href|src|xlink:href|action|poster)\s*=\s*["']?)\s*(?:javascript|vbscript|file):[^"'\s>]*""", RegexOption.IGNORE_CASE)
            .replace(html, "$1#blocked")
        return html
    }

    private val EVENT_HANDLER_REGEX =
        Regex("""(?:\s|/|["'])on[a-z]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""", RegexOption.IGNORE_CASE)

    /**
     * Removes on* attributes inside tags only, so visible text such as "set online = yes" survives.
     */
    private fun stripEventHandlers(markup: String): String {
        val out = StringBuilder(markup.length)
        var i = 0
        while (i < markup.length) {
            val open = markup.indexOf('<', i)
            if (open < 0) break
            out.append(markup, i, open)
            val startsTag = open + 1 < markup.length && markup[open + 1].isLetter()
            val end = if (startsTag) findTagEnd(markup, open + 1) else open + 1
            val piece = markup.substring(open, end)
            out.append(
                if (startsTag) {
                    EVENT_HANDLER_REGEX.replace(piece) { m ->
                        // Keep the closing quote of the previous attribute when there was no space.
                        if (m.value[0] == '"' || m.value[0] == '\'') "${m.value[0]} " else " "
                    }
                } else piece
            )
            i = end
        }
        if (i < markup.length) out.append(markup, i, markup.length)
        return out.toString()
    }

    /** Index just past the '>' closing a tag; quotes only count after '=', as in an HTML tokenizer. */
    private fun findTagEnd(markup: String, from: Int): Int {
        var i = from
        var nameLength = 0
        var sawSpaceAfterName = false
        while (i < markup.length) {
            val c = markup[i]
            when {
                c == '>' -> return i + 1
                c == '/' -> nameLength = 0
                c.isWhitespace() -> sawSpaceAfterName = nameLength > 0
                c == '=' && nameLength > 0 -> {
                    i++
                    while (i < markup.length && markup[i].isWhitespace()) i++
                    if (i >= markup.length) return markup.length
                    val quote = markup[i]
                    if (quote == '"' || quote == '\'') {
                        val close = markup.indexOf(quote, i + 1)
                        if (close < 0) return markup.length
                        i = close
                    } else {
                        while (i < markup.length && !markup[i].isWhitespace() && markup[i] != '>') i++
                        i--
                    }
                    nameLength = 0
                    sawSpaceAfterName = false
                }
                else -> {
                    nameLength = if (sawSpaceAfterName) 1 else nameLength + 1
                    sawSpaceAfterName = false
                }
            }
            i++
        }
        return markup.length
    }

    /**
     * Defense-in-depth SVG sanitizer: strips <script>, <foreignObject>, <iframe>, <embed>, <object>,
     * unclosed dangerous tags, on* handlers, and external links.
     */
    fun sanitizeSvgForOfflineView(rawSvg: String): String {
        var svg = rawSvg
        for (tag in listOf("script", "foreignObject", "iframe", "embed", "object")) {
            svg = Regex("""<$tag\b[^>]*>.*?</$tag>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .replace(svg, "")
            svg = Regex("""<$tag\b[^>]*/>""", RegexOption.IGNORE_CASE).replace(svg, "")
            svg = Regex("""<$tag\b[^>]*>""", RegexOption.IGNORE_CASE).replace(svg, "")
        }
        svg = stripEventHandlers(svg)
        svg = Regex("""(\b(?:href|xlink:href)\s*=\s*["']?)\s*(?:javascript|vbscript|http|https|file):[^"'\s>]*""", RegexOption.IGNORE_CASE)
            .replace(svg, "$1#")
        return svg
    }

    /**
     * Wraps body HTML in a clean, adaptive light/sepia/dark offline reader shell with strict CSP.
     */
    fun wrapOfflineHtmlDocument(
        bodyHtml: String,
        isDarkTheme: Boolean,
        fontSizePx: Int = 16,
        title: String = "Document",
        extraCss: String = "",
        readerTheme: ReaderTheme? = null,
        maxWidthPx: Int? = null,
        lineHeight: Float = 1.62f
    ): String {
        val effectiveTheme = readerTheme ?: if (isDarkTheme) ReaderTheme.DARK else ReaderTheme.LIGHT
        val palette = when (effectiveTheme) {
            ReaderTheme.DARK -> listOf("#0B0F1A", "#E8ECF4", "#94A3B8", "#131A2C", "#243049", "#60A5FA")
            ReaderTheme.SEPIA -> listOf("#F8F1E3", "#3B2F1E", "#7A6A53", "#EFE5D1", "#DCCDB3", "#9A4A1C")
            ReaderTheme.LIGHT -> listOf("#FFFFFF", "#111827", "#64748B", "#F1F5F9", "#CBD5E1", "#2563EB")
        }
        val bg = palette[0]
        val fg = palette[1]
        val muted = palette[2]
        val surface = palette[3]
        val border = palette[4]
        val accent = palette[5]
        val contentConstraint = if (maxWidthPx != null) {
            "max-width: ${maxWidthPx}px; margin: 0 auto;"
        } else {
            ""
        }
        return """
            <!doctype html>
            <html>
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes">
              <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:;">
              <title>${escapeHtml(title)}</title>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  padding: 18px 20px 56px 20px;
                  background: $bg;
                  color: $fg;
                  font-family: -apple-system, Roboto, "Segoe UI", sans-serif;
                  font-size: ${fontSizePx}px;
                  line-height: $lineHeight;
                  word-wrap: break-word;
                  overflow-wrap: anywhere;
                }
                .ov-doc-container { $contentConstraint }
                h1, h2, h3, h4, h5, h6 { line-height: 1.28; margin: 1.2em 0 0.5em 0; font-weight: 700; }
                h1 { font-size: 1.65em; }
                h2 { font-size: 1.38em; border-bottom: 1px solid $border; padding-bottom: 0.25em; }
                h3 { font-size: 1.18em; }
                p { margin: 0.7em 0; }
                a { color: $accent; text-decoration: underline; }
                blockquote {
                  margin: 0.9em 0;
                  padding: 0.55em 1em;
                  border-left: 3px solid $accent;
                  background: $surface;
                  color: $muted;
                  border-radius: 0 8px 8px 0;
                }
                code {
                  font-family: ui-monospace, Menlo, monospace;
                  font-size: 0.9em;
                  background: $surface;
                  padding: 0.12em 0.35em;
                  border-radius: 5px;
                }
                .ov-code-block {
                  margin: 0.9em 0;
                  border: 1px solid $border;
                  border-radius: 10px;
                  overflow: hidden;
                  background: $surface;
                }
                .ov-code-lang {
                  font-family: ui-monospace, Menlo, monospace;
                  font-size: 0.72em;
                  text-transform: uppercase;
                  letter-spacing: 0.06em;
                  color: $muted;
                  padding: 6px 12px;
                  border-bottom: 1px solid $border;
                }
                pre {
                  background: $surface;
                  border: 1px solid $border;
                  border-radius: 10px;
                  padding: 12px 14px;
                  overflow-x: auto;
                  margin: 0.8em 0;
                }
                .ov-code-block pre { border: none; border-radius: 0; margin: 0; }
                pre code { background: transparent; padding: 0; }
                table {
                  width: 100%;
                  border-collapse: collapse;
                  margin: 1em 0;
                  display: block;
                  overflow-x: auto;
                }
                th, td {
                  border: 1px solid $border;
                  padding: 8px 10px;
                  text-align: left;
                  vertical-align: top;
                }
                th { background: $surface; font-weight: 600; }
                img { max-width: 100%; height: auto; border-radius: 8px; display: block; margin: 0.8em auto; }
                hr { border: none; border-top: 1px solid $border; margin: 1.5em 0; }
                ul, ol { padding-left: 1.5em; margin: 0.6em 0; }
                li { margin: 0.25em 0; }
                .ov-note {
                  font-size: 0.84em;
                  color: $muted;
                  background: $surface;
                  border: 1px solid $border;
                  border-radius: 10px;
                  padding: 9px 13px;
                  margin-bottom: 16px;
                }
                .ov-hf {
                  font-size: 0.78em;
                  color: $muted;
                  border-bottom: 1px solid $border;
                  padding-bottom: 8px;
                  margin-bottom: 16px;
                }
                .ov-hf-footer {
                  font-size: 0.78em;
                  color: $muted;
                  border-top: 1px solid $border;
                  padding-top: 8px;
                  margin-top: 22px;
                }
                .ov-paper {
                  background: $bg;
                  border: 1px solid $border;
                  border-radius: 12px;
                  padding: 20px 22px;
                  box-shadow: 0 2px 10px rgba(0,0,0,0.06);
                }
                $extraCss
              </style>
            </head>
            <body><div class="ov-doc-container">$bodyHtml</div></body>
            </html>
        """.trimIndent()
    }

    /**
     * Wraps an SVG cleanly in a centered, zoomable offline WebView canvas.
     */
    fun wrapOfflineSvgDocument(rawSvg: String, isDarkCanvas: Boolean, title: String): String {
        val safeSvg = sanitizeSvgForOfflineView(rawSvg)
        val bg = if (isDarkCanvas) "#0B0F1A" else "#FFFFFF"
        val fg = if (isDarkCanvas) "#E8ECF4" else "#111827"
        return """
            <!doctype html>
            <html>
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=8.0, user-scalable=yes">
              <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline';">
              <title>${escapeHtml(title)}</title>
              <style>
                html, body {
                  margin: 0; padding: 0; width: 100%; height: 100%;
                  background: $bg; color: $fg;
                  display: flex; align-items: center; justify-content: center;
                }
                svg { max-width: 96vw; max-height: 96vh; width: auto; height: auto; }
                body > svg:not([width]):not([height]) { width: 96vw; height: 96vh; }
              </style>
            </head>
            <body>$safeSvg</body>
            </html>
        """.trimIndent()
    }

    /**
     * Pure-Kotlin Markdown to safe HTML converter supporting headings, bold/italic/strikethrough,
     * inline code, fenced code blocks, blockquotes, lists, task items, horizontal rules, tables, and safe links.
     */
    fun markdownToHtml(markdown: String): String {
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = StringBuilder()
        val paragraph = mutableListOf<String>()
        val lists = ArrayDeque<Pair<Int, String>>() // indent to "ul"/"ol"; each has one open <li>
        var i = 0

        fun flushParagraph() {
            if (paragraph.isEmpty()) return
            // Wrapped source lines are one paragraph; two trailing spaces or a backslash force a break.
            val html = StringBuilder()
            paragraph.forEachIndexed { idx, raw ->
                val hardBreak = raw.endsWith("  ") || raw.endsWith("\\")
                html.append(formatInlineMarkdown(raw.trim().removeSuffix("\\")))
                if (idx < paragraph.lastIndex) html.append(if (hardBreak) "<br/>" else " ")
            }
            out.append("<p>").append(html).append("</p>\n")
            paragraph.clear()
        }

        fun closeList() {
            out.append("</li>\n</").append(lists.removeLast().second).append(">\n")
        }

        fun closeBlocks() {
            flushParagraph()
            while (lists.isNotEmpty()) closeList()
        }

        fun addListItem(indent: Int, type: String, start: Int, html: String) {
            flushParagraph()
            while (lists.isNotEmpty() && indent < lists.last().first) closeList()
            when {
                lists.isNotEmpty() && indent < lists.last().first + 2 && lists.last().second == type -> out.append("</li>\n")
                else -> {
                    if (lists.isNotEmpty() && indent < lists.last().first + 2) closeList()
                    lists.addLast(indent to type)
                    out.append(if (type == "ol" && start != 1) """<ol start="$start">""" else "<$type>").append("\n")
                }
            }
            out.append("<li>").append(html)
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            val indent = line.replace("\t", "    ").let { it.length - it.trimStart().length }

            if (trimmed.startsWith("```")) {
                closeBlocks()
                val codeLang = trimmed.removePrefix("```").trim().take(24)
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                i++ // closing fence
                val escapedCode = escapeHtml(code.toString().trimEnd('\n'))
                if (codeLang.isNotEmpty()) {
                    out.append("""<div class="ov-code-block"><div class="ov-code-lang">${escapeHtml(codeLang)}</div><pre><code>$escapedCode</code></pre></div>""" + "\n")
                } else {
                    out.append("<pre><code>$escapedCode</code></pre>\n")
                }
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                // A list goes on after a blank line when the next text is another item or is indented.
                val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() }
                val listContinues = next != null && (MD_LIST_ITEM.matches(next.trim()) || next.startsWith("  ") || next.startsWith("\t"))
                if (!listContinues) closeBlocks()
                i++
                continue
            }

            // Setext heading (underlined with === or ---)
            if (paragraph.size == 1 && MD_SETEXT.matches(trimmed)) {
                val level = if (trimmed[0] == '=') 1 else 2
                val text = paragraph.single().trim()
                paragraph.clear()
                out.append("<h$level>").append(formatInlineMarkdown(text)).append("</h$level>\n")
                i++
                continue
            }

            // Horizontal rule
            if (MD_RULE.matches(trimmed)) {
                closeBlocks()
                out.append("<hr/>\n")
                i++
                continue
            }

            // ATX Heading
            val headingMatch = MD_HEADING.matchEntire(trimmed)
            if (headingMatch != null) {
                closeBlocks()
                val level = headingMatch.groupValues[1].length
                out.append("<h$level>").append(formatInlineMarkdown(headingMatch.groupValues[2])).append("</h$level>\n")
                i++
                continue
            }

            // GFM Table
            if (trimmed.contains('|') && i + 1 < lines.size && MD_TABLE_DIVIDER.matches(lines[i + 1].trim())) {
                closeBlocks()
                val headerCells = splitMarkdownTableRow(trimmed)
                out.append("<table><thead><tr>")
                for (c in headerCells) out.append("<th>").append(formatInlineMarkdown(c)).append("</th>")
                out.append("</tr></thead><tbody>")
                i += 2
                while (i < lines.size && lines[i].trim().contains('|')) {
                    val cells = splitMarkdownTableRow(lines[i].trim())
                    out.append("<tr>")
                    for (c in cells) out.append("<td>").append(formatInlineMarkdown(c)).append("</td>")
                    out.append("</tr>")
                    i++
                }
                out.append("</tbody></table>\n")
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                closeBlocks()
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                out.append("<blockquote>").append(quoteLines.joinToString("<br/>") { formatInlineMarkdown(it) }).append("</blockquote>\n")
                continue
            }

            val itemMatch = MD_LIST_ITEM.matchEntire(trimmed)
            if (itemMatch != null) {
                val marker = itemMatch.groupValues[1]
                val itemText = itemMatch.groupValues[2]
                val number = marker.dropLast(1).toIntOrNull()
                val rendered = when {
                    itemText.startsWith("[x] ", ignoreCase = true) -> "&#9745; " + formatInlineMarkdown(itemText.substring(4))
                    itemText.startsWith("[ ] ") -> "&#9744; " + formatInlineMarkdown(itemText.substring(4))
                    else -> formatInlineMarkdown(itemText)
                }
                addListItem(indent, if (number != null) "ol" else "ul", number ?: 1, rendered)
                i++
                continue
            }

            if (lists.isNotEmpty() && paragraph.isEmpty()) {
                // Wrapped or indented text belongs to the open list item.
                val afterBlank = i > 0 && lines[i - 1].isBlank()
                out.append(if (afterBlank) "<br/>" else " ").append(formatInlineMarkdown(trimmed))
                i++
                continue
            }

            paragraph.add(line)
            i++
        }

        closeBlocks()
        return out.toString()
    }

    private val MD_LIST_ITEM = Regex("""^([-*+]|\d{1,9}[.)])\s+(.*)$""")
    private val MD_SETEXT = Regex("""^(=+|-{2,})$""")
    private val MD_RULE = Regex("""^(-{3,}|\*{3,}|_{3,})$""")
    private val MD_HEADING = Regex("""^(#{1,6})\s+(.*)$""")
    private val MD_TABLE_DIVIDER = Regex("""^\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)+\|?$""")

    private fun splitMarkdownTableRow(row: String): List<String> =
        row.trim().trim('|').split('|').map { it.trim() }

    private fun formatInlineMarkdown(raw: String): String {
        var s = escapeHtml(raw)
        // Inline code and URLs are protected by placeholder tokens so emphasis markers in them stay literal
        val codeTokens = mutableListOf<String>()
        fun protect(html: String): String {
            codeTokens.add(html)
            return "\u0000CODE${codeTokens.lastIndex}\u0000"
        }
        s = Regex("""`([^`]+)`""").replace(s) { m ->
            protect("<code>${m.groupValues[1]}</code>")
        }
        // Safe inline data-URI images ![alt](data:image/...)
        s = Regex("""!\[([^\]]*)\]\(([^)\s]+)(?:\s+&quot;.*?&quot;)?\)""").replace(s) { m ->
            val alt = m.groupValues[1]
            val src = m.groupValues[2]
            if (src.startsWith("data:image/")) protect("""<img src="$src" alt="$alt"/>""")
            else """<span style="opacity:0.7">[Image: $alt]</span>"""
        }
        // Safe links [label](url) — allow only http/https/mailto/#
        s = Regex("""\[([^\]]+)\]\(([^)\s]+)(?:\s+&quot;.*?&quot;)?\)""").replace(s) { m ->
            val label = m.groupValues[1]
            val url = m.groupValues[2]
            val safe = url.startsWith("https://") || url.startsWith("http://") ||
                url.startsWith("mailto:") || url.startsWith("#")
            if (safe) protect("""<a href="$url">""") + label + "</a>" else label
        }
        // Bold + italic
        s = Regex("""\*\*\*([^*]+)\*\*\*""").replace(s, "<strong><em>$1</em></strong>")
        s = Regex("""\*\*([^*]+)\*\*""").replace(s, "<strong>$1</strong>")
        s = Regex("""__([^_]+)__""").replace(s, "<strong>$1</strong>")
        s = Regex("""(?<!\*)\*([^*]+)\*(?!\*)""").replace(s, "<em>$1</em>")
        s = Regex("""(?<![\w_])_([^_]+)_(?![\w_])""").replace(s, "<em>$1</em>")
        s = Regex("""~~([^~]+)~~""").replace(s, "<del>$1</del>")
        // Restore inline code
        for ((idx, html) in codeTokens.withIndex()) {
            s = s.replace("\u0000CODE$idx\u0000", html)
        }
        return s
    }

    /**
     * RFC 4180 CSV/TSV parser with delimiter auto-detection (tab, comma, semicolon, pipe),
     * quoted field escaping (""), embedded newlines, and bounded row/column safety caps.
     */
    fun parseCsvTable(
        rawText: String,
        preferredDelimiter: Char? = null,
        sheetName: String = "Table",
        maxRows: Int = 2_000,
        maxCols: Int = 64
    ): ParsedTableData {
        val text = if (rawText.startsWith('\uFEFF')) rawText.substring(1) else rawText
        val delimiter = preferredDelimiter ?: detectDelimiter(text)
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var truncated = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    // A quote only opens a quoted field at its start; elsewhere it is text (24" monitor).
                    '"' -> if (field.isBlank()) {
                        field.clear()
                        inQuotes = true
                    } else {
                        field.append(ch)
                    }
                    delimiter -> {
                        if (currentRow.size < maxCols) currentRow.add(field.toString())
                        else truncated = true
                        field.clear()
                    }
                    '\r', '\n' -> {
                        if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                        if (currentRow.size < maxCols) currentRow.add(field.toString())
                        field.clear()
                        if (currentRow.any { it.isNotEmpty() } || rows.isNotEmpty()) {
                            rows.add(currentRow)
                            if (rows.size >= maxRows) {
                                truncated = i + 1 < text.length
                                currentRow = mutableListOf()
                                break
                            }
                        }
                        currentRow = mutableListOf()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            if (currentRow.size < maxCols) currentRow.add(field.toString())
            if (rows.size < maxRows) rows.add(currentRow) else truncated = true
        }

        val maxDetectedCols = rows.maxOfOrNull { it.size } ?: 0
        val delimLabel = when (delimiter) {
            '\t' -> "Tab (TSV)"
            ';' -> "Semicolon (;)"
            '|' -> "Pipe (|)"
            else -> "Comma (,)"
        }
        return ParsedTableData(
            sheetName = sheetName,
            rows = rows,
            maxColumns = maxDetectedCols,
            isTruncated = truncated,
            delimiterLabel = delimLabel
        )
    }

    private fun detectDelimiter(text: String): Char {
        val sample = text.lineSequence().take(5).joinToString("\n")
        val tabs = sample.count { it == '\t' }
        val commas = sample.count { it == ',' }
        val semis = sample.count { it == ';' }
        val pipes = sample.count { it == '|' }
        return when {
            pipes > commas && pipes > semis && pipes > tabs -> '|'
            tabs > commas && tabs > semis -> '\t'
            semis > commas && semis > 0 -> ';'
            else -> ','
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun formatJson(raw: String): FormattedResult {
        return try {
            val element: JsonElement = prettyJson.parseToJsonElement(raw)
            FormattedResult(prettyJson.encodeToString(JsonElement.serializer(), element))
        } catch (t: Throwable) {
            FormattedResult(raw, warning = "Invalid JSON syntax: ${t.message?.lineSequence()?.firstOrNull() ?: "parse error"}")
        }
    }

    fun formatXml(raw: String): FormattedResult {
        return try {
            val doc = SafeXmlParser.parse(raw.toByteArray(Charsets.UTF_8), namespaceAware = false)
            val tf = TransformerFactory.newInstance()
            runCatching { tf.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { tf.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { tf.setAttribute("http://javax.xml.XMLConstants/property/accessExternalStylesheet", "") }
            val transformer = tf.newTransformer().apply {
                setOutputProperty(OutputKeys.INDENT, "yes")
                setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
                setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
            }
            val writer = StringWriter()
            transformer.transform(DOMSource(doc), StreamResult(writer))
            FormattedResult(writer.toString())
        } catch (t: Throwable) {
            FormattedResult(raw, warning = "XML formatting fallback: ${t.message?.lineSequence()?.firstOrNull() ?: "malformed XML"}")
        }
    }

    /**
     * Pure-Kotlin RTF reader converting formatting groups (\b, \i, \ul, \cfN color table,
     * \fsN font sizes, \qc/\qr/\qj alignment, \par, \line, \tab, \'xx Windows-1252 escapes,
     * and \uN? Unicode escapes) into safe offline HTML while skipping metadata groups.
     */
    private val rtfSymbols = mapOf(
        "emdash" to "\u2014", "endash" to "\u2013", "bullet" to "\u2022",
        "lquote" to "\u2018", "rquote" to "\u2019", "ldblquote" to "\u201C", "rdblquote" to "\u201D",
        "emspace" to "\u2003", "enspace" to "\u2002"
    )

    fun rtfToHtml(rawRtf: String): String {
        val codePage = Regex("""\\ansicpg(\d+)""").find(rawRtf)?.groupValues?.get(1)
        val charset = listOfNotNull(
            codePage?.let { "windows-$it" },
            codePage?.let { "cp$it" },
            "windows-1252"
        ).firstNotNullOfOrNull { name -> runCatching { Charset.forName(name) }.getOrNull() } ?: Charsets.ISO_8859_1

        // Parse optional \colortbl before rendering body
        val colorTable = mutableListOf<String?>()
        Regex("""\\colortbl\s*;?([^}]*)\}""").find(rawRtf)?.groupValues?.get(1)?.let { tbl ->
            for (entry in tbl.split(';')) {
                val r = Regex("""\\red(\d+)""").find(entry)?.groupValues?.get(1)?.toIntOrNull()
                val g = Regex("""\\green(\d+)""").find(entry)?.groupValues?.get(1)?.toIntOrNull()
                val b = Regex("""\\blue(\d+)""").find(entry)?.groupValues?.get(1)?.toIntOrNull()
                if (r != null && g != null && b != null) {
                    colorTable.add(String.format(java.util.Locale.US, "#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)))
                } else {
                    colorTable.add(null)
                }
            }
        }

        data class State(
            val bold: Boolean = false,
            val italic: Boolean = false,
            val underline: Boolean = false,
            val colorHex: String? = null,
            val fontSizeHalfPt: Int? = null,
            val skip: Boolean = false,
            val unicodeFallbackLength: Int = 1
        )

        val stack = ArrayDeque<State>()
        var state = State()
        var align = "left"
        val out = StringBuilder("<p>")
        var paraStartTagIdx = 0
        var spanOpen = false
        var i = 0
        val skipDestinations = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "fldinst", "listtable", "listoverridetable", "revtbl", "themedata", "colorschememapping"
        )

        fun applyCurrentParagraphAlign(newAlign: String) {
            align = newAlign
            val currentEnd = out.indexOf('>', paraStartTagIdx)
            if (currentEnd > paraStartTagIdx) {
                val openTag = if (align != "left") """<p style="text-align:$align">""" else "<p>"
                out.replace(paraStartTagIdx, currentEnd + 1, openTag)
            }
        }

        fun closeSpan() {
            if (spanOpen) {
                out.append("</span>")
                spanOpen = false
            }
        }

        fun openStyle(prev: State, next: State) {
            if (prev.underline && !next.underline) out.append("</u>")
            if (prev.italic && !next.italic) out.append("</em>")
            if (prev.bold && !next.bold) out.append("</strong>")
            if (prev.colorHex != next.colorHex || prev.fontSizeHalfPt != next.fontSizeHalfPt) {
                closeSpan()
                val styles = mutableListOf<String>()
                next.colorHex?.let { styles.add("color:$it") }
                next.fontSizeHalfPt?.let { hp ->
                    val pt = (hp / 2.0).coerceIn(8.0, 48.0)
                    styles.add("font-size:${pt}pt")
                }
                if (styles.isNotEmpty()) {
                    out.append("""<span style="${styles.joinToString(";")}">""")
                    spanOpen = true
                }
            }
            if (!prev.bold && next.bold) out.append("<strong>")
            if (!prev.italic && next.italic) out.append("<em>")
            if (!prev.underline && next.underline) out.append("<u>")
        }

        fun newParagraph() {
            closeSpan()
            out.append("</p>")
            paraStartTagIdx = out.length
            if (align != "left") out.append("""<p style="text-align:$align">""")
            else out.append("<p>")
            val styles = mutableListOf<String>()
            state.colorHex?.let { styles.add("color:$it") }
            state.fontSizeHalfPt?.let { hp ->
                val pt = (hp / 2.0).coerceIn(8.0, 48.0)
                styles.add("font-size:${pt}pt")
            }
            if (styles.isNotEmpty()) {
                out.append("""<span style="${styles.joinToString(";")}">""")
                spanOpen = true
            }
        }

        while (i < rawRtf.length) {
            when (val ch = rawRtf[i]) {
                '{' -> {
                    stack.addLast(state)
                    i++
                }
                '}' -> {
                    if (stack.isNotEmpty()) {
                        val prev = state
                        state = stack.removeLast()
                        if (!prev.skip && !state.skip) openStyle(prev, state)
                    }
                    i++
                }
                '\\' -> {
                    if (i + 1 >= rawRtf.length) break
                    val next = rawRtf[i + 1]
                    when {
                        next == '\\' || next == '{' || next == '}' -> {
                            if (!state.skip) out.append(escapeHtml(next.toString()))
                            i += 2
                        }
                        next == '*' -> {
                            state = state.copy(skip = true)
                            i += 2
                        }
                        next == '\'' && i + 3 < rawRtf.length -> {
                            // Decode neighbouring escapes together: East Asian code pages use two bytes.
                            val bytes = ByteArrayOutputStream()
                            while (i + 3 < rawRtf.length && rawRtf[i] == '\\' && rawRtf[i + 1] == '\'') {
                                rawRtf.substring(i + 2, i + 4).toIntOrNull(16)?.let { bytes.write(it) }
                                i += 4
                            }
                            if (!state.skip) out.append(escapeHtml(String(bytes.toByteArray(), charset)))
                        }
                        next == '~' || next == '_' -> {
                            if (!state.skip) out.append(if (next == '~') '\u00A0' else '\u2011')
                            i += 2
                        }
                        next == '\n' || next == '\r' -> {
                            if (!state.skip) newParagraph()
                            i += 2
                        }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < rawRtf.length && rawRtf[j].isLetter()) j++
                            val word = rawRtf.substring(i + 1, j)
                            var k = j
                            if (k < rawRtf.length && (rawRtf[k] == '-' || rawRtf[k].isDigit())) {
                                if (rawRtf[k] == '-') k++
                                while (k < rawRtf.length && rawRtf[k].isDigit()) k++
                            }
                            val param = if (k > j) rawRtf.substring(j, k).toIntOrNull() else null
                            if (k < rawRtf.length && rawRtf[k] == ' ') k++

                            if (word in skipDestinations) {
                                state = state.copy(skip = true)
                            } else if (!state.skip) {
                                val prev = state
                                when (word) {
                                    "pard" -> applyCurrentParagraphAlign("left")
                                    "ql" -> applyCurrentParagraphAlign("left")
                                    "qc" -> applyCurrentParagraphAlign("center")
                                    "qr" -> applyCurrentParagraphAlign("right")
                                    "qj" -> applyCurrentParagraphAlign("justify")
                                    "par", "sect", "page", "row" -> newParagraph()
                                    "cell" -> out.append("&emsp;")
                                    in rtfSymbols -> out.append(rtfSymbols.getValue(word))
                                    "uc" -> state = state.copy(unicodeFallbackLength = (param ?: 1).coerceIn(0, 16))
                                    "line" -> out.append("<br/>")
                                    "tab" -> out.append("&emsp;")
                                    "b" -> {
                                        state = state.copy(bold = (param ?: 1) != 0)
                                        openStyle(prev, state)
                                    }
                                    "i" -> {
                                        state = state.copy(italic = (param ?: 1) != 0)
                                        openStyle(prev, state)
                                    }
                                    "ul" -> {
                                        state = state.copy(underline = (param ?: 1) != 0)
                                        openStyle(prev, state)
                                    }
                                    "ulnone" -> {
                                        state = state.copy(underline = false)
                                        openStyle(prev, state)
                                    }
                                    "cf" -> {
                                        val idx = (param ?: 0) - 1
                                        val hex = if (idx in colorTable.indices) colorTable[idx] else null
                                        state = state.copy(colorHex = hex)
                                        openStyle(prev, state)
                                    }
                                    "fs" -> {
                                        state = state.copy(fontSizeHalfPt = param?.takeIf { it in 12..120 })
                                        openStyle(prev, state)
                                    }
                                    "u" -> {
                                        if (param != null) {
                                            val code = if (param < 0) param + 65536 else param
                                            if (code in 0..0x10FFFF) {
                                                out.append(escapeHtml(String(Character.toChars(code))))
                                            }
                                        }
                                        // Skip the plain-text stand-in that follows for readers without Unicode.
                                        var fallback = state.unicodeFallbackLength
                                        while (fallback > 0 && k < rawRtf.length && rawRtf[k] != '{' && rawRtf[k] != '}') {
                                            if (rawRtf[k] == '\\') {
                                                if (k + 3 >= rawRtf.length || rawRtf[k + 1] != '\'') break
                                                k += 4
                                            } else {
                                                k++
                                            }
                                            fallback--
                                        }
                                    }
                                    "plain" -> {
                                        state = state.copy(bold = false, italic = false, underline = false, colorHex = null, fontSizeHalfPt = null)
                                        openStyle(prev, state)
                                    }
                                }
                            }
                            i = k
                        }
                        else -> i += 2
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (!state.skip) out.append(escapeHtml(ch.toString()))
                    i++
                }
            }
        }
        openStyle(state, State())
        closeSpan()
        out.append("</p>")
        return out.toString()
            .replace(Regex("""<p(?:\s+style="[^"]*")?>\s*</p>"""), "")
            .ifBlank { "<p>(Empty RTF document)</p>" }
    }
}

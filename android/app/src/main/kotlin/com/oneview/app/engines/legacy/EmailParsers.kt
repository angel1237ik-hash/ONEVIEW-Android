package com.oneview.app.engines.legacy

import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml

/** Saved email messages: standard .eml and Outlook .msg. */
object EmailParsers {

    private const val NOTE = "Email view: headers, message text and attachment names. Remote pictures are blocked for privacy."

    private class Part(val headers: Map<String, String>, val body: String)

    fun parseEml(bytes: ByteArray): ParsedOfficeDocument.RichHtml {
        val root = part(String(bytes, Charsets.ISO_8859_1).replace("\r\n", "\n"))
        require(root.headers.keys.any { it in setOf("from", "subject", "to", "received", "content-type") }) { "Not an email message" }
        var html: String? = null
        var text: String? = null
        val attachments = ArrayList<String>()
        val inline = HashMap<String, String>()
        val byLocation = HashMap<String, String>()

        fun visit(p: Part, depth: Int) {
            val type = p.headers["content-type"] ?: "text/plain"
            val mime = type.substringBefore(';').trim().lowercase()
            val disposition = p.headers["content-disposition"].orEmpty()
            val name = parameter(disposition, "filename") ?: parameter(type, "name")
            if (mime.startsWith("multipart/") && depth < 20) {
                val boundary = parameter(type, "boundary") ?: return
                ("\n" + p.body).split("\n--$boundary").drop(1).takeWhile { !it.startsWith("--") }
                    .forEach { visit(part(it.substringAfter('\n')), depth + 1) }
                return
            }
            val content = decode(p.body, p.headers["content-transfer-encoding"].orEmpty())
            val charset = parameter(type, "charset")?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
            when {
                name != null || disposition.startsWith("attachment", true) -> attachments.add(decodeWords(name ?: "Attachment"))
                // Saved Excel pages start with a frame page that has no content of its own.
                mime == "text/html" && html?.contains("<frameset", true) != false -> html = String(content, charset)
                mime == "text/plain" && text == null -> text = String(content, charset)
                mime == "message/rfc822" -> attachments.add("Attached message")
            }
            val location = p.headers["content-location"]?.substringAfterLast('/')
            if (location != null && mime.startsWith("image/") && content.size < 4 * 1024 * 1024) {
                byLocation[location] = "data:$mime;base64,${java.util.Base64.getEncoder().encodeToString(content)}"
            }
            val id = p.headers["content-id"]?.trim('<', '>', ' ')
            if (id != null && mime.startsWith("image/") && content.size < 4 * 1024 * 1024) {
                inline[id] = "data:$mime;base64,${java.util.Base64.getEncoder().encodeToString(content)}"
            }
        }
        visit(root, 0)
        val body = html?.let { Regex("cid:([^\"'\\s>)]+)").replace(it) { m -> inline[m.groupValues[1]] ?: "" } }
            ?.let { page -> if (byLocation.isEmpty()) page else Regex("(?i)src=\"?([^\"\\s>]+)\"?").replace(page) { m -> byLocation[m.groupValues[1].substringAfterLast('/')]?.let { "src=\"$it\"" } ?: m.value } }
        fun header(name: String) = decodeWords(root.headers[name].orEmpty())
        return build("EML", header("subject"), header("from"), header("to"), header("cc"), header("date"), body, text, attachments)
    }

    fun parseMsg(ole: OleFile): ParsedOfficeDocument.RichHtml {
        fun property(id: String, prefix: String = ""): String? =
            ole.stream("${prefix}__substg1.0_${id}001F")?.let { String(it, Charsets.UTF_16LE) }
                ?: ole.stream("${prefix}__substg1.0_${id}001E")?.let { String(it, WINDOWS_1252) }
        val attachments = ole.streamNames.filter { it.startsWith("__attach_version1.0_") }.map { it.substringBefore('/') + "/" }.distinct()
            .mapNotNull { property("3707", it) ?: property("3704", it) }
        val html = ole.stream("__substg1.0_10130102")?.let { String(it, Charsets.UTF_8) } ?: property("1013")
        val sender = listOfNotNull(property("0C1A"), (property("5D01") ?: property("0C1F"))?.let { "<$it>" }).joinToString(" ")
        val date = Regex("(?im)^Date: *(.+)$").find(property("007D").orEmpty())?.groupValues?.get(1).orEmpty()
        return build("MSG", property("0037").orEmpty(), sender, property("0E04").orEmpty(), property("0E03").orEmpty(), date, html, property("1000"), attachments)
    }

    internal fun build(
        label: String, subject: String, from: String, to: String, cc: String, date: String,
        html: String?, text: String?, attachments: List<String>
    ): ParsedOfficeDocument.RichHtml {
        val out = StringBuilder("<h2>").append(escapeHtml(subject.ifBlank { "(No subject)" })).append("</h2>")
        listOf("From" to from, "To" to to, "Cc" to cc, "Date" to date, "Attachments" to attachments.joinToString(", "))
            .filter { it.second.isNotBlank() }
            .forEach { (name, value) -> out.append("<div><b>$name:</b> ").append(escapeHtml(value.trim('\u0000', ' '))).append("</div>") }
        out.append("<hr>")
        if (html != null) {
            val body = Regex("(?is)<body\\b[^>]*>(.*?)(</body>|$)").find(html)?.groupValues?.get(1) ?: html
            out.append(StructuredParsers.sanitizeHtmlForOfflineView(Regex("(?is)<style\\b.*?</style>").replace(body, "")))
        } else {
            out.append("<div style=\"white-space:pre-wrap\">").append(escapeHtml(text.orEmpty().trim())).append("</div>")
        }
        return ParsedOfficeDocument.RichHtml(label, NOTE, out.toString())
    }

    private fun part(raw: String): Part {
        val text = raw.trimStart('\n')
        val headers = LinkedHashMap<String, String>()
        val unfolded = text.substringBefore("\n\n").replace(Regex("\n[ \t]+"), " ")
        for (line in unfolded.split('\n')) {
            val colon = line.indexOf(':')
            if (colon > 0) headers.putIfAbsent(line.substring(0, colon).trim().lowercase(), line.substring(colon + 1).trim())
        }
        return Part(headers, text.substringAfter("\n\n", ""))
    }

    private fun parameter(header: String, name: String): String? =
        Regex("\\b$name\\*?=(?:\"([^\"]*)\"|([^;\\s]+))", RegexOption.IGNORE_CASE).find(header)?.let { m ->
            val value = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (value.startsWith("UTF-8''", true)) runCatching { java.net.URLDecoder.decode(value.drop(7).replace("+", "%2B"), "UTF-8") }.getOrDefault(value) else value
        }

    private fun decode(body: String, encoding: String): ByteArray = when (encoding.trim().lowercase()) {
        "base64" -> runCatching { java.util.Base64.getMimeDecoder().decode(body) }.getOrDefault(ByteArray(0))
        "quoted-printable" -> quotedPrintable(body.replace(Regex("=[ \t]*\n"), ""))
        else -> body.toByteArray(Charsets.ISO_8859_1)
    }

    private fun quotedPrintable(text: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val code = if (text[i] == '=' && i + 2 < text.length) text.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (code != null) { out.write(code); i += 3 } else out.write(text[i++].code)
        }
        return out.toByteArray()
    }

    /** Header words such as =?UTF-8?B?...?=, or plain UTF-8 bytes from newer mail programs. */
    private fun decodeWords(value: String): String {
        if (!value.contains("=?")) {
            return if (value.all { it.code < 256 }) String(value.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else value
        }
        return Regex("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=").replace(value.replace(Regex("\\?=\\s+=\\?"), "?==?")) { m ->
            val isBase64 = m.groupValues[2].equals("b", true)
            val bytes = if (isBase64) decode(m.groupValues[3], "base64") else quotedPrintable(m.groupValues[3].replace('_', ' '))
            String(bytes, runCatching { charset(m.groupValues[1]) }.getOrDefault(Charsets.UTF_8))
        }
    }
}

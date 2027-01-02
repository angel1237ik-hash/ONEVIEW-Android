package com.oneview.app.engines.extra

import com.oneview.app.core.io.SafeXmlParser
import com.oneview.app.core.io.SafeXmlParser.attrLocal
import com.oneview.app.core.io.SafeXmlParser.childElements
import com.oneview.app.core.io.SafeXmlParser.descendantsByLocalName
import com.oneview.app.core.io.SafeXmlParser.firstChildLocal
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.legacy.EmailParsers
import com.oneview.app.engines.legacy.OleFile
import com.oneview.app.engines.legacy.WINDOWS_1252
import com.oneview.app.engines.legacy.f64
import com.oneview.app.engines.legacy.i32
import com.oneview.app.engines.legacy.u16
import com.oneview.app.engines.legacy.u8
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.office.SlideData
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Helpers for formats that are really ZIP files with a fixed layout. */
internal object Containers {
    private const val LIMIT = 64L * 1024 * 1024

    fun entries(b: ByteArray, filter: (String) -> Boolean): Map<String, ByteArray> =
        SafeZipReader.readZipEntriesFromStream(b.inputStream(), filter, maxEntryBytes = LIMIT, maxTotalBytes = LIMIT)

    fun entry(b: ByteArray, match: (String) -> Boolean): ByteArray? = entries(b, match).values.firstOrNull()

    fun zip(parts: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> parts.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() } }
        return out.toByteArray()
    }

    fun gunzip(b: ByteArray): ByteArray = if (b.u16(0) == 0x8B1F) SafeZipReader.readBounded(GZIPInputStream(b.inputStream()), LIMIT) else b
}

/** Data, document and message formats shown with the spreadsheet, slide and document viewers. */
object DataParsers {

    private const val MAX_ROWS = 2_000
    private const val MAX_COLUMNS = 64

    internal fun sheet(name: String, rows: List<List<String>>, truncated: Boolean = false) = ParsedTableData(
        sheetName = name,
        rows = rows.take(MAX_ROWS).map { it.take(MAX_COLUMNS) }.ifEmpty { listOf(listOf("(empty)")) },
        maxColumns = (rows.maxOfOrNull { it.size } ?: 1).coerceIn(1, MAX_COLUMNS),
        isTruncated = truncated || rows.size > MAX_ROWS || rows.any { it.size > MAX_COLUMNS }
    )

    private fun book(label: String, note: String, sheets: List<ParsedTableData>): ParsedOfficeDocument {
        require(sheets.isNotEmpty()) { "No tables found" }
        return ParsedOfficeDocument.Workbook(label, note, sheets)
    }

    private fun html(label: String, note: String, body: String) = ParsedOfficeDocument.RichHtml(label, note, body)

    /** Turns cells given by position into rows, ignoring positions that would only waste memory. */
    private fun grid(cells: Map<Pair<Int, Int>, String>): List<List<String>> {
        val used = cells.filterKeys { it.first in 0..MAX_ROWS && it.second in 0..MAX_COLUMNS }
        if (used.isEmpty()) return emptyList()
        return List(used.keys.maxOf { it.first } + 1) { r -> List(used.keys.maxOf { it.second } + 1) { c -> used[r to c].orEmpty() } }
    }

    private fun pretty(v: Double): String = if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()

    fun dbf(b: ByteArray): ParsedOfficeDocument {
        val count = b.i32(4)
        val start = b.u16(8)
        val length = b.u16(10)
        require(start in 33..b.size && length > 1 && count >= 0) { "Not a dBase table" }
        class Field(val name: String, val type: Char, val size: Int)
        val fields = ArrayList<Field>()
        var at = 32
        while (at + 32 <= start && b.u8(at) != 13) { fields.add(Field(b.ascii(at, 11).substringBefore('\u0000'), b.u8(at + 11).toChar(), b.u8(at + 16))); at += 32 }
        val rows = ArrayList<List<String>>()
        rows.add(fields.map { it.name })
        for (r in 0 until minOf(count, MAX_ROWS)) {
            var p = start + r * length
            if (p + length > b.size) break
            if (b.u8(p++) == '*'.code) continue
            rows.add(fields.map { f ->
                val raw = if (f.type == 'I' && f.size == 4) b.i32(p).toString() else String(b, p, f.size, WINDOWS_1252).trim('\u0000', ' ')
                p += f.size
                if (f.type == 'D' && raw.length == 8) "${raw.take(4)}-${raw.substring(4, 6)}-${raw.drop(6)}" else raw
            })
        }
        return book("DBF", "dBase table.", listOf(sheet("Table", rows, count > MAX_ROWS)))
    }

    private fun npy(b: ByteArray, name: String): ParsedTableData {
        require(b.ascii(1, 5) == "NUMPY") { "Not a NumPy array" }
        val wide = b.u8(6) > 1
        val from = if (wide) 12 else 10
        val length = if (wide) b.i32(8) else b.u16(8)
        val head = b.ascii(from, length)
        val type = Regex("'descr':\\s*'([^']+)'").find(head)?.groupValues?.get(1) ?: throw IllegalArgumentException("Unsupported NumPy records")
        val shape = Regex("'shape':\\s*\\(([^)]*)\\)").find(head)!!.groupValues[1].split(',').mapNotNull { it.trim().toIntOrNull() }
        val columnFirst = head.contains("'fortran_order': True")
        val size = type.drop(2).toInt()
        val big = type[0] == '>'
        fun value(i: Int): String {
            val at = from + length + i * size
            fun long(n: Int): Long = (0 until n).fold(0L) { acc, k -> (acc shl 8) or b.u8(if (big) at + k else at + n - 1 - k).toLong() }
            return when (type.substring(1)) {
                "f8" -> pretty(Double.fromBits(long(8))); "f4" -> Float.fromBits(long(4).toInt()).toString()
                "b1" -> if (b.u8(at) != 0) "True" else "False"
                "i1" -> b[at].toString(); "i2" -> long(2).toShort().toString(); "i4" -> long(4).toInt().toString(); "i8" -> long(8).toString()
                "u1", "u2", "u4", "u8" -> long(size).toULong().toString()
                else -> throw IllegalArgumentException("Unsupported NumPy type $type")
            }
        }
        val columns = if (shape.size < 2) 1 else shape.drop(1).fold(1) { a, n -> a * n }
        val rows = shape.firstOrNull() ?: 1
        return sheet("$name  ${shape.joinToString("×")}", List(minOf(rows, MAX_ROWS)) { r -> List(minOf(columns, MAX_COLUMNS)) { c -> value(if (columnFirst) c * rows + r else r * columns + c) } }, rows > MAX_ROWS || columns > MAX_COLUMNS)
    }

    fun numpy(b: ByteArray): ParsedOfficeDocument = book(
        "NumPy", "Numeric array values.",
        if (b.u16(0) == 0x4B50) Containers.entries(b) { it.endsWith(".npy") }.map { (name, data) -> npy(data, name.removeSuffix(".npy")) } else listOf(npy(b, "Array"))
    )

    fun gnumeric(b: ByteArray): ParsedOfficeDocument = book(
        "Gnumeric", "Cell contents; formulas are shown as written.",
        SafeXmlParser.parse(Containers.gunzip(b)).documentElement.descendantsByLocalName("Sheet").map { s ->
            sheet(s.firstChildLocal("Name")?.textContent ?: "Sheet", grid(s.descendantsByLocalName("Cell").associate { (it.attrLocal("Row")!!.toInt() to it.attrLocal("Col")!!.toInt()) to it.textContent }))
        }
    )

    /** "XML Spreadsheet 2003" files. */
    fun excelXml(b: ByteArray): ParsedOfficeDocument = book(
        "Excel XML", "Cell values.",
        SafeXmlParser.parse(b).documentElement.childElements("Worksheet").map { s ->
            val cells = HashMap<Pair<Int, Int>, String>()
            var r = -1
            for (row in s.firstChildLocal("Table")?.childElements("Row").orEmpty()) {
                r = row.attrLocal("Index")?.toIntOrNull()?.minus(1) ?: (r + 1)
                var c = -1
                for (cell in row.childElements("Cell")) { c = cell.attrLocal("Index")?.toIntOrNull()?.minus(1) ?: (c + 1); cells[r to c] = cell.firstChildLocal("Data")?.textContent.orEmpty() }
            }
            sheet(s.attrLocal("Name") ?: "Sheet", grid(cells))
        }
    )

    fun slk(text: String): ParsedOfficeDocument {
        require(text.startsWith("ID;")) { "Not a SYLK file" }
        val cells = HashMap<Pair<Int, Int>, String>()
        var x = 1; var y = 1
        for (line in text.lineSequence().filter { it.startsWith("C;") || it.startsWith("F;") }) {
            for (f in line.replace(";;", "\u0001").split(';').drop(1)) when (f.firstOrNull()) {
                'X' -> x = f.drop(1).toIntOrNull() ?: x
                'Y' -> y = f.drop(1).toIntOrNull() ?: y
                'K' -> if (line[0] == 'C') cells[y - 1 to x - 1] = f.drop(1).trim('"').replace('\u0001', ';')
            }
        }
        return book("SYLK", "Cell values.", listOf(sheet("Sheet", grid(cells))))
    }

    fun dif(text: String): ParsedOfficeDocument {
        val lines = text.lines().map { it.trim() }
        require(lines.firstOrNull() == "TABLE") { "Not a DIF file" }
        val rows = ArrayList<MutableList<String>>()
        var i = lines.indexOf("DATA") + 3
        while (i + 1 < lines.size) {
            val value = lines[i + 1]
            when (lines[i].substringBefore(',')) {
                "-1" -> if (value == "BOT") rows.add(ArrayList()) else break
                "0" -> rows.lastOrNull()?.add(if (value == "V") lines[i].substringAfter(',') else value)
                "1" -> rows.lastOrNull()?.add(value.removeSurrounding("\"").replace("\"\"", "\""))
            }
            i += 2
        }
        return book("DIF", "Cell values.", listOf(sheet("Sheet", rows)))
    }

    /** Network captures: one row per packet. */
    fun capture(b: ByteArray): ParsedOfficeDocument {
        val rows = arrayListOf(listOf("No.", "Time (UTC)", "From", "To", "Protocol", "Length", "Info"))
        val clock = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        var total = 0
        fun packet(ms: Long, at: Int, captured: Int, length: Int, link: Int) {
            if (++total > MAX_ROWS) return
            var ip = at + when (link) { 1 -> 14; 113 -> 16; 0 -> 4; else -> 0 }
            var kind = if (link == 1) b.be16(at + 12) else if (b.u8(ip) shr 4 == 6) 0x86DD else 0x800
            if (kind == 0x8100) { kind = b.be16(at + 16); ip += 4 }
            var from = ""; var to = ""; var protocol = when (kind) { 0x806 -> "ARP"; 0x800, 0x86DD -> "IP"; else -> "0x" + kind.toString(16) }; var info = ""
            if ((kind == 0x800 || kind == 0x86DD) && captured > 20) {
                val six = kind == 0x86DD
                fun address(p: Int) = if (six) (0..7).joinToString(":") { b.be16(p + it * 2).toString(16) } else (0..3).joinToString(".") { b.u8(p + it).toString() }
                from = address(ip + if (six) 8 else 12); to = address(ip + if (six) 24 else 16)
                val next = b.u8(ip + if (six) 6 else 9)
                val body = ip + if (six) 40 else (b.u8(ip) and 15) * 4
                protocol = when (next) { 6 -> "TCP"; 17 -> "UDP"; 1, 58 -> "ICMP"; else -> "IP $next" }
                if (next == 6 || next == 17) { from += ":${b.be16(body)}"; to += ":${b.be16(body + 2)}" }
                if (next == 6) info = listOf(2 to "SYN", 16 to "ACK", 1 to "FIN", 4 to "RST", 8 to "PSH").filter { b.u8(body + 13) and it.first != 0 }.joinToString(" ") { it.second }
            }
            rows.add(listOf(total.toString(), if (ms > 0) clock.format(Date(ms)) else "", from, to, protocol, length.toString(), info))
        }
        if (b.i32(0) == 0x0A0D0D0A) {
            require(b.i32(8) == 0x1A2B3C4D) { "Unsupported capture byte order" }
            var at = 0
            var link = 1
            while (at + 12 <= b.size) {
                val size = b.i32(at + 4)
                if (size < 12 || at.toLong() + size > b.size) break
                if (b.i32(at) == 1) link = b.u16(at + 8)
                if (b.i32(at) == 6) packet(((b.i32(at + 12).toLong() shl 32) or (b.i32(at + 16).toLong() and 0xFFFFFFFFL)) / 1000, at + 28, b.i32(at + 20), b.i32(at + 24), link)
                at += size
            }
        } else {
            val little = b.u8(0) == 0xD4 || b.u8(0) == 0x4D
            val nano = b.u8(0) == 0x4D || b.u8(3) == 0x4D
            fun u(at: Int) = if (little) b.i32(at) else b.be32(at)
            require(u(0) == 0xA1B2C3D4.toInt() || u(0) == 0xA1B23C4D.toInt()) { "Not a capture file" }
            var at = 24
            while (at + 16 <= b.size) {
                val captured = u(at + 8)
                if (captured < 0 || at + 16L + captured > b.size) break
                packet((u(at).toLong() and 0xFFFFFFFFL) * 1000 + u(at + 4) / if (nano) 1_000_000 else 1000, at + 16, captured, u(at + 12), u(20))
                at += 16 + captured
            }
        }
        return book("Capture", "Packet list. Packet contents are not decoded.", listOf(sheet("Packets", rows, total > MAX_ROWS)))
    }

    fun torrent(b: ByteArray): ParsedOfficeDocument {
        var at = 0
        fun read(depth: Int): Any {
            require(at < b.size && depth < 50) { "Damaged torrent file" }
            return when (b.u8(at).toChar()) {
                'i' -> { val end = b.ascii(at, 40).indexOf('e') + at; b.ascii(at + 1, end - at - 1).toLong().also { at = end + 1 } }
                'l' -> { at++; val list = ArrayList<Any>(); while (b.u8(at) != 'e'.code) list.add(read(depth + 1)); at++; list }
                'd' -> { at++; val map = LinkedHashMap<String, Any>(); while (b.u8(at) != 'e'.code) { val k = String(read(depth + 1) as ByteArray, Charsets.UTF_8); map[k] = read(depth + 1) }; at++; map }
                else -> { val colon = b.ascii(at, 12).indexOf(':'); val n = b.ascii(at, colon).toInt(); val from = at + colon + 1; require(n >= 0 && from.toLong() + n <= b.size) { "Damaged torrent file" }; at = from + n; b.copyOfRange(from, at) }
            }
        }
        val root = read(0) as Map<*, *>
        val info = root["info"] as? Map<*, *> ?: throw IllegalArgumentException("Not a torrent file")
        fun text(v: Any?) = (v as? ByteArray)?.let { String(it, Charsets.UTF_8) }.orEmpty()
        val files = (info["files"] as? List<*>)?.map { f -> val m = f as Map<*, *>; (m["path"] as List<*>).joinToString("/") { text(it) } to (m["length"] as Long) } ?: listOf(text(info["name"]) to (info["length"] as? Long ?: 0L))
        return html("Torrent", "Contents of the torrent file. ONEVIEW does not download anything.", buildString {
            append("<h2>").append(escapeHtml(text(info["name"]))).append("</h2>")
            append("<p><b>Total size:</b> ${SafeZipReader.formatBytes(files.sumOf { it.second })}<br><b>Tracker:</b> ${escapeHtml(text(root["announce"]))}<br>${escapeHtml(text(root["comment"]))}</p>")
            append("<table><tr><th>File</th><th>Size</th></tr>")
            files.take(MAX_ROWS).forEach { append("<tr><td>${escapeHtml(it.first)}</td><td>${SafeZipReader.formatBytes(it.second)}</td></tr>") }
            append("</table>")
        })
    }

    fun binaryPlist(b: ByteArray): ParsedOfficeDocument {
        require(b.ascii(0, 6) == "bplist" && b.size > 40) { "Not a binary property list" }
        val tail = b.size - 32
        val offsetSize = b.u8(tail + 6)
        val refSize = b.u8(tail + 7)
        val table = b.be32(tail + 28)
        fun number(at: Int, n: Int) = (0 until n).fold(0L) { acc, i -> (acc shl 8) or b.u8(at + i).toLong() }
        var budget = 20_000
        fun show(ref: Int, depth: Int): String {
            if (depth > 30 || budget-- < 0) return "…"
            var at = number(table + ref * offsetSize, offsetSize).toInt()
            val kind = b.u8(at) shr 4
            var n = b.u8(at) and 15
            at++
            if (kind >= 4 && n == 15) { val size = 1 shl (b.u8(at) and 15); n = number(at + 1, size).toInt(); at += 1 + size }
            require(n in 0..b.size) { "Damaged property list" }
            fun child(i: Int) = show(number(at + i * refSize, refSize).toInt(), depth + 1)
            return when (kind) {
                0 -> when (n) { 8 -> "No"; 9 -> "Yes"; else -> "" }
                1 -> number(at, 1 shl n).toString()
                2 -> if (n == 2) Float.fromBits(number(at, 4).toInt()).toString() else Double.fromBits(number(at, 8)).toString()
                3 -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(((Double.fromBits(number(at, 8)) + 978307200) * 1000).toLong()))
                4 -> "<i>$n bytes of data</i>"
                5 -> escapeHtml(b.ascii(at, n))
                6 -> escapeHtml(String(b, at, minOf(n * 2, b.size - at), Charsets.UTF_16BE))
                8 -> number(at, n + 1).toString()
                10, 12 -> (0 until n).joinToString("", "<ol>", "</ol>") { "<li>${child(it)}</li>" }
                13 -> (0 until n).joinToString("", "<ul>", "</ul>") { "<li><b>${child(it)}</b>: ${child(n + it)}</li>" }
                else -> "?"
            }
        }
        return html("Property list", "Settings stored in this file.", show(number(tail + 16, 8).toInt(), 0))
    }

    private fun lines(text: String) = text.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "").split('\n')
    private fun plain(v: String) = escapeHtml(v.replace("\\,", ",").replace("\\;", ";").replace(Regex("\\\\[nN]"), "\n").replace("\\\\", "\\")).replace("\n", "<br>")
    private fun field(line: String) = line.substringBefore(':').substringBefore(';').substringAfterLast('.').uppercase() to line.substringAfter(':', "")

    private fun calendarTime(v: String): String {
        val m = Regex("(\\d{4})(\\d\\d)(\\d\\d)(?:T(\\d\\d)(\\d\\d)\\d*(Z?))?").find(v) ?: return v
        val (y, mo, d, h, min, z) = m.destructured
        return "$y-$mo-$d" + (if (h.isNotEmpty()) " $h:$min" else "") + if (z.isNotEmpty()) " UTC" else ""
    }

    fun calendar(text: String): ParsedOfficeDocument {
        val out = StringBuilder()
        var open: LinkedHashMap<String, String>? = null
        var count = 0
        for (line in lines(text)) {
            val (name, value) = field(line)
            if (name == "BEGIN" && value.trim() in setOf("VEVENT", "VTODO", "VJOURNAL")) open = LinkedHashMap()
            else if (name == "END" && open != null && value.trim() in setOf("VEVENT", "VTODO", "VJOURNAL")) {
                val e = open
                if (++count <= 1_000) {
                    out.append("<h2>").append(plain(e["SUMMARY"] ?: "(No title)")).append("</h2><p>")
                    val from = e["DTSTART"]?.let { calendarTime(it) }
                    val to = (e["DTEND"] ?: e["DUE"])?.let { calendarTime(it) }
                    if (from != null || to != null) out.append("<b>When:</b> ").append(listOfNotNull(from, to).joinToString(" → ")).append("<br>")
                    for ((key, label) in listOf("LOCATION" to "Where", "ORGANIZER" to "Organizer", "RRULE" to "Repeats", "STATUS" to "Status", "DESCRIPTION" to "Notes")) e[key]?.takeIf { it.isNotBlank() }?.let { out.append("<b>$label:</b> ").append(plain(it.removePrefix("mailto:"))).append("<br>") }
                    out.append("</p>")
                }
                open = null
            } else open?.putIfAbsent(name, value)
        }
        require(count > 0) { "No calendar events" }
        return html("Calendar", "$count calendar entries.", out.toString())
    }

    fun contacts(text: String): ParsedOfficeDocument {
        val out = StringBuilder()
        var count = 0
        for (card in lines(text.replace("=\r\n", "").replace("=\n", "")).joinToString("\n").split(Regex("(?i)BEGIN:VCARD")).drop(1).take(2_000)) {
            count++
            var name = ""
            val body = StringBuilder()
            var photo = ""
            for (line in card.substringBefore("END:VCARD").split('\n')) {
                val (key, raw) = field(line)
                val value = if (line.contains("QUOTED-PRINTABLE", true)) String(Regex("=([0-9A-F]{2})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() }.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else raw
                when (key) {
                    "FN" -> name = value
                    "N" -> if (name.isEmpty()) name = value.split(';').let { (listOfNotNull(it.getOrNull(1), it.getOrNull(0))).joinToString(" ").trim() }
                    "PHOTO" -> { val data = value.substringAfter("base64,").filterNot { it.isWhitespace() }; if (data.length > 100 && !data.startsWith("http")) photo = "<img width=\"96\" src=\"data:image/${if (data.startsWith("iVBOR")) "png" else "jpeg"};base64,${escapeHtml(data)}\">" }
                    "TEL", "EMAIL", "ADR", "ORG", "TITLE", "BDAY", "URL", "NOTE" -> if (value.isNotBlank(";")) body.append("<b>").append(mapOf("TEL" to "Phone", "EMAIL" to "Email", "ADR" to "Address", "ORG" to "Company", "TITLE" to "Job", "BDAY" to "Birthday", "URL" to "Website", "NOTE" to "Notes")[key]).append(":</b> ").append(plain(value.split(Regex("(?<!\\\\);")).filter { it.isNotBlank() }.joinToString(", "))).append("<br>")
                }
            }
            out.append("<h2>").append(plain(name.ifBlank { "(No name)" })).append("</h2>").append(photo).append("<p>").append(body).append("</p>")
        }
        require(count > 0) { "No contacts" }
        return html("Contacts", "$count contacts.", out.toString())
    }

    private fun String.isNotBlank(also: String) = any { !it.isWhitespace() && it !in also }

    fun mailbox(b: ByteArray): ParsedOfficeDocument {
        val messages = ("\n" + String(b, Charsets.ISO_8859_1).replace("\r\n", "\n")).split(Regex("\n(?=From [^\n]*\\d{2}:\\d{2})")).filter { it.startsWith("From ") }
        require(messages.isNotEmpty()) { "No messages in this mailbox" }
        val shown = messages.take(200).mapNotNull { m -> runCatching { EmailParsers.parseEml(m.substringAfter('\n').toByteArray(Charsets.ISO_8859_1)).bodyHtml }.getOrNull() }
        return html("Mailbox", "${messages.size} messages" + if (messages.size > 200) "; the first 200 are shown." else ".", shown.joinToString("<hr><hr>"))
    }

    fun webArchive(b: ByteArray): ParsedOfficeDocument =
        EmailParsers.parseEml(b).let { it.copy(formatLabel = "Web page", fidelityNote = "Saved web page. Remote content is blocked for privacy.", bodyHtml = (if (it.bodyHtml.startsWith("<h2>(No subject)</h2>")) it.bodyHtml.substringAfter("<hr>") else it.bodyHtml)) }

    private fun JsonElement?.text(): String = when (this) {
        is JsonArray -> joinToString("") { (it as? JsonPrimitive)?.contentOrNull.orEmpty() }
        is JsonPrimitive -> contentOrNull.orEmpty()
        else -> ""
    }

    fun notebook(text: String): ParsedOfficeDocument {
        val cells = (Json.parseToJsonElement(text) as? JsonObject)?.get("cells") as? JsonArray ?: throw IllegalArgumentException("Not a notebook")
        val out = StringBuilder()
        for (cell in cells.take(MAX_ROWS)) {
            val c = cell as? JsonObject ?: continue
            val source = c["source"].text()
            if (c["cell_type"].text() == "markdown") { out.append(StructuredParsers.markdownToHtml(source)); continue }
            out.append("<pre><code>").append(escapeHtml(source)).append("</code></pre>")
            for (output in (c["outputs"] as? JsonArray).orEmpty()) {
                val o = output as? JsonObject ?: continue
                val data = o["data"] as? JsonObject
                val picture = listOf("image/png", "image/jpeg").firstOrNull { data?.containsKey(it) == true }
                when {
                    picture != null -> out.append("<p><img src=\"data:$picture;base64,").append(escapeHtml(data!![picture].text().filterNot { it.isWhitespace() })).append("\"></p>")
                    data?.containsKey("text/html") == true -> out.append(StructuredParsers.sanitizeHtmlForOfflineView(data["text/html"].text()))
                    else -> out.append("<pre>").append(escapeHtml((o["text"].text() + data?.get("text/plain").text() + o["evalue"].text()).take(20_000))).append("</pre>")
                }
            }
        }
        return html("Notebook", "Notebook with saved results. Code is not run.", out.toString())
    }

    fun certificate(b: ByteArray): ParsedOfficeDocument {
        val all = CertificateFactory.getInstance("X.509").generateCertificates(b.inputStream()).filterIsInstance<X509Certificate>()
        require(all.isNotEmpty()) { "No certificate found" }
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return html("Certificate", "Public certificate details. Its trust is not checked.", all.joinToString("<hr>") { c ->
            "<h2>${escapeHtml(Regex("CN=([^,]+)").find(c.subjectX500Principal.name)?.groupValues?.get(1) ?: "Certificate")}</h2><p>" + listOf(
                "Issued to" to c.subjectX500Principal.name, "Issued by" to c.issuerX500Principal.name, "Valid" to "${day.format(c.notBefore)} → ${day.format(c.notAfter)}",
                "Serial number" to c.serialNumber.toString(16), "Signature" to c.sigAlgName, "Key" to c.publicKey.algorithm
            ).joinToString("<br>") { "<b>${it.first}:</b> ${escapeHtml(it.second)}" } + "</p>"
        })
    }

    /** Publisher, Works, installer and other files built on Microsoft's compound format. */
    fun compound(ole: OleFile): ParsedOfficeDocument {
        val wide = Regex("[\\x20-\\x7E\\u00A0-\\u024F\\u0370-\\u05FF\\u0900-\\u097F\\u2010-\\u203A\\u20A0-\\u20BF\\r\\n\\t]{6,}")
        val texts = ole.streamNames.take(400).flatMap { name ->
            val data = ole.stream(name) ?: return@flatMap emptyList()
            wide.findAll(String(data, 0, minOf(data.size, 4 * 1024 * 1024), Charsets.UTF_16LE)).map { it.value.trim() }.filter { s -> s.length > 5 && s.count { it.isLetterOrDigit() || it == ' ' } * 4 > s.length * 3 }.toList()
        }.distinct().take(500)
        return html("Document text", "ONEVIEW cannot lay out this file type, so only the text found inside is shown.",
            texts.joinToString("") { "<p>${escapeHtml(it.take(20_000)).replace(Regex("[\\r\\n]+"), "<br>")}</p>" }.ifEmpty { "<p>No readable text was found.</p>" } +
                "<h3>Parts of this file</h3><ul>" + ole.streamNames.take(100).joinToString("") { "<li>${escapeHtml(it.filter { c -> c >= ' ' })}</li>" } + "</ul>")
    }

    fun abiWord(b: ByteArray): ParsedOfficeDocument {
        fun inline(e: Element): String = buildString {
            for (i in 0 until e.childNodes.length) {
                val n = e.childNodes.item(i)
                if (n is Element) { val bold = n.attrLocal("props").orEmpty().contains("font-weight:bold"); append(if (bold) "<b>" else "").append(inline(n)).append(if (bold) "</b>" else "") } else append(escapeHtml(n.nodeValue.orEmpty()))
            }
        }
        return html("AbiWord", "Document text.", SafeXmlParser.parse(Containers.gunzip(b)).documentElement.descendantsByLocalName("p").joinToString("") { p ->
            val tag = Regex("Heading ([1-4])").find(p.attrLocal("style").orEmpty())?.let { "h" + it.groupValues[1] } ?: "p"
            "<$tag>${inline(p)}</$tag>"
        })
    }

    /** One-file OpenDocument XML, rebuilt as the usual ZIP layout. */
    fun flatOpenDocument(b: ByteArray, extension: String): ParsedOfficeDocument {
        val zip = Containers.zip(mapOf("content.xml" to b)).inputStream()
        return when (extension) { "fods" -> OfficeParsers.parseOds(zip); "fodp" -> OfficeParsers.parseOdp(zip); else -> OfficeParsers.parseOdt(zip) }
    }

    /** One-file Word XML, rebuilt as a normal DOCX. */
    fun flatWord(text: String): ParsedOfficeDocument {
        val parts = LinkedHashMap<String, ByteArray>()
        for (m in Regex("<pkg:part\\b[^>]*pkg:name=\"/([^\"]+)\"[^>]*>(.*?)</pkg:part>", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
            val body = m.groupValues[2]
            val binary = body.substringAfter("<pkg:binaryData>", "").substringBefore("</pkg:binaryData>")
            parts[m.groupValues[1]] = if (binary.isNotEmpty()) Base64.getMimeDecoder().decode(binary) else body.substringAfter("<pkg:xmlData>").substringBeforeLast("</pkg:xmlData>").trim().toByteArray()
        }
        require("word/document.xml" in parts) { "Not a Word XML document" }
        return OfficeParsers.parseDocx(Containers.zip(parts).inputStream())
    }

    fun mindMap(b: ByteArray): ParsedOfficeDocument {
        val parts = Containers.entries(b) { it == "content.json" || it == "content.xml" }
        fun topic(title: String, children: List<String>) = "<li>${escapeHtml(title)}${if (children.isEmpty()) "" else children.joinToString("", "<ul>", "</ul>")}</li>"
        fun fromJson(e: JsonElement?): String = (e as? JsonObject).let { o -> topic(o?.get("title").text(), ((o?.get("children") as? JsonObject)?.get("attached") as? JsonArray).orEmpty().map { fromJson(it) }) }
        fun fromXml(e: Element): String = topic(e.firstChildLocal("title")?.textContent.orEmpty(), e.firstChildLocal("children")?.childElements("topics").orEmpty().flatMap { it.childElements("topic") }.map { fromXml(it) })
        val sheets = parts["content.json"]?.let { j -> (Json.parseToJsonElement(String(j, Charsets.UTF_8)) as JsonArray).map { fromJson((it as JsonObject)["rootTopic"]) } }
            ?: SafeXmlParser.parse(parts["content.xml"] ?: throw IllegalArgumentException("Not a mind map")).documentElement.childElements("sheet").mapNotNull { it.firstChildLocal("topic") }.map { fromXml(it) }
        return html("Mind map", "Topics shown as an outline.", sheets.joinToString("<hr>") { "<ul>$it</ul>" })
    }

    private fun page(index: Int, title: String, svg: String, width: Double, height: Double) =
        SlideData(index, title, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 $width $height\" width=\"100%\" style=\"background:#fff\">$svg</svg>", aspectRatio = (width / height).toFloat(), bgColorHex = "#FFFFFF")

    private fun paint(value: String?): String? = value?.trim()?.let { if (Regex("#[0-9A-Fa-f]{8}").matches(it)) "#" + it.drop(3) else if (Regex("#[0-9A-Fa-f]{6}").matches(it)) it else null }

    /** Microsoft's print format: text, lines and pictures at their printed position. */
    fun xps(b: ByteArray): ParsedOfficeDocument {
        val parts = Containers.entries(b) { n -> n.endsWith(".fpage", true) || Regex("(?i)\\.(png|jpe?g)$").containsMatchIn(n) }
        val order = compareBy<String>({ n -> Regex("(\\d+)\\.fpage$", RegexOption.IGNORE_CASE).find(n)?.groupValues?.get(1)?.toLong() ?: 0L }, { it })
        val slides = parts.keys.filter { it.endsWith(".fpage", true) }.sortedWith(order).take(500).mapIndexed { i, name ->
            val root = SafeXmlParser.parse(parts.getValue(name)).documentElement
            fun number(e: Element, a: String) = e.attrLocal(a)?.toDoubleOrNull() ?: 0.0
            fun draw(e: Element): String = buildString {
                for (c in e.childElements()) {
                    val move = c.attrLocal("RenderTransform")?.takeIf { Regex("[-0-9.eE, ]+").matches(it) }?.let { " transform=\"matrix($it)\"" }.orEmpty()
                    when (c.localName) {
                        "Canvas" -> append("<g$move>").append(draw(c)).append("</g>")
                        "Glyphs" -> append("<text$move xml:space=\"preserve\" x=\"${number(c, "OriginX")}\" y=\"${number(c, "OriginY")}\" font-size=\"${number(c, "FontRenderingEmSize")}\" fill=\"${paint(c.attrLocal("Fill")) ?: "#000000"}\">${escapeHtml(c.attrLocal("UnicodeString").orEmpty().removePrefix("{}"))}</text>")
                        "Path" -> {
                            val brush = c.descendantsByLocalName("ImageBrush").firstOrNull()
                            val picture = brush?.attrLocal("ImageSource")?.let { s -> parts.entries.firstOrNull { it.key.endsWith(s.substringAfterLast('/'), true) } }
                            val box = brush?.attrLocal("Viewport")?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() }
                            val data = c.attrLocal("Data")?.replace(Regex("^\\s*F\\s*[01]"), "")?.takeIf { Regex("[-0-9.eE, MmLlHhVvCcQqSsAaZz]+").matches(it) }
                            if (picture != null && box?.size == 4) append("<image$move x=\"${box[0]}\" y=\"${box[1]}\" width=\"${box[2]}\" height=\"${box[3]}\" preserveAspectRatio=\"none\" href=\"data:image/${if (picture.key.endsWith("png", true)) "png" else "jpeg"};base64,${Base64.getEncoder().encodeToString(picture.value)}\"/>")
                            else if (data != null) append("<path$move d=\"$data\" fill=\"${paint(c.attrLocal("Fill")) ?: "none"}\" stroke=\"${paint(c.attrLocal("Stroke")) ?: "none"}\" stroke-width=\"${number(c, "StrokeThickness")}\"/>")
                        }
                    }
                }
            }
            page(i, "Page ${i + 1}", draw(root), number(root, "Width").coerceAtLeast(1.0), number(root, "Height").coerceAtLeast(1.0))
        }
        require(slides.isNotEmpty()) { "No pages in this XPS file" }
        return ParsedOfficeDocument.Deck("XPS", "Pages with text, lines and pictures; fonts may differ.", slides)
    }

    /** The characters an uncompressed font contains, in order. */
    private fun characters(b: ByteArray): List<Int> {
        val start = if (b.ascii(0, 4) == "ttcf") b.be32(12) else 0
        val table = (0 until b.be16(start + 4)).map { start + 12 + it * 16 }.firstOrNull { b.ascii(it, 4) == "cmap" }?.let { b.be32(it + 8) } ?: return emptyList()
        val maps = (0 until b.be16(table + 2)).map { table + b.be32(table + 8 + it * 8) }
        val found = java.util.TreeSet<Int>()
        fun range(from: Int, to: Int) { if (from in 1..to && to <= 0x10FFFF) for (c in from..minOf(to, from + 2_000)) if (found.size < 20_000) found.add(c) }
        maps.firstOrNull { b.be16(it) == 12 }?.let { m -> for (i in 0 until b.be32(m + 12).coerceIn(0, 5_000)) range(b.be32(m + 16 + i * 12), b.be32(m + 20 + i * 12)) }
            ?: maps.firstOrNull { b.be16(it) == 4 }?.let { m -> val n = b.be16(m + 6) / 2; for (i in 0 until n - 1) range(b.be16(m + 16 + n * 2 + i * 2), b.be16(m + 14 + i * 2)) }
        return found.toList()
    }

    fun font(b: ByteArray, name: String): ParsedOfficeDocument {
        val type = when (b.ascii(0, 4)) { "wOFF" -> "woff"; "wOF2" -> "woff2"; "OTTO" -> "otf"; "ttcf" -> "collection"; else -> if (b.be32(0) == 0x00010000 || b.ascii(0, 4) == "true") "ttf" else throw IllegalArgumentException("Not a font") }
        require(b.size < 24 * 1024 * 1024) { "Font is too large" }
        // A font for another script would show nothing of itself in an English sentence.
        val letters = runCatching { characters(b) }.getOrDefault(emptyList())
        val latin = letters.isEmpty() || letters.containsAll("quickbrownfx".map { it.code })
        val samples = (if (latin) listOf(40, 28, 20, 14).joinToString("") { "<p style=\"font-size:${it}px\">The quick brown fox jumps over the lazy dog</p>" } else "") +
            letters.filter { it > 0x7F && Character.isLetter(it) }.take(120).ifEmpty { letters.filter { !latin && it > 0x20 }.take(120) }.let { l -> if (l.isEmpty()) "" else "<p style=\"font-size:30px\">${l.joinToString(" ") { escapeHtml(String(Character.toChars(it))) }}</p>" }
        return html("Font", "Font preview: $name", "<style>@font-face{font-family:ovfont;src:url(data:font/$type;base64,${Base64.getEncoder().encodeToString(b)})} .ovf,.ovf *{font-family:ovfont !important;line-height:1.3}</style>" +
            "<div class=\"ovf\"><p style=\"font-size:72px;margin:0\">Aa Gg 12</p><p style=\"font-size:26px\">ABCDEFGHIJKLMNOPQRSTUVWXYZ<br>abcdefghijklmnopqrstuvwxyz<br>0123456789 !?&amp;@#€₹%()</p>$samples<p style=\"font-size:26px\">नमस्ते · Привет · 你好 · مرحبا</p></div>")
    }

    fun shortcut(text: String): ParsedOfficeDocument {
        val url = Regex("(?im)(?:^URL=|<string>)\\s*([a-z]+:[^\\s<]+)").find(text)?.groupValues?.get(1) ?: throw IllegalArgumentException("No address in this shortcut")
        return html("Web link", "Internet shortcut. ONEVIEW is offline and does not open it.", "<h2>Web address</h2><p>${escapeHtml(url)}</p>")
    }
}

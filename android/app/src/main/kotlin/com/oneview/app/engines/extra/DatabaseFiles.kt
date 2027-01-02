package com.oneview.app.engines.extra

import com.healthmarketscience.jackcess.DatabaseBuilder
import com.healthmarketscience.jackcess.impl.UnsupportedCodecException
import com.oneview.app.engines.legacy.EmailParsers
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import com.pff.PSTFile
import com.pff.PSTFolder
import com.pff.PSTMessage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** Big files that are read from disk instead of memory: Access databases and Outlook data files. */
internal object DatabaseFiles {

    fun access(file: File): ParsedOfficeDocument = try {
        // Jackcess logs through commons-logging, whose search for a logger crashes in the release build. Nothing needs these logs.
        System.setProperty("org.apache.commons.logging.Log", "org.apache.commons.logging.impl.NoOpLog")
        DatabaseBuilder(file).setReadOnly(true).open().use { db ->
            // Default values and rules are only needed for writing, and their evaluator uses javax.script, which Android lacks. Off, so that it can never be reached.
            db.setEvaluateExpressions(false)
            // Linked tables live in other files, which are never opened from here.
            db.setLinkResolver { _, name -> throw java.io.IOException("Linked file $name") }
            val names = db.tableNames.take(50)
            val sheets = names.mapNotNull { name ->
                runCatching {
                    val table = db.getTable(name)
                    val columns = table.columns.map { it.name }
                    val rows = arrayListOf(columns)
                    for (row in table) { if (rows.size > 2_000) break; rows.add(columns.map { show(row[it]) }) }
                    DataParsers.sheet(name, rows, truncated = table.rowCount > 2_000)
                }.getOrNull()
            }
            ParsedOfficeDocument.Workbook("Access", "Database tables, read-only. Forms, reports and queries are not shown." + (if (sheets.size < names.size) " ${names.size - sheets.size} tables could not be read." else ""), sheets.ifEmpty { listOf(DataParsers.sheet("Database", listOf(listOf("This database has no readable tables")))) })
        }
    } catch (e: UnsupportedCodecException) {
        throw ProtectedFileException("This Access database is locked with a password. Open it in Microsoft Access and remove the password first.")
    }

    private fun show(v: Any?): String = when (v) {
        null -> ""
        is ByteArray -> "[${v.size} bytes]"
        is java.time.LocalDateTime -> if (v.toLocalTime() == java.time.LocalTime.MIDNIGHT) v.toLocalDate().toString() else v.toString().replace('T', ' ')
        is java.util.Date -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(v).removeSuffix(" 00:00")
        is Boolean -> if (v) "Yes" else "No"
        is Double -> if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        else -> v.toString().take(2_000)
    }

    /** Folders and messages of an Outlook data file. */
    fun outlook(file: File): ParsedOfficeDocument {
        val pst = PSTFile(file)
        try {
            val out = StringBuilder(); var shown = 0; var found = 0
            fun folder(f: PSTFolder, path: String, depth: Int) {
                val name = if (path.isEmpty()) f.displayName else "$path / ${f.displayName}"
                if (f.contentCount > 0) {
                    found += f.contentCount
                    out.append("<h2>${escapeHtml(name)} (${f.contentCount})</h2>")
                    while (shown < MAX_MESSAGES && out.length < 6_000_000) {
                        val item = (try { f.nextChild } catch (e: Exception) { null }) ?: break
                        if (item is PSTMessage) runCatching { message(item) }.getOrNull()?.let { out.append(it); shown++ }
                    }
                }
                if (depth < 20 && f.hasSubfolders()) for (s in f.subFolders) runCatching { folder(s, if (depth == 0) "" else name, depth + 1) }
            }
            folder(pst.rootFolder, "", 0)
            require(found > 0) { "No messages in this Outlook file" }
            return ParsedOfficeDocument.RichHtml("Outlook data file", "$found items" + (if (shown < found) "; $shown are shown" else "") + ". Tap a message to open or close it.", out.toString())
        } finally { pst.close() }
    }

    private fun message(m: PSTMessage): String {
        val date = (m.messageDeliveryTime ?: m.clientSubmitTime)?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(it) }.orEmpty()
        val files = (0 until m.numberOfAttachments).mapNotNull { i -> runCatching { m.getAttachment(i).let { it.longFilename.ifBlank { it.filename } } }.getOrNull()?.ifBlank { null } }
        val plain = m.body.orEmpty().take(200_000)
        val html = if (plain.isBlank()) m.bodyHTML.orEmpty().take(200_000) else null
        val body = EmailParsers.build("PST", m.subject.orEmpty(), listOf(m.senderName.orEmpty(), m.senderEmailAddress.orEmpty()).filter { it.isNotBlank() && !it.startsWith("/") }.distinct().joinToString(" – "), m.displayTo.orEmpty(), m.displayCC.orEmpty(), date, html, plain, files).bodyHtml
        return "<details><summary><b>${escapeHtml(m.subject.orEmpty().ifBlank { "(no subject)" })}</b> ${escapeHtml(m.senderName.orEmpty())} $date</summary>$body</details>"
    }

    private const val MAX_MESSAGES = 500
}

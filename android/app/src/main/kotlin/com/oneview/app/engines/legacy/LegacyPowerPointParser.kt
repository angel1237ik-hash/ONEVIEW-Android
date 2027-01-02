package com.oneview.app.engines.legacy

import com.oneview.app.engines.office.OfficeEncryptedException
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.office.SlideData
import com.oneview.app.engines.structured.StructuredParsers.escapeHtml

/** PowerPoint 97-2003 (.ppt): slide text in reading order, titles, pictures and speaker notes. */
object LegacyPowerPointParser {

    private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024

    private class Record(val type: Int, val instance: Int, val isContainer: Boolean, val body: Int, val size: Int)
    private class Shape(val top: Int, val left: Int, val isTitle: Boolean, val html: String, val plain: String)
    private class Text(val type: Int, val value: String)

    fun parse(ole: OleFile): ParsedOfficeDocument.Deck {
        val data = requireNotNull(ole.stream("PowerPoint Document")) { "Missing PowerPoint Document stream" }
        val user = requireNotNull(ole.stream("Current User")) { "Missing Current User stream" }
        if (user.i32(12) == 0xF3D1C4DF.toInt()) throw OfficeEncryptedException("This PowerPoint file is password-protected.")
        val pictures = ole.stream("Pictures") ?: ByteArray(0)
        val (offsets, documentId) = persistDirectory(data, user.i32(16))
        val document = recordAt(data, requireNotNull(offsets[documentId]) { "Missing document record" })
        val parts = children(data, document)

        val size = parts.firstOrNull { it.type == 1001 }
        val ratio = if (size != null && data.i32(size.body + 4) > 0) data.i32(size.body).toFloat() / data.i32(size.body + 4) else 4f / 3f
        val pictureOffsets = parts.filter { it.type == 1035 }.flatMap { descendants(data, it, 0xF007) }.map { data.i32(it.body + 28) }
        val notesById = slideList(data, parts, 2).associate { it.slideId to offsets[it.persistId] }
        var imageBudget = MAX_IMAGE_BYTES

        val slides = slideList(data, parts, 0).mapIndexedNotNull { index, entry ->
            val slide = recordAt(data, offsets[entry.persistId] ?: return@mapIndexedNotNull null)
            val shapes = descendants(data, slide, 0xF004).mapNotNull { shape ->
                val inside = children(data, shape)
                val anchor = inside.firstOrNull { it.type == 0xF010 }
                val top = if (anchor == null) 0 else if (anchor.size >= 16) data.i32(anchor.body) else data.u16(anchor.body).toShort().toInt()
                val left = if (anchor == null) 0 else if (anchor.size >= 16) data.i32(anchor.body + 4) else data.u16(anchor.body + 2).toShort().toInt()
                val texts = inside.filter { it.type == 0xF00D }.flatMap { box ->
                    val own = texts(data, children(data, box))
                    val outline = children(data, box).filter { it.type == 3998 }.mapNotNull { entry.texts.getOrNull(data.i32(it.body)) }
                    own + outline
                }
                val picture = pictureIndex(data, inside)?.let { pictureOffsets.getOrNull(it - 1) }?.takeIf { it >= 0 }?.let { at ->
                    val length = pictures.i32(at + 4)
                    if (length in 1..imageBudget) inlineImage(pictures, at + 8, length)?.also { imageBudget -= length } else null
                }
                val isTitle = texts.any { it.type == 0 || it.type == 6 }
                val plain = texts.joinToString(" ") { it.value }.replace(Regex("[\\r\\u000B\\s]+"), " ").trim()
                val html = picture.orEmpty() + texts.joinToString("") { render(it, isTitle) }
                if (html.isBlank()) null else Shape(top, left, isTitle, html, plain)
            }.sortedWith(compareByDescending<Shape> { it.isTitle }.thenBy { it.top }.thenBy { it.left })

            val title = shapes.firstOrNull { it.isTitle }?.plain.orEmpty()
            val notesId = children(data, slide).firstOrNull { it.type == 1007 }?.let { data.i32(it.body + 16) } ?: 0
            val notes = notesById[notesId].takeIf { notesId != 0 }?.let { at ->
                descendants(data, recordAt(data, at), 0xF00D).flatMap { texts(data, children(data, it)) }
                    .filter { it.type == 2 }.joinToString("\n") { it.value.replace('\r', '\n').replace('\u000B', '\n').trim() }
            }?.takeIf { it.isNotBlank() }
            SlideData(
                index = index,
                title = title.ifBlank { "Slide ${index + 1}" },
                bodyHtml = shapes.joinToString("") { it.html }.ifBlank { "<p><em>(No text or picture on this slide)</em></p>" },
                speakerNotes = notes,
                aspectRatio = ratio
            )
        }
        require(slides.isNotEmpty()) { "No slides found" }
        return ParsedOfficeDocument.Deck(
            formatLabel = "PPT",
            fidelityNote = "PowerPoint 97-2003 view: slide text, pictures and speaker notes in reading order. Exact positions, backgrounds and animations are not shown.",
            slides = slides
        )
    }

    private fun render(text: Text, isTitle: Boolean): String {
        val lines = text.value.trimEnd('\r').split('\r').filter { it.isNotBlank() }
            .map { escapeHtml(it).replace("\u000B", "<br>").replace("\t", "&emsp;") }
        return when {
            lines.isEmpty() -> ""
            isTitle -> "<h2>${lines.joinToString("<br>")}</h2>"
            text.type == 1 && lines.size > 1 -> lines.joinToString("", "<ul>", "</ul>") { "<li>$it</li>" }
            else -> lines.joinToString("") { "<p>$it</p>" }
        }
    }

    private class SlideEntry(val persistId: Int, val slideId: Int, val texts: List<Text>)

    private fun slideList(data: ByteArray, parts: List<Record>, instance: Int): List<SlideEntry> {
        val list = parts.firstOrNull { it.type == 4080 && it.instance == instance } ?: return emptyList()
        val items = children(data, list)
        val starts = items.indices.filter { items[it].type == 1011 }
        return starts.mapIndexed { i, start ->
            val end = starts.getOrElse(i + 1) { items.size }
            SlideEntry(data.i32(items[start].body), data.i32(items[start].body + 12), texts(data, items.subList(start + 1, end)))
        }
    }

    private fun texts(data: ByteArray, records: List<Record>): List<Text> {
        val out = ArrayList<Text>()
        var type = 4
        for (r in records) when (r.type) {
            3999 -> type = data.i32(r.body)
            4000 -> out.add(Text(type, data.utf16(r.body, r.size / 2)))
            4008 -> out.add(Text(type, String(data.slice(r.body, r.size), Charsets.ISO_8859_1)))
        }
        return out
    }

    private fun pictureIndex(data: ByteArray, shape: List<Record>): Int? {
        for (options in shape.filter { it.type == 0xF00B }) {
            for (i in 0 until options.instance) {
                val at = options.body + i * 6
                if (data.u16(at) and 0x3FFF == 0x0104) return data.i32(at + 2)
            }
        }
        return null
    }

    /** Later edits are appended to the file, so the newest offset for each persisted object wins. */
    private fun persistDirectory(data: ByteArray, currentEdit: Int): Pair<Map<Int, Int>, Int> {
        val offsets = HashMap<Int, Int>()
        val seen = HashSet<Int>()
        var edit = currentEdit
        val documentId = data.i32(edit + 8 + 16)
        while (edit > 0 && seen.add(edit)) {
            val directory = recordAt(data, data.i32(edit + 8 + 12))
            var at = directory.body
            while (at < directory.body + directory.size) {
                val head = data.i32(at)
                val first = head and 0xFFFFF
                val count = head ushr 20
                for (i in 0 until count) offsets.putIfAbsent(first + i, data.i32(at + 4 + i * 4))
                at += 4 + count * 4
            }
            edit = data.i32(edit + 8 + 8)
        }
        return offsets to documentId
    }

    private fun recordAt(data: ByteArray, at: Int): Record {
        val head = data.u16(at)
        val size = data.i32(at + 4).coerceIn(0, (data.size - at - 8).coerceAtLeast(0))
        return Record(data.u16(at + 2), head ushr 4, head and 0xF == 0xF, at + 8, size)
    }

    private fun children(data: ByteArray, parent: Record): List<Record> {
        val out = ArrayList<Record>()
        var at = parent.body
        while (at + 8 <= parent.body + parent.size) {
            val record = recordAt(data, at)
            out.add(record)
            at = record.body + record.size
        }
        return out
    }

    private fun descendants(data: ByteArray, parent: Record, type: Int, depth: Int = 0): List<Record> {
        if (depth > 24) return emptyList()
        return children(data, parent).flatMap {
            when {
                it.type == type -> listOf(it)
                it.isContainer -> descendants(data, it, type, depth + 1)
                else -> emptyList()
            }
        }
    }
}

package com.oneview.app.engines.legacy

/** Last resort for files no viewer understands: readable text found inside plus a hex dump. */
object BinaryInspector {

    private const val HEX_BYTES = 16 * 1024
    private val STRINGS = Regex("[\\x20-\\x7E]{6,}")

    fun describe(name: String, totalBytes: Long?, head: ByteArray): String = buildString {
        append("ONEVIEW has no dedicated viewer for this file type, so this is its raw content.\n\n")
        append("File: ").append(name).append('\n')
        append("Size: ").append(totalBytes ?: head.size.toLong()).append(" bytes\n\n")
        val ascii = STRINGS.findAll(String(head, Charsets.ISO_8859_1)).map { it.value.trim() }
        val wide = STRINGS.findAll(String(head, Charsets.UTF_16LE)).map { it.value.trim() }
        val found = (ascii + wide).filter { s -> s.count { it.isLetterOrDigit() } * 2 > s.length }.distinct().take(300).toList()
        if (found.isNotEmpty()) {
            append("READABLE TEXT INSIDE\n")
            found.forEach { append(it.take(300)).append('\n') }
            append('\n')
        }
        append("HEX VIEW (first ").append(minOf(head.size, HEX_BYTES)).append(" bytes)\n")
        for (at in 0 until minOf(head.size, HEX_BYTES) step 8) {
            append(at.toString(16).padStart(6, '0')).append("  ")
            for (i in 0 until 8) append(if (at + i < head.size) head.u8(at + i).toString(16).padStart(2, '0') else "  ").append(' ')
            append(' ')
            for (i in at until minOf(at + 8, head.size)) append(head.u8(i).let { if (it in 0x20..0x7E) it.toChar() else '.' })
            append('\n')
        }
    }
}

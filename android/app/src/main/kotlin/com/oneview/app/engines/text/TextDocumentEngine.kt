package com.oneview.app.engines.text

import android.content.ContentResolver
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.engines.structured.StructuredParsers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.charset.Charset

data class DecodedText(
    val text: String,
    val isTruncated: Boolean,
    val charsetName: String
)

/**
 * Pure JVM-testable text decoder with BOM detection (UTF-8, UTF-16 LE/BE), a Windows-1252
 * fallback for legacy files that are not valid UTF-8, and bounded memory truncation.
 */
object TextStreamDecoder {

    fun decode(input: InputStream, maxChars: Int = 512_000): DecodedText {
        // A character needs at most 4 bytes in every supported charset.
        val maxBytes = maxChars.toLong() * 4L + 4L
        val collected = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var moreBytesAvailable = false
        while (true) {
            val read = input.read(chunk)
            if (read <= 0) break
            val room = (maxBytes - collected.size()).toInt()
            if (read > room) {
                collected.write(chunk, 0, room)
                moreBytesAvailable = true
                break
            }
            collected.write(chunk, 0, read)
        }
        val bom = collected.toByteArray()
        val bomRead = bom.size

        var charset: Charset = Charsets.UTF_8
        var skipBytes = 0
        if (bomRead >= 3 &&
            bom[0] == 0xEF.toByte() && bom[1] == 0xBB.toByte() && bom[2] == 0xBF.toByte()
        ) {
            charset = Charsets.UTF_8
            skipBytes = 3
        } else if (bomRead >= 2 && bom[0] == 0xFF.toByte() && bom[1] == 0xFE.toByte()) {
            charset = Charsets.UTF_16LE
            skipBytes = 2
        } else if (bomRead >= 2 && bom[0] == 0xFE.toByte() && bom[1] == 0xFF.toByte()) {
            charset = Charsets.UTF_16BE
            skipBytes = 2
        } else if (isLegacySingleByteText(bom)) {
            charset = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
        }

        val text = String(bom, skipBytes, bom.size - skipBytes, charset)
        return DecodedText(
            text = if (text.length > maxChars) text.substring(0, maxChars) else text,
            isTruncated = moreBytesAvailable || text.length > maxChars,
            charsetName = charset.name()
        )
    }

    /**
     * True when the bytes contain more broken than valid multi-byte UTF-8 sequences. A few
     * damaged bytes inside real UTF-8 text therefore do not switch the whole file over.
     */
    private fun isLegacySingleByteText(bytes: ByteArray): Boolean {
        var valid = 0
        var broken = 0
        var i = 0
        while (i < bytes.size) {
            val lead = bytes[i].toInt() and 0xFF
            if (lead < 0x80) {
                i++
                continue
            }
            val length = when (lead) {
                in 0xC2..0xDF -> 2
                in 0xE0..0xEF -> 3
                in 0xF0..0xF4 -> 4
                else -> 0
            }
            val end = i + length
            val available = minOf(end, bytes.size)
            val continues = length > 0 && (i + 1 until available).all { (bytes[it].toInt() and 0xC0) == 0x80 }
            when {
                continues && end <= bytes.size -> {
                    valid++
                    i = end
                }
                // A sequence cut off by the size limit says nothing either way.
                continues && available - i > 1 -> i = available
                else -> {
                    broken++
                    i++
                }
            }
        }
        return broken > valid
    }
}

class TextDocumentEngine(
    private val contentResolver: ContentResolver,
    private val maxChars: Int = 512_000
) : DocumentEngine {

    override val engineId: EngineId = EngineId.TEXT_ENGINE
    override val displayName: String = "UTF Text & Structured Data Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_2
    override val supportedExtensions: Set<String> = setOf(
        "txt", "log", "json", "xml", "xsl", "xsd", "yaml", "yml", "csv", "tsv", "ini", "cfg", "conf", "rst"
    )
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.TEXT_ENGINE

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        try {
            val decoded = contentResolver.openInputStream(uri)?.use { input ->
                TextStreamDecoder.decode(input, maxChars = maxChars)
            } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            val ext = metadata.extension.lowercase()
            var formattedText = decoded.text
            var formatWarning: String? = null
            var tableData: ParsedTableData? = null

            when {
                ext == "csv" || metadata.detectedMimeType == "text/csv" -> {
                    tableData = runCatching {
                        StructuredParsers.parseCsvTable(decoded.text, sheetName = metadata.displayName)
                    }.getOrNull()
                }
                ext == "tsv" || metadata.detectedMimeType == "text/tab-separated-values" -> {
                    tableData = runCatching {
                        StructuredParsers.parseCsvTable(decoded.text, preferredDelimiter = '\t', sheetName = metadata.displayName)
                    }.getOrNull()
                }
                ext == "json" || metadata.detectedMimeType == "application/json" -> {
                    val res = StructuredParsers.formatJson(decoded.text)
                    formattedText = res.content
                    formatWarning = res.warning
                }
                ext in setOf("xml", "xsl", "xsd") || metadata.detectedMimeType in setOf("text/xml", "application/xml") -> {
                    val res = StructuredParsers.formatXml(decoded.text)
                    formattedText = res.content
                    formatWarning = res.warning
                }
            }

            LoadResult.Success(
                TextDocumentSession(
                    metadata = metadata,
                    text = decoded.text,
                    formattedText = formattedText,
                    formatWarning = formatWarning,
                    tableData = tableData,
                    isTruncated = decoded.isTruncated,
                    charsetName = decoded.charsetName
                )
            )
        } catch (se: SecurityException) {
            LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = se.message), metadata)
        } catch (fnf: FileNotFoundException) {
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = fnf.message), metadata)
        } catch (oom: OutOfMemoryError) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = oom.message), metadata)
        } catch (t: Throwable) {
            LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = t.message), metadata)
        }
    }
}

class TextDocumentSession(
    override val metadata: DocumentMetadata,
    val text: String,
    val isTruncated: Boolean,
    val formattedText: String = text,
    val formatWarning: String? = null,
    val tableData: ParsedTableData? = null,
    val charsetName: String = "UTF-8"
) : DocumentSession {
    override val engineId: EngineId = EngineId.TEXT_ENGINE
    override val pageCount: Int = 1
    override val supportsSearch: Boolean = true
    override val supportsPassword: Boolean = false
    override fun close() = Unit
}

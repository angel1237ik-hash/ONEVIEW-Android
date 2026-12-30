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
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.Charset

data class DecodedText(
    val text: String,
    val isTruncated: Boolean,
    val charsetName: String
)

/**
 * Pure JVM-testable text decoder with BOM detection (UTF-8, UTF-16 LE/BE)
 * and bounded memory truncation.
 */
object TextStreamDecoder {

    fun decode(input: InputStream, maxChars: Int = 512_000): DecodedText {
        val buffered = BufferedInputStream(input, 16 * 1024)
        buffered.mark(4)
        val bom = ByteArray(4)
        val bomRead = buffered.read(bom)
        buffered.reset()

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
        }

        if (skipBytes > 0) {
            var remainingSkip = skipBytes.toLong()
            while (remainingSkip > 0) {
                val skipped = buffered.skip(remainingSkip)
                if (skipped <= 0) {
                    if (buffered.read() == -1) break
                    remainingSkip--
                } else {
                    remainingSkip -= skipped
                }
            }
        }

        val sb = StringBuilder()
        var truncated = false
        BufferedReader(InputStreamReader(buffered, charset)).use { reader ->
            val buf = CharArray(8192)
            while (true) {
                val read = reader.read(buf)
                if (read <= 0) break
                val remaining = maxChars - sb.length
                if (remaining <= 0) {
                    truncated = true
                    break
                }
                if (read > remaining) {
                    sb.append(buf, 0, remaining)
                    truncated = true
                    break
                }
                sb.append(buf, 0, read)
            }
        }

        return DecodedText(
            text = sb.toString(),
            isTruncated = truncated,
            charsetName = charset.name()
        )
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

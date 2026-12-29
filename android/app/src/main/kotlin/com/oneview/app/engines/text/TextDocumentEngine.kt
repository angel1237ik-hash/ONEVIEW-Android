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
    override val displayName: String = "UTF Text Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_2
    override val supportedExtensions: Set<String> = setOf(
        "txt", "log", "md", "markdown", "json", "xml", "yaml", "yml", "csv", "tsv", "ini", "cfg", "conf", "rst"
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

            LoadResult.Success(TextDocumentSession(metadata, decoded.text, decoded.isTruncated))
        } catch (se: SecurityException) {
            LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = se.message), metadata)
        } catch (fnf: FileNotFoundException) {
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = fnf.message), metadata)
        } catch (t: Throwable) {
            LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = t.message), metadata)
        }
    }
}

class TextDocumentSession(
    override val metadata: DocumentMetadata,
    val text: String,
    val isTruncated: Boolean
) : DocumentSession {
    override val engineId: EngineId = EngineId.TEXT_ENGINE
    override val pageCount: Int = 1
    override val supportsSearch: Boolean = true
    override val supportsPassword: Boolean = false
    override fun close() = Unit
}

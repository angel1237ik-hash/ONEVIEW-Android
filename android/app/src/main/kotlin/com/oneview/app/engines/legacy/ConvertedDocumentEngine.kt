package com.oneview.app.engines.legacy

import android.content.ContentResolver
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.io.ArchiveLimitException
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.office.OfficeEncryptedException
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.text.TextDocumentSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/** Picks the parser from the file's content, so a wrong or missing extension does not matter. */
object ConvertedDocuments {

    fun parse(bytes: ByteArray, extension: String): ParsedOfficeDocument {
        if (bytes.size >= 8 && bytes.i32(0) == 0xE011CFD0.toInt()) {
            val ole = OleFile(bytes)
            val names = ole.streamNames
            return when {
                "EncryptedPackage" in names -> throw OfficeEncryptedException("This Office file is password-protected.")
                "WordDocument" in names -> LegacyWordParser.parse(ole)
                "Workbook" in names || "Book" in names -> LegacyExcelParser.parseXls(ole)
                "PowerPoint Document" in names -> LegacyPowerPointParser.parse(ole)
                names.any { it.startsWith("__substg1.0_") || it == "__properties_version1.0" } -> EmailParsers.parseMsg(ole)
                else -> com.oneview.app.engines.extra.DataParsers.compound(ole)
            }
        }
        val isZip = bytes.u16(0) == 0x4B50
        return when {
            extension == "xlsb" -> LegacyExcelParser.parseXlsb(bytes.inputStream())
            extension == "odg" || extension == "otg" -> OfficeParsers.parseOdp(bytes.inputStream())
            extension == "eml" -> EmailParsers.parseEml(bytes)
            extension == "fb2" || (!isZip && String(bytes.slice(0, 600), Charsets.ISO_8859_1).contains("<FictionBook")) -> EbookParsers.parseFb2(bytes)
            String(bytes.slice(60, 8), Charsets.ISO_8859_1) in setOf("BOOKMOBI", "TEXtREAd") -> EbookParsers.parseMobi(bytes)
            isZip && extension in setOf("doc", "dot") -> OfficeParsers.parseDocx(bytes.inputStream())
            isZip && extension in setOf("xls", "xlt") -> OfficeParsers.parseXlsx(bytes.inputStream())
            isZip && extension in setOf("ppt", "pps", "pot") -> OfficeParsers.parsePptx(bytes.inputStream())
            else -> throw IllegalArgumentException("Unrecognized document content")
        }
    }
}

/** DOC, XLS, XLSB, PPT, ODG, FB2, MOBI, EML and MSG files shown with the shared Office viewers. */
class ConvertedDocumentEngine(private val contentResolver: ContentResolver) : DocumentEngine {
    override val engineId = EngineId.CONVERTED_ENGINE
    override val displayName = "Legacy Office, E-book & Email Engine"
    override val capabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions = setOf("doc", "xls", "xlsb", "ppt", "odg", "fb2", "mobi", "azw", "azw3", "eml", "msg")
    override val isEditable = false

    override fun canHandle(metadata: DocumentMetadata) = metadata.engineId == EngineId.CONVERTED_ENGINE

    override suspend fun open(uri: Uri, metadata: DocumentMetadata, password: String?): LoadResult<DocumentSession> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { SafeZipReader.readBounded(it, MAX_FILE_BYTES) }
                    ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)
                LoadResult.Success(OfficeDocumentSession(metadata, ConvertedDocuments.parse(bytes, metadata.extension.lowercase())))
            } catch (e: OfficeEncryptedException) {
                LoadResult.Failure(
                    DocumentError.PasswordRequired(userTitle = "Protected document", userMessage = e.message + " Open it with the app that created it."),
                    metadata
                )
            } catch (e: SecurityException) {
                LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = e.message), metadata)
            } catch (e: FileNotFoundException) {
                LoadResult.Failure(DocumentError.FileNotFound(diagnostic = e.message), metadata)
            } catch (e: ArchiveLimitException) {
                LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = e.message), metadata)
            } catch (e: OutOfMemoryError) {
                LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = e.message), metadata)
            } catch (e: Exception) {
                LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = e.message), metadata)
            }
        }

    private companion object { const val MAX_FILE_BYTES = 64L * 1024 * 1024 }
}

/** Must be the last engine: accepts every file nothing else could claim. */
class BinaryFallbackEngine(private val contentResolver: ContentResolver) : DocumentEngine {
    override val engineId = EngineId.UNSUPPORTED
    override val displayName = "Raw File Inspector"
    override val capabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions = emptySet<String>()
    override val isEditable = false

    override fun canHandle(metadata: DocumentMetadata) = true

    override suspend fun open(uri: Uri, metadata: DocumentMetadata, password: String?): LoadResult<DocumentSession> =
        withContext(Dispatchers.IO) {
            try {
                val head = contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(256 * 1024)
                    var size = 0
                    while (size < buffer.size) { val n = input.read(buffer, size, buffer.size - size); if (n <= 0) break; size += n }
                    buffer.copyOf(size)
                } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)
                LoadResult.Success(
                    TextDocumentSession(
                        metadata = metadata,
                        text = BinaryInspector.describe(metadata.displayName, metadata.sizeBytes, head),
                        isTruncated = false
                    )
                )
            } catch (e: SecurityException) {
                LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = e.message), metadata)
            } catch (e: FileNotFoundException) {
                LoadResult.Failure(DocumentError.FileNotFound(diagnostic = e.message), metadata)
            } catch (e: Exception) {
                LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = e.message), metadata)
            }
        }
}

package com.oneview.app.engines.office

import android.content.ContentResolver
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.io.UnsafeArchiveException
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.structured.StructuredParsers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/**
 * Offline OOXML & OpenDocument engine supporting:
 * - DOCX, DOCM, DOTX (structured paragraphs, headings, lists, tables, embedded images)
 * - XLSX, XLSM, XLTX (multi-sheet data tables & cached formula values)
 * - PPTX, PPTM, PPSX (paged slides, tables, embedded images, speaker notes)
 * - ODT, ODS, ODP (OpenDocument text, spreadsheet, presentation)
 *
 * Legacy binary formats (DOC, XLS, PPT, XLSB) are handled by ConvertedDocumentEngine.
 */
class OfficeDocumentEngine(
    private val contentResolver: ContentResolver
) : DocumentEngine {

    override val engineId: EngineId = EngineId.OFFICE_ENGINE
    override val displayName: String = "Offline Office & OpenDocument Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_1
    override val supportedExtensions: Set<String> = setOf(
        "docx", "docm", "dotx",
        "xlsx", "xlsm", "xltx",
        "pptx", "pptm", "ppsx",
        "odt", "ods", "odp"
    )
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.OFFICE_ENGINE

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        try {
            // Detect encrypted OLE2-wrapped OOXML files (e.g., password-protected .docx/.xlsx/.pptx)
            if (metadata.detectedMimeType == "application/x-ole-storage") {
                return@withContext LoadResult.Failure(
                    DocumentError.PasswordRequired(
                        userTitle = "Password-protected Office file",
                        userMessage = "This file appears encrypted (OLE2 container). Password-protected Office documents are not supported offline yet; open it with another office app.",
                        diagnostic = "ext=${metadata.extension}, signature=${metadata.signatureLabel}"
                    ),
                    metadata
                )
            }

            val parsed = contentResolver.openInputStream(uri)?.use { stream ->
                val buffered = stream.buffered()
                when (metadata.extension.lowercase()) {
                    "docx", "docm", "dotx", "dotm" -> OfficeParsers.parseDocx(buffered)
                    "xlsx", "xlsm", "xltx", "xltm", "xlam" -> OfficeParsers.parseXlsx(buffered)
                    "pptx", "pptm", "ppsx", "ppsm", "potx", "potm", "ppam" -> OfficeParsers.parsePptx(buffered)
                    "odt", "ott", "sxw", "stw" -> OfficeParsers.parseOdt(buffered)
                    "ods", "ots", "sxc", "stc" -> OfficeParsers.parseOds(buffered)
                    "odp", "otp", "sxi", "sti" -> OfficeParsers.parseOdp(buffered)
                    else -> when (metadata.detectedMimeType) {
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/vnd.ms-word.document.macroenabled.12",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.template" -> OfficeParsers.parseDocx(buffered)
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-excel.sheet.macroenabled.12",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.template" -> OfficeParsers.parseXlsx(buffered)
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "application/vnd.ms-powerpoint.presentation.macroenabled.12",
                        "application/vnd.openxmlformats-officedocument.presentationml.slideshow" -> OfficeParsers.parsePptx(buffered)
                        "application/vnd.oasis.opendocument.text" -> OfficeParsers.parseOdt(buffered)
                        "application/vnd.oasis.opendocument.spreadsheet" -> OfficeParsers.parseOds(buffered)
                        "application/vnd.oasis.opendocument.presentation" -> OfficeParsers.parseOdp(buffered)
                        else -> throw IllegalArgumentException("Unsupported Office container: ${metadata.extension}")
                    }
                }
            } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            LoadResult.Success(OfficeDocumentSession(metadata, parsed))
        } catch (enc: OfficeEncryptedException) {
            LoadResult.Failure(DocumentError.PasswordRequired(userMessage = enc.message ?: "Encrypted document."), metadata)
        } catch (ua: UnsafeArchiveException) {
            LoadResult.Failure(
                DocumentError.CorruptedDocument(
                    userTitle = "Unsafe document blocked",
                    userMessage = "This document contains unsafe internal paths and was blocked.",
                    diagnostic = ua.message
                ),
                metadata
            )
        } catch (se: SecurityException) {
            LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = se.message), metadata)
        } catch (fnf: FileNotFoundException) {
            LoadResult.Failure(DocumentError.FileNotFound(diagnostic = fnf.message), metadata)
        } catch (oom: OutOfMemoryError) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = oom.message), metadata)
        } catch (t: Throwable) {
            LoadResult.Failure(
                DocumentError.CorruptedDocument(
                    userMessage = "This Office document could not be parsed safely. It may be corrupted, encrypted, or in an unsupported legacy format.",
                    diagnostic = t.message
                ),
                metadata
            )
        }
    }
}

class OfficeDocumentSession(
    override val metadata: DocumentMetadata,
    val document: ParsedOfficeDocument
) : DocumentSession {
    override val engineId: EngineId = EngineId.OFFICE_ENGINE
    override val pageCount: Int = when (document) {
        is ParsedOfficeDocument.Deck -> document.slides.size.coerceAtLeast(1)
        is ParsedOfficeDocument.Workbook -> document.sheets.size.coerceAtLeast(1)
        is ParsedOfficeDocument.RichHtml -> 1
    }
    override val supportsSearch: Boolean = document is ParsedOfficeDocument.Workbook
    override val supportsPassword: Boolean = false

    fun renderHtmlDocument(
        isDarkTheme: Boolean,
        fontSizePx: Int,
        readerTheme: com.oneview.app.engines.structured.ReaderTheme? = null
    ): String {
        val rich = document as? ParsedOfficeDocument.RichHtml ?: return ""
        val note = """<div class="ov-note">${StructuredParsers.escapeHtml(rich.fidelityNote)}</div>"""
        return StructuredParsers.wrapOfflineHtmlDocument(
            bodyHtml = note + """<div class="ov-paper">${rich.bodyHtml}</div>""",
            isDarkTheme = isDarkTheme,
            fontSizePx = fontSizePx,
            title = metadata.displayName,
            readerTheme = readerTheme,
            maxWidthPx = 820
        )
    }

    fun renderSlideHtml(slideIndex: Int, isDarkTheme: Boolean, fontSizePx: Int): String {
        val deck = document as? ParsedOfficeDocument.Deck ?: return ""
        val slide = deck.slides.getOrNull(slideIndex.coerceIn(0, (deck.slides.size - 1).coerceAtLeast(0)))
            ?: return ""
        val defaultBg = if (isDarkTheme) "#131A2C" else "#FFFFFF"
        val cardBg = slide.bgColorHex ?: defaultBg
        val cardBorder = if (isDarkTheme) "#2A3958" else "#CBD5E1"
        val aspectPct = (100f / slide.aspectRatio.coerceIn(0.6f, 2.5f)).toInt()
        val extraCss = """
            body {
              display: flex;
              align-items: center;
              justify-content: center;
              min-height: 100vh;
              padding: 16px;
              box-sizing: border-box;
            }
            /* The page wrapper is a flex item and would otherwise shrink to the slide's text. */
            body > * { width: 100%; }
            .ov-slide {
              box-sizing: border-box;
              width: 100%;
              max-width: 960px;
              margin: 0 auto;
              background: $cardBg;
              border: 1px solid $cardBorder;
              border-radius: 14px;
              padding: 24px 28px;
              min-height: ${aspectPct.coerceIn(45, 78)}vw;
              box-shadow: 0 10px 30px rgba(0,0,0,0.16);
              display: flex;
              flex-direction: column;
              justify-content: center;
            }
            .ov-slide h2 { border-bottom: none; margin-top: 0; font-size: 1.55em; }
        """.trimIndent()
        return StructuredParsers.wrapOfflineHtmlDocument(
            bodyHtml = """<div class="ov-slide">${slide.bodyHtml}</div>""",
            isDarkTheme = isDarkTheme,
            fontSizePx = fontSizePx,
            title = slide.title,
            extraCss = extraCss
        )
    }

    override fun close() = Unit
}

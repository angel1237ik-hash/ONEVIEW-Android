package com.oneview.app.engines.epub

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
 * Real offline EPUB 2 & EPUB 3 eBook engine backed by EpubParser + sandboxed WebView.
 * Zero network access, zero JavaScript execution, DRM detection built in.
 */
class EpubDocumentEngine(
    private val contentResolver: ContentResolver
) : DocumentEngine {

    override val engineId: EngineId = EngineId.EBOOK_ENGINE
    override val displayName: String = "Offline EPUB Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_2
    override val supportedExtensions: Set<String> = setOf("epub")
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.EBOOK_ENGINE

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        try {
            val book = contentResolver.openInputStream(uri)?.use { stream ->
                EpubParser.parse(stream.buffered(), fallbackTitle = metadata.displayName)
            } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            LoadResult.Success(EpubDocumentSession(metadata, book))
        } catch (drm: EpubDrmException) {
            LoadResult.Failure(
                DocumentError.PasswordRequired(
                    userTitle = "DRM-protected eBook",
                    userMessage = drm.message ?: "This EPUB uses DRM encryption and cannot be opened in ONEVIEW.",
                    diagnostic = drm.message
                ),
                metadata
            )
        } catch (ua: UnsafeArchiveException) {
            LoadResult.Failure(
                DocumentError.CorruptedDocument(
                    userTitle = "Unsafe EPUB blocked",
                    userMessage = "This EPUB contains unsafe internal paths and was blocked.",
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
                    userMessage = "This EPUB could not be parsed. It may be corrupted or incomplete.",
                    diagnostic = t.message
                ),
                metadata
            )
        }
    }
}

class EpubDocumentSession(
    override val metadata: DocumentMetadata,
    val book: EpubBook
) : DocumentSession {
    override val engineId: EngineId = EngineId.EBOOK_ENGINE
    override val pageCount: Int = book.chapters.size.coerceAtLeast(1)
    override val supportsSearch: Boolean = false
    override val supportsPassword: Boolean = false

    fun renderChapterHtml(
        chapterIndex: Int,
        isDarkTheme: Boolean,
        fontSizePx: Int,
        readerTheme: com.oneview.app.engines.structured.ReaderTheme =
            if (isDarkTheme) com.oneview.app.engines.structured.ReaderTheme.DARK
            else com.oneview.app.engines.structured.ReaderTheme.LIGHT,
        lineHeight: Float = 1.72f
    ): String {
        val safeIdx = chapterIndex.coerceIn(0, (book.chapters.size - 1).coerceAtLeast(0))
        val chapter = book.chapters.getOrNull(safeIdx)
            ?: return StructuredParsers.wrapOfflineHtmlDocument("<p>No chapters found.</p>", isDarkTheme, fontSizePx)
        val metaParts = listOfNotNull(
            book.author?.takeIf { it.isNotBlank() },
            book.publisher?.takeIf { it.isNotBlank() },
            book.language?.uppercase()?.takeIf { it.isNotBlank() }
        )
        val header = if (safeIdx == 0) {
            val subtitle = if (metaParts.isNotEmpty()) {
                """<div style="font-size:0.86em;opacity:0.78;margin-top:4px;">${StructuredParsers.escapeHtml(metaParts.joinToString(" · "))}</div>"""
            } else ""
            """<div class="ov-note" style="margin-bottom:20px;"><strong style="font-size:1.05em;">${StructuredParsers.escapeHtml(book.title)}</strong>$subtitle</div>"""
        } else {
            ""
        }
        return StructuredParsers.wrapOfflineHtmlDocument(
            bodyHtml = header + chapter.bodyHtml,
            isDarkTheme = isDarkTheme,
            fontSizePx = fontSizePx,
            title = chapter.title,
            readerTheme = readerTheme,
            maxWidthPx = 720,
            lineHeight = lineHeight
        )
    }

    override fun close() = Unit
}

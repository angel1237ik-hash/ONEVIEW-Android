package com.oneview.app.engines.web

import android.content.ContentResolver
import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import com.oneview.app.engines.structured.StructuredParsers
import com.oneview.app.engines.text.TextStreamDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

enum class RichWebKind {
    HTML,
    SVG,
    MARKDOWN,
    RTF
}

/**
 * Offline engine for HTML, SVG, Markdown, and RTF rendered inside a locked-down
 * sandboxed WebView (JavaScript disabled, network blocked, file/content access disabled),
 * with a clean Source toggle for transparency and inspection.
 */
class RichWebDocumentEngine(
    private val contentResolver: ContentResolver,
    private val maxChars: Int = 1_000_000
) : DocumentEngine {

    override val engineId: EngineId = EngineId.HTML_SVG_ENGINE
    override val displayName: String = "Offline HTML/SVG/Markup Engine"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_2
    override val supportedExtensions: Set<String> = setOf("html", "htm", "xhtml", "svg", "md", "markdown", "rtf")
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean =
        metadata.engineId == EngineId.HTML_SVG_ENGINE

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = withContext(Dispatchers.IO) {
        try {
            val decoded = contentResolver.openInputStream(uri)?.use { stream ->
                TextStreamDecoder.decode(stream, maxChars = maxChars)
            } ?: return@withContext LoadResult.Failure(DocumentError.FileNotFound(), metadata)

            val ext = metadata.extension.lowercase()
            val kind = when {
                ext == "svg" || metadata.detectedMimeType == "image/svg+xml" -> RichWebKind.SVG
                ext == "md" || ext == "markdown" || metadata.detectedMimeType in setOf("text/markdown", "text/x-markdown") -> RichWebKind.MARKDOWN
                ext == "rtf" || metadata.detectedMimeType in setOf("application/rtf", "text/rtf") -> RichWebKind.RTF
                else -> RichWebKind.HTML
            }

            val bodyHtml = when (kind) {
                RichWebKind.SVG -> "" // wrapped by wrapOfflineSvgDocument on render
                RichWebKind.MARKDOWN -> StructuredParsers.markdownToHtml(decoded.text)
                RichWebKind.RTF -> StructuredParsers.rtfToHtml(decoded.text)
                RichWebKind.HTML -> StructuredParsers.sanitizeHtmlForOfflineView(decoded.text)
            }

            LoadResult.Success(
                RichWebDocumentSession(
                    metadata = metadata,
                    kind = kind,
                    rawSource = decoded.text,
                    sanitizedBodyOrHtml = bodyHtml,
                    isTruncated = decoded.isTruncated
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

class RichWebDocumentSession(
    override val metadata: DocumentMetadata,
    val kind: RichWebKind,
    val rawSource: String,
    val sanitizedBodyOrHtml: String,
    val isTruncated: Boolean
) : DocumentSession {
    override val engineId: EngineId = EngineId.HTML_SVG_ENGINE
    override val pageCount: Int = 1
    override val supportsSearch: Boolean = true
    override val supportsPassword: Boolean = false

    /** True for complete HTML documents, which are shown with their own styles. */
    val usesOwnPageStyle: Boolean =
        kind == RichWebKind.HTML && Regex("<(html|body)", RegexOption.IGNORE_CASE).containsMatchIn(sanitizedBodyOrHtml)

    fun buildDisplayHtml(
        isDarkTheme: Boolean,
        fontSizePx: Int,
        readerTheme: com.oneview.app.engines.structured.ReaderTheme? = null
    ): String {
        return when (kind) {
            RichWebKind.SVG -> StructuredParsers.wrapOfflineSvgDocument(
                rawSvg = rawSource,
                isDarkCanvas = isDarkTheme,
                title = metadata.displayName
            )
            RichWebKind.HTML -> {
                // If full HTML document exists, sanitize and enforce strict offline CSP meta inside <head>
                if (usesOwnPageStyle) {
                    val cspMeta = """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:;">""" +
                        // Pages without their own viewport would be laid out 980px wide with tiny text.
                        if (Regex("""<meta\b[^>]*\bname\s*=\s*["']?viewport""", RegexOption.IGNORE_CASE).containsMatchIn(sanitizedBodyOrHtml)) ""
                        else """<meta name="viewport" content="width=device-width, initial-scale=1.0">"""
                    val headMatch = Regex("""<head\b[^>]*>""", RegexOption.IGNORE_CASE).find(sanitizedBodyOrHtml)
                    if (headMatch != null) {
                        sanitizedBodyOrHtml.replaceRange(
                            headMatch.range.last + 1,
                            headMatch.range.last + 1,
                            cspMeta
                        )
                    } else {
                        "<!doctype html><html><head>$cspMeta</head>${sanitizedBodyOrHtml}</html>"
                    }
                } else {
                    StructuredParsers.wrapOfflineHtmlDocument(
                        bodyHtml = sanitizedBodyOrHtml,
                        isDarkTheme = isDarkTheme,
                        fontSizePx = fontSizePx,
                        title = metadata.displayName,
                        readerTheme = readerTheme,
                        maxWidthPx = 820
                    )
                }
            }
            RichWebKind.MARKDOWN, RichWebKind.RTF -> StructuredParsers.wrapOfflineHtmlDocument(
                bodyHtml = sanitizedBodyOrHtml,
                isDarkTheme = isDarkTheme,
                fontSizePx = fontSizePx,
                title = metadata.displayName,
                readerTheme = readerTheme,
                maxWidthPx = 820
            )
        }
    }

    override fun close() = Unit
}

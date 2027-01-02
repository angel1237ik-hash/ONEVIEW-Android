package com.oneview.app.features.viewer.viewers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.structured.ReaderTheme
import com.oneview.app.engines.web.RichWebDocumentSession
import com.oneview.app.engines.web.RichWebKind

private const val DEFAULT_TEXT_SIZE_SP = 15f

/**
 * Dedicated wrapper for rich reflowable/vector formats rendered in SandboxedOfflineWebView:
 * - Markdown, RTF, HTML, SVG (via RichWebDocumentSession) with source toggle & theme selector
 * - DOCX, ODT (via OfficeDocumentSession.RichHtml) with paper frame & theme selector
 */
@Composable
fun RichWebDocumentViewer(
    session: RichWebDocumentSession,
    showRawSource: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    findNextNonce: Int,
    onFindNext: () -> Unit,
    textSizeSp: Float,
    readerTheme: ReaderTheme,
    onSelectTheme: (ReaderTheme) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDarkSystem = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(modifier = modifier.fillMaxSize()) {
        if (session.isTruncated) {
            FidelityNoticeBanner("Large document truncated to 1,000,000 characters for memory safety.")
        }

        if (showRawSource) {
            if (showSearch) {
                FindInDocumentBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = "Search source..."
                )
            }
            val filteredSource = remember(session.rawSource, searchQuery) {
                if (searchQuery.isBlank()) session.rawSource
                else session.rawSource.lineSequence()
                    .filter { it.contains(searchQuery, ignoreCase = true) }
                    .joinToString("\n")
                    .ifEmpty { "No matching lines." }
            }
            SelectionContainer(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Text(
                    text = filteredSource,
                    fontSize = textSizeSp.sp,
                    lineHeight = (textSizeSp * 1.45f).sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        } else {
            if (session.kind == RichWebKind.MARKDOWN || session.kind == RichWebKind.RTF) {
                ReaderThemeSelectorRow(
                    selectedTheme = readerTheme,
                    onSelectTheme = onSelectTheme
                )
            }
            if (showSearch) {
                FindInDocumentBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = "Find in document...",
                    onFindNext = onFindNext
                )
            }
            val html = remember(session, isDarkSystem, textSizeSp, readerTheme) {
                session.buildDisplayHtml(
                    isDarkTheme = isDarkSystem,
                    fontSizePx = textSizeSp.toInt(),
                    readerTheme = readerTheme
                )
            }
            SandboxedOfflineWebView(
                html = html,
                findQuery = if (showSearch) searchQuery else "",
                findNextNonce = findNextNonce,
                // Web pages assume a white canvas; on the dark app background their default text is unreadable.
                pageBackground = if (session.kind == RichWebKind.HTML) android.graphics.Color.WHITE
                else android.graphics.Color.TRANSPARENT,
                // Complete web pages bring their own font sizes, so the whole page text is scaled instead.
                textZoomPercent = if (session.usesOwnPageStyle) (textSizeSp / DEFAULT_TEXT_SIZE_SP * 100).toInt() else 100,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun OfficeRichDocumentViewer(
    session: OfficeDocumentSession,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    findNextNonce: Int,
    onFindNext: () -> Unit,
    textSizeSp: Float,
    readerTheme: ReaderTheme,
    onSelectTheme: (ReaderTheme) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDarkSystem = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(modifier = modifier.fillMaxSize()) {
        ReaderThemeSelectorRow(
            selectedTheme = readerTheme,
            onSelectTheme = onSelectTheme
        )
        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Find in document...",
                onFindNext = onFindNext
            )
        }
        val html = remember(session, isDarkSystem, textSizeSp, readerTheme) {
            session.renderHtmlDocument(
                isDarkTheme = isDarkSystem,
                fontSizePx = textSizeSp.toInt(),
                readerTheme = readerTheme
            )
        }
        SandboxedOfflineWebView(
            html = html,
            findQuery = if (showSearch) searchQuery else "",
            findNextNonce = findNextNonce,
            modifier = Modifier.weight(1f)
        )
    }
}

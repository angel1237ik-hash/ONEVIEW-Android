package com.oneview.app.features.viewer.viewers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oneview.app.engines.epub.EpubDocumentSession
import com.oneview.app.engines.epub.EpubTocItem
import com.oneview.app.engines.structured.ReaderTheme

/**
 * Dedicated EPUB reader with Light / Sepia / Dark reading themes, reading progress bar,
 * chapter metadata header, find-in-chapter search, and TOC navigation dialog.
 */
@Composable
fun EbookViewer(
    session: EpubDocumentSession,
    currentChapterIndex: Int,
    readerTheme: ReaderTheme,
    onSelectTheme: (ReaderTheme) -> Unit,
    textSizeSp: Float,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    findNextNonce: Int,
    onFindNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDarkSystem = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val totalChapters = session.pageCount.coerceAtLeast(1)
    val safeChapter = currentChapterIndex.coerceIn(0, totalChapters - 1)
    val progress = ((safeChapter + 1).toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        )
        ReaderThemeSelectorRow(
            selectedTheme = readerTheme,
            onSelectTheme = onSelectTheme
        )
        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Find in chapter...",
                onFindNext = onFindNext
            )
        }
        val html = remember(session, safeChapter, isDarkSystem, textSizeSp, readerTheme) {
            session.renderChapterHtml(
                chapterIndex = safeChapter,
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

@Composable
fun EpubTocDialog(
    bookTitle: String,
    toc: List<EpubTocItem>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(bookTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            LazyColumn(modifier = Modifier.height(340.dp)) {
                itemsIndexed(toc) { _, item ->
                    val selected = item.chapterIndex == currentChapterIndex
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clickable {
                                onSelectChapter(item.chapterIndex)
                                onDismiss()
                            }
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    )
}

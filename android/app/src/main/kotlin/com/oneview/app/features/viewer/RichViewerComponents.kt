package com.oneview.app.features.viewer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.oneview.app.engines.archive.ArchiveDocumentSession
import com.oneview.app.engines.epub.EpubTocItem
import com.oneview.app.engines.structured.ParsedTableData
import com.oneview.app.features.viewer.viewers.ArchiveBrowserView as ModularArchiveBrowserView
import com.oneview.app.features.viewer.viewers.EpubTocDialog as ModularEpubTocDialog
import com.oneview.app.features.viewer.viewers.PageJumpDialog as ModularPageJumpDialog
import com.oneview.app.features.viewer.viewers.SandboxedOfflineWebView as ModularSandboxedOfflineWebView
import com.oneview.app.features.viewer.viewers.SpreadsheetViewer as ModularSpreadsheetViewer

/**
 * Backward-compatible delegating wrappers pointing to the modular viewer components
 * under com.oneview.app.features.viewer.viewers.
 */

@Composable
fun SandboxedOfflineWebView(
    html: String,
    modifier: Modifier = Modifier,
    findQuery: String = "",
    findNextNonce: Int = 0
) {
    ModularSandboxedOfflineWebView(
        html = html,
        modifier = modifier,
        findQuery = findQuery,
        findNextNonce = findNextNonce
    )
}

@Composable
fun SpreadsheetTableView(
    sheets: List<ParsedTableData>,
    selectedSheetIndex: Int,
    onSelectSheet: (Int) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showSearch: Boolean,
    fidelityNote: String? = null,
    modifier: Modifier = Modifier
) {
    ModularSpreadsheetViewer(
        sheets = sheets,
        selectedSheetIndex = selectedSheetIndex,
        onSelectSheet = onSelectSheet,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        showSearch = showSearch,
        fidelityNote = fidelityNote,
        modifier = modifier
    )
}

@Composable
fun ArchiveBrowserView(
    session: ArchiveDocumentSession,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showSearch: Boolean,
    modifier: Modifier = Modifier
) {
    ModularArchiveBrowserView(
        session = session,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        showSearch = showSearch,
        modifier = modifier
    )
}

@Composable
fun EpubTocDialog(
    bookTitle: String,
    toc: List<EpubTocItem>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModularEpubTocDialog(
        bookTitle = bookTitle,
        toc = toc,
        currentChapterIndex = currentChapterIndex,
        onSelectChapter = onSelectChapter,
        onDismiss = onDismiss
    )
}

@Composable
fun PageJumpDialog(
    label: String,
    currentPageOneBased: Int,
    totalPages: Int,
    onJumpToZeroBased: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModularPageJumpDialog(
        label = label,
        currentPageOneBased = currentPageOneBased,
        totalPages = totalPages,
        onJumpToZeroBased = onJumpToZeroBased,
        onDismiss = onDismiss
    )
}

package com.oneview.app.features.viewer

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.io.ArchiveEntryInfo
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.archive.ArchiveDocumentSession
import com.oneview.app.engines.archive.ArchivePreviewContent
import com.oneview.app.engines.epub.EpubTocItem
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.structured.ParsedTableData
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * Decodes an image byte array with power-of-2 downsampling so large photos
 * inside CBZ/ZIP archives never exhaust Android heap memory.
 */
private fun decodeSampledBitmap(bytes: ByteArray, maxDimPx: Int = 1600): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        var halfW = bounds.outWidth / 2
        var halfH = bounds.outHeight / 2
        while (halfW / sampleSize >= maxDimPx || halfH / sampleSize >= maxDimPx) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()
}

/**
 * Fully sandboxed offline WebView used strictly for local sanitized HTML, SVG,
 * Markdown, RTF, EPUB chapters, DOCX/ODT bodies, and PPTX/ODP slides.
 *
 * Reliability & security invariants enforced:
 * - JavaScript disabled (blocks active scripts)
 * - Network loads & network images blocked
 * - File/content URI access disabled
 * - All navigation/resource requests outside in-memory data: URIs rejected
 * - Native WebView instance destroyed on disposal to prevent memory leaks
 * - Supports 100% offline find-in-page search via WebView.findAllAsync
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SandboxedOfflineWebView(
    html: String,
    modifier: Modifier = Modifier,
    findQuery: String = "",
    findNextNonce: Int = 0
) {
    val context = LocalContext.current
    val lastLoadedHtml = remember { arrayOf<String?>(null) }

    val webView = remember(context) {
        WebView(context).apply {
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = false
            settings.blockNetworkLoads = true
            settings.blockNetworkImage = true
            settings.domStorageEnabled = false
            @Suppress("DEPRECATION")
            settings.databaseEnabled = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            setBackgroundColor(android.graphics.Color.TRANSPARENT)

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean = true

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val scheme = request?.url?.scheme?.lowercase()
                    return if (scheme == "data") {
                        null
                    } else {
                        WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            403,
                            "Blocked",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.stopLoading()
                webView.clearMatches()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }

    LaunchedEffect(webView, findQuery) {
        if (findQuery.isBlank()) {
            webView.clearMatches()
        } else {
            webView.findAllAsync(findQuery)
        }
    }

    LaunchedEffect(webView, findNextNonce) {
        if (findNextNonce > 0 && findQuery.isNotBlank()) {
            webView.findNext(true)
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { webView },
        update = { view ->
            if (lastLoadedHtml[0] != html) {
                lastLoadedHtml[0] = html
                view.loadDataWithBaseURL(
                    null,
                    html,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        }
    )
}

/**
 * Native Compose spreadsheet/CSV table viewer with sheet tabs, search filter,
 * Excel-style column headers (A, B, C...), and bounded row/column truncation banner.
 */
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
    val extra = LocalOneViewColors.current
    val safeSheetIdx = selectedSheetIndex.coerceIn(0, (sheets.size - 1).coerceAtLeast(0))
    val activeSheet = sheets.getOrNull(safeSheetIdx)

    Column(modifier = modifier.fillMaxSize()) {
        if (!fidelityNote.isNullOrBlank()) {
            Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = fidelityNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.secondaryText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        if (sheets.size > 1) {
            ScrollableTabRow(selectedTabIndex = safeSheetIdx, edgePadding = 12.dp) {
                sheets.forEachIndexed { idx, sheet ->
                    Tab(
                        selected = idx == safeSheetIdx,
                        onClick = { onSelectSheet(idx) },
                        text = { Text(sheet.sheetName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        if (activeSheet?.isTruncated == true) {
            Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Large sheet capped at 2,000 rows × 64 columns for smooth offline viewing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.secondaryText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Filter rows...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        if (activeSheet == null || activeSheet.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This sheet is empty.", style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText)
            }
            return@Column
        }

        val filteredRows = remember(activeSheet, searchQuery) {
            if (searchQuery.isBlank()) {
                activeSheet.rows.mapIndexed { idx, r -> idx to r }
            } else {
                activeSheet.rows.mapIndexedNotNull { idx, r ->
                    if (idx == 0 || r.any { it.contains(searchQuery, ignoreCase = true) }) idx to r else null
                }
            }
        }

        val colCount = activeSheet.maxColumns.coerceAtLeast(1)
        val hScroll = rememberScrollState()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll)
        ) {
            Row(
                modifier = Modifier
                    .background(extra.elevatedSurface)
                    .padding(vertical = 8.dp)
                    .semantics { heading() }
            ) {
                Text(
                    text = "#",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.secondaryText,
                    modifier = Modifier
                        .width(46.dp)
                        .padding(horizontal = 8.dp)
                )
                for (c in 0 until colCount) {
                    Text(
                        text = OfficeParsers.columnIndexToLabel(c),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = extra.secondaryText,
                        modifier = Modifier
                            .width(148.dp)
                            .padding(horizontal = 8.dp)
                    )
                }
            }
            HorizontalDivider()

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filteredRows, key = { it.first }) { (rowIdx, row) ->
                    val isHeaderRow = rowIdx == 0
                    Row(
                        modifier = Modifier
                            .background(
                                if (isHeaderRow) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.background
                            )
                            .padding(vertical = 9.dp)
                    ) {
                        Text(
                            text = (rowIdx + 1).toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.secondaryText,
                            modifier = Modifier
                                .width(46.dp)
                                .padding(horizontal = 8.dp)
                        )
                        for (c in 0 until colCount) {
                            Text(
                                text = row.getOrElse(c) { "" },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isHeaderRow) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .width(148.dp)
                                    .padding(horizontal = 8.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }
}

/**
 * Safe streaming archive browser for ZIP, CBZ, JAR, TAR, GZ, and TGZ.
 * Supports search filtering, cancellable loading, and sampled in-memory preview
 * for text/image entries without extracting to disk.
 */
@Composable
fun ArchiveBrowserView(
    session: ArchiveDocumentSession,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showSearch: Boolean,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<ArchivePreviewContent?>(null) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    var previewLoading by remember { mutableStateOf(false) }

    val filtered = remember(session.listing.entries, searchQuery) {
        if (searchQuery.isBlank()) session.listing.entries
        else session.listing.entries.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${session.listing.formatLabel} · ${session.listing.entries.size} entr${if (session.listing.entries.size == 1) "y" else "ies"}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                if (session.listing.totalUncompressedBytes > 0L) {
                    Text(
                        SafeZipReader.formatBytes(session.listing.totalUncompressedBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.secondaryText
                    )
                }
            }
        }

        if (session.listing.isTruncated) {
            Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Showing first 2,000 entries for safety.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.secondaryText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Search archive entries...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (searchQuery.isBlank()) "This archive contains no files." else "No matching entries.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extra.secondaryText
                )
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(filtered, key = { idx, entry -> "$idx:${entry.name}" }) { _, entry: ArchiveEntryInfo ->
                val mime = SafeZipReader.guessMimeFromPath(entry.name)
                val icon = when {
                    entry.isDirectory -> Icons.Outlined.Folder
                    mime.startsWith("image/") -> Icons.Outlined.Image
                    else -> Icons.Outlined.Description
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = if (entry.isDirectory) "Folder ${entry.displayName}" else "File ${entry.displayName}"
                        }
                        .clickable(enabled = !entry.isDirectory) {
                            previewJob?.cancel()
                            previewJob = scope.launch {
                                previewLoading = true
                                val loaded = session.loadEntryPreview(entry)
                                previewLoading = false
                                preview = loaded
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else extra.secondaryText
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entry.directory.isNotEmpty()) {
                            Text(
                                entry.directory,
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (!entry.isDirectory && entry.uncompressedSize > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            SafeZipReader.formatBytes(entry.uncompressedSize),
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.secondaryText
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }

    if (previewLoading) {
        AlertDialog(
            onDismissRequest = {
                previewJob?.cancel()
                previewLoading = false
            },
            confirmButton = {
                TextButton(onClick = {
                    previewJob?.cancel()
                    previewLoading = false
                }) { Text("Cancel") }
            },
            title = { Text("Loading entry...") },
            text = { Text("Reading safely in memory without extracting to disk.") }
        )
    }

    when (val current = preview) {
        is ArchivePreviewContent.TextPreview -> {
            AlertDialog(
                onDismissRequest = { preview = null },
                confirmButton = { TextButton(onClick = { preview = null }) { Text("Close") } },
                title = {
                    Text(
                        current.entryName.substringAfterLast('/'),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (current.isTruncated) {
                            Text(
                                "Truncated to 512 KB for memory safety.",
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.secondaryText
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            current.text,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            )
        }
        is ArchivePreviewContent.ImagePreview -> {
            val bitmap = remember(current.bytes) {
                decodeSampledBitmap(current.bytes, maxDimPx = 1600)
            }
            AlertDialog(
                onDismissRequest = { preview = null },
                confirmButton = { TextButton(onClick = { preview = null }) { Text("Close") } },
                title = {
                    Text(
                        current.entryName.substringAfterLast('/'),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = current.entryName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                        )
                    } else {
                        Text("Could not decode image preview.")
                    }
                }
            )
        }
        is ArchivePreviewContent.UnsupportedPreview -> {
            AlertDialog(
                onDismissRequest = { preview = null },
                confirmButton = { TextButton(onClick = { preview = null }) { Text("Close") } },
                title = { Text(current.entryName.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = { Text(current.reason) }
            )
        }
        null -> Unit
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

@Composable
fun PageJumpDialog(
    label: String,
    currentPageOneBased: Int,
    totalPages: Int,
    onJumpToZeroBased: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember(currentPageOneBased) { mutableStateOf(currentPageOneBased.toString()) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..totalPages

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (parsed != null) {
                        onJumpToZeroBased(parsed - 1)
                        onDismiss()
                    }
                }
            ) { Text("Go") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        title = { Text("Jump to $label") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) input = it },
                singleLine = true,
                label = { Text("1 to $totalPages") },
                isError = input.isNotEmpty() && !valid,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (valid && parsed != null) {
                            onJumpToZeroBased(parsed - 1)
                            onDismiss()
                        }
                    }
                )
            )
        }
    )
}

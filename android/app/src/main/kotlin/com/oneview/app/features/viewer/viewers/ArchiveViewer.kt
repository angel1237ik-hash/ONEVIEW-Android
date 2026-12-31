package com.oneview.app.features.viewer.viewers

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.io.ArchiveEntryInfo
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.engines.archive.ArchiveDocumentSession
import com.oneview.app.engines.archive.ArchivePreviewContent
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Dual-mode Archive Viewer:
 * - CBZ comic reader mode (HorizontalPager + sampled image bitmaps + pinch/double-tap zoom)
 * - Safe sorted archive browser mode (ZIP, CBZ, JAR, TAR, GZ, TGZ) with in-memory entry preview.
 */
@Composable
fun ArchiveViewer(
    session: ArchiveDocumentSession,
    comicMode: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showSearch: Boolean,
    modifier: Modifier = Modifier
) {
    val imageEntries = remember(session.listing.entries) {
        session.listing.entries
            .filter { entry ->
                !entry.isDirectory &&
                    SafeZipReader.guessMimeFromPath(entry.name).let { mime ->
                        mime.startsWith("image/") && mime != "image/svg+xml"
                    }
            }
            .sortedBy { it.name.lowercase() }
    }

    if (comicMode && session.isZipFamily && imageEntries.isNotEmpty()) {
        CbzComicReader(
            session = session,
            imageEntries = imageEntries,
            modifier = modifier
        )
    } else {
        ArchiveBrowserView(
            session = session,
            searchQuery = searchQuery,
            onSearchQueryChange = onSearchQueryChange,
            showSearch = showSearch,
            modifier = modifier
        )
    }
}

@Composable
private fun CbzComicReader(
    session: ArchiveDocumentSession,
    imageEntries: List<ArchiveEntryInfo>,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { imageEntries.size })

    Column(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = imageEntries.getOrNull(pagerState.currentPage)?.displayName.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${pagerState.currentPage + 1} / ${imageEntries.size}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) { pageIdx ->
            val entry = imageEntries[pageIdx]
            var bitmap by remember(session, entry.name) { mutableStateOf<Bitmap?>(null) }
            var errorText by remember(session, entry.name) { mutableStateOf<String?>(null) }
            var scale by remember(entry.name) { mutableFloatStateOf(1f) }
            var offsetX by remember(entry.name) { mutableFloatStateOf(0f) }
            var offsetY by remember(entry.name) { mutableFloatStateOf(0f) }
            val latestScale by rememberUpdatedState(scale)
            val latestOffsetX by rememberUpdatedState(offsetX)
            val latestOffsetY by rememberUpdatedState(offsetY)

            LaunchedEffect(session, entry.name) {
                val content = session.loadEntryPreview(entry)
                when (content) {
                    is ArchivePreviewContent.ImagePreview -> {
                        val decoded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            decodeSampledBitmap(content.bytes, maxDimPx = 1800)
                        }
                        bitmap = decoded
                        if (decoded == null) errorText = "Could not decode image."
                    }
                    is ArchivePreviewContent.UnsupportedPreview -> errorText = content.reason
                    is ArchivePreviewContent.TextPreview -> errorText = "Entry is not an image."
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(entry.name) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (latestScale > 1.1f) {
                                    scale = 1f; offsetX = 0f; offsetY = 0f
                                } else {
                                    scale = 2.25f
                                }
                            }
                        )
                    }
                    .pointerInput(entry.name) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    val newScale = (latestScale * event.calculateZoom()).coerceIn(1f, 4f)
                                    val pan = event.calculatePan()
                                    scale = newScale
                                    if (newScale > 1.01f) {
                                        val maxPanX = (size.width * (newScale - 1f)) / 2f
                                        val maxPanY = (size.height * (newScale - 1f)) / 2f
                                        offsetX = (latestOffsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                        offsetY = (latestOffsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                                    } else {
                                        offsetX = 0f; offsetY = 0f
                                    }
                                    pressed.forEach { it.consume() }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                when {
                    errorText != null -> Text(errorText ?: "Failed to load page.", color = Color.LightGray)
                    bmp == null -> CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                    else -> Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Comic page ${pageIdx + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
            }
        }
    }
}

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
    var sortBySize by remember { mutableStateOf(false) }

    val folderCount = remember(session.listing.entries) { session.listing.entries.count { it.isDirectory } }
    val fileCount = remember(session.listing.entries) { session.listing.entries.count { !it.isDirectory } }

    val filtered = remember(session.listing.entries, searchQuery, sortBySize) {
        val base = if (searchQuery.isBlank()) session.listing.entries
        else session.listing.entries.filter { it.name.contains(searchQuery, ignoreCase = true) }
        if (sortBySize) base.sortedByDescending { it.uncompressedSize }
        else base.sortedWith(compareBy<ArchiveEntryInfo> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${session.listing.formatLabel} · $fileCount files, $folderCount folders",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (session.listing.totalUncompressedBytes > 0L) {
                    Text(
                        SafeZipReader.formatBytes(session.listing.totalUncompressedBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.secondaryText
                    )
                }
                IconButton(
                    onClick = { sortBySize = !sortBySize },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SortByAlpha,
                        contentDescription = if (sortBySize) "Sort by name" else "Sort by size",
                        tint = if (sortBySize) MaterialTheme.colorScheme.primary else extra.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (session.listing.isTruncated) {
            FidelityNoticeBanner("Showing first 2,000 entries for safety.")
        }

        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search archive entries..."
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

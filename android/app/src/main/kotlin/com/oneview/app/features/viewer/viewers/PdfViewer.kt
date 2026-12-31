package com.oneview.app.features.viewer.viewers

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.designsystem.OneViewErrorState
import com.oneview.app.engines.pdf.ClosedPdfSessionException
import com.oneview.app.engines.pdf.PdfDocumentSession
import kotlinx.coroutines.CancellationException

/**
 * Continuous vertical multi-page PDF viewer supporting mixed portrait/landscape
 * page aspect ratios, pinch/double-tap zoom, horizontal pan when zoomed,
 * fit-to-width vs fit-screen mode, and page-index tracking synced with the parent bar.
 */
@Composable
fun PdfContinuousViewer(
    session: PdfDocumentSession,
    currentPage: Int,
    onVisiblePageChange: (Int) -> Unit,
    fitToWidth: Boolean,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    onTransformChange: (newScale: Float, newOffsetX: Float, newOffsetY: Float) -> Unit,
    onOpenWithAnotherApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val maxPageIndex = (session.pageCount - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentPage.coerceIn(0, maxPageIndex)
    )
    val orientation = LocalConfiguration.current.orientation
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val canvasBg = if (isDark) Color(0xFF0A0E17) else Color(0xFFE9EDF3)
    var lastRequestedJump by remember(session) { mutableStateOf(currentPage) }
    var userHasScrolled by remember(session) { mutableStateOf(false) }
    var programmaticScroll by remember(session) { mutableStateOf(false) }

    // Scroll programmatically when user picks a page from Jump / Thumbnails / Prev / Next
    LaunchedEffect(session, currentPage) {
        if (currentPage != lastRequestedJump) {
            userHasScrolled = false
            lastRequestedJump = currentPage
            programmaticScroll = true
            try {
                listState.scrollToItem(currentPage.coerceIn(0, maxPageIndex))
            } finally {
                programmaticScroll = false
            }
        }
    }

    // Re-anchor the active page after orientation changes so tall portrait pages
    // in landscape view do not push the active page out of the viewport.
    LaunchedEffect(session, orientation) {
        userHasScrolled = false
        val target = currentPage.coerceIn(0, maxPageIndex)
        lastRequestedJump = target
        programmaticScroll = true
        try {
            listState.scrollToItem(target)
        } finally {
            programmaticScroll = false
        }
    }

    // Track most prominent visible page as user scrolls continuously
    val detectedPage by remember(listState, session.pageCount) {
        derivedStateOf<Int?> {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@derivedStateOf null
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val best = visibleItems.minByOrNull { item ->
                val center = item.offset + item.size / 2
                kotlin.math.abs(center - viewportCenter)
            }
            (best?.index ?: listState.firstVisibleItemIndex).coerceIn(0, maxPageIndex)
        }
    }

    // Only let scroll position overwrite currentPage when driven by an actual user scroll
    val isScrolling = listState.isScrollInProgress
    LaunchedEffect(isScrolling) {
        if (programmaticScroll) return@LaunchedEffect
        if (isScrolling) {
            userHasScrolled = true
        } else if (userHasScrolled) {
            val page = detectedPage
            if (page != null && page != currentPage) {
                lastRequestedJump = page
                onVisiblePageChange(page)
            }
            userHasScrolled = false
        }
    }

    LaunchedEffect(detectedPage) {
        if (!userHasScrolled || programmaticScroll) return@LaunchedEffect
        val page = detectedPage ?: return@LaunchedEffect
        if (page != currentPage) {
            lastRequestedJump = page
            onVisiblePageChange(page)
        }
    }

    val latestScale by androidx.compose.runtime.rememberUpdatedState(scale)
    val latestOffsetX by androidx.compose.runtime.rememberUpdatedState(offsetX)
    val latestOffsetY by androidx.compose.runtime.rememberUpdatedState(offsetY)
    val latestOnTransform by androidx.compose.runtime.rememberUpdatedState(onTransformChange)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBg)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (latestScale > 1.1f) {
                            latestOnTransform(1f, 0f, 0f)
                        } else {
                            latestOnTransform(2.25f, 0f, 0f)
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (latestScale * zoomChange).coerceIn(1f, 3.5f)
                            if (newScale > 1.01f) {
                                val maxPanX = (size.width * (newScale - 1f)) / 2f
                                val maxPanY = (size.height * (newScale - 1f)) / 2f
                                latestOnTransform(
                                    newScale,
                                    (latestOffsetX + panChange.x).coerceIn(-maxPanX, maxPanX),
                                    (latestOffsetY + panChange.y).coerceIn(-maxPanY, maxPanY)
                                )
                            } else {
                                latestOnTransform(1f, 0f, 0f)
                            }
                            pressed.forEach { it.consume() }
                        } else if (pressed.size == 1 && latestScale > 1.05f) {
                            val panChange = event.calculatePan()
                            if (kotlin.math.abs(panChange.x) > kotlin.math.abs(panChange.y)) {
                                val maxPanX = (size.width * (latestScale - 1f)) / 2f
                                latestOnTransform(
                                    latestScale,
                                    (latestOffsetX + panChange.x).coerceIn(-maxPanX, maxPanX),
                                    latestOffsetY
                                )
                                pressed.forEach { it.consume() }
                            }
                        }
                    }
                }
            }
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                horizontal = if (fitToWidth) 6.dp else 20.dp,
                vertical = 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
        ) {
            items(
                count = session.pageCount,
                key = { idx -> idx }
            ) { pageIndex ->
                PdfPageCard(
                    session = session,
                    pageIndex = pageIndex,
                    onOpenWithAnotherApp = onOpenWithAnotherApp
                )
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    session: PdfDocumentSession,
    pageIndex: Int,
    onOpenWithAnotherApp: () -> Unit
) {
    val extra = LocalOneViewColors.current
    var aspectRatio by remember(session, pageIndex) { mutableFloatStateOf(612f / 792f) }
    var bitmap by remember(session, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var renderError by remember(session, pageIndex) { mutableStateOf<String?>(null) }
    var retryNonce by remember(session, pageIndex) { mutableStateOf(0) }

    LaunchedEffect(session, pageIndex, retryNonce) {
        renderError = null
        val (ptW, ptH) = session.getPageSizePt(pageIndex)
        if (ptW > 0 && ptH > 0) {
            aspectRatio = (ptW.toFloat() / ptH.toFloat()).coerceIn(0.35f, 3.0f)
        }
        val result = session.renderPage(pageIndex, targetWidthPx = 1440)
        result
            .onSuccess { bmp ->
                bitmap = bmp
                if (bmp.height > 0) {
                    aspectRatio = (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.35f, 3.0f)
                }
            }
            .onFailure { err ->
                if (err is CancellationException || err is ClosedPdfSessionException) return@onFailure
                renderError = when (err) {
                    is OutOfMemoryError -> "Low memory rendering page ${pageIndex + 1}."
                    else -> "Could not render page ${pageIndex + 1} (${err.javaClass.simpleName})."
                }
            }
    }

    Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 3.dp, shape = RoundedCornerShape(4.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio),
            contentAlignment = Alignment.Center
        ) {
            val bmp = bitmap
            when {
                renderError != null -> {
                    OneViewErrorState(
                        title = "Page ${pageIndex + 1} failed",
                        message = renderError ?: "Render failed.",
                        primaryLabel = "Retry",
                        onPrimary = { retryNonce++ },
                        secondaryLabel = "Open externally",
                        onSecondary = onOpenWithAnotherApp
                    )
                }
                bmp == null -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Page ${pageIndex + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.secondaryText
                        )
                    }
                }
                else -> {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page ${pageIndex + 1}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/**
 * Thumbnail grid dialog for rapid visual PDF navigation.
 */
@Composable
fun PdfThumbnailDialog(
    session: PdfDocumentSession,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val extra = LocalOneViewColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("Pages (${session.pageCount})") },
        text = {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp)
            ) {
                items(count = session.pageCount, key = { it }) { pageIndex ->
                    var thumb by remember(session, pageIndex) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(session, pageIndex) {
                        session.renderThumbnail(pageIndex, targetWidthPx = 220)
                            .onSuccess { thumb = it }
                    }
                    val selected = pageIndex == currentPage
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable {
                                onSelectPage(pageIndex)
                                onDismiss()
                            }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White,
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else extra.divider
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.75f)
                        ) {
                            val bmp = thumb
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Thumbnail page ${pageIndex + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(2.dp)
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${pageIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.secondaryText
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${pageIndex + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else extra.secondaryText
                        )
                    }
                }
            }
        }
    )
}

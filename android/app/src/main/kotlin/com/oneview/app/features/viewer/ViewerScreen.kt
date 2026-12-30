package com.oneview.app.features.viewer

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SpeakerNotes
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.oneview.app.OneViewApplication
import com.oneview.app.core.database.RecentDocumentEntity
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.designsystem.OneViewButton
import com.oneview.app.core.designsystem.OneViewErrorState
import com.oneview.app.core.designsystem.OneViewLoadingIndicator
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.LoadResult
import com.oneview.app.core.routing.RoutedDocument
import com.oneview.app.engines.archive.ArchiveDocumentSession
import com.oneview.app.engines.epub.EpubDocumentSession
import com.oneview.app.engines.image.ImageDocumentSession
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.pdf.PdfDocumentSession
import com.oneview.app.engines.text.TextDocumentSession
import com.oneview.app.engines.web.RichWebDocumentSession
import com.oneview.app.engines.web.RichWebKind
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    uri: Uri,
    app: OneViewApplication,
    rememberPosition: Boolean,
    onBack: () -> Unit,
    onOpenPicker: () -> Unit,
    onRemoveFromHistory: () -> Unit,
    onOpenWithAnotherApp: (Uri, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val extra = LocalOneViewColors.current
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var loadState by remember(uri) { mutableStateOf<LoadResult<RoutedDocument>>(LoadResult.Loading) }
    var activeSession by remember(uri) { mutableStateOf<DocumentSession?>(null) }
    var metadata by remember(uri) { mutableStateOf<DocumentMetadata?>(null) }
    var currentPage by remember(uri) { mutableIntStateOf(0) }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(uri) { mutableFloatStateOf(0f) }
    var rotation by remember(uri) { mutableFloatStateOf(0f) }
    var pdfBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var pdfRenderError by remember(uri) { mutableStateOf(false) }
    var pdfRenderErrorMessage by remember(uri) { mutableStateOf<String?>(null) }
    var imageLoadError by remember(uri) { mutableStateOf(false) }
    var renderRetryNonce by remember(uri) { mutableIntStateOf(0) }
    var isFavorite by remember(uri) { mutableStateOf(false) }
    var immersive by remember(uri) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var epubOptionsOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var passwordInput by remember(uri) { mutableStateOf("") }
    var passwordAttempt by remember(uri) { mutableStateOf<String?>(null) }
    var passwordAttemptNonce by remember(uri) { mutableIntStateOf(0) }
    var textSizeSp by remember { mutableFloatStateOf(15f) }
    var wordWrap by remember { mutableStateOf(true) }
    var searchOpen by remember(uri) { mutableStateOf(false) }
    var searchQuery by remember(uri) { mutableStateOf("") }
    var findNextNonce by remember(uri) { mutableIntStateOf(0) }
    var showRawSource by remember(uri) { mutableStateOf(false) }
    var showCsvAsTable by remember(uri) { mutableStateOf(true) }
    var epubTocOpen by remember(uri) { mutableStateOf(false) }
    var speakerNotesOpen by remember(uri) { mutableStateOf(false) }
    var pageJumpOpen by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(uri, passwordAttemptNonce) {
        loadState = LoadResult.Loading
        pdfBitmap = null
        pdfRenderError = false
        pdfRenderErrorMessage = null
        imageLoadError = false
        offsetX = 0f
        offsetY = 0f
        val existing = app.database.recentDocumentDao().getByUri(uri.toString())
        isFavorite = existing?.isFavorite ?: false
        val previous = if (rememberPosition) existing else null
        when (val result = app.documentRouter.routeAndOpen(uri, password = passwordAttempt)) {
            is LoadResult.Success -> {
                val routed = result.data
                activeSession?.close()
                activeSession = routed.session
                metadata = routed.metadata
                currentPage = (previous?.lastPageIndex ?: 0)
                    .coerceIn(0, (routed.session.pageCount - 1).coerceAtLeast(0))
                scale = previous?.lastZoom ?: 1f
                app.database.recentDocumentDao().upsert(
                    RecentDocumentEntity(
                        uriString = uri.toString(),
                        displayName = routed.metadata.displayName,
                        extension = routed.metadata.extension,
                        mimeType = routed.metadata.detectedMimeType,
                        categoryName = routed.metadata.category.name,
                        sizeBytes = routed.metadata.sizeBytes,
                        lastOpenedMillis = System.currentTimeMillis(),
                        isFavorite = isFavorite,
                        lastPageIndex = currentPage,
                        totalPages = routed.session.pageCount,
                        lastZoom = scale
                    )
                )
                loadState = result
            }
            is LoadResult.Failure -> {
                result.metadata?.let { metadata = it }
                loadState = result
            }
            LoadResult.Loading -> loadState = LoadResult.Loading
        }
    }

    val sessionToDispose = activeSession
    DisposableEffect(sessionToDispose) {
        onDispose { sessionToDispose?.close() }
    }

    // Persist reading position for paged formats (PDF, EPUB chapters, PPTX/ODP slides, XLSX/ODS sheets)
    LaunchedEffect(activeSession, currentPage) {
        val session = activeSession ?: return@LaunchedEffect
        if (session is PdfDocumentSession) {
            offsetX = 0f
            offsetY = 0f
        }
        if (rememberPosition && session.pageCount > 1) {
            app.database.recentDocumentDao().updateReadingPosition(
                uriString = uri.toString(),
                page = currentPage,
                total = session.pageCount,
                zoom = scale
            )
        }
    }

    LaunchedEffect(activeSession, currentPage, renderRetryNonce) {
        val pdfSession = activeSession as? PdfDocumentSession ?: return@LaunchedEffect
        pdfRenderError = false
        pdfRenderErrorMessage = null
        val renderResult = pdfSession.renderPage(currentPage, targetWidthPx = 1440)
        // Ignore stale completions if user already switched documents
        if (activeSession !== pdfSession) return@LaunchedEffect
        renderResult
            .onSuccess { bmp -> pdfBitmap = bmp }
            .onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException ||
                    err is com.oneview.app.engines.pdf.ClosedPdfSessionException
                ) {
                    return@onFailure
                }
                pdfBitmap = null
                pdfRenderError = true
                pdfRenderErrorMessage = when (err) {
                    is OutOfMemoryError -> "Not enough memory to render page ${currentPage + 1}. Try closing background apps or retrying."
                    else -> "ONEVIEW could not render page ${currentPage + 1} (${err.javaClass.simpleName})."
                }
            }
    }

    val title = metadata?.displayName ?: "Document"
    val mimeForExternal = metadata?.detectedMimeType ?: "*/*"
    val formatSubtitle = metadata?.extension?.uppercase()?.takeIf { it.isNotEmpty() }

    Scaffold(
        topBar = {
            if (!immersive) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    title = {
                        Column {
                            Text(
                                title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (formatSubtitle != null) {
                                Text(
                                    formatSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.secondaryText
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (activeSession != null) {
                            IconButton(onClick = {
                                val next = !isFavorite
                                isFavorite = next
                                scope.launch { app.database.recentDocumentDao().setFavorite(uri.toString(), next) }
                            }) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = if (isFavorite) "Remove bookmark" else "Save document"
                                )
                            }
                            IconButton(onClick = { immersive = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.Fullscreen,
                                    contentDescription = "Hide controls"
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("File details") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        detailsOpen = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Open with another app") },
                                    onClick = {
                                        menuOpen = false
                                        onOpenWithAnotherApp(uri, mimeForExternal)
                                    }
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (!immersive) {
                when (val session = activeSession) {
                    is PdfDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(enabled = currentPage > 0, onClick = { currentPage-- }) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous page")
                                }
                                Text(
                                    text = "${currentPage + 1} / ${session.pageCount}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .semantics {
                                            contentDescription = "Page ${currentPage + 1} of ${session.pageCount}. Tap to jump to a page."
                                        }
                                        .clickable(enabled = session.pageCount > 1) { pageJumpOpen = true }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                                Row {
                                    IconButton(onClick = {
                                        scale = 1f; offsetX = 0f; offsetY = 0f
                                    }) {
                                        Icon(Icons.Outlined.FitScreen, contentDescription = "Fit page")
                                    }
                                    IconButton(enabled = currentPage < session.pageCount - 1, onClick = { currentPage++ }) {
                                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Next page")
                                    }
                                }
                            }
                        }
                    }
                    is TextDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { searchOpen = !searchOpen }) {
                                    Icon(Icons.Outlined.Search, contentDescription = "Search text")
                                }
                                if (session.tableData != null) {
                                    IconButton(onClick = { showCsvAsTable = !showCsvAsTable }) {
                                        Icon(
                                            imageVector = if (showCsvAsTable) Icons.Outlined.Code else Icons.Outlined.TableChart,
                                            contentDescription = if (showCsvAsTable) "View raw source" else "View as table"
                                        )
                                    }
                                }
                                IconButton(onClick = { textSizeSp = (textSizeSp - 2f).coerceAtLeast(11f) }) {
                                    Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                                }
                                IconButton(onClick = { textSizeSp = (textSizeSp + 2f).coerceAtMost(24f) }) {
                                    Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                                }
                                if (session.tableData == null || !showCsvAsTable) {
                                    IconButton(onClick = { wordWrap = !wordWrap }) {
                                        Icon(Icons.Outlined.WrapText, contentDescription = "Toggle wrap")
                                    }
                                }
                            }
                        }
                    }
                    is RichWebDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { showRawSource = !showRawSource }) {
                                    Icon(
                                        imageVector = if (showRawSource) Icons.Outlined.Visibility else Icons.Outlined.Code,
                                        contentDescription = if (showRawSource) "Show rendered view" else "Show source"
                                    )
                                }
                                if (session.kind != RichWebKind.SVG || showRawSource) {
                                    IconButton(onClick = { textSizeSp = (textSizeSp - 2f).coerceAtLeast(11f) }) {
                                        Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                                    }
                                    IconButton(onClick = { textSizeSp = (textSizeSp + 2f).coerceAtMost(24f) }) {
                                        Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                                    }
                                }
                                IconButton(onClick = { searchOpen = !searchOpen }) {
                                    Icon(Icons.Outlined.Search, contentDescription = if (showRawSource) "Search source" else "Find in document")
                                }
                            }
                        }
                    }
                    is EpubDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { epubTocOpen = true }) {
                                        Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, contentDescription = "Table of contents")
                                    }
                                    IconButton(enabled = currentPage > 0, onClick = { currentPage-- }) {
                                        Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous chapter")
                                    }
                                }
                                Text(
                                    text = "Ch ${currentPage + 1} / ${session.pageCount}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .semantics {
                                            contentDescription = "Chapter ${currentPage + 1} of ${session.pageCount}. Tap to jump to a chapter."
                                        }
                                        .clickable(enabled = session.pageCount > 1) { pageJumpOpen = true }
                                        .padding(horizontal = 8.dp, vertical = 12.dp)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(enabled = currentPage < session.pageCount - 1, onClick = { currentPage++ }) {
                                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Next chapter")
                                    }
                                    Box {
                                        IconButton(onClick = { epubOptionsOpen = true }) {
                                            Icon(Icons.Outlined.MoreVert, contentDescription = "Reading and search options")
                                        }
                                        DropdownMenu(
                                            expanded = epubOptionsOpen,
                                            onDismissRequest = { epubOptionsOpen = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(if (searchOpen) "Hide search" else "Find in chapter") },
                                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                                onClick = {
                                                    epubOptionsOpen = false
                                                    searchOpen = !searchOpen
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Smaller text") },
                                                leadingIcon = { Icon(Icons.Outlined.TextDecrease, contentDescription = null) },
                                                enabled = textSizeSp > 12f,
                                                onClick = {
                                                    textSizeSp = (textSizeSp - 2f).coerceAtLeast(12f)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Larger text") },
                                                leadingIcon = { Icon(Icons.Outlined.TextIncrease, contentDescription = null) },
                                                enabled = textSizeSp < 26f,
                                                onClick = {
                                                    textSizeSp = (textSizeSp + 2f).coerceAtMost(26f)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is OfficeDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            when (val doc = session.document) {
                                is ParsedOfficeDocument.Deck -> {
                                    val slide = doc.slides.getOrNull(currentPage)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(enabled = currentPage > 0, onClick = { currentPage-- }) {
                                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous slide")
                                        }
                                        Text(
                                            text = "Slide ${currentPage + 1} / ${session.pageCount}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier
                                                .semantics {
                                                    contentDescription = "Slide ${currentPage + 1} of ${session.pageCount}. Tap to jump to a slide."
                                                }
                                                .clickable(enabled = session.pageCount > 1) { pageJumpOpen = true }
                                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                        )
                                        Row {
                                            if (!slide?.speakerNotes.isNullOrBlank()) {
                                                IconButton(onClick = { speakerNotesOpen = true }) {
                                                    Icon(Icons.Outlined.SpeakerNotes, contentDescription = "Speaker notes")
                                                }
                                            }
                                            IconButton(enabled = currentPage < session.pageCount - 1, onClick = { currentPage++ }) {
                                                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next slide")
                                            }
                                        }
                                    }
                                }
                                is ParsedOfficeDocument.Workbook -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = { searchOpen = !searchOpen }) {
                                            Icon(Icons.Outlined.Search, contentDescription = "Filter rows")
                                        }
                                        Text("${doc.sheets.size} sheet${if (doc.sheets.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                                    }
                                }
                                is ParsedOfficeDocument.RichHtml -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = { searchOpen = !searchOpen }) {
                                            Icon(Icons.Outlined.Search, contentDescription = "Find in document")
                                        }
                                        IconButton(onClick = { textSizeSp = (textSizeSp - 2f).coerceAtLeast(12f) }) {
                                            Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                                        }
                                        IconButton(onClick = { textSizeSp = (textSizeSp + 2f).coerceAtMost(24f) }) {
                                            Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is ArchiveDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { searchOpen = !searchOpen }) {
                                    Icon(Icons.Outlined.Search, contentDescription = "Search archive")
                                }
                                Text("${session.listing.entries.size} entries", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                            }
                        }
                    }
                    is ImageDocumentSession -> {
                        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                                    Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate image")
                                }
                                IconButton(onClick = {
                                    scale = 1f; offsetX = 0f; offsetY = 0f; rotation = 0f
                                }) {
                                    Icon(Icons.Outlined.FitScreen, contentDescription = "Fit to screen")
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(if (immersive) Modifier.statusBarsPadding() else Modifier)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            when (val state = loadState) {
                LoadResult.Loading -> OneViewLoadingIndicator()
                is LoadResult.Failure -> {
                    val err = state.error
                    when {
                        err is DocumentError.PermissionDenied -> {
                            OneViewErrorState(
                                title = err.userTitle,
                                message = err.userMessage,
                                primaryLabel = "Open file again",
                                onPrimary = onOpenPicker,
                                secondaryLabel = "Remove from history",
                                onSecondary = onRemoveFromHistory
                            )
                        }
                        (err is DocumentError.PasswordRequired || err is DocumentError.IncorrectPassword) &&
                            Build.VERSION.SDK_INT >= 35 &&
                            metadata?.extension?.equals("pdf", ignoreCase = true) == true -> {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(err.userTitle, style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(8.dp))
                                Text(err.userMessage, style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText)
                                Spacer(Modifier.height(16.dp))
                                OutlinedTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    label = { Text("Password") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        passwordAttempt = passwordInput
                                        passwordAttemptNonce++
                                    })
                                )
                                Spacer(Modifier.height(16.dp))
                                OneViewButton(
                                    text = "Unlock",
                                    onClick = {
                                        passwordAttempt = passwordInput
                                        passwordAttemptNonce++
                                    }
                                )
                            }
                        }
                        else -> {
                            OneViewErrorState(
                                title = err.userTitle,
                                message = err.userMessage,
                                primaryLabel = "Open with another app",
                                onPrimary = { onOpenWithAnotherApp(uri, mimeForExternal) },
                                secondaryLabel = "View file details",
                                onSecondary = { detailsOpen = true }
                            )
                        }
                    }
                }
                is LoadResult.Success -> when (val session = state.data.session) {
                    is PdfDocumentSession -> {
                        val bmp = pdfBitmap
                        when {
                            pdfRenderError -> {
                                OneViewErrorState(
                                    title = "Page render failed",
                                    message = pdfRenderErrorMessage ?: "ONEVIEW could not render page ${currentPage + 1} safely.",
                                    primaryLabel = "Retry",
                                    onPrimary = { renderRetryNonce++ },
                                    secondaryLabel = "Open with another app",
                                    onSecondary = { onOpenWithAnotherApp(uri, mimeForExternal) }
                                )
                            }
                            bmp == null -> OneViewLoadingIndicator("Rendering page...")
                            else -> {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${currentPage + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp)
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    if (scale > 1.1f) {
                                                        scale = 1f; offsetX = 0f; offsetY = 0f
                                                    } else {
                                                        scale = 2.25f
                                                    }
                                                }
                                            )
                                        }
                                        .pointerInput(Unit) {
                                            detectTransformGestures { _, pan, zoom, _ ->
                                                val newScale = (scale * zoom).coerceIn(1f, 3.5f)
                                                scale = newScale
                                                if (newScale > 1f) {
                                                    val maxPanX = (size.width * (newScale - 1f)) / 2f
                                                    val maxPanY = (size.height * (newScale - 1f)) / 2f
                                                    offsetX = (offsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                                    offsetY = (offsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                                                } else {
                                                    offsetX = 0f; offsetY = 0f
                                                }
                                            }
                                        }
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
                    is TextDocumentSession -> {
                        if (session.tableData != null && showCsvAsTable) {
                            SpreadsheetTableView(
                                sheets = listOf(session.tableData),
                                selectedSheetIndex = 0,
                                onSelectSheet = {},
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                showSearch = searchOpen && !immersive,
                                fidelityNote = if (session.isTruncated) "Large file truncated to 512,000 characters before table parsing." else "Delimiter: ${session.tableData.delimiterLabel}"
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (session.isTruncated) {
                                    Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Large text file truncated to 512,000 characters for memory safety.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extra.secondaryText,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (!session.formatWarning.isNullOrBlank()) {
                                    Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = session.formatWarning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extra.secondaryText,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (searchOpen && !immersive) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        placeholder = { Text("Search text...") },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(20.dp)
                                ) {
                                    val baseText = session.formattedText
                                    val displayed = remember(baseText, searchQuery) {
                                        if (searchQuery.isBlank()) baseText
                                        else baseText.lineSequence()
                                            .filter { it.contains(searchQuery, ignoreCase = true) }
                                            .joinToString("\n")
                                            .ifEmpty { "No matching lines." }
                                    }
                                    Text(
                                        text = displayed,
                                        fontSize = textSizeSp.sp,
                                        lineHeight = (textSizeSp * 1.45f).sp,
                                        softWrap = wordWrap,
                                        fontFamily = if (session.metadata.extension in setOf("json", "xml", "xsl", "xsd", "yaml", "yml", "log")) {
                                            FontFamily.Monospace
                                        } else {
                                            FontFamily.SansSerif
                                        }
                                    )
                                }
                            }
                        }
                    }
                    is RichWebDocumentSession -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (session.isTruncated) {
                                Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Large document truncated to 1,000,000 characters for memory safety.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extra.secondaryText,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            if (showRawSource) {
                                if (searchOpen && !immersive) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        placeholder = { Text("Search source...") },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                                val filteredSource = remember(session.rawSource, searchQuery) {
                                    if (searchQuery.isBlank()) session.rawSource
                                    else session.rawSource.lineSequence()
                                        .filter { it.contains(searchQuery, ignoreCase = true) }
                                        .joinToString("\n")
                                        .ifEmpty { "No matching lines." }
                                }
                                Column(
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
                                if (searchOpen && !immersive) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            singleLine = true,
                                            placeholder = { Text("Find in document...") },
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(enabled = searchQuery.isNotBlank(), onClick = { findNextNonce++ }) {
                                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
                                        }
                                    }
                                }
                                val html = remember(session, isDarkTheme, textSizeSp) {
                                    session.buildDisplayHtml(isDarkTheme = isDarkTheme, fontSizePx = textSizeSp.toInt())
                                }
                                SandboxedOfflineWebView(
                                    html = html,
                                    findQuery = if (searchOpen) searchQuery else "",
                                    findNextNonce = findNextNonce
                                )
                            }
                        }
                    }
                    is EpubDocumentSession -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (searchOpen && !immersive) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        placeholder = { Text("Find in chapter...") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(enabled = searchQuery.isNotBlank(), onClick = { findNextNonce++ }) {
                                        Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
                                    }
                                }
                            }
                            val html = remember(session, currentPage, isDarkTheme, textSizeSp) {
                                session.renderChapterHtml(
                                    chapterIndex = currentPage,
                                    isDarkTheme = isDarkTheme,
                                    fontSizePx = textSizeSp.toInt()
                                )
                            }
                            SandboxedOfflineWebView(
                                html = html,
                                findQuery = if (searchOpen) searchQuery else "",
                                findNextNonce = findNextNonce
                            )
                        }
                    }
                    is OfficeDocumentSession -> {
                        when (val doc = session.document) {
                            is ParsedOfficeDocument.RichHtml -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    if (searchOpen && !immersive) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedTextField(
                                                value = searchQuery,
                                                onValueChange = { searchQuery = it },
                                                singleLine = true,
                                                placeholder = { Text("Find in document...") },
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(enabled = searchQuery.isNotBlank(), onClick = { findNextNonce++ }) {
                                                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
                                            }
                                        }
                                    }
                                    val html = remember(session, isDarkTheme, textSizeSp) {
                                        session.renderHtmlDocument(isDarkTheme = isDarkTheme, fontSizePx = textSizeSp.toInt())
                                    }
                                    SandboxedOfflineWebView(
                                        html = html,
                                        findQuery = if (searchOpen) searchQuery else "",
                                        findNextNonce = findNextNonce
                                    )
                                }
                            }
                            is ParsedOfficeDocument.Workbook -> {
                                SpreadsheetTableView(
                                    sheets = doc.sheets,
                                    selectedSheetIndex = currentPage,
                                    onSelectSheet = { currentPage = it },
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    showSearch = searchOpen && !immersive,
                                    fidelityNote = doc.fidelityNote
                                )
                            }
                            is ParsedOfficeDocument.Deck -> {
                                val html = remember(session, currentPage, isDarkTheme, textSizeSp) {
                                    session.renderSlideHtml(
                                        slideIndex = currentPage,
                                        isDarkTheme = isDarkTheme,
                                        fontSizePx = textSizeSp.toInt()
                                    )
                                }
                                SandboxedOfflineWebView(html = html)
                            }
                        }
                    }
                    is ArchiveDocumentSession -> {
                        ArchiveBrowserView(
                            session = session,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            showSearch = searchOpen && !immersive
                        )
                    }
                    is ImageDocumentSession -> {
                        if (imageLoadError) {
                            OneViewErrorState(
                                title = "Couldn't display image",
                                message = "This image appears corrupted or uses an unsupported variant.",
                                primaryLabel = "Open with another app",
                                onPrimary = { onOpenWithAnotherApp(uri, mimeForExternal) },
                                secondaryLabel = "View file details",
                                onSecondary = { detailsOpen = true }
                            )
                        } else {
                            AsyncImage(
                                model = session.uri,
                                contentDescription = session.metadata.displayName,
                                contentScale = ContentScale.Fit,
                                onError = { imageLoadError = true },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (scale > 1.1f) {
                                                    scale = 1f; offsetX = 0f; offsetY = 0f
                                                } else {
                                                    scale = 2.25f
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(Unit) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                                            scale = newScale
                                            if (newScale > 1f) {
                                                val maxPanX = (size.width * (newScale - 1f)) / 2f
                                                val maxPanY = (size.height * (newScale - 1f)) / 2f
                                                offsetX = (offsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                                offsetY = (offsetY + pan.y).coerceIn(-maxPanY, maxPanY)
                                            } else {
                                                offsetX = 0f; offsetY = 0f
                                            }
                                        }
                                    }
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offsetX,
                                        translationY = offsetY,
                                        rotationZ = rotation
                                    )
                            )
                        }
                    }
                    else -> OneViewErrorState(
                        title = "Can't open this file",
                        message = "This format isn't supported yet."
                    )
                }
            }

            if (immersive && activeSession != null) {
                SmallFloatingActionButton(
                    onClick = { immersive = false },
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Icon(Icons.Outlined.FullscreenExit, contentDescription = "Show controls")
                }
            }
        }
    }

    if (epubTocOpen) {
        val epubSession = activeSession as? EpubDocumentSession
        if (epubSession != null) {
            EpubTocDialog(
                bookTitle = epubSession.book.title,
                toc = epubSession.book.toc,
                currentChapterIndex = currentPage,
                onSelectChapter = { currentPage = it },
                onDismiss = { epubTocOpen = false }
            )
        }
    }

    if (speakerNotesOpen) {
        val deck = (activeSession as? OfficeDocumentSession)?.document as? ParsedOfficeDocument.Deck
        val notes = deck?.slides?.getOrNull(currentPage)?.speakerNotes
        if (!notes.isNullOrBlank()) {
            AlertDialog(
                onDismissRequest = { speakerNotesOpen = false },
                confirmButton = { TextButton(onClick = { speakerNotesOpen = false }) { Text("Close") } },
                title = { Text("Speaker Notes — Slide ${currentPage + 1}") },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(notes, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            )
        }
    }

    if (pageJumpOpen) {
        val session = activeSession
        val jumpLabel = when (session) {
            is PdfDocumentSession -> "page"
            is EpubDocumentSession -> "chapter"
            is OfficeDocumentSession -> "slide"
            else -> "page"
        }
        val total = session?.pageCount ?: 1
        if (total > 1) {
            PageJumpDialog(
                label = jumpLabel,
                currentPageOneBased = currentPage + 1,
                totalPages = total,
                onJumpToZeroBased = { target -> currentPage = target },
                onDismiss = { pageJumpOpen = false }
            )
        }
    }

    if (detailsOpen) {
        AlertDialog(
            onDismissRequest = { detailsOpen = false },
            confirmButton = {
                TextButton(onClick = { detailsOpen = false }) { Text("Close") }
            },
            title = { Text("File details") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Name: ${metadata?.displayName ?: title}", style = MaterialTheme.typography.bodySmall)
                    metadata?.sizeBytes?.let { sz ->
                        Text(
                            "Size: ${com.oneview.app.core.io.SafeZipReader.formatBytes(sz)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    metadata?.declaredMimeType?.let { decl ->
                        Text("Declared MIME: $decl", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Detected MIME: ${metadata?.detectedMimeType ?: "Unknown"}", style = MaterialTheme.typography.bodySmall)
                    Text("Signature: ${metadata?.signatureLabel ?: "Unknown"}", style = MaterialTheme.typography.bodySmall)
                    Text("Capability: ${metadata?.capabilityLevel?.label ?: "Level 0"}", style = MaterialTheme.typography.bodySmall)
                    metadata?.format?.knownLimitations?.takeIf { it.isNotBlank() }?.let { note ->
                        Spacer(Modifier.height(4.dp))
                        Text("Notes: $note", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                    }
                }
            }
        )
    }
}

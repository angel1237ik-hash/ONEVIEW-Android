package com.oneview.app.features.viewer

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SpeakerNotes
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WrapText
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.oneview.app.OneViewApplication
import com.oneview.app.core.database.RecentDocumentEntity
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.designsystem.OneViewButton
import com.oneview.app.core.designsystem.OneViewErrorState
import com.oneview.app.core.designsystem.OneViewLoadingIndicator
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.LoadResult
import com.oneview.app.core.routing.RoutedDocument
import com.oneview.app.engines.archive.ArchiveDocumentSession
import com.oneview.app.engines.epub.EpubDocumentSession
import com.oneview.app.engines.image.ImageDocumentSession
import com.oneview.app.engines.media.MediaDocumentSession
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.office.ParsedOfficeDocument
import com.oneview.app.engines.pdf.PdfDocumentSession
import com.oneview.app.engines.structured.ReaderTheme
import com.oneview.app.engines.text.TextDocumentSession
import com.oneview.app.engines.web.RichWebDocumentSession
import com.oneview.app.engines.web.RichWebKind
import com.oneview.app.features.viewer.viewers.ArchiveViewer
import com.oneview.app.features.viewer.viewers.DocumentDetailsDialog
import com.oneview.app.features.viewer.viewers.EbookViewer
import com.oneview.app.features.viewer.viewers.EpubTocDialog
import com.oneview.app.features.viewer.viewers.JsonTreeViewer
import com.oneview.app.features.viewer.viewers.MediaViewer
import com.oneview.app.features.viewer.viewers.OfficeRichDocumentViewer
import com.oneview.app.features.viewer.viewers.PageJumpDialog
import com.oneview.app.features.viewer.viewers.PdfContinuousViewer
import com.oneview.app.features.viewer.viewers.PdfThumbnailDialog
import com.oneview.app.features.viewer.viewers.PlainTextViewer
import com.oneview.app.features.viewer.viewers.PresentationViewer
import com.oneview.app.features.viewer.viewers.RichWebDocumentViewer
import com.oneview.app.features.viewer.viewers.SlideThumbnailDialog
import com.oneview.app.features.viewer.viewers.SpeakerNotesDialog
import com.oneview.app.features.viewer.viewers.SpreadsheetViewer
import com.oneview.app.features.viewer.viewers.XmlTreeViewer
import kotlinx.coroutines.launch

/**
 * Modular viewer orchestrator that manages document loading, Room reading-position persistence,
 * PDF password unlock (API 35+), immersive full-screen mode, top/bottom contextual chrome,
 * and delegates rendering to format-specific viewer composables under viewer/viewers/.
 */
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
    val isDarkSystem = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var loadState by remember(uri) { mutableStateOf<LoadResult<RoutedDocument>>(LoadResult.Loading) }
    var activeSession by remember(uri) { mutableStateOf<DocumentSession?>(null) }
    var metadata by remember(uri) { mutableStateOf<DocumentMetadata?>(null) }
    var currentPage by remember(uri) { mutableIntStateOf(0) }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(uri) { mutableFloatStateOf(0f) }
    var rotation by remember(uri) { mutableFloatStateOf(0f) }
    var fitToWidth by remember(uri) { mutableStateOf(true) }
    var imageLoadError by remember(uri) { mutableStateOf(false) }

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
    var showLineNumbers by remember { mutableStateOf(false) }
    var readerTheme by remember(isDarkSystem) {
        mutableStateOf(if (isDarkSystem) ReaderTheme.DARK else ReaderTheme.LIGHT)
    }
    var searchOpen by remember(uri) { mutableStateOf(false) }
    var searchQuery by remember(uri) { mutableStateOf("") }
    var findNextNonce by remember(uri) { mutableIntStateOf(0) }
    var showRawSource by remember(uri) { mutableStateOf(false) }
    var showCsvAsTable by remember(uri) { mutableStateOf(true) }
    var comicMode by remember(uri) { mutableStateOf(true) }

    var epubTocOpen by remember(uri) { mutableStateOf(false) }
    var speakerNotesOpen by remember(uri) { mutableStateOf(false) }
    var pageJumpOpen by remember(uri) { mutableStateOf(false) }
    var pdfThumbsOpen by remember(uri) { mutableStateOf(false) }
    var slideThumbsOpen by remember(uri) { mutableStateOf(false) }

    // Back leaves full screen first; only the next Back closes the file.
    BackHandler(enabled = immersive) { immersive = false }

    LaunchedEffect(uri, passwordAttemptNonce) {
        loadState = LoadResult.Loading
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
                scale = (previous?.lastZoom ?: 1f).coerceIn(1f, 3.5f)
                comicMode = routed.metadata.extension.lowercase() in setOf("cbz", "cb7", "cbt")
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

    LaunchedEffect(activeSession, currentPage) {
        val session = activeSession ?: return@LaunchedEffect
        if (rememberPosition && session.pageCount > 1) {
            app.database.recentDocumentDao().updateReadingPosition(
                uriString = uri.toString(),
                page = currentPage,
                total = session.pageCount,
                zoom = scale
            )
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
                                Icon(Icons.Outlined.Fullscreen, contentDescription = "Hide controls")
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
                // Edge-to-edge: keep the controls above the system navigation buttons.
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(modifier = Modifier.navigationBarsPadding()) {
                        ViewerBottomBar(
                            session = activeSession,
                            currentPage = currentPage,
                            onPageChange = { currentPage = it },
                            fitToWidth = fitToWidth,
                            onToggleFitToWidth = {
                                fitToWidth = !fitToWidth
                                scale = 1f; offsetX = 0f; offsetY = 0f
                            },
                            onOpenPdfThumbs = { pdfThumbsOpen = true },
                            onOpenSlideThumbs = { slideThumbsOpen = true },
                            onOpenPageJump = { pageJumpOpen = true },
                            onOpenEpubToc = { epubTocOpen = true },
                            onOpenSpeakerNotes = { speakerNotesOpen = true },
                            epubOptionsOpen = epubOptionsOpen,
                            onEpubOptionsChange = { epubOptionsOpen = it },
                            searchOpen = searchOpen,
                            onToggleSearch = {
                                searchOpen = !searchOpen
                                // A hidden search box must not keep filtering the content.
                                if (!searchOpen) searchQuery = ""
                            },
                            showRawSource = showRawSource,
                            onToggleRawSource = { showRawSource = !showRawSource },
                            showCsvAsTable = showCsvAsTable,
                            onToggleCsvAsTable = { showCsvAsTable = !showCsvAsTable },
                            showLineNumbers = showLineNumbers,
                            onToggleLineNumbers = { showLineNumbers = !showLineNumbers },
                            comicMode = comicMode,
                            onToggleComicMode = { comicMode = !comicMode },
                            wordWrap = wordWrap,
                            onToggleWordWrap = { wordWrap = !wordWrap },
                            textSizeSp = textSizeSp,
                            onChangeTextSize = { textSizeSp = it },
                            onRotateImage = { rotation = (rotation + 90f) % 360f },
                            onResetImageTransform = {
                                scale = 1f; offsetX = 0f; offsetY = 0f; rotation = 0f
                            }
                        )
                    }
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
                        err is DocumentError.PermissionDenied -> OneViewErrorState(
                            title = err.userTitle,
                            message = err.userMessage,
                            primaryLabel = "Open file again",
                            onPrimary = onOpenPicker,
                            secondaryLabel = "Remove from history",
                            onSecondary = onRemoveFromHistory
                        )
                        (err is DocumentError.PasswordRequired || err is DocumentError.IncorrectPassword) &&
                            Build.VERSION.SDK_INT >= 35 &&
                            metadata?.extension?.equals("pdf", ignoreCase = true) == true -> {
                            PdfPasswordPrompt(
                                title = err.userTitle,
                                message = err.userMessage,
                                passwordInput = passwordInput,
                                onPasswordChange = { passwordInput = it },
                                onSubmit = {
                                    passwordAttempt = passwordInput
                                    passwordAttemptNonce++
                                }
                            )
                        }
                        else -> OneViewErrorState(
                            title = err.userTitle,
                            message = err.userMessage,
                            primaryLabel = "Open with another app",
                            onPrimary = { onOpenWithAnotherApp(uri, mimeForExternal) },
                            secondaryLabel = "View file details",
                            onSecondary = { detailsOpen = true }
                        )
                    }
                }
                is LoadResult.Success -> when (val session = state.data.session) {
                    is PdfDocumentSession -> {
                        PdfContinuousViewer(
                            session = session,
                            currentPage = currentPage,
                            onVisiblePageChange = { currentPage = it },
                            fitToWidth = fitToWidth,
                            scale = scale,
                            offsetX = offsetX,
                            offsetY = offsetY,
                            onTransformChange = { newScale, newX, newY ->
                                scale = newScale; offsetX = newX; offsetY = newY
                            },
                            onOpenWithAnotherApp = { onOpenWithAnotherApp(uri, mimeForExternal) }
                        )
                    }
                    is TextDocumentSession -> {
                        val ext = session.metadata.extension.lowercase()
                        val isJson = ext == "json" || session.metadata.detectedMimeType == "application/json"
                        val isXml = ext in setOf("xml", "xsl", "xsd") ||
                            session.metadata.detectedMimeType in setOf("text/xml", "application/xml")
                        when {
                            session.tableData != null && showCsvAsTable -> {
                                SpreadsheetViewer(
                                    sheets = listOf(session.tableData),
                                    selectedSheetIndex = 0,
                                    onSelectSheet = {},
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    showSearch = searchOpen && !immersive,
                                    fidelityNote = if (session.isTruncated) {
                                        "Large file truncated to 512,000 characters before table parsing."
                                    } else {
                                        "Delimiter: ${session.tableData.delimiterLabel}"
                                    }
                                )
                            }
                            isJson -> {
                                JsonTreeViewer(
                                    rawJson = session.text,
                                    formattedJson = session.formattedText,
                                    isTruncated = session.isTruncated,
                                    formatWarning = session.formatWarning,
                                    showRawSource = showRawSource,
                                    showSearch = searchOpen && !immersive,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    textSizeSp = textSizeSp,
                                    wordWrap = wordWrap
                                )
                            }
                            isXml -> {
                                XmlTreeViewer(
                                    rawXml = session.text,
                                    formattedXml = session.formattedText,
                                    isTruncated = session.isTruncated,
                                    formatWarning = session.formatWarning,
                                    showRawSource = showRawSource,
                                    showSearch = searchOpen && !immersive,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    textSizeSp = textSizeSp,
                                    wordWrap = wordWrap
                                )
                            }
                            else -> {
                                PlainTextViewer(
                                    session = session,
                                    showLineNumbers = showLineNumbers,
                                    showSearch = searchOpen && !immersive,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    textSizeSp = textSizeSp,
                                    wordWrap = wordWrap
                                )
                            }
                        }
                    }
                    is RichWebDocumentSession -> {
                        RichWebDocumentViewer(
                            session = session,
                            showRawSource = showRawSource,
                            showSearch = searchOpen && !immersive,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            findNextNonce = findNextNonce,
                            onFindNext = { findNextNonce++ },
                            textSizeSp = textSizeSp,
                            readerTheme = readerTheme,
                            onSelectTheme = { readerTheme = it }
                        )
                    }
                    is EpubDocumentSession -> {
                        EbookViewer(
                            session = session,
                            currentChapterIndex = currentPage,
                            readerTheme = readerTheme,
                            onSelectTheme = { readerTheme = it },
                            textSizeSp = textSizeSp,
                            showSearch = searchOpen && !immersive,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            findNextNonce = findNextNonce,
                            onFindNext = { findNextNonce++ }
                        )
                    }
                    is OfficeDocumentSession -> when (val doc = session.document) {
                        is ParsedOfficeDocument.RichHtml -> {
                            OfficeRichDocumentViewer(
                                session = session,
                                showSearch = searchOpen && !immersive,
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                findNextNonce = findNextNonce,
                                onFindNext = { findNextNonce++ },
                                textSizeSp = textSizeSp,
                                readerTheme = readerTheme,
                                onSelectTheme = { readerTheme = it }
                            )
                        }
                        is ParsedOfficeDocument.Workbook -> {
                            SpreadsheetViewer(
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
                            PresentationViewer(
                                session = session,
                                deck = doc,
                                currentSlideIndex = currentPage,
                                onSlideChange = { currentPage = it },
                                textSizeSp = textSizeSp
                            )
                        }
                    }
                    is ArchiveDocumentSession -> {
                        ArchiveViewer(
                            session = session,
                            comicMode = comicMode,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            showSearch = searchOpen && !immersive
                        )
                    }
                    is MediaDocumentSession -> {
                        MediaViewer(
                            session = session,
                            showControls = !immersive,
                            onOpenWithAnotherApp = { onOpenWithAnotherApp(uri, mimeForExternal) }
                        )
                    }
                    is com.oneview.app.engines.extra.MeshDocumentSession -> com.oneview.app.features.viewer.viewers.MeshViewer(session, showControls = !immersive)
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
                                model = session.decoded ?: session.uri,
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

    // Contextual dialogs
    if (pdfThumbsOpen) {
        (activeSession as? PdfDocumentSession)?.let { pdf ->
            PdfThumbnailDialog(
                session = pdf,
                currentPage = currentPage,
                onSelectPage = { currentPage = it },
                onDismiss = { pdfThumbsOpen = false }
            )
        }
    }

    if (slideThumbsOpen) {
        val deck = (activeSession as? OfficeDocumentSession)?.document as? ParsedOfficeDocument.Deck
        if (deck != null) {
            SlideThumbnailDialog(
                deck = deck,
                currentSlideIndex = currentPage,
                onSelectSlide = { currentPage = it },
                onDismiss = { slideThumbsOpen = false }
            )
        }
    }

    if (epubTocOpen) {
        (activeSession as? EpubDocumentSession)?.let { epub ->
            EpubTocDialog(
                bookTitle = epub.book.title,
                toc = epub.book.toc,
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
            SpeakerNotesDialog(
                slideNumberOneBased = currentPage + 1,
                notes = notes,
                onDismiss = { speakerNotesOpen = false }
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
                onJumpToZeroBased = { currentPage = it },
                onDismiss = { pageJumpOpen = false }
            )
        }
    }

    if (detailsOpen) {
        DocumentDetailsDialog(
            fallbackTitle = title,
            metadata = metadata,
            onDismiss = { detailsOpen = false }
        )
    }
}

@Composable
private fun PdfPasswordPrompt(
    title: String,
    message: String,
    passwordInput: String,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val extra = LocalOneViewColors.current
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = passwordInput,
            onValueChange = onPasswordChange,
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() })
        )
        Spacer(Modifier.height(16.dp))
        OneViewButton(text = "Unlock", onClick = onSubmit)
    }
}

@Composable
private fun ViewerBottomBar(
    session: DocumentSession?,
    currentPage: Int,
    onPageChange: (Int) -> Unit,
    fitToWidth: Boolean,
    onToggleFitToWidth: () -> Unit,
    onOpenPdfThumbs: () -> Unit,
    onOpenSlideThumbs: () -> Unit,
    onOpenPageJump: () -> Unit,
    onOpenEpubToc: () -> Unit,
    onOpenSpeakerNotes: () -> Unit,
    epubOptionsOpen: Boolean,
    onEpubOptionsChange: (Boolean) -> Unit,
    searchOpen: Boolean,
    onToggleSearch: () -> Unit,
    showRawSource: Boolean,
    onToggleRawSource: () -> Unit,
    showCsvAsTable: Boolean,
    onToggleCsvAsTable: () -> Unit,
    showLineNumbers: Boolean,
    onToggleLineNumbers: () -> Unit,
    comicMode: Boolean,
    onToggleComicMode: () -> Unit,
    wordWrap: Boolean,
    onToggleWordWrap: () -> Unit,
    textSizeSp: Float,
    onChangeTextSize: (Float) -> Unit,
    onRotateImage: () -> Unit,
    onResetImageTransform: () -> Unit
) {
    val extra = LocalOneViewColors.current
    when (session) {
        is PdfDocumentSession -> {
            Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onOpenPdfThumbs) {
                            Icon(Icons.Outlined.GridView, contentDescription = "Page thumbnails")
                        }
                        IconButton(enabled = currentPage > 0, onClick = { onPageChange(currentPage - 1) }) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous page")
                        }
                    }
                    Text(
                        text = "${currentPage + 1} / ${session.pageCount}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .semantics {
                                contentDescription = "Page ${currentPage + 1} of ${session.pageCount}. Tap to jump to a page."
                            }
                            .clickable(enabled = session.pageCount > 1) { onOpenPageJump() }
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleFitToWidth) {
                            Icon(
                                imageVector = Icons.Outlined.FitScreen,
                                contentDescription = if (fitToWidth) "Fit page" else "Fit width",
                                tint = if (fitToWidth) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(enabled = currentPage < session.pageCount - 1, onClick = { onPageChange(currentPage + 1) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Next page")
                        }
                    }
                }
            }
        }
        is TextDocumentSession -> {
            val ext = session.metadata.extension.lowercase()
            val isTreeFormat = ext in setOf("json", "xml", "xsl", "xsd") ||
                session.metadata.detectedMimeType in setOf("application/json", "text/xml", "application/xml")
            Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search text")
                    }
                    if (session.tableData != null) {
                        IconButton(onClick = onToggleCsvAsTable) {
                            Icon(
                                imageVector = if (showCsvAsTable) Icons.Outlined.Code else Icons.Outlined.TableChart,
                                contentDescription = if (showCsvAsTable) "View raw source" else "View as table"
                            )
                        }
                    } else if (isTreeFormat) {
                        IconButton(onClick = onToggleRawSource) {
                            Icon(
                                imageVector = if (showRawSource) Icons.Outlined.Visibility else Icons.Outlined.Code,
                                contentDescription = if (showRawSource) "View tree" else "View raw source"
                            )
                        }
                    } else {
                        IconButton(onClick = onToggleLineNumbers) {
                            Icon(
                                imageVector = Icons.Outlined.Numbers,
                                contentDescription = "Toggle line numbers",
                                tint = if (showLineNumbers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    IconButton(onClick = { onChangeTextSize((textSizeSp - 2f).coerceAtLeast(11f)) }) {
                        Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                    }
                    IconButton(onClick = { onChangeTextSize((textSizeSp + 2f).coerceAtMost(24f)) }) {
                        Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                    }
                    if (session.tableData == null || !showCsvAsTable) {
                        IconButton(onClick = onToggleWordWrap) {
                            Icon(
                                imageVector = Icons.Outlined.WrapText,
                                contentDescription = "Toggle wrap",
                                tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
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
                    IconButton(onClick = onToggleRawSource) {
                        Icon(
                            imageVector = if (showRawSource) Icons.Outlined.Visibility else Icons.Outlined.Code,
                            contentDescription = if (showRawSource) "Show rendered view" else "Show source"
                        )
                    }
                    if (session.kind != RichWebKind.SVG || showRawSource) {
                        IconButton(onClick = { onChangeTextSize((textSizeSp - 2f).coerceAtLeast(11f)) }) {
                            Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                        }
                        IconButton(onClick = { onChangeTextSize((textSizeSp + 2f).coerceAtMost(24f)) }) {
                            Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                        }
                    }
                    IconButton(onClick = onToggleSearch) {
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
                        IconButton(onClick = onOpenEpubToc) {
                            Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, contentDescription = "Table of contents")
                        }
                        IconButton(enabled = currentPage > 0, onClick = { onPageChange(currentPage - 1) }) {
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
                            .clickable(enabled = session.pageCount > 1) { onOpenPageJump() }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = currentPage < session.pageCount - 1, onClick = { onPageChange(currentPage + 1) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Next chapter")
                        }
                        Box {
                            IconButton(onClick = { onEpubOptionsChange(true) }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Reading and search options")
                            }
                            DropdownMenu(
                                expanded = epubOptionsOpen,
                                onDismissRequest = { onEpubOptionsChange(false) }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (searchOpen) "Hide search" else "Find in chapter") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    onClick = {
                                        onEpubOptionsChange(false)
                                        onToggleSearch()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Smaller text") },
                                    leadingIcon = { Icon(Icons.Outlined.TextDecrease, contentDescription = null) },
                                    enabled = textSizeSp > 12f,
                                    onClick = { onChangeTextSize((textSizeSp - 2f).coerceAtLeast(12f)) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Larger text") },
                                    leadingIcon = { Icon(Icons.Outlined.TextIncrease, contentDescription = null) },
                                    enabled = textSizeSp < 26f,
                                    onClick = { onChangeTextSize((textSizeSp + 2f).coerceAtMost(26f)) }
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
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onOpenSlideThumbs) {
                                    Icon(Icons.Outlined.GridView, contentDescription = "Slide thumbnails")
                                }
                                IconButton(enabled = currentPage > 0, onClick = { onPageChange(currentPage - 1) }) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous slide")
                                }
                            }
                            Text(
                                text = "Slide ${currentPage + 1} / ${session.pageCount}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .semantics {
                                        contentDescription = "Slide ${currentPage + 1} of ${session.pageCount}. Tap to jump to a slide."
                                    }
                                    .clickable(enabled = session.pageCount > 1) { onOpenPageJump() }
                                    .padding(horizontal = 10.dp, vertical = 12.dp)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!slide?.speakerNotes.isNullOrBlank()) {
                                    IconButton(onClick = onOpenSpeakerNotes) {
                                        Icon(Icons.Outlined.SpeakerNotes, contentDescription = "Speaker notes")
                                    }
                                }
                                IconButton(enabled = currentPage < session.pageCount - 1, onClick = { onPageChange(currentPage + 1) }) {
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
                            IconButton(onClick = onToggleSearch) {
                                Icon(Icons.Outlined.Search, contentDescription = "Filter rows")
                            }
                            Text(
                                "${doc.sheets.size} sheet${if (doc.sheets.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.secondaryText
                            )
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
                            IconButton(onClick = onToggleSearch) {
                                Icon(Icons.Outlined.Search, contentDescription = "Find in document")
                            }
                            IconButton(onClick = { onChangeTextSize((textSizeSp - 2f).coerceAtLeast(12f)) }) {
                                Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                            }
                            IconButton(onClick = { onChangeTextSize((textSizeSp + 2f).coerceAtMost(24f)) }) {
                                Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                            }
                        }
                    }
                }
            }
        }
        is ArchiveDocumentSession -> {
            val hasImages = remember(session.listing.entries) {
                session.isZipFamily && session.listing.entries.any { entry ->
                    !entry.isDirectory && SafeZipReader.guessMimeFromPath(entry.name).let { mime ->
                        mime.startsWith("image/") && mime != "image/svg+xml"
                    }
                }
            }
            Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasImages) {
                        IconButton(onClick = onToggleComicMode) {
                            Icon(
                                imageVector = if (comicMode) Icons.Outlined.Folder else Icons.Outlined.MenuBook,
                                contentDescription = if (comicMode) "Browse archive files" else "Read as comic pages"
                            )
                        }
                    }
                    if (!comicMode || !hasImages) {
                        IconButton(onClick = onToggleSearch) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search archive")
                        }
                    }
                    Text(
                        "${session.listing.entries.size} entries",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.secondaryText
                    )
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
                    IconButton(onClick = onRotateImage) {
                        Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate image")
                    }
                    IconButton(onClick = onResetImageTransform) {
                        Icon(Icons.Outlined.FitScreen, contentDescription = "Fit to screen")
                    }
                }
            }
        }
        else -> Unit
    }
}

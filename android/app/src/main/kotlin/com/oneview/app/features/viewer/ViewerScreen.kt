package com.oneview.app.features.viewer

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import com.oneview.app.engines.image.ImageDocumentSession
import com.oneview.app.engines.pdf.PdfDocumentSession
import com.oneview.app.engines.text.TextDocumentSession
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
    var renderRetryNonce by remember(uri) { mutableIntStateOf(0) }
    var isFavorite by remember(uri) { mutableStateOf(false) }
    var immersive by remember(uri) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var passwordInput by remember(uri) { mutableStateOf("") }
    var passwordAttempt by remember(uri) { mutableStateOf<String?>(null) }
    var passwordAttemptNonce by remember(uri) { mutableIntStateOf(0) }
    var textSizeSp by remember { mutableFloatStateOf(14f) }
    var wordWrap by remember { mutableStateOf(true) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(uri, passwordAttemptNonce) {
        loadState = LoadResult.Loading
        val previous = if (rememberPosition) app.database.recentDocumentDao().getByUri(uri.toString()) else null
        isFavorite = previous?.isFavorite ?: false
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

    DisposableEffect(activeSession) {
        onDispose { activeSession?.close() }
    }

    LaunchedEffect(activeSession, currentPage, renderRetryNonce) {
        val pdfSession = activeSession as? PdfDocumentSession ?: return@LaunchedEffect
        pdfRenderError = false
        val renderResult = pdfSession.renderPage(currentPage, targetWidthPx = 1440)
        renderResult
            .onSuccess { bmp ->
                pdfBitmap = bmp
                if (rememberPosition) {
                    app.database.recentDocumentDao().updateReadingPosition(
                        uriString = uri.toString(),
                        page = currentPage,
                        total = pdfSession.pageCount,
                        zoom = scale
                    )
                }
            }
            .onFailure {
                pdfBitmap = null
                pdfRenderError = true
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
                                Text("${currentPage + 1} / ${session.pageCount}", style = MaterialTheme.typography.bodyMedium)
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
                                IconButton(onClick = { textSizeSp = (textSizeSp - 2f).coerceAtLeast(11f) }) {
                                    Icon(Icons.Outlined.TextDecrease, contentDescription = "Smaller text")
                                }
                                IconButton(onClick = { textSizeSp = (textSizeSp + 2f).coerceAtMost(24f) }) {
                                    Icon(Icons.Outlined.TextIncrease, contentDescription = "Larger text")
                                }
                                IconButton(onClick = { wordWrap = !wordWrap }) {
                                    Icon(Icons.Outlined.WrapText, contentDescription = "Toggle wrap")
                                }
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
                            Build.VERSION.SDK_INT >= 35 -> {
                            Column(
                                modifier = Modifier.padding(24.dp),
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
                                    message = "ONEVIEW could not render page ${currentPage + 1} safely.",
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
                                            detectTransformGestures { _, pan, zoom, _ ->
                                                val newScale = (scale * zoom).coerceIn(1f, 3.5f)
                                                scale = newScale
                                                if (newScale > 1f) {
                                                    offsetX += pan.x
                                                    offsetY += pan.y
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
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (session.isTruncated) {
                                Surface(
                                    color = extra.elevatedSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Large text file truncated to 512,000 characters for memory safety.",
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
                                val displayed = remember(session.text, searchQuery) {
                                    if (searchQuery.isBlank()) session.text
                                    else session.text.lineSequence()
                                        .filter { it.contains(searchQuery, ignoreCase = true) }
                                        .joinToString("\n")
                                        .ifEmpty { "No matching lines." }
                                }
                                Text(
                                    text = displayed,
                                    fontSize = textSizeSp.sp,
                                    lineHeight = (textSizeSp * 1.45f).sp,
                                    softWrap = wordWrap,
                                    fontFamily = if (session.metadata.extension in setOf("json", "xml", "yaml", "yml", "log")) {
                                        FontFamily.Monospace
                                    } else {
                                        FontFamily.SansSerif
                                    }
                                )
                            }
                        }
                    }
                    is ImageDocumentSession -> {
                        AsyncImage(
                            model = session.uri,
                            contentDescription = session.metadata.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val newScale = (scale * zoom).coerceIn(1f, 4f)
                                        scale = newScale
                                        if (newScale > 1f) {
                                            offsetX += pan.x
                                            offsetY += pan.y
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

    if (detailsOpen) {
        AlertDialog(
            onDismissRequest = { detailsOpen = false },
            confirmButton = {
                TextButton(onClick = { detailsOpen = false }) { Text("Close") }
            },
            title = { Text("File details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${metadata?.displayName ?: title}", style = MaterialTheme.typography.bodySmall)
                    Text("MIME: ${metadata?.detectedMimeType ?: "Unknown"}", style = MaterialTheme.typography.bodySmall)
                    Text("Signature: ${metadata?.signatureLabel ?: "Unknown"}", style = MaterialTheme.typography.bodySmall)
                    Text("Capability: ${metadata?.capabilityLevel?.label ?: "Level 0"}", style = MaterialTheme.typography.bodySmall)
                }
            }
        )
    }
}

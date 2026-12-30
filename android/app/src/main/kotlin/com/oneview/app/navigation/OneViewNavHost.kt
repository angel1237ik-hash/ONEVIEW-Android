package com.oneview.app.navigation

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oneview.app.OneViewApplication
import com.oneview.app.core.database.UserPreferences
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.model.DocumentCategory
import com.oneview.app.core.storage.UriDocumentAccess
import com.oneview.app.features.files.FilesScreen
import com.oneview.app.features.home.HomeScreen
import com.oneview.app.features.saved.SavedScreen
import com.oneview.app.features.settings.SettingsScreen
import com.oneview.app.features.viewer.ViewerScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class PrimaryDestination(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Outlined.Home),
    FILES("Files", Icons.Outlined.Folder),
    SAVED("Saved", Icons.Outlined.BookmarkBorder),
    SETTINGS("Settings", Icons.Outlined.Settings)
}

/**
 * Adaptive navigation shell:
 * - Compact (< 600dp, phones): Bottom NavigationBar, no sidebar.
 * - Medium (600dp..839dp, tablets/foldables): Left NavigationRail.
 * - Expanded (>= 840dp, large tablets/desktop): Permanent navigation drawer.
 *
 * Uses rememberSaveable so active tab, filter, and open document URI survive
 * rotation and process recreation.
 */
@Composable
fun OneViewNavHost(
    app: OneViewApplication,
    preferences: UserPreferences,
    externalUri: Uri?,
    onConsumeExternalUri: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = LocalOneViewColors.current

    var currentTabName by rememberSaveable { mutableStateOf(PrimaryDestination.HOME.name) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var activeViewerUriString by rememberSaveable { mutableStateOf<String?>(null) }

    val currentTab = runCatching { PrimaryDestination.valueOf(currentTabName) }
        .getOrDefault(PrimaryDestination.HOME)
    val selectedCategory = selectedCategoryName?.let {
        runCatching { DocumentCategory.valueOf(it) }.getOrNull()
    }
    val activeViewerUri = activeViewerUriString?.let { Uri.parse(it) }

    val recentDocs by app.database.recentDocumentDao()
        .observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            UriDocumentAccess.takePersistableReadPermissionIfGranted(
                context.contentResolver,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            activeViewerUriString = uri.toString()
        }
    }

    LaunchedEffect(externalUri) {
        if (externalUri != null) {
            activeViewerUriString = externalUri.toString()
            onConsumeExternalUri()
        }
    }

    val openPicker: () -> Unit = {
        openDocumentLauncher.launch(
            arrayOf(
                "application/pdf",
                "text/plain",
                "text/markdown",
                "text/x-markdown",
                "text/csv",
                "text/tab-separated-values",
                "text/html",
                "application/xhtml+xml",
                "application/json",
                "application/xml",
                "text/xml",
                "application/rtf",
                "text/rtf",
                "image/*",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-word.document.macroenabled.12",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.template",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel.sheet.macroenabled.12",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.template",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint.presentation.macroenabled.12",
                "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
                "application/vnd.oasis.opendocument.text",
                "application/vnd.oasis.opendocument.spreadsheet",
                "application/vnd.oasis.opendocument.presentation",
                "application/epub+zip",
                "application/zip",
                "application/x-cbz",
                "application/vnd.comicbook+zip",
                "application/java-archive",
                "application/x-tar",
                "application/gzip",
                "application/x-gzip"
            )
        )
    }

    val removeRecentDocument: (String) -> Unit = { uriStr ->
        scope.launch { app.database.recentDocumentDao().deleteByUri(uriStr) }
    }

    if (activeViewerUri != null) {
        BackHandler { activeViewerUriString = null }
        ViewerScreen(
            uri = activeViewerUri,
            app = app,
            rememberPosition = preferences.rememberReadingPosition,
            onBack = { activeViewerUriString = null },
            onOpenPicker = openPicker,
            onRemoveFromHistory = {
                val target = activeViewerUri.toString()
                scope.launch { app.database.recentDocumentDao().deleteByUri(target) }
                activeViewerUriString = null
            },
            onOpenWithAnotherApp = { uri, mime ->
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(viewIntent, "Open with")) }
            }
        )
        return
    }

    val renderScreen: @Composable (Boolean) -> Unit = { isCompact ->
        when (currentTab) {
            PrimaryDestination.HOME -> HomeScreen(
                recentDocs = recentDocs,
                isCompact = isCompact,
                onOpenPicker = openPicker,
                onSelectCategory = { cat ->
                    selectedCategoryName = cat?.name
                    currentTabName = PrimaryDestination.FILES.name
                },
                onOpenDocument = { uriStr -> activeViewerUriString = uriStr },
                onToggleFavorite = { uriStr, fav ->
                    scope.launch { app.database.recentDocumentDao().setFavorite(uriStr, fav) }
                },
                onRemoveDocument = removeRecentDocument,
                onViewAll = {
                    selectedCategoryName = null
                    currentTabName = PrimaryDestination.FILES.name
                }
            )

            PrimaryDestination.FILES -> FilesScreen(
                docs = recentDocs,
                selectedCategory = selectedCategory,
                onCategorySelected = { selectedCategoryName = it?.name },
                onOpenPicker = openPicker,
                onOpenDocument = { uriStr -> activeViewerUriString = uriStr },
                onToggleFavorite = { uriStr, fav ->
                    scope.launch { app.database.recentDocumentDao().setFavorite(uriStr, fav) }
                },
                onRemoveDocument = removeRecentDocument
            )

            PrimaryDestination.SAVED -> SavedScreen(
                docs = recentDocs.filter { it.isFavorite },
                onOpenPicker = openPicker,
                onOpenDocument = { uriStr -> activeViewerUriString = uriStr },
                onToggleFavorite = { uriStr, fav ->
                    scope.launch { app.database.recentDocumentDao().setFavorite(uriStr, fav) }
                },
                onRemoveDocument = removeRecentDocument
            )

            PrimaryDestination.SETTINGS -> SettingsScreen(
                preferences = preferences,
                onThemeChange = { mode -> scope.launch { app.preferencesStore.setThemeMode(mode) } },
                onAccentChange = { acc -> scope.launch { app.preferencesStore.setAccentChoice(acc) } },
                onRememberPositionChange = { enabled ->
                    scope.launch { app.preferencesStore.setRememberReadingPosition(enabled) }
                },
                onClearRecent = { scope.launch { app.database.recentDocumentDao().clearAll() } },
                onClearTempFiles = {
                    scope.launch(Dispatchers.IO) { UriDocumentAccess.clearTempFiles(context.cacheDir) }
                }
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompact = maxWidth < 600.dp
        val isExpanded = maxWidth >= 840.dp

        when {
            isExpanded -> {
                PermanentNavigationDrawer(
                    drawerContent = {
                        PermanentDrawerSheet(
                            modifier = Modifier.width(220.dp),
                            drawerContainerColor = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .safeDrawingPadding()
                                    .padding(horizontal = 12.dp, vertical = 16.dp)
                            ) {
                                Text(
                                    text = "ONEVIEW",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                PrimaryDestination.entries.forEach { dest ->
                                    NavigationDrawerItem(
                                        selected = currentTab == dest,
                                        onClick = { currentTabName = dest.name },
                                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                                        label = { Text(dest.label) }
                                    )
                                }
                            }
                        }
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                    ) {
                        renderScreen(false)
                    }
                }
            }

            !isCompact -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = extra.secondaryText
                    ) {
                        Spacer(Modifier.height(12.dp))
                        PrimaryDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = currentTab == dest,
                                onClick = { currentTabName = dest.name },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        renderScreen(false)
                    }
                }
            }

            else -> {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = extra.secondaryText
                        ) {
                            PrimaryDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = currentTab == dest,
                                    onClick = { currentTabName = dest.name },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        renderScreen(true)
                    }
                }
            }
        }
    }
}

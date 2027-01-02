package com.oneview.app.features.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oneview.app.core.database.RecentDocumentEntity
import com.oneview.app.core.designsystem.OneViewEmptyState
import com.oneview.app.core.designsystem.OneViewFileGridCard
import com.oneview.app.core.designsystem.OneViewFileRow
import com.oneview.app.core.designsystem.OneViewSearchBar
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.DocumentCategory
import com.oneview.app.core.model.SortField

private val FILE_FILTERS: List<Pair<String, DocumentCategory?>> = listOf(
    "All" to null,
    "PDF" to DocumentCategory.PDF,
    "Docs" to DocumentCategory.WORD,
    "Sheets" to DocumentCategory.SPREADSHEET,
    "Slides" to DocumentCategory.PRESENTATION,
    "Books" to DocumentCategory.EBOOK,
    "Images" to DocumentCategory.IMAGE,
    "Text" to DocumentCategory.TEXT,
    "Web" to DocumentCategory.WEB,
    "Music" to DocumentCategory.AUDIO,
    "Videos" to DocumentCategory.VIDEO,
    "Archives" to DocumentCategory.ARCHIVE,
    "Email" to DocumentCategory.EMAIL,
    "More" to DocumentCategory.OTHER
)

@Composable
fun FilesScreen(
    docs: List<RecentDocumentEntity>,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedCategory: DocumentCategory?,
    onCategorySelected: (DocumentCategory?) -> Unit,
    onOpenPicker: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onRemoveDocument: (String) -> Unit
) {
    var sortFieldName by rememberSaveable { mutableStateOf(SortField.DATE.name) }
    var isGrid by rememberSaveable { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val sortField = runCatching { SortField.valueOf(sortFieldName) }.getOrDefault(SortField.DATE)

    val filtered = remember(docs, selectedCategory, query, sortField) {
        val matches = docs.filter { entity ->
            val catMatch = selectedCategory == null || entity.categoryName == selectedCategory.name
            val qMatch = query.isBlank() || entity.displayName.contains(query, ignoreCase = true)
            catMatch && qMatch
        }
        when (sortField) {
            SortField.NAME -> matches.sortedBy { it.displayName.lowercase() }
            SortField.SIZE -> matches.sortedByDescending { it.sizeBytes ?: -1L }
            SortField.TYPE -> matches.sortedBy { it.categoryName }
            SortField.DATE -> matches.sortedByDescending { it.lastOpenedMillis }
        }
    }

    // A new order, filter or search starts at the top; coming back from a file keeps the place.
    val listState = rememberSaveable(selectedCategory, query, sortField, saver = LazyListState.Saver) { LazyListState() }
    val gridState = rememberSaveable(selectedCategory, query, sortField, saver = LazyGridState.Saver) { LazyGridState() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Files", style = MaterialTheme.typography.headlineSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { sortMenuOpen = true }) {
                        Icon(Icons.Outlined.Sort, contentDescription = "Sort files")
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        SortField.entries.forEach { field ->
                            DropdownMenuItem(
                                text = { Text("Sort by ${field.name.lowercase().replaceFirstChar { it.uppercase() }}") },
                                onClick = {
                                    sortFieldName = field.name
                                    sortMenuOpen = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = { isGrid = !isGrid }) {
                    Icon(
                        imageVector = if (isGrid) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                        contentDescription = if (isGrid) "List view" else "Grid view"
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            OneViewSearchBar(query = query, onQueryChange = onQueryChange, placeholder = "Search opened files...")
        }

        Spacer(Modifier.height(12.dp))

        // Coming from a Home category, the selected chip may be outside the visible part of the row.
        val chipState = rememberLazyListState()
        LaunchedEffect(selectedCategory) {
            chipState.animateScrollToItem(FILE_FILTERS.indexOfFirst { it.second == selectedCategory }.coerceAtLeast(0))
        }
        LazyRow(
            state = chipState,
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(FILE_FILTERS) { (label, cat) ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { onCategorySelected(cat) },
                    label = { Text(label, maxLines = 1) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when {
            filtered.isEmpty() -> {
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    OneViewEmptyState(
                        title = when {
                            query.isNotBlank() -> "No files found"
                            selectedCategory == null -> "No files opened yet"
                            selectedCategory == DocumentCategory.OTHER -> "No other files opened yet"
                            else -> "Nothing opened in ${FILE_FILTERS.first { it.second == selectedCategory }.first} yet"
                        },
                        description = if (query.isNotBlank()) "No opened file has this name."
                        else "Files you open appear here. Tap the button to choose one from your device.",
                        actionLabel = "Open a file",
                        onAction = onOpenPicker
                    )
                }
            }

            isGrid -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.uriString }) { doc ->
                        val cat = runCatching { DocumentCategory.valueOf(doc.categoryName) }
                            .getOrDefault(DocumentCategory.OTHER)
                        val extLabel = doc.extension.uppercase().ifEmpty { cat.shortLabel }
                        val sizeLabel = doc.sizeBytes?.takeIf { it >= 0L }?.let { SafeZipReader.formatBytes(it) }
                        val subtitle = if (sizeLabel != null) "$extLabel · $sizeLabel" else extLabel
                        OneViewFileGridCard(
                            title = doc.displayName,
                            subtitle = subtitle,
                            category = cat,
                            onClick = { onOpenDocument(doc.uriString) },
                            isFavorite = doc.isFavorite,
                            onToggleFavorite = { onToggleFavorite(doc.uriString, !doc.isFavorite) },
                            onRemoveClick = { onRemoveDocument(doc.uriString) }
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.uriString }) { doc ->
                        val cat = runCatching { DocumentCategory.valueOf(doc.categoryName) }
                            .getOrDefault(DocumentCategory.OTHER)
                        val extLabel = doc.extension.uppercase().ifEmpty { cat.shortLabel }
                        val sizeLabel = doc.sizeBytes?.takeIf { it >= 0L }?.let { SafeZipReader.formatBytes(it) }
                        val subtitle = if (sizeLabel != null) "$extLabel · $sizeLabel" else extLabel
                        OneViewFileRow(
                            title = doc.displayName,
                            subtitle = subtitle,
                            category = cat,
                            onClick = { onOpenDocument(doc.uriString) },
                            isFavorite = doc.isFavorite,
                            onToggleFavorite = { onToggleFavorite(doc.uriString, !doc.isFavorite) },
                            onRemoveClick = { onRemoveDocument(doc.uriString) }
                        )
                    }
                }
            }
        }
    }
}

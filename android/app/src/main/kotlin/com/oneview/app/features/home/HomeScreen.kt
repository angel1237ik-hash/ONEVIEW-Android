package com.oneview.app.features.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.oneview.app.core.database.RecentDocumentEntity
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.designsystem.OneViewButton
import com.oneview.app.core.designsystem.OneViewCategoryCard
import com.oneview.app.core.designsystem.OneViewEmptyState
import com.oneview.app.core.designsystem.OneViewFileRow
import com.oneview.app.core.designsystem.OneViewSearchBar
import com.oneview.app.core.designsystem.OneViewSectionHeader
import com.oneview.app.core.designsystem.accentColor
import com.oneview.app.core.model.DocumentCategory
import java.text.DecimalFormat

private data class HomeCategoryTile(
    val label: String,
    val category: DocumentCategory?,
    val icon: ImageVector
)

private val HOME_CATEGORIES = listOf(
    HomeCategoryTile("PDF", DocumentCategory.PDF, Icons.Outlined.PictureAsPdf),
    HomeCategoryTile("Docs", DocumentCategory.WORD, Icons.Outlined.Description),
    HomeCategoryTile("Sheets", DocumentCategory.SPREADSHEET, Icons.Outlined.TableChart),
    HomeCategoryTile("Slides", DocumentCategory.PRESENTATION, Icons.Outlined.Slideshow),
    HomeCategoryTile("Books", DocumentCategory.EBOOK, Icons.Outlined.MenuBook),
    HomeCategoryTile("Images", DocumentCategory.IMAGE, Icons.Outlined.Image),
    HomeCategoryTile("Text", DocumentCategory.TEXT, Icons.Outlined.TextSnippet),
    HomeCategoryTile("Archives", DocumentCategory.ARCHIVE, Icons.Outlined.FolderZip),
    HomeCategoryTile("More", null, Icons.Outlined.MoreHoriz)
)

@Composable
fun HomeScreen(
    recentDocs: List<RecentDocumentEntity>,
    isCompact: Boolean,
    onOpenPicker: () -> Unit,
    onSelectCategory: (DocumentCategory?) -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onRemoveDocument: (String) -> Unit,
    onViewAll: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val extra = LocalOneViewColors.current

    val visibleRecent = remember(recentDocs, query) {
        if (query.isBlank()) recentDocs.take(6)
        else recentDocs.filter { it.displayName.contains(query, ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = if (isCompact) 20.dp else 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text(
                    text = "ONEVIEW",
                    style = MaterialTheme.typography.labelMedium,
                    color = extra.secondaryText
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Documents.",
                    style = MaterialTheme.typography.displaySmall
                )
            }
        }

        item {
            if (isCompact) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OneViewSearchBar(query = query, onQueryChange = { query = it })
                    OneViewButton(
                        text = "Open a file",
                        leadingIcon = Icons.Outlined.FileOpen,
                        onClick = onOpenPicker,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OneViewSearchBar(query = query, onQueryChange = { query = it }, modifier = Modifier.weight(1f))
                    OneViewButton(
                        text = "Open a file",
                        leadingIcon = Icons.Outlined.FileOpen,
                        onClick = onOpenPicker
                    )
                }
            }
        }

        item {
            OneViewSectionHeader(title = "Categories")
            Spacer(Modifier.height(8.dp))
            if (isCompact) {
                // Sleek horizontally scrollable categories for one-handed phone use
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(HOME_CATEGORIES) { tile ->
                        val tint = tile.category?.accentColor() ?: extra.secondaryText
                        OneViewCategoryCard(
                            label = tile.label,
                            icon = tile.icon,
                            tint = tint,
                            onClick = { onSelectCategory(tile.category) },
                            modifier = Modifier.width(78.dp)
                        )
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    HOME_CATEGORIES.take(8).forEach { tile ->
                        val tint = tile.category?.accentColor() ?: extra.secondaryText
                        OneViewCategoryCard(
                            label = tile.label,
                            icon = tile.icon,
                            tint = tint,
                            onClick = { onSelectCategory(tile.category) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            OneViewSectionHeader(
                title = if (query.isBlank()) "Recent documents" else "Search results",
                actionLabel = if (recentDocs.isNotEmpty()) "See all" else null,
                onActionClick = onViewAll
            )
        }

        if (visibleRecent.isEmpty()) {
            item {
                OneViewEmptyState(
                    title = if (query.isBlank()) "No recent documents" else "No matches found",
                    description = if (query.isBlank()) {
                        "Open a PDF, text note, or image, or tap a document from another app."
                    } else {
                        "Try another file name or open a file from your device."
                    },
                    actionLabel = if (query.isBlank()) "Open a file" else null,
                    onAction = if (query.isBlank()) onOpenPicker else null
                )
            }
        } else {
            items(visibleRecent, key = { it.uriString }) { doc ->
                val cat = runCatching { DocumentCategory.valueOf(doc.categoryName) }
                    .getOrDefault(DocumentCategory.OTHER)
                val sizeLabel = formatBytes(doc.sizeBytes)
                val extLabel = doc.extension.uppercase().ifEmpty { cat.shortLabel }
                OneViewFileRow(
                    title = doc.displayName,
                    subtitle = "$extLabel · $sizeLabel",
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

private fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes < 0L) return "Unknown size"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${DecimalFormat("#.#").format(kb)} KB"
    val mb = kb / 1024.0
    return "${DecimalFormat("#.#").format(mb)} MB"
}

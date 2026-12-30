package com.oneview.app.features.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oneview.app.core.database.RecentDocumentEntity
import com.oneview.app.core.designsystem.OneViewEmptyState
import com.oneview.app.core.designsystem.OneViewFileRow
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.DocumentCategory

@Composable
fun SavedScreen(
    docs: List<RecentDocumentEntity>,
    onOpenPicker: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onRemoveDocument: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(text = "Saved", style = MaterialTheme.typography.headlineSmall)
        }
        if (docs.isEmpty()) {
            item {
                OneViewEmptyState(
                    title = "No saved documents",
                    description = "Star any document to keep it quickly accessible here.",
                    actionLabel = "Open a file",
                    onAction = onOpenPicker
                )
            }
        } else {
            items(docs, key = { it.uriString }) { doc ->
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
                    onToggleFavorite = { onToggleFavorite(doc.uriString, false) },
                    onRemoveClick = { onRemoveDocument(doc.uriString) }
                )
            }
        }
    }
}

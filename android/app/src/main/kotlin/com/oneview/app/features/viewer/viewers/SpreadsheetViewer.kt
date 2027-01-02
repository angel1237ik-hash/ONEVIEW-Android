package com.oneview.app.features.viewer.viewers

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.engines.office.OfficeParsers
import com.oneview.app.engines.structured.ParsedTableData
import kotlinx.coroutines.launch

private fun parseSafeHexColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrNull()
}

private fun parseCellRef(ref: String, maxRows: Int, maxCols: Int): Pair<Int, Int>? {
    val clean = ref.trim().uppercase()
    val match = Regex("""^([A-Z]{1,3})(\d{1,5})$""").find(clean) ?: return null
    val colLabel = match.groupValues[1]
    val rowNum = match.groupValues[2].toIntOrNull() ?: return null
    val colIdx = OfficeParsers.parseColumnIndex(colLabel)
    val rowIdx = rowNum - 1
    if (rowIdx !in 0 until maxRows || colIdx !in 0 until maxCols) return null
    return rowIdx to colIdx
}

/**
 * Upgraded spreadsheet/CSV/TSV grid viewer supporting:
 * - Excel-style column headers (A, B, C...) & row numbers
 * - Cell styling from SpreadsheetCellMeta (bold, text/fill colors, alignment, merge badge)
 * - Active cell inspector / formula bar with copy-to-clipboard
 * - Jump-to-cell dialog (e.g. C12)
 * - Zoom scale buttons (- / +)
 * - Sheet tabs & row filter search
 */
@Suppress("DEPRECATION")
@Composable
fun SpreadsheetViewer(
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
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val safeSheetIdx = selectedSheetIndex.coerceIn(0, (sheets.size - 1).coerceAtLeast(0))
    val activeSheet = sheets.getOrNull(safeSheetIdx)

    var selectedCell by remember(safeSheetIdx) { mutableStateOf(0 to 0) }
    var colScale by remember { mutableFloatStateOf(1f) }
    var jumpDialogOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()

    Column(modifier = modifier.fillMaxSize()) {
        if (!fidelityNote.isNullOrBlank()) {
            FidelityNoticeBanner(fidelityNote)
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
            FidelityNoticeBanner("Large sheet capped at 2,000 rows × 64 columns for smooth offline viewing.")
        }

        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Filter rows..."
            )
        }

        if (activeSheet == null || activeSheet.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This sheet is empty.", style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText)
            }
            return@Column
        }

        // Active Cell Inspector / Formula Bar + Zoom + Jump-to-Cell
        val (selRow, selCol) = selectedCell
        val selValue = activeSheet.rows.getOrNull(selRow)?.getOrNull(selCol).orEmpty()
        val selMeta = activeSheet.cellMeta[selRow to selCol]
        val selRef = "${OfficeParsers.columnIndexToLabel(selCol)}${selRow + 1}"

        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clickable { jumpDialogOpen = true }
                ) {
                    Text(
                        text = selRef,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                    if (!selMeta?.formula.isNullOrBlank()) {
                        val normalizedFormula = selMeta!!.formula!!.removePrefix("=")
                        Text(
                            text = "fx =$normalizedFormula",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = selValue.ifEmpty { "(empty)" },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selValue.isEmpty()) extra.secondaryText else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        val copyText = selMeta?.formula?.let { "=${it.removePrefix("=")}" } ?: selValue
                        clipboard.setText(AnnotatedString(copyText))
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy cell value", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = { jumpDialogOpen = true },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Outlined.MyLocation, contentDescription = "Jump to cell", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    enabled = colScale > 0.7f,
                    onClick = { colScale = (colScale - 0.15f).coerceAtLeast(0.7f) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Outlined.ZoomOut, contentDescription = "Shrink cells", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    enabled = colScale < 1.75f,
                    onClick = { colScale = (colScale + 0.15f).coerceAtMost(1.75f) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Outlined.ZoomIn, contentDescription = "Enlarge cells", modifier = Modifier.size(20.dp))
                }
            }
        }
        HorizontalDivider(color = extra.divider)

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
        val colWidth = (140f * colScale).dp
        val rowNumWidth = (46f * colScale.coerceAtMost(1.25f)).dp
        val cellFontSize = (12.5f * colScale.coerceIn(0.85f, 1.35f)).sp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll)
        ) {
            // Sticky Column Header Row (A, B, C...)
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
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(rowNumWidth)
                )
                for (c in 0 until colCount) {
                    val isColSelected = c == selCol
                    Text(
                        text = OfficeParsers.columnIndexToLabel(c),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isColSelected) MaterialTheme.colorScheme.primary else extra.secondaryText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .width(colWidth)
                            .padding(horizontal = 6.dp)
                    )
                }
            }
            HorizontalDivider(color = extra.divider)

            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(filteredRows, key = { it.first }) { (rowIdx, row) ->
                    val isHeaderRow = rowIdx == 0
                    val isRowSelected = rowIdx == selRow
                    Row(
                        modifier = Modifier
                            .background(
                                if (isHeaderRow) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.background
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(rowNumWidth)
                                .background(
                                    if (isRowSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else extra.elevatedSurface.copy(alpha = 0.65f)
                                )
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (rowIdx + 1).toString(),
                                fontSize = cellFontSize,
                                color = if (isRowSelected) MaterialTheme.colorScheme.primary else extra.secondaryText
                            )
                        }
                        for (c in 0 until colCount) {
                            val cellMeta = activeSheet.cellMeta[rowIdx to c]
                            val cellText = row.getOrElse(c) { "" }
                            val bgFromFile = parseSafeHexColor(cellMeta?.bgColorHex)
                            val fgFromFile = parseSafeHexColor(cellMeta?.textColorHex)
                            val isSelectedCell = rowIdx == selRow && c == selCol
                            val align = when (cellMeta?.horizontalAlign) {
                                "right" -> TextAlign.End
                                "center" -> TextAlign.Center
                                else -> TextAlign.Start
                            }
                            val mergeBadge = if (cellMeta != null && (cellMeta.colSpan > 1 || cellMeta.rowSpan > 1)) {
                                " [${cellMeta.colSpan}×${cellMeta.rowSpan}]"
                            } else ""

                            Surface(
                                color = bgFromFile ?: Color.Transparent,
                                border = if (isSelectedCell) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    BorderStroke(0.5.dp, extra.divider.copy(alpha = 0.35f))
                                },
                                modifier = Modifier
                                    .width(colWidth)
                                    .clickable { selectedCell = rowIdx to c }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = cellText + mergeBadge,
                                        fontSize = cellFontSize,
                                        fontWeight = when {
                                            cellMeta?.isBold == true || isHeaderRow -> FontWeight.SemiBold
                                            else -> FontWeight.Normal
                                        },
                                        color = fgFromFile ?: MaterialTheme.colorScheme.onBackground,
                                        textAlign = align,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (jumpDialogOpen && activeSheet != null) {
        var refInput by remember { mutableStateOf("") }
        val target = parseCellRef(refInput, activeSheet.rows.size, activeSheet.maxColumns)
        val colWidthPx = with(density) { (140f * colScale).dp.roundToPx() }
        val performJump: () -> Unit = {
            if (target != null) {
                selectedCell = target
                jumpDialogOpen = false
                scope.launch {
                    listState.scrollToItem(target.first.coerceIn(0, (activeSheet.rows.size - 1).coerceAtLeast(0)))
                    hScroll.scrollTo((target.second * colWidthPx).coerceAtLeast(0))
                }
            }
        }
        AlertDialog(
            onDismissRequest = { jumpDialogOpen = false },
            confirmButton = {
                TextButton(
                    enabled = target != null,
                    onClick = performJump
                ) { Text("Jump") }
            },
            dismissButton = {
                TextButton(onClick = { jumpDialogOpen = false }) { Text("Cancel") }
            },
            title = { Text("Jump to cell") },
            text = {
                OutlinedTextField(
                    value = refInput,
                    onValueChange = { if (it.length <= 8) refInput = it.uppercase() },
                    singleLine = true,
                    label = { Text("e.g. A1, C12") },
                    isError = refInput.isNotEmpty() && target == null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { performJump() })
                )
            }
        )
    }
}

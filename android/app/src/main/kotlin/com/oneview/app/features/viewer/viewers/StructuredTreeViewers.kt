package com.oneview.app.features.viewer.viewers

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.engines.structured.JsonValueKind
import com.oneview.app.engines.structured.StructuredTreeParsers

/**
 * Collapsible, syntax-highlighted JSON tree inspector with JSONPath selection,
 * copy-to-clipboard, Expand All / Collapse All, search filter, and raw source toggle.
 */
@Suppress("DEPRECATION")
@Composable
fun JsonTreeViewer(
    rawJson: String,
    formattedJson: String,
    isTruncated: Boolean,
    formatWarning: String?,
    showRawSource: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    textSizeSp: Float,
    wordWrap: Boolean,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    val clipboard = LocalClipboardManager.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val keyColor = if (isDark) Color(0xFF7DD3FC) else Color(0xFF0369A1)
    val stringColor = if (isDark) Color(0xFF86EFAC) else Color(0xFF15803D)
    val numberColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
    val boolColor = if (isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
    val nullColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val braceColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)

    val parsedResult = remember(rawJson) { StructuredTreeParsers.parseJsonElement(rawJson) }
    val rootElement = parsedResult.getOrNull()
    val parseError = parsedResult.exceptionOrNull()?.message

    var expandedPaths by remember(rawJson) {
        mutableStateOf(
            if (rootElement != null) {
                StructuredTreeParsers.collectJsonExpandablePaths(rootElement, maxDepth = 1)
            } else emptySet()
        )
    }
    var selectedPath by remember(rawJson) { mutableStateOf("$") }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        if (isTruncated) {
            FidelityNoticeBanner("Large JSON file truncated to 512,000 characters for memory safety.")
        }
        val warning = formatWarning ?: parseError?.let { "Malformed JSON: $it" }
        if (!warning.isNullOrBlank()) {
            FidelityNoticeBanner(warning)
        }
        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search keys or values..."
            )
        }

        if (showRawSource || rootElement == null) {
            RawMonospaceFallback(
                text = if (searchQuery.isBlank()) formattedJson
                else formattedJson.lineSequence()
                    .filter { it.contains(searchQuery, ignoreCase = true) }
                    .joinToString("\n")
                    .ifEmpty { "No matching lines." },
                textSizeSp = textSizeSp,
                wordWrap = wordWrap
            )
            return@Column
        }

        // Toolbar strip: selected JSONPath + copy + Expand/Collapse all
        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = copiedNotice ?: selectedPath,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = extra.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(selectedPath))
                        copiedNotice = "Copied path"
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy JSONPath", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = {
                        expandedPaths = StructuredTreeParsers.collectJsonExpandablePaths(rootElement, maxDepth = 10)
                        copiedNotice = null
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Outlined.UnfoldMore, contentDescription = "Expand all", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        expandedPaths = setOf("$")
                        copiedNotice = null
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Outlined.UnfoldLess, contentDescription = "Collapse all", modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider(color = extra.divider)

        val rows = remember(rootElement, expandedPaths, searchQuery) {
            StructuredTreeParsers.flattenJson(rootElement, expandedPaths, searchQuery)
        }

        if (rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching JSON entries.", style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText)
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(rows, key = { it.id }) { row ->
                val isSelected = row.path == selectedPath
                val valColor = when (row.kind) {
                    JsonValueKind.STRING -> stringColor
                    JsonValueKind.NUMBER -> numberColor
                    JsonValueKind.BOOLEAN -> boolColor
                    JsonValueKind.NULL -> nullColor
                    JsonValueKind.OBJECT, JsonValueKind.ARRAY -> braceColor
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            else Color.Transparent
                        )
                        .clickable {
                            selectedPath = row.path
                            copiedNotice = null
                            if (row.isExpandable) {
                                expandedPaths = if (row.path in expandedPaths) {
                                    expandedPaths - row.path
                                } else {
                                    expandedPaths + row.path
                                }
                            } else {
                                clipboard.setText(AnnotatedString(row.valuePreview.trim('"')))
                                copiedNotice = "Copied value"
                            }
                        }
                        .padding(
                            start = (8 + (row.depth * 14).coerceAtMost(140)).dp,
                            end = 12.dp,
                            top = 7.dp,
                            bottom = 7.dp
                        ),
                    verticalAlignment = Alignment.Top
                ) {
                    if (row.isExpandable) {
                        Icon(
                            imageVector = if (row.isExpanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                            contentDescription = if (row.isExpanded) "Collapse" else "Expand",
                            tint = extra.secondaryText,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(top = 1.dp)
                        )
                    } else {
                        Spacer(Modifier.width(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = buildAnnotatedString {
                            if (row.keyLabel != null) {
                                withStyle(SpanStyle(color = keyColor, fontWeight = FontWeight.Medium)) {
                                    append(row.keyLabel)
                                }
                                withStyle(SpanStyle(color = extra.secondaryText)) {
                                    append(": ")
                                }
                            }
                            withStyle(SpanStyle(color = valColor)) {
                                append(row.valuePreview)
                            }
                        },
                        fontSize = (textSizeSp - 1f).coerceAtLeast(11f).sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = wordWrap,
                        maxLines = if (wordWrap) 6 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(color = extra.divider.copy(alpha = 0.25f))
            }
        }
    }
}

/**
 * Collapsible, syntax-highlighted XML tree inspector (XXE-safe DOM parser),
 * showing tag names, attributes, namespaces, text values, and XPath copy.
 */
@Suppress("DEPRECATION")
@Composable
fun XmlTreeViewer(
    rawXml: String,
    formattedXml: String,
    isTruncated: Boolean,
    formatWarning: String?,
    showRawSource: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    textSizeSp: Float,
    wordWrap: Boolean,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    val clipboard = LocalClipboardManager.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val tagColor = if (isDark) Color(0xFF7DD3FC) else Color(0xFF0369A1)
    val attrNameColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
    val attrValColor = if (isDark) Color(0xFF86EFAC) else Color(0xFF15803D)
    val textValColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)

    val parsedResult = remember(rawXml) { StructuredTreeParsers.parseXmlTree(rawXml) }
    val rootNode = parsedResult.getOrNull()
    val parseError = parsedResult.exceptionOrNull()?.message

    var expandedPaths by remember(rawXml) {
        mutableStateOf(
            if (rootNode != null) {
                StructuredTreeParsers.collectXmlExpandablePaths(rootNode, maxDepth = 1)
            } else emptySet()
        )
    }
    var selectedPath by remember(rawXml) { mutableStateOf(rootNode?.path ?: "/") }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        if (isTruncated) {
            FidelityNoticeBanner("Large XML file truncated to 512,000 characters for memory safety.")
        }
        val warning = formatWarning ?: parseError?.let { "Malformed XML: $it" }
        if (!warning.isNullOrBlank()) {
            FidelityNoticeBanner(warning)
        }
        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search tags, attributes, or text..."
            )
        }

        if (showRawSource || rootNode == null) {
            RawMonospaceFallback(
                text = if (searchQuery.isBlank()) formattedXml
                else formattedXml.lineSequence()
                    .filter { it.contains(searchQuery, ignoreCase = true) }
                    .joinToString("\n")
                    .ifEmpty { "No matching lines." },
                textSizeSp = textSizeSp,
                wordWrap = wordWrap
            )
            return@Column
        }

        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = copiedNotice ?: selectedPath,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = extra.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(selectedPath))
                        copiedNotice = "Copied XPath"
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy XPath", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = {
                        expandedPaths = StructuredTreeParsers.collectXmlExpandablePaths(rootNode, maxDepth = 10)
                        copiedNotice = null
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Outlined.UnfoldMore, contentDescription = "Expand all", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        expandedPaths = setOf(rootNode.path)
                        copiedNotice = null
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Outlined.UnfoldLess, contentDescription = "Collapse all", modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider(color = extra.divider)

        val rows = remember(rootNode, expandedPaths, searchQuery) {
            StructuredTreeParsers.flattenXml(rootNode, expandedPaths, searchQuery)
        }

        if (rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching XML elements.", style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText)
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(rows, key = { it.id }) { row ->
                val node = row.node
                val isSelected = node.path == selectedPath
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            else Color.Transparent
                        )
                        .clickable {
                            selectedPath = node.path
                            copiedNotice = null
                            if (row.isExpandable) {
                                expandedPaths = if (node.path in expandedPaths) {
                                    expandedPaths - node.path
                                } else {
                                    expandedPaths + node.path
                                }
                            } else if (!node.textValue.isNullOrBlank()) {
                                clipboard.setText(AnnotatedString(node.textValue))
                                copiedNotice = "Copied text"
                            }
                        }
                        .padding(
                            start = (8 + (row.depth * 14).coerceAtMost(140)).dp,
                            end = 12.dp,
                            top = 7.dp,
                            bottom = 7.dp
                        ),
                    verticalAlignment = Alignment.Top
                ) {
                    if (row.isExpandable) {
                        Icon(
                            imageVector = if (row.isExpanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                            contentDescription = if (row.isExpanded) "Collapse" else "Expand",
                            tint = extra.secondaryText,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(top = 1.dp)
                        )
                    } else {
                        Spacer(Modifier.width(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Medium)) {
                                    append("<${node.tagName}")
                                }
                                node.attributes.take(6).forEach { (k, v) ->
                                    append(' ')
                                    withStyle(SpanStyle(color = attrNameColor)) { append(k) }
                                    withStyle(SpanStyle(color = extra.secondaryText)) { append("=") }
                                    withStyle(SpanStyle(color = attrValColor)) { append("\"$v\"") }
                                }
                                if (node.attributes.size > 6) {
                                    withStyle(SpanStyle(color = extra.secondaryText)) {
                                        append(" +${node.attributes.size - 6}")
                                    }
                                }
                                withStyle(SpanStyle(color = tagColor)) {
                                    append(if (node.children.isEmpty() && node.textValue == null) "/>" else ">")
                                }
                            },
                            fontSize = (textSizeSp - 1f).coerceAtLeast(11f).sp,
                            fontFamily = FontFamily.Monospace,
                            softWrap = wordWrap,
                            maxLines = if (wordWrap) 4 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!node.textValue.isNullOrBlank()) {
                            Text(
                                text = node.textValue,
                                color = textValColor,
                                fontSize = (textSizeSp - 1f).coerceAtLeast(11f).sp,
                                fontFamily = FontFamily.Monospace,
                                softWrap = wordWrap,
                                maxLines = if (wordWrap) 4 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp, start = 6.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(color = extra.divider.copy(alpha = 0.25f))
            }
        }
    }
}

@Composable
private fun RawMonospaceFallback(
    text: String,
    textSizeSp: Float,
    wordWrap: Boolean
) {
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    SelectionContainer {
        Text(
            text = text,
            fontSize = textSizeSp.sp,
            lineHeight = (textSizeSp * 1.45f).sp,
            softWrap = wordWrap,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .fillMaxSize()
                .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                .verticalScroll(vScroll)
                .padding(16.dp)
        )
    }
}

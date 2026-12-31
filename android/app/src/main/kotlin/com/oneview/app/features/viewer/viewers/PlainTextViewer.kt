package com.oneview.app.features.viewer.viewers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.engines.text.TextDocumentSession

/**
 * Dedicated plain text / log / config viewer featuring text selection,
 * optional line numbers gutter, encoding indicator, word wrap toggle,
 * and inline search highlighting.
 */
@Composable
fun PlainTextViewer(
    session: TextDocumentSession,
    showLineNumbers: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    textSizeSp: Float,
    wordWrap: Boolean,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    val useMono = session.metadata.extension.lowercase() in setOf(
        "json", "xml", "xsl", "xsd", "yaml", "yml", "log", "ini", "cfg", "conf", "rst"
    )
    val fontFamily = if (useMono) FontFamily.Monospace else FontFamily.SansSerif
    val hScroll = rememberScrollState()

    val lines = remember(session.formattedText) {
        session.formattedText.split('\n')
    }
    val displayedLines = remember(lines, searchQuery) {
        if (searchQuery.isBlank()) {
            lines.mapIndexed { idx, line -> (idx + 1) to line }
        } else {
            lines.mapIndexedNotNull { idx, line ->
                if (line.contains(searchQuery, ignoreCase = true)) (idx + 1) to line else null
            }
        }
    }

    val gutterWidth = remember(lines.size) {
        val digits = lines.size.toString().length.coerceAtLeast(2)
        (digits * 9 + 14).dp
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (session.isTruncated) {
            FidelityNoticeBanner("Large text file truncated to 512,000 characters for memory safety.")
        }
        if (!session.formatWarning.isNullOrBlank()) {
            FidelityNoticeBanner(session.formatWarning)
        }
        Surface(color = extra.elevatedSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${session.charsetName} · ${lines.size} lines",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.secondaryText
                )
                if (searchQuery.isNotBlank()) {
                    Text(
                        text = "${displayedLines.size} matching",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        HorizontalDivider(color = extra.divider)

        if (showSearch) {
            FindInDocumentBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search text..."
            )
        }

        if (displayedLines.isEmpty()) {
            Text(
                text = "No matching lines.",
                style = MaterialTheme.typography.bodyMedium,
                color = extra.secondaryText,
                modifier = Modifier.padding(20.dp)
            )
            return@Column
        }

        SelectionContainer(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                    .padding(vertical = 8.dp)
            ) {
                itemsIndexed(displayedLines, key = { idx, pair -> "${pair.first}:$idx" }) { _, (lineNum, lineText) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 1.5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (showLineNumbers) {
                            Text(
                                text = lineNum.toString(),
                                fontSize = (textSizeSp - 2f).coerceAtLeast(10f).sp,
                                lineHeight = (textSizeSp * 1.45f).sp,
                                fontFamily = FontFamily.Monospace,
                                color = extra.secondaryText.copy(alpha = 0.72f),
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(gutterWidth)
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            text = rememberHighlightedLine(lineText, searchQuery),
                            fontSize = textSizeSp.sp,
                            lineHeight = (textSizeSp * 1.45f).sp,
                            softWrap = wordWrap,
                            fontFamily = fontFamily,
                            modifier = if (wordWrap) Modifier.weight(1f) else Modifier
                        )
                    }
                }
            }
        }
    }
}

private fun rememberHighlightedLine(line: String, query: String) = buildAnnotatedString {
    if (query.isBlank()) {
        append(line)
        return@buildAnnotatedString
    }
    val lowerLine = line.lowercase()
    val lowerQuery = query.lowercase()
    var start = 0
    while (start < line.length) {
        val hit = lowerLine.indexOf(lowerQuery, start)
        if (hit < 0) {
            append(line.substring(start))
            break
        }
        if (hit > start) append(line.substring(start, hit))
        withStyle(SpanStyle(background = Color(0x66FACC15))) {
            append(line.substring(hit, hit + query.length))
        }
        start = hit + query.length
    }
}

package com.oneview.app.features.viewer.viewers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.engines.office.OfficeDocumentSession
import com.oneview.app.engines.office.ParsedOfficeDocument

/**
 * Dedicated PowerPoint/PPTX/ODP presentation viewer with swipeable HorizontalPager,
 * slide background/aspect-ratio cards rendered safely offline, thumbnail grid dialog,
 * and speaker notes dialog.
 */
@Composable
fun PresentationViewer(
    session: OfficeDocumentSession,
    deck: ParsedOfficeDocument.Deck,
    currentSlideIndex: Int,
    onSlideChange: (Int) -> Unit,
    textSizeSp: Float,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val slideCount = deck.slides.size.coerceAtLeast(1)
    val safeIndex = currentSlideIndex.coerceIn(0, slideCount - 1)
    val pagerState = rememberPagerState(initialPage = safeIndex, pageCount = { slideCount })

    LaunchedEffect(safeIndex) {
        if (pagerState.currentPage != safeIndex) {
            pagerState.animateScrollToPage(safeIndex)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != currentSlideIndex) {
            onSlideChange(pagerState.currentPage)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (deck.fidelityNote.isNotBlank()) {
            FidelityNoticeBanner(deck.fidelityNote)
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) { pageIdx ->
            val html = remember(session, pageIdx, isDarkTheme, textSizeSp) {
                session.renderSlideHtml(
                    slideIndex = pageIdx,
                    isDarkTheme = isDarkTheme,
                    fontSizePx = textSizeSp.toInt()
                )
            }
            SandboxedOfflineWebView(html = html)
        }
    }
}

@Composable
fun SlideThumbnailDialog(
    deck: ParsedOfficeDocument.Deck,
    currentSlideIndex: Int,
    onSelectSlide: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val extra = LocalOneViewColors.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("Slides (${deck.slides.size})") },
        text = {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
            ) {
                itemsIndexed(deck.slides) { idx, slide ->
                    val selected = idx == currentSlideIndex
                    val bgColor = slide.bgColorHex?.let { hex ->
                        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
                    } ?: if (isDark) Color(0xFF131A2C) else Color.White

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else extra.divider
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clickable {
                                onSelectSlide(idx)
                                onDismiss()
                            }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = slide.title.ifBlank { "Slide ${idx + 1}" },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = if (bgColor.luminance() < 0.5f) Color(0xFFF1F5F9) else Color(0xFF111827)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else extra.secondaryText
                                )
                                if (!slide.speakerNotes.isNullOrBlank()) {
                                    Text(
                                        text = "Notes",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun SpeakerNotesDialog(
    slideNumberOneBased: Int,
    notes: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Speaker Notes — Slide $slideNumberOneBased") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(notes, style = MaterialTheme.typography.bodyMedium)
            }
        }
    )
}

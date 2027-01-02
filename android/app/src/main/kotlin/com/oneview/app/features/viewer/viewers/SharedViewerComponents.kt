package com.oneview.app.features.viewer.viewers

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.io.SafeZipReader
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.engines.structured.ReaderTheme
import java.io.ByteArrayInputStream

/**
 * Decodes an image byte array with power-of-2 downsampling so large photos
 * inside CBZ/ZIP archives never exhaust Android heap memory.
 */
internal fun decodeSampledBitmap(bytes: ByteArray, maxDimPx: Int = 1600): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        var halfW = bounds.outWidth / 2
        var halfH = bounds.outHeight / 2
        while (halfW / sampleSize >= maxDimPx || halfH / sampleSize >= maxDimPx) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()
}

/**
 * Fully sandboxed offline WebView used strictly for local sanitized HTML, SVG,
 * Markdown, RTF, EPUB chapters, DOCX/ODT bodies, and PPTX/ODP slides.
 *
 * Security & memory invariants enforced:
 * - JavaScript disabled (blocks active scripts)
 * - Network loads & network images blocked
 * - File/content URI access disabled
 * - All requests outside in-memory data: URIs rejected with HTTP 403
 * - Native WebView instance destroyed on disposal to prevent memory leaks
 * - Supports 100% offline find-in-page search via WebView.findAllAsync
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SandboxedOfflineWebView(
    html: String,
    modifier: Modifier = Modifier,
    findQuery: String = "",
    findNextNonce: Int = 0,
    pageBackground: Int = android.graphics.Color.TRANSPARENT,
    textZoomPercent: Int = 100
) {
    val context = LocalContext.current
    val lastLoadedHtml = remember { arrayOf<String?>(null) }

    val webView = remember(context) {
        WebView(context).apply {
            // With the default WRAP_CONTENT a WebView treats the page height as 0, so vh-sized content vanishes.
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = false
            settings.blockNetworkLoads = true
            settings.blockNetworkImage = true
            settings.domStorageEnabled = false
            @Suppress("DEPRECATION")
            settings.databaseEnabled = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            setBackgroundColor(pageBackground)

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean = true

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val scheme = request?.url?.scheme?.lowercase()
                    return if (scheme == "data") {
                        null
                    } else {
                        WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            403,
                            "Blocked",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.stopLoading()
                webView.clearMatches()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }

    LaunchedEffect(webView, findQuery) {
        if (findQuery.isBlank()) {
            webView.clearMatches()
        } else {
            webView.findAllAsync(findQuery)
        }
    }

    LaunchedEffect(webView, findNextNonce) {
        if (findNextNonce > 0 && findQuery.isNotBlank()) {
            webView.findNext(true)
        }
    }

    AndroidView(
        // Without clipping the WebView paints its page over the controls above it.
        modifier = modifier.fillMaxSize().clipToBounds(),
        factory = { webView },
        update = { view ->
            if (view.settings.textZoom != textZoomPercent) view.settings.textZoom = textZoomPercent
            if (lastLoadedHtml[0] != html) {
                lastLoadedHtml[0] = html
                view.loadDataWithBaseURL(
                    // Without an address Android shows nothing for pages above 2 MB. This one can never exist.
                    "https://oneview.invalid/",
                    html,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        }
    )
}

@Composable
fun FidelityNoticeBanner(
    text: String,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    Surface(
        color = extra.elevatedSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = extra.secondaryText,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun FindInDocumentBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Find in document...",
    onFindNext: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            leadingIcon = {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = extra.secondaryText)
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            } else null,
            placeholder = { Text(placeholder) },
            modifier = Modifier.weight(1f)
        )
        if (onFindNext != null) {
            IconButton(enabled = query.isNotBlank(), onClick = onFindNext) {
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
            }
        }
    }
}

@Composable
fun ReaderThemeSelectorRow(
    selectedTheme: ReaderTheme,
    onSelectTheme: (ReaderTheme) -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = LocalOneViewColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Theme",
            style = MaterialTheme.typography.labelSmall,
            color = extra.secondaryText
        )
        ReaderTheme.entries.forEach { theme ->
            val selected = theme == selectedTheme
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else extra.elevatedSurface,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else extra.divider
                ),
                modifier = Modifier.clickable { onSelectTheme(theme) }
            ) {
                Text(
                    text = theme.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
fun PageJumpDialog(
    label: String,
    currentPageOneBased: Int,
    totalPages: Int,
    onJumpToZeroBased: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember(currentPageOneBased) { mutableStateOf(currentPageOneBased.toString()) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..totalPages

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (parsed != null) {
                        onJumpToZeroBased(parsed - 1)
                        onDismiss()
                    }
                }
            ) { Text("Go") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        title = { Text("Jump to $label") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) input = it },
                singleLine = true,
                label = { Text("1 to $totalPages") },
                isError = input.isNotEmpty() && !valid,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (parsed != null && parsed in 1..totalPages) {
                            onJumpToZeroBased(parsed - 1)
                            onDismiss()
                        }
                    }
                )
            )
        }
    )
}

@Composable
fun DocumentDetailsDialog(
    fallbackTitle: String,
    metadata: DocumentMetadata?,
    onDismiss: () -> Unit
) {
    val extra = LocalOneViewColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("File details") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Name: ${metadata?.displayName ?: fallbackTitle}", style = MaterialTheme.typography.bodySmall)
                metadata?.sizeBytes?.let { sz ->
                    Text(
                        "Size: ${SafeZipReader.formatBytes(sz)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                metadata?.declaredMimeType?.let { decl ->
                    Text("Declared MIME: $decl", style = MaterialTheme.typography.bodySmall)
                }
                Text("Detected MIME: ${metadata?.detectedMimeType ?: "Unknown"}", style = MaterialTheme.typography.bodySmall)
                Text("Signature: ${metadata?.signatureLabel ?: "Unknown"}", style = MaterialTheme.typography.bodySmall)
                Text("Capability: ${metadata?.capabilityLevel?.label ?: "Level 0"}", style = MaterialTheme.typography.bodySmall)
                metadata?.format?.knownLimitations?.takeIf { it.isNotBlank() }?.let { note ->
                    Spacer(Modifier.height(4.dp))
                    Text("Notes: $note", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                }
            }
        }
    )
}

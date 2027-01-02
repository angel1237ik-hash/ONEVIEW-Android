package com.oneview.app.features.settings

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** The notices that VLC's and the other libraries' licences ask an app to show. */
@Composable
fun LicencesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val parts = remember { context.assets.open("third_party_notices.txt").use { it.readBytes() }.toString(Charsets.UTF_8).split("\n\n").filter { it.isNotBlank() && !it.startsWith("# ") } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open-source licences") },
        text = {
            SelectionContainer {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(parts) { part ->
                        if (part.startsWith("## ")) Text(part.drop(3), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp).semantics { heading() })
                        else Text(part, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = {
                try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(VLC_SOURCE))) }
                catch (e: ActivityNotFoundException) { android.widget.Toast.makeText(context, VLC_SOURCE, android.widget.Toast.LENGTH_LONG).show() }
            }) { Text("VLC source code") }
        }
    )
}

private const val VLC_SOURCE = "https://code.videolan.org/videolan/libvlcjni"

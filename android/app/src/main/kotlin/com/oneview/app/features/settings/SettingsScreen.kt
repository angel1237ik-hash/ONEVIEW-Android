package com.oneview.app.features.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.oneview.app.BuildConfig
import com.oneview.app.core.database.UserPreferences
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.model.AccentChoice
import com.oneview.app.core.model.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onThemeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentChoice) -> Unit,
    onRememberPositionChange: (Boolean) -> Unit,
    onClearRecent: () -> Unit,
    onClearTempFiles: () -> Unit
) {
    val extra = LocalOneViewColors.current
    val context = LocalContext.current
    var confirmClearRecent by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(text = "Settings", style = MaterialTheme.typography.headlineSmall)
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.themeMode == mode,
                                onClick = { onThemeChange(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AccentChoice.entries.forEach { accent ->
                            FilterChip(
                                selected = preferences.accentChoice == accent,
                                onClick = { onAccentChange(accent) },
                                label = { Text(accent.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // The whole row is the switch, so it is easy to hit and screen readers name it.
                            .toggleable(
                                value = preferences.rememberReadingPosition,
                                role = Role.Switch,
                                onValueChange = onRememberPositionChange
                            )
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Remember reading position", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Restore last page, chapter, slide, or sheet when reopening documents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.secondaryText
                            )
                        }
                        Switch(
                            checked = preferences.rememberReadingPosition,
                            onCheckedChange = null
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { confirmClearRecent = true }
                            .padding(16.dp)
                    ) {
                        Text("Clear recent files", style = MaterialTheme.typography.bodyLarge)
                        Text("Does not delete files on your device.", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onClearTempFiles()
                                android.widget.Toast.makeText(
                                    context,
                                    "Temporary files cleared",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                            .padding(16.dp)
                    ) {
                        Text("Clear temporary files", style = MaterialTheme.typography.bodyLarge)
                        Text("Removes cached URI copies used for rendering.", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().clickable { showLicences = true }.padding(16.dp)) {
                    Text("Open-source licences", style = MaterialTheme.typography.bodyLarge)
                    Text("VLC and the other free software inside ONEVIEW.", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Privacy", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "ONEVIEW processes every document locally on your device and does not request internet permission.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extra.secondaryText
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.secondaryText
                    )
                }
            }
        }
    }

    if (showLicences) LicencesDialog(onDismiss = { showLicences = false })

    if (confirmClearRecent) {
        AlertDialog(
            onDismissRequest = { confirmClearRecent = false },
            confirmButton = {
                TextButton(onClick = {
                    onClearRecent()
                    confirmClearRecent = false
                    android.widget.Toast.makeText(
                        context,
                        "Recent files cleared",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearRecent = false }) { Text("Cancel") }
            },
            title = { Text("Clear recent files?") },
            text = {
                Text("This removes all entries from your recent and saved lists in ONEVIEW. Original files on your device are not deleted.")
            }
        )
    }
}

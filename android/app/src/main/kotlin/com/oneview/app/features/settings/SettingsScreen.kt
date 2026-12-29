package com.oneview.app.features.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oneview.app.BuildConfig
import com.oneview.app.core.database.UserPreferences
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.model.AccentChoice
import com.oneview.app.core.model.ThemeMode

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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.themeMode == mode,
                                onClick = { onThemeChange(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Remember reading position", style = MaterialTheme.typography.bodyLarge)
                            Text("Restore last page when reopening PDFs.", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                        }
                        Switch(
                            checked = preferences.rememberReadingPosition,
                            onCheckedChange = onRememberPositionChange
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClearRecent)
                            .padding(16.dp)
                    ) {
                        Text("Clear recent files", style = MaterialTheme.typography.bodyLarge)
                        Text("Does not delete files on your device.", style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClearTempFiles)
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
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Privacy", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "ONEVIEW processes documents locally on your device. No internet permission is requested in Milestone 1.",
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
}

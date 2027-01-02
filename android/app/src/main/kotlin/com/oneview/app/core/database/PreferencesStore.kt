package com.oneview.app.core.database

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.oneview.app.core.model.AccentChoice
import com.oneview.app.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "oneview_preferences")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentChoice: AccentChoice = AccentChoice.BLUE,
    val rememberReadingPosition: Boolean = true
)

class PreferencesStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_CHOICE = stringPreferencesKey("accent_choice")
        val REMEMBER_POSITION = booleanPreferencesKey("remember_reading_position")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK
        val accent = prefs[Keys.ACCENT_CHOICE]?.let { runCatching { AccentChoice.valueOf(it) }.getOrNull() }
            ?: AccentChoice.BLUE
        UserPreferences(
            themeMode = theme,
            accentChoice = accent,
            rememberReadingPosition = prefs[Keys.REMEMBER_POSITION] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentChoice(accent: AccentChoice) {
        context.dataStore.edit { it[Keys.ACCENT_CHOICE] = accent.name }
    }

    suspend fun setRememberReadingPosition(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_POSITION] = enabled }
    }
}

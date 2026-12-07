package com.ultimatedevstudio.app.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.ideDataStore by preferencesDataStore(name = "ide_preferences")

data class IdeSettings(
    val darkTheme: Boolean = true,
    val editorFontSizeSp: Float = 14f,
    val wordWrap: Boolean = false,
    val autosaveEnabled: Boolean = true,
    val lowResourceMode: Boolean = false
)

@Singleton
class IdePreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val FONT_SIZE_SP = floatPreferencesKey("editor_font_size_sp")
        val WORD_WRAP = booleanPreferencesKey("word_wrap")
        val AUTOSAVE = booleanPreferencesKey("autosave_enabled")
        val LOW_RESOURCE = booleanPreferencesKey("low_resource_mode")
    }

    val settings: Flow<IdeSettings> = context.ideDataStore.data.map { prefs ->
        IdeSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            editorFontSizeSp = prefs[Keys.FONT_SIZE_SP] ?: 14f,
            wordWrap = prefs[Keys.WORD_WRAP] ?: false,
            autosaveEnabled = prefs[Keys.AUTOSAVE] ?: true,
            lowResourceMode = prefs[Keys.LOW_RESOURCE] ?: false
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.ideDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setEditorFontSize(sizeSp: Float) {
        context.ideDataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(10f, 24f) }
    }

    suspend fun setWordWrap(enabled: Boolean) {
        context.ideDataStore.edit { it[Keys.WORD_WRAP] = enabled }
    }

    suspend fun setAutosave(enabled: Boolean) {
        context.ideDataStore.edit { it[Keys.AUTOSAVE] = enabled }
    }
}

package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.AppLanguage
import com.example.core.ArabicNormalizer
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "kb_search_prefs")

data class UserSettings(
    val activeKbScope: String = SCOPE_ALL,
    val language: AppLanguage = AppLanguage.AR,
    val themeMode: AppThemeMode = AppThemeMode.OLED_DARK,
    val fontSizeLevel: Int = 1, // 0=Normal, 1=Large(default), 2=XLarge, 3=Huge
    val defaultPageSize: Int = 20,
    val defaultOperator: ArabicNormalizer.SearchOperator = ArabicNormalizer.SearchOperator.AND,
    val semanticFlagEnabled: Boolean = false,
    val rrfFtsWeight: Float = 0.6f,
    val sampleSeeded: Boolean = false
) {
    companion object {
        const val SCOPE_ALL = "ALL"
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val ACTIVE_KB_SCOPE = stringPreferencesKey("active_kb_scope")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE_LEVEL = intPreferencesKey("font_size_level")
        val DEFAULT_PAGE_SIZE = intPreferencesKey("default_page_size")
        val DEFAULT_OPERATOR = stringPreferencesKey("default_operator")
        val SEMANTIC_FLAG = booleanPreferencesKey("semantic_flag_enabled")
        val RRF_FTS_WEIGHT = floatPreferencesKey("rrf_fts_weight")
        val SAMPLE_SEEDED = booleanPreferencesKey("sample_seeded")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            activeKbScope = prefs[Keys.ACTIVE_KB_SCOPE] ?: UserSettings.SCOPE_ALL,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE] ?: "ar"),
            themeMode = AppThemeMode.fromCode(prefs[Keys.THEME_MODE] ?: AppThemeMode.OLED_DARK.code),
            fontSizeLevel = prefs[Keys.FONT_SIZE_LEVEL] ?: 1,
            defaultPageSize = prefs[Keys.DEFAULT_PAGE_SIZE] ?: 20,
            defaultOperator = if (prefs[Keys.DEFAULT_OPERATOR] == "OR") {
                ArabicNormalizer.SearchOperator.OR
            } else {
                ArabicNormalizer.SearchOperator.AND
            },
            semanticFlagEnabled = prefs[Keys.SEMANTIC_FLAG] ?: false,
            rrfFtsWeight = prefs[Keys.RRF_FTS_WEIGHT] ?: 0.6f,
            sampleSeeded = prefs[Keys.SAMPLE_SEEDED] ?: false
        )
    }

    suspend fun getCurrent(): UserSettings = settingsFlow.first()

    suspend fun setActiveKbScope(scope: String) {
        context.dataStore.edit { it[Keys.ACTIVE_KB_SCOPE] = scope }
    }

    suspend fun setLanguage(lang: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.code }
    }

    suspend fun setFontSizeLevel(level: Int) {
        context.dataStore.edit { it[Keys.FONT_SIZE_LEVEL] = level.coerceIn(0, 3) }
    }

    suspend fun setDefaultPageSize(size: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size }
    }

    suspend fun setDefaultOperator(op: ArabicNormalizer.SearchOperator) {
        context.dataStore.edit { it[Keys.DEFAULT_OPERATOR] = op.name }
    }

    suspend fun setSemanticFlagEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SEMANTIC_FLAG] = enabled }
    }

    suspend fun setRrfFtsWeight(weight: Float) {
        context.dataStore.edit { it[Keys.RRF_FTS_WEIGHT] = weight.coerceIn(0.1f, 0.9f) }
    }

    suspend fun markSampleSeeded() {
        context.dataStore.edit { it[Keys.SAMPLE_SEEDED] = true }
    }
}

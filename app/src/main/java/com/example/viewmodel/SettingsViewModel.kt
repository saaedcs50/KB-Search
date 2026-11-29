package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.ArabicNormalizer
import com.example.data.prefs.UserSettings
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<UserSettings> = container.settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    fun setLanguage(lang: AppLanguage) = viewModelScope.launch {
        container.settingsStore.setLanguage(lang)
    }

    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch {
        container.settingsStore.setThemeMode(mode)
    }

    fun setFontSizeLevel(level: Int) = viewModelScope.launch {
        container.settingsStore.setFontSizeLevel(level)
    }

    fun setDefaultPageSize(size: Int) = viewModelScope.launch {
        container.settingsStore.setDefaultPageSize(size)
    }

    fun setDefaultOperator(op: ArabicNormalizer.SearchOperator) = viewModelScope.launch {
        container.settingsStore.setDefaultOperator(op)
    }

    fun setSemanticFlagEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsStore.setSemanticFlagEnabled(enabled)
    }

    fun setRrfFtsWeight(weight: Float) = viewModelScope.launch {
        container.settingsStore.setRrfFtsWeight(weight)
    }
}

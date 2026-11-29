package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.core.ArabicNormalizer
import com.example.core.LocalAppStrings
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalTranscriptMetrics
import com.example.viewmodel.SettingsViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsVm: SettingsViewModel,
    onOpenDrawer: () -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val metrics = LocalTranscriptMetrics.current
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = strings.settingsTitle)
                }
            },
            title = { Text(strings.settingsTitle, style = MaterialTheme.typography.titleLarge) }
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Language
            item(key = "lang") {
                SettingSectionCard(title = strings.languageLabel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.language == AppLanguage.AR,
                            onClick = { settingsVm.setLanguage(AppLanguage.AR) },
                            label = { Text(strings.languageArabic) },
                            modifier = Modifier.testTag("lang_ar_chip")
                        )
                        FilterChip(
                            selected = settings.language == AppLanguage.EN,
                            onClick = { settingsVm.setLanguage(AppLanguage.EN) },
                            label = { Text(strings.languageEnglish) },
                            modifier = Modifier.testTag("lang_en_chip")
                        )
                    }
                }
            }

            // Theme
            item(key = "theme") {
                SettingSectionCard(title = strings.themeLabel) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.themeMode == AppThemeMode.OLED_DARK,
                                onClick = { settingsVm.setThemeMode(AppThemeMode.OLED_DARK) },
                                label = { Text(strings.themeOledDark) },
                                modifier = Modifier.testTag("theme_oled_chip")
                            )
                            FilterChip(
                                selected = settings.themeMode == AppThemeMode.LIGHT,
                                onClick = { settingsVm.setThemeMode(AppThemeMode.LIGHT) },
                                label = { Text(strings.themeLight) },
                                modifier = Modifier.testTag("theme_light_chip")
                            )
                        }
                        FilterChip(
                            selected = settings.themeMode == AppThemeMode.SYSTEM,
                            onClick = { settingsVm.setThemeMode(AppThemeMode.SYSTEM) },
                            label = { Text(strings.themeSystem) }
                        )
                    }
                }
            }

            // Transcript Font Size with live preview
            item(key = "font_size") {
                SettingSectionCard(title = strings.fontSizeLabel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val labels = listOf(strings.fontNormal, strings.fontLarge, strings.fontXLarge, strings.fontHuge)
                        labels.forEachIndexed { level, label ->
                            FilterChip(
                                selected = settings.fontSizeLevel == level,
                                onClick = { settingsVm.setFontSizeLevel(level) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.fontSizePreview,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = metrics.bodyFontSize,
                                lineHeight = metrics.bodyLineHeight
                            ),
                            color = cs.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Default Page Size & Operator
            item(key = "search_defaults") {
                SettingSectionCard(title = strings.pageSizeLabel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 20, 50).forEach { size ->
                            FilterChip(
                                selected = settings.defaultPageSize == size,
                                onClick = { settingsVm.setDefaultPageSize(size) },
                                label = { Text("$size") }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(strings.defaultSearchModeLabel, style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.defaultOperator == ArabicNormalizer.SearchOperator.AND,
                            onClick = { settingsVm.setDefaultOperator(ArabicNormalizer.SearchOperator.AND) },
                            label = { Text(strings.operatorAnd) }
                        )
                        FilterChip(
                            selected = settings.defaultOperator == ArabicNormalizer.SearchOperator.OR,
                            onClick = { settingsVm.setDefaultOperator(ArabicNormalizer.SearchOperator.OR) },
                            label = { Text(strings.operatorOr) }
                        )
                    }
                }
            }

            // Experimental Feature Flags (Dense .npy + Hybrid RRF K=60)
            item(key = "experimental") {
                SettingSectionCard(title = strings.experimentalSection) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.semanticFlagLabel, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                            Text(strings.semanticFlagDesc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.semanticFlagEnabled,
                            onCheckedChange = { settingsVm.setSemanticFlagEnabled(it) },
                            modifier = Modifier.testTag("semantic_flag_switch")
                        )
                    }

                    if (settings.semanticFlagEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val ftsPct = (settings.rrfFtsWeight * 100).toInt()
                        val densePct = 100 - ftsPct
                        Text(
                            text = "${strings.rrfFtsWeightLabel}: FTS $ftsPct% / Dense $densePct%",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.primary
                        )
                        Slider(
                            value = settings.rrfFtsWeight,
                            onValueChange = { settingsVm.setRrfFtsWeight(it) },
                            valueRange = 0.1f..0.9f
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.semanticHonestNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.primary)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

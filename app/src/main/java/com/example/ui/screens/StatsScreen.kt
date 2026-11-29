package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.CsvJsonlUtils
import com.example.core.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    libraryVm: LibraryViewModel,
    onOpenDrawer: () -> Unit,
    onRerunQuery: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme

    val kbs by libraryVm.knowledgeBases.collectAsStateWithLifecycle()
    val saved by libraryVm.savedSegments.collectAsStateWithLifecycle()
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val scriptItems by libraryVm.scriptItems.collectAsStateWithLifecycle()
    val history by libraryVm.searchHistory.collectAsStateWithLifecycle()

    val totalVideos = kbs.sumOf { it.videosCount }
    val totalSegments = kbs.sumOf { it.segmentsCount }
    val totalChunks = kbs.sumOf { it.chunksCount }
    val totalBytes = kbs.sumOf { it.sizeBytes }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = strings.statsTitle)
                }
            },
            title = { Text(strings.statsTitle, style = MaterialTheme.typography.titleLarge) }
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "summary_grid") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surface,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.totalStats, style = MaterialTheme.typography.titleMedium, color = cs.primary)
                            Text(
                                text = CsvJsonlUtils.formatFileSize(totalBytes),
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatTile(totalVideos.toString(), strings.videosUnit, Modifier.weight(1f))
                            StatTile(totalSegments.toString(), strings.segmentsUnit, Modifier.weight(1f))
                            StatTile(totalChunks.toString(), strings.chunksUnit, Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatTile(saved.size.toString(), strings.tabFavorites, Modifier.weight(1f))
                            StatTile(collections.size.toString(), strings.tabCollections, Modifier.weight(1f))
                            StatTile(scriptItems.size.toString(), strings.navScriptBuilder, Modifier.weight(1f))
                        }
                    }
                }
            }

            item(key = "history_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.searchHistoryTitle, style = MaterialTheme.typography.titleMedium)
                    if (history.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { libraryVm.clearSearchHistory() },
                            modifier = Modifier.testTag("clear_history_button")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.clearHistory)
                        }
                    }
                }
            }

            if (history.isEmpty()) {
                item(key = "history_empty") {
                    Text(
                        text = strings.noSearchHistory,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            } else {
                items(history, key = { it.id }) { entry ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surface,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRerunQuery(entry.rawQuery) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.rawQuery, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                Text(
                                    text = "${entry.scopeLabel} • ${entry.operatorMode} • ${entry.resultCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Text(strings.tapToRerun, style = MaterialTheme.typography.labelSmall, color = cs.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceVariant,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
                color = cs.primary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}

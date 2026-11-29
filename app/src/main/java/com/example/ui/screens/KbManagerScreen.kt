package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.CsvJsonlUtils
import com.example.core.LocalAppStrings
import com.example.data.db.KnowledgeBaseEntity
import com.example.data.kb.FtsSupportStatus
import com.example.data.prefs.UserSettings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusApprove
import com.example.ui.theme.StatusWarn
import com.example.viewmodel.LibraryViewModel
import com.example.viewmodel.SettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KbManagerScreen(
    libraryVm: LibraryViewModel,
    settingsVm: SettingsViewModel,
    onOpenDrawer: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme

    val kbs by libraryVm.knowledgeBases.collectAsStateWithLifecycle()
    val importProgress by libraryVm.importProgress.collectAsStateWithLifecycle()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    var confirmForgetKb by remember { mutableStateOf<KnowledgeBaseEntity?>(null) }
    var pendingAttachTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // kbId to isMeta

    val kbPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            libraryVm.importKnowledgeBase(uri) { result ->
                result.onSuccess { kb ->
                    onShowMessage("${kb.name} (${kb.segmentsCount} ${strings.segmentsUnit})")
                }.onFailure { err ->
                    onShowMessage(err.message ?: "Import error")
                }
            }
        }
    }

    val auxFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pendingAttachTarget
        pendingAttachTarget = null
        if (uri != null && target != null) {
            libraryVm.attachEmbeddingsFile(target.first, uri, target.second) { ok ->
                if (ok) onShowMessage(strings.embeddingsReady)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = strings.kbManagerTitle)
                }
            },
            title = { Text(strings.kbManagerTitle, style = MaterialTheme.typography.titleLarge) }
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Import Card
            item(key = "import_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surface,
                    border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { kbPicker.launch(arrayOf("*/*")) },
                            enabled = !importProgress.isImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_kb_saf_button")
                        ) {
                            Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.importSqliteOrZip)
                        }

                        Text(
                            text = strings.importHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )

                        if (importProgress.isImporting) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${importProgress.stageLabel} ${importProgress.detail}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.primary
                                )
                                LinearProgressIndicator(
                                    progress = { importProgress.fraction.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = cs.primary
                                )
                            }
                        }

                        importProgress.error?.let { errMsg ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cs.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = errMsg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { libraryVm.dismissImportError() }) {
                                        Text(strings.cancel)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Search All Series shortcut when > 1 KB
            if (kbs.size > 1) {
                item(key = "all_series_row") {
                    val isAll = settings.activeKbScope == UserSettings.SCOPE_ALL
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isAll) cs.primaryContainer else cs.surface,
                        border = BorderStroke(1.dp, if (isAll) cs.primary else cs.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                libraryVm.selectKbScope(UserSettings.SCOPE_ALL)
                                onNavigateToSearch()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${strings.allSeries} (${kbs.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isAll) cs.onPrimaryContainer else cs.onSurface
                            )
                            if (isAll) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.primary)
                            }
                        }
                    }
                }
            }

            // Saved KB cards
            items(kbs, key = { it.id }) { kb ->
                val isActive = settings.activeKbScope == kb.id
                val isSupported = kb.ftsStatus == FtsSupportStatus.SUPPORTED.name
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surface,
                    border = BorderStroke(1.dp, if (isActive) cs.primary else cs.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kb_card_${kb.id}")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Storage, contentDescription = null, tint = cs.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(kb.name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                                Text(
                                    text = "${CsvJsonlUtils.formatFileSize(kb.sizeBytes)} • FTS5: ${kb.ftsTableName ?: "—"}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            if (isActive) {
                                Surface(shape = RoundedCornerShape(8.dp), color = cs.primaryContainer) {
                                    Text(
                                        text = strings.activeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${kb.videosCount} ${strings.videosUnit}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text("${kb.segmentsCount} ${strings.segmentsUnit}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text("${kb.chunksCount} ${strings.chunksUnit}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                        }

                        if (!isSupported) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarn, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.unsupportedFtsTitle, style = MaterialTheme.typography.labelMedium, color = StatusWarn)
                            }
                        }

                        if (settings.semanticFlagEnabled) {
                            HorizontalDivider(color = cs.outlineVariant)
                            val embReady = !kb.embeddingsPath.isNullOrBlank() && !kb.embeddingsMetaPath.isNullOrBlank()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.Hub,
                                    contentDescription = null,
                                    tint = if (embReady) StatusApprove else cs.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (embReady) strings.embeddingsReady else strings.attachNpyTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (embReady) StatusApprove else cs.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        pendingAttachTarget = kb.id to false
                                        auxFilePicker.launch(arrayOf("*/*"))
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(strings.attachNpyEmbeddings, style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingAttachTarget = kb.id to true
                                        auxFilePicker.launch(arrayOf("*/*"))
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(strings.attachNpyMeta, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    libraryVm.selectKbScope(kb.id)
                                    onNavigateToSearch()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.switchToKb)
                            }
                            OutlinedButton(
                                onClick = { confirmForgetKb = kb },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
                                modifier = Modifier.testTag("forget_kb_${kb.id}")
                            ) {
                                Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.forgetDb)
                            }
                        }
                    }
                }
            }

            // Restore bundled sample DB button if user forgot it
            if (kbs.none { it.isSample }) {
                item(key = "restore_sample") {
                    OutlinedButton(
                        onClick = {
                            libraryVm.restoreSampleDb { name ->
                                onShowMessage(name)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("restore_sample_db_button")
                    ) {
                        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.restoreSampleDb)
                    }
                }
            }
        }
    }

    confirmForgetKb?.let { kb ->
        AlertDialog(
            onDismissRequest = { confirmForgetKb = null },
            title = { Text(strings.forgetDbConfirmTitle) },
            text = { Text("${kb.name}\n\n${strings.forgetDbConfirmBody}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        libraryVm.forgetKnowledgeBase(kb)
                        confirmForgetKb = null
                    },
                    modifier = Modifier.testTag("confirm_forget_kb_button")
                ) {
                    Text(strings.forgetDb, color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForgetKb = null }) { Text(strings.cancel) }
            }
        )
    }
}

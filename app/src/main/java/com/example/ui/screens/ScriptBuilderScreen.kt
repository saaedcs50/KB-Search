package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.LocalAppStrings
import com.example.data.db.ScriptItemEntity
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/**
 * Pure assembly & citation export Script-Writing Helper — ZERO AI generation inside the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptBuilderScreen(
    libraryVm: LibraryViewModel,
    onOpenDrawer: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val items by libraryVm.scriptItems.collectAsStateWithLifecycle()
    var showAddSection by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ScriptItemEntity?>(null) }
    var pendingExport by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val data = pendingExport
        pendingExport = null
        if (uri != null && data != null) {
            if (AndroidIntentHelpers.writeUtf8ToUri(context, uri, data)) {
                onShowMessage(strings.exportedMsg)
            }
        }
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Outlined.Menu, contentDescription = strings.scriptBuilderTitle)
                    }
                },
                title = { Text(strings.scriptBuilderTitle, style = MaterialTheme.typography.titleLarge) }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddSection = true },
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
                modifier = Modifier.testTag("add_script_section_fab")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = strings.addSectionHeading)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Text(
                text = strings.scriptBuilderSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = items.isNotEmpty(),
                    onClick = {
                        scope.launch {
                            pendingExport = libraryVm.buildScriptExport("md")
                            exportLauncher.launch("script_outline.md")
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("export_script_md_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.exportOutlineMd, maxLines = 1)
                }
                OutlinedButton(
                    enabled = items.isNotEmpty(),
                    onClick = {
                        scope.launch {
                            pendingExport = libraryVm.buildScriptExport("json")
                            exportLauncher.launch("script_outline.json")
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("export_script_json_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.exportOutlineJson, maxLines = 1)
                }
            }

            if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text(strings.noScriptItems, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (item.itemType == "SECTION") cs.primaryContainer.copy(alpha = 0.45f) else cs.surface,
                            border = BorderStroke(1.dp, if (item.itemType == "SECTION") cs.primary else cs.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingItem = item }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (item.itemType == "SECTION") {
                                            Text(item.sectionTitle, style = MaterialTheme.typography.titleMedium, color = cs.primary)
                                        } else {
                                            if (item.sectionTitle.isNotBlank()) {
                                                Text(item.sectionTitle, style = MaterialTheme.typography.titleSmall, color = cs.primary)
                                            }
                                            Text(
                                                text = "${item.videoTitle} • ${item.startTimestampDisplay}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFamily,
                                                color = cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { libraryVm.moveScriptItem(index, -1) },
                                        enabled = index > 0
                                    ) {
                                        Icon(Icons.Outlined.ArrowUpward, contentDescription = strings.moveUp, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { libraryVm.moveScriptItem(index, 1) },
                                        enabled = index < items.lastIndex
                                    ) {
                                        Icon(Icons.Outlined.ArrowDownward, contentDescription = strings.moveDown, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { libraryVm.deleteScriptItem(item.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = strings.delete, tint = cs.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (item.bridgeNote.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(item.bridgeNote, style = MaterialTheme.typography.bodySmall, color = cs.secondary)
                                }
                                if (item.itemType == "SEGMENT" && item.textOriginal.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(item.textOriginal, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                                    if (item.youtubeUrl.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        TextButton(
                                            onClick = { AndroidIntentHelpers.openExternalUrl(context, item.youtubeUrl) },
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("${strings.openYoutube} (${item.segmentId})", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSection) {
        var title by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSection = false },
            title = { Text(strings.addSectionHeading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = { Text(strings.sectionTitleHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        placeholder = { Text(strings.bridgeNoteHint) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    libraryVm.addScriptSection(title, note)
                    showAddSection = false
                }) { Text(strings.create) }
            },
            dismissButton = {
                TextButton(onClick = { showAddSection = false }) { Text(strings.cancel) }
            }
        )
    }

    editingItem?.let { item ->
        var title by remember(item.id) { mutableStateOf(item.sectionTitle) }
        var note by remember(item.id) { mutableStateOf(item.bridgeNote) }
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text(strings.editNote) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(strings.sectionTitleHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(strings.bridgeNoteHint) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    libraryVm.updateScriptItem(item, title, note)
                    editingItem = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) { Text(strings.cancel) }
            }
        )
    }
}

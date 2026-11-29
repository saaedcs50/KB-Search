package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.LocalAppStrings
import com.example.data.db.CollectionEntity
import com.example.data.db.SavedSegmentEntity
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.NoteEditorDialog
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalTranscriptMetrics
import com.example.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedScreen(
    libraryVm: LibraryViewModel,
    onOpenDrawer: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val savedSegments by libraryVm.savedSegments.collectAsStateWithLifecycle()
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val links by libraryVm.collectionLinks.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedCollection by remember { mutableStateOf<CollectionEntity?>(null) }
    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var editingNoteFor by remember { mutableStateOf<SavedSegmentEntity?>(null) }
    var pendingExportContent by remember { mutableStateOf<String?>(null) }

    val exportDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val payload = pendingExportContent
        pendingExportContent = null
        if (uri != null && payload != null) {
            if (AndroidIntentHelpers.writeUtf8ToUri(context, uri, payload)) {
                onShowMessage(strings.exportedMsg)
            }
        }
    }

    fun triggerExport(format: String, collection: CollectionEntity? = null) {
        scope.launch {
            val title = collection?.name ?: strings.savedTitle
            val content = libraryVm.buildSavedExport(format, collection?.id, title)
            pendingExportContent = content
            val ext = when (format) {
                "md" -> "md"
                "csv" -> "csv"
                else -> "json"
            }
            val safeName = title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(32).ifBlank { "kb_export" }
            exportDocLauncher.launch("${safeName}.$ext")
        }
    }

    fun shareExport(collection: CollectionEntity? = null) {
        scope.launch {
            val title = collection?.name ?: strings.savedTitle
            val content = libraryVm.buildSavedExport("md", collection?.id, title)
            AndroidIntentHelpers.shareText(context, title, content)
        }
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Outlined.Menu, contentDescription = strings.savedTitle)
                    }
                },
                title = { Text(strings.savedTitle, style = MaterialTheme.typography.titleLarge) }
            )
        },
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(
                    onClick = { showNewCollectionDialog = true },
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                    modifier = Modifier.testTag("new_collection_fab")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = strings.newCollection)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = cs.background,
                contentColor = cs.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0; selectedCollection = null },
                    text = { Text("${strings.tabFavorites} (${savedSegments.size})") },
                    modifier = Modifier.testTag("saved_tab_favorites")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("${strings.tabCollections} (${collections.size})") },
                    modifier = Modifier.testTag("saved_tab_collections")
                )
            }

            if (selectedTab == 0) {
                // Export bar
                ExportBar(
                    enabled = savedSegments.isNotEmpty(),
                    onExportMd = { triggerExport("md") },
                    onExportCsv = { triggerExport("csv") },
                    onExportJson = { triggerExport("json") },
                    onShare = { shareExport() }
                )

                if (savedSegments.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Text(strings.noFavoritesYet, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(savedSegments, key = { it.savedKey }) { item ->
                            SavedSegmentItemCard(
                                item = item,
                                onOpenYoutube = {
                                    if (item.youtubeUrl.isBlank()) onShowMessage(strings.noYoutubeLinkMsg)
                                    else if (!AndroidIntentHelpers.openExternalUrl(context, item.youtubeUrl)) onShowMessage(strings.cannotOpenLinkMsg)
                                },
                                onEditNote = { editingNoteFor = item },
                                onDelete = { libraryVm.removeSavedSegment(item.savedKey) }
                            )
                        }
                    }
                }
            } else {
                // Collections tab
                if (selectedCollection != null) {
                    val col = selectedCollection!!
                    val memberKeys = links.filter { it.collectionId == col.id }.map { it.savedKey }.toSet()
                    val members = savedSegments.filter { it.savedKey in memberKeys }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = { selectedCollection = null }) {
                            Text("← ${strings.tabCollections}")
                        }
                        Text(col.name, style = MaterialTheme.typography.titleMedium, color = cs.primary)
                    }

                    ExportBar(
                        enabled = members.isNotEmpty(),
                        onExportMd = { triggerExport("md", col) },
                        onExportCsv = { triggerExport("csv", col) },
                        onExportJson = { triggerExport("json", col) },
                        onShare = { shareExport(col) }
                    )

                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(members, key = { it.savedKey }) { item ->
                            SavedSegmentItemCard(
                                item = item,
                                onOpenYoutube = {
                                    if (item.youtubeUrl.isBlank()) onShowMessage(strings.noYoutubeLinkMsg)
                                    else AndroidIntentHelpers.openExternalUrl(context, item.youtubeUrl)
                                },
                                onEditNote = { editingNoteFor = item },
                                onDelete = { libraryVm.removeKeyFromCollection(col.id, item.savedKey) }
                            )
                        }
                    }
                } else if (collections.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(strings.noCollectionsYet, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(onClick = { showNewCollectionDialog = true }) {
                                Text(strings.newCollection)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(collections, key = { it.id }) { col ->
                            val count = links.count { it.collectionId == col.id }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surface,
                                border = BorderStroke(1.dp, cs.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedCollection = col }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = cs.primary)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(col.name, style = MaterialTheme.typography.titleMedium)
                                        if (col.description.isNotBlank()) {
                                            Text(col.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                        }
                                        Text("$count ${strings.segmentsUnit}", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                                    }
                                    IconButton(onClick = { libraryVm.deleteCollection(col.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = strings.delete, tint = cs.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewCollectionDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewCollectionDialog = false },
            title = { Text(strings.newCollection) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text(strings.collectionNameHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("collection_name_input")
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        placeholder = { Text(strings.collectionDescHint) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        libraryVm.createCollection(name, desc)
                        showNewCollectionDialog = false
                    },
                    modifier = Modifier.testTag("create_collection_confirm")
                ) { Text(strings.create) }
            },
            dismissButton = {
                TextButton(onClick = { showNewCollectionDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    editingNoteFor?.let { target ->
        NoteEditorDialog(
            initialNote = target.note,
            onDismiss = { editingNoteFor = null },
            onSave = { newNote ->
                libraryVm.updateSavedNoteByKey(target.savedKey, newNote)
                editingNoteFor = null
            }
        )
    }
}

@Composable
private fun ExportBar(
    enabled: Boolean,
    onExportMd: () -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onShare: () -> Unit
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(onClick = onExportMd, enabled = enabled, modifier = Modifier.testTag("export_md_button")) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(strings.exportMarkdown)
        }
        OutlinedButton(onClick = onExportCsv, enabled = enabled, modifier = Modifier.testTag("export_csv_button")) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(strings.exportCsv)
        }
        OutlinedButton(onClick = onExportJson, enabled = enabled, modifier = Modifier.testTag("export_json_button")) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(strings.exportJson)
        }
        FilterChip(
            selected = false,
            onClick = onShare,
            enabled = enabled,
            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(strings.exportShare) }
        )
    }
}

@Composable
private fun SavedSegmentItemCard(
    item: SavedSegmentEntity,
    onOpenYoutube: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val metrics = LocalTranscriptMetrics.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.videoTitle, style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant)
                    Text(
                        text = "${item.kbName} • ${item.segmentId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
                if (item.startTimestampRaw.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cs.primaryContainer,
                        modifier = Modifier.clickable { onOpenYoutube() }
                    ) {
                        Text(
                            text = item.startTimestampRaw,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = item.textOriginal,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = metrics.bodyFontSize,
                    lineHeight = metrics.bodyLineHeight
                ),
                color = cs.onSurface
            )
            if (item.note.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("${strings.note}: ${item.note}", style = MaterialTheme.typography.bodySmall, color = cs.primary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpenYoutube) {
                    Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.openYoutube)
                }
                TextButton(onClick = onEditNote) {
                    Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.note)
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = strings.delete, tint = cs.error)
                }
            }
        }
    }
}

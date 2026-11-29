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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ArabicNormalizer
import com.example.core.LocalAppStrings
import com.example.data.kb.SearchResultSegment
import com.example.data.prefs.UserSettings
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.CollectionAssignDialog
import com.example.ui.components.NoteEditorDialog
import com.example.ui.components.SegmentCard
import com.example.viewmodel.LibraryViewModel
import com.example.viewmodel.SearchEngineMode
import com.example.viewmodel.SearchViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    searchVm: SearchViewModel,
    libraryVm: LibraryViewModel,
    onOpenDrawer: () -> Unit,
    onOpenKbSwitcher: () -> Unit,
    onOpenKbManager: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val cs = MaterialTheme.colorScheme

    val uiState by searchVm.uiState.collectAsStateWithLifecycle()
    val kbs by searchVm.knowledgeBases.collectAsStateWithLifecycle()
    val settings by searchVm.settings.collectAsStateWithLifecycle()
    val savedList by libraryVm.savedSegments.collectAsStateWithLifecycle()
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val collectionLinks by libraryVm.collectionLinks.collectAsStateWithLifecycle()

    val savedByKey = remember(savedList) { savedList.associateBy { it.savedKey } }
    val activeKbName = remember(kbs, settings.activeKbScope, strings.allSeries) {
        if (settings.activeKbScope == UserSettings.SCOPE_ALL) {
            if (kbs.size > 1) "${strings.allSeries} (${kbs.size})" else kbs.firstOrNull()?.name ?: strings.allSeries
        } else {
            kbs.firstOrNull { it.id == settings.activeKbScope }?.name ?: strings.allSeries
        }
    }
    val showSeriesBadge = settings.activeKbScope == UserSettings.SCOPE_ALL && kbs.size > 1

    var noteTarget by remember { mutableStateOf<SearchResultSegment?>(null) }
    var collectionsTarget by remember { mutableStateOf<SearchResultSegment?>(null) }

    val queryVecPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) searchVm.loadPrecomputedQueryVector(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = cs.background,
                titleContentColor = cs.onBackground
            ),
            navigationIcon = {
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.testTag("open_drawer_button")
                ) {
                    Icon(Icons.Outlined.Menu, contentDescription = strings.navSearch)
                }
            },
            title = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceVariant,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier
                        .testTag("kb_switcher_pill")
                        .clickable { onOpenKbSwitcher() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Storage,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = activeKbName,
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = onOpenKbManager,
                    modifier = Modifier.testTag("quick_import_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FileUpload,
                        contentDescription = strings.importDbAction,
                        tint = cs.primary
                    )
                }
            }
        )

        // Search input + controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            OutlinedTextField(
                value = uiState.queryInput,
                onValueChange = { searchVm.updateQueryInput(it) },
                placeholder = {
                    Text(
                        text = strings.searchPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cs.surface,
                    unfocusedContainerColor = cs.surface,
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant
                ),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = strings.searchButton,
                        tint = cs.primary
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.queryInput.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchVm.updateQueryInput("")
                                    searchVm.executeSearch(reset = true)
                                },
                                modifier = Modifier.testTag("clear_search_button")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = strings.cancel)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.primary,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .testTag("execute_search_button")
                                .clickable {
                                    keyboard?.hide()
                                    searchVm.executeSearch(reset = true)
                                }
                        ) {
                            Text(
                                text = strings.searchButton,
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    searchVm.executeSearch(reset = true)
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_query_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Operator & Phrase chips (+ experimental Semantic/Hybrid chips if enabled in Settings)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = uiState.operator == ArabicNormalizer.SearchOperator.AND,
                    onClick = { searchVm.toggleOperator() },
                    label = {
                        Text(
                            if (uiState.operator == ArabicNormalizer.SearchOperator.AND) strings.operatorAnd
                            else strings.operatorOr
                        )
                    },
                    modifier = Modifier.testTag("toggle_operator_chip")
                )

                FilterChip(
                    selected = uiState.queryInput.contains("\""),
                    onClick = { searchVm.insertQuoteWrapper() },
                    leadingIcon = {
                        Icon(Icons.Outlined.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("\"…\"") },
                    modifier = Modifier.testTag("insert_quote_chip")
                )

                if (settings.semanticFlagEnabled) {
                    FilterChip(
                        selected = uiState.engineMode == SearchEngineMode.FTS5,
                        onClick = { searchVm.setEngineMode(SearchEngineMode.FTS5) },
                        label = { Text(strings.searchModeFts) }
                    )
                    FilterChip(
                        selected = uiState.engineMode == SearchEngineMode.DENSE,
                        onClick = { searchVm.setEngineMode(SearchEngineMode.DENSE) },
                        label = { Text(strings.searchModeDense) }
                    )
                    FilterChip(
                        selected = uiState.engineMode == SearchEngineMode.HYBRID_RRF,
                        onClick = { searchVm.setEngineMode(SearchEngineMode.HYBRID_RRF) },
                        label = { Text(strings.searchModeHybrid) }
                    )
                    OutlinedButton(
                        onClick = { queryVecPicker.launch(arrayOf("*/*")) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = uiState.queryVectorLoadedLabel ?: strings.pickQueryVector,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (uiState.similarAnchorChunkId != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = strings.similarToChunk(uiState.similarAnchorChunkId!!),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSecondaryContainer
                        )
                        Text(
                            text = strings.clearSimilar,
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.primary,
                            modifier = Modifier.clickable { searchVm.clearSimilarAnchor() }
                        )
                    }
                }
            }
        }

        // Unsupported FTS5 banner if detected
        if (uiState.unsupportedWarning != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                color = cs.errorContainer,
                border = BorderStroke(1.dp, cs.error.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = cs.onErrorContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(strings.unsupportedFtsTitle, style = MaterialTheme.typography.titleSmall, color = cs.onErrorContainer)
                        Text(uiState.unsupportedWarning ?: strings.unsupportedFtsBody, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer)
                    }
                }
            }
        }

        if (uiState.error != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                color = cs.errorContainer
            ) {
                Text(
                    text = uiState.error!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Main body
        when {
            kbs.isEmpty() -> {
                SearchEmptyState(
                    title = strings.noKbTitle,
                    subtitle = strings.noKbSubtitle,
                    actionLabel = strings.importDbAction,
                    onAction = onOpenKbManager
                )
            }
            uiState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = cs.primary)
                }
            }
            uiState.results.isEmpty() && uiState.executedQuery.isBlank() && uiState.similarAnchorChunkId == null -> {
                SearchEmptyState(
                    title = strings.emptyQueryTitle,
                    subtitle = strings.emptyQuerySubtitle,
                    quickQueries = listOf("غار حراء", "الهجرة", "غزوة بدر", "\"أبو بكر\""),
                    onQuickQuery = { q ->
                        searchVm.updateQueryInput(q)
                        searchVm.executeSearch(reset = true)
                    }
                )
            }
            uiState.results.isEmpty() -> {
                SearchEmptyState(
                    title = strings.noResultsTitle,
                    subtitle = strings.noResultsSubtitle
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "results_header") {
                        Text(
                            text = strings.resultsCount(uiState.results.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    items(
                        items = uiState.results,
                        key = { "${it.kbId}::${it.segmentId}" }
                    ) { seg ->
                        val saved = savedByKey[seg.savedKey]
                        val kbHasEmbeddings = settings.semanticFlagEnabled &&
                            kbs.any { it.id == seg.kbId && !it.embeddingsPath.isNullOrBlank() && !it.embeddingsMetaPath.isNullOrBlank() }
                        SegmentCard(
                            segment = seg,
                            parsedQuery = uiState.parsedQuery,
                            showSeriesBadge = showSeriesBadge,
                            isFavorite = saved?.isFavorite == true,
                            savedNote = saved?.note.orEmpty(),
                            showSimilarAction = kbHasEmbeddings,
                            onOpenYoutube = {
                                if (seg.youtubeUrl.isBlank()) {
                                    onShowMessage(strings.noYoutubeLinkMsg)
                                } else if (!AndroidIntentHelpers.openExternalUrl(context, seg.youtubeUrl)) {
                                    onShowMessage(strings.cannotOpenLinkMsg)
                                }
                            },
                            onCopyText = {
                                AndroidIntentHelpers.copyToClipboard(context, "KB Text", seg.textOriginal)
                                onShowMessage(strings.copiedTextMsg)
                            },
                            onCopyLink = {
                                AndroidIntentHelpers.copyToClipboard(context, "YouTube URL", seg.youtubeUrl)
                                onShowMessage(strings.copiedLinkMsg)
                            },
                            onShare = {
                                val payload = buildString {
                                    append(seg.textOriginal)
                                    append("\n\n— ").append(seg.videoTitle)
                                    if (seg.startTimestampRaw.isNotBlank()) append(" (${seg.startTimestampRaw})")
                                    if (seg.youtubeUrl.isNotBlank()) append("\n").append(seg.youtubeUrl)
                                }
                                AndroidIntentHelpers.shareText(context, seg.videoTitle, payload)
                            },
                            onToggleFavorite = { libraryVm.toggleFavorite(seg) },
                            onOpenNoteDialog = { noteTarget = seg },
                            onOpenCollectionsDialog = { collectionsTarget = seg },
                            onAddToScript = {
                                libraryVm.addSegmentToScript(seg)
                                onShowMessage(strings.addedToScriptMsg)
                            },
                            onFindSimilar = { searchVm.findSimilarToSegment(seg) }
                        )
                    }

                    if (uiState.hasMore) {
                        item(key = "load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = { searchVm.executeSearch(reset = false) },
                                    enabled = !uiState.isLoadingMore,
                                    modifier = Modifier.testTag("load_more_button")
                                ) {
                                    if (uiState.isLoadingMore) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(strings.loadMore)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    noteTarget?.let { seg ->
        NoteEditorDialog(
            initialNote = savedByKey[seg.savedKey]?.note.orEmpty(),
            onDismiss = { noteTarget = null },
            onSave = { newNote ->
                libraryVm.saveNoteForSegment(seg, newNote)
                noteTarget = null
            }
        )
    }

    collectionsTarget?.let { seg ->
        val assigned = collectionLinks.filter { it.savedKey == seg.savedKey }.map { it.collectionId }.toSet()
        CollectionAssignDialog(
            collections = collections,
            assignedIds = assigned,
            onToggle = { colId, isIn -> libraryVm.toggleSegmentInCollection(seg, colId, isIn) },
            onCreateNew = { name -> libraryVm.createCollection(name, "") },
            onDismiss = { collectionsTarget = null }
        )
    }
}

@Composable
private fun SearchEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    quickQueries: List<String> = emptyList(),
    onQuickQuery: ((String) -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = cs.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (quickQueries.isNotEmpty() && onQuickQuery != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickQueries.forEach { q ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surfaceVariant,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.clickable { onQuickQuery(q) }
                    ) {
                        Text(
                            text = q,
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

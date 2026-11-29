package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ArabicNormalizer
import com.example.core.LocalAppStrings
import com.example.data.kb.SearchResultSegment
import com.example.ui.components.AndroidIntentHelpers
import com.example.ui.components.CollectionAssignDialog
import com.example.ui.components.NoteEditorDialog
import com.example.ui.components.SegmentCard
import com.example.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoBrowserScreen(
    libraryVm: LibraryViewModel,
    onOpenDrawer: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current

    val state by libraryVm.videoState.collectAsStateWithLifecycle()
    val savedList by libraryVm.savedSegments.collectAsStateWithLifecycle()
    val collections by libraryVm.collections.collectAsStateWithLifecycle()
    val collectionLinks by libraryVm.collectionLinks.collectAsStateWithLifecycle()
    val savedByKey = remember(savedList) { savedList.associateBy { it.savedKey } }

    var noteTarget by remember { mutableStateOf<SearchResultSegment?>(null) }
    var collectionsTarget by remember { mutableStateOf<SearchResultSegment?>(null) }

    LaunchedEffect(Unit) {
        libraryVm.refreshVideos()
    }

    val selectedVideo = state.selectedVideo
    if (selectedVideo != null) {
        BackHandler { libraryVm.closeVideoReader() }
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(
                        onClick = { libraryVm.closeVideoReader() },
                        modifier = Modifier.testTag("video_reader_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = strings.back)
                    }
                },
                title = {
                    Column {
                        Text(
                            text = selectedVideo.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${selectedVideo.kbName} • ${state.videoSegments.size} ${strings.segmentsUnit}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    if (selectedVideo.youtubeUrl.isNotBlank()) {
                        IconButton(onClick = {
                            if (!AndroidIntentHelpers.openExternalUrl(context, selectedVideo.youtubeUrl)) {
                                onShowMessage(strings.cannotOpenLinkMsg)
                            }
                        }) {
                            Icon(Icons.Outlined.PlayCircle, contentDescription = strings.openYoutube, tint = cs.primary)
                        }
                    }
                }
            )

            if (state.isLoadingSegments) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = cs.primary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.videoSegments, key = { it.segmentId }) { seg ->
                        val saved = savedByKey[seg.savedKey]
                        SegmentCard(
                            segment = seg,
                            parsedQuery = null,
                            showSeriesBadge = false,
                            isFavorite = saved?.isFavorite == true,
                            savedNote = saved?.note.orEmpty(),
                            showSimilarAction = false,
                            onOpenYoutube = {
                                if (seg.youtubeUrl.isBlank()) onShowMessage(strings.noYoutubeLinkMsg)
                                else if (!AndroidIntentHelpers.openExternalUrl(context, seg.youtubeUrl)) onShowMessage(strings.cannotOpenLinkMsg)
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
                                AndroidIntentHelpers.shareText(
                                    context,
                                    seg.videoTitle,
                                    "${seg.textOriginal}\n\n${seg.videoTitle} (${seg.startTimestampRaw})\n${seg.youtubeUrl}"
                                )
                            },
                            onToggleFavorite = { libraryVm.toggleFavorite(seg) },
                            onOpenNoteDialog = { noteTarget = seg },
                            onOpenCollectionsDialog = { collectionsTarget = seg },
                            onAddToScript = {
                                libraryVm.addSegmentToScript(seg)
                                onShowMessage(strings.addedToScriptMsg)
                            },
                            onFindSimilar = {}
                        )
                    }
                }
            }
        }
    } else {
        val filtered = remember(state.videos, state.filterQuery) {
            if (state.filterQuery.isBlank()) state.videos
            else {
                val normQ = ArabicNormalizer.normalizeForSearch(state.filterQuery)
                state.videos.filter {
                    ArabicNormalizer.normalizeForSearch(it.title).contains(normQ) ||
                        ArabicNormalizer.normalizeForSearch(it.kbName).contains(normQ)
                }
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Outlined.Menu, contentDescription = strings.videosTitle)
                    }
                },
                title = { Text(strings.videosTitle, style = MaterialTheme.typography.titleLarge) }
            )

            OutlinedTextField(
                value = state.filterQuery,
                onValueChange = { libraryVm.updateVideoFilter(it) },
                placeholder = { Text(strings.filterVideosPlaceholder) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("video_filter_input")
            )

            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = cs.primary)
                }
            } else if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(strings.noVideosFound, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { "${it.kbId}::${it.videoId}" }) { video ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surface,
                            border = BorderStroke(1.dp, cs.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("video_row_${video.videoId}")
                                .clickable { libraryVm.openVideo(video) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = cs.primaryContainer,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.OndemandVideo,
                                            contentDescription = null,
                                            tint = cs.onPrimaryContainer
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cs.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${video.kbName} • ${video.segmentCount} ${strings.segmentsUnit}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurfaceVariant
                                    )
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

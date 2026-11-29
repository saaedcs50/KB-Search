package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.CollectionEntity
import com.example.data.db.CollectionItemCrossRef
import com.example.data.db.KnowledgeBaseEntity
import com.example.data.db.SavedSegmentEntity
import com.example.data.db.ScriptItemEntity
import com.example.data.db.SearchHistoryEntity
import com.example.data.export.ExportFormatter
import com.example.data.kb.ImportProgress
import com.example.data.kb.SearchResultSegment
import com.example.data.kb.VideoSummary
import com.example.data.prefs.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VideoBrowserState(
    val videos: List<VideoSummary> = emptyList(),
    val filterQuery: String = "",
    val isLoading: Boolean = false,
    val selectedVideo: VideoSummary? = null,
    val videoSegments: List<SearchResultSegment> = emptyList(),
    val isLoadingSegments: Boolean = false
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    private val kbDao = container.database.kbDao()
    private val savedDao = container.database.savedSegmentDao()
    private val scriptDao = container.database.scriptBuilderDao()
    private val historyDao = container.database.searchHistoryDao()

    val knowledgeBases: StateFlow<List<KnowledgeBaseEntity>> = kbDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedSegments: StateFlow<List<SavedSegmentEntity>> = savedDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collections: StateFlow<List<CollectionEntity>> = savedDao.observeCollections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collectionLinks: StateFlow<List<CollectionItemCrossRef>> = savedDao.observeAllCollectionLinks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scriptItems: StateFlow<List<ScriptItemEntity>> = scriptDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = historyDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _importProgress = MutableStateFlow(ImportProgress())
    val importProgress: StateFlow<ImportProgress> = _importProgress.asStateFlow()

    private val _videoState = MutableStateFlow(VideoBrowserState())
    val videoState: StateFlow<VideoBrowserState> = _videoState.asStateFlow()

    init {
        ensureSampleDbOnFirstLaunch()
    }

    private fun ensureSampleDbOnFirstLaunch() {
        viewModelScope.launch {
            val prefs = container.settingsStore.getCurrent()
            if (!prefs.sampleSeeded) {
                val existing = kbDao.getAll()
                if (existing.isEmpty()) {
                    runCatching {
                        val sampleKb = container.kbImporter.installBundledSampleDb()
                        kbDao.upsert(sampleKb)
                        container.settingsStore.setActiveKbScope(sampleKb.id)
                    }
                }
                container.settingsStore.markSampleSeeded()
            }
        }
    }

    fun restoreSampleDb(onDone: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val sampleKb = container.kbImporter.installBundledSampleDb()
                kbDao.upsert(sampleKb)
                container.settingsStore.setActiveKbScope(sampleKb.id)
                onDone(sampleKb.name)
            }
        }
    }

    fun importKnowledgeBase(uri: Uri, onComplete: (Result<KnowledgeBaseEntity>) -> Unit) {
        viewModelScope.launch {
            _importProgress.value = ImportProgress(isImporting = true, stageLabel = "...", fraction = 0.05f)
            val result = container.kbImporter.importFromUri(uri) { progress ->
                _importProgress.value = progress
            }
            result.onSuccess { kb ->
                kbDao.upsert(kb)
                container.settingsStore.setActiveKbScope(kb.id)
                refreshVideos()
            }
            onComplete(result)
        }
    }

    fun dismissImportError() {
        _importProgress.value = ImportProgress()
    }

    fun selectKbScope(scope: String) {
        viewModelScope.launch {
            container.settingsStore.setActiveKbScope(scope)
            refreshVideos()
        }
    }

    fun forgetKnowledgeBase(kb: KnowledgeBaseEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.kbImporter.deleteKbFiles(kb)
            }
            kbDao.deleteById(kb.id)
            val remaining = kbDao.getAll()
            val curScope = container.settingsStore.getCurrent().activeKbScope
            if (curScope == kb.id) {
                container.settingsStore.setActiveKbScope(remaining.firstOrNull()?.id ?: UserSettings.SCOPE_ALL)
            }
            refreshVideos()
        }
    }

    fun attachEmbeddingsFile(kbId: String, uri: Uri, isMeta: Boolean, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val kb = kbDao.getById(kbId) ?: return@launch
            val copied = container.kbImporter.copyAuxiliaryFile(uri, if (isMeta) "meta_$kbId" else "emb_$kbId")
            copied.onSuccess { path ->
                if (isMeta) {
                    kbDao.updateEmbeddings(kbId, kb.embeddingsPath, path)
                } else {
                    kbDao.updateEmbeddings(kbId, path, kb.embeddingsMetaPath)
                }
                onDone(true)
            }.onFailure {
                onDone(false)
            }
        }
    }

    // ---- Video Browser ----
    fun refreshVideos() {
        viewModelScope.launch {
            _videoState.update { it.copy(isLoading = true) }
            val prefs = container.settingsStore.settingsFlow.first()
            val allKbs = kbDao.getAll()
            val targetKbs = if (prefs.activeKbScope == UserSettings.SCOPE_ALL) {
                allKbs
            } else {
                allKbs.filter { it.id == prefs.activeKbScope }.ifEmpty { allKbs }
            }
            val list = mutableListOf<VideoSummary>()
            for (kb in targetKbs) {
                list.addAll(container.sqliteEngine.listVideos(kb))
            }
            _videoState.update { it.copy(videos = list, isLoading = false) }
        }
    }

    fun updateVideoFilter(query: String) {
        _videoState.update { it.copy(filterQuery = query) }
    }

    fun openVideo(video: VideoSummary) {
        viewModelScope.launch {
            _videoState.update { it.copy(selectedVideo = video, isLoadingSegments = true, videoSegments = emptyList()) }
            val kb = kbDao.getById(video.kbId)
            val segments = if (kb != null) {
                container.sqliteEngine.getVideoSegments(kb, video)
            } else {
                emptyList()
            }
            _videoState.update { it.copy(videoSegments = segments, isLoadingSegments = false) }
        }
    }

    fun closeVideoReader() {
        _videoState.update { it.copy(selectedVideo = null, videoSegments = emptyList()) }
    }

    // ---- Favorites, Notes & Collections ----
    fun toggleFavorite(seg: SearchResultSegment) {
        viewModelScope.launch {
            val existing = savedDao.getByKey(seg.savedKey)
            if (existing == null) {
                savedDao.upsert(seg.toSavedEntity(isFavorite = true, note = ""))
            } else {
                val nextFav = !existing.isFavorite
                if (!nextFav && existing.note.isBlank()) {
                    savedDao.deleteByKey(seg.savedKey)
                } else {
                    savedDao.upsert(existing.copy(isFavorite = nextFav, updatedAt = System.currentTimeMillis()))
                }
            }
        }
    }

    fun saveNoteForSegment(seg: SearchResultSegment, noteText: String) {
        viewModelScope.launch {
            val existing = savedDao.getByKey(seg.savedKey)
            val trimmed = noteText.trim()
            if (existing == null) {
                if (trimmed.isNotEmpty()) {
                    savedDao.upsert(seg.toSavedEntity(isFavorite = true, note = trimmed))
                }
            } else {
                savedDao.upsert(existing.copy(note = trimmed, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    fun updateSavedNoteByKey(savedKey: String, noteText: String) {
        viewModelScope.launch {
            val existing = savedDao.getByKey(savedKey) ?: return@launch
            savedDao.upsert(existing.copy(note = noteText.trim(), updatedAt = System.currentTimeMillis()))
        }
    }

    fun removeSavedSegment(savedKey: String) {
        viewModelScope.launch {
            savedDao.deleteByKey(savedKey)
        }
    }

    fun createCollection(name: String, description: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            savedDao.insertCollection(CollectionEntity(name = clean, description = description.trim()))
        }
    }

    fun deleteCollection(collectionId: Long) {
        viewModelScope.launch {
            savedDao.deleteCollectionLinks(collectionId)
            savedDao.deleteCollection(collectionId)
        }
    }

    fun toggleSegmentInCollection(seg: SearchResultSegment, collectionId: Long, currentlyIn: Boolean) {
        viewModelScope.launch {
            if (!currentlyIn) {
                val existing = savedDao.getByKey(seg.savedKey)
                if (existing == null) {
                    savedDao.upsert(seg.toSavedEntity(isFavorite = true, note = ""))
                }
                savedDao.addItemToCollection(CollectionItemCrossRef(collectionId, seg.savedKey))
            } else {
                savedDao.removeItemFromCollection(collectionId, seg.savedKey)
            }
        }
    }

    fun removeKeyFromCollection(collectionId: Long, savedKey: String) {
        viewModelScope.launch {
            savedDao.removeItemFromCollection(collectionId, savedKey)
        }
    }

    suspend fun buildSavedExport(format: String, collectionId: Long? = null, title: String = "KB Search Export"): String {
        val items = if (collectionId != null) {
            savedDao.getSegmentsForCollection(collectionId)
        } else {
            savedSegments.value
        }
        return when (format) {
            "md" -> ExportFormatter.savedSegmentsToMarkdown(title, items)
            "csv" -> ExportFormatter.savedSegmentsToCsv(items)
            else -> ExportFormatter.savedSegmentsToJson(title, items)
        }
    }

    // ---- Script Builder (Assembly Only — Zero AI) ----
    fun addSegmentToScript(seg: SearchResultSegment) {
        viewModelScope.launch {
            val nextOrder = scriptDao.getMaxOrder() + 1
            scriptDao.insert(
                ScriptItemEntity(
                    sortOrder = nextOrder,
                    itemType = "SEGMENT",
                    kbId = seg.kbId,
                    kbName = seg.kbName,
                    segmentId = seg.segmentId,
                    videoTitle = seg.videoTitle,
                    textOriginal = seg.textOriginal,
                    startTimestampDisplay = seg.startTimestampRaw,
                    youtubeUrl = seg.youtubeUrl
                )
            )
        }
    }

    fun addScriptSection(title: String, note: String = "") {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val nextOrder = scriptDao.getMaxOrder() + 1
            scriptDao.insert(
                ScriptItemEntity(
                    sortOrder = nextOrder,
                    itemType = "SECTION",
                    sectionTitle = clean,
                    bridgeNote = note.trim()
                )
            )
        }
    }

    fun updateScriptItem(item: ScriptItemEntity, sectionTitle: String, bridgeNote: String) {
        viewModelScope.launch {
            scriptDao.update(item.copy(sectionTitle = sectionTitle.trim(), bridgeNote = bridgeNote.trim()))
        }
    }

    fun deleteScriptItem(id: Long) {
        viewModelScope.launch { scriptDao.deleteById(id) }
    }

    fun moveScriptItem(index: Int, direction: Int) {
        viewModelScope.launch {
            val current = scriptDao.getAll().toMutableList()
            val target = index + direction
            if (index !in current.indices || target !in current.indices) return@launch
            val temp = current[index]
            current[index] = current[target]
            current[target] = temp
            val reindexed = current.mapIndexed { idx, entity -> entity.copy(sortOrder = idx + 1) }
            scriptDao.updateAll(reindexed)
        }
    }

    suspend fun buildScriptExport(format: String): String {
        val items = scriptDao.getAll()
        return if (format == "md") {
            ExportFormatter.scriptOutlineToMarkdown(items)
        } else {
            ExportFormatter.scriptOutlineToJson(items)
        }
    }

    // ---- Search History ----
    fun clearSearchHistory() {
        viewModelScope.launch { historyDao.clearAll() }
    }

    private fun SearchResultSegment.toSavedEntity(isFavorite: Boolean, note: String) = SavedSegmentEntity(
        savedKey = savedKey,
        kbId = kbId,
        kbName = kbName,
        segmentId = segmentId,
        videoId = videoId,
        videoTitle = videoTitle,
        textOriginal = textOriginal,
        startTimestampRaw = startTimestampRaw,
        startSeconds = startSeconds,
        youtubeUrl = youtubeUrl,
        note = note,
        isFavorite = isFavorite
    )
}

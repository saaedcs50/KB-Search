package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ArabicNormalizer
import com.example.data.db.KnowledgeBaseEntity
import com.example.data.db.SearchHistoryEntity
import com.example.data.kb.SearchResultSegment
import com.example.data.prefs.UserSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class SearchEngineMode { FTS5, DENSE, HYBRID_RRF }

data class SearchUiState(
    val queryInput: String = "",
    val executedQuery: String = "",
    val parsedQuery: ArabicNormalizer.ParsedQuery? = null,
    val operator: ArabicNormalizer.SearchOperator = ArabicNormalizer.SearchOperator.AND,
    val engineMode: SearchEngineMode = SearchEngineMode.FTS5,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val results: List<SearchResultSegment> = emptyList(),
    val hasMore: Boolean = false,
    val unsupportedWarning: String? = null,
    val error: String? = null,
    val similarAnchorChunkId: String? = null,
    val queryVectorLoadedLabel: String? = null
)

class SearchViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val knowledgeBases: StateFlow<List<KnowledgeBaseEntity>> = container.database.kbDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = container.settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private var searchJob: Job? = null
    private var activeQueryVector: FloatArray? = null
    private var currentLimit: Int = 20

    init {
        viewModelScope.launch {
            val prefs = container.settingsStore.getCurrent()
            _uiState.update { it.copy(operator = prefs.defaultOperator) }
            currentLimit = prefs.defaultPageSize
        }
    }

    fun updateQueryInput(newQuery: String) {
        _uiState.update { it.copy(queryInput = newQuery, error = null) }
    }

    fun toggleOperator() {
        val next = if (_uiState.value.operator == ArabicNormalizer.SearchOperator.AND) {
            ArabicNormalizer.SearchOperator.OR
        } else {
            ArabicNormalizer.SearchOperator.AND
        }
        _uiState.update { it.copy(operator = next) }
        if (_uiState.value.executedQuery.isNotBlank()) {
            executeSearch(reset = true)
        }
    }

    fun setEngineMode(mode: SearchEngineMode) {
        _uiState.update { it.copy(engineMode = mode, error = null) }
        if (_uiState.value.queryInput.isNotBlank() || activeQueryVector != null) {
            executeSearch(reset = true)
        }
    }

    fun insertQuoteWrapper() {
        val cur = _uiState.value.queryInput.trim()
        val wrapped = if (cur.isEmpty()) "\"\"" else if (cur.startsWith("\"") && cur.endsWith("\"")) cur else "\"$cur\""
        _uiState.update { it.copy(queryInput = wrapped) }
    }

    fun runQueryFromHistory(rawQuery: String) {
        _uiState.update { it.copy(queryInput = rawQuery, similarAnchorChunkId = null) }
        executeSearch(reset = true)
    }

    fun clearSimilarAnchor() {
        activeQueryVector = null
        _uiState.update { it.copy(similarAnchorChunkId = null, queryVectorLoadedLabel = null, engineMode = SearchEngineMode.FTS5) }
    }

    fun loadPrecomputedQueryVector(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val vec = container.denseVectorEngine.loadQueryVector(container.appContext, uri)
                activeQueryVector = vec
                _uiState.update {
                    it.copy(
                        queryVectorLoadedLabel = "dim=${vec.size}",
                        similarAnchorChunkId = null,
                        engineMode = if (it.engineMode == SearchEngineMode.FTS5) SearchEngineMode.DENSE else it.engineMode,
                        error = null
                    )
                }
                executeSearch(reset = true)
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Failed to load query vector") }
            }
        }
    }

    fun findSimilarToSegment(segment: SearchResultSegment) {
        val chunkId = segment.chunkId ?: return
        viewModelScope.launch {
            val kb = container.database.kbDao().getById(segment.kbId) ?: return@launch
            val embPath = kb.embeddingsPath
            val metaPath = kb.embeddingsMetaPath
            if (embPath.isNullOrBlank() || metaPath.isNullOrBlank()) {
                _uiState.update { it.copy(error = "Attach .npy embeddings + chunk metadata to '${kb.name}' first.") }
                return@launch
            }
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                val vec = container.denseVectorEngine.loadVectorForChunk(File(embPath), File(metaPath), chunkId)
                    ?: throw IllegalStateException("Vector not found for chunk $chunkId")
                activeQueryVector = vec
                _uiState.update {
                    it.copy(
                        similarAnchorChunkId = chunkId,
                        queryVectorLoadedLabel = null,
                        engineMode = SearchEngineMode.DENSE
                    )
                }
                executeSearch(reset = true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message) }
            }
        }
    }

    fun executeSearch(reset: Boolean = true) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val prefs = container.settingsStore.settingsFlow.first()
            val allKbs = container.database.kbDao().getAll()
            if (allKbs.isEmpty()) {
                _uiState.update { it.copy(isLoading = false, results = emptyList(), hasMore = false) }
                return@launch
            }

            val targetKbs = if (prefs.activeKbScope == UserSettings.SCOPE_ALL) {
                allKbs
            } else {
                allKbs.filter { it.id == prefs.activeKbScope }.ifEmpty { allKbs }
            }

            val pageSize = prefs.defaultPageSize
            currentLimit = if (reset) pageSize else currentLimit + pageSize

            val rawQuery = _uiState.value.queryInput.trim()
            val operator = _uiState.value.operator
            val mode = if (prefs.semanticFlagEnabled) _uiState.value.engineMode else SearchEngineMode.FTS5
            val parsed = ArabicNormalizer.buildFtsQuery(rawQuery, operator)

            if (mode == SearchEngineMode.FTS5 && parsed.isEmpty) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        executedQuery = "",
                        parsedQuery = null,
                        results = emptyList(),
                        hasMore = false,
                        unsupportedWarning = null,
                        error = null
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isLoading = reset,
                    isLoadingMore = !reset,
                    executedQuery = rawQuery,
                    parsedQuery = parsed,
                    unsupportedWarning = null,
                    error = null
                )
            }

            try {
                when (mode) {
                    SearchEngineMode.FTS5 -> runFtsSearch(targetKbs, parsed, operator, prefs, reset)
                    SearchEngineMode.DENSE -> runDenseOrHybridSearch(targetKbs, parsed, operator, prefs, hybrid = false)
                    SearchEngineMode.HYBRID_RRF -> runDenseOrHybridSearch(targetKbs, parsed, operator, prefs, hybrid = true)
                }
            } catch (oom: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = "نفدت الذاكرة أثناء البحث. جرّب تضييق الاستعلام أو اختيار سلسلة واحدة."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = t.message ?: "Search error"
                    )
                }
            }
        }
    }

    private suspend fun runFtsSearch(
        targetKbs: List<KnowledgeBaseEntity>,
        parsed: ArabicNormalizer.ParsedQuery,
        operator: ArabicNormalizer.SearchOperator,
        prefs: UserSettings,
        recordHistory: Boolean
    ) {
        val warnings = mutableListOf<String>()
        val merged = mutableListOf<SearchResultSegment>()
        var anyHasMore = false

        for (kb in targetKbs) {
            val resp = container.sqliteEngine.searchSingleKb(
                kb = kb,
                parsedQuery = parsed,
                rawOperator = operator,
                limit = currentLimit,
                offset = 0
            )
            resp.unsupportedWarning?.let { warnings.add(it) }
            merged.addAll(resp.results)
            if (resp.hasMore) anyHasMore = true
        }

        // BM25 in SQLite FTS5 returns more-negative scores for stronger relevance -> sort ascending
        val sorted = if (targetKbs.size > 1) {
            merged.sortedBy { it.score }
        } else {
            merged
        }
        val finalPage = sorted.take(currentLimit)
        val hasMore = anyHasMore || sorted.size > currentLimit

        if (recordHistory && parsed.rawQuery.isNotBlank()) {
            val scopeLabel = if (prefs.activeKbScope == UserSettings.SCOPE_ALL || targetKbs.size > 1) {
                "All (${targetKbs.size})"
            } else {
                targetKbs.first().name
            }
            container.database.searchHistoryDao().insert(
                SearchHistoryEntity(
                    rawQuery = parsed.rawQuery,
                    normalizedQuery = parsed.normalizedFtsMatch,
                    scopeLabel = scopeLabel,
                    operatorMode = operator.name,
                    resultCount = finalPage.size
                )
            )
        }

        _uiState.update {
            it.copy(
                isLoading = false,
                isLoadingMore = false,
                results = finalPage,
                hasMore = hasMore,
                unsupportedWarning = warnings.joinToString("\n").ifBlank { null }
            )
        }
    }

    private suspend fun runDenseOrHybridSearch(
        targetKbs: List<KnowledgeBaseEntity>,
        parsed: ArabicNormalizer.ParsedQuery,
        operator: ArabicNormalizer.SearchOperator,
        prefs: UserSettings,
        hybrid: Boolean
    ) {
        val qVec = activeQueryVector
        if (qVec == null) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = "يرجى تحميل متجه استعلام جاهز (.npy / .json) أو اختيار (مشابه) من أي نتيجة أولاً."
                )
            }
            return
        }

        val allSegments = mutableListOf<SearchResultSegment>()
        val ftsWeight = prefs.rrfFtsWeight.toDouble()
        val denseWeight = (1.0 - ftsWeight).coerceAtLeast(0.1)

        for (kb in targetKbs) {
            val embPath = kb.embeddingsPath
            val metaPath = kb.embeddingsMetaPath
            if (embPath.isNullOrBlank() || metaPath.isNullOrBlank()) continue
            val embFile = File(embPath)
            val metaFile = File(metaPath)
            if (!embFile.exists() || !metaFile.exists()) continue

            val denseTop = container.denseVectorEngine.searchTopK(
                npyFile = embFile,
                metaFile = metaFile,
                queryVector = qVec,
                topK = currentLimit * 2
            )

            if (!hybrid || parsed.isEmpty) {
                val expanded = container.sqliteEngine.expandChunkIdsToSegments(
                    kb = kb,
                    rankedChunks = denseTop,
                    badgePrefix = "COS"
                )
                allSegments.addAll(expanded)
            } else {
                val ftsResp = container.sqliteEngine.searchSingleKb(kb, parsed, operator, currentLimit * 2, 0)
                val ftsChunkIds = ftsResp.results.mapNotNull { it.chunkId }.distinct()
                val denseChunkIds = denseTop.map { it.first }
                val fused = container.denseVectorEngine.fuseWithWeightedRrf(
                    ftsRankedChunkIds = ftsChunkIds,
                    denseRankedChunkIds = denseChunkIds,
                    ftsWeight = ftsWeight,
                    denseWeight = denseWeight,
                    k = 60
                )
                val expanded = container.sqliteEngine.expandChunkIdsToSegments(
                    kb = kb,
                    rankedChunks = fused,
                    badgePrefix = "RRF"
                )
                allSegments.addAll(expanded)
            }
        }

        val sorted = allSegments.sortedByDescending { it.score }
        val page = sorted.take(currentLimit)
        _uiState.update {
            it.copy(
                isLoading = false,
                isLoadingMore = false,
                results = page,
                hasMore = sorted.size > currentLimit,
                error = if (page.isEmpty()) "لا توجد ملفات متجهات (.npy) مربوطة بقواعد المعرفة المختارة." else null
            )
        }
    }
}

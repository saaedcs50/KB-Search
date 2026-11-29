package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.CsvJsonlUtils
import com.example.data.db.GoldSetRowEntity
import com.example.data.db.GoldSetSessionEntity
import com.example.data.db.TopicReviewItemEntity
import com.example.data.db.TopicReviewSessionEntity
import com.example.data.export.ExportFormatter
import com.example.data.kb.SearchResultSegment
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModel(private val container: AppContainer) : ViewModel() {

    private val reviewDao = container.database.reviewDao()
    private val kbDao = container.database.kbDao()

    // ---- Topic Review ----
    val topicSessions: StateFlow<List<TopicReviewSessionEntity>> = reviewDao.observeTopicSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeTopicSessionId = MutableStateFlow<Long?>(null)
    val activeTopicSessionId: StateFlow<Long?> = _activeTopicSessionId.asStateFlow()

    val topicItems: StateFlow<List<TopicReviewItemEntity>> = _activeTopicSessionId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else reviewDao.observeTopicItems(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _resolvedCitedSegments = MutableStateFlow<Map<String, SearchResultSegment>>(emptyMap())
    val resolvedCitedSegments: StateFlow<Map<String, SearchResultSegment>> = _resolvedCitedSegments.asStateFlow()

    // ---- Gold-Set Review ----
    val goldSetSessions: StateFlow<List<GoldSetSessionEntity>> = reviewDao.observeGoldSetSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeGoldSetSessionId = MutableStateFlow<Long?>(null)
    val activeGoldSetSessionId: StateFlow<Long?> = _activeGoldSetSessionId.asStateFlow()

    val goldSetRows: StateFlow<List<GoldSetRowEntity>> = _activeGoldSetSessionId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else reviewDao.observeGoldSetRows(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            topicSessions.collect { list ->
                if (_activeTopicSessionId.value == null && list.isNotEmpty()) {
                    selectTopicSession(list.first().id)
                }
            }
        }
        viewModelScope.launch {
            goldSetSessions.collect { list ->
                if (_activeGoldSetSessionId.value == null && list.isNotEmpty()) {
                    _activeGoldSetSessionId.value = list.first().id
                }
            }
        }
    }

    fun selectTopicSession(sessionId: Long) {
        _activeTopicSessionId.value = sessionId
        viewModelScope.launch {
            val items = reviewDao.getTopicItems(sessionId)
            resolveCitationsForItems(items)
        }
    }

    private suspend fun resolveCitationsForItems(items: List<TopicReviewItemEntity>) {
        val allIds = items.flatMap { CsvJsonlUtils.jsonToStringList(it.citedSegmentIdsJson) }.distinct()
        if (allIds.isEmpty()) {
            _resolvedCitedSegments.value = emptyMap()
            return
        }
        val kbs = kbDao.getAll()
        val resolved = container.sqliteEngine.resolveSegmentsAcrossKbs(kbs, allIds)
        _resolvedCitedSegments.value = resolved
    }

    fun importTopicsFile(uri: Uri, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val parsed = container.reviewImporter.importTopics(uri)
            parsed.onSuccess { imported ->
                val sessionId = reviewDao.insertTopicSession(imported.session)
                val bound = imported.items.map { it.copy(sessionId = sessionId) }
                reviewDao.insertTopicItems(bound)
                _activeTopicSessionId.value = sessionId
                resolveCitationsForItems(bound)
                onResult(Result.success(bound.size))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    fun updateTopicReviewDecision(itemId: Long, decision: String, note: String) {
        viewModelScope.launch {
            reviewDao.updateTopicDecision(itemId, decision, note)
        }
    }

    fun deleteTopicSession(sessionId: Long) {
        viewModelScope.launch {
            reviewDao.deleteTopicItemsBySession(sessionId)
            reviewDao.deleteTopicSession(sessionId)
            if (_activeTopicSessionId.value == sessionId) {
                _activeTopicSessionId.value = null
            }
        }
    }

    suspend fun exportTopicDecisionsCsv(): String? {
        val sid = _activeTopicSessionId.value ?: return null
        val items = reviewDao.getTopicItems(sid)
        return ExportFormatter.topicDecisionsToCsv(items)
    }

    // ---- Gold-Set Methods ----
    fun selectGoldSetSession(sessionId: Long) {
        _activeGoldSetSessionId.value = sessionId
    }

    fun importGoldSetCsv(uri: Uri, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val parsed = container.reviewImporter.importGoldSetCsv(uri)
            parsed.onSuccess { imported ->
                val sessionId = reviewDao.insertGoldSetSession(imported.session)
                val bound = imported.rows.map { it.copy(sessionId = sessionId) }
                reviewDao.insertGoldSetRows(bound)
                _activeGoldSetSessionId.value = sessionId
                onResult(Result.success(bound.size))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    fun rateGoldSetRow(rowId: Long, score: String) {
        viewModelScope.launch {
            reviewDao.updateGoldSetScore(rowId, score)
        }
    }

    fun deleteGoldSetSession(sessionId: Long) {
        viewModelScope.launch {
            reviewDao.deleteGoldSetRowsBySession(sessionId)
            reviewDao.deleteGoldSetSession(sessionId)
            if (_activeGoldSetSessionId.value == sessionId) {
                _activeGoldSetSessionId.value = null
            }
        }
    }

    suspend fun exportGoldSetCsv(): String? {
        val sid = _activeGoldSetSessionId.value ?: return null
        val session = reviewDao.getGoldSetSession(sid) ?: return null
        val rows = reviewDao.getGoldSetRows(sid)
        return ExportFormatter.goldSetToCsv(session, rows)
    }
}

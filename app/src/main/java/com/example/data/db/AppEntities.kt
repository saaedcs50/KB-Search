package com.example.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "knowledge_bases")
data class KnowledgeBaseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val filePath: String,
    val sizeBytes: Long,
    val videosCount: Int,
    val segmentsCount: Int,
    val chunksCount: Int,
    val ftsTableName: String?,
    val ftsStatus: String, // "SUPPORTED", "UNSUPPORTED_EXTERNAL_OR_CONTENTLESS", "NO_FTS5"
    val schemaMode: String, // "FULL_CHUNKS", "SEGMENTS_ONLY", "GENERIC_FTS"
    val embeddingsPath: String? = null,
    val embeddingsMetaPath: String? = null,
    val isSample: Boolean = false,
    val importedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "saved_segments",
    indices = [Index("kbId"), Index("isFavorite")]
)
data class SavedSegmentEntity(
    @PrimaryKey val savedKey: String, // "$kbId::$segmentId"
    val kbId: String,
    val kbName: String,
    val segmentId: String,
    val videoId: String,
    val videoTitle: String,
    val textOriginal: String,
    val startTimestampRaw: String,
    val startSeconds: Long?,
    val youtubeUrl: String,
    val note: String = "",
    val isFavorite: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "savedKey"],
    indices = [Index("savedKey")]
)
data class CollectionItemCrossRef(
    val collectionId: Long,
    val savedKey: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "script_items")
data class ScriptItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sortOrder: Int,
    val itemType: String, // "SECTION" or "SEGMENT"
    val sectionTitle: String = "",
    val bridgeNote: String = "",
    val kbId: String = "",
    val kbName: String = "",
    val segmentId: String = "",
    val videoTitle: String = "",
    val textOriginal: String = "",
    val startTimestampDisplay: String = "",
    val youtubeUrl: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "topic_review_sessions")
data class TopicReviewSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val totalCount: Int,
    val importedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "topic_review_items",
    indices = [Index("sessionId")]
)
data class TopicReviewItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val rowIndex: Int,
    val topicId: String,
    val title: String,
    val coreQuestion: String,
    val mainIdea: String,
    val hook: String,
    val sourceStatus: String,
    val citedSegmentIdsJson: String, // JSON array of segment_ids
    val citedInlineJson: String = "", // Optional fallback JSON if segments embedded in file
    val decision: String = "", // "", "approve", "needs_edit", "reject"
    val reviewerNote: String = "",
    @ColumnInfo(defaultValue = "'seerah'") val scope: String = "seerah",
    @ColumnInfo(defaultValue = "-1") val cluster: Int = -1,
    @ColumnInfo(defaultValue = "''") val statusReason: String = "",
    @ColumnInfo(defaultValue = "0") val lowConfidence: Boolean = false,
    @ColumnInfo(defaultValue = "'[]'") val possibleDuplicateWithJson: String = "[]",
    @ColumnInfo(defaultValue = "''") val editorialAngle: String = "",
    @ColumnInfo(defaultValue = "''") val reelValue: String = ""
)

@Entity(tableName = "gold_set_sessions")
data class GoldSetSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val headersJson: String,
    val scoreColumnIndex: Int,
    val totalCount: Int,
    val importedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "gold_set_rows",
    indices = [Index("sessionId")]
)
data class GoldSetRowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val rowIndex: Int,
    val rawColumnsJson: String, // Exact original CSV row values as JSON array
    val question: String,
    val segmentId: String,
    val segmentText: String,
    val videoTitle: String,
    val startTimestamp: String,
    val youtubeUrl: String,
    val score: String = "" // "", "2", "1", "0"
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawQuery: String,
    val normalizedQuery: String,
    val scopeLabel: String,
    val operatorMode: String,
    val resultCount: Int,
    val searchedAt: Long = System.currentTimeMillis()
)

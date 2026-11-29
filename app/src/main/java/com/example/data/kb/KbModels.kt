package com.example.data.kb

enum class FtsSupportStatus {
    SUPPORTED,
    UNSUPPORTED_EXTERNAL_OR_CONTENTLESS,
    NO_FTS5
}

enum class KbSchemaMode {
    FULL_CHUNKS,
    SEGMENTS_ONLY,
    GENERIC_FTS
}

data class KbInspectionResult(
    val ftsTableName: String?,
    val ftsStatus: FtsSupportStatus,
    val ftsStatusDetail: String,
    val schemaMode: KbSchemaMode,
    val videosCount: Int,
    val segmentsCount: Int,
    val chunksCount: Int,
    val hasVideosTable: Boolean,
    val hasSegmentsTable: Boolean,
    val hasChunksTable: Boolean
)

data class SearchResultSegment(
    val kbId: String,
    val kbName: String,
    val segmentId: String,
    val chunkId: String?,
    val videoId: String,
    val videoTitle: String,
    val textOriginal: String,
    val startTimestampRaw: String,
    val startSeconds: Long?,
    val youtubeUrl: String,
    val score: Double, // Lower BM25 is better; for RRF/Dense higher is better (normalized into rankOrder)
    val scoreBadge: String,
    val isGenericRow: Boolean = false
) {
    val savedKey: String get() = "$kbId::$segmentId"
}

data class VideoSummary(
    val kbId: String,
    val kbName: String,
    val videoId: String,
    val title: String,
    val youtubeUrl: String,
    val segmentCount: Int
)

data class KbSearchResponse(
    val results: List<SearchResultSegment>,
    val hasMore: Boolean,
    val unsupportedWarning: String? = null
)

data class ImportProgress(
    val isImporting: Boolean = false,
    val stageLabel: String = "",
    val fraction: Float = 0f,
    val detail: String = "",
    val error: String? = null
)

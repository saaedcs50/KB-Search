package com.example.data.kb

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.core.ArabicNormalizer
import com.example.core.CsvJsonlUtils
import com.example.data.db.KnowledgeBaseEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Queries any external SQLite knowledge base using Jetpack's `BundledSQLiteDriver` (which compiles
 * SQLite with FTS5 + bm25() directly into the APK, independent of OEM Android SQLite builds).
 *
 * Strictly read-only on imported KB files. Never alters `text_original` and never invents end timestamps.
 */
class KbSqliteEngine(
    private val driver: SQLiteDriver = BundledSQLiteDriver()
) {

    private inline fun <T> withConnection(filePath: String, block: (SQLiteConnection) -> T): T {
        val conn = driver.open(filePath)
        return try {
            block(conn)
        } finally {
            runCatching { conn.close() }
        }
    }

    private inline fun <T> SQLiteConnection.useStatement(
        sql: String,
        block: (SQLiteStatement) -> T
    ): T {
        val stmt = prepare(sql)
        return try {
            block(stmt)
        } finally {
            runCatching { stmt.close() }
        }
    }

    private fun SQLiteStatement.getTextOrEmpty(index: Int): String =
        if (isNull(index)) "" else getText(index)

    private fun getTableColumns(conn: SQLiteConnection, tableName: String): List<String> {
        val cols = mutableListOf<String>()
        conn.useStatement("PRAGMA table_info(${quoteIdent(tableName)})") { stmt ->
            while (stmt.step()) {
                val name = stmt.getTextOrEmpty(1)
                if (name.isNotBlank()) cols.add(name)
            }
        }
        return cols
    }

    private fun countTableRows(conn: SQLiteConnection, tableName: String): Int {
        return runCatching {
            conn.useStatement("SELECT COUNT(*) FROM ${quoteIdent(tableName)}") { stmt ->
                if (stmt.step()) stmt.getLong(0).toInt() else 0
            }
        }.getOrDefault(0)
    }

    private fun quoteIdent(ident: String): String = "\"${ident.replace("\"", "\"\"")}\""

    private fun pickColumn(columns: List<String>, candidates: List<String>): String? {
        val lowerMap = columns.associateBy { it.lowercase(Locale.US) }
        for (c in candidates) {
            lowerMap[c.lowercase(Locale.US)]?.let { return it }
        }
        return null
    }

    /**
     * Auto-detects FTS5 virtual tables, validates stored-content vs external/contentless storage,
     * and inspects optional tables (`videos`, `segments`, `retrieval_chunks`).
     */
    suspend fun inspectDatabase(filePath: String): KbInspectionResult = withContext(Dispatchers.IO) {
        withConnection(filePath) { conn ->
            val tables = mutableMapOf<String, String>()
            conn.useStatement("SELECT name, COALESCE(sql, '') FROM sqlite_master WHERE type='table'") { stmt ->
                while (stmt.step()) {
                    val name = stmt.getTextOrEmpty(0)
                    val sql = stmt.getTextOrEmpty(1)
                    if (!name.startsWith("sqlite_")) {
                        tables[name] = sql
                    }
                }
            }

            // Detect all FTS5 virtual tables
            val ftsTables = tables.entries.filter { (_, sql) ->
                sql.lowercase(Locale.US).contains("using fts5")
            }

            // Prefer chunks_fts, then segments_fts, then first FTS5 table
            val selectedFts = ftsTables.firstOrNull { it.key.equals("chunks_fts", ignoreCase = true) }
                ?: ftsTables.firstOrNull { it.key.equals("segments_fts", ignoreCase = true) }
                ?: ftsTables.firstOrNull()

            val ftsStatus: FtsSupportStatus
            val ftsDetail: String
            if (selectedFts == null) {
                ftsStatus = FtsSupportStatus.NO_FTS5
                ftsDetail = "No FTS5 virtual table found in database."
            } else {
                val ddlLower = selectedFts.value.lowercase(Locale.US)
                // Detect external-content (content='table' or content=table) or contentless (content='')
                val hasExternalOrContentless = Regex("""\bcontent\s*=""").containsMatchIn(ddlLower)
                if (hasExternalOrContentless) {
                    ftsStatus = FtsSupportStatus.UNSUPPORTED_EXTERNAL_OR_CONTENTLESS
                    ftsDetail = "FTS5 table '${selectedFts.key}' uses external or contentless storage (content=...), which is unsupported."
                } else {
                    ftsStatus = FtsSupportStatus.SUPPORTED
                    ftsDetail = "Stored-content FTS5 table '${selectedFts.key}' ready."
                }
            }

            val videosTable = tables.keys.firstOrNull { it.equals("videos", ignoreCase = true) }
            val segmentsTable = tables.keys.firstOrNull { it.equals("segments", ignoreCase = true) }
            val chunksTable = tables.keys.firstOrNull { it.equals("retrieval_chunks", ignoreCase = true) }

            val videosCount = videosTable?.let { countTableRows(conn, it) } ?: 0
            val segmentsCount = segmentsTable?.let { countTableRows(conn, it) } ?: 0
            val chunksCount = chunksTable?.let { countTableRows(conn, it) }
                ?: selectedFts?.takeIf { ftsStatus == FtsSupportStatus.SUPPORTED }
                    ?.let { countTableRows(conn, it.key) }
                ?: 0

            val schemaMode = when {
                selectedFts != null && selectedFts.key.equals("chunks_fts", ignoreCase = true) &&
                    chunksTable != null && segmentsTable != null -> KbSchemaMode.FULL_CHUNKS
                segmentsTable != null -> KbSchemaMode.SEGMENTS_ONLY
                else -> KbSchemaMode.GENERIC_FTS
            }

            KbInspectionResult(
                ftsTableName = selectedFts?.key,
                ftsStatus = ftsStatus,
                ftsStatusDetail = ftsDetail,
                schemaMode = schemaMode,
                videosCount = videosCount,
                segmentsCount = segmentsCount,
                chunksCount = chunksCount,
                hasVideosTable = videosTable != null,
                hasSegmentsTable = segmentsTable != null,
                hasChunksTable = chunksTable != null
            )
        }
    }

    /**
     * Searches a single KB with FTS5 + BM25, expanding matched chunks into deduplicated original
     * segments while preserving exact unmodified text and exact start timestamps.
     */
    suspend fun searchSingleKb(
        kb: KnowledgeBaseEntity,
        parsedQuery: ArabicNormalizer.ParsedQuery,
        rawOperator: ArabicNormalizer.SearchOperator,
        limit: Int,
        offset: Int
    ): KbSearchResponse = withContext(Dispatchers.IO) {
        if (!File(kb.filePath).exists()) {
            return@withContext KbSearchResponse(emptyList(), false)
        }
        if (kb.ftsStatus == FtsSupportStatus.UNSUPPORTED_EXTERNAL_OR_CONTENTLESS.name) {
            return@withContext KbSearchResponse(
                results = emptyList(),
                hasMore = false,
                unsupportedWarning = "${kb.name}: Unsupported FTS5 external/contentless table (${kb.ftsTableName})."
            )
        }
        val ftsTable = kb.ftsTableName ?: return@withContext KbSearchResponse(
            results = emptyList(),
            hasMore = false,
            unsupportedWarning = "${kb.name}: No FTS5 virtual table found."
        )
        if (parsedQuery.isEmpty) {
            return@withContext KbSearchResponse(emptyList(), false)
        }

        withConnection(kb.filePath) { conn ->
            val tables = mutableSetOf<String>()
            conn.useStatement("SELECT name FROM sqlite_master WHERE type='table'") { stmt ->
                while (stmt.step()) tables.add(stmt.getTextOrEmpty(0))
            }
            val videosTable = tables.firstOrNull { it.equals("videos", ignoreCase = true) }
            val segmentsTable = tables.firstOrNull { it.equals("segments", ignoreCase = true) }
            val chunksTable = tables.firstOrNull { it.equals("retrieval_chunks", ignoreCase = true) }

            val ftsCols = getTableColumns(conn, ftsTable)
            val neededSegments = offset + limit + 1
            // Fetch enough FTS rows to produce `neededSegments` after expansion & deduplication
            val ftsFetchLimit = (neededSegments * 3).coerceAtLeast(60)

            var ftsHits = queryFtsRows(conn, ftsTable, ftsCols, parsedQuery.normalizedFtsMatch, ftsFetchLimit)

            // Fallback: if the DB's search_text wasn't pre-normalized and normalized query had 0 hits,
            // try matching raw sanitized tokens without mutating the DB.
            if (ftsHits.isEmpty()) {
                val rawFallback = buildRawFallbackFtsMatch(parsedQuery.rawQuery, rawOperator)
                if (rawFallback.isNotBlank() && rawFallback != parsedQuery.normalizedFtsMatch) {
                    ftsHits = queryFtsRows(conn, ftsTable, ftsCols, rawFallback, ftsFetchLimit)
                }
            }

            if (ftsHits.isEmpty()) {
                return@withContext KbSearchResponse(emptyList(), false)
            }

            // Decide expansion strategy:
            // 1) Chunks FTS -> retrieval_chunks -> segments (+ videos)
            // 2) Segments FTS -> segments (+ videos)
            // 3) Generic FTS -> show all text columns directly
            val expanded: List<SearchResultSegment> = when {
                ftsTable.equals("chunks_fts", ignoreCase = true) && segmentsTable != null -> {
                    expandChunkHits(
                        conn = conn,
                        kb = kb,
                        ftsHits = ftsHits,
                        chunksTable = chunksTable,
                        segmentsTable = segmentsTable,
                        videosTable = videosTable
                    )
                }
                segmentsTable != null && ftsCols.any { it.equals("segment_id", ignoreCase = true) } -> {
                    expandSegmentFtsHits(
                        conn = conn,
                        kb = kb,
                        ftsHits = ftsHits,
                        segmentsTable = segmentsTable,
                        videosTable = videosTable
                    )
                }
                else -> {
                    buildGenericFtsResults(kb, ftsHits)
                }
            }

            val page = expanded.drop(offset).take(limit)
            val hasMore = expanded.size > offset + limit
            KbSearchResponse(results = page, hasMore = hasMore)
        }
    }

    internal data class RawFtsRow(
        val rowId: Long,
        val bm25Rank: Double,
        val columns: Map<String, String>
    )

    private fun queryFtsRows(
        conn: SQLiteConnection,
        ftsTable: String,
        ftsCols: List<String>,
        matchExpr: String,
        fetchLimit: Int
    ): List<RawFtsRow> {
        val quotedTable = quoteIdent(ftsTable)
        val colSelect = ftsCols.joinToString(", ") { quoteIdent(it) }
        val sql = "SELECT rowid, bm25($quotedTable) AS _rank, $colSelect FROM $quotedTable WHERE $quotedTable MATCH ? ORDER BY _rank ASC LIMIT ?"
        val rows = mutableListOf<RawFtsRow>()
        runCatching {
            conn.useStatement(sql) { stmt ->
                stmt.bindText(1, matchExpr)
                stmt.bindLong(2, fetchLimit.toLong())
                while (stmt.step()) {
                    val rowId = stmt.getLong(0)
                    val rank = stmt.getDouble(1)
                    val map = LinkedHashMap<String, String>(ftsCols.size)
                    for (i in ftsCols.indices) {
                        map[ftsCols[i]] = stmt.getTextOrEmpty(i + 2)
                    }
                    rows.add(RawFtsRow(rowId, rank, map))
                }
            }
        }
        return rows
    }

    private fun buildRawFallbackFtsMatch(rawQuery: String, operator: ArabicNormalizer.SearchOperator): String {
        val clauses = mutableListOf<String>()
        val regex = Regex("\"([^\"]+)\"|(\\S+)")
        for (m in regex.findAll(rawQuery.trim())) {
            val q = m.groups[1]?.value
            val b = m.groups[2]?.value
            val rawPart = (q ?: b).orEmpty()
            val cleaned = rawPart.replace(Regex("[\"'*^():;,.?!؟،]+"), " ").trim()
            if (cleaned.isNotEmpty()) {
                clauses.add("\"$cleaned\"")
            }
        }
        val op = if (operator == ArabicNormalizer.SearchOperator.AND) " AND " else " OR "
        return clauses.distinct().joinToString(op)
    }

    internal fun expandChunkHits(
        conn: SQLiteConnection,
        kb: KnowledgeBaseEntity,
        ftsHits: List<RawFtsRow>,
        chunksTable: String?,
        segmentsTable: String,
        videosTable: String?
    ): List<SearchResultSegment> {
        val videoTitleMap = loadVideoTitles(conn, videosTable)
        val chunkCols = chunksTable?.let { getTableColumns(conn, it) }.orEmpty()
        val chunkIdCol = pickColumn(chunkCols, listOf("chunk_id", "id"))
        val chunkSegIdsCol = pickColumn(chunkCols, listOf("segment_ids_json", "segment_ids", "segments", "seg_ids"))

        val segCols = getTableColumns(conn, segmentsTable)
        val segIdCol = pickColumn(segCols, listOf("segment_id", "id")) ?: return buildGenericFtsResults(kb, ftsHits)
        val segVideoCol = pickColumn(segCols, listOf("video_id", "vid"))
        val segTextCol = pickColumn(segCols, listOf("text_original", "original_text", "text", "transcript"))
            ?: return buildGenericFtsResults(kb, ftsHits)
        val segStartCol = pickColumn(segCols, listOf("start_seconds", "start_sec", "start_time", "start_timestamp", "start", "timestamp"))
        val segTimestampLabelCol = pickColumn(segCols, listOf("timestamp", "start_timestamp"))
        val segUrlCol = pickColumn(segCols, listOf("youtube_timestamp_url", "youtube_url", "timestamp_url", "url"))

        // Collect all chunk_ids -> segment_ids in rank order
        val chunkToSegIds = LinkedHashMap<String, Pair<RawFtsRow, List<String>>>()
        val allSegIds = LinkedHashSet<String>()

        for (hit in ftsHits) {
            val chunkId = hit.columns.entries
                .firstOrNull { it.key.equals("chunk_id", ignoreCase = true) }?.value
                ?.takeIf { it.isNotBlank() }
                ?: hit.rowId.toString()

            var segIds = hit.columns.entries
                .firstOrNull {
                    it.key.equals("segment_ids_json", ignoreCase = true) ||
                        it.key.equals("segment_ids", ignoreCase = true) ||
                        it.key.equals("segments", ignoreCase = true) ||
                        it.key.equals("seg_ids", ignoreCase = true)
                }?.value
                ?.let { CsvJsonlUtils.parseStringList(it) }
                .orEmpty()

            if (segIds.isEmpty() && chunksTable != null && chunkIdCol != null && chunkSegIdsCol != null) {
                val sql = "SELECT ${quoteIdent(chunkSegIdsCol)} FROM ${quoteIdent(chunksTable)} WHERE ${quoteIdent(chunkIdCol)} = ? LIMIT 1"
                conn.useStatement(sql) { stmt ->
                    stmt.bindText(1, chunkId)
                    if (stmt.step()) {
                        segIds = CsvJsonlUtils.parseStringList(stmt.getTextOrEmpty(0))
                    }
                }
            }

            if (segIds.isNotEmpty()) {
                chunkToSegIds[chunkId] = hit to segIds
                allSegIds.addAll(segIds)
            }
        }

        if (allSegIds.isEmpty()) {
            return buildGenericFtsResults(kb, ftsHits)
        }

        val segmentRows = fetchSegmentsByIds(
            conn = conn,
            segmentsTable = segmentsTable,
            segIdCol = segIdCol,
            segVideoCol = segVideoCol,
            segTextCol = segTextCol,
            segStartCol = segStartCol,
            segTimestampLabelCol = segTimestampLabelCol,
            segUrlCol = segUrlCol,
            ids = allSegIds.toList()
        )

        val deduped = LinkedHashMap<String, SearchResultSegment>()
        for ((chunkId, pair) in chunkToSegIds) {
            val (hit, segIds) = pair
            for (sid in segIds) {
                if (deduped.containsKey(sid)) continue
                val seg = segmentRows[sid] ?: continue
                val vidTitle = videoTitleMap[seg.videoId].orEmpty().ifBlank { seg.videoId }
                deduped[sid] = SearchResultSegment(
                    kbId = kb.id,
                    kbName = kb.name,
                    segmentId = seg.segmentId,
                    chunkId = chunkId,
                    videoId = seg.videoId,
                    videoTitle = vidTitle,
                    textOriginal = seg.textOriginal,
                    startTimestampRaw = seg.startTimestampRaw,
                    startSeconds = seg.startSeconds,
                    youtubeUrl = seg.youtubeUrl,
                    score = hit.bm25Rank,
                    scoreBadge = String.format(Locale.US, "BM25 %.2f", -hit.bm25Rank)
                )
            }
        }
        return deduped.values.toList()
    }

    private fun expandSegmentFtsHits(
        conn: SQLiteConnection,
        kb: KnowledgeBaseEntity,
        ftsHits: List<RawFtsRow>,
        segmentsTable: String,
        videosTable: String?
    ): List<SearchResultSegment> {
        val videoTitleMap = loadVideoTitles(conn, videosTable)
        val segCols = getTableColumns(conn, segmentsTable)
        val segIdCol = pickColumn(segCols, listOf("segment_id", "id")) ?: return buildGenericFtsResults(kb, ftsHits)
        val segVideoCol = pickColumn(segCols, listOf("video_id", "vid"))
        val segTextCol = pickColumn(segCols, listOf("text_original", "original_text", "text", "transcript"))
            ?: return buildGenericFtsResults(kb, ftsHits)
        val segStartCol = pickColumn(segCols, listOf("start_seconds", "start_sec", "start_time", "start_timestamp", "start", "timestamp"))
        val segTimestampLabelCol = pickColumn(segCols, listOf("timestamp", "start_timestamp"))
        val segUrlCol = pickColumn(segCols, listOf("youtube_timestamp_url", "youtube_url", "timestamp_url", "url"))

        val ids = ftsHits.mapNotNull { hit ->
            hit.columns.entries.firstOrNull { it.key.equals("segment_id", ignoreCase = true) }?.value
                ?.takeIf { it.isNotBlank() }
        }.distinct()

        val segmentRows = fetchSegmentsByIds(
            conn = conn,
            segmentsTable = segmentsTable,
            segIdCol = segIdCol,
            segVideoCol = segVideoCol,
            segTextCol = segTextCol,
            segStartCol = segStartCol,
            segTimestampLabelCol = segTimestampLabelCol,
            segUrlCol = segUrlCol,
            ids = ids
        )

        val deduped = LinkedHashMap<String, SearchResultSegment>()
        for (hit in ftsHits) {
            val sid = hit.columns.entries.firstOrNull { it.key.equals("segment_id", ignoreCase = true) }?.value ?: continue
            if (deduped.containsKey(sid)) continue
            val seg = segmentRows[sid] ?: continue
            val vidTitle = videoTitleMap[seg.videoId].orEmpty().ifBlank { seg.videoId }
            deduped[sid] = SearchResultSegment(
                kbId = kb.id,
                kbName = kb.name,
                segmentId = seg.segmentId,
                chunkId = null,
                videoId = seg.videoId,
                videoTitle = vidTitle,
                textOriginal = seg.textOriginal,
                startTimestampRaw = seg.startTimestampRaw,
                startSeconds = seg.startSeconds,
                youtubeUrl = seg.youtubeUrl,
                score = hit.bm25Rank,
                scoreBadge = String.format(Locale.US, "BM25 %.2f", -hit.bm25Rank)
            )
        }
        return deduped.values.toList()
    }

    private fun buildGenericFtsResults(
        kb: KnowledgeBaseEntity,
        ftsHits: List<RawFtsRow>
    ): List<SearchResultSegment> {
        return ftsHits.map { hit ->
            val combinedText = hit.columns.entries
                .filter { it.value.isNotBlank() }
                .joinToString("\n") { (col, value) -> "$col: $value" }
            SearchResultSegment(
                kbId = kb.id,
                kbName = kb.name,
                segmentId = "row_${hit.rowId}",
                chunkId = null,
                videoId = "",
                videoTitle = kb.ftsTableName ?: kb.name,
                textOriginal = combinedText,
                startTimestampRaw = "",
                startSeconds = null,
                youtubeUrl = "",
                score = hit.bm25Rank,
                scoreBadge = String.format(Locale.US, "BM25 %.2f", -hit.bm25Rank),
                isGenericRow = true
            )
        }
    }

    private data class RawSegmentRow(
        val segmentId: String,
        val videoId: String,
        val textOriginal: String,
        val startTimestampRaw: String,
        val startSeconds: Long?,
        val youtubeUrl: String
    )

    private fun fetchSegmentsByIds(
        conn: SQLiteConnection,
        segmentsTable: String,
        segIdCol: String,
        segVideoCol: String?,
        segTextCol: String,
        segStartCol: String?,
        segTimestampLabelCol: String?,
        segUrlCol: String?,
        ids: List<String>
    ): Map<String, RawSegmentRow> {
        if (ids.isEmpty()) return emptyMap()
        val result = HashMap<String, RawSegmentRow>(ids.size)
        val selectCols = buildList {
            add(quoteIdent(segIdCol))
            add(if (segVideoCol != null) quoteIdent(segVideoCol) else "''")
            add(quoteIdent(segTextCol))
            add(if (segStartCol != null) "CAST(${quoteIdent(segStartCol)} AS TEXT)" else "''")
            add(if (segUrlCol != null) quoteIdent(segUrlCol) else "''")
            add(if (segTimestampLabelCol != null) "CAST(${quoteIdent(segTimestampLabelCol)} AS TEXT)" else "''")
        }.joinToString(", ")

        // Batch in chunks of 200 to stay well below SQLite's bind parameter limit
        for (batch in ids.chunked(200)) {
            val placeholders = batch.joinToString(",") { "?" }
            val sql = "SELECT $selectCols FROM ${quoteIdent(segmentsTable)} WHERE ${quoteIdent(segIdCol)} IN ($placeholders)"
            conn.useStatement(sql) { stmt ->
                batch.forEachIndexed { idx, id -> stmt.bindText(idx + 1, id) }
                while (stmt.step()) {
                    val sid = stmt.getTextOrEmpty(0)
                    val vid = stmt.getTextOrEmpty(1)
                    val txt = stmt.getTextOrEmpty(2)
                    val rawStart = stmt.getTextOrEmpty(3)
                    val url = stmt.getTextOrEmpty(4)
                    val explicitTs = stmt.getTextOrEmpty(5).trim()
                    val sec = CsvJsonlUtils.parseStartSeconds(rawStart)
                        ?: CsvJsonlUtils.parseStartSeconds(explicitTs)
                    val displayTs = explicitTs.ifBlank {
                        CsvJsonlUtils.formatStartTimestamp(rawStart, sec)
                    }
                    result[sid] = RawSegmentRow(
                        segmentId = sid,
                        videoId = vid,
                        textOriginal = txt,
                        startTimestampRaw = displayTs,
                        startSeconds = sec,
                        youtubeUrl = url
                    )
                }
            }
        }
        return result
    }

    private fun loadVideoTitles(conn: SQLiteConnection, videosTable: String?): Map<String, String> {
        if (videosTable == null) return emptyMap()
        val cols = getTableColumns(conn, videosTable)
        val idCol = pickColumn(cols, listOf("video_id", "id")) ?: return emptyMap()
        val titleCol = pickColumn(cols, listOf("title", "video_title", "name")) ?: return emptyMap()
        val map = HashMap<String, String>()
        runCatching {
            conn.useStatement("SELECT ${quoteIdent(idCol)}, ${quoteIdent(titleCol)} FROM ${quoteIdent(videosTable)}") { stmt ->
                while (stmt.step()) {
                    map[stmt.getTextOrEmpty(0)] = stmt.getTextOrEmpty(1)
                }
            }
        }
        return map
    }

    /**
     * Lists all videos in a KB with exact segment counts.
     */
    suspend fun listVideos(kb: KnowledgeBaseEntity): List<VideoSummary> = withContext(Dispatchers.IO) {
        if (!File(kb.filePath).exists()) return@withContext emptyList()
        withConnection(kb.filePath) { conn ->
            val tables = mutableSetOf<String>()
            conn.useStatement("SELECT name FROM sqlite_master WHERE type='table'") { stmt ->
                while (stmt.step()) tables.add(stmt.getTextOrEmpty(0))
            }
            val videosTable = tables.firstOrNull { it.equals("videos", ignoreCase = true) } ?: return@withContext emptyList()
            val segmentsTable = tables.firstOrNull { it.equals("segments", ignoreCase = true) }

            val vCols = getTableColumns(conn, videosTable)
            val vIdCol = pickColumn(vCols, listOf("video_id", "id")) ?: return@withContext emptyList()
            val vTitleCol = pickColumn(vCols, listOf("title", "video_title", "name")) ?: vIdCol
            val vUrlCol = pickColumn(vCols, listOf("youtube_url", "url", "video_url"))

            val segCounts = HashMap<String, Int>()
            if (segmentsTable != null) {
                val sCols = getTableColumns(conn, segmentsTable)
                val sVidCol = pickColumn(sCols, listOf("video_id", "vid"))
                if (sVidCol != null) {
                    runCatching {
                        conn.useStatement("SELECT ${quoteIdent(sVidCol)}, COUNT(*) FROM ${quoteIdent(segmentsTable)} GROUP BY ${quoteIdent(sVidCol)}") { stmt ->
                            while (stmt.step()) {
                                segCounts[stmt.getTextOrEmpty(0)] = stmt.getLong(1).toInt()
                            }
                        }
                    }
                }
            }

            val list = mutableListOf<VideoSummary>()
            val urlExpr = if (vUrlCol != null) quoteIdent(vUrlCol) else "''"
            conn.useStatement("SELECT ${quoteIdent(vIdCol)}, ${quoteIdent(vTitleCol)}, $urlExpr FROM ${quoteIdent(videosTable)}") { stmt ->
                while (stmt.step()) {
                    val vid = stmt.getTextOrEmpty(0)
                    list.add(
                        VideoSummary(
                            kbId = kb.id,
                            kbName = kb.name,
                            videoId = vid,
                            title = stmt.getTextOrEmpty(1).ifBlank { vid },
                            youtubeUrl = stmt.getTextOrEmpty(2),
                            segmentCount = segCounts[vid] ?: 0
                        )
                    )
                }
            }
            list
        }
    }

    /**
     * Reads all segments of a video in chronological order without altering text or fabricating end timestamps.
     */
    suspend fun getVideoSegments(kb: KnowledgeBaseEntity, video: VideoSummary): List<SearchResultSegment> =
        withContext(Dispatchers.IO) {
            if (!File(kb.filePath).exists()) return@withContext emptyList()
            withConnection(kb.filePath) { conn ->
                val tables = mutableSetOf<String>()
                conn.useStatement("SELECT name FROM sqlite_master WHERE type='table'") { stmt ->
                    while (stmt.step()) tables.add(stmt.getTextOrEmpty(0))
                }
                val segmentsTable = tables.firstOrNull { it.equals("segments", ignoreCase = true) }
                    ?: return@withContext emptyList()

                val segCols = getTableColumns(conn, segmentsTable)
                val segIdCol = pickColumn(segCols, listOf("segment_id", "id")) ?: return@withContext emptyList()
                val segVideoCol = pickColumn(segCols, listOf("video_id", "vid")) ?: return@withContext emptyList()
                val segTextCol = pickColumn(segCols, listOf("text_original", "original_text", "text", "transcript"))
                    ?: return@withContext emptyList()
                val segStartCol = pickColumn(segCols, listOf("start_seconds", "start_sec", "start_time", "start_timestamp", "start", "timestamp"))
                val segTimestampLabelCol = pickColumn(segCols, listOf("timestamp", "start_timestamp"))
                val segUrlCol = pickColumn(segCols, listOf("youtube_timestamp_url", "youtube_url", "timestamp_url", "url"))

                val startExpr = if (segStartCol != null) "CAST(${quoteIdent(segStartCol)} AS TEXT)" else "''"
                val urlExpr = if (segUrlCol != null) quoteIdent(segUrlCol) else "''"
                val tsLabelExpr = if (segTimestampLabelCol != null) "CAST(${quoteIdent(segTimestampLabelCol)} AS TEXT)" else "''"
                val orderExpr = if (segStartCol != null) "ORDER BY CAST(${quoteIdent(segStartCol)} AS REAL) ASC" else ""

                val sql = """
                    SELECT ${quoteIdent(segIdCol)}, ${quoteIdent(segTextCol)}, $startExpr, $urlExpr, $tsLabelExpr
                    FROM ${quoteIdent(segmentsTable)}
                    WHERE ${quoteIdent(segVideoCol)} = ?
                    $orderExpr
                """.trimIndent()

                val items = mutableListOf<SearchResultSegment>()
                conn.useStatement(sql) { stmt ->
                    stmt.bindText(1, video.videoId)
                    while (stmt.step()) {
                        val rawStart = stmt.getTextOrEmpty(2)
                        val explicitTs = stmt.getTextOrEmpty(4).trim()
                        val sec = CsvJsonlUtils.parseStartSeconds(rawStart)
                            ?: CsvJsonlUtils.parseStartSeconds(explicitTs)
                        val displayTs = explicitTs.ifBlank {
                            CsvJsonlUtils.formatStartTimestamp(rawStart, sec)
                        }
                        items.add(
                            SearchResultSegment(
                                kbId = kb.id,
                                kbName = kb.name,
                                segmentId = stmt.getTextOrEmpty(0),
                                chunkId = null,
                                videoId = video.videoId,
                                videoTitle = video.title,
                                textOriginal = stmt.getTextOrEmpty(1),
                                startTimestampRaw = displayTs,
                                startSeconds = sec,
                                youtubeUrl = stmt.getTextOrEmpty(3),
                                score = 0.0,
                                scoreBadge = ""
                            )
                        )
                    }
                }
                items
            }
        }

    /**
     * Resolves specific `segment_id`s across one or more KBs (used by Topic Review Mode & Dense search).
     */
    suspend fun resolveSegmentsAcrossKbs(
        kbs: List<KnowledgeBaseEntity>,
        segmentIds: List<String>
    ): Map<String, SearchResultSegment> = withContext(Dispatchers.IO) {
        if (segmentIds.isEmpty()) return@withContext emptyMap()
        val found = LinkedHashMap<String, SearchResultSegment>()
        for (kb in kbs) {
            if (!File(kb.filePath).exists()) continue
            val remaining = segmentIds.filter { !found.containsKey(it) }
            if (remaining.isEmpty()) break
            runCatching {
                withConnection(kb.filePath) { conn ->
                    val tables = mutableSetOf<String>()
                    conn.useStatement("SELECT name FROM sqlite_master WHERE type='table'") { stmt ->
                        while (stmt.step()) tables.add(stmt.getTextOrEmpty(0))
                    }
                    val segmentsTable = tables.firstOrNull { it.equals("segments", ignoreCase = true) } ?: return@withConnection
                    val videosTable = tables.firstOrNull { it.equals("videos", ignoreCase = true) }
                    val videoTitles = loadVideoTitles(conn, videosTable)

                    val segCols = getTableColumns(conn, segmentsTable)
                    val segIdCol = pickColumn(segCols, listOf("segment_id", "id")) ?: return@withConnection
                    val segVideoCol = pickColumn(segCols, listOf("video_id", "vid"))
                    val segTextCol = pickColumn(segCols, listOf("text_original", "original_text", "text", "transcript")) ?: return@withConnection
                    val segStartCol = pickColumn(segCols, listOf("start_seconds", "start_sec", "start_time", "start_timestamp", "start", "timestamp"))
                    val segTimestampLabelCol = pickColumn(segCols, listOf("timestamp", "start_timestamp"))
                    val segUrlCol = pickColumn(segCols, listOf("youtube_timestamp_url", "youtube_url", "timestamp_url", "url"))

                    val rows = fetchSegmentsByIds(conn, segmentsTable, segIdCol, segVideoCol, segTextCol, segStartCol, segTimestampLabelCol, segUrlCol, remaining)
                    for ((sid, raw) in rows) {
                        found[sid] = SearchResultSegment(
                            kbId = kb.id,
                            kbName = kb.name,
                            segmentId = raw.segmentId,
                            chunkId = null,
                            videoId = raw.videoId,
                            videoTitle = videoTitles[raw.videoId].orEmpty().ifBlank { raw.videoId },
                            textOriginal = raw.textOriginal,
                            startTimestampRaw = raw.startTimestampRaw,
                            startSeconds = raw.startSeconds,
                            youtubeUrl = raw.youtubeUrl,
                            score = 0.0,
                            scoreBadge = ""
                        )
                    }
                }
            }
        }
        found
    }

    /**
     * Expands a ranked list of `(chunkId, denseScore)` hits from Dense/RRF search into deduplicated original segments.
     */
    suspend fun expandChunkIdsToSegments(
        kb: KnowledgeBaseEntity,
        rankedChunks: List<Pair<String, Double>>,
        badgePrefix: String
    ): List<SearchResultSegment> = withContext(Dispatchers.IO) {
        if (!File(kb.filePath).exists() || rankedChunks.isEmpty()) return@withContext emptyList()
        withConnection(kb.filePath) { conn ->
            val tables = mutableSetOf<String>()
            conn.useStatement("SELECT name FROM sqlite_master WHERE type='table'") { stmt ->
                while (stmt.step()) tables.add(stmt.getTextOrEmpty(0))
            }
            val videosTable = tables.firstOrNull { it.equals("videos", ignoreCase = true) }
            val segmentsTable = tables.firstOrNull { it.equals("segments", ignoreCase = true) } ?: return@withContext emptyList()
            val chunksTable = tables.firstOrNull { it.equals("retrieval_chunks", ignoreCase = true) } ?: return@withContext emptyList()

            val videoTitles = loadVideoTitles(conn, videosTable)
            val cCols = getTableColumns(conn, chunksTable)
            val cIdCol = pickColumn(cCols, listOf("chunk_id", "id")) ?: return@withContext emptyList()
            val cSegIdsCol = pickColumn(cCols, listOf("segment_ids_json", "segment_ids", "segments", "seg_ids")) ?: return@withContext emptyList()

            val sCols = getTableColumns(conn, segmentsTable)
            val sIdCol = pickColumn(sCols, listOf("segment_id", "id")) ?: return@withContext emptyList()
            val sVidCol = pickColumn(sCols, listOf("video_id", "vid"))
            val sTxtCol = pickColumn(sCols, listOf("text_original", "original_text", "text", "transcript")) ?: return@withContext emptyList()
            val sStartCol = pickColumn(sCols, listOf("start_seconds", "start_sec", "start_time", "start_timestamp", "start", "timestamp"))
            val sTimestampLabelCol = pickColumn(sCols, listOf("timestamp", "start_timestamp"))
            val sUrlCol = pickColumn(sCols, listOf("youtube_timestamp_url", "youtube_url", "timestamp_url", "url"))

            val chunkSegMap = LinkedHashMap<String, Pair<Double, List<String>>>()
            val allSegIds = LinkedHashSet<String>()
            for ((chunkId, score) in rankedChunks) {
                conn.useStatement("SELECT ${quoteIdent(cSegIdsCol)} FROM ${quoteIdent(chunksTable)} WHERE ${quoteIdent(cIdCol)} = ? LIMIT 1") { stmt ->
                    stmt.bindText(1, chunkId)
                    if (stmt.step()) {
                        val sids = CsvJsonlUtils.parseStringList(stmt.getTextOrEmpty(0))
                        if (sids.isNotEmpty()) {
                            chunkSegMap[chunkId] = score to sids
                            allSegIds.addAll(sids)
                        }
                    }
                }
            }

            val segRows = fetchSegmentsByIds(conn, segmentsTable, sIdCol, sVidCol, sTxtCol, sStartCol, sTimestampLabelCol, sUrlCol, allSegIds.toList())
            val deduped = LinkedHashMap<String, SearchResultSegment>()
            for ((chunkId, pair) in chunkSegMap) {
                val (score, sids) = pair
                for (sid in sids) {
                    if (deduped.containsKey(sid)) continue
                    val seg = segRows[sid] ?: continue
                    deduped[sid] = SearchResultSegment(
                        kbId = kb.id,
                        kbName = kb.name,
                        segmentId = seg.segmentId,
                        chunkId = chunkId,
                        videoId = seg.videoId,
                        videoTitle = videoTitles[seg.videoId].orEmpty().ifBlank { seg.videoId },
                        textOriginal = seg.textOriginal,
                        startTimestampRaw = seg.startTimestampRaw,
                        startSeconds = seg.startSeconds,
                        youtubeUrl = seg.youtubeUrl,
                        score = score,
                        scoreBadge = String.format(Locale.US, "%s %.3f", badgePrefix, score)
                    )
                }
            }
            deduped.values.toList()
        }
    }
}

package com.example.data.review

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.CsvJsonlUtils
import com.example.data.db.GoldSetRowEntity
import com.example.data.db.GoldSetSessionEntity
import com.example.data.db.TopicReviewItemEntity
import com.example.data.db.TopicReviewSessionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale

data class ImportedTopicSession(
    val session: TopicReviewSessionEntity,
    val items: List<TopicReviewItemEntity>
)

data class ImportedGoldSetSession(
    val session: GoldSetSessionEntity,
    val rows: List<GoldSetRowEntity>
)

class ReviewImporter(private val context: Context) {

    suspend fun importTopics(uri: Uri): Result<ImportedTopicSession> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = getFileName(uri)
            val isCsv = fileName.lowercase(Locale.US).endsWith(".csv")
            val items = mutableListOf<TopicReviewItemEntity>()

            context.contentResolver.openInputStream(uri)?.use { input ->
                val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8))
                if (isCsv) {
                    val table = CsvJsonlUtils.parseCsv(reader)
                    val h = table.headers.withIndex().associate { it.value.lowercase(Locale.US) to it.index }
                    fun cell(row: List<String>, vararg keys: String): String {
                        for (k in keys) {
                            h[k]?.let { idx ->
                                val v = row.getOrNull(idx).orEmpty()
                                if (v.isNotEmpty()) return v
                            }
                        }
                        return ""
                    }
                    table.rows.forEachIndexed { idx, row ->
                        val topicId = cell(row, "topic_id", "id").ifBlank { "topic_${idx + 1}" }
                        val title = cell(row, "title", "topic_title", "name")
                        val coreQ = cell(row, "core_question", "question")
                        val mainIdea = cell(row, "main_idea", "summary", "idea")
                        val hook = cell(row, "hook", "opening_hook")
                        val status = cell(row, "status", "review_status").ifBlank { "needs review" }
                        val citedRaw = cell(row, "cited_segment_ids", "segment_ids", "citations", "cited_segments")
                        val decision = cell(row, "decision")
                        val note = cell(row, "note", "reviewer_note")

                        val citedIds = CsvJsonlUtils.parseStringList(citedRaw)
                        items.add(
                            TopicReviewItemEntity(
                                sessionId = 0,
                                rowIndex = idx,
                                topicId = topicId,
                                title = title,
                                coreQuestion = coreQ,
                                mainIdea = mainIdea,
                                hook = hook,
                                sourceStatus = status,
                                citedSegmentIdsJson = CsvJsonlUtils.stringListToJson(citedIds),
                                decision = decision,
                                reviewerNote = note
                            )
                        )
                    }
                } else {
                    // JSONL (or JSON array)
                    val content = reader.readText().trim()
                    val objects = mutableListOf<JSONObject>()
                    if (content.startsWith("[")) {
                        val arr = JSONArray(content)
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { objects.add(it) }
                        }
                    } else {
                        for (line in content.lineSequence()) {
                            val trimmed = line.trim()
                            if (trimmed.isNotEmpty()) {
                                CsvJsonlUtils.parseJsonObjectSafely(trimmed)?.let { objects.add(it) }
                            }
                        }
                    }

                    objects.forEachIndexed { idx, obj ->
                        val topicId = obj.optString("topic_id").ifBlank { obj.optString("id") }.ifBlank { "topic_${idx + 1}" }
                        val title = obj.optString("title").ifBlank { obj.optString("topic_title") }
                        val coreQ = obj.optString("core_question").ifBlank { obj.optString("question") }
                        val mainIdea = obj.optString("main_idea").ifBlank { obj.optString("summary") }
                        val hook = obj.optString("hook").ifBlank { obj.optString("opening_hook") }
                        val status = obj.optString("status").ifBlank { obj.optString("review_status") }.ifBlank { "needs review" }

                        val citedIds = mutableListOf<String>()
                        var citedInline = ""
                        val citedAny = obj.opt("cited_segments") ?: obj.opt("citations") ?: obj.opt("segment_ids") ?: obj.opt("cited_segment_ids")
                        when (citedAny) {
                            is JSONArray -> {
                                val inlineObjs = JSONArray()
                                for (i in 0 until citedAny.length()) {
                                    val el = citedAny.get(i)
                                    if (el is String && el.isNotBlank()) {
                                        citedIds.add(el.trim())
                                    } else if (el is JSONObject) {
                                        val sid = el.optString("segment_id").ifBlank { el.optString("id") }
                                        if (sid.isNotBlank()) citedIds.add(sid)
                                        inlineObjs.put(el)
                                    }
                                }
                                if (inlineObjs.length() > 0) citedInline = inlineObjs.toString()
                            }
                            is String -> citedIds.addAll(CsvJsonlUtils.parseStringList(citedAny))
                        }

                        items.add(
                            TopicReviewItemEntity(
                                sessionId = 0,
                                rowIndex = idx,
                                topicId = topicId,
                                title = title,
                                coreQuestion = coreQ,
                                mainIdea = mainIdea,
                                hook = hook,
                                sourceStatus = status,
                                citedSegmentIdsJson = CsvJsonlUtils.stringListToJson(citedIds.distinct()),
                                citedInlineJson = citedInline,
                                decision = obj.optString("decision"),
                                reviewerNote = obj.optString("reviewer_note").ifBlank { obj.optString("note") }
                            )
                        )
                    }
                }
            } ?: throw IllegalStateException("Cannot open file")

            require(items.isNotEmpty()) { "لم يتم العثور على موضوعات صالحة في الملف." }
            ImportedTopicSession(
                session = TopicReviewSessionEntity(fileName = fileName, totalCount = items.size),
                items = items
            )
        }
    }

    suspend fun importGoldSetCsv(uri: Uri): Result<ImportedGoldSetSession> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = getFileName(uri)
            val table = context.contentResolver.openInputStream(uri)?.use { input ->
                CsvJsonlUtils.parseCsv(BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)))
            } ?: throw IllegalStateException("Cannot open CSV file")

            require(table.headers.isNotEmpty() && table.rows.isNotEmpty()) {
                "ملف CSV فارغ أو غير صالح."
            }

            val headers = table.headers.toMutableList()
            val lowerHeaders = headers.map { it.lowercase(Locale.US) }

            fun findCol(vararg candidates: String): Int {
                for (c in candidates) {
                    val idx = lowerHeaders.indexOfFirst { it == c }
                    if (idx >= 0) return idx
                }
                for (c in candidates) {
                    val idx = lowerHeaders.indexOfFirst { it.contains(c) }
                    if (idx >= 0) return idx
                }
                return -1
            }

            val qCol = findCol("question", "query", "q_text", "user_question")
            val segIdCol = findCol("segment_id", "seg_id", "candidate_segment_id", "id")
            val textCol = findCol("text_original", "segment_text", "candidate_text", "text", "snippet")
            val vidCol = findCol("video_title", "lesson_title", "title", "video_id")
            val tsCol = findCol("start_timestamp", "timestamp", "start_sec", "start_time")
            val urlCol = findCol("youtube_timestamp_url", "youtube_url", "url", "link")
            var scoreCol = findCol("relevance", "grade", "score", "label", "judgment", "rating", "human_score")

            // If CSV has no score/relevance column yet, append one so exported CSV keeps all original columns + ratings
            val appendedScoreCol = scoreCol < 0
            if (appendedScoreCol) {
                headers.add("relevance")
                scoreCol = headers.lastIndex
            }

            val rows = table.rows.mapIndexed { idx, rawRow ->
                val padded = rawRow.toMutableList()
                while (padded.size < headers.size) padded.add("")
                val rawJson = JSONArray().apply { padded.forEach { put(it) } }.toString()
                val rawTs = if (tsCol >= 0) padded.getOrNull(tsCol).orEmpty() else ""
                val sec = CsvJsonlUtils.parseStartSeconds(rawTs)
                val existingScore = padded.getOrNull(scoreCol).orEmpty().trim()
                val normalizedScore = if (existingScore in setOf("0", "1", "2")) existingScore else ""

                GoldSetRowEntity(
                    sessionId = 0,
                    rowIndex = idx,
                    rawColumnsJson = rawJson,
                    question = if (qCol >= 0) padded.getOrNull(qCol).orEmpty() else padded.firstOrNull().orEmpty(),
                    segmentId = if (segIdCol >= 0) padded.getOrNull(segIdCol).orEmpty() else "row_${idx + 1}",
                    segmentText = if (textCol >= 0) padded.getOrNull(textCol).orEmpty() else padded.joinToString(" | "),
                    videoTitle = if (vidCol >= 0) padded.getOrNull(vidCol).orEmpty() else "",
                    startTimestamp = CsvJsonlUtils.formatStartTimestamp(rawTs, sec),
                    youtubeUrl = if (urlCol >= 0) padded.getOrNull(urlCol).orEmpty() else "",
                    score = normalizedScore
                )
            }

            ImportedGoldSetSession(
                session = GoldSetSessionEntity(
                    fileName = fileName,
                    headersJson = CsvJsonlUtils.stringListToJson(headers),
                    scoreColumnIndex = scoreCol,
                    totalCount = rows.size
                ),
                rows = rows
            )
        }
    }

    private fun getFileName(uri: Uri): String {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "import.csv"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx) ?: name
                }
            }
        }
        return name
    }
}

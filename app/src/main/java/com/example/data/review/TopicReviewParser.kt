package com.example.data.review

import com.example.core.CsvJsonlUtils
import com.example.data.db.TopicReviewItemEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.StringReader
import java.util.Locale

/**
 * Parses the current Seerah Closeout JSONL/CSV schema and legacy topic-review exports.
 * Topic wording and citation payloads are retained verbatim.
 */
object TopicReviewParser {
    fun parse(fileName: String, content: String): List<TopicReviewItemEntity> =
        if (fileName.lowercase(Locale.US).endsWith(".csv")) parseCsv(content) else parseJson(content)

    private fun parseCsv(content: String): List<TopicReviewItemEntity> {
        val table = CsvJsonlUtils.parseCsv(StringReader(content))
        if (table.headers.isEmpty()) return emptyList()
        val headerIndex = table.headers.withIndex().associate {
            it.value.trim().removePrefix("\uFEFF").lowercase(Locale.US) to it.index
        }
        fun cell(row: List<String>, vararg names: String): String {
            for (name in names) {
                val idx = headerIndex[name.lowercase(Locale.US)] ?: continue
                val value = row.getOrNull(idx).orEmpty()
                if (value.isNotBlank()) return value
            }
            return ""
        }
        return table.rows.mapIndexedNotNull { index, row ->
            val topicId = cell(row, "topic_id", "id").ifBlank { "topic_" + (index + 1) }
            val title = cell(row, "title", "topic_title", "name")
            if (topicId.isBlank() && title.isBlank()) return@mapIndexedNotNull null
            val ids = CsvJsonlUtils.parseStringList(
                cell(row, "unique_segment_ids", "cited_segment_ids", "segment_ids", "citations", "cited_segments")
            ).distinct()
            TopicReviewItemEntity(
                sessionId = 0,
                rowIndex = index,
                topicId = topicId,
                title = title,
                coreQuestion = cell(row, "core_question", "question"),
                mainIdea = cell(row, "main_idea", "summary", "idea"),
                hook = cell(row, "hook", "opening_hook"),
                sourceStatus = normalizeStatus(cell(row, "auto_status", "status", "review_status")),
                citedSegmentIdsJson = CsvJsonlUtils.stringListToJson(ids),
                decision = normalizeDecision(cell(row, "human_decision", "decision")),
                reviewerNote = cell(row, "human_note", "note", "reviewer_note"),
                scope = normalizeScope(cell(row, "scope")),
                cluster = cell(row, "cluster").toIntOrNull() ?: -1,
                statusReason = cell(row, "status_reason"),
                lowConfidence = parseBoolean(cell(row, "low_confidence")),
                possibleDuplicateWithJson = CsvJsonlUtils.stringListToJson(
                    CsvJsonlUtils.parseStringList(cell(row, "possible_duplicate_with"))
                ),
                editorialAngle = cell(row, "editorial_angle"),
                reelValue = cell(row, "reel_value")
            )
        }
    }

    private fun parseJson(content: String): List<TopicReviewItemEntity> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()
        val objects = mutableListOf<JSONObject>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(objects::add)
        } else {
            trimmed.lineSequence().forEach { line ->
                val item = line.trim()
                if (item.isNotEmpty()) CsvJsonlUtils.parseJsonObjectSafely(item)?.let(objects::add)
            }
        }
        return objects.mapIndexed { index, obj ->
            val topicId = firstText(obj, "topic_id", "id").ifBlank { "topic_" + (index + 1) }
            val ids = linkedSetOf<String>()
            val inline = JSONArray()
            collectIds(obj.opt("unique_segment_ids"), ids, inline)
            collectReferenceObjects(obj.opt("references"), ids, inline)
            if (ids.isEmpty()) {
                collectIds(firstValue(obj, "cited_segments", "citations", "segment_ids", "cited_segment_ids"), ids, inline)
            }
            TopicReviewItemEntity(
                sessionId = 0,
                rowIndex = index,
                topicId = topicId,
                title = firstText(obj, "title", "topic_title", "name"),
                coreQuestion = firstText(obj, "core_question", "question"),
                mainIdea = firstText(obj, "main_idea", "summary", "idea"),
                hook = firstText(obj, "hook", "opening_hook"),
                sourceStatus = normalizeStatus(firstText(obj, "auto_status", "status", "review_status")),
                citedSegmentIdsJson = CsvJsonlUtils.stringListToJson(ids.toList()),
                citedInlineJson = if (inline.length() > 0) inline.toString() else "",
                decision = normalizeDecision(firstText(obj, "human_decision", "decision")),
                reviewerNote = firstText(obj, "human_note", "reviewer_note", "note"),
                scope = normalizeScope(firstText(obj, "scope")),
                cluster = firstText(obj, "cluster").toIntOrNull() ?: -1,
                statusReason = firstText(obj, "status_reason"),
                lowConfidence = obj.optBoolean("low_confidence", false),
                possibleDuplicateWithJson = CsvJsonlUtils.stringListToJson(readStringList(obj.opt("possible_duplicate_with"))),
                editorialAngle = firstText(obj, "editorial_angle"),
                reelValue = firstText(obj, "reel_value")
            )
        }
    }

    private fun collectReferenceObjects(value: Any?, ids: MutableSet<String>, inline: JSONArray) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) {
                when (val entry = value.opt(i)) {
                    is JSONObject -> {
                        val id = firstText(entry, "segment_id", "id")
                        if (id.isNotBlank()) ids.add(id)
                        inline.put(entry)
                    }
                    is String -> if (entry.isNotBlank()) ids.add(entry.trim())
                }
            }
            is JSONObject -> {
                val id = firstText(value, "segment_id", "id")
                if (id.isNotBlank()) ids.add(id)
                inline.put(value)
            }
        }
    }

    private fun collectIds(value: Any?, ids: MutableSet<String>, inline: JSONArray) {
        when (value) {
            is JSONArray -> collectReferenceObjects(value, ids, inline)
            is JSONObject -> collectReferenceObjects(value, ids, inline)
            is String -> ids.addAll(CsvJsonlUtils.parseStringList(value))
        }
    }

    private fun readStringList(value: Any?): List<String> = when (value) {
        is JSONArray -> buildList {
            for (i in 0 until value.length()) {
                when (val entry = value.opt(i)) {
                    is String -> if (entry.isNotBlank()) add(entry.trim())
                    is JSONObject -> {
                        val id = firstText(entry, "topic_id", "id")
                        if (id.isNotBlank()) add(id)
                    }
                }
            }
        }
        is String -> CsvJsonlUtils.parseStringList(value)
        else -> emptyList()
    }

    private fun firstValue(obj: JSONObject, vararg names: String): Any? {
        for (name in names) {
            val value = obj.opt(name)
            if (value != null && value != JSONObject.NULL) return value
        }
        return null
    }

    private fun firstText(obj: JSONObject, vararg names: String): String {
        for (name in names) {
            val value = obj.opt(name)
            if (value == null || value == JSONObject.NULL) continue
            val text = value.toString()
            if (text.isNotBlank()) return text
        }
        return ""
    }

    private fun normalizeStatus(value: String): String = when (value.trim().lowercase(Locale.US)) {
        "ready" -> "ready"
        "needs_review", "needs review", "needs-review" -> "needs_review"
        "rejected", "reject" -> "rejected"
        else -> value.ifBlank { "needs_review" }
    }

    private fun normalizeScope(value: String): String = value.trim().lowercase(Locale.US).ifBlank { "seerah" }

    private fun normalizeDecision(value: String): String = when (value.trim().lowercase(Locale.US)) {
        "approve", "approved", "accept", "اعتماد الموضوع كما هو" -> "approve"
        "needs_edit", "needs edit", "edit", "needs revision", "يحتاج تعديلًا / تضييق الفكرة" -> "needs_edit"
        "reject", "rejected", "رفض الموضوع" -> "reject"
        else -> value
    }

    private fun parseBoolean(value: String): Boolean =
        value.trim().lowercase(Locale.US) in setOf("true", "1", "yes", "y")
}

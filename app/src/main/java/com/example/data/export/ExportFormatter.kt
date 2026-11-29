package com.example.data.export

import com.example.core.CsvJsonlUtils
import com.example.data.db.GoldSetRowEntity
import com.example.data.db.GoldSetSessionEntity
import com.example.data.db.SavedSegmentEntity
import com.example.data.db.ScriptItemEntity
import com.example.data.db.TopicReviewItemEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Formats Favorites, Notes, Collections, Script Outlines, Topic Review Decisions, and Gold-Set CSV
 * exports while preserving exact `segment_id`, video title, start timestamp, and YouTube URL.
 */
object ExportFormatter {

    fun savedSegmentsToMarkdown(title: String, items: List<SavedSegmentEntity>): String {
        val sb = StringBuilder()
        sb.append("# ").append(title).append("\n\n")
        for (item in items) {
            sb.append("## ").append(item.videoTitle)
            if (item.startTimestampRaw.isNotBlank()) {
                sb.append(" (").append(item.startTimestampRaw).append(")")
            }
            sb.append("\n")
            sb.append("- **segment_id**: `").append(item.segmentId).append("`\n")
            if (item.kbName.isNotBlank()) {
                sb.append("- **series**: ").append(item.kbName).append("\n")
            }
            if (item.startTimestampRaw.isNotBlank()) {
                sb.append("- **timestamp**: ").append(item.startTimestampRaw).append("\n")
            }
            if (item.youtubeUrl.isNotBlank()) {
                sb.append("- **youtube_link**: ").append(item.youtubeUrl).append("\n")
            }
            sb.append("\n> ").append(item.textOriginal.replace("\n", "\n> ")).append("\n\n")
            if (item.note.isNotBlank()) {
                sb.append("**Note:** ").append(item.note).append("\n\n")
            }
            sb.append("---\n\n")
        }
        return sb.toString()
    }

    fun savedSegmentsToCsv(items: List<SavedSegmentEntity>): String {
        val sb = StringBuilder()
        sb.append(
            CsvJsonlUtils.writeCsvLine(
                listOf(
                    "segment_id",
                    "series",
                    "video_id",
                    "video_title",
                    "start_timestamp",
                    "youtube_timestamp_url",
                    "text_original",
                    "note"
                )
            )
        ).append("\n")
        for (item in items) {
            sb.append(
                CsvJsonlUtils.writeCsvLine(
                    listOf(
                        item.segmentId,
                        item.kbName,
                        item.videoId,
                        item.videoTitle,
                        item.startTimestampRaw,
                        item.youtubeUrl,
                        item.textOriginal,
                        item.note
                    )
                )
            ).append("\n")
        }
        return sb.toString()
    }

    fun savedSegmentsToJson(title: String, items: List<SavedSegmentEntity>): String {
        val root = JSONObject()
        root.put("title", title)
        val arr = JSONArray()
        for (item in items) {
            val o = JSONObject()
            o.put("segment_id", item.segmentId)
            o.put("series", item.kbName)
            o.put("video_id", item.videoId)
            o.put("video_title", item.videoTitle)
            o.put("start_timestamp", item.startTimestampRaw)
            o.put("youtube_timestamp_url", item.youtubeUrl)
            o.put("text_original", item.textOriginal)
            o.put("note", item.note)
            arr.put(o)
        }
        root.put("items", arr)
        return root.toString(2)
    }

    /**
     * Round-trippable Topic Review export retaining scope, auto-status and cited Segment IDs.
     */
    fun topicDecisionsToCsv(items: List<TopicReviewItemEntity>): String {
        val sb = StringBuilder()
        val headers = listOf(
            "topic_id", "cluster", "title", "auto_status", "status_reason", "scope",
            "low_confidence", "possible_duplicate_with", "editorial_angle", "reel_value",
            "unique_segment_ids", "human_decision", "human_note"
        )
        sb.append(CsvJsonlUtils.writeCsvLine(headers)).append("\n")
        for (item in items) {
            val ids = CsvJsonlUtils.jsonToStringList(item.citedSegmentIdsJson)
            sb.append(
                CsvJsonlUtils.writeCsvLine(
                    listOf(
                        item.topicId,
                        item.cluster.toString(),
                        item.title,
                        item.sourceStatus,
                        item.statusReason,
                        item.scope,
                        item.lowConfidence.toString(),
                        item.possibleDuplicateWithJson,
                        item.editorialAngle,
                        item.reelValue,
                        CsvJsonlUtils.stringListToJson(ids),
                        item.decision,
                        item.reviewerNote
                    )
                )
            ).append("\n")
        }
        return sb.toString()
    }

    /**
     * Gold-Set Review export: preserves exact original columns and order, updating only the score column.
     */
    fun goldSetToCsv(session: GoldSetSessionEntity, rows: List<GoldSetRowEntity>): String {
        val headers = CsvJsonlUtils.jsonToStringList(session.headersJson)
        val sb = StringBuilder()
        sb.append(CsvJsonlUtils.writeCsvLine(headers)).append("\n")
        for (row in rows) {
            val cells = runCatching {
                val arr = JSONArray(row.rawColumnsJson)
                MutableList(maxOf(headers.size, arr.length())) { idx ->
                    if (idx < arr.length()) arr.optString(idx) else ""
                }
            }.getOrElse { MutableList(headers.size) { "" } }

            if (session.scoreColumnIndex in cells.indices) {
                cells[session.scoreColumnIndex] = row.score
            }
            sb.append(CsvJsonlUtils.writeCsvLine(cells.take(headers.size))).append("\n")
        }
        return sb.toString()
    }

    /**
     * Script Outline export (pure assembly with exact citations, zero AI).
     */
    fun scriptOutlineToMarkdown(items: List<ScriptItemEntity>): String {
        val sb = StringBuilder()
        sb.append("# Script Outline\n\n")
        for (item in items) {
            if (item.itemType == "SECTION") {
                sb.append("## ").append(item.sectionTitle.ifBlank { "Section" }).append("\n\n")
                if (item.bridgeNote.isNotBlank()) {
                    sb.append(item.bridgeNote).append("\n\n")
                }
            } else {
                if (item.sectionTitle.isNotBlank()) {
                    sb.append("### ").append(item.sectionTitle).append("\n")
                }
                if (item.bridgeNote.isNotBlank()) {
                    sb.append(item.bridgeNote).append("\n\n")
                }
                sb.append("> ").append(item.textOriginal.replace("\n", "\n> ")).append("\n\n")
                sb.append("- Citation: `").append(item.segmentId).append("` • ")
                    .append(item.videoTitle)
                if (item.startTimestampDisplay.isNotBlank()) {
                    sb.append(" @ ").append(item.startTimestampDisplay)
                }
                if (item.youtubeUrl.isNotBlank()) {
                    sb.append(" — ").append(item.youtubeUrl)
                }
                sb.append("\n\n")
            }
        }
        return sb.toString()
    }

    fun scriptOutlineToJson(items: List<ScriptItemEntity>): String {
        val arr = JSONArray()
        for (item in items) {
            val o = JSONObject()
            o.put("type", item.itemType)
            o.put("section_title", item.sectionTitle)
            o.put("bridge_note", item.bridgeNote)
            if (item.itemType == "SEGMENT") {
                o.put("segment_id", item.segmentId)
                o.put("series", item.kbName)
                o.put("video_title", item.videoTitle)
                o.put("start_timestamp", item.startTimestampDisplay)
                o.put("youtube_timestamp_url", item.youtubeUrl)
                o.put("text_original", item.textOriginal)
            }
            arr.put(o)
        }
        return JSONObject().put("outline", arr).toString(2)
    }
}

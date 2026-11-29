package com.example

import com.example.core.CsvJsonlUtils
import com.example.data.review.TopicReviewParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TopicReviewParserTest {
    @Test
    fun parsesCloseoutJsonlAndKeepsFullReferenceFallback() {
        val reference = JSONObject()
            .put("segment_id", "vid_0001")
            .put("video_id", "vid")
            .put("video_title", "درس السيرة")
            .put("timestamp", "00:03:01")
            .put("youtube_timestamp_url", "https://www.youtube.com/watch?v=vid&t=181s")
            .put("quote_original", "النص الأصلي كما هو")
        val row = JSONObject()
            .put("topic_id", "T78_1")
            .put("cluster", 78)
            .put("scope", "seerah")
            .put("auto_status", "ready")
            .put("status_reason", "all structural checks passed")
            .put("low_confidence", false)
            .put("possible_duplicate_with", JSONArray())
            .put("title", "عنوان الموضوع")
            .put("core_question", "السؤال")
            .put("main_idea", "الفكرة")
            .put("hook", "الافتتاحية")
            .put("editorial_angle", "زاوية التحرير")
            .put("reel_value", "قيمة الريل")
            .put("unique_segment_ids", JSONArray().put("vid_0001"))
            .put("references", JSONArray().put(reference))

        val item = TopicReviewParser.parse("topic_review_master.jsonl", row.toString()).single()
        assertEquals("T78_1", item.topicId)
        assertEquals(78, item.cluster)
        assertEquals("seerah", item.scope)
        assertEquals("ready", item.sourceStatus)
        assertEquals(listOf("vid_0001"), CsvJsonlUtils.jsonToStringList(item.citedSegmentIdsJson))
        assertTrue(item.citedInlineJson.contains("quote_original"))
        assertTrue(item.citedInlineJson.contains("00:03:01"))
        assertEquals("زاوية التحرير", item.editorialAngle)
        assertEquals("قيمة الريل", item.reelValue)
    }

    @Test
    fun keepsPoliticalSupplementInSeparateScope() {
        val row = JSONObject()
            .put("topic_id", "T64_1")
            .put("cluster", 64)
            .put("scope", "supplemental_political")
            .put("auto_status", "needs_review")
            .put("unique_segment_ids", JSONArray().put("political_0001"))
        val item = TopicReviewParser.parse("supplemental_topics.jsonl", row.toString()).single()
        assertEquals("supplemental_political", item.scope)
        assertEquals("needs_review", item.sourceStatus)
        assertEquals(listOf("political_0001"), CsvJsonlUtils.jsonToStringList(item.citedSegmentIdsJson))
    }

    @Test
    fun importsCloseoutCsvHeadersAndHumanDecisions() {
        val headers = listOf(
            "topic_id", "cluster", "title", "auto_status", "status_reason", "scope",
            "low_confidence", "possible_duplicate_with", "supporting_chunk_ids",
            "unique_segment_ids", "video_ids", "reference_count", "human_decision", "human_note"
        )
        val row = listOf(
            "T64_2", "64", "موضوع سياسي", "needs_review", "supplemental source",
            "supplemental_political", "true", """["T64_1"]""", """["chunk_1"]""",
            """["seg_1","seg_2"]""", """["political_video"]""", "2", "needs_edit", "يحتاج تضييق"
        )
        val csv = CsvJsonlUtils.writeCsvLine(headers) + "\n" + CsvJsonlUtils.writeCsvLine(row)
        val item = TopicReviewParser.parse("review_decisions.csv", csv).single()
        assertEquals("T64_2", item.topicId)
        assertEquals(64, item.cluster)
        assertEquals("supplemental_political", item.scope)
        assertEquals("needs_review", item.sourceStatus)
        assertTrue(item.lowConfidence)
        assertEquals(listOf("T64_1"), CsvJsonlUtils.jsonToStringList(item.possibleDuplicateWithJson))
        assertEquals(listOf("seg_1", "seg_2"), CsvJsonlUtils.jsonToStringList(item.citedSegmentIdsJson))
        assertEquals("needs_edit", item.decision)
        assertEquals("يحتاج تضييق", item.reviewerNote)
    }

    @Test
    fun remainsCompatibleWithLegacyCitedSegments() {
        val row = JSONObject()
            .put("topic_id", "legacy_1")
            .put("status", "NEEDS REVIEW")
            .put("cited_segments", JSONArray().put("seg_legacy"))
        val item = TopicReviewParser.parse("legacy.jsonl", row.toString()).single()
        assertEquals("needs_review", item.sourceStatus)
        assertEquals(listOf("seg_legacy"), CsvJsonlUtils.jsonToStringList(item.citedSegmentIdsJson))
        assertFalse(item.scope == "supplemental_political")
    }
}

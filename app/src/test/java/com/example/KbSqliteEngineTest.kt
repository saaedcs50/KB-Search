package com.example

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import com.example.data.db.KnowledgeBaseEntity
import com.example.data.kb.FtsSupportStatus
import com.example.data.kb.KbSchemaMode
import com.example.data.kb.KbSqliteEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KbSqliteEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createRealSchemaTestDb(): Triple<String, AndroidSQLiteDriver, KnowledgeBaseEntity> {
        val dbFile = tempFolder.newFile("real_schema_kb.sqlite")
        val driver = AndroidSQLiteDriver()
        val conn = driver.open(dbFile.absolutePath)
        try {
            conn.execSQL(
                """
                CREATE TABLE videos (
                    video_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    youtube_url TEXT
                )
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE TABLE segments (
                    segment_id TEXT PRIMARY KEY,
                    video_id TEXT NOT NULL,
                    start_seconds REAL NOT NULL,
                    timestamp TEXT NOT NULL,
                    text_original TEXT NOT NULL,
                    youtube_timestamp_url TEXT NOT NULL
                )
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE TABLE retrieval_chunks (
                    chunk_id TEXT PRIMARY KEY,
                    video_id TEXT NOT NULL,
                    segment_ids_json TEXT NOT NULL,
                    search_text TEXT NOT NULL
                )
                """.trimIndent()
            )

            conn.execSQL(
                """
                INSERT INTO videos(video_id, title, youtube_url)
                VALUES ('v1', 'الدرس ١: الهجرة النبوية', 'https://www.youtube.com/watch?v=abc123')
                """.trimIndent()
            )
            conn.execSQL(
                """
                INSERT INTO segments(segment_id, video_id, start_seconds, timestamp, text_original, youtube_timestamp_url)
                VALUES
                  ('seg_1', 'v1', 75.0, '01:15', 'الهجرة النبوية من مَكَّةَ إلى المدينة كانت خطة مدروسة.', 'https://www.youtube.com/watch?v=abc123&t=75s'),
                  ('seg_2', 'v1', 140.0, '02:20', 'سيدنا أبو بكر الصديق جهَّز الراحلتين قبلها بشهور.', 'https://www.youtube.com/watch?v=abc123&t=140s'),
                  ('seg_3', 'v1', 210.0, '03:30', 'غار ثور كان جنوب مكة للتمويه على قريش.', 'https://www.youtube.com/watch?v=abc123&t=210s')
                """.trimIndent()
            )
            // Chunk 1 and Chunk 2 overlap on seg_2 to verify deduplication by segment_id
            conn.execSQL(
                """
                INSERT INTO retrieval_chunks(chunk_id, video_id, segment_ids_json, search_text)
                VALUES
                  ('chk_1', 'v1', '["seg_1", "seg_2"]', 'الهجره النبويه من مكه الي المدينه ابو بكر'),
                  ('chk_2', 'v1', '["seg_2", "seg_3"]', 'ابو بكر غار ثور جنوب مكه قريش')
                """.trimIndent()
            )
        } finally {
            conn.close()
        }

        val kb = KnowledgeBaseEntity(
            id = "kb_real",
            name = "سلسلة السيرة",
            filePath = dbFile.absolutePath,
            sizeBytes = dbFile.length(),
            videosCount = 1,
            segmentsCount = 3,
            chunksCount = 2,
            ftsTableName = "chunks_fts",
            ftsStatus = FtsSupportStatus.SUPPORTED.name,
            schemaMode = KbSchemaMode.FULL_CHUNKS.name
        )
        return Triple(dbFile.absolutePath, driver, kb)
    }

    @Test
    fun expandChunkHits_parsesSegmentIdsJsonAndRealSegmentColumns() {
        val (dbPath, driver, kb) = createRealSchemaTestDb()
        val engine = KbSqliteEngine(driver)
        val ftsHits = listOf(
            KbSqliteEngine.RawFtsRow(
                rowId = 1L,
                bm25Rank = -3.45,
                columns = mapOf("chunk_id" to "chk_1", "video_id" to "v1", "search_text" to "مكه")
            ),
            KbSqliteEngine.RawFtsRow(
                rowId = 2L,
                bm25Rank = -2.10,
                columns = mapOf("chunk_id" to "chk_2", "video_id" to "v1", "search_text" to "مكه")
            )
        )

        val conn = driver.open(dbPath)
        val expanded = try {
            engine.expandChunkHits(
                conn = conn,
                kb = kb,
                ftsHits = ftsHits,
                chunksTable = "retrieval_chunks",
                segmentsTable = "segments",
                videosTable = "videos"
            )
        } finally {
            conn.close()
        }

        // chk_1 -> [seg_1, seg_2], chk_2 -> [seg_2, seg_3] => deduplicated in rank order
        assertEquals(listOf("seg_1", "seg_2", "seg_3"), expanded.map { it.segmentId })

        val seg1 = expanded[0]
        assertEquals("الدرس ١: الهجرة النبوية", seg1.videoTitle)
        assertEquals("الهجرة النبوية من مَكَّةَ إلى المدينة كانت خطة مدروسة.", seg1.textOriginal)
        assertEquals("01:15", seg1.startTimestampRaw)
        assertEquals(75L, seg1.startSeconds)
        assertEquals("https://www.youtube.com/watch?v=abc123&t=75s", seg1.youtubeUrl)
    }

    @Test
    fun expandChunkIdsToSegments_parsesSegmentIdsJsonAndDeduplicates() = runTest {
        val (_, driver, kb) = createRealSchemaTestDb()
        val engine = KbSqliteEngine(driver)

        val expanded = engine.expandChunkIdsToSegments(
            kb = kb,
            rankedChunks = listOf("chk_1" to 0.91, "chk_2" to 0.84),
            badgePrefix = "COS"
        )

        assertEquals(listOf("seg_1", "seg_2", "seg_3"), expanded.map { it.segmentId })
        assertEquals("02:20", expanded[1].startTimestampRaw)
        assertEquals(140L, expanded[1].startSeconds)
        assertEquals("https://www.youtube.com/watch?v=abc123&t=140s", expanded[1].youtubeUrl)
        assertTrue(expanded[0].scoreBadge.startsWith("COS"))
    }
}

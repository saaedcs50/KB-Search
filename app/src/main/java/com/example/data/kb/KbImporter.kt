package com.example.data.kb

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.example.core.ArabicNormalizer
import com.example.core.CsvJsonlUtils
import com.example.data.db.KnowledgeBaseEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Handles streaming offline import of:
 * 1) `.sqlite` / `.db` files via Storage Access Framework (SAF)
 * 2) `.zip` containing a `.sqlite` / `.db` file (direct streaming extraction, no manual unzip)
 * 3) `.zip` containing `segments.jsonl`, `retrieval_chunks.jsonl`, and `video_manifest.csv`
 *    (builds SQLite + stored-content FTS5 index right on the phone)
 * 4) Bundled sample Arabic Seerah DB from `assets/sample_seerah_kb.sqlite`
 */
class KbImporter(
    private val context: Context,
    private val engine: KbSqliteEngine
) {
    private val kbDir: File
        get() = File(context.filesDir, "kbs").apply { if (!exists()) mkdirs() }

    private val embeddingsDir: File
        get() = File(context.filesDir, "embeddings").apply { if (!exists()) mkdirs() }

    suspend fun installBundledSampleDb(): KnowledgeBaseEntity = withContext(Dispatchers.IO) {
        val id = "sample_seerah_v1"
        val destFile = File(kbDir, "$id.sqlite")
        context.assets.open("sample_seerah_kb.sqlite").use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 65536)
            }
        }
        val inspection = engine.inspectDatabase(destFile.absolutePath)
        KnowledgeBaseEntity(
            id = id,
            name = "السيرة النبوية (عينة تجريبية)",
            filePath = destFile.absolutePath,
            sizeBytes = destFile.length(),
            videosCount = inspection.videosCount,
            segmentsCount = inspection.segmentsCount,
            chunksCount = inspection.chunksCount,
            ftsTableName = inspection.ftsTableName,
            ftsStatus = inspection.ftsStatus.name,
            schemaMode = inspection.schemaMode.name,
            isSample = true
        )
    }

    suspend fun importFromUri(
        uri: Uri,
        onProgress: (ImportProgress) -> Unit
    ): Result<KnowledgeBaseEntity> = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString().take(12)
        val destFile = File(kbDir, "$id.sqlite")
        try {
            val (displayName, expectedSize) = queryUriMeta(uri)
            val cleanBaseName = displayName
                .substringBeforeLast('.')
                .ifBlank { "Knowledge Base" }

            onProgress(ImportProgress(true, "قراءة الملف...", 0.05f, displayName))

            // Peek magic bytes to determine ZIP ("PK\x03\x04") vs SQLite ("SQLite format 3\0")
            val headerBytes = ByteArray(16)
            val headerLen = context.contentResolver.openInputStream(uri)?.use { it.read(headerBytes) } ?: 0
            val isZip = (headerLen >= 4 && headerBytes[0] == 0x50.toByte() && headerBytes[1] == 0x4B.toByte()) ||
                displayName.lowercase(Locale.US).endsWith(".zip")
            val isSqliteHeader = headerLen >= 15 &&
                String(headerBytes, 0, 15, StandardCharsets.US_ASCII) == "SQLite format 3"

            if (isZip) {
                importFromZipUri(uri, destFile, expectedSize, onProgress)
            } else if (isSqliteHeader ||
                displayName.lowercase(Locale.US).endsWith(".sqlite") ||
                displayName.lowercase(Locale.US).endsWith(".db") ||
                displayName.lowercase(Locale.US).endsWith(".sqlite3")
            ) {
                copyStreamWithProgress(uri, destFile, expectedSize, onProgress)
                if (!verifySqliteMagic(destFile)) {
                    destFile.delete()
                    return@withContext Result.failure(IllegalArgumentException("الملف المختار ليس قاعدة بيانات SQLite صالحة."))
                }
            } else {
                return@withContext Result.failure(IllegalArgumentException("صيغة غير مدعومة. اختر ملف .sqlite أو .db أو .zip"))
            }

            onProgress(ImportProgress(true, "فحص الجداول وفهرس FTS5...", 0.92f, CsvJsonlUtils.formatFileSize(destFile.length())))
            val inspection = engine.inspectDatabase(destFile.absolutePath)

            val kb = KnowledgeBaseEntity(
                id = id,
                name = cleanBaseName,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                videosCount = inspection.videosCount,
                segmentsCount = inspection.segmentsCount,
                chunksCount = inspection.chunksCount,
                ftsTableName = inspection.ftsTableName,
                ftsStatus = inspection.ftsStatus.name,
                schemaMode = inspection.schemaMode.name,
                isSample = false
            )
            onProgress(ImportProgress(isImporting = false, fraction = 1f))
            Result.success(kb)
        } catch (oom: OutOfMemoryError) {
            runCatching { destFile.delete() }
            val msg = "نفدت الذاكرة أثناء استيراد الملف الكبير. أغلق التطبيقات الأخرى وحاول مرة أخرى."
            onProgress(ImportProgress(isImporting = false, error = msg))
            Result.failure(RuntimeException(msg, oom))
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            val msg = t.message ?: "تعذّر استيراد قاعدة البيانات."
            onProgress(ImportProgress(isImporting = false, error = msg))
            Result.failure(t)
        }
    }

    private fun copyStreamWithProgress(
        uri: Uri,
        destFile: File,
        expectedSize: Long,
        onProgress: (ImportProgress) -> Unit
    ) {
        context.contentResolver.openInputStream(uri)?.use { rawIn ->
            BufferedInputStream(rawIn, 65536).use { input ->
                BufferedOutputStream(FileOutputStream(destFile), 65536).use { output ->
                    val buffer = ByteArray(65536)
                    var copied = 0L
                    var lastEmit = 0L
                    var read = input.read(buffer)
                    while (read != -1) {
                        output.write(buffer, 0, read)
                        copied += read
                        if (copied - lastEmit >= 512 * 1024) {
                            lastEmit = copied
                            val frac = if (expectedSize > 0) (copied.toFloat() / expectedSize).coerceIn(0.05f, 0.88f) else 0.5f
                            onProgress(
                                ImportProgress(
                                    isImporting = true,
                                    stageLabel = "نسخ قاعدة البيانات...",
                                    fraction = frac,
                                    detail = CsvJsonlUtils.formatFileSize(copied)
                                )
                            )
                        }
                        read = input.read(buffer)
                    }
                    output.flush()
                }
            }
        } ?: throw IllegalStateException("تعذّر فتح الملف من النظام.")
    }

    private fun importFromZipUri(
        uri: Uri,
        destFile: File,
        expectedSize: Long,
        onProgress: (ImportProgress) -> Unit
    ) {
        // First pass: inspect ZIP entry names safely (Zip Slip guard)
        val entryNames = mutableListOf<String>()
        context.contentResolver.openInputStream(uri)?.use { rawIn ->
            ZipInputStream(BufferedInputStream(rawIn, 65536)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && !entry.name.contains("..") && !entry.name.startsWith("__MACOSX")) {
                        entryNames.add(entry.name)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: throw IllegalStateException("تعذّر قراءة ملف ZIP.")

        val sqliteEntryName = entryNames.firstOrNull { name ->
            val lower = name.lowercase(Locale.US)
            lower.endsWith(".sqlite") || lower.endsWith(".db") || lower.endsWith(".sqlite3")
        }

        if (sqliteEntryName != null) {
            extractSqliteEntryFromZip(uri, sqliteEntryName, destFile, expectedSize, onProgress)
            if (!verifySqliteMagic(destFile)) {
                destFile.delete()
                throw IllegalArgumentException("الملف داخل ZIP ليس قاعدة بيانات SQLite صالحة.")
            }
            return
        }

        // Check for raw series bundle: segments.jsonl + optional retrieval_chunks.jsonl + optional video_manifest.csv
        val hasSegmentsJsonl = entryNames.any { it.lowercase(Locale.US).endsWith("segments.jsonl") }
        if (hasSegmentsJsonl) {
            buildSqliteFromRawSeriesZip(uri, destFile, onProgress)
            return
        }

        throw IllegalArgumentException(
            "لم يتم العثور داخل ملف ZIP على ملف .sqlite/.db ولا على حزمة segments.jsonl لبناء الفهرس."
        )
    }

    private fun extractSqliteEntryFromZip(
        uri: Uri,
        targetEntryName: String,
        destFile: File,
        expectedSize: Long,
        onProgress: (ImportProgress) -> Unit
    ) {
        context.contentResolver.openInputStream(uri)?.use { rawIn ->
            ZipInputStream(BufferedInputStream(rawIn, 65536)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == targetEntryName) {
                        val entrySize = if (entry.size > 0) entry.size else expectedSize
                        BufferedOutputStream(FileOutputStream(destFile), 65536).use { out ->
                            val buffer = ByteArray(65536)
                            var copied = 0L
                            var lastEmit = 0L
                            var read = zis.read(buffer)
                            while (read != -1) {
                                out.write(buffer, 0, read)
                                copied += read
                                if (copied - lastEmit >= 512 * 1024) {
                                    lastEmit = copied
                                    val frac = if (entrySize > 0) (copied.toFloat() / entrySize).coerceIn(0.05f, 0.88f) else 0.5f
                                    onProgress(
                                        ImportProgress(
                                            isImporting = true,
                                            stageLabel = "استخراج قاعدة البيانات من ZIP...",
                                            fraction = frac,
                                            detail = CsvJsonlUtils.formatFileSize(copied)
                                        )
                                    )
                                }
                                read = zis.read(buffer)
                            }
                            out.flush()
                        }
                        return
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        throw IllegalStateException("تعذّر استخراج الملف من ZIP.")
    }

    /**
     * Builds a complete SQLite + stored-content FTS5 (`chunks_fts` and `segments_fts`) KB on-device
     * from a ZIP containing `video_manifest.csv`, `segments.jsonl`, and `retrieval_chunks.jsonl`.
     */
    private fun buildSqliteFromRawSeriesZip(
        uri: Uri,
        destFile: File,
        onProgress: (ImportProgress) -> Unit
    ) {
        if (destFile.exists()) destFile.delete()
        val driver = BundledSQLiteDriver()
        val conn = driver.open(destFile.absolutePath)
        try {
            conn.execSQL("PRAGMA journal_mode=OFF")
            conn.execSQL("PRAGMA synchronous=OFF")
            conn.execSQL(
                """
                CREATE TABLE videos (
                    video_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    channel TEXT,
                    youtube_url TEXT
                )
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE TABLE segments (
                    segment_id TEXT PRIMARY KEY,
                    video_id TEXT NOT NULL,
                    text_original TEXT NOT NULL,
                    start_sec INTEGER,
                    start_timestamp TEXT,
                    youtube_timestamp_url TEXT
                )
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE TABLE retrieval_chunks (
                    chunk_id TEXT PRIMARY KEY,
                    video_id TEXT NOT NULL,
                    segment_ids TEXT NOT NULL,
                    search_text TEXT NOT NULL
                )
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE VIRTUAL TABLE chunks_fts USING fts5(
                    chunk_id UNINDEXED,
                    video_id UNINDEXED,
                    search_text,
                    tokenize='unicode61'
                )
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE VIRTUAL TABLE segments_fts USING fts5(
                    segment_id UNINDEXED,
                    video_id UNINDEXED,
                    search_text,
                    tokenize='unicode61'
                )
                """.trimIndent()
            )

            var hasChunksInserted = false
            val segmentTextCache = HashMap<String, String>()

            // Stream through ZIP entries in order: videos first if possible, then segments, then chunks.
            // Since ZIP entry order is arbitrary, we process in two fast passes:
            // Pass 1: video_manifest.csv + segments.jsonl
            // Pass 2: retrieval_chunks.jsonl
            onProgress(ImportProgress(true, "قراءة الدروس والمقاطع وبناء قاعدة SQLite...", 0.25f, "Pass 1/2"))
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn, 65536)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val lower = entry.name.lowercase(Locale.US)
                        if (!entry.isDirectory && !entry.name.startsWith("__MACOSX")) {
                            when {
                                lower.endsWith("video_manifest.csv") -> {
                                    importVideoManifestCsv(conn, zis)
                                }
                                lower.endsWith("segments.jsonl") -> {
                                    importSegmentsJsonl(conn, zis, segmentTextCache, onProgress)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            onProgress(ImportProgress(true, "بناء فهرس FTS5 للأجزاء...", 0.65f, "Pass 2/2"))
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn, 65536)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val lower = entry.name.lowercase(Locale.US)
                        if (!entry.isDirectory && !entry.name.startsWith("__MACOSX") &&
                            lower.endsWith("retrieval_chunks.jsonl")
                        ) {
                            hasChunksInserted = importChunksJsonl(conn, zis, segmentTextCache, onProgress) > 0
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            // If ZIP had no retrieval_chunks.jsonl, synthesize 1-to-1 chunks from segments so chunks_fts still works
            if (!hasChunksInserted) {
                conn.execSQL("BEGIN TRANSACTION")
                conn.execSQL(
                    """
                    INSERT INTO retrieval_chunks(chunk_id, video_id, segment_ids, search_text)
                    SELECT segment_id, video_id, '["' || segment_id || '"]', search_text FROM segments_fts
                    """.trimIndent()
                )
                conn.execSQL(
                    """
                    INSERT INTO chunks_fts(chunk_id, video_id, search_text)
                    SELECT chunk_id, video_id, search_text FROM retrieval_chunks
                    """.trimIndent()
                )
                conn.execSQL("COMMIT")
            }

            conn.execSQL("CREATE INDEX IF NOT EXISTS idx_segments_video ON segments(video_id)")
            conn.execSQL("CREATE INDEX IF NOT EXISTS idx_chunks_video ON retrieval_chunks(video_id)")
        } finally {
            runCatching { conn.close() }
        }
    }

    private fun importVideoManifestCsv(conn: SQLiteConnection, input: InputStream) {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8))
        val table = CsvJsonlUtils.parseCsv(reader)
        if (table.headers.isEmpty()) return

        val headerIdx = table.headers.withIndex().associate { it.value.lowercase(Locale.US) to it.index }
        val idIdx = headerIdx["video_id"] ?: headerIdx["id"] ?: 0
        val titleIdx = headerIdx["title"] ?: headerIdx["video_title"] ?: headerIdx["name"] ?: 1
        val channelIdx = headerIdx["channel"] ?: headerIdx["series"] ?: -1
        val urlIdx = headerIdx["youtube_url"] ?: headerIdx["url"] ?: headerIdx["video_url"] ?: -1

        conn.execSQL("BEGIN TRANSACTION")
        val stmt = conn.prepare("INSERT OR REPLACE INTO videos(video_id, title, channel, youtube_url) VALUES (?, ?, ?, ?)")
        try {
            for (row in table.rows) {
                val vid = row.getOrNull(idIdx)?.trim().orEmpty()
                if (vid.isEmpty()) continue
                val title = row.getOrNull(titleIdx)?.trim().orEmpty().ifBlank { vid }
                val channel = if (channelIdx >= 0) row.getOrNull(channelIdx)?.trim().orEmpty() else ""
                val url = if (urlIdx >= 0) row.getOrNull(urlIdx)?.trim().orEmpty() else ""
                stmt.bindText(1, vid)
                stmt.bindText(2, title)
                stmt.bindText(3, channel)
                stmt.bindText(4, url)
                stmt.step()
                stmt.reset()
            }
            conn.execSQL("COMMIT")
        } finally {
            stmt.close()
        }
    }

    private fun importSegmentsJsonl(
        conn: SQLiteConnection,
        input: InputStream,
        segmentTextCache: MutableMap<String, String>,
        onProgress: (ImportProgress) -> Unit
    ) {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8))
        val segStmt = conn.prepare(
            "INSERT OR REPLACE INTO segments(segment_id, video_id, text_original, start_sec, start_timestamp, youtube_timestamp_url) VALUES (?, ?, ?, ?, ?, ?)"
        )
        val ftsStmt = conn.prepare(
            "INSERT INTO segments_fts(segment_id, video_id, search_text) VALUES (?, ?, ?)"
        )
        var count = 0
        conn.execSQL("BEGIN TRANSACTION")
        try {
            var line = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) {
                    val obj = CsvJsonlUtils.parseJsonObjectSafely(trimmed)
                    if (obj != null) {
                        val segId = obj.optString("segment_id").ifBlank { obj.optString("id") }
                        val vidId = obj.optString("video_id").ifBlank { obj.optString("vid") }
                        val textOrig = obj.optString("text_original").ifBlank { obj.optString("text") }
                        val rawStart = obj.optString("start_sec")
                            .ifBlank { obj.optString("start_time") }
                            .ifBlank { obj.optString("start_timestamp") }
                            .ifBlank { obj.optString("start") }
                        val startSec = CsvJsonlUtils.parseStartSeconds(rawStart)
                        val ytUrl = obj.optString("youtube_timestamp_url")
                            .ifBlank { obj.optString("youtube_url") }
                            .ifBlank { obj.optString("url") }

                        if (segId.isNotBlank() && textOrig.isNotBlank()) {
                            segStmt.bindText(1, segId)
                            segStmt.bindText(2, vidId)
                            segStmt.bindText(3, textOrig)
                            if (startSec != null) segStmt.bindLong(4, startSec) else segStmt.bindNull(4)
                            segStmt.bindText(5, rawStart)
                            segStmt.bindText(6, ytUrl)
                            segStmt.step()
                            segStmt.reset()

                            val norm = ArabicNormalizer.normalizeForSearch(textOrig)
                            ftsStmt.bindText(1, segId)
                            ftsStmt.bindText(2, vidId)
                            ftsStmt.bindText(3, norm)
                            ftsStmt.step()
                            ftsStmt.reset()

                            if (segmentTextCache.size < 120_000) {
                                segmentTextCache[segId] = textOrig
                            }
                            count++
                            if (count % 500 == 0) {
                                conn.execSQL("COMMIT")
                                conn.execSQL("BEGIN TRANSACTION")
                                onProgress(
                                    ImportProgress(
                                        isImporting = true,
                                        stageLabel = "فهرسة المقاطع...",
                                        fraction = 0.45f,
                                        detail = "$count مقطع"
                                    )
                                )
                            }
                        }
                    }
                }
                line = reader.readLine()
            }
            conn.execSQL("COMMIT")
        } finally {
            segStmt.close()
            ftsStmt.close()
        }
    }

    private fun importChunksJsonl(
        conn: SQLiteConnection,
        input: InputStream,
        segmentTextCache: Map<String, String>,
        onProgress: (ImportProgress) -> Unit
    ): Int {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8))
        val chunkStmt = conn.prepare(
            "INSERT OR REPLACE INTO retrieval_chunks(chunk_id, video_id, segment_ids, search_text) VALUES (?, ?, ?, ?)"
        )
        val ftsStmt = conn.prepare(
            "INSERT INTO chunks_fts(chunk_id, video_id, search_text) VALUES (?, ?, ?)"
        )
        var count = 0
        conn.execSQL("BEGIN TRANSACTION")
        try {
            var line = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) {
                    val obj = CsvJsonlUtils.parseJsonObjectSafely(trimmed)
                    if (obj != null) {
                        val chunkId = obj.optString("chunk_id").ifBlank { obj.optString("id") }
                        val vidId = obj.optString("video_id").ifBlank { obj.optString("vid") }
                        val segIdsList = extractSegIdsFromJson(obj)
                        val segIdsJson = CsvJsonlUtils.stringListToJson(segIdsList)
                        val rawSearch = obj.optString("search_text")
                            .ifBlank { obj.optString("text_original") }
                            .ifBlank { obj.optString("text") }
                            .ifBlank {
                                segIdsList.mapNotNull { segmentTextCache[it] }.joinToString(" ")
                            }
                        val normSearch = ArabicNormalizer.normalizeForSearch(rawSearch)

                        if (chunkId.isNotBlank() && normSearch.isNotBlank()) {
                            chunkStmt.bindText(1, chunkId)
                            chunkStmt.bindText(2, vidId)
                            chunkStmt.bindText(3, segIdsJson)
                            chunkStmt.bindText(4, normSearch)
                            chunkStmt.step()
                            chunkStmt.reset()

                            ftsStmt.bindText(1, chunkId)
                            ftsStmt.bindText(2, vidId)
                            ftsStmt.bindText(3, normSearch)
                            ftsStmt.step()
                            ftsStmt.reset()

                            count++
                            if (count % 500 == 0) {
                                conn.execSQL("COMMIT")
                                conn.execSQL("BEGIN TRANSACTION")
                                onProgress(
                                    ImportProgress(
                                        isImporting = true,
                                        stageLabel = "بناء فهرس chunks_fts...",
                                        fraction = 0.80f,
                                        detail = "$count جزء"
                                    )
                                )
                            }
                        }
                    }
                }
                line = reader.readLine()
            }
            conn.execSQL("COMMIT")
        } finally {
            chunkStmt.close()
            ftsStmt.close()
        }
        return count
    }

    private fun extractSegIdsFromJson(obj: JSONObject): List<String> {
        val raw = obj.opt("segment_ids_json") ?: obj.opt("segment_ids") ?: obj.opt("segments") ?: return emptyList()
        if (raw is JSONArray) {
            return buildList {
                for (i in 0 until raw.length()) {
                    val s = raw.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }
        return CsvJsonlUtils.parseStringList(raw.toString())
    }

    suspend fun copyAuxiliaryFile(uri: Uri, prefix: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (displayName, _) = queryUriMeta(uri)
            val ext = displayName.substringAfterLast('.', "bin").take(8)
            val dest = File(embeddingsDir, "${prefix}_${UUID.randomUUID().toString().take(8)}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out, bufferSize = 65536)
                }
            } ?: throw IllegalStateException("Cannot open file")
            dest.absolutePath
        }
    }

    fun deleteKbFiles(kb: KnowledgeBaseEntity) {
        runCatching { File(kb.filePath).delete() }
        kb.embeddingsPath?.let { runCatching { File(it).delete() } }
        kb.embeddingsMetaPath?.let { runCatching { File(it).delete() } }
    }

    private fun verifySqliteMagic(file: File): Boolean {
        if (!file.exists() || file.length() < 16) return false
        val magic = ByteArray(16)
        file.inputStream().use { it.read(magic) }
        return String(magic, 0, 15, StandardCharsets.US_ASCII) == "SQLite format 3"
    }

    private fun queryUriMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "knowledge_base.sqlite"
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }
}

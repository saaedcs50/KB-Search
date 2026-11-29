package com.example.data.kb

import android.content.Context
import android.net.Uri
import com.example.core.CsvJsonlUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.PriorityQueue
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Future-ready on-device Dense Embeddings Engine (behind feature flag):
 * - Lazily streams NumPy `.npy` float16 (`<f2`) or float32 (`<f4`) matrices from disk via RandomAccessFile
 *   so large matrices never exhaust mobile RAM.
 * - Computes exact cosine similarity top-K from a precomputed query vector (`.npy`/`.json`) or an existing
 *   chunk's stored vector ("Find Similar Chunks").
 * - Implements weighted Reciprocal Rank Fusion (RRF, K = 60) combining FTS5 hits and Dense hits.
 */
class DenseVectorEngine {

    data class NpyHeader(
        val rows: Int,
        val dim: Int,
        val isFloat16: Boolean,
        val dataOffset: Long
    )

    fun readNpyHeader(file: File): NpyHeader {
        RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(6)
            raf.readFully(magic)
            require(
                magic[0] == 0x93.toByte() &&
                    magic[1] == 'N'.code.toByte() &&
                    magic[2] == 'U'.code.toByte() &&
                    magic[3] == 'M'.code.toByte() &&
                    magic[4] == 'P'.code.toByte() &&
                    magic[5] == 'Y'.code.toByte()
            ) { "Invalid .npy file magic header" }

            val major = raf.readUnsignedByte()
            raf.readUnsignedByte() // minor
            val headerLen = if (major == 1) {
                val b0 = raf.readUnsignedByte()
                val b1 = raf.readUnsignedByte()
                b0 or (b1 shl 8)
            } else {
                val b = ByteArray(4)
                raf.readFully(b)
                ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
            }
            val headerBytes = ByteArray(headerLen)
            raf.readFully(headerBytes)
            val headerStr = String(headerBytes, StandardCharsets.US_ASCII)
            val dataOffset = raf.filePointer

            val descrMatch = Regex("'descr'\\s*:\\s*'([^']+)'").find(headerStr)
                ?: throw IllegalArgumentException("Missing dtype descr in .npy header")
            val descr = descrMatch.groupValues[1]
            val isFloat16 = when {
                descr.endsWith("f2") -> true
                descr.endsWith("f4") -> false
                else -> throw IllegalArgumentException("Unsupported .npy dtype '$descr'. Expected float16 (<f2) or float32 (<f4).")
            }

            val shapeMatch = Regex("'shape'\\s*:\\s*\\(([^)]+)\\)").find(headerStr)
                ?: throw IllegalArgumentException("Missing shape in .npy header")
            val dims = shapeMatch.groupValues[1]
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }

            val (rows, dim) = when (dims.size) {
                1 -> 1 to dims[0]
                2 -> dims[0] to dims[1]
                else -> throw IllegalArgumentException("Expected 1D or 2D .npy array, found shape=$dims")
            }

            return NpyHeader(rows = rows, dim = dim, isFloat16 = isFloat16, dataOffset = dataOffset)
        }
    }

    /**
     * Reads chunk_id list aligned row-by-row with the `.npy` matrix.
     * Supports `.json` (array of strings or objects with chunk_id), `.jsonl`, or `.csv`.
     */
    suspend fun loadChunkMetadataIds(metaFile: File): List<String> = withContext(Dispatchers.IO) {
        val nameLower = metaFile.name.lowercase()
        when {
            nameLower.endsWith(".json") -> {
                val text = metaFile.readText(StandardCharsets.UTF_8).trim()
                val arr = JSONArray(text)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val el = arr.get(i)
                        if (el is String) add(el)
                        else if (el is org.json.JSONObject) {
                            add(el.optString("chunk_id").ifBlank { el.optString("id") })
                        }
                    }
                }
            }
            nameLower.endsWith(".csv") -> {
                FileReader(metaFile).use { reader ->
                    val table = CsvJsonlUtils.parseCsv(reader)
                    val colIdx = table.headers.indexOfFirst {
                        it.equals("chunk_id", true) || it.equals("id", true)
                    }.coerceAtLeast(0)
                    table.rows.map { it.getOrNull(colIdx).orEmpty().trim() }
                }
            }
            else -> {
                // JSONL or plain one-id-per-line
                BufferedReader(FileReader(metaFile)).use { br ->
                    buildList {
                        var line = br.readLine()
                        while (line != null) {
                            val t = line.trim()
                            if (t.isNotEmpty()) {
                                val obj = CsvJsonlUtils.parseJsonObjectSafely(t)
                                if (obj != null) {
                                    add(obj.optString("chunk_id").ifBlank { obj.optString("id") })
                                } else {
                                    add(t)
                                }
                            }
                            line = br.readLine()
                        }
                    }
                }
            }
        }
    }

    /**
     * Loads a precomputed query vector from a `.npy` (1D or 1xD) or `.json` (`[0.12, -0.04, ...]`) URI.
     */
    suspend fun loadQueryVector(context: Context, uri: Uri): FloatArray = withContext(Dispatchers.IO) {
        val tmp = File.createTempFile("qvec_", ".tmp", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            } ?: throw IllegalStateException("Cannot open query vector file")

            val firstByte = tmp.inputStream().use { it.read() }
            if (firstByte == 0x93) {
                val header = readNpyHeader(tmp)
                readRowVector(tmp, header, 0)
            } else {
                val text = tmp.readText(StandardCharsets.UTF_8).trim()
                val arr = JSONArray(text)
                FloatArray(arr.length()) { i -> arr.getDouble(i).toFloat() }
            }
        } finally {
            runCatching { tmp.delete() }
        }
    }

    /**
     * Lazily reads a single chunk vector by its `chunk_id` without loading the full matrix.
     */
    suspend fun loadVectorForChunk(
        npyFile: File,
        metaFile: File,
        chunkId: String
    ): FloatArray? = withContext(Dispatchers.IO) {
        val ids = loadChunkMetadataIds(metaFile)
        val rowIndex = ids.indexOf(chunkId)
        if (rowIndex < 0) return@withContext null
        val header = readNpyHeader(npyFile)
        if (rowIndex >= header.rows) return@withContext null
        readRowVector(npyFile, header, rowIndex)
    }

    private fun readRowVector(npyFile: File, header: NpyHeader, rowIndex: Int): FloatArray {
        val elemBytes = if (header.isFloat16) 2 else 4
        val rowBytes = header.dim * elemBytes
        val buf = ByteArray(rowBytes)
        RandomAccessFile(npyFile, "r").use { raf ->
            raf.seek(header.dataOffset + rowIndex.toLong() * rowBytes.toLong())
            raf.readFully(buf)
        }
        return decodeRow(buf, 0, header.dim, header.isFloat16)
    }

    /**
     * Lazily scans the `.npy` embeddings file in batches of 256 rows and returns Top-K `(chunkId, cosineSim)`.
     */
    suspend fun searchTopK(
        npyFile: File,
        metaFile: File,
        queryVector: FloatArray,
        topK: Int = 30
    ): List<Pair<String, Double>> = withContext(Dispatchers.IO) {
        val ids = loadChunkMetadataIds(metaFile)
        val header = readNpyHeader(npyFile)
        require(queryVector.size == header.dim) {
            "Query vector dimension (${queryVector.size}) does not match embeddings dimension (${header.dim})."
        }

        val qNorm = l2Norm(queryVector)
        if (qNorm <= 1e-12f) return@withContext emptyList()

        val elemBytes = if (header.isFloat16) 2 else 4
        val rowBytes = header.dim * elemBytes
        val batchRows = 256
        val batchBuf = ByteArray(batchRows * rowBytes)
        val totalRows = minOf(header.rows, ids.size)

        val minHeap = PriorityQueue<Pair<String, Double>>(topK + 1, compareBy { it.second })

        RandomAccessFile(npyFile, "r").use { raf ->
            raf.seek(header.dataOffset)
            var rowIdx = 0
            while (rowIdx < totalRows) {
                val count = minOf(batchRows, totalRows - rowIdx)
                val bytesToRead = count * rowBytes
                raf.readFully(batchBuf, 0, bytesToRead)

                for (r in 0 until count) {
                    val vec = decodeRow(batchBuf, r * rowBytes, header.dim, header.isFloat16)
                    val vNorm = l2Norm(vec)
                    if (vNorm > 1e-12f) {
                        var dot = 0.0
                        for (d in 0 until header.dim) {
                            dot += queryVector[d] * vec[d]
                        }
                        val cos = dot / (qNorm.toDouble() * vNorm.toDouble())
                        val id = ids[rowIdx + r]
                        if (id.isNotBlank()) {
                            if (minHeap.size < topK) {
                                minHeap.offer(id to cos)
                            } else if (cos > (minHeap.peek()?.second ?: Double.NEGATIVE_INFINITY)) {
                                minHeap.poll()
                                minHeap.offer(id to cos)
                            }
                        }
                    }
                }
                rowIdx += count
            }
        }

        minHeap.sortedByDescending { it.second }
    }

    /**
     * Weighted Reciprocal Rank Fusion (K = 60):
     * `score(item) = wFts / (60 + rankFts) + wDense / (60 + rankDense)`
     */
    fun fuseWithWeightedRrf(
        ftsRankedChunkIds: List<String>,
        denseRankedChunkIds: List<String>,
        ftsWeight: Double = 0.6,
        denseWeight: Double = 0.4,
        k: Int = 60
    ): List<Pair<String, Double>> {
        val scores = LinkedHashMap<String, Double>()
        ftsRankedChunkIds.forEachIndexed { idx, id ->
            val rank = idx + 1
            scores[id] = (scores[id] ?: 0.0) + ftsWeight / (k + rank)
        }
        denseRankedChunkIds.forEachIndexed { idx, id ->
            val rank = idx + 1
            scores[id] = (scores[id] ?: 0.0) + denseWeight / (k + rank)
        }
        return scores.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    private fun decodeRow(buf: ByteArray, offset: Int, dim: Int, isFloat16: Boolean): FloatArray {
        val out = FloatArray(dim)
        if (isFloat16) {
            var p = offset
            for (i in 0 until dim) {
                val lo = buf[p].toInt() and 0xFF
                val hi = buf[p + 1].toInt() and 0xFF
                out[i] = halfToFloat(lo or (hi shl 8))
                p += 2
            }
        } else {
            val bb = ByteBuffer.wrap(buf, offset, dim * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until dim) {
                out[i] = bb.float
            }
        }
        return out
    }

    private fun l2Norm(vec: FloatArray): Float {
        var sum = 0.0
        for (v in vec) sum += v * v
        return sqrt(sum).toFloat()
    }

    /**
     * IEEE-754 binary16 (float16) to IEEE-754 binary32 (Float).
     */
    private fun halfToFloat(hbits: Int): Float {
        val sign = (hbits and 0x8000) ushr 15
        val exp = (hbits and 0x7C00) ushr 10
        val mant = hbits and 0x03FF
        return when (exp) {
            0 -> {
                if (mant == 0) {
                    if (sign == 1) -0.0f else 0.0f
                } else {
                    val v = (mant / 1024.0) * 2.0.pow(-14.0)
                    (if (sign == 1) -v else v).toFloat()
                }
            }
            31 -> {
                if (mant == 0) {
                    if (sign == 1) Float.NEGATIVE_INFINITY else Float.POSITIVE_INFINITY
                } else {
                    Float.NaN
                }
            }
            else -> {
                val v = (1.0 + mant / 1024.0) * 2.0.pow((exp - 15).toDouble())
                (if (sign == 1) -v else v).toFloat()
            }
        }
    }
}

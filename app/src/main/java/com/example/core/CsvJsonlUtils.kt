package com.example.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Reader
import java.util.Locale

/**
 * RFC-4180 compliant streaming CSV reader/writer, JSON helpers, and timestamp formatting utilities.
 */
object CsvJsonlUtils {

    data class CsvTable(
        val headers: List<String>,
        val rows: List<List<String>>
    )

    /**
     * Parses RFC-4180 CSV supporting UTF-8 BOM, quoted fields, escaped quotes (""),
     * and embedded newlines inside quoted Arabic text.
     */
    fun parseCsv(reader: Reader): CsvTable {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        val allRows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var firstChar = true

        var chInt = buffered.read()
        while (chInt != -1) {
            var ch = chInt.toChar()
            if (firstChar) {
                firstChar = false
                if (ch == '\uFEFF') { // Strip UTF-8 BOM
                    chInt = buffered.read()
                    continue
                }
            }

            if (inQuotes) {
                if (ch == '"') {
                    val nextInt = buffered.read()
                    if (nextInt != -1 && nextInt.toChar() == '"') {
                        field.append('"')
                        chInt = buffered.read()
                        continue
                    } else {
                        inQuotes = false
                        chInt = nextInt
                        continue
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(ch)
                        }
                    }
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        val nextInt = buffered.read()
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            allRows.add(currentRow.toList())
                        }
                        currentRow.clear()
                        if (nextInt != -1 && nextInt.toChar() == '\n') {
                            chInt = buffered.read()
                        } else {
                            chInt = nextInt
                        }
                        continue
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            allRows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            chInt = buffered.read()
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotEmpty() }) {
                allRows.add(currentRow.toList())
            }
        }

        if (allRows.isEmpty()) return CsvTable(emptyList(), emptyList())
        val headers = allRows.first().map { it.trim() }
        val dataRows = allRows.drop(1).map { row ->
            if (row.size < headers.size) {
                row + List(headers.size - row.size) { "" }
            } else {
                row
            }
        }
        return CsvTable(headers, dataRows)
    }

    fun escapeCsvField(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    fun writeCsvLine(fields: List<String>): String =
        fields.joinToString(",") { escapeCsvField(it) }

    /**
     * Parses `segment_ids` stored either as JSON array `["s1","s2"]` or delimited text `s1,s2`.
     */
    fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            return runCatching {
                val arr = JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            }.getOrElse { emptyList() }
        }
        return trimmed.split(',', ';', '|', ' ')
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
    }

    fun stringListToJson(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    fun jsonToStringList(json: String): List<String> = parseStringList(json)

    fun parseJsonObjectSafely(line: String): JSONObject? =
        runCatching { JSONObject(line) }.getOrNull()

    /**
     * Formats an exact start timestamp without EVER inventing an end timestamp.
     */
    fun formatStartTimestamp(rawTimestamp: String?, seconds: Long?): String {
        if (seconds != null && seconds >= 0) {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return if (h > 0) {
                String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
            } else {
                String.format(Locale.US, "%02d:%02d", m, s)
            }
        }
        return rawTimestamp?.trim().orEmpty()
    }

    /**
     * Parses start seconds from numeric strings ("142", "142.5") or clock strings ("02:22", "1:02:22").
     */
    fun parseStartSeconds(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        trimmed.toDoubleOrNull()?.let { return it.toLong().coerceAtLeast(0L) }
        val parts = trimmed.split(":")
        if (parts.size == 2) {
            val m = parts[0].toLongOrNull() ?: return null
            val s = parts[1].toDoubleOrNull()?.toLong() ?: return null
            return (m * 60 + s).coerceAtLeast(0L)
        }
        if (parts.size == 3) {
            val h = parts[0].toLongOrNull() ?: return null
            val m = parts[1].toLongOrNull() ?: return null
            val s = parts[2].toDoubleOrNull()?.toLong() ?: return null
            return (h * 3600 + m * 60 + s).coerceAtLeast(0L)
        }
        return null
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }
}

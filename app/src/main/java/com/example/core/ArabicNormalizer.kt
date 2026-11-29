package com.example.core

/**
 * Arabic normalization strictly for search matching and non-destructive match highlighting.
 * NEVER used to alter stored source text (`text_original`) or user display queries.
 */
object ArabicNormalizer {

    enum class SearchOperator { AND, OR }

    data class ParsedQuery(
        val rawQuery: String,
        val normalizedFtsMatch: String,
        val normalizedTokens: List<String>,
        val normalizedPhrases: List<String>
    ) {
        val isEmpty: Boolean get() = normalizedFtsMatch.isBlank()
    }

    private fun isDiacriticOrTatweel(ch: Char): Boolean {
        val code = ch.code
        return ch == '\u0640' || // Tatweel
            (code in 0x064B..0x065F) || // Tashkeel / Harakat
            code == 0x0670 || // Superscript alef
            (code in 0x06D6..0x06ED) // Quranic annotation marks
    }

    private fun normalizeChar(ch: Char): Char? {
        if (isDiacriticOrTatweel(ch)) return null
        return when (ch) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            'ؤ' -> 'و'
            'ئ' -> 'ي'
            'ء' -> null
            in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
            in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
            else -> ch.lowercaseChar()
        }
    }

    /**
     * Normalizes Arabic text for search indexing / querying.
     */
    fun normalizeForSearch(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = normalizeChar(ch)
            if (mapped != null) sb.append(mapped)
        }
        return sb.toString()
    }

    /**
     * Keeps only safe searchable characters (Arabic/Latin letters and ASCII digits) within a token.
     */
    private fun sanitizeToken(token: String): String {
        val sb = StringBuilder(token.length)
        for (ch in token) {
            if (ch.isLetterOrDigit() || ch == '_') {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Parses a user query supporting `"quoted phrases"` and bare words, applies Arabic normalization
     * for FTS5 MATCH syntax, safely strips punctuation/empty tokens, and joins with AND/OR.
     */
    fun buildFtsQuery(rawQuery: String, operator: SearchOperator): ParsedQuery {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return ParsedQuery(rawQuery, "", emptyList(), emptyList())
        }

        val phrases = mutableListOf<String>()
        val tokens = mutableListOf<String>()
        val ftsClauses = mutableListOf<String>()

        // Match either "quoted phrase" or non-whitespace sequences
        val regex = Regex("\"([^\"]+)\"|(\\S+)")
        for (match in regex.findAll(trimmed)) {
            val quoted = match.groups[1]?.value
            val bare = match.groups[2]?.value

            if (quoted != null) {
                val words = normalizeForSearch(quoted)
                    .split(Regex("[^\\p{L}\\p{N}_]+"))
                    .map { sanitizeToken(it) }
                    .filter { it.isNotBlank() }
                if (words.isNotEmpty()) {
                    val cleanPhrase = words.joinToString(" ")
                    phrases.add(cleanPhrase)
                    ftsClauses.add("\"$cleanPhrase\"")
                }
            } else if (bare != null) {
                val words = normalizeForSearch(bare)
                    .split(Regex("[^\\p{L}\\p{N}_]+"))
                    .map { sanitizeToken(it) }
                    .filter { it.isNotBlank() }
                for (w in words) {
                    tokens.add(w)
                    // Quote each normalized token so FTS5 reserved keywords (AND, OR, NOT, NEAR)
                    // or numeric tokens never cause FTS5 syntax errors.
                    ftsClauses.add("\"$w\"")
                }
            }
        }

        val op = if (operator == SearchOperator.AND) " AND " else " OR "
        val ftsExpr = ftsClauses.distinct().joinToString(op)

        return ParsedQuery(
            rawQuery = rawQuery,
            normalizedFtsMatch = ftsExpr,
            normalizedTokens = tokens.distinct(),
            normalizedPhrases = phrases.distinct()
        )
    }

    /**
     * Computes character ranges `[start, endExclusive)` inside unmodified `originalText`
     * corresponding to matched normalized tokens and phrases.
     * Source text is NEVER modified.
     */
    fun findHighlightRanges(originalText: String, parsed: ParsedQuery): List<IntRange> {
        if (originalText.isEmpty()) return emptyList()
        val terms = (parsed.normalizedPhrases + parsed.normalizedTokens).filter { it.isNotBlank() }
        if (terms.isEmpty()) return emptyList()

        // Build normalized string alongside a map from each normalized index -> original index
        val normBuilder = StringBuilder(originalText.length)
        val origIndices = IntArray(originalText.length)
        var normLen = 0

        for (i in originalText.indices) {
            val mapped = normalizeChar(originalText[i])
            if (mapped != null) {
                normBuilder.append(mapped)
                origIndices[normLen] = i
                normLen++
            }
        }

        if (normLen == 0) return emptyList()
        val normText = normBuilder.toString()
        val rawRanges = mutableListOf<IntRange>()

        for (term in terms) {
            var searchFrom = 0
            while (searchFrom < normText.length) {
                val idx = normText.indexOf(term, searchFrom)
                if (idx < 0) break
                val normEnd = idx + term.length - 1
                val origStart = origIndices[idx]
                var origEnd = origIndices[normEnd]
                // Include trailing diacritics attached to the final matched character in original text
                while (origEnd + 1 < originalText.length && isDiacriticOrTatweel(originalText[origEnd + 1])) {
                    origEnd++
                }
                rawRanges.add(origStart..origEnd)
                searchFrom = idx + term.length
            }
        }

        if (rawRanges.isEmpty()) return emptyList()
        val sorted = rawRanges.sortedBy { it.first }
        val merged = mutableListOf<IntRange>()
        var current = sorted.first()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.first <= current.last + 1) {
                current = current.first..maxOf(current.last, next.last)
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }
}

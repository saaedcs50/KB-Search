package com.example

import com.example.core.ArabicNormalizer
import com.example.core.CsvJsonlUtils
import com.example.data.kb.DenseVectorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class KbCoreUnitTest {

    @Test
    fun arabicNormalization_handlesDiacriticsAlefTaMarbutaHamzaAndDigits() {
        val raw = "إِنَّ مَكَّةَ أَوَّلُ بِدَايَةٍ ١٢٣ ــ مؤمن رئيس إلى"
        val norm = ArabicNormalizer.normalizeForSearch(raw)
        assertTrue(norm.contains("ان"))
        assertTrue(norm.contains("مكه"))
        assertTrue(norm.contains("123"))
        assertTrue(norm.contains("مومن"))
        assertTrue(norm.contains("رييس"))
        assertTrue(norm.contains("الي"))
    }

    @Test
    fun ftsQueryBuilder_handlesQuotedPhrasesPunctuationAndAndOr() {
        val parsedAnd = ArabicNormalizer.buildFtsQuery("\"أبو بكر\" ، الهجرة!!", ArabicNormalizer.SearchOperator.AND)
        assertEquals("\"ابو بكر\" AND \"الهجره\"", parsedAnd.normalizedFtsMatch)

        val parsedOr = ArabicNormalizer.buildFtsQuery("غار حراء", ArabicNormalizer.SearchOperator.OR)
        assertEquals("\"غار\" OR \"حرا\"", parsedOr.normalizedFtsMatch)

        val empty = ArabicNormalizer.buildFtsQuery("   !!! ؟؟  ", ArabicNormalizer.SearchOperator.AND)
        assertTrue(empty.isEmpty)
    }

    @Test
    fun highlightRanges_mapBackToUnmodifiedOriginalTextWithDiacritics() {
        val original = "في مَكَّةَ نزل الوحي على النبي ﷺ."
        val parsed = ArabicNormalizer.buildFtsQuery("مكه", ArabicNormalizer.SearchOperator.AND)
        val ranges = ArabicNormalizer.findHighlightRanges(original, parsed)
        assertEquals(1, ranges.size)
        val matchedSlice = original.substring(ranges.first())
        assertEquals("مَكَّةَ", matchedSlice)
    }

    @Test
    fun csvParser_handlesQuotedMultilineArabicAndEscapedQuotes() {
        val csv = "topic_id,decision,note\n\"t1\",approve,\"سطر أول\nسطر \"\"تاني\"\"\"\n"
        val table = CsvJsonlUtils.parseCsv(StringReader(csv))
        assertEquals(listOf("topic_id", "decision", "note"), table.headers)
        assertEquals(1, table.rows.size)
        assertEquals("t1", table.rows[0][0])
        assertEquals("approve", table.rows[0][1])
        assertEquals("سطر أول\nسطر \"تاني\"", table.rows[0][2])
    }

    @Test
    fun rrfFusion_combinesFtsAndDenseRanksWithK60() {
        val engine = DenseVectorEngine()
        val fused = engine.fuseWithWeightedRrf(
            ftsRankedChunkIds = listOf("c1", "c2", "c3"),
            denseRankedChunkIds = listOf("c2", "c1", "c4"),
            ftsWeight = 0.6,
            denseWeight = 0.4,
            k = 60
        )
        // Both c1 and c2 are in top 2 of both lists; c1 gets 0.6/61 + 0.4/62 > c2 (0.6/62 + 0.4/61)
        assertEquals("c1", fused[0].first)
        assertEquals("c2", fused[1].first)
        assertEquals(4, fused.size)
    }
}

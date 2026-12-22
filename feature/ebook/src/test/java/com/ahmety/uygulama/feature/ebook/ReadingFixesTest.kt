package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.readingContext
import com.ahmety.uygulama.core.designsystem.scrollFraction
import com.ahmety.uygulama.core.designsystem.scrollTarget
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.model.Entry
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bağlam cümlesi, cümle sınırı, kaydırma tutamağı ve işaret silinince unutulan kelimeler. */
class ReadingFixesTest {

    @Test
    fun baglamKelimeninButunGectigiCumle() {
        val text = "He took part in the war. Modern art was his real love. That was all."
        assertTrue(readingContext(text, "art"), readingContext(text, "art").contains("Modern art"))
        // Bütün kelime olarak hiç geçmiyorsa eski davranış: ilk geçiş.
        assertTrue(readingContext(text, "od").contains("Modern"))
    }

    @Test
    fun buyukIyleBaslayanCumleOncekineYapismaz() {
        val hepatitis = "He has Hepatitis C. It is a virus."
        assertEquals("It is a virus.", hepatitis.substring(sentenceRange(hepatitis, "virus")))
        val phase = "They worked during phase II. It was hard."
        assertEquals("It was hard.", phase.substring(sentenceRange(phase, "hard")))
    }

    private fun sentenceRange(text: String, word: String): IntRange = sentenceAt(text, text.indexOf(word))!!

    @Test
    fun tutamakSonaVariyor() {
        assertEquals(0f, scrollFraction(0, 0f, 3, 0.5f, 20), 0f)
        assertEquals(1f, scrollFraction(15, 0.4f, 19, 0f, 20), 0f)
        assertEquals(0.5f, scrollFraction(8, 0f, 11, 0f, 20), 0f)
        // Hepsi ekranda: kaydıracak bir şey yok.
        assertEquals(0f, scrollFraction(0, 0f, 2, 0f, 3), 0f)
        assertEquals(19, scrollTarget(1f, visible = 4, total = 20))
        assertEquals(0, scrollTarget(0f, visible = 4, total = 20))
        assertEquals(0, scrollTarget(0.5f, visible = 1, total = 1))
        assertEquals(9, scrollTarget(0.5f, visible = 4, total = 20), 1)
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Int) =
        assertTrue("$actual", kotlin.math.abs(expected - actual) <= delta)

    @Test
    fun yalnizBaskaYerdeIsaretiKalmayanUnutulur() {
        fun mark(title: String, book: Long, color: HighlightColor) = Entry(
            uuid = "$title$book",
            type = EntryType.HIGHLIGHT,
            title = title,
            source = HighlightRef.encode(HighlightRef.KIND_BOOK, book, color),
            createdAt = 0,
            updatedAt = 0,
        )
        val removed = listOf(
            mark("However", 1, HighlightColor.BLUE),
            mark("diligent", 1, HighlightColor.BLUE),
            mark("yellow one", 1, HighlightColor.YELLOW),
            mark("by and large", 1, HighlightColor.RED),
        )
        val remaining = listOf(
            mark("however", 2, HighlightColor.BLUE),
            // Sarı işaret kelime kartını ayakta tutmuyor.
            mark("by and large", 2, HighlightColor.YELLOW),
        )
        assertEquals(listOf("diligent", "by and large"), wordsToForget(removed, remaining))
    }
}

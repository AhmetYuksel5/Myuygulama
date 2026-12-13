package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.sameCardKey
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VocabRepository'nin kayıt eşleştirmesi (sameCardKey / highlightKey) ve
 * "bu bir ifade / bu bir kelime" düğmesinin kaynağa dokunuşu (withPen).
 */
class VocabRecordMatchTest {

    @Test
    fun `dis ile dis ve Kir ile kir ayri kart`() {
        assertFalse(sameCardKey("dış", "diş"))
        assertFalse(sameCardKey("Kır", "kir"))
        assertFalse(sameCardKey("DIŞ", "diş"))
        assertTrue(sameCardKey("DIŞ", "dış"))
        assertTrue(sameCardKey("Kelime", "kelime"))
        // deleteWords ve kart listesi bu anahtarla tekilleştiriyor.
        assertEquals(2, listOf("dış", "diş", "DIŞ", "Diş").map { highlightKey(it) }.toSet().size)
    }

    @Test
    fun `kalem degisince yerler ve pdf sayfa isareti kaliyor`() {
        val place = "0:0.23-0.32"
        val yellow = "0:0.45-0.54@YELLOW"
        val source = HighlightRef.encodeSpot(
            HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 3, HighlightColor.RED), listOf(place, yellow)),
            4,
            listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.2f)),
        )
        val word = HighlightRef.withPen(source, HighlightColor.BLUE)
        assertEquals(HighlightColor.BLUE, HighlightRef.color(word))
        assertEquals(listOf(place, yellow), HighlightRef.places(word))
        assertEquals(HighlightColor.YELLOW, HighlightRef.colorAt(word, yellow))
        assertEquals(4, HighlightRef.spot(word)?.page)
        assertEquals(HighlightColor.BLUE, HighlightRef.spotColor(word, HighlightRef.spot(word)!!))
        assertEquals(HighlightRef.kind(source), HighlightRef.kind(word))
        assertEquals(HighlightRef.sourceId(source), HighlightRef.sourceId(word))
        assertEquals(source, HighlightRef.withPen(word, HighlightColor.RED))
    }
}

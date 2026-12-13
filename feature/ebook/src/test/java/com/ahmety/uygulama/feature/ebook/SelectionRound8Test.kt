package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 8. tur: PDF kaydının rengi görünen işaretlerden; üçlü dokunuşta tek harf ve Roma rakamı. */
class SelectionRound8Test {

    private fun base(c: HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 3, c)
    private val r1 = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
    private val r2 = listOf(PdfRect(0.5f, 0.6f, 0.6f, 0.62f))
    private fun place(page: Int) = encodePlace(page, DocRange(DocPos(0, 0), DocPos(0, 5)))

    private fun visible(src: String): Set<HighlightColor> =
        (HighlightRef.places(src).mapNotNull { HighlightRef.colorAt(src, it) } +
            HighlightRef.spots(src).mapNotNull { HighlightRef.spotColor(src, it) }).toSet()

    // --- Kayıt rengi ---

    @Test
    fun ikiSayfaIsareti_maviDururkenKayitMavi_isaretRenkleriKorunur() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, r1)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 5, r1)
        assertEquals(BLUE, HighlightRef.color(src))
        val spots = HighlightRef.spots(src)
        assertEquals(listOf(BLUE, YELLOW), spots.map { HighlightRef.spotColor(src, it) })
        // Mavi kaldırılınca yalnız sarı kalıyor: kayıt sarı, çalışmadan düşüyor.
        val left = HighlightRef.sourceAfterRemovingSpot(src, 2, r1)!!
        assertEquals(YELLOW, HighlightRef.color(left))
        assertEquals(setOf(YELLOW), visible(left))
    }

    @Test
    fun sariUstuneMavi_sonraMaviKaldirilinca_kayitSari() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(YELLOW), 2, r1)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(BLUE), 5, r1)
        assertEquals(BLUE, HighlightRef.color(src))
        val left = HighlightRef.sourceAfterRemovingSpot(src, 5, r1)!!
        assertEquals(YELLOW, HighlightRef.color(left))
    }

    @Test
    fun kirmiziVeMavi_sonSecilenGorunuyorsaO() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, r1)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(RED), 5, r2)
        assertEquals(RED, HighlightRef.color(src))
        assertEquals(setOf(BLUE, RED), visible(src))
    }

    @Test
    fun ayniIsaretiYenidenBoyamak_tekIsaretKalir() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, r1)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(GREEN), 2, r1)
        assertEquals(1, HighlightRef.spots(src).size)
        assertEquals(GREEN, HighlightRef.color(src))
        assertEquals(setOf(GREEN), visible(src))
    }

    @Test
    fun bagliIsaret_metindeYenidenBoyaninca_kayitGorunenRenk() {
        val link = place(3)
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, r1, link)
        src = HighlightRef.sourceAfterMarking(src, link, YELLOW)
        assertEquals(YELLOW, HighlightRef.color(src))
        assertEquals(setOf(YELLOW), visible(src))
        src = HighlightRef.sourceAfterMarking(src, link, RED)
        assertEquals(RED, HighlightRef.color(src))
        assertEquals(setOf(RED), visible(src))
    }

    @Test
    fun sariIsaretVeMaviMetinYeri_kayitMavi_isaretSariKalir() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(YELLOW), 2, r1)
        src = HighlightRef.sourceAfterMarking(src, place(7), BLUE)
        assertEquals(BLUE, HighlightRef.color(src))
        assertEquals(YELLOW, HighlightRef.spotColor(src, HighlightRef.spots(src).single()))
        // Metin yeri kaldırılınca kayıt yine görünen sarıya dönüyor.
        val left = assertNotNullAnd(HighlightRef.sourceAfterRemoving(src, place(7)))
        assertEquals(YELLOW, HighlightRef.color(left))
    }

    private fun assertNotNullAnd(s: String?): String {
        assertNotNull(s)
        return s!!
    }

    // --- Üçlü dokunuş ---

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    @Test
    fun tekHarfVeRomaRakami_cumleSonu() {
        assertEquals("So did I.", sentence("So did I. Mary laughed.", "did"))
        assertEquals("The answer is B.", sentence("The answer is B. John was right.", "answer"))
        assertEquals("He needed an IV.", sentence("He needed an IV. Nurses came.", "needed"))
        assertEquals("The war ended in World War I.", sentence("The war ended in World War I. Peace came.", "ended"))
        assertEquals("Cevap şık C.", sentence("Cevap şık C. Herkes sevindi.", "Cevap"))
    }

    @Test
    fun basHarfVeSiraSayisi_birlesikKalir() {
        assertEquals("John F. Kennedy was shot.", sentence("John F. Kennedy was shot. Then.", "shot"))
        assertEquals("A. Tversky ve D. Kahneman yazdı.", sentence("A. Tversky ve D. Kahneman yazdı. Sonra.", "yazdı"))
        assertEquals("Dr. A. Smith came.", sentence("Dr. A. Smith came. Then.", "came"))
        assertEquals("Dedem I. Dünya Savaşı'nda savaştı.", sentence("Dedem I. Dünya Savaşı'nda savaştı. Sonra döndü.", "savaştı"))
        assertEquals("Sultan II. Mehmed geldi.", sentence("Sultan II. Mehmed geldi. Sonra.", "geldi"))
        assertEquals("Ali B. Yılmaz geldi.", sentence("Ali B. Yılmaz geldi. Sonra.", "geldi"))
    }
}

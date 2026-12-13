package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameCardKey
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V6 doğrulayıcı: depo + kelime modülü etkileşimi. */
class VerifierV6StorageVocabTest {

    private fun base(c: HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, c)
    private val rectA = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
    private val rectB = listOf(PdfRect(0.5f, 0.6f, 0.6f, 0.62f))
    private val studied = HighlightRef.STUDIED_COLORS

    /** Kayıt kelime destesinde mi (VocabRepository'nin süzgeci). */
    private fun inDeck(src: String?) = HighlightRef.color(src) in studied

    /** Görünen renkler: yerler + sayfa işaretleri. */
    private fun visible(src: String): Set<HighlightColor> =
        (HighlightRef.places(src).mapNotNull { HighlightRef.colorAt(src, it) } +
            HighlightRef.spots(src).mapNotNull { HighlightRef.spotColor(src, it) }).toSet()

    // --- 1. withPen: bütün alanlar korunuyor ---

    @Test
    fun withPen_baglantiGizliVeCokluSayfaIsaretiKorunur() {
        val p1 = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, rectA, p1)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 5, rectB)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(BLUE), 8, rectB)
        val hiddenSrc = HighlightRef.withSpots(src, HighlightRef.spots(src).map { if (it.page == 8) it.copy(textHidden = true) else it })
        val red = HighlightRef.withPen(hiddenSrc, RED)
        val spots = HighlightRef.spots(red)
        assertEquals(listOf(3, 5, 8), spots.map { it.page })
        assertEquals(p1, spots[0].link)
        assertTrue(spots[2].textHidden)
        assertEquals(YELLOW, HighlightRef.spotColor(red, spots[1]))
        assertEquals(RED, HighlightRef.spotColor(red, spots[0]))
        assertEquals(RED, HighlightRef.spotColor(red, spots[2]))
        assertEquals(HighlightRef.places(hiddenSrc).map(HighlightRef::placeBody), HighlightRef.places(red).map(HighlightRef::placeBody))
        assertEquals(hiddenSrc.let { HighlightRef.spots(it) }, HighlightRef.spots(HighlightRef.withPen(red, BLUE)))
    }

    @Test
    fun withPen_kitaptaYalnizIsaretliYerBoyanir() {
        val text = "bir iki bir üç bir"
        val second = DocRange(DocPos(0, 8), DocPos(0, 11))
        val src = HighlightRef.withPlaces(base(BLUE), listOf(encodePlace(0, second)))
        val red = HighlightRef.withPen(src, RED)
        val key = highlightKey("bir")
        val painted = markRanges(listOf(text), mapOf(key to HighlightRef.color(red)!!), placesInChapter(mapOf(key to HighlightRef.places(red)), 0)).flatten()
        assertEquals(listOf(second), painted.map { it.whole })
        assertEquals(RED, painted.single().value)
    }

    // --- 2. ı/i ---

    @Test
    fun turkceIveI_kartVeKitapAyniKayit() {
        val titles = listOf("dış", "diş", "Kır", "kir")
        assertEquals("diş", titles.findHighlight("diş") { it })
        assertEquals("dış", titles.findHighlight("dış") { it })
        assertEquals("kir", titles.findHighlight("kir") { it })
        assertEquals("Kır", titles.findHighlight("kır") { it })
        assertFalse(sameCardKey("kır", "kir"))
        assertTrue(sameCardKey("KIR", "kır"))
        assertFalse(sameCardKey("KIR", "kir"))
        assertTrue(sameCardKey("İZMİR", "izmir"))
    }

    // --- 3. Üçlü dokunuş ---

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    @Test
    fun ucluDokunus_ekDurumlar() {
        assertEquals("Dedem I. Dünya Savaşı'nda savaştı.", sentence("Dedem I. Dünya Savaşı'nda savaştı. Sonra döndü.", "savaştı"))
        assertEquals("Ofis 3. Kat'ta.", sentence("Ofis 3. Kat'ta. Sonra indik.", "Ofis"))
        assertEquals("He was born in 1990.", sentence("He was born in 1990. Then he moved.", "born"))
        assertEquals("Fiyat 3.5 lira.", sentence("Fiyat 3.5 lira. Sonra gitti.", "Fiyat"))
        assertEquals("Dr. Ali geldi.", sentence("Dr. Ali geldi. Sonra gitti.", "geldi"))
        assertEquals("Bölüm 2.", sentence("Bölüm 2. Sonra devam.", "Bölüm"))
        assertEquals("Chapter II.", sentence("Chapter II. The story begins.", "Chapter"))
    }

    @Test
    fun ucluDokunus_worldWarI_cumleSonu() {
        assertEquals("The war ended in World War I.", sentence("The war ended in World War I. Peace came.", "ended"))
    }

    // --- 4. İki paragraf tırnak, dışarıdaki eşe uzama ---

    private fun drag(texts: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>): String {
        val s = snapDocSelection(
            texts,
            DocPos(a.first, texts[a.first]!!.indexOf(a.second) + 1),
            DocPos(b.first, texts[b.first]!!.indexOf(b.second) + 1),
        )!!
        return docText(texts, s.shown)
    }

    @Test
    fun ikiParagraf_esDisaridaysaUzanir() {
        assertEquals("Önce “bir\n\niki üç”", drag(listOf("Önce “bir", "iki üç” dedi."), 0 to "Önce", 1 to "iki"))
        assertEquals("(Önce\n\nsonra)", drag(listOf("(Önce", "sonra) bitti."), 0 to "Önce", 1 to "sonra"))
    }

    // --- 5. PDF + kelime destesi ---

    @Test
    fun pdf_sayfaGorunumundeSariyaCevirmek_baskaSayfadakiMaviyleDestedeKalir() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, rectA)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 5, rectA)
        assertEquals(setOf(BLUE, YELLOW), visible(src))
        // Mavi işaret sayfada duruyor: kelime destede kalmalı.
        assertTrue("visible=${visible(src)} src=$src", inDeck(src))
    }

    @Test
    fun pdf_metindeSariyaCevirmek_hicMaviKalmayincaDestedenDuser() {
        val link = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, rectA, link)
        src = HighlightRef.sourceAfterMarking(src, link, YELLOW)
        assertEquals(setOf(YELLOW), visible(src))
        // Hiçbir yerde mavi yokken kelime çalışmada kalmamalı.
        assertFalse("src=$src", inDeck(src))
    }

    @Test
    fun pdf_sariSayfaIsaretliKelime_metindeMaviyeBoyaninca_destede() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(YELLOW), 2, rectA)
        val p7 = encodePlace(7, DocRange(DocPos(0, 0), DocPos(0, 5)))
        src = HighlightRef.sourceAfterMarking(src, p7, BLUE)
        assertTrue(BLUE in visible(src))
        assertTrue("src=$src", inDeck(src))
    }

    @Test
    fun pdf_sariBaglantiliIsaret_metindeMaviyeBoyaninca_destede() {
        val link = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(YELLOW), 3, rectA, link)
        src = HighlightRef.sourceAfterMarking(src, link, BLUE)
        assertEquals(setOf(BLUE), visible(src))
        assertTrue("src=$src", inDeck(src))
    }

    @Test
    fun pdf_yalnizSayfaIsaretliKayit_metinGorunumundeYalnizKendiSayfasinda() {
        val src = HighlightRef.sourceAfterMarkingSpot(null, base(RED), 4, rectA)
        val marks = listOfNotNull(pdfTextMarkOf("kitap", src))
        val t = listOf("kitap ve kitap")
        val on4 = pdfTextMarksFor(marks, 4)
        assertEquals(2, markRanges(t, on4.colors, on4.places, on4.placeColors).flatten().size)
        val on1 = pdfTextMarksFor(marks, 1)
        assertTrue(markRanges(t, on1.colors, on1.places, on1.placeColors).flatten().isEmpty())
        // Dokunup kaldırmak yalnız o sayfanın işaretini kaldırıyor.
        assertNull(HighlightRef.sourceAfterRemoving(src, encodePlace(4, DocRange(DocPos(0, 0), DocPos(0, 5)))))
        assertEquals(src, HighlightRef.sourceAfterRemoving(src, encodePlace(1, DocRange(DocPos(0, 0), DocPos(0, 5)))))
    }
}

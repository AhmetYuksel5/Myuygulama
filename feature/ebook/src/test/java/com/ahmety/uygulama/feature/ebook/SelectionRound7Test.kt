package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameCardKey
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.docText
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

/**
 * 7. tur düzeltmeleri: kelime modülünün kaynağı koruması, Türkçe ı/i kart
 * eşleşmesi, dar sıra sayısı/baş harf kuralı, iki paragrafta tırnak eşi ve
 * PDF'te birden çok sayfa işareti.
 */
class SelectionRound7Test {

    // --- Üçlü dokunuş: sıra sayısı, Roma rakamı, baş harf ---

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    @Test
    fun siraSayisi_gercekCumleSonlariAyrilir() {
        assertEquals("She was 25.", sentence("She was 25. He was 30.", "She"))
        assertEquals("He was 30.", sentence("She was 25. He was 30.", "He"))
        assertEquals("Sınavdan 100 aldım, sonra 90.", sentence("Sınavdan 100 aldım, sonra 90. Ertesi gün tatil başladı.", "aldım"))
        assertEquals("I bought a CD.", sentence("I bought a CD. Then I left.", "bought"))
        assertEquals("He moved to DC.", sentence("He moved to DC. The city was cold.", "moved"))
        assertEquals("He got an A.", sentence("He got an A. Then he left.", "got"))
        assertEquals("Peace came.", sentence("The war ended in World War II. Peace came.", "Peace"))
        assertEquals("He met Louis XIV.", sentence("He met Louis XIV. Then he left.", "met"))
        assertEquals("Plan B.", sentence("Plan B. Sonra gel.", "Plan"))
        assertEquals("Vitamin C.", sentence("Vitamin C. Bitti.", "Vitamin"))
        assertEquals("Yaşı 25.", sentence("Yaşı 25. Ertesi gün gitti.", "Yaşı"))
        // "Kat" kısa ad: "Kate" sıra sayısı bağlamı değil.
        assertEquals("She was 2.", sentence("She was 2. Kate was 3.", "She"))
    }

    @Test
    fun siraSayisi_turkceSiraSayilariBirlesikKalir() {
        assertEquals("Dedem 1. Dünya Savaşı'nda savaştı.", sentence("Dedem 1. Dünya Savaşı'nda savaştı. Sonra döndü.", "savaştı"))
        assertEquals("Kitabın 2. Bölüm başlığı uzundu.", sentence("Kitabın 2. Bölüm başlığı uzundu. Okudum.", "uzundu"))
        assertEquals("Ofis 3. Katta.", sentence("Ofis 3. Katta. Sonra indik.", "Ofis"))
        assertEquals("19. Yüzyılda değişti.", sentence("Önce böyleydi. 19. Yüzyılda değişti.", "değişti"))
        assertEquals("II. Abdülhamid tahta çıktı.", sentence("II. Abdülhamid tahta çıktı. Sonra.", "tahta"))
        assertEquals("Sultan II. Abdülhamid tahta çıktı.", sentence("Sultan II. Abdülhamid tahta çıktı. Yıl 1876 idi.", "tahta"))
        assertEquals("XIV. Louis saraya geldi.", sentence("XIV. Louis saraya geldi. Herkes sustu.", "saraya"))
        assertEquals("Osmanlı padişahı II. Mahmud geldi.", sentence("Osmanlı padişahı II. Mahmud geldi. Sonra gitti.", "geldi"))
    }

    @Test
    fun basHarf_adlarBirlesikNotlarAyri() {
        assertEquals("John F. Kennedy was shot.", sentence("John F. Kennedy was shot. It was 1963.", "shot"))
        assertEquals("Ali B. Yılmaz geldi.", sentence("Ali B. Yılmaz geldi. Sonra gitti.", "geldi"))
        assertEquals("A. Tversky ve D. Kahneman yazdı.", sentence("A. Tversky ve D. Kahneman yazdı. Sonra.", "Kahneman"))
        assertEquals("She got a B.", sentence("She got a B. Peter got a C.", "She"))
    }

    // --- İki paragraf: tırnak ve parantez eşi öteki paragrafta ---

    private fun drag(texts: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>): String {
        val s = snapDocSelection(
            texts,
            DocPos(a.first, texts[a.first]!!.indexOf(a.second) + 1),
            DocPos(b.first, texts[b.first]!!.indexOf(b.second) + 1),
        )!!
        return docText(texts, s.shown)
    }

    @Test
    fun ikiParagraf_tirnakVeParantezEsiOtekiParagrafta() {
        assertEquals("Önce “bir\n\niki”", drag(listOf("Önce “bir", "iki” dedi."), 0 to "Önce", 1 to "iki"))
        assertEquals("Önce (bir\n\niki)", drag(listOf("Önce (bir", "iki) dedi."), 0 to "Önce", 1 to "iki"))
        assertEquals("dedi. “Hemen\n\ngel.”", drag(listOf("“Gel buraya,” dedi. “Hemen", "gel.” Sonra sustu."), 0 to "dedi", 1 to "gel"))
        // Eşi kendi paragrafında olan tırnak yine orada eşleniyor.
        assertEquals("“Gel” dedi.\n\nSonra", drag(listOf("Ali “Gel” dedi.", "Sonra sustu."), 0 to "Gel", 1 to "Sonra"))
        // Tek paragrafta paragraf dışına taşmıyor (öteki paragraf seçimde değil).
        val one = snapDocSelection(listOf("Önce “bir iki", "üç” dedi."), DocPos(0, 1), DocPos(0, 11))!!
        assertEquals(0, one.shown.end.para)
    }

    // --- Kelime modülü: kalem değişince yerler ve sayfa işaretleri kalıyor ---

    private val text = "kara kedi geldi. Sonra kara kedi gitti. Yine kara kedi."

    private fun painted(source: String): List<DocRange> {
        val key = highlightKey("kara kedi")
        val places = HighlightRef.places(source).takeIf { it.isNotEmpty() }?.let { mapOf(key to it) }.orEmpty()
        return markRanges(listOf(text), mapOf(key to HighlightRef.color(source)!!), placesInChapter(places, 0)).flatten().map { it.whole }
    }

    @Test
    fun kalem_yerleriRenkleriVeSayfaIsaretiniKorur() {
        val k = text.indexOf("kara kedi", 5)
        val second = DocRange(DocPos(0, k), DocPos(0, k + 9))
        val third = DocRange(DocPos(0, text.lastIndexOf("kara kedi")), DocPos(0, text.lastIndexOf("kara kedi") + 9))
        var src = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 3, RED), listOf(encodePlace(0, second)))
        src = HighlightRef.sourceAfterMarking(src, encodePlace(0, third), YELLOW)
        src = HighlightRef.encodeSpot(src, 4, listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.2f)))
        val blue = HighlightRef.withPen(src, BLUE)
        assertEquals(BLUE, HighlightRef.color(blue))
        assertEquals(listOf(second, third), painted(blue))
        assertEquals(BLUE, HighlightRef.colorAt(blue, encodePlace(0, second)))
        // Sarı yer kalemle değişmiyor.
        assertEquals(YELLOW, HighlightRef.colorAt(blue, encodePlace(0, third)))
        val spot = HighlightRef.spot(blue)!!
        assertEquals(4, spot.page)
        assertEquals(BLUE, HighlightRef.spotColor(blue, spot))
        // Geri dönünce aynı kaynak.
        assertEquals(RED, HighlightRef.color(HighlightRef.withPen(blue, RED)))
        assertEquals(HighlightRef.places(src), HighlightRef.places(HighlightRef.withPen(blue, RED)))
    }

    @Test
    fun kartAnahtari_turkceIveI() {
        assertFalse(sameCardKey("dış", "diş"))
        assertFalse(sameCardKey("Kır", "kir"))
        assertFalse(sameCardKey("DIŞ", "diş"))
        assertTrue(sameCardKey("DIŞ", "dış"))
        assertTrue(sameCardKey("KIR", "kır"))
        assertTrue(sameCardKey(" İstanbul ", "istanbul"))
        // Baş harfteki I belirsiz: kart işlemi iki kaydı birden almıyor.
        assertFalse(sameCardKey("Işık", "işık") && sameCardKey("Işık", "ışık"))
    }

    // --- PDF: birden çok sayfa işareti ---

    private val rectA = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
    private val rectB = listOf(PdfRect(0.5f, 0.6f, 0.6f, 0.62f))
    private fun base(c: com.ahmety.uygulama.core.model.HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, c)

    @Test
    fun pdf_ikinciSayfaIsaretiIlkiniSilmez() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, rectA)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(GREEN), 5, rectA)
        val spots = HighlightRef.spots(src)
        assertEquals(listOf(2, 5), spots.map { it.page })
        // Her biri kendi renginde.
        assertEquals(listOf(BLUE, GREEN), spots.map { HighlightRef.spotColor(src, it) })
        // Aynı sayfada başka yerde ikinci işaret de ayrı duruyor.
        src = HighlightRef.sourceAfterMarkingSpot(src, base(RED), 2, rectB)
        assertEquals(3, HighlightRef.spots(src).size)
        // Aynı işarete yeniden basmak onu yeniliyor.
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 2, rectA)
        assertEquals(3, HighlightRef.spots(src).size)
        assertEquals(YELLOW, HighlightRef.spotColor(src, HighlightRef.spots(src).single { it.page == 2 && it.lines == rectA }))
        // Yalnız dokunulan işaret kaldırılıyor.
        val one = HighlightRef.sourceAfterRemovingSpot(src, 5, rectA)!!
        assertEquals(listOf(2, 2), HighlightRef.spots(one).map { it.page }.sorted())
        var left: String? = one
        left = HighlightRef.sourceAfterRemovingSpot(left, 2, rectA)
        left = HighlightRef.sourceAfterRemovingSpot(left, 2, rectB)
        assertNull(left)
    }

    @Test
    fun pdf_metinYeriKaldirinca_baskaGecistekiSayfaIsaretiKalir() {
        val page = listOf<String?>("Kitap başta. Ortada başka kitap var.")
        val bottom = DocRange(DocPos(0, 26), DocPos(0, 31))
        val textPlace = encodePlace(3, bottom)
        var src = HighlightRef.withPlaces(base(BLUE), listOf(textPlace))
        src = HighlightRef.sourceAfterMarkingSpot(src, base(BLUE), 3, rectA)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(GREEN), 6, rectA)
        val after = HighlightRef.sourceAfterRemoving(src, textPlace)!!
        // İki sayfa işareti de duruyor; 3. sayfadaki metin görünümünde gizli.
        assertEquals(listOf(3, 6), HighlightRef.spots(after).map { it.page })
        assertTrue(HighlightRef.spots(after).single { it.page == 3 }.textHidden)
        val pm = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", after)), 3)
        assertTrue(markRanges(page, pm.colors, pm.places, pm.placeColors).flatten().isEmpty())
        // 6. sayfada metne göre, kendi renginde.
        val pm6 = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", after)), 6)
        assertEquals(setOf(GREEN), markRanges(page, pm6.colors, pm6.places, pm6.placeColors).flatten().map { it.value }.toSet())
        // Başka sayfada boya yok (eski yersiz kayıt gibi her yerde boyanmıyor).
        val pm1 = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", after)), 1)
        assertTrue(markRanges(page, pm1.colors, pm1.places, pm1.placeColors).flatten().isEmpty())
        assertNull(pdfTextCurrent(listOfNotNull(pdfTextMarkOf("Kitap", after)), "Kitap", encodePlace(1, bottom)))
    }

    @Test
    fun pdf_metinYeriBilinenSayfaIsareti() {
        val page = listOf("Kitap başta. Ortada başka şey var.")
        val link = pdfTextLink(page, 3, "Kitap")
        assertEquals(encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5))), link)
        // Birden çok geçişte hangisi olduğu bilinmiyor.
        assertNull(pdfTextLink(listOf("Kitap ve kitap."), 3, "kitap"))
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, rectA, link)
        assertEquals(listOf(link), HighlightRef.places(src))
        // Metin görünümünde renk değiştirmek sayfa işaretini de boyuyor.
        src = HighlightRef.sourceAfterMarking(src, link, RED)
        assertEquals(RED, HighlightRef.spotColor(src, HighlightRef.spot(src)!!))
        assertEquals(RED, HighlightRef.colorAt(src, link!!))
        // Sayfa görünümünden kaldırmak metin yerini de kaldırıyor.
        assertNull(HighlightRef.sourceAfterRemovingSpot(src, 3, rectA))
        // Metin görünümünden kaldırmak sayfa işaretini de kaldırıyor.
        assertNull(HighlightRef.sourceAfterRemoving(src, link))
        // Sayfa işareti metin görünümünde başka sayfadaki metin yerini bozmuyor.
        val p5 = encodePlace(5, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val withOther = HighlightRef.sourceAfterMarking(src, p5, YELLOW)
        val after = HighlightRef.sourceAfterRemoving(withOther, link)
        assertNotNull(after)
        assertNull(HighlightRef.spot(after))
        assertEquals(YELLOW, HighlightRef.colorAt(after, p5))
    }
}

package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Altıncı tur: sıra sayısı ve baş harf, kesişen eşit işaret, PDF metin yeri kaldırma. */
class SelectionRound6Test {

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word))!!
        return t.substring(r.first, r.last + 1)
    }

    private fun context(t: String, word: String): String {
        val kt = Class.forName("com.ahmety.uygulama.core.designsystem.ReadingTextKt")
        val m = kt.declaredMethods.first { it.name.startsWith("contextAround") }
        m.isAccessible = true
        val i = t.indexOf(word)
        return m.invoke(null, t, i, i + word.length) as String
    }

    // --- Sıra sayısı ve baş harf cümleyi bölmüyor ---

    @Test
    fun siraSayisi_cumleyiBolmez() {
        listOf(
            "Dedem 1. Dünya Savaşı'nda yaralandı. Sonra döndü." to ("yaralandı" to "Dedem 1. Dünya Savaşı'nda yaralandı."),
            "Sultan II. Abdülhamid tahta çıktı. Yıl 1876 idi." to ("tahta" to "Sultan II. Abdülhamid tahta çıktı."),
            "II. Mehmed İstanbul'u fethetti. Sonra döndü." to ("fethetti" to "II. Mehmed İstanbul'u fethetti."),
            "Kitabın 2. Bölüm başlığı uzundu. Okudum." to ("uzundu" to "Kitabın 2. Bölüm başlığı uzundu."),
            "XIV. Louis saraya geldi. Herkes sustu." to ("saraya" to "XIV. Louis saraya geldi."),
            // Etiket adından sonraki sayı ve dört haneli yıl cümleyi bitirebiliyor.
            "Bunu okuyun: Bölüm 2. Sonra konuşuruz." to ("Sonra" to "Sonra konuşuruz."),
            "Yıl 1990. Sonra her şey değişti." to ("Sonra" to "Sonra her şey değişti."),
        ).forEach { (t, p) -> assertEquals(t, p.second, sentence(t, p.first)) }
    }

    @Test
    fun basHarf_cumleyiBolmez_planB_bitirir() {
        assertEquals("John F. Kennedy was shot.", sentence("John F. Kennedy was shot. Everyone cried.", "shot"))
        assertEquals("Ali B. Yılmaz geldi.", sentence("Ali B. Yılmaz geldi. Sonra gitti.", "geldi"))
        assertEquals("Sonra A. Tversky yazdı.", sentence("Biz okuduk. Sonra A. Tversky yazdı.", "Tversky"))
        // Etiket adından sonraki tek harf seçenek adı: cümle bitebiliyor.
        assertEquals("Plan B.", sentence("Plan B. Sonra ne olacak?", "Plan"))
        assertEquals("Sonra gel.", sentence("Plan B. Sonra gel.", "Sonra"))
        assertEquals("Vitamin C.", sentence("Vitamin C. Bitti.", "Vitamin"))
    }

    @Test
    fun kartBaglami_siraSayisindaKesilmez() {
        val t = "Önce bir şey oldu. Dedem 1. Dünya Savaşı'nda yaralandı. Sonra döndü."
        assertEquals("Dedem 1. Dünya Savaşı'nda yaralandı.", context(t, "yaralandı"))
        val t2 = "John F. Kennedy was shot. Everyone cried."
        assertEquals("John F. Kennedy was shot.", context(t2, "shot"))
    }

    // --- Kesişen eşit uzun işaretler: dokunuş üstte görüneni açıyor ---

    @Test
    fun kesisenEsitUzunluk_ustteki() {
        val t = "aa bb cc dd."
        val texts = listOf<String?>(t)
        val ab = DocRange(DocPos(0, 0), DocPos(0, 5))
        val bc = DocRange(DocPos(0, 3), DocPos(0, 8))
        val colors = mapOf(highlightKey("aa bb") to BLUE, highlightKey("bb cc") to RED)
        val places = mapOf(highlightKey("aa bb") to listOf(ab), highlightKey("bb cc") to listOf(bc))
        val spans = markRanges(texts, colors, places)[0]
        val bb = t.indexOf("bb")
        // Boyama listedeki sırayla ekleniyor; son eklenen üstte görünüyor.
        val top = spans.last { bb in it.range }
        val opened = markAt(spans, bb)!!
        assertEquals(top.key, opened.key)
        assertEquals(top.value, opened.value)
        // Tek işaretin üstündeki yer o işareti açıyor.
        assertEquals(highlightKey("aa bb"), markAt(spans, 0)!!.key)
        assertEquals(highlightKey("bb cc"), markAt(spans, t.indexOf("cc"))!!.key)
        // Kısa işaret uzunun içindeyse yine kısa olan.
        val spans2 = listOf(
            MarkSpan(0, 0..4, BLUE, "aa bb", ab),
            MarkSpan(0, 3..4, YELLOW, "bb", DocRange(DocPos(0, 3), DocPos(0, 5))),
            MarkSpan(0, 0..7, RED, "aa bb cc", DocRange(DocPos(0, 0), DocPos(0, 8))),
        )
        assertEquals("bb", markAt(spans2, 3)!!.key)
    }

    // --- PDF: sayfa işaretinin sayfasındaki son metin yerini kaldırmak ---

    private val lines = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
    private val page = listOf<String?>("Kitap okumak güzel. Kitap yine kitap.")

    /** PdfReaderViewModel.refreshMarks birebir. */
    private fun marks(source: String) = listOfNotNull(pdfTextMarkOf("Kitap", source))

    private fun painted(source: String?, pg: Int): List<MarkSpan<HighlightColor>> {
        if (source == null) return emptyList()
        val pm = pdfTextMarksFor(marks(source), pg)
        return markRanges(page, pm.colors, pm.places, pm.placeColors).flatten()
    }

    @Test
    fun pdf_sayfaIsaretininSayfasindakiMetinYeriKaldirilinca_bosalir() {
        val first = DocRange(DocPos(0, 0), DocPos(0, 5))
        val place = encodePlace(0, first)
        // Önce metin görünümünde, sonra aynı sayfada sayfa görünümünde.
        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, BLUE)
        val text = HighlightRef.withPlaces(base, listOf(place))
        val spot = HighlightRef.withPlaces(HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, YELLOW), 0, lines), HighlightRef.places(text))
        assertEquals(listOf(first), painted(spot, 0).map { it.whole })
        val after = HighlightRef.sourceAfterRemoving(spot, place)
        // Kaldırılan kelime ve sayfadaki öteki geçişler boyasız.
        assertTrue(painted(after, 0).isEmpty())
        // Sayfa işaretinin metindeki yeri bilinmiyor (başka bir geçişte de
        // olabilir, VerifierV3GesturesR6Test): sayfa görünümünde kalıyor,
        // metin görünümünde boyanmıyor. Eskiden kayıt bütünüyle siliniyordu.
        assertEquals(0, HighlightRef.spot(after)?.page)
        assertTrue(HighlightRef.spot(after)!!.textHidden)
        assertTrue(HighlightRef.places(after).isEmpty())
    }

    @Test
    fun pdf_sayfaIsaretininMetinYeriBiliniyorsa_kaldirincaKayitGider() {
        val first = DocRange(DocPos(0, 0), DocPos(0, 5))
        val place = encodePlace(0, first)
        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, YELLOW)
        // Sayfa görünümünde işaretlendi, kelimenin metin yeri biliniyor.
        val src = HighlightRef.sourceAfterMarkingSpot(null, base, 0, lines, link = place)
        assertEquals(listOf(first), painted(src, 0).map { it.whole })
        assertNull(HighlightRef.sourceAfterRemoving(src, place))
        // Sayfa görünümünden kaldırmak metin yerini de kaldırıyor.
        assertNull(HighlightRef.sourceAfterRemovingSpot(src, 0, lines))
    }

    @Test
    fun pdf_baskaSayfadaMetinYeriVarsa_kayitKaliyor() {
        val here = encodePlace(0, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val other = encodePlace(1, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, BLUE)
        val source = HighlightRef.withPlaces(HighlightRef.encodeSpot(base, 0, lines), listOf(here, other))
        val after = HighlightRef.sourceAfterRemoving(source, here)!!
        assertTrue(painted(after, 0).isEmpty())
        assertEquals(1, painted(after, 1).size)
        // Sayfa işareti başka bir geçişte olabilir: kalıyor, metinde gizli.
        assertTrue(HighlightRef.spot(after)!!.textHidden)
        assertEquals(1, HighlightRef.places(after).size)
    }

    @Test
    fun pdf_ayniSayfadaBaskaMetinYeriVarsa_sayfaIsaretiKaliyor() {
        val a = encodePlace(0, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val bStart = page[0]!!.indexOf("Kitap yine")
        val b = encodePlace(0, DocRange(DocPos(0, bStart), DocPos(0, bStart + 5)))
        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, BLUE)
        val source = HighlightRef.withPlaces(HighlightRef.encodeSpot(base, 0, lines), listOf(a, b))
        val after = HighlightRef.sourceAfterRemoving(source, a)!!
        assertEquals(listOf(bStart), painted(after, 0).map { it.whole.start.offset })
        assertEquals(0, HighlightRef.spot(after)?.page)
    }

    // --- Kaydın rengi: sarı yer eklemek mavi kaydı kırmızıya çevirmiyor ---

    @Test
    fun kayitRengi_sariEkleyinceDegismez() {
        fun p(i: Int) = encodePlace(0, DocRange(DocPos(0, i), DocPos(0, i + 3)))
        var src = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, BLUE), listOf(p(0)))
        src = HighlightRef.sourceAfterMarking(src, p(8), RED)
        src = HighlightRef.sourceAfterMarking(src, p(0), BLUE)
        val before = HighlightRef.color(src)
        src = HighlightRef.sourceAfterMarking(src, p(17), YELLOW)
        assertEquals(before, HighlightRef.color(src))
        assertEquals(YELLOW, HighlightRef.colorAt(src, p(17)))
        assertEquals(RED, HighlightRef.colorAt(src, p(8)))
    }
}

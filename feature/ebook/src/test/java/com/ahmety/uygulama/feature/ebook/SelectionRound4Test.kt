package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.decodePlace
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameHighlight
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dördüncü tur: cümle sınırı, yer başına renk, PDF metin görünümü tutarlılığı. */
class SelectionRound4Test {

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word))!!
        return t.substring(r.first, r.last + 1)
    }

    // --- 1. Üçlü dokunuş: cümle ---

    @Test
    fun kisaltmalar_unvanlarCumleyiBolmez() {
        val t = "Prof. Dr. Kahneman geldi. Sonra gitti."
        assertEquals("Prof. Dr. Kahneman geldi.", sentence(t, "Kahneman"))
        assertEquals("Sonra gitti.", sentence(t, "Sonra"))
        val av = "Av. Ayşe Yılmaz konuştu. Herkes dinledi."
        assertEquals("Av. Ayşe Yılmaz konuştu.", sentence(av, "Ayşe"))
        val gor = "Öğr. Gör. Ali Can derse girdi. Ders bitti."
        assertEquals("Öğr. Gör. Ali Can derse girdi.", sentence(gor, "Ali"))
        val bkz = "Ayrıntı için bkz. Bölüm 3 okunmalı. Sonra devam."
        assertEquals("Ayrıntı için bkz. Bölüm 3 okunmalı.", sentence(bkz, "Bölüm"))
    }

    @Test
    fun siradanKelimeVeTekHarf_cumleyiBitirir() {
        listOf(
            "Herkes böyle der. Ben inanmam." to "Herkes böyle der.",
            "Gidip kendin gör. Sonra konuşuruz." to "Gidip kendin gör.",
            "Babam her kış av. Sonra döner." to "Babam her kış av.",
            "Plan B. Sonra ne olacak?" to "Plan B.",
            "Cevap no. Then we left." to "Cevap no.",
            "Kitap, defter vb. Sonra eve döndük." to "Kitap, defter vb.",
        ).forEach { (t, first) ->
            assertEquals(t, first, sentence(t, t.substring(0, 2)))
            assertEquals(t, t.substring(first.length + 1), sentence(t, t.substring(first.length + 1, first.length + 3)))
        }
    }

    @Test
    fun basHarfVeSayiKisaltmalari_cumleyiBolmez() {
        val t = "A. Tversky ve D. Kahneman bunu yazdı. Sonra unutuldu."
        assertEquals("A. Tversky ve D. Kahneman bunu yazdı.", sentence(t, "Tversky"))
        val s = "Bu bilgi s. 45 üzerinde geçiyor. Sonra bakarız."
        assertEquals("Bu bilgi s. 45 üzerinde geçiyor.", sentence(s, "bilgi"))
        val no = "Oda No. 5 boştu. Girdik."
        assertEquals("Oda No. 5 boştu.", sentence(no, "Oda"))
        val vb = "Kalem vb. şeyler aldık. Bitti."
        assertEquals("Kalem vb. şeyler aldık.", sentence(vb, "Kalem"))
    }

    @Test
    fun ondalikVeKapanisTirnagi() {
        val t = "Fiyat 3.5 lira oldu. Sonra 1.000 kişi geldi."
        assertEquals("Fiyat 3.5 lira oldu.", sentence(t, "Fiyat"))
        assertEquals("Sonra 1.000 kişi geldi.", sentence(t, "kişi"))
        val q = "“Gel.” Sonra gitti."
        assertEquals("“Gel.”", sentence(q, "Gel"))
        assertEquals("Sonra gitti.", sentence(q, "Sonra"))
        val straight = "\"Gel.\" Sonra gitti."
        assertEquals("\"Gel.\"", sentence(straight, "Gel"))
    }

    @Test
    fun arapcaCumleSonlari() {
        val t = "ما اسمك؟ اسمي أحمد۔ وأنت."
        assertEquals("ما اسمك؟", sentence(t, "اسمك"))
        assertEquals("اسمي أحمد۔", sentence(t, "أحمد"))
        // İki kelimelik seçim paragrafın sonundaki ؟ ile bitiyorsa alınıyor.
        val p = "هل أنت بخير؟"
        val shown = snapDocSelection(listOf(p), DocPos(0, p.indexOf("أنت")), DocPos(0, p.indexOf("بخير") + 2))!!.shown
        assertEquals("أنت بخير؟", docText(listOf(p), shown))
    }

    @Test
    fun ucuncuDokunus_ciftDokunulanKelimeninCumlesi() {
        // Ekran sentenceAt'i bekleyen kelimenin başıyla çağırıyor: parmak
        // aynı paragrafın başka cümlesine inse de cümle o kelimeninki.
        val t = "İlk cümle kısa. İkinci cümle burada bitiyor."
        val word = wordRangeAt(t, t.indexOf("burada"))!!
        val r = sentenceAt(t, word.first)!!
        assertEquals("İkinci cümle burada bitiyor.", t.substring(r.first, r.last + 1))
    }

    // --- 2. Aynı metin, yer başına renk ---

    private val p = "bir gün bir adam bir kapı gördü."
    private val texts = listOf<String?>(p)
    private fun nth(word: String, n: Int): DocRange {
        var i = -1
        repeat(n + 1) { i = p.indexOf(word, i + 1) }
        return DocRange(DocPos(0, i), DocPos(0, i + word.length))
    }
    private val key = highlightKey("bir")

    private fun paint(source: String): List<HighlightColor?> {
        val raw = mapOf(key to HighlightRef.places(source))
        val marks = markRanges(
            texts,
            mapOf(key to HighlightRef.color(source)!!),
            placesInChapter(raw, 0),
            placeColorsInChapter(raw, 0),
        )[0]
        return (0..2).map { markAt(marks, nth("bir", it).start.offset)?.value }
    }

    private fun current(source: String, n: Int): HighlightColor? = markForPlace(
        mapOf(key to HighlightRef.color(source)!!),
        mapOf(key to HighlightRef.places(source)),
        "bir",
        encodePlace(0, nth("bir", n)),
        HighlightRef::placeColor,
    )

    private val first = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, YELLOW), listOf(encodePlace(0, nth("bir", 0))))

    @Test
    fun ikinciGecisBaskaRenk_ilkiDegismez() {
        val both = HighlightRef.sourceAfterMarking(first, encodePlace(0, nth("bir", 2)), BLUE)
        assertEquals(listOf(YELLOW, null, BLUE), paint(both))
        assertEquals(YELLOW, current(both, 0))
        assertNull(current(both, 1))
        assertEquals(BLUE, current(both, 2))
        // Kayıt tek (kelime kartı bir tane), son seçilen renk kaydın rengi.
        assertEquals(BLUE, HighlightRef.color(both))
        // Dört renk de birbirinden bağımsız.
        var s = first
        listOf(YELLOW, BLUE, GREEN).forEachIndexed { i, c -> s = HighlightRef.sourceAfterMarking(s, encodePlace(0, nth("bir", i)), c) }
        assertEquals(listOf(YELLOW, BLUE, GREEN), paint(s))
        s = HighlightRef.sourceAfterMarking(s, encodePlace(0, nth("bir", 1)), RED)
        assertEquals(listOf(YELLOW, RED, GREEN), paint(s))
    }

    @Test
    fun ayniRenkIkinciGecis_yerEklenir_eksiz() {
        val both = HighlightRef.sourceAfterMarking(first, encodePlace(0, nth("bir", 1)), YELLOW)
        assertEquals(listOf(YELLOW, YELLOW, null), paint(both))
        assertEquals(listOf(encodePlace(0, nth("bir", 0)), encodePlace(0, nth("bir", 1))), HighlightRef.places(both))
    }

    @Test
    fun birYeriKaldirmak_yalnizOnuKaldirir() {
        val both = HighlightRef.sourceAfterMarking(first, encodePlace(0, nth("bir", 2)), BLUE)
        val afterBlue = HighlightRef.sourceAfterRemoving(both, encodePlace(0, nth("bir", 2)))!!
        assertEquals(listOf(YELLOW, null, null), paint(afterBlue))
        // Kalan yerin rengi kaydın rengi oluyor, ek düşüyor.
        assertEquals(YELLOW, HighlightRef.color(afterBlue))
        assertEquals(listOf(encodePlace(0, nth("bir", 0))), HighlightRef.places(afterBlue))
        val afterYellow = HighlightRef.sourceAfterRemoving(both, encodePlace(0, nth("bir", 0)))!!
        assertEquals(listOf(null, null, BLUE), paint(afterYellow))
        // İşaretsiz geçişte kaldır hiçbir şey yapmıyor; son yer gidince kayıt siliniyor.
        assertEquals(both, HighlightRef.sourceAfterRemoving(both, encodePlace(0, nth("bir", 1))))
        assertNull(HighlightRef.sourceAfterRemoving(afterBlue, encodePlace(0, nth("bir", 0))))
        // Kutudan gelen yer eksiz; ekli yer de aynı yer sayılıyor.
        assertEquals(afterYellow, HighlightRef.sourceAfterRemoving(both, encodePlace(0, nth("bir", 0)) + "@GREEN"))
    }

    @Test
    fun eskiKayitlar_okunmayaDevam() {
        // Yerli ama eksiz eski kayıt: kaydın rengiyle, yalnız yerinde.
        assertEquals(listOf(YELLOW, null, null), paint(first))
        // Yersiz eski kayıt her yerde boyanıyor; renk değişince hepsi değişiyor (yer eklenmiyor).
        val legacy = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, GREEN)
        val recolored = HighlightRef.sourceAfterMarking(legacy, encodePlace(0, nth("bir", 1)), RED)
        assertEquals(RED, HighlightRef.color(recolored))
        assertTrue(HighlightRef.places(recolored).isEmpty())
        // Ekli yer de çözülüyor.
        val r = nth("bir", 2)
        assertEquals(3 to r, decodePlace(encodePlace(3, r) + "@BLUE"))
        assertEquals(BLUE, HighlightRef.placeColor(encodePlace(3, r) + "@BLUE"))
        assertNull(HighlightRef.placeColor(encodePlace(3, r)))
    }

    @Test
    fun sayfaGorunumuRengi_metinYerleriniDegistirmez() {
        // setPdfHighlight: sayfa işareti yeni renkle, metin yerleri eski renkleriyle.
        val textOnly = HighlightRef.sourceAfterMarking(first, encodePlace(0, nth("bir", 2)), BLUE)
        val kept = HighlightRef.places(HighlightRef.recolored(textOnly, RED))
        val pdf = HighlightRef.withPlaces(HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, RED), 9, 0f, 0f, 1f, 1f), kept)
        assertEquals(listOf(YELLOW, null, BLUE), paint(pdf))
        assertEquals(RED, HighlightRef.color(pdf))
    }

    // --- 5. PDF metin görünümü: boyalı == kutuda işaretli == kaldırılabilir ---

    private val pageText = "Bu sayfada kelime geçiyor ve kelime yine geçiyor."

    private fun mark(source: String) = PdfTextMark(
        key = highlightKey("kelime"),
        color = HighlightRef.color(source)!!,
        places = HighlightRef.places(source),
        spotPage = HighlightRef.spot(source)?.page,
    )

    /** Her sayfada her geçiş: boyalı mı, kutu rengi ne, kaldırınca kaynak değişiyor mu. */
    private fun assertConsistent(source: String, pages: IntRange) {
        val m = mark(source)
        pages.forEach { page ->
            val pm = pdfTextMarksFor(listOf(m), page)
            val spans = markRanges(listOf<String?>(pageText), pm.colors, pm.places, pm.placeColors)[0]
            var from = 0
            while (true) {
                val i = pageText.indexOf("kelime", from).takeIf { it >= 0 } ?: break
                from = i + 1
                val hit = markAt(spans, i + 1)
                val place = encodePlace(page, hit?.let { it.anchor ?: it.whole } ?: DocRange(DocPos(0, i), DocPos(0, i + 6)))
                val now = pdfTextCurrent(listOf(m), "kelime", place)
                assertEquals("sayfa $page, $i: boya == kutu", hit?.value, now)
                val removed = HighlightRef.sourceAfterRemoving(source, place)
                assertEquals("sayfa $page, $i: kaldırılabilir", hit != null, removed != source)
            }
        }
    }

    @Test
    fun pdfSayfaIsaretiVeBaskaSayfadaMetinYeri_tutarli() {
        val spot = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, RED), 3, 0f, 0f, 1f, 1f)
        val p5 = encodePlace(5, DocRange(DocPos(0, 11), DocPos(0, 17)))
        val source = HighlightRef.withPlaces(spot, listOf(p5))
        assertConsistent(source, 0..6)
        // Sayfa işaretinin sayfasında kaldırmak yalnız sayfa işaretini kaldırıyor.
        val onSpotPage = HighlightRef.sourceAfterRemoving(source, encodePlace(3, DocRange(DocPos(0, 11), DocPos(0, 17))))!!
        assertNull(HighlightRef.spot(onSpotPage))
        assertEquals(listOf(p5), HighlightRef.places(onSpotPage))
        // Yalnız sayfa işareti, yalnız metin yeri, ikisi de aynı sayfada, ekli renk.
        assertConsistent(spot, 0..6)
        assertConsistent(HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, BLUE), listOf(p5)), 0..6)
        assertConsistent(HighlightRef.withPlaces(spot, listOf(encodePlace(3, DocRange(DocPos(0, 29), DocPos(0, 35))))), 0..6)
        assertConsistent(HighlightRef.sourceAfterMarking(source, encodePlace(1, DocRange(DocPos(0, 29), DocPos(0, 35))), GREEN), 0..6)
    }

    @Test
    fun pdfSayfaIsaretininSayfasinda_renkDegistirmek_sayfaIsaretiniBoyar() {
        val spot = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, RED), 3, 0f, 0f, 1f, 1f)
        val p5 = encodePlace(5, DocRange(DocPos(0, 11), DocPos(0, 17)))
        val source = HighlightRef.withPlaces(spot, listOf(p5))
        val next = HighlightRef.sourceAfterMarking(source, encodePlace(3, DocRange(DocPos(0, 11), DocPos(0, 17))), BLUE)
        assertEquals(BLUE, HighlightRef.color(next))
        assertNotNull(HighlightRef.spot(next))
        // 5. sayfadaki yer kırmızı kalıyor.
        assertEquals(RED, HighlightRef.colorAt(next, p5))
        assertEquals(RED, pdfTextCurrent(listOf(mark(next)), "kelime", p5))
        assertEquals(BLUE, pdfTextCurrent(listOf(mark(next)), "kelime", encodePlace(3, DocRange(DocPos(0, 29), DocPos(0, 35)))))
    }

    @Test
    fun pdfSayfaGorunumundenKaldirmak_metinYerleriniKorur() {
        val spot = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, RED), 3, 0f, 0f, 1f, 1f)
        val p5 = encodePlace(5, DocRange(DocPos(0, 11), DocPos(0, 17)))
        val after = HighlightRef.sourceAfterRemovingSpot(HighlightRef.withPlaces(spot, listOf(p5)))!!
        assertNull(HighlightRef.spot(after))
        assertEquals(listOf(p5), HighlightRef.places(after))
        assertNull(HighlightRef.sourceAfterRemovingSpot(spot))
    }

    // --- 7. Önceki turlardan ---

    @Test
    fun noktaliNoktasizI_vePopulerBosluklar_depoEslesmesi() {
        assertFalse(sameHighlight("dış", "diş"))
        assertFalse(sameHighlight("Kır", "kir"))
        assertTrue(sameHighlight("KIR", "kır"))
        assertTrue(sameHighlight("İstanbul", "istanbul"))
        assertTrue(sameHighlight("kelime grubu", "kelime grubu"))
        assertTrue(sameHighlight("kelime\ngrubu", "kelime grubu"))
        assertFalse(sameHighlight("birinci\n\nikinci", "birinci ikinci"))
        listOf("3.5", "1.000", "2,5").forEach { n ->
            val t = "Değer $n oldu."
            val r = wordRangeAt(t, t.indexOf(n))!!
            assertEquals(n, t.substring(r.first, r.last + 1))
        }
    }
}

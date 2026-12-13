package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.markRanges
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Doğrulayıcı V5 (jest + PDF): 7. tur düzeltmelerinin bağımsız denetimi. */
class VerifierV5GesturesPdfTest {

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    private val failures = mutableListOf<String>()
    private fun check(name: String, expected: Any?, actual: Any?) {
        if (expected != actual) failures += "$name: beklenen <$expected> bulunan <$actual>"
    }

    @Test
    fun ucluDokunus_listedekiler() {
        check("25", "She was 25.", sentence("She was 25. He was 30.", "She"))
        check("90", "Sınavdan sonra 90.", sentence("Sınavdan sonra 90. Ertesi gün tatildi.", "Sınavdan"))
        check("CD", "I bought a CD.", sentence("I bought a CD. Then I left.", "bought"))
        check("DC", "He moved to DC.", sentence("He moved to DC. The city was cold.", "moved"))
        check("A", "He got an A.", sentence("He got an A. Then he left.", "got"))
        check("PlanB", "Plan B.", sentence("Plan B. Sonra gel.", "Plan"))
        check("VitC", "Vitamin C.", sentence("Vitamin C. Bitti.", "Vitamin"))
        check("II", "II. Abdülhamid geldi.", sentence("II. Abdülhamid geldi. Sonra.", "geldi"))
        check("XIV", "XIV. Louis geldi.", sentence("XIV. Louis geldi. Sonra.", "geldi"))
        check("1.Dünya", "1. Dünya Savaşı bitti.", sentence("1. Dünya Savaşı bitti. Sonra.", "bitti"))
        check("2.Bölüm", "Kitabın 2. Bölüm sonu.", sentence("Kitabın 2. Bölüm sonu. Sonra.", "sonu"))
        check("JFK", "John F. Kennedy came.", sentence("John F. Kennedy came. It rained.", "came"))
        check("AliB", "Ali B. Yılmaz geldi.", sentence("Ali B. Yılmaz geldi. Sonra.", "geldi"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** Listede olmayan ama aynı türden gerçek cümle sonları. */
    @Test
    fun ucluDokunus_ekCumleSonlari() {
        check("didI", "So did I.", sentence("So did I. Mary laughed.", "did"))
        check("isB", "The answer is B.", sentence("The answer is B. John was right.", "answer"))
        check("year", "Born in 1990.", sentence("Born in 1990. Dünya değişti.", "Born"))
        check("HenryVIII", "He met Henry VIII.", sentence("He met Henry VIII. Anne was there.", "met"))
        check("WWII", "It was World War II.", sentence("It was World War II. Paris fell.", "was"))
        check("IV", "He needed an IV.", sentence("He needed an IV. Nurses came.", "needed"))
        check("gradeA", "My grade was A.", sentence("My grade was A. Everyone cheered.", "grade"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // --- İki paragraf ---

    private fun drag(texts: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>): String {
        val s = snapDocSelection(
            texts,
            DocPos(a.first, texts[a.first]!!.indexOf(a.second) + 1),
            DocPos(b.first, texts[b.first]!!.indexOf(b.second) + 1),
        )!!
        return docText(texts, s.shown)
    }

    @Test
    fun ikiParagraf_tirnaklar() {
        check("q1", "Önce “bir\n\niki”", drag(listOf("Önce “bir", "iki” dedi."), 0 to "Önce", 1 to "iki"))
        // Açılış seçim dışında birinci paragrafta: kapanış içerde.
        check("q2", "“bir\n\niki” dedi.", drag(listOf("Ali “bir", "iki” dedi."), 0 to "bir", 1 to "dedi"))
        check("p1", "(bir\n\niki) dedi.", drag(listOf("Ali (bir", "iki) dedi."), 0 to "bir", 1 to "dedi"))
        // Üç paragraf: eş üçüncüde.
        check("q3", "Önce “bir\n\nara\n\niki”", drag(listOf("Önce “bir", "ara", "iki” dedi."), 0 to "Önce", 2 to "iki"))
        // Eşsiz tırnak ötekinde yoksa yine atılıyor.
        check("q4", "bir\n\niki", drag(listOf("Önce “bir", "iki dedi."), 0 to "bir", 1 to "iki"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // --- Kalem (kelime ↔ ifade) ---

    @Test
    fun kalem_yerSayfaIsaretiVeGizliBayrakKorunur() {
        val p1 = encodePlace(2, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val p2 = encodePlace(2, DocRange(DocPos(1, 0), DocPos(1, 5)))
        var src = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 9, BLUE), listOf(p1))
        src = HighlightRef.sourceAfterMarking(src, p2, GREEN)
        src = HighlightRef.sourceAfterMarkingSpot(src, HighlightRef.encode(HighlightRef.KIND_BOOK, 9, BLUE), 5, listOf(PdfRect(.1f, .1f, .2f, .2f)))
        src = HighlightRef.sourceAfterMarkingSpot(src, HighlightRef.encode(HighlightRef.KIND_BOOK, 9, YELLOW), 6, listOf(PdfRect(.1f, .1f, .2f, .2f)))
        val red = HighlightRef.withPen(src, RED)
        assertEquals(RED, HighlightRef.color(red))
        assertEquals(HighlightRef.places(src).map(HighlightRef::placeBody), HighlightRef.places(red).map(HighlightRef::placeBody))
        assertEquals(RED, HighlightRef.colorAt(red, p1))
        assertEquals(GREEN, HighlightRef.colorAt(red, p2))
        assertEquals(listOf(5, 6), HighlightRef.spots(red).map { it.page })
        assertEquals(listOf(RED, YELLOW), HighlightRef.spots(red).map { HighlightRef.spotColor(red, it) })
        assertEquals(HighlightRef.kind(src), HighlightRef.kind(red))
        assertEquals(HighlightRef.sourceId(src), HighlightRef.sourceId(red))
    }

    @Test
    fun eskiBicimSayfaIsaretiOkunur() {
        val old = "book:7;color=BLUE;yer=3:0.1,0.2,0.3,0.4"
        val s = HighlightRef.spot(old)!!
        assertEquals(3, s.page)
        assertEquals(0.1f, s.left)
        assertEquals(BLUE, HighlightRef.spotColor(old, s))
        val older = "book:7;color=BLUE;konum=1:0.0-0.5;yer=3:0.1,0.2,0.3,0.4|0.1,0.5,0.3,0.6"
        assertEquals(2, HighlightRef.spot(older)!!.lines.size)
        assertEquals(listOf("1:0.0-0.5"), HighlightRef.places(older))
        // Sayfa görünümünde yeni işaret eski işareti ve yeri korur.
        val next = HighlightRef.sourceAfterMarkingSpot(older, HighlightRef.encode(HighlightRef.KIND_BOOK, 7, RED), 8, listOf(PdfRect(.5f, .5f, .6f, .6f)))
        assertEquals(listOf(3, 8), HighlightRef.spots(next).map { it.page })
        assertEquals(BLUE, HighlightRef.colorAt(next, "1:0.0-0.5"))
        assertEquals(BLUE, HighlightRef.spotColor(next, HighlightRef.spots(next)[0]))
        assertEquals(RED, HighlightRef.spotColor(next, HighlightRef.spots(next)[1]))
    }

    // --- PDF senaryosu (madde 5) ---

    @Test
    fun pdf_madde5_senaryosu() {
        val pageText = listOf("Kitap başta. Ortada başka kitap var.")
        val base = { c: HighlightColor -> HighlightRef.encode(HighlightRef.KIND_BOOK, 1, c) }
        // Kelime sayfada iki kez: bağ yok.
        assertNull(pdfTextLink(pageText, 3, "Kitap"))
        // Önce metin görünümünde öteki geçiş sarı, sonra sayfa görünümünde ilk geçiş mavi.
        val other = encodePlace(3, DocRange(DocPos(0, 26), DocPos(0, 31)))
        var src: String? = HighlightRef.withPlaces(base(YELLOW), listOf(other))
        src = HighlightRef.sourceAfterMarkingSpot(src, base(BLUE), 3, listOf(PdfRect(.1f, .1f, .2f, .12f)))
        // Metin görünümünde 3. sayfada yalnız sarı yer boyanıyor.
        run {
            val pm = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", src)), 3)
            val spans = markRanges(pageText, pm.colors, pm.places, pm.placeColors).flatten()
            assertEquals(listOf(YELLOW), spans.map { it.value })
            assertEquals(YELLOW, pdfTextCurrent(listOfNotNull(pdfTextMarkOf("Kitap", src)), "Kitap", other))
        }
        // İkinci sayfada sayfa işareti: ilki kalmalı.
        src = HighlightRef.sourceAfterMarkingSpot(src, base(RED), 9, listOf(PdfRect(.3f, .3f, .4f, .32f)))
        assertEquals(listOf(3, 9), HighlightRef.spots(src).map { it.page })
        assertEquals(YELLOW, HighlightRef.colorAt(src, other))
        // Metin yerini kaldır: iki sayfa işareti de durur, kayıt durur.
        src = HighlightRef.sourceAfterRemoving(src, other)
        assertNotNull(src)
        assertEquals(listOf(3, 9), HighlightRef.spots(src).map { it.page })
        assertEquals(BLUE, HighlightRef.spotColor(src, HighlightRef.spots(src)[0]))
        // Metin görünümünde 3. sayfada kaldırılan kelime boyalı değil.
        val pm = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", src)), 3)
        assertTrue(markRanges(pageText, pm.colors, pm.places, pm.placeColors).flatten().isEmpty())
        // Sayfa görünümünde 3. sayfadan kaldır: 9. kalır.
        src = HighlightRef.sourceAfterRemovingSpot(src, 3, listOf(PdfRect(.1f, .1f, .2f, .12f)))
        assertEquals(listOf(9), HighlightRef.spots(src).map { it.page })
        // Başka yerde dokunmak hiçbir şey kaldırmaz.
        assertEquals(src, HighlightRef.sourceAfterRemovingSpot(src, 9, listOf(PdfRect(.8f, .8f, .9f, .9f))))
        assertNull(HighlightRef.sourceAfterRemovingSpot(src, 9, listOf(PdfRect(.3f, .3f, .4f, .32f))))
    }

    @Test
    fun pdf_bagliIsaret_metinGorunumundeRenkDegisir_ve_sayfaGorunumuRengi() {
        val pageText = listOf("Kalem burada. Başka şey var.")
        val link = pdfTextLink(pageText, 2, "kalem")!!
        val base = { c: HighlightColor -> HighlightRef.encode(HighlightRef.KIND_BOOK, 1, c) }
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, listOf(PdfRect(.1f, .1f, .2f, .12f)), link)
        val pm = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kalem", src)), 2)
        val spans = markRanges(pageText, pm.colors, pm.places, pm.placeColors).flatten()
        assertEquals(1, spans.size)
        assertEquals(BLUE, spans[0].value)
        src = HighlightRef.sourceAfterMarking(src, link, GREEN)
        assertEquals(GREEN, HighlightRef.spotColor(src, HighlightRef.spot(src)!!))
        // Aynı işarete sayfa görünümünde yeniden: tek işaret, tek yer.
        src = HighlightRef.sourceAfterMarkingSpot(src, base(RED), 2, listOf(PdfRect(.1f, .1f, .2f, .12f)), link)
        assertEquals(1, HighlightRef.spots(src).size)
        assertEquals(1, HighlightRef.places(src).size)
        assertEquals(RED, HighlightRef.colorAt(src, link))
        assertEquals(RED, HighlightRef.spotColor(src, HighlightRef.spot(src)!!))
    }

    @Test
    fun kartAnahtari() {
        assertTrue(!sameCardKey("dış", "diş"))
        assertTrue(!sameCardKey("Kır", "kir"))
        assertTrue(!sameCardKey("DIŞ", "diş"))
        assertTrue(sameCardKey("Dış", "dış"))
    }

    /** Kelime modülü kaydın rengine bakıyor (STUDIED_COLORS): görünen mavi işaret varken kart düşmemeli. */
    @Test
    fun pdf_cokluSayfaIsareti_kelimeKartiRengi() {
        val base = { c: HighlightColor -> HighlightRef.encode(HighlightRef.KIND_BOOK, 1, c) }
        val r = listOf(PdfRect(.1f, .1f, .2f, .12f))
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, r)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 5, r)
        check("maviGorunurkenKayitRengi", true, HighlightRef.color(src) in HighlightRef.STUDIED_COLORS)
        var src2 = HighlightRef.sourceAfterMarkingSpot(null, base(YELLOW), 2, r)
        src2 = HighlightRef.sourceAfterMarkingSpot(src2, base(BLUE), 5, r)
        val left = HighlightRef.sourceAfterRemovingSpot(src2, 5, r)!!
        check("yalnizSariKalinca", false, HighlightRef.color(left) in HighlightRef.STUDIED_COLORS)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}

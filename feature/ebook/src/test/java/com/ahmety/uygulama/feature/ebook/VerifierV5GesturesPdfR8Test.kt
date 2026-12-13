package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Doğrulayıcı V5 (jest + PDF), 8. tur: bağımsız denetim. */
class VerifierV5GesturesPdfR8Test {

    private val failures = mutableListOf<String>()
    private fun check(name: String, expected: Any?, actual: Any?) {
        if (expected != actual) failures += "$name: beklenen <$expected> bulunan <$actual>"
    }

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    @Test
    fun ucluDokunus_gercekCumleSonlari() {
        check("henry", "Then came Henry VIII.", sentence("Then came Henry VIII. Elizabeth followed.", "came"))
        check("kate", "She was 25.", sentence("She was 25. Kate was 30.", "She"))
        check("year", "Yıl 1990.", sentence("Yıl 1990. Dünya değişti.", "Yıl"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun ucluDokunus_birlesikKalanlar() {
        check("sultan", "Sultan II. Mehmed geldi.", sentence("Sultan II. Mehmed geldi. Sonra.", "geldi"))
        check("dedem", "Dedem I. Dünya Savaşı'nda savaştı.", sentence("Dedem I. Dünya Savaşı'nda savaştı. Sonra.", "savaştı"))
        check("XX", "Biz XX. Yüzyılda yaşadık.", sentence("Biz XX. Yüzyılda yaşadık. Sonra.", "yaşadık"))
        check("20.", "Bu, 20. Yüzyıl'ın sorunu.", sentence("Bu, 20. Yüzyıl'ın sorunu. Sonra.", "sorunu"))
        check("Dr", "Dr. A. Smith came.", sentence("Dr. A. Smith came. It rained.", "came"))
        check("tversky", "A. Tversky ve D. Kahneman yazdı.", sentence("A. Tversky ve D. Kahneman yazdı. Sonra.", "yazdı"))
        check("3.5", "Boyu 3.5 metre.", sentence("Boyu 3.5 metre. Sonra.", "metre"))
        check("kral", "Kral XIV. Louis öldü.", sentence("Kral XIV. Louis öldü. Sonra.", "öldü"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // --- İki paragraf tırnak ---

    private fun drag(texts: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>): String {
        val s = snapDocSelection(
            texts,
            DocPos(a.first, texts[a.first]!!.indexOf(a.second) + 1),
            DocPos(b.first, texts[b.first]!!.indexOf(b.second) + 1),
        )!!
        return docText(texts, s.shown)
    }

    @Test
    fun ikiParagraf_tirnakCesitleri() {
        check("guillemet", "Önce «bir\n\niki»", drag(listOf("Önce «bir", "iki» dedi."), 0 to "Önce", 1 to "iki"))
        check("paren-in", "Önce (bir\n\niki)", drag(listOf("Önce (bir", "iki) dedi."), 0 to "Önce", 1 to "iki"))
        check("apos", "Ali'nin “evi\n\nbüyük”", drag(listOf("Ali'nin “evi", "büyük” dedi."), 0 to "Ali", 1 to "büyük"))
        check("closeOnlyFirst", "“bir\n\niki”", drag(listOf("Önce “bir", "iki” dedi."), 0 to "bir", 1 to "iki"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun ikiParagraf_kapaliCiftlerGenislemez() {
        // Aradaki her şey seçimde; iki yandaki kapalı çiftler eksiksiz.
        check("ayni", "“bir” y\n\nz “iki”", drag(listOf("x “bir” y", "z “iki” w"), 0 to "bir", 1 to "iki"))
        check("parens", "(bir) y\n\nz (iki)", drag(listOf("x (bir) y", "z (iki) w"), 0 to "bir", 1 to "iki"))
        check("karisik", "«bir» y\n\nz “iki”", drag(listOf("x «bir» y", "z “iki” w"), 0 to "bir", 1 to "iki"))
        check("duz", "\"bir\" y\n\nz \"iki\"", drag(listOf("x \"bir\" y", "z \"iki\" w"), 0 to "bir", 1 to "iki"))
        check("tekParagraf", "«bir» y z “iki”", drag(listOf("x «bir» y z “iki” w"), 0 to "bir", 0 to "iki"))
        check("ucParagraf", "“bir” y\n\nara\n\nz “iki”", drag(listOf("x “bir” y", "ara", "z “iki” w"), 0 to "bir", 2 to "iki"))
        check("ic", "“bir (x)\n\niki”", drag(listOf("Önce “bir (x)", "iki” dedi."), 0 to "bir", 1 to "iki"))
        check("eksik", "bir\n\niki", drag(listOf("Önce “bir", "iki (dedi."), 0 to "bir", 1 to "iki"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // --- Çekirdek tablo: tekrar eden metin, yer başına renk ---

    private val unit = "o geldi. Bu “dış” kapı (ışık) 3.5 kat, Ali'nin evi; İzmir’de “diş” var."
    private val texts: List<String?> = listOf("$unit $unit", "$unit $unit", "$unit $unit", "قرأ الطالب الكتاب. قرأ الطالب الكتاب.")

    private fun pos(para: Int, word: String, nth: Int, inside: Int = 0): DocPos {
        val t = texts[para]!!
        var i = t.indexOf(word)
        repeat(nth) { i = t.indexOf(word, i + 1) }
        require(i >= 0) { "$word $nth" }
        return DocPos(para, i + inside)
    }

    private data class Case(val name: String, val a1: DocPos, val b1: DocPos, val a2: DocPos, val b2: DocPos)

    private val cases = listOf(
        Case("harf-bas", pos(0, "o geldi", 0), pos(0, "o geldi", 0), pos(0, "o geldi", 1), pos(0, "o geldi", 1)),
        Case("kelime-orta", pos(0, "kapı", 0, 1), pos(0, "kapı", 0, 2), pos(1, "kapı", 1, 1), pos(1, "kapı", 1, 2)),
        Case("tirnak", pos(0, "dış", 0, 1), pos(0, "dış", 0, 1), pos(0, "dış", 1, 1), pos(0, "dış", 1, 1)),
        Case("parantez", pos(0, "ışık", 0, 1), pos(0, "ışık", 0, 2), pos(2, "ışık", 1, 1), pos(2, "ışık", 1, 2)),
        Case("ondalik", pos(0, "3.5", 0, 1), pos(0, "3.5", 0, 1), pos(1, "3.5", 0, 1), pos(1, "3.5", 0, 1)),
        Case("kesme", pos(0, "Ali'nin", 0, 4), pos(0, "Ali'nin", 0, 5), pos(1, "Ali'nin", 1, 4), pos(1, "Ali'nin", 1, 5)),
        Case("cok-kelime", pos(0, "Bu", 0), pos(0, "kat", 0, 1), pos(0, "Bu", 1), pos(0, "kat", 1, 1)),
        Case("son-kelime", pos(0, "var", 1, 1), pos(0, "var", 1, 1), pos(1, "var", 1, 1), pos(1, "var", 1, 1)),
        Case("paragraf", pos(0, "o geldi", 0), pos(0, "var", 1, 2), pos(2, "o geldi", 0), pos(2, "var", 1, 2)),
        Case("iki-paragraf", pos(0, "İzmir", 1, 1), pos(1, "kapı", 0, 1), pos(1, "İzmir", 1, 1), pos(2, "kapı", 0, 1)),
        Case("rtl", pos(3, "الطالب", 0, 1), pos(3, "الطالب", 0, 2), pos(3, "الطالب", 1, 1), pos(3, "الطالب", 1, 2)),
    )

    private fun paint(title: String, source: String): List<List<com.ahmety.uygulama.core.designsystem.MarkSpan<HighlightColor>>> {
        val byKey = mapOf(highlightKey(title) to HighlightRef.places(source))
        return markRanges(
            texts,
            mapOf(highlightKey(title) to HighlightRef.color(source)!!),
            placesInChapter(byKey, 4),
            placeColorsInChapter(byKey, 4),
        )
    }

    private fun spansOf(r: DocRange, painted: List<List<com.ahmety.uygulama.core.designsystem.MarkSpan<HighlightColor>>>) =
        painted.flatten().filter { it.whole == r }

    @Test
    fun cekirdekTablo_tekrarliMetin_yerBasinaRenk() {
        val colors = listOf(YELLOW, BLUE, GREEN, RED)
        for (c in cases) {
            val s1 = snapDocSelection(texts, c.a1, c.b1)!!.shown
            val s2 = snapDocSelection(texts, c.a2, c.b2)!!.shown
            val t1 = docText(texts, s1)
            val t2 = docText(texts, s2)
            check("${c.name}: ayni metin", t1, t2)
            if (t1 != t2) continue
            val p1 = encodePlace(4, s1)
            val p2 = encodePlace(4, s2)
            for (first in colors) for (second in colors) {
                val n = "${c.name}[$t1] $first/$second"
                var src = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, first), listOf(p1))
                src = HighlightRef.sourceAfterMarking(src, p2, second)
                var painted = paint(t1, src)
                val total = painted.flatten().map { it.whole }.distinct()
                check("$n: yalniz iki yer", setOf(s1, s2), total.toSet())
                check("$n: ilk renk", setOf(first), spansOf(s1, painted).map { it.value }.toSet())
                check("$n: ikinci renk", setOf(second), spansOf(s2, painted).map { it.value }.toSet())
                // Dokunma: ilk yerin ortası o yeri açar.
                val sp = spansOf(s1, painted).firstOrNull()
                if (sp != null) {
                    val hit = markAt(painted[sp.para], sp.range.first + (sp.range.last - sp.range.first) / 2)
                    check("$n: dokun", s1, hit?.whole)
                }
                val studied = first in HighlightRef.STUDIED_COLORS || second in HighlightRef.STUDIED_COLORS
                check("$n: kayit rengi calisma", studied, HighlightRef.color(src) in HighlightRef.STUDIED_COLORS)
                // Kalem değişimi (kart düğmesi): yerler korunur, yalnız mavi/kırmızı değişir.
                val pen = HighlightRef.withPen(src, RED)
                painted = paint(t1, pen)
                check("$n: kalem yerler", setOf(s1, s2), painted.flatten().map { it.whole }.toSet())
                val exp1 = if (first in HighlightRef.STUDIED_COLORS) RED else first
                val exp2 = if (second in HighlightRef.STUDIED_COLORS) RED else second
                check("$n: kalem renk1", setOf(exp1), spansOf(s1, painted).map { it.value }.toSet())
                check("$n: kalem renk2", setOf(exp2), spansOf(s2, painted).map { it.value }.toSet())
                // İlkini kaldır: ikincisi kendi renginde kalır, kayıt rengi görünen renk.
                val left = HighlightRef.sourceAfterRemoving(src, p1)
                assertNotNull(n, left)
                painted = paint(t1, left!!)
                check("$n: kaldir sonra", listOf(s2), painted.flatten().map { it.whole }.distinct())
                check("$n: kalan renk", setOf(second), spansOf(s2, painted).map { it.value }.toSet())
                check("$n: kayit=kalan", second, HighlightRef.color(left))
                // Hiç işaretlenmemiş üçüncü bir yerde kaldır: hiçbir şey değişmez.
                val ghost = encodePlace(4, DocRange(DocPos(2, 0), DocPos(2, 1)))
                check("$n: hayalet", left, HighlightRef.sourceAfterRemoving(left, ghost))
            }
        }
        assertTrue(failures.take(40).joinToString("\n") + "\n(${failures.size})", failures.isEmpty())
    }

    // --- PDF madde 5 ---

    private val base = { c: HighlightColor -> HighlightRef.encode(HighlightRef.KIND_BOOK, 1, c) }
    private val r1 = listOf(PdfRect(.1f, .1f, .2f, .12f))
    private val r2 = listOf(PdfRect(.5f, .5f, .6f, .52f))

    @Test
    fun pdf_bagliSayfaIsareti_baskaGecisKaldirilinca_kalir() {
        val pageText = listOf("Kitap başta. Ortada başka kitap var.")
        // Sayfa işaretinin metin yeri: ilk geçiş.
        val first = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val other = encodePlace(3, DocRange(DocPos(0, 26), DocPos(0, 31)))
        var src: String? = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, r1, first)
        src = HighlightRef.sourceAfterMarking(src!!, other, YELLOW)
        val removed = HighlightRef.sourceAfterRemoving(src, other)
        assertNotNull(removed)
        check("spot kaldi", listOf(3), HighlightRef.spots(removed).map { it.page })
        check("bagli yer kaldi", listOf(HighlightRef.placeBody(first)), HighlightRef.places(removed).map(HighlightRef::placeBody))
        check("renk", BLUE, HighlightRef.color(removed))
        val pm = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", removed)), 3)
        val spans = markRanges(pageText, pm.colors, pm.places, pm.placeColors).flatten()
        check("metinde ilk gecis", listOf(0..4), spans.map { it.range })
        // Bağlı yeri metin görünümünde kaldır: sayfa işareti gider, kayıt silinir.
        check("bagli kaldir", null, HighlightRef.sourceAfterRemoving(removed, first))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun pdf_ucSayfa_herSayfaBirIsaret_tekTekKaldir() {
        var src: String? = null
        val pages = listOf(2 to BLUE, 5 to YELLOW, 9 to GREEN)
        for ((p, c) in pages) src = HighlightRef.sourceAfterMarkingSpot(src, base(c), p, r1)
        // Aynı sayfada başka yer: ikinci işaret.
        src = HighlightRef.sourceAfterMarkingSpot(src, base(RED), 5, r2)
        check("sayfalar", listOf(2, 5, 9, 5), HighlightRef.spots(src).map { it.page })
        check("renkler", listOf(BLUE, YELLOW, GREEN, RED), HighlightRef.spots(src).map { HighlightRef.spotColor(src, it) })
        check("kayit calisilir", true, HighlightRef.color(src) in HighlightRef.STUDIED_COLORS)
        src = HighlightRef.sourceAfterRemovingSpot(src, 5, r1)
        check("5-sari gitti", listOf(2 to BLUE, 9 to GREEN, 5 to RED), HighlightRef.spots(src).map { it.page to HighlightRef.spotColor(src, it) })
        src = HighlightRef.sourceAfterRemovingSpot(src, 2, r1)
        src = HighlightRef.sourceAfterRemovingSpot(src, 5, r2)
        check("yalniz yesil", listOf(9 to GREEN), HighlightRef.spots(src).map { it.page to HighlightRef.spotColor(src, it) })
        check("kayit yesil", GREEN, HighlightRef.color(src))
        // Kalem değişimi sayfa işaretini korur.
        val pen = HighlightRef.withPen(HighlightRef.sourceAfterMarkingSpot(src, base(BLUE), 4, r1), RED)
        check("kalem", listOf(9 to GREEN, 4 to RED), HighlightRef.spots(pen).map { it.page to HighlightRef.spotColor(pen, it) })
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun kartAnahtari_turkce() {
        check("Işık/işık", false, sameCardKey("Işık", "işık"))
        check("İzmir/izmir", true, sameCardKey("İzmir", "izmir"))
        check("KIR/kır", true, sameCardKey("KIR", "kır"))
        check("KIR/kir", false, sameCardKey("KIR", "kir"))
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}

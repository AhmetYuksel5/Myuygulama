package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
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
import org.junit.Assert.assertTrue
import org.junit.Test

/** Doğrulayıcı V5 (jest + PDF), 9. tur: bağımsız denetim. */
class VerifierV5GesturesPdfR9Test {

    private val failures = mutableListOf<String>()
    private fun check(name: String, expected: Any?, actual: Any?) {
        if (expected != actual) failures += "$name: beklenen <$expected> bulunan <$actual>"
    }
    private fun done() = assertTrue(failures.take(40).joinToString("\n") + "\n(${failures.size})", failures.isEmpty())

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    // --- Madde 3: sıra sayısı / baş harf ---

    @Test
    fun madde3_gercekCumleSonlariAyrilir() {
        val cases = listOf(
            "She was 25. He was 30." to "She was 25.",
            "Ondan sonra 90. Ertesi gün geldi." to "Ondan sonra 90.",
            "I bought a CD. Then I left." to "I bought a CD.",
            "He moved to DC. The city was cold." to "He moved to DC.",
            "He got an A. Then he left." to "He got an A.",
            "Plan B. Sonra gittik." to "Plan B.",
            "Vitamin C. Bitti işte." to "Vitamin C.",
            "World War II. Peace came." to "World War II.",
            "So did I. Then we left." to "So did I.",
            "Bölüm 2. Sonra geldi." to "Bölüm 2.",
            "He scored 3. Kate cried." to "He scored 3.",
            "The answer is B. Kate laughed." to "The answer is B.",
            "He was the XIV. Then he left." to "He was the XIV.",
            "Louis XIV. The king died." to "Louis XIV.",
            "Chapter IV. The end came." to "Chapter IV.",
            "Yıl 1990. Dünya değişti." to "Yıl 1990.",
            "It cost 20. Seasons changed." to "It cost 20.",
        )
        for ((t, first) in cases) check(t, first, sentence(t, t.substringBefore(' ')))
        done()
    }

    @Test
    fun madde3_birlesikKalanlar() {
        val cases = listOf(
            "II. Abdülhamid tahta çıktı. Sonra.",
            "Kral XIV. Louis öldü. Sonra.",
            "Dedem 1. Dünya Savaşı'nda savaştı. Sonra.",
            "Kitabın 2. Bölüm'ünü okudum. Sonra.",
            "John F. Kennedy was shot. It rained.",
            "Ali B. Yılmaz geldi. Sonra.",
            "I. Dünya Savaşı başladı. Sonra.",
            "Ahmet 15. Kat'ta oturur. Sonra.",
            "Takım 2. Lig'e düştü. Sonra.",
            "Sultan II. Mehmed geldi. Sonra.",
        )
        for (t in cases) {
            val expected = t.substringBefore(". Sonra.").substringBefore(". It rained.") + "."
            check(t, expected, sentence(t, t.substringBefore(' ')))
        }
        done()
    }

    // --- Madde 4: iki paragraf tırnak/parantez ---

    private fun drag(texts: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>): String {
        val s = snapDocSelection(
            texts,
            DocPos(a.first, texts[a.first]!!.indexOf(a.second) + 1),
            DocPos(b.first, texts[b.first]!!.indexOf(b.second) + 1),
        )!!
        return docText(texts, s.shown)
    }

    @Test
    fun madde4_paragraflarArasiEsles() {
        check("istek", "Önce “bir\n\niki”", drag(listOf("Önce “bir", "iki” dedi."), 0 to "Önce", 1 to "iki"))
        check("icerde", "Önce “bir\n\niki” dedi.", drag(listOf("Önce “bir", "iki” dedi."), 0 to "Önce", 1 to "dedi"))
        check("parantez", "(bir\n\niki) dedi.", drag(listOf("(bir", "iki) dedi."), 0 to "bir", 1 to "dedi"))
        check("ters", "“bir iki\n\nüç” dört.", drag(listOf("“bir iki", "üç” dört."), 0 to "iki", 1 to "dört"))
        check("uc", "“bir\n\nara\n\niki”", drag(listOf("x “bir", "ara", "iki” y"), 0 to "bir", 2 to "iki"))
        // Düz tırnak sayımı paragrafta sıfırlanıyor: iki yandaki tırnak birlikte düşüyor (eşsiz tırnak kalmıyor).
        val duz = drag(listOf("x \"bir", "iki\" y"), 0 to "bir", 1 to "iki")
        check("duz cift", 0, duz.count { it == '"' } % 2)
        check("duzTek", "\"bir iki\"", drag(listOf("x \"bir iki\" y"), 0 to "bir", 0 to "iki"))
        done()
    }

    // --- Çekirdek tablo (başka metin): baş/orta/son, tek harf, ı/i, kesme, ondalık, RTL ---

    private val unit = "“Işık” geldi; (dış) ve diş 2.75 kez, Ayşe'nin a evi. Sonra o kır."
    private val texts: List<String?> = listOf("$unit $unit", "$unit $unit", "$unit $unit", "«مرحبا» قال الولد. «مرحبا» قال الولد.")

    private fun pos(para: Int, word: String, nth: Int, inside: Int = 0): DocPos {
        val t = texts[para]!!
        var i = t.indexOf(word)
        repeat(nth) { i = t.indexOf(word, i + 1) }
        require(i >= 0) { "$word $nth" }
        return DocPos(para, i + inside)
    }

    private data class Case(val name: String, val a1: DocPos, val b1: DocPos, val a2: DocPos, val b2: DocPos)

    private val cases = listOf(
        Case("bas-tirnak", pos(0, "Işık", 0, 1), pos(0, "Işık", 0, 1), pos(0, "Işık", 1, 2), pos(0, "Işık", 1, 2)),
        Case("dis", pos(0, "dış", 0, 1), pos(0, "dış", 0, 1), pos(2, "dış", 1, 1), pos(2, "dış", 1, 1)),
        Case("dis-i", pos(0, "diş", 0, 1), pos(0, "diş", 0, 1), pos(1, "diş", 0, 1), pos(1, "diş", 0, 1)),
        Case("ondalik", pos(0, "2.75", 0, 2), pos(0, "2.75", 0, 2), pos(0, "2.75", 1, 3), pos(0, "2.75", 1, 3)),
        Case("kesme", pos(0, "Ayşe'nin", 0, 1), pos(0, "Ayşe'nin", 0, 6), pos(1, "Ayşe'nin", 1, 1), pos(1, "Ayşe'nin", 1, 6)),
        Case("tek-harf", pos(0, " a evi", 0, 1), pos(0, " a evi", 0, 1), pos(1, " a evi", 1, 1), pos(1, " a evi", 1, 1)),
        Case("son-kelime", pos(0, "kır", 1, 2), pos(0, "kır", 1, 2), pos(2, "kır", 1, 2), pos(2, "kır", 1, 2)),
        Case("cok-satir", pos(0, "geldi", 0, 1), pos(0, "evi", 0, 1), pos(1, "geldi", 1, 1), pos(1, "evi", 1, 1)),
        Case("paragraf", pos(0, "Işık", 0, 0), pos(0, "kır", 1, 2), pos(2, "Işık", 0, 0), pos(2, "kır", 1, 2)),
        Case("iki-paragraf", pos(0, "Sonra", 1, 1), pos(1, "geldi", 0, 1), pos(1, "Sonra", 1, 1), pos(2, "geldi", 0, 1)),
        Case("rtl", pos(3, "مرحبا", 0, 2), pos(3, "مرحبا", 0, 2), pos(3, "مرحبا", 1, 2), pos(3, "مرحبا", 1, 2)),
    )

    private fun paint(title: String, source: String): List<List<MarkSpan<HighlightColor>>> {
        val byKey = mapOf(highlightKey(title) to HighlightRef.places(source))
        return markRanges(texts, mapOf(highlightKey(title) to HighlightRef.color(source)!!), placesInChapter(byKey, 7), placeColorsInChapter(byKey, 7))
    }

    @Test
    fun cekirdekTablo_ikinciMetin_kelimeKartiEtkilesimi() {
        val colors = listOf(YELLOW, BLUE, GREEN, RED)
        for (c in cases) {
            val s1 = snapDocSelection(texts, c.a1, c.b1)!!.shown
            val s2 = snapDocSelection(texts, c.a2, c.b2)!!.shown
            val t1 = docText(texts, s1)
            check("${c.name}: ayni metin", t1, docText(texts, s2))
            if (t1 != docText(texts, s2)) continue
            val p1 = encodePlace(7, s1)
            val p2 = encodePlace(7, s2)
            for (first in colors) for (second in colors) {
                val n = "${c.name}[$t1] $first/$second"
                var src = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, first), listOf(p1))
                src = HighlightRef.sourceAfterMarking(src, p2, second)
                val painted = paint(t1, src)
                check("$n: iki yer", setOf(s1, s2), painted.flatten().map { it.whole }.toSet())
                val sp = painted.flatten().first { it.whole == s2 }
                check("$n: dokun 2", s2, markAt(painted[sp.para], sp.range.last)?.whole)
                check("$n: dokun 2 renk", second, markAt(painted[sp.para], sp.range.last)?.value)
                // Kelime kartını silmek (VocabRepository.removeStudied): yalnız mavi/kırmızı yerler gider.
                val rest = HighlightRef.sourceWithoutColors(src, HighlightRef.STUDIED_COLORS)
                val keep = listOf(s1 to first, s2 to second).filter { it.second !in HighlightRef.STUDIED_COLORS }
                if (keep.isEmpty()) {
                    check("$n: sil kayit", null, rest)
                } else {
                    val p = paint(t1, rest!!)
                    check("$n: sil kalan", keep.toSet(), p.flatten().map { it.whole to it.value }.toSet())
                    check("$n: sil kart dustu", false, HighlightRef.color(rest) in HighlightRef.STUDIED_COLORS)
                }
                // Kalem iki kez: kayıt aynı kalır (yerler, renkler).
                if (HighlightRef.color(src) in HighlightRef.STUDIED_COLORS) {
                    val back = HighlightRef.withPen(HighlightRef.withPen(src, RED), BLUE)
                    val exp = listOf(s1 to first, s2 to second).map { (r, col) -> r to (if (col in HighlightRef.STUDIED_COLORS) BLUE else col) }
                    check("$n: kalem gidis-donus", exp.toSet(), paint(t1, back).flatten().map { it.whole to it.value }.toSet())
                }
            }
        }
        done()
    }

    // --- Madde 2: kayıt eşleşmesi ---

    @Test
    fun madde2_kayitBulma() {
        data class E(val title: String)
        val records = listOf(E("dış"), E("diş"), E("kır"), E("kir"))
        check("DIŞ", "dış", records.findHighlight("DIŞ") { it.title }?.title)
        check("diş", "diş", records.findHighlight("diş") { it.title }?.title)
        check("KIR", "kır", records.findHighlight("KIR") { it.title }?.title)
        check("Kir", "kir", records.findHighlight("Kir") { it.title }?.title)
        check("Kır/kir", false, sameCardKey("Kır", "kir"))
        check("İZMİR/izmir", true, sameCardKey("İZMİR", "izmir"))
        done()
    }

    // --- Madde 5: PDF ---

    private val base = { c: HighlightColor -> HighlightRef.encode(HighlightRef.KIND_BOOK, 1, c) }
    private val r1 = listOf(PdfRect(.1f, .1f, .2f, .12f))
    private val r2 = listOf(PdfRect(.5f, .5f, .6f, .52f))

    @Test
    fun madde5_sayfaIsaretleri() {
        // İki sayfada sayfa işareti, ikincisi ilkini silmiyor.
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, r1)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 7, r2)
        check("iki sayfa", listOf(3, 7), HighlightRef.spots(src).map { it.page })
        // Bağsız sayfa işareti (sayfada birden çok geçiş): metin görünümünde o sayfadaki her geçiş boyalı.
        val pageText = listOf("Kitap başta. Ortada başka kitap var.")
        val pm = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", src)), 3)
        check("bagsiz boyama", listOf(0..4, 26..30), markRanges(pageText, pm.colors, pm.places, pm.placeColors).flatten().map { it.range })
        // Bağlı sayfa işareti (sayfa 3) + başka geçişte metin yeri: o yer kaldırılınca sayfa işareti kalır.
        val first = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val other = encodePlace(3, DocRange(DocPos(0, 26), DocPos(0, 31)))
        var linked = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, r1, first)
        linked = HighlightRef.sourceAfterMarkingSpot(linked, base(YELLOW), 7, r2)
        val marked = HighlightRef.sourceAfterMarking(linked, other, GREEN)
        val removed = HighlightRef.sourceAfterRemoving(marked, other)
        check("spotlar kaldi", listOf(3, 7), HighlightRef.spots(removed).map { it.page })
        check("kart kaldi", BLUE, HighlightRef.color(removed))
        // Sayfa 7'deki sayfa işaretini kaldır: sayfa 3 kalır.
        val r = HighlightRef.sourceAfterRemovingSpot(removed, 7, r2)
        check("yalniz 3", listOf(3 to BLUE), HighlightRef.spots(r).map { it.page to HighlightRef.spotColor(r, it) })
        // Kalem ve kart silme: sarı sayfa işareti kalır, mavi gider.
        val pen = HighlightRef.withPen(src!!, RED)
        check("kalem", listOf(3 to RED, 7 to YELLOW), HighlightRef.spots(pen).map { it.page to HighlightRef.spotColor(pen, it) })
        val del = HighlightRef.sourceWithoutColors(src, HighlightRef.STUDIED_COLORS)
        check("kart sil", listOf(7 to YELLOW), HighlightRef.spots(del).map { it.page to HighlightRef.spotColor(del, it) })
        check("kart sil renk", YELLOW, HighlightRef.color(del))
        done()
    }
}

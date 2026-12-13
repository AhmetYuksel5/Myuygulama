package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.decodePlace
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markFor
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameHighlight
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * İkinci düzeltme turu: işaretin yeri, Türkçe ı/i, boş paragraf, cümle
 * sınırı, sayılar ve kayıt biçimi. Her matris durumu seçim → metin → kayıt
 * (anahtar + yer, kayıt biçiminden geçerek) → yeniden boyama zinciriyle.
 */
class SelectionRound2Test {

    private val shot = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."
    private val second = "İnsanlar o yıllarda Kahneman’ın kitabını okudu ve ‘tren kazası’ dedi; o da öyle."

    private fun at(texts: List<String?>, p: Int, word: String, inside: Int = 1, nth: Int = 0): DocPos {
        var i = texts[p]!!.indexOf(word)
        repeat(nth) { i = texts[p]!!.indexOf(word, i + 1) }
        require(i >= 0) { word }
        return DocPos(p, i + inside.coerceAtMost(word.length - 1))
    }

    /**
     * Ekranın yaptığını taklit eder: seçimi kurar, kutu metnini alır, kaydı
     * [HighlightRef] biçimine yazıp geri okur, yeniden boyar. Boyanan her
     * parça seçimin boyanan parçasıyla birebir aynı olmalı; dokununca aynı
     * aralık ve aynı metin açılmalı.
     */
    private fun roundTrip(
        texts: List<String?>,
        a: DocPos,
        b: DocPos,
        color: HighlightColor,
        chapter: Int = 3,
    ): String {
        val snapped = snapDocSelection(texts, a, b)
        assertNotNull(snapped)
        val range = snapped!!.shown
        val text = docText(texts, range)
        // Kayıt: başlık + kaynak alanındaki yer.
        val source = HighlightRef.withPlaces(
            HighlightRef.encode(HighlightRef.KIND_BOOK, 7, color),
            listOf(encodePlace(chapter, range)),
        )
        assertEquals(color, HighlightRef.color(source))
        assertEquals(7L, HighlightRef.sourceId(source))
        val key = highlightKey(text)
        val places = placesInChapter(mapOf(key to HighlightRef.places(source)), chapter)
        val marks = markRanges(texts, mapOf(key to HighlightRef.color(source)!!), places)

        val expected = texts.indices.mapNotNull { i -> texts[i]?.let { t -> range.paintIn(i, t)?.let { i to it } } }
        val painted = marks.flatMapIndexed { p, l -> l.map { p to it.range } }
        assertEquals("«$text»", expected, painted)
        expected.forEach { (p, r) ->
            val hit = markAt(marks[p], r.first)
            assertEquals(range, hit?.whole)
            assertEquals(color, hit?.value)
            assertEquals(text, docText(texts, hit!!.whole))
        }
        // Başka bölümde bu işaret boyanmıyor.
        val elsewhere = markRanges(texts, mapOf(key to color), placesInChapter(mapOf(key to HighlightRef.places(source)), chapter + 1))
        assertTrue(elsewhere.all { it.isEmpty() })
        return text
    }

    // --- Matris: dört renk × konum × kapsam ---

    @Test
    fun matris_dortRenk_herKonum_herKapsam() {
        val texts = listOf<String?>(shot, second)
        HighlightColor.entries.forEach { c ->
            // Tek harf (tek harfli kelime) başta, ortada, sonda.
            assertEquals("o", roundTrip(texts, at(texts, 1, " o ", 1), at(texts, 1, " o ", 1), c))
            assertEquals("o", roundTrip(texts, at(texts, 1, " o ", 1, nth = 1), at(texts, 1, " o ", 2, nth = 1), c))
            // Tek kelime: paragraf başı, ortası, sonu.
            assertEquals("Bu", roundTrip(texts, DocPos(0, 0), DocPos(0, 1), c))
            assertEquals("bakanların", roundTrip(texts, at(texts, 0, "bakanların", 3), at(texts, 0, "bakanların", 5), c))
            assertEquals("tekrarlanamadı", roundTrip(texts, at(texts, 0, "tekrarlanamadı", 4), at(texts, 0, "tekrarlanamadı", 4), c))
            // Bir kelimenin içinde başlayıp biten seçim: kelimenin tamamı.
            assertEquals("karşılaştırırken", roundTrip(listOf("Onları karşılaştırırken bakın."), DocPos(0, 9), DocPos(0, 14), c))
            // Bir satır içinde birkaç kelime; tırnaklar ikisi birden.
            assertEquals("Bunlara “sosyal priming”", roundTrip(texts, at(texts, 0, "Bunlara", 1), at(texts, 0, "priming", 3), c))
            // Ekran görüntüsündeki çok satırlı seçim.
            assertEquals(
                "bakanların daha bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” " +
                    "(fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
                roundTrip(texts, at(texts, 0, "bakanların", 2), at(texts, 0, "değiştirmesi", 3), c),
            )
            // Paragraf sonu: nokta dahil.
            assertEquals(
                "bu bulguların çoğu tekrarlanamadı.",
                roundTrip(texts, at(texts, 0, "bu bulguların", 0), at(texts, 0, "tekrarlanamadı", 13), c),
            )
            // Bütün paragraf.
            assertEquals(shot, roundTrip(texts, DocPos(0, 0), DocPos(0, shot.length), c))
            // İki paragraf, iki yönde.
            val two = roundTrip(texts, at(texts, 0, "itibaren", 2), at(texts, 1, "kitabını", 2), c)
            assertTrue(two, two.startsWith("itibaren") && two.endsWith("kitabını") && "\n\n" in two)
            assertEquals(two, roundTrip(texts, at(texts, 1, "kitabını", 2), at(texts, 0, "itibaren", 2), c))
        }
    }

    @Test
    fun ayniKelimeIkiYerde_yalnizSecilenler() {
        val texts = listOf<String?>("Bir gün bir adam bir kavram buldu.")
        val second = snapDocSelection(texts, at(texts, 0, "bir", 1), at(texts, 0, "bir", 1))!!.shown
        val third = snapDocSelection(texts, at(texts, 0, "bir", 1, nth = 1), at(texts, 0, "bir", 1, nth = 1))!!.shown
        val key = highlightKey("bir")
        val marks = markRanges(texts, mapOf(key to HighlightColor.BLUE), mapOf(key to listOf(second, third)))
        assertEquals(listOf(second.partIn(0, 100), third.partIn(0, 100)), marks[0].map { it.range })
        // Yeri olmayan eski kayıt eskisi gibi her yerde (Bir dahil).
        assertEquals(3, markRanges(texts, mapOf(key to HighlightColor.BLUE))[0].size)
    }

    @Test
    fun kitapYenidenAyristirildi_yerKaydi_ayniParagraftaEnYakin() {
        val old = listOf<String?>("Bir gün bir adam bir kavram buldu.")
        val place = snapDocSelection(old, at(old, 0, "bir", 1, nth = 1), at(old, 0, "bir", 1, nth = 1))!!.shown
        // Paragrafın başına iki karakter eklenmiş.
        val now = listOf<String?>("— Bir gün bir adam bir kavram buldu.")
        val key = highlightKey("bir")
        val marks = markRanges(now, mapOf(key to HighlightColor.RED), mapOf(key to listOf(place)))
        val want = now[0]!!.indexOf("bir", now[0]!!.indexOf("bir") + 1)
        assertEquals(listOf(want until want + 3), marks[0].map { it.range })
    }

    @Test
    fun bosParagrafArada_ikiParagraflikIsaret_boyanir() {
        val texts: List<String?> = "Birinci paragraf bitti.\n\n\n\nİkinci paragraf başladı.".split("\n\n")
        val r = snapDocSelection(texts, at(texts, 0, "paragraf", 2), at(texts, 2, "paragraf", 2))!!.shown
        val text = docText(texts, r)
        assertEquals("paragraf bitti.\n\nİkinci paragraf", text)
        // Yeri olmadan da (eski kayıt) bulunuyor: boş paragraf atlanıyor.
        val marks = markRanges(texts, mapOf(highlightKey(text) to HighlightColor.GREEN))
        assertEquals(listOf(8 until 23), marks[0].map { it.range })
        assertTrue(marks[1].isEmpty())
        assertEquals(listOf(0 until 15), marks[2].map { it.range })
    }

    @Test
    fun ozneyeUzunBasis_obekIsaretiAcilir() {
        val texts = listOf<String?>(shot)
        val phrase = snapDocSelection(texts, at(texts, 0, "sosyal", 1), at(texts, 0, "priming", 2))!!.shown
        val key = highlightKey(docText(texts, phrase))
        assertEquals("“sosyal priming”", docText(texts, phrase))
        val marks = markRanges(texts, mapOf(key to HighlightColor.YELLOW), mapOf(key to listOf(phrase)))
        assertEquals(phrase, markAt(marks[0], shot.indexOf("sosyal") + 2)?.whole)
    }

    // --- Türkçe ı / i ---

    @Test
    fun turkceI_ayriKelimeler_ayriIsaret() {
        assertFalse(sameHighlight("dış", "diş"))
        assertFalse(sameHighlight("kir", "Kır"))
        assertTrue(sameHighlight("Işık", "ışık"))
        assertTrue(sameHighlight("It was", "it was"))
        assertTrue(sameHighlight("İstanbul", "istanbul"))
        assertTrue(sameHighlight("para resmine", "para resmine"))
        assertTrue(sameHighlight(" sosyal\npriming ", "sosyal priming"))
        val texts = listOf<String?>("Evin dış kapısı açıktı ve diş hekimi bekliyordu. Işık yandı, ışık söndü.")
        val marks = markRanges(texts, mapOf(highlightKey("dış") to 1, highlightKey("ışık") to 2))
        val painted = marks[0].map { texts[0]!!.substring(it.range.first, it.range.last + 1) }.sorted()
        assertEquals(listOf("Işık", "dış", "ışık"), painted)
        val colors = mapOf(highlightKey("Işık") to HighlightColor.RED)
        assertEquals(HighlightColor.RED, colors.markFor("ışık"))
        assertNull(colors.markFor("işik"))
    }

    // --- Cümle (üçüncü dokunuş) ---

    @Test
    fun cumle_kapanisTirnagiVeParantez() {
        val t = "“Gel.” Sonra gitti. (Bir daha dönmedi.) Oran 3.5 idi. Mr. Smith geldi."
        fun s(word: String) = sentenceAt(t, t.indexOf(word) + 1)!!.let { t.substring(it.first, it.last + 1) }
        assertEquals("“Gel.”", s("Gel"))
        assertEquals("Sonra gitti.", s("Sonra"))
        assertEquals("(Bir daha dönmedi.)", s("daha"))
        assertEquals("Oran 3.5 idi.", s("Oran"))
    }

    // --- Sayılar ---

    @Test
    fun sayilar_ciftDokunusBolmez() {
        listOf("3.5", "1.000", "2,5", "%50").forEach { n ->
            val t = "Oran $n kişiydi."
            val r = wordRangeAt(t, t.indexOf(n) + n.length - 1)!!
            assertEquals(n.removePrefix("%"), t.substring(r.first, r.last + 1))
        }
        // Sayıdan sonraki cümle noktası sayıya katılmıyor.
        val t = "Yıl 1990. Sonra"
        val r = wordRangeAt(t, t.indexOf("1990"))!!
        assertEquals("1990", t.substring(r.first, r.last + 1))
    }

    // --- Kayıt biçimi ---

    @Test
    fun yerKaydi_bicim() {
        val r = DocRange(DocPos(3, 12), DocPos(4, 7))
        val raw = encodePlace(2, r)
        assertEquals(2 to r, decodePlace(raw))
        assertNull(decodePlace("bozuk"))
        val pdf = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 5, HighlightColor.BLUE), 1, 0f, 0f, 1f, 1f)
        val withPlace = HighlightRef.withPlaces(pdf, listOf(raw, raw, encodePlace(0, r)))
        assertEquals(listOf(raw, encodePlace(0, r)), HighlightRef.places(withPlace))
        assertEquals(HighlightColor.BLUE, HighlightRef.color(withPlace))
        assertNotNull(HighlightRef.spot(withPlace))
        // Bir yer çıkarılınca öteki kalıyor; hepsi çıkınca alan siliniyor.
        assertEquals(listOf(encodePlace(0, r)), HighlightRef.places(HighlightRef.withPlaces(withPlace, listOf(encodePlace(0, r)))))
        assertEquals(pdf, HighlightRef.withPlaces(withPlace, emptyList()))
        assertTrue(HighlightRef.places("book:1;color=RED").isEmpty())
        // Yeri olmayan kayıt haritaya girmiyor (her yerde boyanır).
        assertEquals(emptyMap<String, List<DocRange>>(), placesInChapter(mapOf("a" to emptyList()), 0))
    }
}

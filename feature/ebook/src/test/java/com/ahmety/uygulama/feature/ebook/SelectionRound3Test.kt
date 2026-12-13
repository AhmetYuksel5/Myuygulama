package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.inWordAt
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Üçüncü tur: tırnak/parantez "ikisi ya da hiçbiri", kısaltmalı cümle,
 * işaretin son harfine dokunma, aynı kelimenin ikinci geçişi.
 */
class SelectionRound3Test {

    private val shot = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."
    private val p2 = "“Gel,” dedi o. Kahneman’ın kitabında ‘tren kazası’ yazıyordu (3.5 puan); o da öyle. " +
        "He said \"hello world\" and left."

    private fun sel(texts: List<String?>, a: DocPos, b: DocPos): String =
        docText(texts, snapDocSelection(texts, a, b)!!.shown)

    private fun at(texts: List<String?>, p: Int, word: String, inside: Int = 1): DocPos {
        val i = texts[p]!!.indexOf(word)
        require(i >= 0) { word }
        return DocPos(p, i + inside)
    }

    /** Kelime içinde olmayan (kesme değil) tırnak/parantez sayıları dengeli mi. */
    private fun balanced(t: String): Boolean {
        fun count(c: Char) = t.indices.count { t[it] == c && !inWordAt(t, it) }
        return count('“') == count('”') && count('(') == count(')') &&
            count('‘') == count('’') && count('"') % 2 == 0
    }

    /** Seç → kutu → kaydet → yeniden boya → dokun (her harfin iki yarısına). */
    private fun roundTrip(texts: List<String?>, a: DocPos, b: DocPos, color: HighlightColor): String {
        val range = snapDocSelection(texts, a, b)!!.shown
        val dialog = docText(texts, range)
        val tinted = texts.indices.mapNotNull { i ->
            texts[i]?.let { t -> range.paintIn(i, t)?.let { t.substring(it.first, it.last + 1) } }
        }.joinToString("\n\n")
        assertEquals(tinted, dialog)
        val key = highlightKey(dialog)
        val source = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, color), listOf(encodePlace(0, range)))
        val marks = markRanges(
            texts,
            mapOf(key to HighlightRef.color(source)!!),
            placesInChapter(mapOf(key to HighlightRef.places(source)), 0),
        )
        val redrawn = marks.flatMapIndexed { p, l -> l.map { texts[p]!!.substring(it.range.first, it.range.last + 1) } }
            .joinToString("\n\n")
        assertEquals(dialog, redrawn)
        marks.forEachIndexed { p, l ->
            l.forEach { span ->
                // Sol yarı: offset; son harfin sağ yarısı: last + 1.
                (span.range.first..span.range.last + 1).forEach { off ->
                    val hit = markAt(marks[p], off)
                    assertNotNull("dokunuş $off «$dialog»", hit)
                    assertEquals(color, hit!!.value)
                    assertEquals(dialog, docText(texts, hit.whole))
                }
            }
        }
        // Kutu bu yeri işaretli görüyor; kayıtlı yerden kaldırmak kaydı siler.
        val raw = mapOf(key to HighlightRef.places(source))
        assertEquals(color, markForPlace(mapOf(key to color), raw, dialog, encodePlace(0, range)))
        assertNull(HighlightRef.sourceAfterRemoving(source, encodePlace(0, range)))
        return dialog
    }

    @Test
    fun herKelimeCifti_ikiYon_dengeliVeKelimelerTam() {
        val texts = listOf<String?>(shot, null, p2)
        val starts = texts.indices.flatMap { p ->
            val t = texts[p] ?: return@flatMap emptyList()
            t.indices.filter { inWordAt(t, it) && (it == 0 || !inWordAt(t, it - 1)) }.map { DocPos(p, it) }
        }
        for (x in starts.indices) for (y in x until starts.size) {
            val a = starts[x]
            val b = DocPos(starts[y].para, starts[y].offset + 1)
            val fwd = snapDocSelection(texts, a, b)!!
            val back = snapDocSelection(texts, b, a)!!
            assertEquals(fwd, back)
            val shown = docText(texts, fwd.shown)
            val words = docText(texts, fwd.words)
            assertTrue("kelimeler düşmüş: «$words» / «$shown»", shown.contains(words))
            assertTrue("dengesiz: «$shown»", balanced(shown))
            assertTrue(fwd.shown.start <= fwd.words.start && fwd.words.end <= fwd.shown.end)
        }
    }

    @Test
    fun dortRenk_matris() {
        val t = listOf<String?>(shot, null, p2)
        HighlightColor.entries.forEach { c ->
            // Paragraf başı, ortası, sonu.
            assertEquals("Bu", roundTrip(t, DocPos(0, 0), DocPos(0, 1), c))
            assertEquals("literatürünün", roundTrip(t, at(t, 0, "literatürünün", 3), at(t, 0, "literatürünün", 5), c))
            assertEquals("çoğu tekrarlanamadı.", roundTrip(t, at(t, 0, "çoğu", 1), DocPos(0, shot.length), c))
            // Tek harf: kelimenin içinde başlayıp biten seçim tam kelime.
            assertEquals("o", roundTrip(t, at(t, 2, " o.", 1), at(t, 2, " o.", 2), c))
            assertEquals("tekrarlanamadı", roundTrip(t, at(t, 0, "tekrarlanamadı", 4), at(t, 0, "tekrarlanamadı", 5), c))
            // Ekran görüntüsündeki iki satır: başı ve sonu boyanan yerle aynı.
            assertEquals(
                "bakanların daha bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” " +
                    "(fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
                roundTrip(t, at(t, 0, "bakanların", 0), at(t, 0, "değiştirmesi", 12), c),
            )
            // Eşi uzaktaki parantez ve virgülden sonraki tırnak.
            assertEquals(
                "“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
                roundTrip(t, at(t, 0, "priming", 2), at(t, 0, "fark", 2), c),
            )
            assertEquals(
                "(fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi) dendi",
                roundTrip(t, at(t, 0, "davranışı", 1), at(t, 0, "dendi", 2), c),
            )
            // İki paragraf, iki yön.
            assertEquals("tekrarlanamadı.\n\n“Gel,”", roundTrip(t, at(t, 0, "tekrarlanamadı", 2), at(t, 2, "Gel", 1), c))
            assertEquals("tekrarlanamadı.\n\n“Gel,”", roundTrip(t, at(t, 2, "Gel", 1), at(t, 0, "tekrarlanamadı", 2), c))
            // Düz tırnak.
            assertEquals("\"hello world\" and", roundTrip(t, at(t, 2, "world", 1), at(t, 2, "and", 1), c))
            assertEquals("\"hello world\"", roundTrip(t, at(t, 2, "hello", 1), at(t, 2, "world", 1), c))
            assertEquals("‘tren kazası’", roundTrip(t, at(t, 2, "tren", 1), at(t, 2, "kazası", 1), c))
            assertEquals("Kahneman’ın", roundTrip(t, at(t, 2, "Kahneman", 1), at(t, 2, "Kahneman", 2), c))
        }
    }

    @Test
    fun virgulVeNoktaliKapanis_ikiTirnakBirlikte() {
        val a = listOf<String?>("Sonra “Gel,” dedi ve gitti.")
        assertEquals("Sonra “Gel,”", sel(a, at(a, 0, "Sonra"), at(a, 0, "Gel")))
        val d = listOf<String?>("“Bekle, geliyorum” dedi.")
        assertEquals("“Bekle, geliyorum” dedi.", sel(d, at(d, 0, "geliyorum"), at(d, 0, "dedi")))
        val n = listOf<String?>("Adam “Bitti.” dedi ve çıktı.")
        assertEquals("Adam “Bitti.”", sel(n, at(n, 0, "Adam"), at(n, 0, "Bitti")))
    }

    @Test
    fun esiOlmayanParantez_kelimeAtilmaz() {
        // Metnin kendisinde eşi olmayan iç parantez: kelimeler kalıyor.
        val t = listOf<String?>("Liste 1) elma 2) armut diye gider.")
        assertEquals("elma 2) armut", sel(t, at(t, 0, "elma"), at(t, 0, "armut")))
        // Eşi olmayan kapanış seçimin hemen dışındaysa alınmıyor.
        assertEquals("Liste 1", sel(t, at(t, 0, "Liste"), at(t, 0, "1", 1)))
    }

    @Test
    fun kisaltmalar_cumleyiBolmez() {
        fun sentence(t: String, word: String): String {
            val r = sentenceAt(t, t.indexOf(word))!!
            return t.substring(r.first, r.last + 1)
        }
        val a = "Önce geldi. Prof. Dr. Kahneman 2002'de ödül aldı. Sonra yazdı."
        assertEquals("Prof. Dr. Kahneman 2002'de ödül aldı.", sentence(a, "ödül"))
        assertEquals("Önce geldi.", sentence(a, "Önce"))
        assertEquals("Sonra yazdı.", sentence(a, "yazdı"))
        val b = "A. Tversky ve D. Kahneman çalıştı. Elma, armut vb. meyveler var."
        assertEquals("A. Tversky ve D. Kahneman çalıştı.", sentence(b, "Kahneman"))
        assertEquals("Elma, armut vb. meyveler var.", sentence(b, "meyveler"))
        val c = "“Gel.” Sonra gitti. Not 3.5 oldu."
        assertEquals("“Gel.”", sentence(c, "Gel"))
        assertEquals("Not 3.5 oldu.", sentence(c, "Not"))
    }

    @Test
    fun tekHarfliIsaret_herIkiYari() {
        val texts = listOf<String?>("Ben o da öyle dedim.")
        val i = texts[0]!!.indexOf(" o ") + 1
        val r = snapDocSelection(texts, DocPos(0, i), DocPos(0, i + 1))!!.shown
        val key = highlightKey(docText(texts, r))
        val marks = markRanges(texts, mapOf(key to HighlightColor.RED), mapOf(key to listOf(r)))
        assertNotNull(markAt(marks[0], i))
        assertNotNull(markAt(marks[0], i + 1))
        assertNull(markAt(marks[0], i + 2))
        assertNull(markAt(marks[0], i - 1))
    }

    @Test
    fun ikinciGecis_kutuVeKaldir() {
        val t = listOf<String?>("Bir gün bir adam bir kavram buldu.")
        val text = t[0]!!
        val first = DocRange(DocPos(0, text.indexOf("bir")), DocPos(0, text.indexOf("bir") + 3))
        val second = DocRange(DocPos(0, text.lastIndexOf("bir")), DocPos(0, text.lastIndexOf("bir") + 3))
        val key = highlightKey("bir")
        val colors = mapOf(key to HighlightColor.GREEN)
        val source = HighlightRef.withPlaces("book:1;color=GREEN", listOf(encodePlace(0, first)))
        val raw = mapOf(key to HighlightRef.places(source))
        assertNull(markForPlace(colors, raw, "bir", encodePlace(0, second)))
        assertEquals(HighlightColor.GREEN, markForPlace(colors, raw, "bir", encodePlace(0, first)))
        // Yersiz (eski) işaret her yerde işaretli.
        assertEquals(HighlightColor.GREEN, markForPlace(colors, emptyMap(), "bir", encodePlace(0, second)))
        assertEquals(HighlightColor.GREEN, markForPlace(colors, raw, "bir", null))
        // İşaretsiz yerden kaldırmak hiçbir şeyi değiştirmiyor.
        assertEquals(source, HighlightRef.sourceAfterRemoving(source, encodePlace(0, second)))
        // İki yerden biri kaldırılınca öteki kalıyor.
        val both = HighlightRef.withPlaces(source, listOf(encodePlace(0, first), encodePlace(0, second)))
        assertEquals(listOf(encodePlace(0, first)), HighlightRef.places(HighlightRef.sourceAfterRemoving(both, encodePlace(0, second))))
        assertNull(HighlightRef.sourceAfterRemoving(source, null))
    }

    @Test
    fun pdfSayfaIsareti_yalnizKendiSayfasindanKaldirilir() {
        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 1, HighlightColor.BLUE)
        val spot = HighlightRef.encodeSpot(source = base, page = 3, left = 0f, top = 0f, right = 1f, bottom = 1f)
        val elsewhere = encodePlace(5, DocRange(DocPos(0, 0), DocPos(0, 3)))
        val here = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 3)))
        assertEquals(spot, HighlightRef.sourceAfterRemoving(spot, elsewhere))
        assertNull(HighlightRef.sourceAfterRemoving(spot, here))
        val marks = listOf(PdfTextMark(highlightKey("bir"), HighlightColor.BLUE, emptyList(), 3))
        assertNull(pdfTextCurrent(marks, "bir", elsewhere))
        assertEquals(HighlightColor.BLUE, pdfTextCurrent(marks, "bir", here))
    }

    @Test
    fun kaymisMetin_kayitliYerAnchorOlarakDoner() {
        val old = listOf<String?>("Bir gün bir adam geldi.")
        val stored = DocRange(DocPos(0, 8), DocPos(0, 11)) // ikinci "bir"
        assertEquals("bir", docText(old, stored))
        val shifted = listOf<String?>("Bir sabah bir adam geldi.")
        val key = highlightKey("bir")
        val spans = markRanges(shifted, mapOf(key to HighlightColor.RED), mapOf(key to listOf(stored)))
        val span = spans[0].single()
        assertEquals(stored, span.anchor)
        assertEquals("bir", docText(shifted, span.whole))
        assertTrue(span.whole != stored)
    }
}

package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markFor
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import com.ahmety.uygulama.core.designsystem.markForPlace
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bağımsız doğrulayıcı V2: metin çıkarma, noktalama, dört renkte kayıt ve
 * yeniden boyama, tekrar eden metin, iki paragraf. Ekranın yolunu taklit
 * ediyor: snapDocSelection → docText (kutu) → kayıt biçimi → markRanges →
 * markAt (dokunuş).
 */
class SelectionVerifierV2Test {

    private val shot = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."
    private val p2 = "“Gel,” dedi o. Kahneman’ın kitabında ‘tren kazası’ yazıyordu (3.5 puan); o da öyle."

    private fun pos(texts: List<String?>, p: Int, word: String, inside: Int = 1, nth: Int = 0): DocPos {
        var i = texts[p]!!.indexOf(word)
        repeat(nth) { i = texts[p]!!.indexOf(word, i + 1) }
        require(i >= 0) { word }
        return DocPos(p, i + inside.coerceIn(0, word.length))
    }

    /** Seç → kutu metni → kaydet → yeniden boya → dokun; hepsi aynı mı. */
    private fun full(texts: List<String?>, a: DocPos, b: DocPos, color: HighlightColor): String {
        val sel = snapDocSelection(texts, a, b)
        assertNotNull(sel)
        val range = sel!!.shown
        val dialog = docText(texts, range)
        // Seçim boyası (paintIn) ile kutu metni birebir.
        val tinted = texts.indices.mapNotNull { i ->
            texts[i]?.let { t -> range.paintIn(i, t)?.let { t.substring(it.first, it.last + 1) } }
        }.joinToString("\n\n")
        assertEquals(tinted, dialog)
        val source = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, color), listOf(encodePlace(0, range)))
        val title = dialog.trim()
        val key = highlightKey(title)
        val marks = markRanges(
            texts,
            mapOf(key to HighlightRef.color(source)!!),
            placesInChapter(mapOf(key to HighlightRef.places(source)), 0),
        )
        val redrawn = marks.flatMapIndexed { p, l -> l.map { texts[p]!!.substring(it.range.first, it.range.last + 1) } }
            .joinToString("\n\n")
        assertEquals("redraw «$dialog»", dialog, redrawn)
        marks.forEachIndexed { p, l ->
            l.forEach { span ->
                (span.range).forEach { off ->
                    val hit = markAt(marks[p], off)!!
                    assertEquals(color, hit.value)
                    assertEquals(dialog, docText(texts, hit.whole))
                }
            }
        }
        return dialog
    }

    @Test
    fun ekranGoruntusu_tamParagraf_dortRenk() {
        val t = listOf<String?>(shot)
        HighlightColor.entries.forEach { c ->
            assertEquals(
                "bakanların daha bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” " +
                    "(fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
                full(t, pos(t, 0, "bakanların", 0), pos(t, 0, "değiştirmesi)", 13), c),
            )
            // Ters yönde sürükleme aynı sonucu vermeli.
            assertEquals(
                full(t, pos(t, 0, "bakanların", 4), pos(t, 0, "değiştirmesi", 6), c),
                full(t, pos(t, 0, "değiştirmesi", 6), pos(t, 0, "bakanların", 4), c),
            )
            assertEquals("“sosyal priming”", full(t, pos(t, 0, "sosyal", 2), pos(t, 0, "priming", 2), c))
            assertEquals(
                "“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
                full(t, pos(t, 0, "priming", 2), pos(t, 0, "fark", 2), c),
            )
            assertEquals("1990'larda", full(t, pos(t, 0, "1990", 1), pos(t, 0, "1990", 2), c))
            assertEquals("2012'den", full(t, pos(t, 0, "2012'den", 6), pos(t, 0, "2012'den", 6), c))
            assertEquals("yürüdüğü", full(t, pos(t, 0, "yürüdüğü", 3), pos(t, 0, "yürüdüğü", 3), c))
            // Virgül alınmıyor.
            assertEquals("yavaş yürüdüğü", full(t, pos(t, 0, "yavaş", 1), pos(t, 0, "yürüdüğü,", 9), c))
            // Paragraf başı, sonu.
            assertEquals("Bu konu", full(t, DocPos(0, 0), pos(t, 0, "konu", 2), c))
            assertEquals("çoğu tekrarlanamadı.", full(t, pos(t, 0, "çoğu", 0), DocPos(0, shot.length), c))
            assertEquals(shot, full(t, DocPos(0, 0), DocPos(0, shot.length), c))
        }
    }

    @Test
    fun tirnak_kesme_sayi_tekHarf_dortRenk() {
        val t = listOf<String?>(p2)
        HighlightColor.entries.forEach { c ->
            assertEquals("o", full(t, pos(t, 0, " o.", 1), pos(t, 0, " o.", 2), c))
            assertEquals("o", full(t, pos(t, 0, "; o ", 2), pos(t, 0, "; o ", 2), c))
            assertEquals("Kahneman’ın", full(t, pos(t, 0, "Kahneman", 2), pos(t, 0, "Kahneman", 3), c))
            assertEquals("‘tren kazası’", full(t, pos(t, 0, "tren", 1), pos(t, 0, "kazası", 2), c))
            assertEquals("“Gel,” dedi o.", full(t, DocPos(0, 0), pos(t, 0, " o.", 2), c))
            assertEquals("3.5", full(t, pos(t, 0, "3.5", 0), pos(t, 0, "3.5", 0), c))
            assertEquals("(3.5 puan)", full(t, pos(t, 0, "3.5", 0), pos(t, 0, "puan", 2), c))
            assertEquals("o da öyle.", full(t, pos(t, 0, "; o ", 2), DocPos(0, p2.length), c))
        }
    }

    @Test
    fun ikiParagraf_dortRenk_ikiYon() {
        val t = listOf<String?>(shot, null, p2) // arada resim
        HighlightColor.entries.forEach { c ->
            val fwd = full(t, pos(t, 0, "tekrarlanamadı", 3), pos(t, 2, "Gel", 1), c)
            // Araya virgül girse de kapanış tırnağı bulunuyor.
            assertEquals("tekrarlanamadı.\n\n“Gel,”", fwd)
            val back = full(t, pos(t, 2, "Gel", 1), pos(t, 0, "tekrarlanamadı", 3), c)
            assertEquals(fwd, back)
            assertEquals(
                "itibaren bu bulguların çoğu tekrarlanamadı.\n\n“Gel,” dedi o. Kahneman’ın",
                full(t, pos(t, 0, "itibaren", 0), pos(t, 2, "Kahneman", 3), c),
            )
        }
    }

    @Test
    fun arapca_harekeli_tekKelime_ve_ifade() {
        val ar = "قَالَ الرَّجُلُ: «مَرْحَبًا بِكُمْ» ثُمَّ ذَهَبَ."
        val t = listOf<String?>(ar)
        val w = wordRangeAt(ar, ar.indexOf("الرَّجُلُ") + 4)!!
        assertEquals("الرَّجُلُ", ar.substring(w.first, w.last + 1))
        assertEquals("«مَرْحَبًا بِكُمْ»", full(t, pos(t, 0, "مَرْحَبًا", 2), pos(t, 0, "بِكُمْ", 2), HighlightColor.BLUE))
    }

    @Test
    fun ayniMetinIkiKez_secilenYerBoyanir_digeriBoyanmaz() {
        val t = listOf<String?>("Bir kavram, bir kavram daha ve bir kavram.")
        val second = snapDocSelection(t, pos(t, 0, "bir kavram", 1, nth = 0), pos(t, 0, "bir kavram", 8, nth = 0))!!.shown
        val key = highlightKey(docText(t, second))
        val marks = markRanges(t, mapOf(key to HighlightColor.RED), mapOf(key to listOf(second)))
        assertEquals(listOf(second.partIn(0, 999)), marks[0].map { it.range })
    }

    /**
     * İkinci geçişi seçince kutu "şu anki renk" göstermiyor (yer de
     * karşılaştırılıyor), aynı renge basmak yer ekliyor; "kaldır" kayıtlı
     * yerlerde olmayan yerden çağrılırsa hiçbir şeyi silmiyor.
     */
    @Test
    fun hata_ikinciGecis_kutudaIlkGecisinRengiGorunuyor() {
        val t = listOf<String?>("Bir gün bir adam bir kavram buldu.")
        val first = snapDocSelection(t, pos(t, 0, "bir", 1, nth = 0), pos(t, 0, "bir", 1, nth = 0))!!.shown
        val third = snapDocSelection(t, pos(t, 0, "bir", 1, nth = 1), pos(t, 0, "bir", 1, nth = 1))!!.shown
        val key = highlightKey("bir")
        val colors = mapOf(key to HighlightColor.BLUE)
        val places = mapOf(key to listOf(first))
        // Üçüncü "bir" boyalı değil...
        val marks = markRanges(t, colors, places)
        assertTrue(marks[0].none { third.partIn(0, 999) == it.range })
        // ...kutu da onu işaretli saymıyor (aynı renge dokunmak yer ekler)...
        val rawPlaces = mapOf(key to listOf(encodePlace(0, first)))
        assertNull(markForPlace(colors, rawPlaces, docText(t, third), encodePlace(0, third)))
        assertEquals(HighlightColor.BLUE, markForPlace(colors, rawPlaces, docText(t, first), encodePlace(0, first)))
        // ...ve onun yerinden "kaldır" ilk yerin işaretini silmiyor.
        val source = HighlightRef.withPlaces("book:1;color=BLUE", listOf(encodePlace(0, first)))
        assertEquals(source, HighlightRef.sourceAfterRemoving(source, encodePlace(0, third)))
        assertNull(HighlightRef.sourceAfterRemoving(source, encodePlace(0, first)))
    }

    /**
     * Açılışı uzakta kalan iç parantez: «davranışı … dendi» seçimi açılışa
     * kadar büyüyor; eşsiz ")" kutuya gitmiyor (ikisi ya da hiçbiri).
     */
    @Test
    fun belge_esizKapanisParantezi() {
        val t = listOf<String?>(shot)
        val text = full(t, pos(t, 0, "davranışı", 1), pos(t, 0, "dendi", 2), HighlightColor.GREEN)
        assertEquals("(fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi) dendi", text)
    }

    /**
     * Kelime ile kapanış tırnağı arasında virgül ya da nokta olsa da eş
     * bulunuyor: iki tırnak birlikte geliyor.
     */
    @Test
    fun hata_virgulVeyaNoktaliKapanis_dengesizTirnak() {
        val a = listOf<String?>("Sonra “Gel,” dedi ve gitti.")
        assertEquals("Sonra “Gel,”", full(a, pos(a, 0, "Sonra", 1), pos(a, 0, "Gel", 1), HighlightColor.BLUE))
        val b = listOf<String?>("Adam “Bitti.” dedi.")
        // Nokta durumunda doğru: cümle sonu kuralı tırnağı da getiriyor.
        assertEquals("Adam “Bitti.”", full(b, pos(b, 0, "Adam", 1), pos(b, 0, "Bitti", 1), HighlightColor.RED))
        // Ters yönde: açılış da geliyor.
        val d = listOf<String?>("“Bekle, geliyorum” dedi.")
        assertEquals("“Bekle, geliyorum” dedi.", full(d, pos(d, 0, "geliyorum", 1), pos(d, 0, "dedi", 1), HighlightColor.GREEN))
    }

    @Test
    fun noktalamayaUzunBasis_enYakinKelime() {
        val r = wordNear(shot, shot.indexOf("“"), preferNext = true)!!
        assertEquals("sosyal", shot.substring(r.first, r.last + 1))
    }

    @Test
    fun icIceIsaret_kisaOlanAcilir() {
        val t = listOf<String?>(shot)
        val phrase = snapDocSelection(t, pos(t, 0, "sosyal", 1), pos(t, 0, "priming", 1))!!.shown
        val word = snapDocSelection(t, pos(t, 0, "priming", 1), pos(t, 0, "priming", 1))!!.shown
        val kp = highlightKey(docText(t, phrase))
        val kw = highlightKey(docText(t, word))
        val marks = markRanges(
            t,
            mapOf(kp to HighlightColor.YELLOW, kw to HighlightColor.RED),
            mapOf(kp to listOf(phrase), kw to listOf(word)),
        )
        assertEquals(HighlightColor.RED, markAt(marks[0], shot.indexOf("priming") + 1)!!.value)
        assertEquals(HighlightColor.YELLOW, markAt(marks[0], shot.indexOf("sosyal") + 1)!!.value)
        assertEquals(DocRange(phrase.start, phrase.end), markAt(marks[0], shot.indexOf("sosyal") + 1)!!.whole)
    }
}

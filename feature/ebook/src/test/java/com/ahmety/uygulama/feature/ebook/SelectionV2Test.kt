package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bağımsız doğrulayıcı (V2): metin çıkarma, kayıt ve yeniden boyama.
 * Her durum: seçim -> kutu metni -> anahtar -> boyanan yerler. Boyanan
 * yerler seçimin kendisinden fazla ya da eksik olmamalı.
 */
class SelectionV2Test {

    private fun sel(texts: List<String?>, a: DocPos, b: DocPos): Pair<DocRange, String> {
        val s = snapDocSelection(texts, a, b)
        assertNotNull(s)
        return s!!.shown to docText(texts, s.shown)
    }

    private fun at(texts: List<String?>, p: Int, word: String, inside: Int = 1, nth: Int = 0): DocPos {
        var i = texts[p]!!.indexOf(word)
        repeat(nth) { i = texts[p]!!.indexOf(word, i + 1) }
        require(i >= 0) { word }
        return DocPos(p, i + inside.coerceAtMost(word.length - 1))
    }

    /** Boyanan bütün parçalar, (paragraf, aralık) olarak. */
    /** [place]: kaydedilen yer (okuyucu artık seçimin yerini de saklıyor). */
    private fun painted(
        texts: List<String?>,
        title: String,
        color: HighlightColor,
        place: DocRange? = null,
    ): List<Pair<Int, IntRange>> =
        markRanges(
            texts,
            mapOf(highlightKey(title) to color),
            place?.let { mapOf(highlightKey(title) to listOf(it)) } ?: emptyMap(),
        ).flatMapIndexed { p, l -> l.filter { it.value == color }.map { p to it.range } }

    /** Seçim boyası ReadingText'te paintIn ile (paragraf kenarındaki boşluk hariç). */
    private fun expected(texts: List<String?>, r: DocRange): List<Pair<Int, IntRange>> =
        texts.indices.mapNotNull { i -> texts[i]?.let { t -> r.paintIn(i, t)?.let { i to it } } }

    private val shot = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."

    @Test
    fun ekranGoruntusu_dortRenk_bakanlardanDegistirmesine() {
        val texts = listOf<String?>(shot)
        HighlightColor.entries.forEach { c ->
            val (r, t) = sel(texts, at(texts, 0, "bakanların", 0), at(texts, 0, "değiştirmesi", 11))
            assertTrue(t, t.startsWith("bakanların daha bencil"))
            assertTrue(t, t.endsWith("değiştirmesi)"))
            assertEquals(expected(texts, r), painted(texts, t, c))
        }
    }

    @Test
    fun ekranGoruntusu_tersSurukleme_ayniMetin() {
        val texts = listOf<String?>(shot)
        val (_, a) = sel(texts, at(texts, 0, "sosyal", 2), at(texts, 0, "değiştirmesi", 3))
        val (_, b) = sel(texts, at(texts, 0, "değiştirmesi", 3), at(texts, 0, "sosyal", 2))
        assertEquals(a, b)
        assertEquals("“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)", a)
    }

    @Test
    fun yalnizPrimingKapanisTirnagi_dengeli() {
        val texts = listOf<String?>(shot)
        // "priming” (fark" : açılış “ seçimde yok, kapanış ” de olmamalı.
        val (r, t) = sel(texts, at(texts, 0, "priming", 2), at(texts, 0, "fark", 2))
        assertTrue("dengesiz tırnak: «$t»", !(t.contains('”') && !t.contains('“')))
        // Tırnak ve parantez ikisi ya da hiçbiri: açılış tırnağı ve
        // parantezin kapanışı (sekiz kelime ötede de olsa) seçime katılıyor.
        assertEquals("“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)", t)
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.BLUE))
    }

    @Test
    fun tekrarlananKelime_ayniParagraf_yalnizSecilenBoyanmali() {
        val texts = listOf<String?>("Bir gün bir adam bir kavram buldu.")
        val (r, t) = sel(texts, at(texts, 0, "bir", 1, nth = 1), at(texts, 0, "bir", 1, nth = 1))
        assertEquals("bir", t)
        assertEquals("seçilen ikinci 'bir' dışındakiler de boyanıyor", expected(texts, r), painted(texts, t, HighlightColor.GREEN, r))
    }

    @Test
    fun tekrarlananObek_ayniParagraf_yalnizSecilenBoyanmali() {
        val texts = listOf<String?>("para resmine bakan, sonra yine para resmine bakan biri.")
        val (r, t) = sel(texts, at(texts, 0, "para", 0, nth = 1), at(texts, 0, "resmine", 3, nth = 1))
        assertEquals("para resmine", t)
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.RED, r))
    }

    @Test
    fun turkceNoktasizI_dis_dis_karismamali() {
        // "dış" (dışarı) ile "diş" (ağızdaki) farklı kelimeler.
        val texts = listOf<String?>("Evin dış kapısı açıktı ve diş hekimi bekliyordu.")
        val (r, t) = sel(texts, at(texts, 0, "dış", 1), at(texts, 0, "dış", 1))
        assertEquals("dış", t)
        assertEquals("'dış' işareti 'diş' kelimesini de boyuyor", expected(texts, r), painted(texts, t, HighlightColor.YELLOW))
    }

    @Test
    fun turkceNoktasizI_kir_kir_karismamali() {
        val texts = listOf<String?>("Kır evinde kir yoktu.")
        val (r, t) = sel(texts, at(texts, 0, "kir", 1), at(texts, 0, "kir", 1))
        assertEquals("kir", t)
        assertEquals("'kir' işareti 'Kır' kelimesini de boyuyor", expected(texts, r), painted(texts, t, HighlightColor.YELLOW))
    }

    @Test
    fun ikiParagraf_bosParagrafArada_yenidenBoyanmali() {
        // Makalede gövde "\n\n" ile bölünüyor; üç satır sonu boş paragraf doğurur.
        val texts = "Birinci paragraf bitti.\n\n\n\nİkinci paragraf başladı.".split("\n\n")
        val (r, t) = sel(texts, at(texts, 0, "paragraf", 2), at(texts, texts.lastIndex, "paragraf", 2))
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.BLUE))
    }

    @Test
    fun ikiParagraf_dortRenk_herIkisiBoyanir_veDokununcaAyniAralik() {
        val texts = listOf<String?>(shot, "İnsanlar Kahneman’ın kitabını o yıllarda okudu ve ‘tren kazası’ dedi.")
        HighlightColor.entries.forEach { c ->
            val (r, t) = sel(texts, at(texts, 0, "itibaren", 2), at(texts, 1, "kitabını", 2))
            assertTrue(t, t.contains("\n\n"))
            val marks = markRanges(texts, mapOf(highlightKey(t) to c))
            assertEquals(expected(texts, r), marks.flatMapIndexed { p, l -> l.map { p to it.range } })
            assertEquals(r, markAt(marks[1], 2)?.whole)
            // Dokununca açılan metin == kaydedilen metin.
            val opened = docText(texts, markAt(marks[0], r.start.offset)!!.whole)
            assertEquals(t, opened)
        }
    }

    @Test
    fun ikiParagraf_tirnakParagrafAsiyor() {
        val texts = listOf<String?>("Ali “gel buraya dedi", "sonra gitti” ve döndü.")
        val (r, t) = sel(texts, at(texts, 0, "gel", 1), at(texts, 1, "gitti", 2))
        assertTrue("dengesiz: «$t»", t.count { it == '“' } == t.count { it == '”' })
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.RED))
    }

    @Test
    fun ikiParagraf_ilkParagrafSonundaBosluk() {
        val texts = listOf<String?>("Birinci paragraf sonu ", "  ikinci paragraf başı.")
        val (r, t) = sel(texts, at(texts, 0, "sonu", 1), at(texts, 1, "ikinci", 2))
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.GREEN))
    }

    @Test
    fun tekHarfKelime_o_baslangicOrtaSon() {
        val texts = listOf<String?>("o gün o kadar yorgundu ki uyudu o")
        val (r1, t1) = sel(texts, DocPos(0, 0), DocPos(0, 0))
        assertEquals("o", t1)
        val (_, t2) = sel(texts, DocPos(0, 6), DocPos(0, 7))
        assertEquals("o", t2)
        val n = texts[0]!!.length
        val (_, t3) = sel(texts, DocPos(0, n - 1), DocPos(0, n))
        assertEquals("o", t3)
        // Yeri kayıtlı tek harflik "o" yalnız seçildiği yerde boyanıyor.
        assertEquals(expected(texts, r1), painted(texts, t1, HighlightColor.YELLOW, r1))
    }

    @Test
    fun kesmeVeRakam_tekKelime() {
        val texts = listOf<String?>("1990'larda Kahneman’ın 2012'den %50 ve 3.5 milyon e-posta.")
        listOf("1990'larda", "Kahneman’ın", "2012'den", "e-posta").forEach { w ->
            val (_, t) = sel(texts, at(texts, 0, w, 2), at(texts, 0, w, 2))
            assertEquals(w, t)
        }
    }

    @Test
    fun ondalikSayi_ciftDokunus() {
        val text = "Oran 3.5 milyon kişiydi."
        val r = wordRangeAt(text, text.indexOf("3.5"))!!
        assertEquals("3.5", text.substring(r.first, r.last + 1))
    }

    @Test
    fun paragrafSonu_kapanisParantezVeNokta() {
        val texts = listOf<String?>("Sonuç belliydi (çok açık).")
        val (r, t) = sel(texts, at(texts, 0, "çok", 1), at(texts, 0, "açık", 2))
        assertEquals("(çok açık).", t.takeIf { it == "(çok açık)." } ?: t)
        assertTrue(t, t.startsWith("(") && t.contains(")"))
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.RED))
    }

    @Test
    fun paragrafBasi_acilisTirnagi() {
        val texts = listOf<String?>("“Merhaba dünya” dedi.")
        val (r, t) = sel(texts, at(texts, 0, "Merhaba", 1), at(texts, 0, "dünya", 1))
        assertEquals("“Merhaba dünya”", t)
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.BLUE))
    }

    @Test
    fun bolunmezBosluk_kayitVeBoyama() {
        val texts = listOf<String?>("Prof. Dr. Ali geldi.")
        val (r, t) = sel(texts, at(texts, 0, "Prof", 1), at(texts, 0, "Ali", 1))
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.GREEN))
    }

    @Test
    fun arapca_harekeli_ikiYon() {
        val texts = listOf<String?>("قَالَ «ذَهَبَ الوَلَدُ» إِلَى البَيْتِ.")
        val (r, t) = sel(texts, at(texts, 0, "ذَهَبَ", 1), at(texts, 0, "الوَلَدُ", 2))
        assertEquals("«ذَهَبَ الوَلَدُ»", t)
        assertEquals(expected(texts, r), painted(texts, t, HighlightColor.YELLOW))
    }

    @Test
    fun icIceIsaret_kisaUstte() {
        val texts = listOf<String?>(shot)
        val long = "“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)"
        val marks = markRanges(texts, mapOf(highlightKey(long) to HighlightColor.YELLOW, "priming" to HighlightColor.RED))
        val i = shot.indexOf("priming") + 2
        assertEquals(HighlightColor.RED, markAt(marks[0], i)?.value)
        assertEquals(HighlightColor.YELLOW, markAt(marks[0], shot.indexOf("zihne"))?.value)
    }
}

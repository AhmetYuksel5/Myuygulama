package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.middleEllipsis
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.snapSelection
import com.ahmety.uygulama.core.designsystem.snapToPageWords
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kullanıcının istediği denetim tablosu: renk × yer (baş, orta, son) ×
 * kapsam (tek harf, tek kelime, tek satır, çok satır, tam paragraf, iki
 * paragraf) ve tırnak, kesme, rakam, İ, Arapça.
 *
 * Değişmez kural: boyanan aralık == kutuya giden metin == kaydedilen ve
 * yeniden boyanan yer. Her durum [roundTrip] ile bu zincirin tamamından
 * geçiriliyor.
 */
class SelectionMatrixTest {

    private val p0 = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."
    private val p1 = "İnsanlar Kahneman’ın kitabını o yıllarda okudu ve ‘tren kazası’ dedi."
    private val texts = listOf<String?>(p0, p1)

    /** [from] kelimesinin içindeki bir harften [to] kelimesinin içindeki bir harfe. */
    private fun pos(para: Int, word: String, inside: Int = 1, nth: Int = 0): DocPos {
        val text = texts[para]!!
        var i = text.indexOf(word)
        repeat(nth) { i = text.indexOf(word, i + 1) }
        require(i >= 0) { word }
        return DocPos(para, i + inside.coerceAtMost(word.length - 1))
    }

    /**
     * Seçim → metin → kayıt → yeniden boyama. Boyanan parçalar seçimin
     * paragraflara düşen kısımlarıyla birebir aynı olmalı ve işarete
     * dokununca aynı aralık açılmalı.
     */
    private fun roundTrip(a: DocPos, b: DocPos, color: HighlightColor = HighlightColor.YELLOW): String {
        val snapped = snapDocSelection(texts, a, b)
        assertNotNull(snapped)
        val shown = snapped!!.shown
        val text = docText(texts, shown)
        val marks = markRanges(texts, mapOf(highlightKey(text) to color))
        texts.forEachIndexed { i, t ->
            val part = shown.partIn(i, t!!.length)
            if (part != null) {
                assertTrue(
                    "paragraf $i: $part boyanmadı, boyananlar ${marks[i].map { it.range }}",
                    marks[i].any { it.range == part && it.whole == shown && it.value == color },
                )
                val hit = markAt(marks[i], part.first + (part.last - part.first) / 2)
                assertEquals(shown, hit?.whole)
            }
        }
        return text
    }

    @Test
    fun ekrandakiParagraf_tirnakVeParantezDengeli() {
        val text = roundTrip(pos(0, "sosyal", 3), pos(0, "değiştirmesi", 5))
        assertEquals(
            "“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
            text,
        )
    }

    @Test
    fun ikiSatirlikSecim_bakanlardanDegistirmesine() {
        val text = roundTrip(pos(0, "bakanların", 0), pos(0, "değiştirmesi", 11))
        assertTrue(text, text.startsWith("bakanların daha bencil"))
        // Baştaki tırnak dışarıda değil, içeride; kapanış parantezi de.
        assertTrue(text, text.endsWith("değiştirmesi)"))
    }

    @Test
    fun hicbirZamanYarimKelimeYok() {
        assertEquals("literatürünün", roundTrip(pos(0, "literatürünün", 3), pos(0, "literatürünün", 7)))
        assertEquals("ikna literatürünün", roundTrip(pos(0, "ikna", 2), pos(0, "literatürünün", 4)))
    }

    @Test
    fun tekHarfliKelime() {
        val o = p1.indexOf(" o ") + 1
        assertEquals("o", roundTrip(DocPos(1, o), DocPos(1, o)))
        assertEquals("o", roundTrip(DocPos(1, o), DocPos(1, o + 1)))
    }

    @Test
    fun paragrafBasi_ortasi_sonu() {
        // Baş: ilk kelime.
        assertEquals("Bu", roundTrip(DocPos(0, 0), DocPos(0, 1)))
        assertEquals("İnsanlar", roundTrip(DocPos(1, 3), DocPos(1, 3)))
        // Orta: tek kelime, çıplak.
        assertEquals("bakanların", roundTrip(pos(0, "bakanların", 4), pos(0, "bakanların", 4)))
        // Ortadan bir öbek cümle sonunda bitse de noktayı almaz.
        assertEquals("yara alan alanı", roundTrip(pos(0, "yara"), pos(0, "alanı", 2)))
        // Son: paragrafın son kelimeleri, paragraf sonu noktasıyla.
        assertEquals(
            "bu bulguların çoğu tekrarlanamadı.",
            roundTrip(pos(0, "bulguların", 0, 0).copy(offset = p0.indexOf("bu bulguların")), pos(0, "tekrarlanamadı", 3)),
        )
        // Son kelime tek başına: kelime kartı için çıplak.
        assertEquals("tekrarlanamadı", roundTrip(pos(0, "tekrarlanamadı", 3), pos(0, "tekrarlanamadı", 3)))
    }

    @Test
    fun tekSatir_tamCumle_tamParagraf() {
        assertEquals(
            "Bunlara “sosyal priming”",
            roundTrip(pos(0, "Bunlara"), pos(0, "priming", 3)),
        )
        // Cümlenin başından sonuna: nokta dahil.
        assertEquals(
            "Bu konu ikna literatürünün en çok yara alan alanı.",
            roundTrip(DocPos(0, 0), pos(0, "alanı", 4)),
        )
        assertEquals(p0, roundTrip(DocPos(0, 0), DocPos(0, p0.length)))
        assertEquals(p1, roundTrip(DocPos(1, 0), DocPos(1, p1.length)))
    }

    @Test
    fun ikiParagraf_herRenk() {
        HighlightColor.entries.forEach { color ->
            val text = roundTrip(pos(0, "2012'den", 2), pos(1, "Kahneman’ın", 3), color)
            assertEquals("2012'den itibaren bu bulguların çoğu tekrarlanamadı.\n\nİnsanlar Kahneman’ın", text)
        }
        // Geriye doğru sürükleme aynı sonucu verir.
        assertEquals(
            roundTrip(pos(0, "2012'den", 2), pos(1, "Kahneman’ın", 3)),
            roundTrip(pos(1, "Kahneman’ın", 3), pos(0, "2012'den", 2)),
        )
    }

    @Test
    fun herRenk_tekKelime_tekSatir_cokSatir() {
        HighlightColor.entries.forEach { color ->
            roundTrip(pos(0, "bencil"), pos(0, "bencil"), color)
            roundTrip(pos(0, "koridorda"), pos(0, "yavaş"), color)
            roundTrip(pos(0, "insanların"), pos(0, "yayımlandı"), color)
        }
    }

    @Test
    fun kesmeVeTekTirnak_simetrik() {
        // Kelimenin içindeki kesme kelimenin parçası.
        assertEquals("Kahneman’ın", roundTrip(pos(1, "Kahneman’ın", 2), pos(1, "Kahneman’ın", 9)))
        assertEquals("1990'larda", roundTrip(pos(0, "1990'larda", 1), pos(0, "1990'larda", 1)))
        // Tek kelime: tırnaksız; öbek: iki tırnak birlikte.
        assertEquals("kazası", roundTrip(pos(1, "kazası", 2), pos(1, "kazası", 2)))
        assertEquals("‘tren kazası’", roundTrip(pos(1, "tren"), pos(1, "kazası", 3)))
        // Kenardaki tire kelimeye girmez: "-Merhaba" boyanırken de kaydedilirken de "Merhaba".
        val line = "-Merhaba dedi."
        assertEquals("Merhaba", line.substring(snapSelection(line, 3, 3)))
        assertEquals("e-posta", "bir e-posta at".let { it.substring(snapSelection(it, 6, 6)) })
    }

    @Test
    fun buyukIVeBolunmezBosluk_yenidenBoyanir() {
        // "İ" küçültülünce iki karakter oluyordu; işaret hiç boyanmıyordu.
        roundTrip(DocPos(1, 0), pos(1, "Kahneman’ın", 3))
        val nbsp = listOf<String?>("Bir kelime grubu burada.")
        val marks = markRanges(nbsp, mapOf(highlightKey("kelime grubu") to HighlightColor.RED))
        assertEquals(listOf(4 until 16), marks[0].map { it.range })
    }

    @Test
    fun kelimeSiniri_vePekCokGecis() {
        val text = listOf<String?>("Bir kavramın değil, bir kavram meselesi; bir kavram daha.")
        val marks = markRanges(text, mapOf(highlightKey("bir kavram") to HighlightColor.BLUE))[0]
        // "Bir kavramın" içinde boyanmıyor, iki tam geçiş boyanıyor.
        assertEquals(2, marks.size)
        marks.forEach { assertEquals("bir kavram", text[0]!!.substring(it.range).lowercase()) }
        // Kesmeli ek: "Kahneman" işareti "Kahneman’ın" içinde boyanmaz.
        assertTrue(markRanges(texts, mapOf("kahneman" to HighlightColor.BLUE))[1].isEmpty())
    }

    @Test
    fun icIceIsaret_dokununcaKisasiAcilir() {
        val long = highlightKey("bencil davrandığı gibi")
        val short = highlightKey("davrandığı")
        val marks = markRanges(texts, mapOf(long to HighlightColor.YELLOW, short to HighlightColor.RED))[0]
        // Uzun önce boyanıyor (altta), kısa sonra (üstte).
        assertEquals(listOf(long, short), marks.map { it.key })
        assertEquals(short, markAt(marks, p0.indexOf("davrandığı") + 2)?.key)
        assertEquals(long, markAt(marks, p0.indexOf("bencil") + 2)?.key)
    }

    @Test
    fun arapca_harekeKorunur() {
        val ar = listOf<String?>("قَالَ: «مَرْحَبًا بِكُمْ فِي بَيْتِنَا»")
        val t = ar[0]!!
        val s = t.indexOf("مَرْحَبًا") + 2
        val e = t.indexOf("بَيْتِنَا") + 3
        val snapped = snapDocSelection(ar, DocPos(0, s), DocPos(0, e))!!
        assertEquals("«مَرْحَبًا بِكُمْ فِي بَيْتِنَا»", docText(ar, snapped.shown))
    }

    @Test
    fun pdf_satirSatirKayitVeEskiKayit() {
        val lines = listOf(PdfRect(0.4f, 0.1f, 0.9f, 0.12f), PdfRect(0.1f, 0.12f, 0.6f, 0.14f))
        val spot = HighlightRef.spot(HighlightRef.encodeSpot("book:1;color=RED", 3, lines))!!
        assertEquals(3, spot.page)
        assertEquals(lines, spot.lines)
        // İlk satırın başındaki (seçilmemiş) yer işaret sayılmıyor.
        assertTrue(!spot.contains(0.15f, 0.11f))
        assertTrue(spot.contains(0.5f, 0.11f))
        val old = HighlightRef.spot("book:1;color=RED;yer=2:0.1,0.2,0.3,0.4")!!
        assertEquals(1, old.lines.size)
        assertEquals(HighlightColor.RED, HighlightRef.color("book:1;color=RED;yer=2:0.1,0.2,0.3,0.4|0.1,0.4,0.2,0.5"))
        val grouped = groupIntoLines(
            listOf(
                PdfRect(0.4f, 0.10f, 0.5f, 0.12f),
                PdfRect(0.5f, 0.10f, 0.9f, 0.12f),
                PdfRect(0.1f, 0.13f, 0.6f, 0.15f),
            ),
        )
        assertEquals(2, grouped.size)
    }

    @Test
    fun pdf_metniDengeliTirnakla() {
        val page = "para resmine bakanların daha bencil davrandığı gibi. Bunlara “sosyal priming” (fark " +
            "edilmeden zihne değiştirmesi) dendi."
        assertEquals(
            "“sosyal priming” (fark edilmeden zihne değiştirmesi)",
            snapToPageWords("sosyal priming” (fark edilmeden zihne değiştirmesi)", page),
        )
    }

    @Test
    fun uzunMetinOrtadanKisalir() {
        val long = p0
        val short = middleEllipsis(long, 80)
        assertTrue(short.length <= 80)
        assertTrue(short, short.startsWith("Bu konu"))
        assertTrue(short, short.endsWith("tekrarlanamadı."))
        assertEquals("kısa", middleEllipsis("kısa"))
    }

    @Test
    fun bosVeSinirDurumlari() {
        assertNull(snapDocSelection(listOf<String?>(null, null), DocPos(0, 0), DocPos(1, 0)))
        assertEquals("kelime", listOf<String?>("“kelime”").let { docText(it, snapDocSelection(it, DocPos(0, 0), DocPos(0, 0))!!.shown) })
        // Resim (null) iki paragrafın arasında: atlanıyor, yine iki paragraf.
        val withImage = listOf<String?>("Birinci paragraf bitti.", null, "İkinci başladı burada.")
        val snapped = snapDocSelection(withImage, DocPos(0, 9), DocPos(2, 3))!!
        assertEquals("paragraf bitti.\n\nİkinci", docText(withImage, snapped.shown))
        assertEquals(DocRange(DocPos(0, 8), DocPos(2, 6)), snapped.shown)
        val marks = markRanges(withImage, mapOf(highlightKey(docText(withImage, snapped.shown)) to HighlightColor.GREEN))
        assertEquals(listOf(8 until 23), marks[0].map { it.range })
        assertTrue(marks[1].isEmpty())
        assertEquals(listOf(0 until 6), marks[2].map { it.range })
    }
}

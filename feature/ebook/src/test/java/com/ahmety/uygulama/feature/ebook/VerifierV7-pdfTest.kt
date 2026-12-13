package com.ahmety.uygulama.feature.ebook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Bağımsız denetçi V7-pdf: PDF metin görünümünün saf parçaları.
 *
 * "Hata verip durmasın" isteği için rastgele ve bozuk girdilerle hiçbir
 * yolun istisna fırlatmadığı; paragraf kurucunun dört dilde gerçekçi
 * satırlarda doğru çalıştığı; dev sayfanın sınırlı sürede kurulduğu
 * deneniyor. Yazı boyunun CTM ile verildiği PDF de (eskiden bilinen hata)
 * artık doğru kuruluyor.
 */
class `VerifierV7-pdfTest` {

    private val words = listOf(
        "the", "Kapitel", "yüzyılda", "الكتاب", "ﬁnal", "Ein-", "und", "12", "•", "C.", "S.", "Lewis",
        "‐", "­", "", " ", "​", "ﻷ", "mi?", "ölçü.", "(iv)", "2.", "IV.", "Page 3 of 9", "x",
    )

    private fun randomText(r: Random): String =
        (0 until r.nextInt(0, 14)).joinToString(" ") { words[r.nextInt(words.size)] }

    private fun randomFloat(r: Random): Float = when (r.nextInt(12)) {
        0 -> Float.NaN
        1 -> Float.POSITIVE_INFINITY
        2 -> Float.NEGATIVE_INFINITY
        3 -> -r.nextFloat()
        4 -> 1f + r.nextFloat()
        5 -> 0f
        else -> r.nextFloat()
    }

    @Test
    fun rastgeleBozukSatirlar_hicbirKaynaktaIstisnaYok() {
        val r = Random(7)
        repeat(4000) {
            val lines = (0 until r.nextInt(0, 60)).map {
                if (r.nextInt(5) == 0) {
                    PdfLine(randomText(r))
                } else {
                    PdfLine(
                        text = randomText(r),
                        left = randomFloat(r),
                        top = randomFloat(r),
                        right = randomFloat(r),
                        bottom = randomFloat(r),
                        size = randomFloat(r) * 20f,
                        bold = r.nextBoolean(),
                    )
                }
            }
            PdfLineSource.entries.forEach { source ->
                val out = pdfParagraphsOf(lines, source)
                out.forEach { p ->
                    assertTrue("boş paragraf", p.isNotBlank())
                    assertEquals("kırpılmamış paragraf", p.trim(), p)
                }
                looksGarbled(out)
                out.hasReadableText()
            }
            PdfTextLayer.outOfOrder(lines)
        }
    }

    @Test
    fun rastgeleHarfKutulari_sagdanSolaSiralamaIstisnasiz() {
        val r = Random(11)
        val units = listOf("ا", "ل", "ﻷ", "لأ", "و", "1", "2", " ", "a", "B", ".", "(", ")", "‏", "", "😀", "ש")
        repeat(3000) {
            val list = (0 until r.nextInt(0, 30)).map { units[r.nextInt(units.size)] }
            val out = PdfTextLayer.logicalOrderOf(list)
            if (out != null) assertEquals(list.joinToString("").length, out.length)
        }
    }

    @Test
    fun ocrSatirlari_blokVeSiraIleKurulur() {
        val words = listOf(
            OcrWord("Left", 0.1f, 0.1f, 0.2f, 0.12f, "Left column", block = 0, row = 0),
            OcrWord("column", 0.21f, 0.1f, 0.3f, 0.12f, "Left column", block = 0, row = 0),
            OcrWord("Right", 0.6f, 0.1f, 0.7f, 0.12f, "Right side", block = 1, row = 1),
            OcrWord("side", 0.71f, 0.1f, 0.8f, 0.12f, "Right side", block = 1, row = 1),
        )
        val lines = ocrLines(words)
        assertEquals(listOf("Left column", "Right side"), lines.map { it.text })
        assertTrue(lines.all { it.placed })
    }

    @Test
    fun bozukMetinOlcusu_gercekDillerdeYanlisAlarmYok_kaydirilmisMetindeVar() {
        val tr = "Bu kitap, on dokuzuncu yüzyılda İstanbul'da yaşayan bir ailenin hikâyesini anlatıyor. " +
            "Çocukluğunu geçirdiği evin bahçesinde ağaçların gölgesinde oturup kitap okuduğu günleri " +
            "hatırlıyor ve o günlerin sessizliğini özlüyor."
        val de = "Die Untersuchung zeigt, dass die Bevölkerungsentwicklung in den ländlichen Regionen " +
            "deutlich langsamer verläuft als in den Städten. Zahlreiche Gemeinden verzeichnen seit " +
            "Jahrzehnten einen Rückgang der Einwohnerzahl."
        val en = "The committee deliberated about the future of public transport in the old city centre " +
            "and its many narrow streets, where buses can hardly pass the parked delivery vans."
        val ar = "كان يوما مشرقا باردا من أيام شهر أبريل، وكانت الساعات تدق معلنة الثالثة عشرة. " +
            "وكان ونستون سميث يدس ذقنه في صدره تجنبا للريح الباردة."
        listOf(tr, de, en, ar).forEach { assertFalse(it.take(40), looksGarbled(listOf(it, it))) }
        // Kodlama tablosu kayık PDF: her harf üç ileri ("The" → "Wkh").
        val shifted = en.map { c ->
            when (c) {
                in 'a'..'z' -> 'a' + (c - 'a' + 3) % 26
                in 'A'..'Z' -> 'A' + (c - 'A' + 3) % 26
                else -> c
            }
        }.joinToString("")
        assertTrue(looksGarbled(listOf(shifted, shifted)))
    }

    /**
     * Taban çizgisi [baseline], [size] puntoluk yazı, A4 (842 pt) sayfa;
     * okuyucunun kurduğu kutu. [sizeOf] okuyucunun harften aldığı boy
     * (puntodan); kutu da o boydan kuruluyor, PdfTextLayer'daki gibi.
     */
    private fun ln(
        text: String,
        baseline: Float,
        size: Float,
        sizeOf: (Float) -> Float,
        right: Float = 0.70f,
        bold: Boolean = false,
    ): PdfLine {
        val read = sizeOf(size)
        return PdfLine(text, 0.121f, baseline - read * 0.78f / 842f, right, baseline + read * 0.22f / 842f, read, bold)
    }

    private val delta = listOf(
        "Rivers carry sediment from the mountains toward the sea and slowly build wide",
        "deltas where farmers have planted rice for thousands of years in rich soil, and",
        "the flood season decides how much land is available for planting each spring",
        "Engineers later built dams upstream, which reduced the yearly floods but also",
        "trapped the sediment behind the walls so the deltas started to shrink as the",
        "sea level rose and the coast moved inland a few meters every single decade",
        "Today planners try to balance electricity, irrigation and the health of the",
        "delta by releasing water in pulses that imitate the natural flood cycle and",
        "move some sediment downstream again toward the fields near the coast line",
    )

    /** Yalnız boşlukla ayrılmış üç paragraf (cümle sonu yok, girinti yok), başlık ve sayfa numarası. */
    private fun deltaPage(sizeOf: (Float) -> Float = { it }): List<PdfLine> {
        val lines = mutableListOf(ln("Delta Management", 0.107f, 14f, sizeOf, right = 0.33f, bold = true))
        var y = 0.138f
        delta.forEachIndexed { i, text ->
            lines += ln(text, y, 10f, sizeOf)
            y += 12.5f / 842f
            if (i % 3 == 2) y += 9f / 842f
        }
        lines += ln("42", 0.952f, 9f, sizeOf, right = 0.517f)
        return lines
    }

    private val deltaParagraphs = listOf(
        "Delta Management",
        delta.subList(0, 3).joinToString(" "),
        delta.subList(3, 6).joinToString(" "),
        delta.subList(6, 9).joinToString(" "),
    )

    @Test
    fun yalnizBoslukla_ayrilanParagraflar_gercekPuntoda() {
        assertEquals(deltaParagraphs, pdfParagraphsOf(deltaPage(), PdfLineSource.LAYER))
    }

    /**
     * Yazı boyu CTM ile verilen PDF (eski Ghostscript çıktısı: `0.1 0 0 0.1 0 0
     * cm` + `/R7 100 Tf`; ya da `1 Tf` + büyüten CTM). Denetçinin ilk hâli
     * paragraf kurucuya on kat büyük/küçük satırlar veriyordu; o satırlar
     * hatanın kendisiydi, kurucunun değil okuyucunun: boy `fontSizeInPt`'ten
     * alınıyordu (CTM yok, tamsayıya kırpılmış). Okuyucu artık boyu metin
     * çizim matrisinin ölçeğinden alıyor ([PdfTextLayer.glyphSize]); test de
     * satırları o seçimden geçiriyor. Değerler harness'ta gerçek PDFBox
     * çıktısından (reportlab, `c.scale(0.1)` / `c.scale(10)`): yScale üç
     * sayfada da gerçek punto, fontSizeInPt 14 / 140 / 1.
     */
    @Test
    fun ctmIleOlceklenmisYazi_paragraflarYineDogru() {
        listOf(1f, 0.1f, 10f).forEach { ctm ->
            val lines = deltaPage { size ->
                PdfTextLayer.glyphSize(
                    yScale = size,
                    heightDir = size * 0.68f,
                    fontSizeInPt = (size / ctm).toInt().toFloat(),
                )!!
            }
            assertEquals("CTM $ctm", deltaParagraphs, pdfParagraphsOf(lines, PdfLineSource.LAYER))
        }
    }

    @Test
    fun harfBoyu_olcekSonraKutuSonraPunto() {
        assertEquals(14f, PdfTextLayer.glyphSize(14f, 9.5f, 140f))
        // Ters çevrilmiş yazıda ölçek eksi.
        assertEquals(12f, PdfTextLayer.glyphSize(-12f, 8f, 12f))
        // Ölçek okunamadı: harfin kutusundan.
        assertEquals(14f, PdfTextLayer.glyphSize(Float.NaN, 10f, 1f)!!, 0.001f)
        assertEquals(14f, PdfTextLayer.glyphSize(0f, 10f, 1f)!!, 0.001f)
        // Kutu da yok: kırpılmış punto.
        assertEquals(9f, PdfTextLayer.glyphSize(Float.POSITIVE_INFINITY, 0f, 9f))
        assertEquals(null, PdfTextLayer.glyphSize(Float.NaN, Float.NaN, 0f))
    }

    @Test
    fun devSayfa_sinirliSurede() {
        val lines = (0 until 4000).map { i ->
            val y = 0.02f + (i % 400) * 0.0024f
            val column = i / 400
            PdfLine(
                "Line $i of a very dense table cell with some words in it.",
                0.01f + column * 0.099f,
                y,
                0.01f + column * 0.099f + 0.09f,
                y + 0.002f,
                4f,
            )
        }
        val start = System.nanoTime()
        val out = pdfParagraphsOf(lines, PdfLineSource.LAYER)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("çok yavaş: $ms ms", ms < 2000)
        assertTrue(out.isNotEmpty())
    }

    @Test
    fun sayfaNumaralari_ve_sayfaNumaraliUstBilgi() {
        listOf("12", "- 12 -", "xiv", "Sayfa 12", "12 / 300", "Page 3 of 9", "صفحة 4", "٤٥").forEach {
            assertTrue(it, isPageNumber(it))
        }
        listOf("12 Angry Men was filmed in 1957", "Chapter", "1957 yılında").forEach {
            assertFalse(it, isPageNumber(it))
        }
    }
}

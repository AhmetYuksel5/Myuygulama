package com.ahmety.uygulama.feature.ebook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V9 doğrulaması: gerçekçi satırlarla başlık ayrımı ve metnin değişmemesi. */
class PdfTextStyleV9Test {

    private val body = PdfRunStyle(size = 10f)
    private val bold = PdfRunStyle(size = 10f, bold = true)
    private val step = 13f / 842f

    private fun ln(y: Float, vararg parts: Pair<String, PdfRunStyle>, right: Float = 0.86f): PdfLine {
        val text = StringBuilder()
        val runs = ArrayList<PdfRun>()
        parts.forEach { (p, s) -> runs += PdfRun(text.length, text.length + p.length, s); text.append(p) }
        val size = parts.maxOf { it.second.size }
        return PdfLine(
            text.toString(), 0.12f, y - size * 0.78f / 842f, right, y + size * 0.22f / 842f,
            size, bold = parts.all { it.second.bold }, runs = runs,
        )
    }

    /** Başlığın son satırı uzun (tam satırın %70'inden uzun): eski kural birleştiriyordu. */
    private fun page(): List<PdfLine> {
        var y = 0.1f
        val out = mutableListOf<PdfLine>()
        out += ln(y, "Bu teknik, insanların yarım kalan işleri tamamlama isteğinden yararlanır ve karşı tarafın" to body); y += step
        out += ln(y, "zaman kazandırır." to body, right = 0.3f); y += step * 1.4f
        out += ln(y, "2. İknadan Önceki An Teknik 4: Yarım bırakılan iş, devam etme isteği" to bold, right = 0.8f); y += step
        out += ln(y, "[TARTIŞMALI — araştırmalar karışık sonuç veriyor ve dikkatle okunmalı]" to bold, right = 0.8f); y += step
        out += ln(y, "Ne zaman kullanılır:" to bold, " karşı tarafın ilgisi dağılmaya başladığında, konuşmanın ortasında" to body); y += step
        out += ln(y, "merak eder ve dikkatini korur." to body, right = 0.4f)
        return out
    }

    @Test
    fun v9_uzunSonSatirliKalinBaslikAyriliyor() {
        val paras = pdfPageOf(page())
        val heading = paras.single { it.text.startsWith("2. İknadan") }
        assertTrue(heading.text.endsWith("okunmalı]"))
        assertEquals(2, heading.look.heading)
        val bodyPara = paras.single { it.text.startsWith("Ne zaman") }
        assertEquals(0, bodyPara.look.heading)
        assertEquals("Ne zaman kullanılır:", bodyPara.text.substring(bodyPara.look.spans.single().start, bodyPara.look.spans.single().end))
    }

    @Test
    fun v9_buyukBaslikDuzeyleri() {
        val big = PdfRunStyle(size = 18f, bold = true)
        val mid = PdfRunStyle(size = 12f)
        var y = 0.1f
        val lines = mutableListOf(ln(y, "Birinci Bölüm Başlığı" to big, right = 0.4f))
        y += step * 2
        repeat(4) { lines += ln(y, "Gövde satırı uzun bir cümle olarak sayfa boyunca devam ediyor ve bitmiyor" to body); y += step }
        y += step
        lines += ln(y, "Metin matrisiyle büyütülmüş" to mid, right = 0.4f); y += step * 1.4f
        repeat(3) { lines += ln(y, "Gövde satırı uzun bir cümle olarak sayfa boyunca devam ediyor ve bitmiyor" to body); y += step }
        val paras = pdfPageOf(lines)
        assertEquals(1, paras.first().look.heading)
        assertEquals(2, paras.single { it.text.startsWith("Metin matrisiyle") }.look.heading)
    }

    @Test
    fun v9_metinGorunussuzYapiylaAyni() {
        val styled = pdfPageOf(page()).map { it.text }
        // Görünüş bilgisi atılınca aynı satırlar: bölünme dışında harfler aynı.
        val plain = pdfParagraphsOf(page().map { it.copy(runs = emptyList()) })
        assertEquals(plain.joinToString(" "), styled.joinToString(" "))
        assertEquals(styled, pdfParagraphsOf(page()))
    }
}

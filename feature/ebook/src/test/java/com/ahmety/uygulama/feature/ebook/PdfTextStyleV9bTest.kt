package com.ahmety.uygulama.feature.ebook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V9 (ikinci tur): cümle süren satır kuralından sonra başlık ayrımı ve metnin değişmemesi. */
class PdfTextStyleV9bTest {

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

    private fun page(heading: List<String>, bodyFirst: List<Pair<String, PdfRunStyle>>): List<PdfLine> {
        var y = 0.1f
        val out = mutableListOf<PdfLine>()
        out += ln(y, "Bu teknik, insanların yarım kalan işleri tamamlama isteğinden yararlanır ve karşı tarafın" to body); y += step
        out += ln(y, "zaman kazandırır." to body, right = 0.3f); y += step * 1.4f
        heading.forEach { out += ln(y, it to bold, right = 0.8f); y += step }
        out += ln(y, *bodyFirst.toTypedArray()); y += step
        out += ln(y, "merak eder ve dikkatini korur." to body, right = 0.4f)
        return out
    }

    @Test
    fun v9b_basliklarNoktalamasizBitseDeBuyukHarfliGovdedenAyriliyor() {
        val lines = page(
            listOf("2. İknadan Önceki An Teknik 4: Yarım bırakılan iş, devam etme isteği"),
            listOf("Ne zaman kullanılır:" to bold, " karşı tarafın ilgisi dağılmaya başladığında, konuşmanın ortasında" to body),
        )
        val paras = pdfPageOf(lines)
        assertEquals(2, paras.single { it.text.startsWith("2. İknadan") }.look.heading)
        assertEquals(0, paras.single { it.text.startsWith("Ne zaman") }.look.heading)
    }

    @Test
    fun v9b_kapanisAyraciylaBitenBaslikKucukHarfliGovdedenDeAyriliyor() {
        val lines = page(
            listOf("Teknik 4: Yarım bırakılan iş [TARTIŞMALI]"),
            listOf("karşı tarafın ilgisi dağılmaya başladığında, konuşmanın ortasında bir soruyu" to body),
        )
        val paras = pdfPageOf(lines)
        val h = paras.single { it.text.startsWith("Teknik 4") }
        assertEquals("Teknik 4: Yarım bırakılan iş [TARTIŞMALI]", h.text)
        assertEquals(2, h.look.heading)
    }

    @Test
    fun v9b_ikiSatirlikKalinBaslikTekParagraf() {
        val lines = page(
            listOf("2. İknadan Önceki An Teknik 4: Yarım bırakılan iş, devam etme", "isteği ve sonuçları [TARTIŞMALI]"),
            listOf("Ne zaman kullanılır:" to bold, " karşı tarafın ilgisi dağılmaya başladığında, konuşmanın ortasında" to body),
        )
        val paras = pdfPageOf(lines)
        val h = paras.single { it.text.startsWith("2. İknadan") }
        assertTrue(h.text.endsWith("[TARTIŞMALI]"))
        assertEquals(2, h.look.heading)
    }

    @Test
    fun v9b_bagliHarfVeTireBirlesmesindeAraliklarKaymiyor() {
        var y = 0.1f
        val lines = mutableListOf<PdfLine>()
        lines += ln(y, "Bu cümlede " to body, "ﬁkir" to bold, " kalın ve satır sonunda bölünen bir kelime var: kalın-" to body); y += step
        lines += ln(y, "lık sözcüğü burada biter ve paragraf noktayla kapanıyor, bu satır da uzun." to body); y += step
        lines += ln(y, "Son satır." to body, right = 0.3f)
        val paras = pdfPageOf(lines)
        val p = paras.single()
        assertEquals(pdfParagraphsOf(lines), paras.map { it.text })
        assertEquals(pdfParagraphsOf(lines.map { it.copy(runs = emptyList()) }), paras.map { it.text })
        val span = p.look.spans.single()
        assertEquals("fikir", p.text.substring(span.start, span.end))
        assertTrue(p.text.contains("kalınlık sözcüğü"))
    }

    @Test
    fun v9b_eksikGorunusteDuzYazi() {
        // Parçası satır dışına taşan, boş ya da ters aralık çökertmiyor.
        val bad = PdfLine(
            "Bozuk aralıklı satır", 0.1f, 0.1f, 0.5f, 0.115f, 10f,
            runs = listOf(PdfRun(-3, 4, bold), PdfRun(15, 99, body), PdfRun(8, 5, bold)),
        )
        val p = pdfPageOf(listOf(bad)).single()
        assertEquals("Bozuk aralıklı satır", p.text)
        p.look.spans.forEach { assertTrue(it.start >= 0 && it.end <= p.text.length && it.start < it.end) }
    }
}

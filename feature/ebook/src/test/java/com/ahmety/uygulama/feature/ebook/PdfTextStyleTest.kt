package com.ahmety.uygulama.feature.ebook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

/**
 * PDF metin görünümünde yazının görünüşü: başlık, kalın, eğik, renk.
 *
 * Kullanıcı metin görünümüne geçince başlığın gövdeden ayırt edilemediğini
 * ve bir başlığın altındaki gövdeyle tek paragraf olduğunu gösterdi. Görünüş
 * yalnız bindiriliyor: paragrafların metni ve konumları (işaretler) aynı kalmalı.
 */
class PdfTextStyleTest {

    private val body = PdfRunStyle(size = 11f)
    private val bodyBold = PdfRunStyle(size = 11f, bold = true)

    /** Parçalardan satır: metin parçaların art arda eklenmesi, görünüşü her parçanınki. */
    private fun ln(
        baseline: Float,
        vararg parts: Pair<String, PdfRunStyle>,
        left: Float = 0.1f,
        right: Float = 0.9f,
    ): PdfLine {
        val text = StringBuilder()
        val runs = ArrayList<PdfRun>()
        parts.forEach { (part, style) ->
            runs += PdfRun(text.length, text.length + part.length, style)
            text.append(part)
        }
        val size = parts.maxOf { it.second.size }
        return PdfLine(
            text.toString(), left, baseline - size * 0.78f / 842f, right, baseline + size * 0.22f / 842f,
            size, bold = parts.all { it.second.bold }, runs = runs,
        )
    }

    private fun plain(line: PdfLine) = line.copy(runs = emptyList())

    private val step = 0.0185f

    /** Ekran görüntüsündeki sayfa: iki satırlık kalın başlık, altında "Ne zaman kullanılır:" gövdesi. */
    private fun screenshotPage(): List<PdfLine> {
        var y = 0.12f
        val lines = mutableListOf<PdfLine>()
        listOf(
            "Bir önceki teknikte okuyucuya küçük bir söz verdirip ardından onu büyütmek",
            "üzerine konuşmuştuk; burada aynı fikrin başka bir yüzüne bakacağız.",
        ).forEach { lines += ln(y, it to body); y += step }
        y += step * 0.6f
        lines += ln(y, "2. İknadan Önceki An Teknik 4: Yarım bırakılan iş, devam etme" to bodyBold); y += step
        lines += ln(y, "isteği [TARTIŞMALI — kanıtlar karışık, dikkatli kullanılmalı]" to bodyBold, right = 0.82f); y += step
        lines += ln(y, "Ne zaman kullanılır:" to bodyBold, " okuyucu bir işi yarıda bırakmışsa ve onu" to body); y += step
        lines += ln(y, "tamamlamaya dönme isteği taşıyorsa bu teknik işe yarar. Okuyucu" to body); y += step
        lines += ln(y, "işin bittiğini görmek ister ve bunun için dikkatini toplar." to body, right = 0.6f)
        return lines
    }

    @Test
    fun ekranGoruntusu_baslikGovdeyleBirlesmiyor() {
        val page = pdfPageOf(screenshotPage())
        val texts = page.map { it.text }
        val heading = page.single { it.text.startsWith("2. İknadan") }
        assertEquals(
            "2. İknadan Önceki An Teknik 4: Yarım bırakılan iş, devam etme isteği [TARTIŞMALI — kanıtlar karışık, dikkatli kullanılmalı]",
            heading.text,
        )
        assertEquals(2, heading.look.heading)
        val next = texts[texts.indexOf(heading.text) + 1]
        assertTrue(next, next.startsWith("Ne zaman kullanılır: okuyucu"))
        val bodyPara = page.single { it.text.startsWith("Ne zaman") }
        assertEquals(0, bodyPara.look.heading)
        // Satır başındaki kalın etiket kalın aralık, gövdenin kalanı düz.
        val label = bodyPara.look.spans.single()
        assertEquals("Ne zaman kullanılır:", bodyPara.text.substring(label.start, label.end))
        assertTrue(label.bold)
        assertEquals(0, page.first().look.heading)
        assertTrue(page.first().look.spans.isEmpty())
    }

    @Test
    fun buyukYazi_baslikDuzeyi() {
        var y = 0.1f
        val lines = mutableListOf(ln(y, "Birinci Bölüm" to PdfRunStyle(size = 20f), left = 0.3f, right = 0.7f))
        y += 0.05f
        lines += ln(y, "Giriş ve amaç" to PdfRunStyle(size = 13f), right = 0.4f)
        y += 0.03f
        repeat(4) {
            lines += ln(y, "Gövde yazısı burada uzun uzun akıyor ve satırı sonuna kadar dolduruyor," to body)
            y += step
        }
        val page = pdfPageOf(lines)
        assertEquals(listOf(1, 2, 0), page.map { it.look.heading })
        assertEquals("Birinci Bölüm", page[0].text)
        assertEquals("Giriş ve amaç", page[1].text)
    }

    @Test
    fun renkliBaslik_ayniBoyKalinDegil_ayriParagraf() {
        val blue = 0xFF1F4E9A.toInt()
        val black = 0xFF000000.toInt()
        var y = 0.1f
        val lines = mutableListOf(
            ln(y, "Bölüm sonu notları ve önerilen kaynakların uzun bir listesi burada" to PdfRunStyle(11f, color = blue)),
        )
        y += step
        lines += ln(y, "Gövde metni siyah ve hemen başlığın altından aynı aralıkla sürüyor" to PdfRunStyle(11f, color = black))
        y += step
        lines += ln(y, "ve paragraf burada bitiyor." to PdfRunStyle(11f, color = black), right = 0.4f)
        val page = pdfPageOf(lines)
        assertEquals(2, page.size)
        // Gövdeden başka renkli aralık renk taşıyor, gövde rengi taşımıyor.
        assertEquals(blue, page[0].look.spans.single().color)
        assertTrue(page[1].look.spans.isEmpty())
    }

    @Test
    fun govdeIcindeKalinYaDaRenkliTamSatir_paragrafiBolmuyor() {
        // Ders kitabındaki kalın ana cümle ve satıra sarılmış mavi bağlantı:
        // cümle sürüyor (noktalamasız bitiş, küçük harfle devam), paragraf tek.
        val blue = 0xFF1F4E9A.toInt()
        val black = 0xFF000000.toInt()
        val ink = PdfRunStyle(11f, color = black)
        var y = 0.1f
        val lines = mutableListOf<PdfLine>()
        lines += ln(y, "Bu bölümde anlatılan adımları sırasıyla izlemesi gereken okuyucu" to ink); y += step
        lines += ln(y, "hiçbir koşulda bu adımı atlamamalı çünkü sonuçları çok ağırdır" to PdfRunStyle(11f, bold = true, color = black)); y += step
        lines += ln(y, "ve bunun ardından ayrıntılar için kaynaklara başvurmalı; adres" to ink); y += step
        lines += ln(y, "https://ornek.example.org/kaynaklar/uzun-bir-baglanti-adresi-burada" to PdfRunStyle(11f, color = blue)); y += step
        lines += ln(y, "bu da paragrafın son satırıdır." to ink, right = 0.45f); y += step * 1.8f
        lines += ln(y, "Yeni paragraf burada başlıyor ve bir satır sürüyor." to ink, right = 0.6f)
        val page = pdfPageOf(lines)
        assertEquals(2, page.size)
        assertTrue(page.all { it.look.heading == 0 })
        assertEquals(pdfParagraphsOf(lines.map(::plain)), page.map { it.text })
        val spans = page[0].look.spans
        assertTrue(spans.any { it.bold && page[0].text.substring(it.start, it.end).startsWith("hiçbir") })
        assertTrue(spans.any { it.color == blue })
    }

    @Test
    fun cumleOrtasindaKesilenKalinParca_baslikSayilmiyor() {
        // Küçük harfle başlayan ya da sonraki paragrafta küçük harfle süren
        // kalın parça başlık değil; girintiyle ayrılmış olsa da.
        var y = 0.1f
        val lines = mutableListOf<PdfLine>()
        lines += ln(y, "kalın ve kısa bir parça" to bodyBold, right = 0.4f); y += step * 2f
        lines += ln(y, "Başlık gibi kalın satır" to bodyBold, right = 0.4f); y += step
        lines += ln(y, "ama gövde küçük harfle sürüyor ve satırı burada bitiriyor." to body, left = 0.16f, right = 0.7f); y += step * 2f
        lines += ln(y, "Gerçek Başlık" to bodyBold, right = 0.3f); y += step
        lines += ln(y, "Gövde büyük harfle başlıyor ve satırı burada bitiriyor." to body, right = 0.7f)
        val page = pdfPageOf(lines)
        assertEquals(page.map { it.text }.toString(), listOf(0, 0, 0, 2, 0), page.map { it.look.heading })
    }

    @Test
    fun cumleSuruyor() {
        assertTrue(continuesSentence("izlemesi gereken okuyucu", "hiçbir koşulda"))
        assertTrue(continuesSentence("bir, iki,", "üç"))
        assertFalse(continuesSentence("isteği [TARTIŞMALI]", "ne zaman"))
        assertFalse(continuesSentence("bitti.", "yeni"))
        assertFalse(continuesSentence("devam etme", "Ne zaman"))
        assertFalse(continuesSentence("", "x"))
    }

    @Test
    fun metinGorunusleDegismiyor_satirIciBicim() {
        // Satır içi kalın, eğik ve renkli kelimeler paragrafı bölmüyor ve
        // metni değiştirmiyor; işaretlerin konumu bu metne göre.
        val red = 0xFFC00000.toInt()
        val italic = PdfRunStyle(11f, italic = true)
        var y = 0.1f
        val lines = mutableListOf<PdfLine>()
        lines += ln(y, "Bu cümlede " to body, "önemli" to bodyBold, " bir kelime ve bir de eğik " to body, "ifa-" to italic); y += step
        lines += ln(y, "de" to italic, " var; ayrıca " to body, "kırmızı uyarı" to PdfRunStyle(11f, color = red), " yazısı da " to body); y += step
        lines += ln(y, "paragrafın ortasında ﬁnal sözcüğüyle duruyor." to body, right = 0.55f); y += step * 2
        lines += ln(y, "İkinci paragraf    çok   boşluklu ve " to body, "kalın" to bodyBold, " sonla." to body, right = 0.5f)
        val styled = pdfPageOf(lines)
        val plainTexts = pdfParagraphsOf(lines.map(::plain))
        assertEquals(plainTexts, styled.map { it.text })
        val first = styled[0]
        assertEquals(
            "Bu cümlede önemli bir kelime ve bir de eğik ifade var; ayrıca kırmızı uyarı yazısı da paragrafın ortasında final sözcüğüyle duruyor.",
            first.text,
        )
        fun spanText(s: PdfSpan) = first.text.substring(s.start, s.end)
        assertEquals("önemli", spanText(first.look.spans.single { it.bold }))
        assertEquals("ifade", spanText(first.look.spans.single { it.italic }))
        assertEquals("kırmızı uyarı", spanText(first.look.spans.single { it.color == red }))
        val second = styled[1]
        assertEquals("İkinci paragraf çok boşluklu ve kalın sonla.", second.text)
        val bold = second.look.spans.single()
        assertEquals("kalın", second.text.substring(bold.start, bold.end))
    }

    @Test
    fun hepKalinSayfa_baslikYokMetinAyni() {
        var y = 0.1f
        val lines = (0 until 5).map {
            ln(y, "Kalın yazılmış bir sayfanın satırı burada sonuna kadar uzanıyor ve" to bodyBold).also { y += step }
        }
        val page = pdfPageOf(lines)
        assertEquals(1, page.size)
        assertEquals(0, page[0].look.heading)
        assertEquals(pdfParagraphsOf(lines.map(::plain)), page.map { it.text })
    }

    @Test
    fun gorunusYoksaDuzYazi() {
        val page = pdfPageOf(listOf(PdfLine("Yeri bilinmeyen satır."), PdfLine("İkinci satır.")))
        assertTrue(page.all { it.look.heading == 0 && it.look.spans.isEmpty() })
        val ocr = pdfPageOf(
            listOf(PdfLine("Büyük", 0.1f, 0.1f, 0.5f, 0.2f, size = 0.1f), PdfLine("küçük gövde satırı", 0.1f, 0.25f, 0.9f, 0.28f, size = 0.03f)),
            PdfLineSource.OCR,
        )
        assertTrue(ocr.all { it.look.heading == 0 })
        // Görünüşün açıkladığı parçalar satırın dışına taşsa da düşmüyor.
        val broken = PdfLine("kısa", 0.1f, 0.1f, 0.5f, 0.12f, 11f, runs = listOf(PdfRun(-3, 99, bodyBold), PdfRun(5, 2, body)))
        assertEquals(listOf("kısa"), pdfParagraphsOf(listOf(broken)))
        assertEquals(PdfPageText(listOf("a")), PdfPageText(listOf("a")))
        assertTrue(PdfPageText(listOf("a")).looks.isEmpty())
    }

    @Test
    fun temizlemeEskisiyleAyni() {
        val samples = listOf(
            "", "   ", "  baş ve son  ", "çok    boşluk\tsekme", "ﬁnal ve ﬂuﬀy", "bölün­",
            "ara­sında yumuşak", "son boşluk ­ ", " nbsp  iki", "görünmez​karakter﻿",
            "ﻻ ﺍﻟﻜﺘﺎﺏ", "ﹰ başta", "xﹰﹲy", "kontrol\u0007harf", "ﻷ",
        )
        samples.forEach { raw ->
            val (text, from) = cleanLineMapped(raw)
            assertEquals(raw, reference(raw), text)
            assertEquals(raw, text.length, from.size)
            from.forEach { assertTrue(raw, it in raw.indices) }
        }
        val (text, from) = cleanLineMapped("aﬁb")
        assertEquals("afib", text)
        assertEquals(listOf(0, 1, 1, 2), from.toList())
    }

    /** Görünüşten önceki temizleme, harfi harfine. */
    private fun reference(raw: String): String {
        if (raw.isEmpty()) return raw
        val soft = '­'
        val trailingSoft = raw.trimEnd().endsWith(soft)
        val ligatures = mapOf('ﬀ' to "ff", 'ﬁ' to "fi", 'ﬂ' to "fl", 'ﬃ' to "ffi", 'ﬄ' to "ffl", 'ﬅ' to "st", 'ﬆ' to "st")
        val invisible = setOf('​', '﻿', '⁠', soft)
        val out = StringBuilder()
        raw.forEach { c ->
            when {
                c == soft || c in invisible -> Unit
                c in ligatures -> out.append(ligatures.getValue(c))
                c in 'ﭐ'..'﷿' || c in 'ﹰ'..'﻿' ->
                    out.append(Normalizer.normalize(c.toString(), Normalizer.Form.NFKC))
                c.isWhitespace() || c == ' ' -> out.append(' ')
                Character.isISOControl(c) -> Unit
                else -> out.append(c)
            }
        }
        val text = out.toString().replace(Regex(" {2,}"), " ").trim()
        return if (trailingSoft && text.isNotEmpty() && text.last().isLetter()) text + soft else text
    }

    @Test
    fun kalinlikDegisimi() {
        assertTrue(changesWeight(1f, 0f))
        assertTrue(changesWeight(0.2f, 0.95f))
        assertFalse(changesWeight(1f, 0.9f))
        assertFalse(changesWeight(0.3f, 0.2f))
        // Satırın yarısı kalın: başlık değil, gövdede vurgu.
        assertFalse(changesWeight(0.6f, 0f))
    }

    @Test
    fun yaziTipiAdlari() {
        assertTrue(PdfTextLayer.isBold("ABCDEF+Arial-BoldMT", 0f, false, false))
        assertTrue(PdfTextLayer.isBold("MinionPro-Semibold", 0f, false, false))
        assertTrue(PdfTextLayer.isBold("Font", 700f, false, false))
        assertTrue(PdfTextLayer.isBold("Font", 0f, true, false))
        assertTrue(PdfTextLayer.isBold("Font", 0f, false, true))
        assertFalse(PdfTextLayer.isBold("TimesNewRomanPSMT", 400f, false, false))
        assertTrue(PdfTextLayer.isItalic("Arial-ItalicMT", false, 0f))
        assertTrue(PdfTextLayer.isItalic("Helvetica-Oblique", false, 0f))
        assertTrue(PdfTextLayer.isItalic("X", true, 0f))
        assertTrue(PdfTextLayer.isItalic("X", false, -12f))
        assertFalse(PdfTextLayer.isItalic("X", false, Float.NaN))
        assertFalse(PdfTextLayer.isItalic("Georgia", false, 0f))
        assertEquals(11f, PdfTextLayer.roundedSize(11.04f))
        assertEquals(10.75f, PdfTextLayer.roundedSize(10.8f))
        assertEquals(0f, PdfTextLayer.roundedSize(Float.NaN))
    }

    @Test
    fun satirGorunusu() {
        val line = ln(0.1f, "Kalın" to bodyBold, " düz yazı" to body)
        assertEquals(5f / 12f, line.boldShare(), 0.001f)
        assertEquals(1f, PdfLine("x", bold = true).boldShare())
        assertNull(line.inkColor())
        val blue = 0xFF0000FF.toInt()
        assertEquals(blue, ln(0.1f, "mavi satır" to PdfRunStyle(11f, color = blue)).inkColor())
        assertEquals(listOf(PdfRun(0, 2, body), PdfRun(3, 4, bodyBold)), runsOf(listOf(body, body, null, bodyBold)))
    }

    @Test
    fun okunurRenk() {
        val white = 0xFFFFFFFF.toInt()
        val night = 0xFF121212.toInt()
        // Renksizler okuyucunun yazı rengine.
        assertNull(readableInk(0xFF000000.toInt(), white))
        assertNull(readableInk(0xFF000000.toInt(), night))
        assertNull(readableInk(0xFF333333.toInt(), white))
        assertNull(readableInk(white, night))
        assertNull(readableInk(0xFFF2F2F0.toInt(), white))
        // Okunur renk olduğu gibi.
        val navy = 0xFF1F3A93.toInt()
        assertEquals(navy, readableInk(navy, white))
        // Açık zeminde sarı koyulaşıyor, gece zemininde lacivert açılıyor.
        listOf(0xFFFFD700.toInt() to white, navy to night, 0xFF00B0F0.toInt() to white).forEach { (ink, ground) ->
            val shown = readableInk(ink, ground)
            assertNotNull(shown)
            val a = luminanceOf(shown!!)
            val b = luminanceOf(ground)
            assertTrue((maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
            assertEquals(0xFF, shown ushr 24)
        }
        assertTrue(colorDistance(navy, 0xFF000000.toInt()) > 96)
        assertEquals(0, colorDistance(navy, navy))
    }

    @Test
    fun baslikBoyu() {
        assertEquals(1.3f, headingScale(1))
        assertEquals(1.15f, headingScale(2))
        assertEquals(1f, headingScale(0))
        val look = PdfParagraphLook(spans = listOf(PdfSpan(0, 3, bold = true, italic = false, color = 0xFF000000.toInt())))
        // Siyah renk düşüyor, kalınlık kalıyor.
        val styles = pdfSpanStyles(look, 0xFFFFFFFF.toInt())
        assertEquals(1, styles.size)
        assertEquals(androidx.compose.ui.graphics.Color.Unspecified, styles[0].item.color)
        assertTrue(pdfSpanStyles(PdfParagraphLook(spans = listOf(PdfSpan(0, 3, false, false, 0xFF000000.toInt()))), 0xFFFFFFFF.toInt()).isEmpty())
    }
}

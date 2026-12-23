package com.ahmety.uygulama.feature.ebook

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PDF sayfa görünümünün saf parçaları: seçim, çerçeve, konum, renk. */
class PdfPageLogicTest {

    /** Bir satır; kelimeler [left]'ten başlayıp 0,1 aralıkla. */
    private fun row(text: String, left: Float, top: Float, block: Int, row: Int): List<OcrWord> =
        text.split(' ').mapIndexed { i, word ->
            OcrWord(word, left + i * 0.1f, top, left + i * 0.1f + 0.09f, top + 0.02f, text, block, row)
        }

    private val page = row("bir iki üç dört", 0.1f, 0.10f, 0, 0) +
        row("beş altı yedi sekiz", 0.1f, 0.13f, 0, 1)

    private val columns = row("a1 a2 a3 a4", 0.05f, 0.10f, 0, 0) +
        row("b1 b2 b3 b4", 0.05f, 0.13f, 0, 1) +
        row("c1 c2 c3 c4", 0.05f, 0.16f, 0, 2) +
        row("x1 x2 x3 x4", 0.55f, 0.10f, 1, 3) +
        row("y1 y2 y3 y4", 0.55f, 0.13f, 1, 4)

    @Test
    fun ikiSatirlikSecim_yalnizSecilenKelimeleriBoyar() {
        val word = ocrPick(page, 0.45f, 0.11f, 0.15f, 0.14f)!!
        assertEquals("dört beş", word.text)
        assertEquals(2, word.lines.size)
        assertEquals(0.4f, word.lines[0].left, 0.001f)
        assertEquals(0.19f, word.lines[1].right, 0.001f)
    }

    @Test
    fun uzaktakiKelimeSecilmez() {
        assertNull(ocrPick(page, 0.5f, 0.6f, 0.5f, 0.6f))
        // Parmak titremesi de aynı kelimeye düşüyorsa dokunuş sayılıyor.
        assertNull(ocrPick(page, 0.5f, 0.6f, 0.52f, 0.62f))
        // Titreme en yakın kelimeyi değiştirse de (altı → yedi).
        assertNull(ocrPick(page, 0.29f, 0.6f, 0.31f, 0.6f))
        assertEquals("sekiz", ocrPick(page, 0.45f, 0.17f, 0.45f, 0.17f)?.text)
    }

    @Test
    fun ikiSutun_sutunIcindeOkunur() {
        assertTrue(hasColumns(columns))
        assertEquals("a4 b1 b2 b3 b4 c1", ocrPick(columns, 0.4f, 0.11f, 0.1f, 0.17f)?.text)
        val bands = ocrBands(columns)
        val shown = selectionBands(bands, 0.36f, 0.11f, 0.13f, 0.17f)
        assertEquals(3, shown.size)
        assertTrue(shown.all { it.right <= 0.5f })
        // Sağ sütunun tepesi sol sütunun dibinden sonra.
        assertTrue(comesFirst(bands[2], bands[3], bands))
        assertFalse(comesFirst(bands[2], bands[3], emptyList()))
    }

    @Test
    fun tabloVeBolunmusSatir_yukseklikleToplanir() {
        val table = row("Ad", 0.1f, 0.10f, 0, 0) + row("Ali", 0.1f, 0.13f, 0, 1) +
            row("Yaş", 0.6f, 0.10f, 1, 2) + row("12", 0.6f, 0.13f, 1, 3)
        assertFalse(hasColumns(table))
        assertEquals("Ad Yaş", ocrPick(table, 0.14f, 0.11f, 0.64f, 0.11f)?.text)
        val split = row("bir iki", 0.1f, 0.10f, 0, 0) + row("üç dört", 0.4f, 0.101f, 1, 1)
        assertEquals(1, ocrPick(split, 0.12f, 0.11f, 0.55f, 0.11f)?.lines?.size)
    }

    private fun ink(height: Int, vararg blocks: IntRange) =
        IntArray(height) { y -> if (blocks.any { y in it }) 5 else 0 }

    @Test
    fun govdeSatirlari_ustBilgiYalnizKenardaysaAtilir() {
        // Üst bilgi %5, gövde %12-85, sayfa numarası %94.
        val book = ink(200, 10..12, 24..170, 188..190)
        assertEquals(24..170, bodyRows(book, trim = true))
        assertEquals(10..190, bodyRows(book, trim = false))
        // Slayt başlığı %9-15: kısa blok ama kenarda değil.
        assertEquals(18..170, bodyRows(ink(200, 18..30, 60..170), trim = true))
        // Dipteki imza satırı kenar bölgesinin üstünde.
        assertEquals(20..165, bodyRows(ink(200, 20..140, 160..165), trim = true))
        assertNull(bodyRows(ink(200), trim = true))
    }

    @Test
    fun cerceveSaklanirVeBaskaDosyayaUygulanmaz() {
        val crop = PdfCrop(0.1f, 0.05f, 0.9f, 0.95f)
        val raw = storedCrop(crop, "1234_10")
        assertEquals(crop, cropFromStored(raw, "1234_10"))
        assertNull(cropFromStored(raw, "1234_11"))
        assertNull(cropFromStored(null, "1234_10"))
        assertNull(cropFromStored("bozuk", "1234_10"))
        assertNull(cropFromStored(raw.replace("0.9|", "NaN|"), "1234_10"))
    }

    @Test
    fun cerceveDegisinceAyniSatirdaKalinir() {
        val crop = PdfCrop(0.1f, 0.1f, 0.9f, 0.9f)
        // Tam sayfada 1000 px boyunda; ortası yeni çerçevenin de ortası.
        val inside = offsetAfterCrop(500, 1000, PdfCrop.FULL, crop)
        assertEquals(500, inside)
        assertEquals(500, offsetAfterCrop(inside, 1000, crop, PdfCrop.FULL))
        assertEquals(0, offsetAfterCrop(0, 1000, crop, PdfCrop.FULL))
        assertEquals(0, offsetAfterCrop(50, 1000, PdfCrop.FULL, crop))
        assertEquals(0, offsetAfterCrop(50, 0, PdfCrop.FULL, crop))
    }

    @Test
    fun okunanSayfa_belgeninSonundaSonSayfa() {
        assertEquals(299, reachedPage(298, 299, 1900, 1900, 300))
        assertEquals(298, reachedPage(298, 299, 2100, 1900, 300))
        assertEquals(10, reachedPage(10, 11, 1500, 1900, 300))
        assertEquals(0, reachedPage(0, 0, 0, 0, 0))
        assertEquals("300/300", pagePosition(299, 300))
    }

    @Test
    fun yakinlastirma_noktaYerindeKalir() {
        // 1000 px'lik görünür alanın ortası, adım adım 1'den 2'ye.
        var scroll = 0
        repeat(10) { scroll = scrollAfterZoom(scroll, 500f, Math.pow(2.0, 0.1).toFloat()) }
        assertTrue("$scroll", scroll in 495..505)
        assertEquals(0, scrollAfterZoom(0, 500f, 0.5f))
    }

    @Test
    fun koyuSayfa_kagitZemine_yaziYaziRengineIner() {
        val paper = Color(0xFF14161A)
        val ink = Color(0xFFC6C2BB)
        val m = darkPageMatrix(paper, ink)
        fun map(r: Float, g: Float, b: Float) =
            (0..2).map { (m[it * 5] * r + m[it * 5 + 1] * g + m[it * 5 + 2] * b + m[it * 5 + 4]) / 255f }
        val white = map(255f, 255f, 255f)
        val black = map(0f, 0f, 0f)
        assertEquals(paper.red, white[0], 0.01f)
        assertEquals(paper.blue, white[2], 0.01f)
        assertEquals(ink.red, black[0], 0.01f)
        assertEquals(ink.blue, black[2], 0.01f)
        // Kırmızı kırmızı kalıyor.
        val red = map(255f, 0f, 0f)
        assertTrue(red[0] > red[1] && red[0] > red[2])
    }

    @Test
    fun yaziTanimada_buyukNumaraliBaslikAtilmaz() {
        fun body() = (0 until 6).map { i ->
            val top = 0.15f + i * 0.024f
            PdfLine("gövde satırı $i sürüp giden bir cümlenin parçası", 0.1f, top, 0.9f, top + 0.016f, 0.016f)
        }
        val big = listOf(PdfLine("Ünite 3", 0.1f, 0.05f, 0.4f, 0.08f, 0.03f)) + body()
        assertEquals("Ünite 3", pdfParagraphsOf(big, PdfLineSource.OCR).first())
        val header = listOf(PdfLine("Bölüm 3", 0.1f, 0.05f, 0.3f, 0.066f, 0.016f)) + body()
        assertFalse(pdfParagraphsOf(header, PdfLineSource.OCR).any { it.startsWith("Bölüm 3") })
        assertNotNull(pdfParagraphsOf(header, PdfLineSource.OCR).firstOrNull())
    }
}

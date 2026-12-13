package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PDF'in metin görünümü: satırlardan paragraf, işaretlerin sayfaya göre boyanması. */
class PdfTextFlowTest {

    @Test
    fun satirlarParagrafOlur_tireBirlesir_sayfaNumarasiAtilir() {
        val lines = listOf(
            "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaş-",
            "lılıkla ilgili kelimeleri okuyan insanların koridorda daha yavaş",
            "yürüdüğü bulgular yayımlandı.",
            "Bunlara sosyal priming dendi ve bu kavram uzun süre tartışıldı, ama",
            "sonra çoğu tekrarlanamadı.",
            "",
            "Yeni bölüm",
            "12",
        )
        assertEquals(
            listOf(
                "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili kelimeleri " +
                    "okuyan insanların koridorda daha yavaş yürüdüğü bulgular yayımlandı.",
                "Bunlara sosyal priming dendi ve bu kavram uzun süre tartışıldı, ama sonra çoğu tekrarlanamadı.",
                "Yeni bölüm",
            ),
            pdfParagraphs(lines),
        )
        // Bileşik kelimedeki tire (büyük harfle devam) korunuyor.
        assertEquals(listOf("Türk- Alman"), pdfParagraphs(listOf("Türk-", "Alman")))
        assertTrue(pdfParagraphs(emptyList()).isEmpty())
    }

    @Test
    fun metinGorunumuIsaretleri_sayfayaGore() {
        val key = highlightKey("bir")
        val here = DocRange(DocPos(0, 8), DocPos(0, 11))
        val marks = listOf(
            // Metin görünümünde 2. sayfada seçilmiş.
            PdfTextMark(key, HighlightColor.BLUE, listOf(encodePlace(2, here)), spotPage = null),
            // Yalnız sayfa görünümünde 5. sayfada konmuş.
            PdfTextMark(highlightKey("gün"), HighlightColor.RED, emptyList(), spotPage = 5),
        )
        val text = listOf<String?>("Bir gün bir adam")
        val (c2, p2) = pdfTextMarksFor(marks, 2)
        val painted2 = markRanges(text, c2, p2)[0].map { it.range to it.value }
        assertEquals(listOf((8 until 11) to HighlightColor.BLUE), painted2)
        val (c5, p5) = pdfTextMarksFor(marks, 5)
        val painted5 = markRanges(text, c5, p5)[0].map { it.range to it.value }
        assertEquals(listOf((4 until 7) to HighlightColor.RED), painted5)
    }
}

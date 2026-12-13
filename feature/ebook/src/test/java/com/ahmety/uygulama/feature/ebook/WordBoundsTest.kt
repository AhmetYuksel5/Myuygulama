package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.completeCutWords
import com.ahmety.uygulama.core.designsystem.expandToWords
import com.ahmety.uygulama.core.designsystem.snapToPageWords
import com.ahmety.uygulama.core.lookup.TextLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Seçim yarım kelime vermesin: kutuya "rırken saatlik kişi sayısına ba"
 * düşmüştü. Kural ortak modülde; kitap ve PDF ikisi de ona uğruyor.
 */
class WordBoundsTest {

    private val sentence = "Diğer tekliflerle karşılaştırırken saatlik kişi sayısına bakın."

    private fun cutAt(text: String, from: String, to: String): Pair<Int, Int> {
        val start = text.indexOf(from)
        val end = text.indexOf(to) + to.length
        return start to end
    }

    @Test
    fun ortadanKesilenUclarKelimeyeGenisler() {
        val (start, end) = cutAt(sentence, "rırken", "sayısına ba")
        val range = expandToWords(sentence, start, end)
        assertEquals(
            "karşılaştırırken saatlik kişi sayısına bakın",
            sentence.substring(range.first, range.last + 1),
        )
    }

    @Test
    fun sinirdakiUclaraDokunulmaz_bosluklarAtilir() {
        val start = sentence.indexOf("saatlik") - 1
        val end = sentence.indexOf("kişi") + "kişi".length + 1
        val range = expandToWords(sentence, start, end)
        assertEquals("saatlik kişi", sentence.substring(range.first, range.last + 1))
    }

    @Test
    fun kesmeIsaretiRakamVeBirlesenIsaretKelimeyiBolmez() {
        val text = "Ahmet’in 1984 yılında başladığı iş"
        val inner = text.indexOf("in 19")
        val range = expandToWords(text, inner, inner + 4)
        assertEquals("Ahmet’in 1984", text.substring(range.first, range.last + 1))

        // "ş" ayrık yazılmış: s + U+0327.
        val decomposed = "başladı ve bitti"
        val cut = expandToWords(decomposed, 2, 5)
        assertEquals("başladı", decomposed.substring(cut.first, cut.last + 1))
    }

    @Test
    fun arapcaHarekeKelimeyiBolmez() {
        // كَتَبَ الوَلَدُ — harekeler (fetha, damme) birleşen işaret.
        val text = "كَتَبَ الوَلَدُ"
        val range = expandToWords(text, 2, 3)
        assertEquals("كَتَبَ", text.substring(range.first, range.last + 1))
    }

    @Test
    fun pdfParcasiSayfaMetnindenTamamlanir() {
        val page = "Teklif\nDiğer tekliflerle karşılaştırırken saatlik  kişi sayısına bakın. Sonra karar verin."
        assertEquals(
            "karşılaştırırken saatlik kişi sayısına bakın",
            snapToPageWords("rırken saatlik kişi sayısına ba", page),
        )
        // Birden çok yerde geçen parça: hangisi olduğu bilinemez.
        assertEquals(null, snapToPageWords("ba", "bakın ve bakın"))
    }

    @Test
    fun pdfParcasiUctakiKelimelerleTamamlanir() {
        assertEquals(
            "karşılaştırırken saatlik kişi sayısına bakın",
            completeCutWords(
                "rırken saatlik kişi sayısına ba",
                listOf("bakın.", "karşılaştırırken"),
            ),
        )
        assertEquals("karşılaştırırken", completeCutWords("ştırır", listOf("karşılaştırırken")))
        assertEquals("saatlik kişi", completeCutWords("saatlik kişi", listOf("saatlik", "kişi")))
    }

    @Test
    fun turkceMetinTanınır() {
        assertTrue(TextLanguage.looksTurkish(List(5) { sentence + " Bu iş için bir teklif ve fiyat listesi hazırladık." }.joinToString(" ")))
        assertFalse(
            TextLanguage.looksTurkish(
                List(5) { "The quick brown fox jumps over the lazy dog and then it runs to the forest." }
                    .joinToString(" "),
            ),
        )
        // Türkçe adlar geçen İngilizce metin Türkçe sayılmaz.
        assertFalse(
            TextLanguage.looksTurkish(
                List(5) { "Mr. Kılıçdaroğlu met Mr. Işık in Eskişehir and they talked about the weather for a while." }
                    .joinToString(" "),
            ),
        )
        // Çok kısa örnek: karar yok.
        assertFalse(TextLanguage.looksTurkish("bu bir deneme"))
        assertTrue(TextLanguage.isTurkishCode("tr-TR"))
        assertEquals(TextLanguage.TURKISH, TextLanguage.decide("en", List(5) { sentence + " Bu bir iş ve fiyat için." }.joinToString(" ")))
        assertEquals(TextLanguage.TURKISH, TextLanguage.decide("tr", ""))
    }
}

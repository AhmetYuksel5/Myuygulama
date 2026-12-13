package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Doğrulayıcı V1 (ikinci tur): dokunuş yolları ve boyama. */
class VerifierGesturesUiPathsV1Test {

    private fun sel(texts: List<String?>, a: DocPos, b: DocPos): String =
        docText(texts, snapDocSelection(texts, a, b)!!.shown)

    // getOffsetForPosition, harfin sağ yarısına dokununca i+1 döndürür.
    @Test
    fun tekHarfliIsaret_sagYarisinaDokunus_isaretiBulmali() {
        val texts = listOf<String?>("Ben o da öyle dedim.")
        val i = texts[0]!!.indexOf(" o ") + 1
        val r = snapDocSelection(texts, DocPos(0, i), DocPos(0, i + 1))!!.shown
        val key = highlightKey(docText(texts, r))
        val marks = markRanges(texts, mapOf(key to HighlightColor.RED), mapOf(key to listOf(r)))
        assertNotNull("sol yarı", markAt(marks[0], i))
        // sağ yarı: offset = i + 1
        assertNotNull("sağ yarı (ReadingText onTap yolu)", markAt(marks[0], i + 1))
    }

    @Test
    fun duzTirnak_tekSayida_kalmamali() {
        val t = "He said \"hello world\" and left."
        val texts = listOf<String?>(t)
        val out = sel(texts, DocPos(0, t.indexOf("world") + 1), DocPos(0, t.indexOf("and") + 1))
        assertEquals(0, out.count { it == '"' } % 2)
    }

    @Test
    fun kisaltma_ucluDokunus_cumleBolmemeli() {
        val t = "Prof. Dr. Kahneman 2002'de ödül aldı. Sonra yazdı."
        val r = sentenceAt(t, t.indexOf("ödül"))!!
        assertEquals("Prof. Dr. Kahneman 2002'de ödül aldı.", t.substring(r.first, r.last + 1))
    }

    @Test
    fun ekranGoruntusu_uzunBasipSurukleme_vePaket() {
        val shot = "Bunlara “sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi) dendi."
        val texts = listOf<String?>(shot)
        // Uzun basış "sosyal"ın üstündeki tırnağa: en yakın kelime
        val w = wordNear(shot, shot.indexOf('“'), preferNext = true)!!
        assertEquals("sosyal", shot.substring(w.first, w.last + 1))
        assertEquals(
            "“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
            sel(texts, DocPos(0, w.first), DocPos(0, shot.indexOf("değiştirmesi") + 3)),
        )
    }

    @Test
    fun arapca_RTL_kelimeVeHareke() {
        val t = "قَالَ الرَّجُلُ: «هٰذَا كِتَابٌ»."
        val texts = listOf<String?>(t)
        val i = t.indexOf("كِتَابٌ")
        assertEquals("كِتَابٌ", sel(texts, DocPos(0, i + 2), DocPos(0, i + 3)))
        assertEquals("«هٰذَا كِتَابٌ».", sel(texts, DocPos(0, t.indexOf("هٰذَا") + 1), DocPos(0, i + 2)))
    }

    @Test
    fun parantezDengesi_ekranGoruntusu_kenarSecim() {
        val shot = "Bunlara “sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi) dendi."
        val texts = listOf<String?>(shot)
        val out = sel(texts, DocPos(0, shot.indexOf("priming") + 2), DocPos(0, shot.indexOf("fark") + 2))
        assertEquals(out.count { it == '(' }, out.count { it == ')' })
    }

    @Test
    fun tutamakIkiParagraf_bosParagrafSonrasi() {
        val texts = listOf<String?>("Birinci paragraf burada biter.", null, "İkinci paragraf başlar.")
        val out = sel(texts, DocPos(0, 10), DocPos(2, 3))
        assertEquals("paragraf burada biter.\n\nİkinci", out)
        assertNull(snapDocSelection(listOf<String?>(null, null), DocPos(0, 0), DocPos(1, 0)))
    }
}

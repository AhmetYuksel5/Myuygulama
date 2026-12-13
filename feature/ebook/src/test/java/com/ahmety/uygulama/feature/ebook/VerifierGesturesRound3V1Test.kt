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
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Doğrulayıcı V1 (üçüncü tur): dokunuş yolları, tutamaklar, boyama. */
class VerifierGesturesRound3V1Test {

    private val shot = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha bencil " +
        "davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne yerleştirilen " +
        "bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren tekrarlanamadı."

    private fun sentence(t: String, at: String): String {
        val r = sentenceAt(t, t.indexOf(at))!!
        return t.substring(r.first, r.last + 1)
    }

    // ReadingText onDragStart + onDrag yolunun kopyası.
    private fun longPressDrag(texts: List<String?>, start: DocPos, finger: DocPos): DocRange {
        val w = wordNear(texts[start.para]!!, start.offset, preferNext = true)!!
        val anchor = DocRange(DocPos(start.para, w.first), DocPos(start.para, w.last + 1))
        val word = wordNear(texts[finger.para]!!, finger.offset, preferNext = finger < anchor.start)!!
        val from = DocPos(finger.para, word.first)
        val to = DocPos(finger.para, word.last + 1)
        return snapDocSelection(texts, minOf(anchor.start, from), maxOf(anchor.end, to))!!.shown
    }

    @Test
    fun ekranGoruntusu_uzunBasSurukle_boyaKutuKayitAyni_dortRenk() {
        val texts = listOf<String?>(shot)
        val shown = longPressDrag(texts, DocPos(0, shot.indexOf("bakanların") + 2), DocPos(0, shot.indexOf(") dendi")))
        val painted = shown.paintIn(0, shot)!!
        val text = docText(texts, shown)
        assertEquals(shot.substring(painted.first, painted.last + 1), text)
        assertTrue(text, text.startsWith("bakanların") && text.endsWith("değiştirmesi)"))
        HighlightColor.entries.forEach { c ->
            val key = highlightKey(text)
            val marks = markRanges(texts, mapOf(key to c), mapOf(key to listOf(shown)))[0]
            assertEquals(painted, marks.single().range)
            for (o in painted.first..painted.last + 1) assertEquals(c, markAt(marks, o)?.value)
        }
    }

    @Test
    fun ucluDokunus_turkceDerFiiliCumleyiBolmeli() {
        val t = "Annem hep böyle der. Sonra gülerdi."
        assertEquals("Annem hep böyle der.", sentence(t, "Annem"))
    }

    @Test
    fun ucluDokunus_turkceGorFiiliCumleyiBolmeli() {
        val t = "Gel de kendin gör. Ben gidiyorum."
        assertEquals("Gel de kendin gör.", sentence(t, "Gel"))
    }

    @Test
    fun ucluDokunus_ingilizceNoCumleyiBolmeli() {
        val t = "She said no. Then she left."
        assertEquals("She said no.", sentence(t, "She"))
    }

    @Test
    fun ucluDokunus_arapcaSoruIsaretiCumleyiBolmeli() {
        val t = "هل أنت بخير؟ نعم أنا بخير."
        assertEquals("هل أنت بخير؟", sentence(t, "هل"))
    }

    @Test
    fun tutamak_kesisme_tekKelimeKalir() {
        // moveHandle(Start) uç sonu geçince: son kelime.
        val texts = listOf<String?>(shot)
        val words = snapDocSelection(texts, DocPos(0, shot.indexOf("sosyal")), DocPos(0, shot.indexOf("fark") + 4))!!.words
        val endText = texts[words.end.para]!!
        val last = wordNear(endText, words.end.offset - 1, preferNext = false)!!
        val shown = snapDocSelection(texts, DocPos(0, last.first), words.end)!!.shown
        assertEquals("fark", docText(texts, shown))
    }

    @Test
    fun ikiParagraf_tutamakAlttakineIner_boyaKayitAyni() {
        val p2 = "“Gel,” dedi. Sonra gitti."
        val texts = listOf<String?>(shot, null, p2)
        val shown = longPressDrag(texts, DocPos(0, shot.indexOf("tekrarlanamadı")), DocPos(2, p2.indexOf("Gel") + 1))
        val text = docText(texts, shown)
        assertEquals("tekrarlanamadı.\n\n“Gel,”", text)
        val key = highlightKey(text)
        val marks = markRanges(texts, mapOf(key to HighlightColor.BLUE), mapOf(key to listOf(shown)))
        assertEquals(shown.paintIn(0, shot), marks[0].single().range)
        assertEquals(shown.paintIn(2, p2), marks[2].single().range)
    }

    @Test
    fun tekHarfliKelime_uzunBasSagYari() {
        val t = "Ben o da öyle dedim."
        val i = t.indexOf(" o ") + 1
        assertEquals(i..i, wordRangeAt(t, i + 1))
        assertEquals(i..i, wordNear(t, i + 1, preferNext = true))
    }
}

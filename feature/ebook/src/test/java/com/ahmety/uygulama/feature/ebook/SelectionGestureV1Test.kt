package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Doğrulayıcı V1: dokunuş yolları (uzun basıp sürükleme, tutamaklar, çift
 * dokunuş) ReadingText/ReadingSelection'daki adımların aynısıyla taklit
 * ediliyor; her adımda boyanan == metin == yeniden boyanan.
 */
class SelectionGestureV1Test {

    /** ReadingSelectionState'in taklidi (sınıf internal, buradan kurulamıyor). */
    private class Sim(val texts: List<String?>) {
        var words: DocRange? = null
        var range: DocRange? = null
        var anchor: DocRange? = null

        fun select(a: DocPos, b: DocPos) {
            val s = snapDocSelection(texts, a, b) ?: return
            words = s.words; range = s.shown
        }

        // ReadingText onDragStart
        fun longPress(para: Int, offset: Int) {
            val w = wordNear(texts[para]!!, offset, preferNext = true)!!
            anchor = DocRange(DocPos(para, w.first), DocPos(para, w.last + 1))
            select(anchor!!.start, anchor!!.end)
        }

        // ReadingText onDrag
        fun dragTo(pos: DocPos) {
            val a = anchor!!
            val text = texts[pos.para] ?: return
            val w = wordNear(text, pos.offset, preferNext = pos < a.start) ?: return
            select(minOf(a.start, DocPos(pos.para, w.first)), maxOf(a.end, DocPos(pos.para, w.last + 1)))
        }

        // ReadingSelectionState.moveHandle
        fun moveStart(pos: DocPos) {
            val now = words!!
            val w = wordNear(texts[pos.para]!!, pos.offset, preferNext = true) ?: return
            val start = DocPos(pos.para, w.first)
            if (start < now.end) select(start, now.end) else {
                val last = wordNear(texts[now.end.para]!!, now.end.offset - 1, preferNext = false)!!
                select(DocPos(now.end.para, last.first), now.end)
            }
        }

        fun moveEnd(pos: DocPos) {
            val now = words!!
            val w = wordNear(texts[pos.para]!!, pos.offset, preferNext = false) ?: return
            val end = DocPos(pos.para, w.last + 1)
            if (end > now.start) select(now.start, end) else {
                val first = wordNear(texts[now.start.para]!!, now.start.offset, preferNext = true)!!
                select(now.start, DocPos(now.start.para, first.last + 1))
            }
        }

        fun doubleTap(para: Int, offset: Int) {
            val w = wordRangeAt(texts[para]!!, offset) ?: return
            select(DocPos(para, w.first), DocPos(para, w.last + 1))
        }

        fun text() = range?.let { docText(texts, it) }.orEmpty()
    }

    /** Seçim → kayıt → yeniden boyama: her paragraftaki boyalı parça seçimle aynı mı. */
    private fun assertRoundTrip(sim: Sim, color: HighlightColor = HighlightColor.RED) {
        val shown = sim.range
        assertNotNull(shown)
        val text = sim.text()
        // Boyama ReadingText'te shown.paintIn ile; metin docText(shown) ile.
        val painted = sim.texts.indices.mapNotNull { i ->
            val t = sim.texts[i] ?: return@mapNotNull null
            shown!!.paintIn(i, t)?.let { t.substring(it.first, it.last + 1) }
        }
        assertEquals(text.split("\n\n").filter { it.isNotEmpty() }, painted)
        val marks = markRanges(sim.texts, mapOf(highlightKey(text) to color))
        sim.texts.forEachIndexed { i, t ->
            if (t == null) return@forEachIndexed
            val part = shown!!.paintIn(i, t) ?: return@forEachIndexed
            assertTrue(
                "paragraf $i: $part boyanmadı; boyananlar ${marks[i].map { it.range }}",
                marks[i].any { it.range == part && it.whole == shown },
            )
            assertEquals(shown, markAt(marks[i], part.first)?.whole)
        }
    }

    private val p0 = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."
    private val p1 = "“Merhaba” dedi o, sonra ‘tren kazası’ diye ekledi."

    @Test
    fun uzunBasipSurukle_ekrandakiParagraf_herRenk() {
        HighlightColor.entries.forEach { color ->
            val sim = Sim(listOf(p0, p1))
            sim.longPress(0, p0.indexOf("bakanların") + 2)
            // Parmak kapanış parantezinin üstünde bitiyor.
            sim.dragTo(DocPos(0, p0.indexOf(")")))
            assertTrue(sim.text(), sim.text().startsWith("bakanların daha bencil"))
            assertTrue(sim.text(), sim.text().endsWith("değiştirmesi)"))
            assertRoundTrip(sim, color)
        }
    }

    @Test
    fun uzunBasipSurukle_sosyaldenBaslayinca_ikiTirnakDa() {
        val sim = Sim(listOf(p0, p1))
        sim.longPress(0, p0.indexOf("sosyal") + 1)
        sim.dragTo(DocPos(0, p0.indexOf("değiştirmesi") + 4))
        assertEquals(
            "“sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi)",
            sim.text(),
        )
        assertRoundTrip(sim)
    }

    @Test
    fun geriyeSurukle_ilkKelimeye() {
        val sim = Sim(listOf(p0, p1))
        sim.longPress(0, p0.indexOf("ikna") + 1)
        sim.dragTo(DocPos(0, 0))
        assertEquals("Bu konu ikna", sim.text())
        assertRoundTrip(sim, HighlightColor.BLUE)
    }

    @Test
    fun ikiParagrafa_surukle_veGeriGel() {
        val sim = Sim(listOf(p0, null, p1))
        sim.longPress(0, p0.indexOf("tekrarlanamadı") + 3)
        sim.dragTo(DocPos(2, p1.indexOf("dedi") + 1))
        assertEquals("tekrarlanamadı.\n\n“Merhaba” dedi", sim.text())
        assertRoundTrip(sim, HighlightColor.GREEN)
        // Geri dönünce tek paragrafa iner, tek kelime çıplak.
        sim.dragTo(DocPos(0, p0.length - 3))
        assertEquals("tekrarlanamadı", sim.text())
    }

    @Test
    fun ikinciParagraftanYukariSurukle() {
        val sim = Sim(listOf(p0, p1))
        sim.longPress(1, p1.indexOf("sonra") + 1)
        sim.dragTo(DocPos(0, p0.indexOf("bulguların", p0.indexOf("2012")) + 2))
        assertEquals("bulguların çoğu tekrarlanamadı.\n\n“Merhaba” dedi o, sonra", sim.text())
        assertRoundTrip(sim, HighlightColor.YELLOW)
    }

    @Test
    fun tutamaklar_ikiUcuda_veCapraz() {
        val sim = Sim(listOf(p0, p1))
        sim.longPress(0, p0.indexOf("sosyal") + 1)
        sim.dragTo(DocPos(0, p0.indexOf("priming") + 1))
        assertEquals("“sosyal priming”", sim.text())
        // Son tutamak sonraki paragrafa.
        sim.moveEnd(DocPos(1, p1.indexOf("kazası") + 2))
        assertTrue(sim.text(), sim.text().endsWith("\n\n“Merhaba” dedi o, sonra ‘tren kazası’"))
        assertRoundTrip(sim)
        // Baş tutamak açılış tırnağının üstüne bırakılıyor.
        sim.moveStart(DocPos(0, p0.indexOf("“")))
        assertTrue(sim.text(), sim.text().startsWith("“sosyal"))
        // Baş tutamak sonun ötesine: tek kelime (son kelime) kalır.
        sim.moveStart(DocPos(1, p1.length - 2))
        assertEquals("kazası", sim.text())
        assertRoundTrip(sim)
    }

    @Test
    fun ciftDokunus_tekHarfliKelime_veKesme() {
        val sim = Sim(listOf(p0, p1))
        sim.doubleTap(1, p1.indexOf(" o,") + 1)
        assertEquals("o", sim.text())
        assertRoundTrip(sim)
        sim.doubleTap(0, p0.indexOf("1990'larda") + 6)
        assertEquals("1990'larda", sim.text())
        assertRoundTrip(sim)
    }

    @Test
    fun uzunBasis_tirnagaBasinca_kelime() {
        val sim = Sim(listOf(p0, p1))
        sim.longPress(1, 0) // “ üstü
        assertEquals("Merhaba", sim.text())
        assertRoundTrip(sim)
    }

    @Test
    fun arapcaIkiParagraf() {
        val a0 = "قَالَ الرَّجُلُ «مَرْحَبًا بِكُمْ» ثُمَّ ذَهَبَ."
        val a1 = "وَفِي الْيَوْمِ التَّالِي عَادَ."
        val sim = Sim(listOf(a0, a1))
        sim.longPress(0, a0.indexOf("ثُمَّ") + 1)
        sim.dragTo(DocPos(1, a1.indexOf("الْيَوْمِ") + 2))
        assertEquals("ثُمَّ ذَهَبَ.\n\nوَفِي الْيَوْمِ", sim.text())
        assertRoundTrip(sim)
    }

    @Test
    fun ayniOzetIkiKezGeciyor_ikincisiSecilince() {
        val t = "bir kitap aldım ve bir kitap daha aldım"
        val sim = Sim(listOf(t))
        sim.longPress(0, t.lastIndexOf("bir") + 1)
        sim.dragTo(DocPos(0, t.lastIndexOf("kitap") + 2))
        assertEquals("bir kitap", sim.text())
        val key = highlightKey(sim.text())
        val marks = markRanges(listOf<String?>(t), mapOf(key to HighlightColor.YELLOW), mapOf(key to listOf(sim.range!!)))
        // Yer kaydedildiği için yalnız seçilen ikinci geçiş boyanıyor.
        assertEquals(listOf(sim.range!!.partIn(0, t.length)), marks[0].map { it.range })
    }

    /** Makale gövdesi "\n\n" ile bölünüyor; arada boş paragraf kalabiliyor. */
    @Test
    fun makale_bosParagrafAtlayanIkiParagrafSecim() {
        val body = "Birinci paragraf burada bitiyor.\n\n\n\nİkinci paragraf burada başlıyor."
        val paragraphs: List<String?> = body.split("\n\n")
        assertEquals(3, paragraphs.size)
        val sim = Sim(paragraphs)
        sim.longPress(0, paragraphs[0]!!.indexOf("bitiyor") + 1)
        sim.dragTo(DocPos(2, paragraphs[2]!!.indexOf("paragraf") + 1))
        assertRoundTrip(sim)
    }

    /** Altyazı gibi satır sonlu paragraf. */
    @Test
    fun paragrafIcindeSatirSonu() {
        val t = "Nereye gidiyorsun?\nEve dönüyorum."
        val sim = Sim(listOf(t))
        sim.longPress(0, 2)
        sim.dragTo(DocPos(0, t.indexOf("Eve") + 1))
        assertRoundTrip(sim)
    }
}

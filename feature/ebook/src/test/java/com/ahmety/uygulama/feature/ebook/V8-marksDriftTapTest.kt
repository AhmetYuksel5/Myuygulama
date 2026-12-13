package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.markAtTap
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V8-marks (R-son): Metin görünümünde sayfa bir oturum OCR'la (tek uzun
 * paragraf), sonra PDFBox'la (kısa paragraflar) okununca kayıtlı yer
 * paragrafın dışını gösteriyor. Ekranın yolu: pdfTextMarkOf → pdfTextMarksFor
 * → markRanges → markAtTap → openMark (anchor ?: whole) → pdfTextCurrent →
 * setHighlight / removeHighlight kuralları. Her adımda kayıt metninden
 * yeniden kuruluyor (uygulama yeniden açılmış gibi).
 */
class V8marksDriftTapTest {

    private data class Row(val title: String, var source: String)
    private val rows = mutableListOf<Row>()
    private val page = 4
    private fun base(c: HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 3, c)

    private fun markText(word: String, color: HighlightColor, place: String?) {
        val existing = rows.findHighlight(word) { it.title }
        if (existing == null) {
            rows += Row(word, HighlightRef.withPlaces(base(color), listOfNotNull(place)))
            return
        }
        existing.source = HighlightRef.sourceAfterMarking(
            existing.source.takeIf { HighlightRef.color(it) != null } ?: base(color), place, color,
        )
    }

    private fun removeText(word: String, place: String?) {
        val existing = rows.findHighlight(word) { it.title } ?: return
        when (val next = HighlightRef.sourceAfterRemoving(existing.source, place)) {
            null -> rows.remove(existing)
            existing.source -> Unit
            else -> existing.source = next
        }
    }

    private fun textMarks() = rows.mapNotNull { pdfTextMarkOf(it.title, it.source) }

    private fun spans(texts: List<String>): List<List<MarkSpan<HighlightColor>>> {
        val m = pdfTextMarksFor(textMarks(), page)
        return markRanges(texts, m.colors, m.places, m.placeColors)
    }

    /** Dokunuş: harf → işaret → kutu (sözcük, yer, şu anki renk). */
    private data class Opened(val word: String, val place: String, val current: HighlightColor?)

    private fun tap(texts: List<String>, para: Int, char: Int): Opened? {
        val mark = markAtTap(spans(texts)[para], listOf(char)) ?: return null
        val place = encodePlace(page, mark.anchor ?: mark.whole)
        val word = docText(texts, mark.whole)
        return Opened(word, place, pdfTextCurrent(textMarks(), word, place))
    }

    private fun painted(texts: List<String>) = spans(texts).flatten().map {
        texts[it.para].substring(it.range.first, it.range.last + 1) to it.value
    }

    // OCR oturumu: sayfa tek paragraf.
    private val ocr = listOf(
        "Başlık burada. Uzun bir giriş cümlesi var ve sonra kitap geçiyor; adam da kitap okuyor.",
    )

    // PDFBox oturumu: aynı sayfa kısa paragraflar.
    private val box = listOf(
        "Başlık burada.",
        "Uzun bir giriş cümlesi var ve sonra kitap geçiyor;",
        "adam da kitap okuyor.",
    )

    private fun at(text: String, word: String, nth: Int = 0): IntRange {
        var i = -1
        repeat(nth + 1) { i = text.indexOf(word, i + 1) }
        return i until i + word.length
    }

    private fun placeOf(para: Int, r: IntRange) = encodePlace(page, DocRange(DocPos(para, r.first), DocPos(para, r.last + 1)))

    @Test
    fun ocrdanPdfboxa_tasanYer_dokununcaAcilir_renkVeKaldirYalnizOYer() {
        // OCR oturumunda iki "kitap" ve bir "adam" farklı renklerle.
        val k1 = at(ocr[0], "kitap", 0)
        val k2 = at(ocr[0], "kitap", 1)
        val adam = at(ocr[0], "adam")
        markText("kitap", RED, placeOf(0, k1))
        markText("kitap", BLUE, placeOf(0, k2))
        markText("adam", GREEN, placeOf(0, adam))

        // PDFBox oturumu: hiçbir şey çökmüyor, her yer bir kez boyalı.
        val shown = painted(box)
        assertEquals(3, shown.size)
        assertEquals(setOf("kitap" to RED, "kitap" to BLUE, "adam" to GREEN), shown.toSet())

        // İlk kitap (2. paragraf) dokununca: kutuda kendi rengi KIRMIZI.
        val p1 = at(box[1], "kitap")
        val first = tap(box, 1, p1.first + 2)
        assertNotNull(first)
        assertEquals("kitap", first!!.word)
        assertEquals(RED, first.current)
        // Açılan yer kayıttaki yerle birebir (taşan ofsetlerle).
        assertTrue(HighlightRef.places(rows.first { it.title == "kitap" }.source).any {
            HighlightRef.placeBody(it) == HighlightRef.placeBody(first.place)
        })

        // Rengi YEŞİL yap: yalnız o yer değişiyor.
        markText(first.word, GREEN, first.place)
        assertEquals(setOf("kitap" to GREEN, "kitap" to BLUE, "adam" to GREEN), painted(box).toSet())

        // Üçüncü paragraftaki kitap: MAVİ, kaldır → yalnız o gidiyor.
        val p2 = at(box[2], "kitap")
        val second = tap(box, 2, p2.first)
        assertEquals(BLUE, second!!.current)
        removeText(second.word, second.place)
        assertEquals(setOf("kitap" to GREEN, "adam" to GREEN), painted(box).toSet())
        assertNull(tap(box, 2, p2.first))

        // adam hâlâ açılıyor; kaldırınca kitap kalıyor.
        val a = tap(box, 2, at(box[2], "adam").first)
        assertEquals(GREEN, a!!.current)
        removeText(a.word, a.place)
        assertEquals(listOf("kitap" to GREEN), painted(box))

        // Eski oturuma (OCR) dönüş: kalan yer yine doğru yerde, doğru renkte.
        assertEquals(listOf("kitap" to GREEN), painted(ocr))
        val back = tap(ocr, 0, k1.first)
        assertEquals(GREEN, back!!.current)
        removeText(back.word, back.place)
        assertTrue(rows.isEmpty())
        assertTrue(painted(box).isEmpty())
    }

    @Test
    fun tasanYer_isaretsizKelimeyeDokunmak_kutuAcmaz_cubukKalir() {
        markText("giriş", RED, placeOf(0, at(ocr[0], "giriş")))
        // Başlık paragrafındaki harf işaretsiz: işaret yok → çubuklar.
        assertNull(tap(box, 0, 2))
        assertEquals(listOf("giriş" to RED), painted(box))
    }

    @Test
    fun bozukKayit_negatifVeDevasaOfset_cokmez() {
        rows += Row("kitap", HighlightRef.withPlaces(base(RED), listOf("$page:1.999999-1.1000004", "$page:9.0-9.5")))
        // Kaçık yerler çizimi düşürmüyor; ya taşınıyor ya hiç boyanmıyor.
        val shown = painted(box)
        assertTrue(shown.all { it.first == "kitap" })
        shown.forEach { _ -> }
    }
}

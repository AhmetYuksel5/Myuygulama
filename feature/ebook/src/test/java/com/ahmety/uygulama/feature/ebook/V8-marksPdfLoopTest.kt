package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.markAtTap
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * V8-marks: PDF'in iki görünümünde dokun → kutu → renk / Kaldır döngüsü,
 * PdfReaderViewModel'in yaptığı gibi (setPdfHighlight / removePdfSpot /
 * setHighlight / removeHighlight kuralları, refreshMarks'ın boyaması).
 * Her adımdan sonra işaretler yalnız kayıt metninden yeniden kuruluyor
 * (uygulama yeniden açılmış gibi).
 */
class V8marksPdfLoopTest {

    private data class Row(val title: String, var source: String)
    private val rows = mutableListOf<Row>()
    private fun base(c: HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 9, c)

    // BookRepository.setPdfHighlight
    private fun markSpot(word: String, color: HighlightColor, page: Int, lines: List<PdfRect>, link: String?) {
        val existing = rows.findHighlight(word) { it.title }
        val source = HighlightRef.sourceAfterMarkingSpot(existing?.source, base(color), page, lines, link)
        if (existing == null) rows += Row(word, source) else existing.source = source
    }

    // BookRepository.removePdfSpot
    private fun removeSpot(word: String, page: Int, lines: List<PdfRect>) {
        val existing = rows.findHighlight(word) { it.title } ?: return
        when (val next = HighlightRef.sourceAfterRemovingSpot(existing.source, page, lines)) {
            null -> rows.remove(existing)
            existing.source -> Unit
            else -> existing.source = next
        }
    }

    // BookRepository.setHighlight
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

    // BookRepository.removeHighlight
    private fun removeText(word: String, place: String?) {
        val existing = rows.findHighlight(word) { it.title } ?: return
        when (val next = HighlightRef.sourceAfterRemoving(existing.source, place)) {
            null -> rows.remove(existing)
            existing.source -> Unit
            else -> existing.source = next
        }
    }

    // refreshMarks: sayfa görünümünün işaretleri.
    private fun pageMarks(): Map<Int, List<PdfMark>> = rows.flatMap { r ->
        HighlightRef.spots(r.source).mapNotNull { spot ->
            HighlightRef.spotColor(r.source, spot)?.let { PdfMark(r.title, spot, it) }
        }
    }.groupBy { it.spot.page }

    private fun textMarks() = rows.mapNotNull { pdfTextMarkOf(it.title, it.source) }

    /** Sayfa görünümünde dokunuş: (kelime, şu anki renk) ya da null (çubuklar). */
    private fun tapPage(page: Int, x: Float, y: Float): PdfMark? = pdfMarkAt(pageMarks()[page].orEmpty(), x, y)

    /** Metin görünümünde [page] sayfasında [para]/[char] harfine dokunuş: (metin, yer, şu anki renk). */
    private fun tapText(paragraphs: List<String>, page: Int, para: Int, char: Int): Triple<String, String, HighlightColor?>? {
        val marks = textMarks()
        val pm = pdfTextMarksFor(marks, page)
        val spans = markRanges(paragraphs, pm.colors, pm.places, pm.placeColors)
        val mark = markAtTap(spans[para], char) ?: return null
        val at = encodePlace(page, mark.anchor ?: mark.whole)
        val word = docText(paragraphs, mark.whole)
        return Triple(word, at, pdfTextCurrent(marks, word, at))
    }

    private fun paintedText(paragraphs: List<String>, page: Int): List<Pair<String, HighlightColor>> {
        val pm = pdfTextMarksFor(textMarks(), page)
        return markRanges(paragraphs, pm.colors, pm.places, pm.placeColors).flatten()
            .map { paragraphs[it.para].substring(it.range.first, it.range.last + 1) to it.value }
    }

    private val a = listOf(PdfRect(0.10f, 0.10f, 0.20f, 0.12f))
    private val b = listOf(PdfRect(0.30f, 0.50f, 0.40f, 0.52f))
    private val c = listOf(PdfRect(0.50f, 0.20f, 0.60f, 0.22f))

    @Test
    fun sayfaGorunumu_ayniSayfadaIkiIsaret_renkVeKaldirYalnizDokunulan() {
        markSpot("kapı", BLUE, 2, a, null)
        markSpot("kapı", BLUE, 2, b, null)
        markSpot("kapı", BLUE, 5, c, null)
        assertEquals(BLUE, tapPage(2, 0.15f, 0.11f)!!.color)
        // A kırmızı.
        val hitA = tapPage(2, 0.15f, 0.11f)!!
        markSpot(hitA.word, RED, 2, hitA.spot.lines, null)
        assertEquals(RED, tapPage(2, 0.15f, 0.11f)!!.color)
        assertEquals(BLUE, tapPage(2, 0.35f, 0.51f)!!.color)
        assertEquals(BLUE, tapPage(5, 0.55f, 0.21f)!!.color)
        // A kaldır.
        removeSpot("kapı", 2, tapPage(2, 0.15f, 0.11f)!!.spot.lines)
        assertNull(tapPage(2, 0.15f, 0.11f))
        assertEquals(BLUE, tapPage(2, 0.35f, 0.51f)!!.color)
        assertEquals(BLUE, tapPage(5, 0.55f, 0.21f)!!.color)
        println("V8p sayfa: ${rows.map { it.source }}")
    }

    @Test
    fun sayfaIsareti_metinYeriBiliniyor_metindenRenkVeKaldir_sayfayaDaYansiyor() {
        val paragraphs = listOf("Bir gün bir adam o kapıyı açtı.", "Sonra eve döndü.")
        val s = paragraphs[0].indexOf("kapıyı")
        val link = pdfTextLink(paragraphs, 3, "kapıyı")
        assertEquals(encodePlace(3, DocRange(DocPos(0, s), DocPos(0, s + 6))), link)
        markSpot("kapıyı", BLUE, 3, a, link)
        // Metinde dokun: şu anki renk mavi.
        val (w, at, cur) = tapText(paragraphs, 3, 0, s + 2)!!
        assertEquals("kapıyı" to BLUE, w to cur)
        // Metinde yeşile: sayfa görünümünde de yeşil.
        markText(w, GREEN, at)
        assertEquals(GREEN, tapText(paragraphs, 3, 0, s + 2)!!.third)
        assertEquals(GREEN, tapPage(3, 0.15f, 0.11f)!!.color)
        // Sayfa görünümünde sarıya: metinde de sarı.
        markSpot("kapıyı", YELLOW, 3, a, pdfTextLink(paragraphs, 3, "kapıyı"))
        assertEquals(YELLOW, tapText(paragraphs, 3, 0, s + 2)!!.third)
        // Metinden kaldır: sayfa görünümünden de gidiyor.
        removeText(w, tapText(paragraphs, 3, 0, s + 2)!!.second)
        assertNull(tapText(paragraphs, 3, 0, s + 2))
        assertNull(tapPage(3, 0.15f, 0.11f))
        println("V8p link kayıtlar: ${rows.map { it.source }}")
    }

    @Test
    fun sayfaIsareti_metinYeriBilinmiyor_metindeNasilGorunuyor() {
        // Kelime sayfada iki kez: sayfa görünümünde yalnız biri (A) işaretli.
        val paragraphs = listOf("Bir kapı açıldı.", "Sonra kapı kapandı.")
        assertNull(pdfTextLink(paragraphs, 2, "kapı"))
        markSpot("kapı", BLUE, 2, a, null)
        val painted = paintedText(paragraphs, 2)
        println("V8p bağsız tek işaret metinde: $painted")
        // İkinci sayfa işareti başka renkte.
        markSpot("kapı", RED, 2, b, null)
        println("V8p bağsız iki renk metinde: ${paintedText(paragraphs, 2)} sayfa=${pageMarks()[2]?.map { it.color }}")
        val t = tapText(paragraphs, 2, 1, paragraphs[1].indexOf("kapı") + 1)
        println("V8p bağsız dokunuş (2. geçiş): $t")
        // Metinden yalnız ikinci geçişi kaldırmak.
        removeText(t!!.first, t.second)
        println("V8p bağsız kaldırdıktan sonra: metin=${paintedText(paragraphs, 2)} sayfa=${pageMarks()[2]?.map { it.color }}")
    }

    @Test
    fun metinGorunumu_ayniKelimeUcYerde_ikiSayfa_yalnizDokunulanDegisir() {
        val p3 = listOf("Bir kapı açıldı ve kapı kapandı.")
        val p4 = listOf("Yine kapı.")
        val k1 = p3[0].indexOf("kapı")
        val k2 = p3[0].indexOf("kapı", k1 + 1)
        val k3 = p4[0].indexOf("kapı")
        markText("kapı", BLUE, encodePlace(3, DocRange(DocPos(0, k1), DocPos(0, k1 + 4))))
        markText("kapı", BLUE, encodePlace(3, DocRange(DocPos(0, k2), DocPos(0, k2 + 4))))
        markText("kapı", BLUE, encodePlace(4, DocRange(DocPos(0, k3), DocPos(0, k3 + 4))))
        val second = tapText(p3, 3, 0, k2 + 1)!!
        assertEquals(BLUE, second.third)
        markText(second.first, RED, second.second)
        assertEquals(BLUE, tapText(p3, 3, 0, k1 + 1)!!.third)
        assertEquals(RED, tapText(p3, 3, 0, k2 + 1)!!.third)
        assertEquals(BLUE, tapText(p4, 4, 0, k3 + 1)!!.third)
        removeText("kapı", tapText(p3, 3, 0, k1 + 1)!!.second)
        assertNull(tapText(p3, 3, 0, k1 + 1))
        assertEquals(RED, tapText(p3, 3, 0, k2 + 1)!!.third)
        assertEquals(BLUE, tapText(p4, 4, 0, k3 + 1)!!.third)
        assertEquals(listOf("kapı" to RED), paintedText(p3, 3))
        // Sayfa görünümünde metin işaretleri çizilmiyor (sayfa işareti yok).
        assertEquals(emptyMap<Int, List<PdfMark>>(), pageMarks())
    }
}

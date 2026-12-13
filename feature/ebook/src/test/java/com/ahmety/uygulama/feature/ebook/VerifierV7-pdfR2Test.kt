package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAtTap
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.nearestChars
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import kotlin.random.Random

/**
 * Doğrulayıcı V7-pdf, ikinci tur: kaymış yerlerin geçişlere dağıtılması,
 * yakındaki harflerden işaret seçimi ve PDF metin görünümünde sayfa
 * işaretinin dokunuşla açılması.
 */
class VerifierV7PdfR2Test {

    private val words = listOf("bir", "kitap", "the", "ve", "o", "Haus", "kapı", "der")

    private fun randomPara(r: Random): String =
        (0 until r.nextInt(0, 25)).joinToString(" ") { words[r.nextInt(words.size)] } +
            if (r.nextBoolean()) "." else ""

    private fun occurrencesOf(texts: List<String?>, word: String): List<DocRange> {
        val out = ArrayList<DocRange>()
        val re = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])")
        texts.forEachIndexed { p, t ->
            t ?: return@forEachIndexed
            re.findAll(t).forEach { out += DocRange(DocPos(p, it.range.first), DocPos(p, it.range.last + 1)) }
        }
        return out
    }

    /**
     * Rastgele paragraflar ve rastgele yerler (bir kısmı tam, bir kısmı
     * kaymış): istisna yok, tam yerler kendi yerinde, hiçbir geçiş iki kez
     * boyanmıyor, kaymış yer tam bir yerin üstüne binmiyor, sıralama uzundan
     * kısaya.
     */
    @Test
    fun rastgeleYerler_tekGecisTekYer_tamYerlerYerinde() {
        val r = Random(7)
        repeat(1500) { round ->
            val texts: List<String?> = List(r.nextInt(1, 12)) { if (r.nextInt(10) == 0) null else randomPara(r) }
            val word = words[r.nextInt(words.size)]
            val key = highlightKey(word)
            val occ = occurrencesOf(texts, word)
            val places = ArrayList<DocRange>()
            // Tam yerler.
            occ.shuffled(r).take(r.nextInt(0, occ.size + 1)).forEach { places += it }
            // Kaymış yerler: paragrafın içinde rastgele bir yer (metni
            // eşleşmiyor olabilir). Paragraftan taşan yer ayrı testte.
            repeat(r.nextInt(0, 5)) {
                val p = r.nextInt(texts.size)
                val len = texts[p]?.length ?: 0
                if (len < word.length) return@repeat
                val s = r.nextInt(0, len - word.length + 1)
                places += DocRange(DocPos(p, s), DocPos(p, s + word.length))
            }
            val raws = mapOf(key to places.map { encodePlace(3, it) })
            val spans = try {
                markRanges(texts, mapOf(key to HighlightColor.BLUE), placesInChapter(raws, 3))
            } catch (t: Throwable) {
                throw AssertionError("tur $round: $texts $places", t)
            }
            val flat = spans.flatten()
            // Her yer en çok bir geçiş boyuyor; bir geçiş en çok bir yerce boyanıyor.
            // Yeri hiç olmayan kayıt eskisi gibi her geçişte (yersiz) boyanıyor.
            if (places.isEmpty()) {
                assertTrue(flat.all { it.anchor == null })
                return@repeat
            }
            val byAnchor = flat.groupBy { it.anchor }
            byAnchor.values.forEach { list -> assertEquals("tur $round", 1, list.map { it.whole }.distinct().size) }
            val wholes = flat.map { it.whole }.distinct()
            wholes.forEach { w ->
                assertEquals("tur $round $texts $places: $w iki kez", 1, flat.filter { it.whole == w }.map { it.anchor }.distinct().size)
            }
            // Tam yerler kendi yerinde boyanıyor.
            val exact = places.distinct().filter { pl ->
                pl.start.para in texts.indices && texts[pl.start.para] != null &&
                    pl.end.offset <= texts[pl.start.para]!!.length &&
                    highlightKey(docText(texts, pl)) == key
            }
            exact.forEach { pl -> assertTrue("tur $round: tam yer $pl boyanmadı", flat.any { it.anchor == pl && it.whole == pl }) }
            // Kaymış yer tam yerin geçişiyle örtüşmüyor.
            flat.filter { it.anchor !in exact }.forEach { s ->
                exact.forEach { e ->
                    val overlap = e.start < s.whole.end && s.whole.start < e.end
                    assertTrue("tur $round: kaymış ${s.anchor} tam $e üstünde", !overlap)
                }
            }
            spans.forEach { list ->
                assertEquals(list.sortedByDescending { it.key.length }, list)
            }
        }
    }

    /** Çok sayıda kaymış yer ve sık geçen bir kelime: boyama hızlı kalıyor. */
    @Test
    fun cokKaymisYer_sikKelime_hizli() {
        val texts: List<String?> = List(400) { p -> (0 until 40).joinToString(" ") { if (it % 3 == 0) "the" else "w$p$it" } }
        val places = List(300) { i -> DocRange(DocPos(i, 1), DocPos(i, 4)) } // hepsi kaymış (offset 1)
        val raws = mapOf("the" to places.map { encodePlace(0, it) })
        val start = System.nanoTime()
        val spans = markRanges(texts, mapOf("the" to HighlightColor.RED), placesInChapter(raws, 0))
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(300, spans.flatten().size)
        assertTrue("markRanges $ms ms sürdü", ms < 1500)
    }

    /** Sayfa görünümü işareti metin görünümünde: dokunulan geçiş açılıyor, açılan yerde kutu sayfa işaretinin rengini gösteriyor. */
    @Test
    fun sayfaIsareti_metinGorunumundeDokununcaAcilir_renkDogru() {
        val page = 4
        val paragraphs = listOf("Bu kitap ve şu kitap.", "Başka paragraf.")
        val mark = PdfTextMark(
            key = highlightKey("kitap"),
            color = HighlightColor.GREEN,
            places = emptyList(),
            spotPage = page,
            spotColors = mapOf(page to HighlightColor.GREEN),
            hasSpots = true,
        )
        val pm = pdfTextMarksFor(listOf(mark), page)
        val spans = markRanges(paragraphs, pm.colors, pm.places, pm.placeColors)[0]
        assertEquals(2, spans.size)
        val tapped = markAtTap(spans, listOf(17))!!
        val at = encodePlace(page, tapped.anchor ?: tapped.whole)
        assertEquals("kitap", docText(paragraphs, tapped.whole))
        assertEquals(HighlightColor.GREEN, pdfTextCurrent(listOf(mark), "kitap", at))
        // Başka sayfada aynı kelime işaretli sayılmıyor.
        assertNull(pdfTextCurrent(listOf(mark), "kitap", encodePlace(page + 1, tapped.whole)))
    }

    /** Yakındaki harfler: eşitlikte verilen sıra, pay dışı yok, boş girdi boş. */
    @Test
    fun yakindakiHarfler_siraVePay() {
        val edges: (Int) -> Pair<Float, Float> = { it * 10f to it * 10f + 10f }
        assertEquals(listOf(2, 1, 3), nearestChars(25f, listOf(1, 2, 3), 6f, edges))
        // Tam sınır: iki harfe de uzaklık 0, verilen sıra korunuyor.
        assertEquals(listOf(1, 2), nearestChars(20f, listOf(1, 2), 0f, edges))
        assertEquals(emptyList<Int>(), nearestChars(25f, emptyList(), 4f, edges))
        assertEquals(listOf(2), nearestChars(25f, listOf(0, 2, 4), 4f, edges))
        // NaN genişlikli harf (bozuk ölçü) istisna atmıyor.
        val nan: (Int) -> Pair<Float, Float> = { Float.NaN to Float.NaN }
        nearestChars(5f, listOf(0, 1), 4f, nan)
    }

    /** İç içe işaretler: altındaki harfte en kısa; yakın harfte işaretli ilk. */
    @Test
    fun icIceIsaretler_enKisasiAcilir() {
        val r = DocRange(DocPos(0, 0), DocPos(0, 9))
        val outer = MarkSpan(0, 0..8, HighlightColor.YELLOW, "aaaa bbbb", r, r)
        val innerR = DocRange(DocPos(0, 5), DocPos(0, 9))
        val inner = MarkSpan(0, 5..8, HighlightColor.RED, "bbbb", innerR, innerR)
        assertEquals(HighlightColor.RED, markAtTap(listOf(outer, inner), listOf(6, 5))!!.value)
        assertEquals(HighlightColor.YELLOW, markAtTap(listOf(outer, inner), listOf(4, 5))!!.value)
        assertNull(markAtTap(listOf(outer, inner), listOf(20, 21)))
    }

    /**
     * Metin görünümünde kaydedilmiş yer, sayfanın metni başka bir yoldan
     * (PDFBox süreyi aştı → yazı tanıma; ya da paragraf kurucu bir sonraki
     * sürümde değişti) okununca paragrafın dışına düşüyor. Ekran işaretleri
     * bestelerken (`ReadingSelection.marks` → [markRanges]) hesaplıyor;
     * istisna uygulamayı düşürür ve her açılışta aynı sayfada tekrarlar.
     *
     * HATA (V7-pdf R2): `exactAt` → `docText` → `DocRange.paintIn` uzunluğa
     * kırpmıyor: StringIndexOutOfBoundsException.
     */
    @Ignore("V7-pdf R2: kaymış yer paragraftan taşınca markRanges çöküyor")
    @Test
    fun metinGorunumu_kaymisYerParagraftanTasiyor_cokmez() {
        val page = 7
        // Kaydedildiği hâl: PDFBox'ın tek uzun paragrafı, "kitap" 150. harfte.
        val before = listOf(
            "Birinci Bölüm",
            "a".repeat(150) + " kitap " + "b".repeat(40),
        )
        val saved = DocRange(DocPos(1, 151), DocPos(1, 156))
        assertEquals("kitap", docText(before, saved))
        val mark = PdfTextMark(
            key = highlightKey("kitap"),
            color = HighlightColor.YELLOW,
            places = listOf(encodePlace(page, saved)),
            spotPage = null,
        )
        // Şimdi okunan hâl: aynı sayfa yazı tanımayla iki kısa paragraf.
        val now = listOf("Birinci Bölüm", "a".repeat(60), "a".repeat(80) + " kitap " + "b".repeat(40))
        val pm = pdfTextMarksFor(listOf(mark), page)
        val spans = markRanges(now, pm.colors, pm.places, pm.placeColors)
        assertEquals(1, spans.flatten().size)
    }
}

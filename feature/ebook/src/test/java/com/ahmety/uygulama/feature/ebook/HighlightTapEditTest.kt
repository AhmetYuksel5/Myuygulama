package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAtTap
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.nearestChars
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import com.ahmety.uygulama.core.model.PdfSpot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * İşaretli yere tek dokunuş: hangi işaret açılıyor, kutuda hangi renk seçili
 * görünüyor, renk değiştirmek ve kaldırmak yalnız o yere dokunuyor mu.
 *
 * Ekranın yaptığının aynısı: kayıtlar düz metinden (kaynak alanı) okunuyor
 * (uygulama yeniden açılmış gibi), [markRanges] boyuyor, [markAtTap]
 * dokunulan harfi işarete çeviriyor, açılan yer `anchor ?: whole`.
 */
class HighlightTapEditTest {

    /** Kitap/makale okuyucusundaki bir kayıt: başlık ve kaynak alanı. */
    private data class Record(val title: String, val source: String)

    private val chapter = 2
    private val texts = listOf<String?>(
        // 0         1         2         3
        // 0123456789012345678901234567890
        "Bir gün bir adam o kapıyı açtı.",
        "İkinci paragraf burada bitiyor.",
    )

    private fun place(p: Int, s: Int, e: Int, pe: Int = p) = DocRange(DocPos(p, s), DocPos(pe, e))

    /** Kayıt: renk ve [places] yerleri (kendi rengiyle), depo kuralıyla kurulmuş. */
    private fun record(title: String, vararg places: Pair<DocRange, HighlightColor>): Record {
        val first = places.first()
        var source = HighlightRef.withPlaces(
            HighlightRef.encode(HighlightRef.KIND_BOOK, 7, first.second),
            listOf(encodePlace(chapter, first.first)),
        )
        places.drop(1).forEach { (range, color) ->
            source = HighlightRef.sourceAfterMarking(source, encodePlace(chapter, range), color)
        }
        return Record(title, source)
    }

    /** Ekranın boyaması: kayıtlar yalnız kaynak alanından okunuyor (yeniden açılış). */
    private fun paint(records: List<Record>): List<List<MarkSpan<HighlightColor>>> {
        val colors = records.associate { highlightKey(it.title) to HighlightRef.color(it.source)!! }
        val places = records.associate { highlightKey(it.title) to HighlightRef.places(it.source) }
        return markRanges(texts, colors, placesInChapter(places, chapter), placeColorsInChapter(places, chapter))
    }

    /** Kutudaki "şu anki renk" ve açılan yer, ekrandaki gibi. */
    private fun open(records: List<Record>, para: Int, char: Int): Triple<String, String, HighlightColor?>? {
        val mark = markAtTap(paint(records)[para], char) ?: return null
        val at = encodePlace(chapter, mark.anchor ?: mark.whole)
        val word = docText(texts, mark.whole)
        val colors = records.associate { highlightKey(it.title) to HighlightRef.color(it.source)!! }
        val places = records.associate { highlightKey(it.title) to HighlightRef.places(it.source) }
        return Triple(word, at, markForPlace(colors, places, word, at, HighlightRef::placeColor))
    }

    private val all = listOf(
        record("bir adam", place(0, 8, 16) to BLUE),
        record("adam", place(0, 12, 16) to GREEN),
        record("o", place(0, 17, 18) to RED),
        record("kapıyı", place(0, 19, 25) to YELLOW),
        record("açtı.\n\nİkinci", place(0, 26, 6, pe = 1) to BLUE),
    )

    @Test
    fun dokunulanHarf_dogruIsaretiAcar() {
        // Tek harf.
        assertEquals("o" to RED, open(all, 0, 17)!!.let { it.first to it.third })
        // Yan yana iki işaret: aradaki boşluk hiçbirini açmıyor, iki yandaki harf kendi işaretini.
        assertNull(open(all, 0, 18))
        assertEquals("kapıyı", open(all, 0, 19)!!.first)
        assertEquals("kapıyı", open(all, 0, 24)!!.first)
        // İç içe: ortak harfte kısa olan (üstte boyanan), yalnız uzunda uzun olan.
        assertEquals("adam" to GREEN, open(all, 0, 13)!!.let { it.first to it.third })
        assertEquals("bir adam" to BLUE, open(all, 0, 9)!!.let { it.first to it.third })
        // Öbeğin içindeki boşluk öbeği açıyor.
        assertEquals("bir adam", open(all, 0, 11)!!.first)
        // İki paragrafa yayılan işaret: paragrafın sonundaki nokta ve sonraki paragrafın başı.
        assertEquals("açtı.\n\nİkinci", open(all, 0, 30)!!.first)
        assertEquals("açtı.\n\nİkinci", open(all, 1, 0)!!.first)
        assertEquals(BLUE, open(all, 1, 3)!!.third)
        // İşaretsiz yer ve satırın dışı (harf yok): işaret yok, çubuklar açılıp kapanıyor.
        assertNull(open(all, 1, 12))
        assertNull(markAtTap(paint(all)[0], null))
        // Paragrafın ilk harfi işaretsiz.
        assertNull(open(all, 0, 0))
    }

    @Test
    fun esitUzunlukta_ustteBoyananAcilir() {
        val a = MarkSpan(0, 0..4, YELLOW, "aaaaa", place(0, 0, 5))
        val b = MarkSpan(0, 3..7, BLUE, "bbbbb", place(0, 3, 8))
        // Boyama listedeki sırayla, sonraki üstte; dokunuş da o.
        assertEquals(BLUE, markAtTap(listOf(a, b), 4)!!.value)
        assertEquals(YELLOW, markAtTap(listOf(a, b), 1)!!.value)
        assertEquals(BLUE, markAtTap(listOf(a, b), 7)!!.value)
        assertNull(markAtTap(listOf(a, b), 8))
    }

    @Test
    fun ayniKelimeIkiYerde_renkDegisimiVeKaldirmaYalnizOYerde() {
        // "bir": paragrafın başında mavi, ortasında sarı.
        val first = place(0, 0, 3)
        val second = place(0, 8, 11)
        var bir = record("bir", first to BLUE, second to YELLOW)
        assertEquals(BLUE, open(listOf(bir), 0, 1)!!.third)
        assertEquals(YELLOW, open(listOf(bir), 0, 9)!!.third)

        // İkinci yerin rengi yeşile: ilki mavi kalıyor.
        val (_, at, _) = open(listOf(bir), 0, 9)!!
        bir = bir.copy(source = HighlightRef.sourceAfterMarking(bir.source, at, GREEN))
        val painted = paint(listOf(bir))[0].associate { it.range to it.value }
        assertEquals(mapOf((0..2) to BLUE, (8..10) to GREEN), painted)

        // İkinci yeri kaldır: ilki duruyor, kayıt (kelime kartı) silinmiyor.
        val removed = HighlightRef.sourceAfterRemoving(bir.source, open(listOf(bir), 0, 9)!!.second)
        assertNotNull(removed)
        bir = bir.copy(source = removed!!)
        assertEquals(listOf((0..2) to BLUE), paint(listOf(bir))[0].map { it.range to it.value })
        assertNull(open(listOf(bir), 0, 9))

        // Son yeri de kaldırınca kayıt gidiyor.
        assertNull(HighlightRef.sourceAfterRemoving(bir.source, open(listOf(bir), 0, 1)!!.second))
    }

    @Test
    fun kaymisParagraf_yakindakiGecisteBoyanir_kaldirmaKayitliYeriSiler() {
        // Sayfa başka yoldan okunup paragraflara başka bölündü: kayıtlı yer
        // 0. paragrafta, kelime artık 1. paragrafta.
        val stored = place(0, 4, 10)
        val rec = Record("kapıyı", HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, BLUE), listOf(encodePlace(chapter, stored))))
        val shifted = listOf<String?>("Başka bir giriş.", "Bir adam o kapıyı açtı.")
        val colors = mapOf(highlightKey(rec.title) to BLUE)
        val places = mapOf(highlightKey(rec.title) to HighlightRef.places(rec.source))
        val spans = markRanges(shifted, colors, placesInChapter(places, chapter), placeColorsInChapter(places, chapter))
        val mark = markAtTap(spans[1], 12)!!
        assertEquals("kapıyı", docText(shifted, mark.whole))
        // Açılan yer kayıtlı yer: kaldırmak ve kutudaki renk kayıtla birebir eşleşiyor.
        assertEquals(stored, mark.anchor)
        assertNull(HighlightRef.sourceAfterRemoving(rec.source, encodePlace(chapter, mark.anchor!!)))
        // Uzak paragraftaki geçiş (sekizden fazla) boyanmıyor.
        val far = List<String?>(12) { "Dolgu cümlesi." } + "Bir adam o kapıyı açtı."
        assertEquals(0, markRanges(far, colors, placesInChapter(places, chapter)).flatten().size)
    }

    @Test
    fun pdfMetinGorunumu_dokunulanYerinRengi_veYalnizOYer() {
        val page = 3
        val here = encodePlace(page, place(0, 8, 11))
        val other = encodePlace(5, place(0, 0, 3))
        var source = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 9, BLUE), listOf(here, other))
        source = HighlightRef.sourceAfterMarking(source, here, YELLOW)
        val text = listOf<String?>("Bir gün bir adam")

        fun tap(src: String): Pair<String, HighlightColor?>? {
            val marks = listOfNotNull(pdfTextMarkOf("bir", src))
            val pageMarks = pdfTextMarksFor(marks, page)
            val spans = markRanges(text, pageMarks.colors, pageMarks.places, pageMarks.placeColors)
            val mark = markAtTap(spans[0], 9) ?: return null
            val at = encodePlace(page, mark.anchor ?: mark.whole)
            return at to pdfTextCurrent(marks, docText(text, mark.whole), at)
        }
        val (at, current) = tap(source)!!
        assertEquals(YELLOW, current)
        // Renk değişimi yalnız bu sayfadaki yer; 5. sayfadaki mavi kalıyor.
        val recolored = HighlightRef.sourceAfterMarking(source, at, RED)
        assertEquals(RED, tap(recolored)!!.second)
        assertEquals(BLUE, HighlightRef.colorAt(recolored, other))
        // Kaldırınca bu sayfada boyalı bir şey kalmıyor, öteki sayfadaki yer duruyor.
        val removed = HighlightRef.sourceAfterRemoving(recolored, at)!!
        assertNull(tap(removed))
        assertEquals(listOf(other), HighlightRef.places(removed).map(HighlightRef::placeBody))
    }

    @Test
    fun pdfSayfaGorunumu_kilPayiIskalasaBileAcilir_icIceEnKucuk() {
        val big = PdfMark("bir adam", PdfSpot(0, 0.1f, 0.1f, 0.5f, 0.12f), BLUE)
        val small = PdfMark("adam", PdfSpot(0, 0.3f, 0.1f, 0.5f, 0.12f), GREEN)
        val letter = PdfMark("o", PdfSpot(0, 0.6f, 0.1f, 0.61f, 0.12f), RED)
        val marks = listOf(big, small, letter)
        assertEquals(small, pdfMarkAt(marks, 0.4f, 0.11f))
        assertEquals(big, pdfMarkAt(marks, 0.2f, 0.11f))
        // Tek harfin yanına kıl payı: yine o harf.
        assertEquals(letter, pdfMarkAt(marks, 0.615f, 0.11f))
        // Uzak: işaret yok (çubuklar).
        assertNull(pdfMarkAt(marks, 0.8f, 0.5f))
        assertNull(pdfMarkAt(emptyList(), 0.5f, 0.5f))
        // Satırı olmayan bozuk işaret düşürmüyor.
        val broken = PdfMark("x", PdfSpot(0, 0f, 0f, 0f, 0f, lines = emptyList()), BLUE)
        assertNull(pdfMarkAt(listOf(broken), 0.5f, 0.5f))
    }

    @Test
    fun pdfSayfaGorunumu_renkDegisimiVeKaldirmaYalnizDokunulanIsaret() {
        val base = { c: HighlightColor -> HighlightRef.encode(HighlightRef.KIND_BOOK, 9, c) }
        val one = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
        val two = listOf(PdfRect(0.1f, 0.5f, 0.2f, 0.52f))
        var source = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 0, one)
        source = HighlightRef.sourceAfterMarkingSpot(source, base(YELLOW), 4, two)
        // 4. sayfadakinin rengi yeşile: 0. sayfadaki mavi kalıyor.
        source = HighlightRef.sourceAfterMarkingSpot(source, base(GREEN), 4, two)
        val colors = HighlightRef.spots(source).associate { it.page to HighlightRef.spotColor(source, it) }
        assertEquals(mapOf(0 to BLUE, 4 to GREEN), colors)
        assertEquals(2, HighlightRef.spots(source).size)
        // 4. sayfadakini kaldır: 0. sayfadaki duruyor.
        val removed = HighlightRef.sourceAfterRemovingSpot(source, 4, two)!!
        assertEquals(listOf(0), HighlightRef.spots(removed).map { it.page })
        assertNull(HighlightRef.sourceAfterRemovingSpot(removed, 0, one))
    }

    /**
     * Parmağın yakınındaki harfler, ekrandaki `charsUnder` gibi: her harf
     * 10 px, boşluklar 5 px; pay 4 px. İmleç adayları parmağın iki yanı.
     */
    private fun charsNear(text: String, x: Float, slop: Float = 4f): List<Int> {
        val lefts = FloatArray(text.length + 1)
        text.forEachIndexed { i, c -> lefts[i + 1] = lefts[i] + if (c == ' ') 5f else 10f }
        val under = (0 until text.length).firstOrNull { x < lefts[it + 1] } ?: text.length
        return nearestChars(x, (under - 2..under + 1).filter { it in text.indices }, slop) { lefts[it] to lefts[it + 1] }
    }

    @Test
    fun tekHarfinYanindakiBosluk_payinIcindeyseHarfinIsaretiAcilir() {
        val spans = paint(all)[0]
        val text = texts[0]!!
        val lefts = FloatArray(text.length + 1)
        text.forEachIndexed { i, c -> lefts[i + 1] = lefts[i] + if (c == ' ') 5f else 10f }
        val oLeft = lefts[17]
        val oRight = lefts[18]
        // "o"nun hemen solu ve sağı (boşlukta, 2 px): yine "o". Eskiden
        // altındaki boşluk alınıyor, çubuklar açılıp kapanıyordu.
        assertEquals(RED, markAtTap(spans, charsNear(text, oLeft - 2f))!!.value)
        assertEquals(RED, markAtTap(spans, charsNear(text, oRight + 2f))!!.value)
        assertEquals(RED, markAtTap(spans, charsNear(text, oLeft + 5f))!!.value)
        // "o" ile "kapıyı" arasındaki dar boşlukta parmağa yakın olan açılıyor.
        assertEquals(RED, markAtTap(spans, charsNear(text, oRight + 1f))!!.value)
        assertEquals(YELLOW, markAtTap(spans, charsNear(text, lefts[19] - 1f))!!.value)
        // İşaretsiz "n"nin ortası; "bir"in "b"si 10 px ötede, payın dışında.
        assertNull(markAtTap(spans, charsNear(text, lefts[6] + 5f)))
        // İki işaretsiz kelimenin arasındaki boşluk.
        assertNull(markAtTap(spans, charsNear(text, lefts[3] + 2.5f)))
        // İşaretsiz harfin ortası: işaret yok.
        assertNull(markAtTap(spans, charsNear(text, 15f)))
        // Satırın dışı (aday yok).
        assertNull(markAtTap(spans, emptyList<Int>()))
    }

    @Test
    fun bitisikIkiIsaret_altindakiHarfKazanir() {
        val a = MarkSpan(0, 0..4, YELLOW, "aaaaa", place(0, 0, 5))
        val b = MarkSpan(0, 5..9, BLUE, "bbbbb", place(0, 5, 10))
        val text = "aaaaabbbbb"
        // İlk işaretin son harfi, ikincinin ilk harfinin 1 px yanında.
        assertEquals(YELLOW, markAtTap(listOf(a, b), charsNear(text, 49f))!!.value)
        assertEquals(BLUE, markAtTap(listOf(a, b), charsNear(text, 51f))!!.value)
        // Altındaki harf işaretli değilse en yakın işaretli harf.
        val c = MarkSpan(0, 0..0, RED, "a", place(0, 0, 1))
        assertEquals(listOf(1, 0), nearestChars(12f, listOf(0, 1, 2), 4f) { it * 10f to it * 10f + 10f })
        assertEquals(RED, markAtTap(listOf(c), listOf(1, 0))!!.value)
    }

    /** Yerleri verilmiş tek kaydın boyanması: (aralık, yer) çiftleri. */
    private fun painted(text: List<String?>, word: String, places: List<DocRange>): List<List<Pair<IntRange, DocRange?>>> {
        val raws = mapOf(highlightKey(word) to places.map { encodePlace(chapter, it) })
        return markRanges(text, mapOf(highlightKey(word) to BLUE), placesInChapter(raws, chapter))
            .map { list -> list.map { it.range to it.anchor } }
    }

    @Test
    fun kaymisYer_tamTutanYerinGecisineDusmez_kaldirmaGorunur() {
        // 0. paragrafta iki "kitap"; biri yerini tam tutuyor, öteki kaymış
        // (kayıt eski bölünmeden: "itap " gösteriyor) ve aynı paragrafta.
        val text = listOf<String?>("Bu kitap ve şu kitap güzel.")
        val exact = place(0, 3, 8)
        val stale = place(0, 4, 9)
        val spans = painted(text, "kitap", listOf(stale, exact))[0]
        // İki yer iki ayrı geçişte; aynı geçiş iki kez boyanmıyor.
        assertEquals(setOf(3..7 to exact, 15..19 to stale), spans.toSet())
        // Dokunulan tam yer kaldırılınca boyalı geçiş bir azalıyor (eskiden iki
        // yer aynı geçişi boyuyordu, ilk "Kaldır" hiçbir şey değiştirmiyordu).
        // Kalan kaymış yerin gerçek yeri bilinmiyor; en yakın geçişe dönüyor.
        val after = painted(text, "kitap", listOf(stale))[0]
        assertEquals(listOf(3..7 to stale), after)
        // Tek geçiş, iki yer: geçişi tam tutan alıyor, öteki boyanmıyor.
        val one = listOf<String?>("Bu kitap güzel.")
        assertEquals(listOf(3..7 to exact), painted(one, "kitap", listOf(stale, exact))[0])
    }

    @Test
    fun ikiKaymisYer_yakinParagraflardaAyriGecislere_enYakinCiftOnce() {
        // Kayıtlar eski bölünmede 0. paragrafta; metin artık 1. paragrafta.
        val text = listOf<String?>("Başka bir giriş.", "kitap ve uzun bir aradan sonra yine kitap")
        val a = place(0, 10, 15)
        val b = place(0, 2, 7)
        val spans = painted(text, "kitap", listOf(a, b)).flatten()
        // Sıradaki ilk yer (a) en yakın geçişi (0) kapmıyor: b ona daha yakın.
        assertEquals(setOf(0..4 to b, 36..40 to a), spans.toSet())
        assertEquals(2, spans.map { it.first }.distinct().size)
        // Tek geçiş varsa yalnız biri boyanıyor; çift boya yok.
        val single = listOf<String?>("Başka bir giriş.", "kitap burada.")
        val one = painted(single, "kitap", listOf(a, b)).flatten()
        assertEquals(1, one.size)
        assertEquals(b, one.single().second)
        assertTrue(painted(single, "kitap", listOf(a)).flatten().single().second == a)
    }

    @Test
    fun paragraftanTasanYer_cokmez_enYakinGeciseTasinir() {
        // Metin görünümünde sayfa bir oturum tek uzun paragraf, sonra kısa
        // paragraflar olarak okunursa kayıtlı yer paragrafın sonunu aşıyor.
        val texts = listOf("Birinci Bölüm", "Bu kısa paragrafta kitap kelimesi tam bir kez geçiyor burada.")
        val far = DocRange(DocPos(1, 151), DocPos(1, 156))
        assertEquals(null, far.partIn(1, texts[1].length))
        assertEquals("", docText(texts, far))
        val half = DocRange(DocPos(1, 55), DocPos(1, 400))
        assertEquals(55 until texts[1].length, half.partIn(1, texts[1].length))
        val spans = markRanges(texts, mapOf("kitap" to RED), mapOf("kitap" to listOf(far))).flatten()
        assertEquals(1, spans.size)
        assertEquals("kitap", texts[1].substring(spans.single().range.first, spans.single().range.last + 1))
    }
}

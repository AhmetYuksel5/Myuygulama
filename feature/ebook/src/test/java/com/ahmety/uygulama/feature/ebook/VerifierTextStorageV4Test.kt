package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.inWordAt
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameHighlight
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Doğrulayıcı V4 (metin ve kayıt). Okuyucunun yolunu taklit ediyor:
 * çift/üçlü dokunuş, uzun basıp sürükleme → kutu metni → depo (kitap ve
 * makale aynı kural) → yeniden boyama → işarete dokunma → kaldırma.
 */
class VerifierTextStorageV4Test {

    // --- Okuyucunun ve deponun taklidi ---

    private class Entry(val title: String, var source: String)

    private class Reader(raw: List<String?>, val chapter: Int = 0) {
        /** rememberReadingSelection: boş paragraf null. */
        val texts: List<String?> = raw.map { it?.takeIf { s -> s.isNotBlank() } }
        val entries = mutableListOf<Entry>()

        fun doubleTap(p: Int, offset: Int): DocRange? {
            val t = texts[p] ?: return null
            val w = wordRangeAt(t, offset) ?: return null
            return snapDocSelection(texts, DocPos(p, w.first), DocPos(p, w.last + 1))?.shown
        }

        fun tripleTap(p: Int, offset: Int): DocRange? {
            val t = texts[p] ?: return null
            val w = wordRangeAt(t, offset) ?: return null
            val pending = snapDocSelection(texts, DocPos(p, w.first), DocPos(p, w.last + 1))!!.words
            val b = sentenceAt(t, pending.start.offset) ?: return snapDocSelection(texts, pending.start, pending.end)?.shown
            return snapDocSelection(texts, DocPos(p, b.first), DocPos(p, b.last + 1))?.shown
        }

        /** Uzun bas (p1,o1), sürükle (p2,o2), bırak. */
        fun drag(p1: Int, o1: Int, p2: Int, o2: Int): DocRange? {
            val t1 = texts[p1] ?: return null
            val w = wordNear(t1, o1, preferNext = true) ?: return null
            val anchor = DocRange(DocPos(p1, w.first), DocPos(p1, w.last + 1))
            var shown = snapDocSelection(texts, anchor.start, anchor.end)?.shown
            val t2 = texts[p2] ?: return shown
            val pos = DocPos(p2, o2)
            val word = wordNear(t2, o2, preferNext = pos < anchor.start) ?: return shown
            val from = DocPos(p2, word.first)
            val to = DocPos(p2, word.last + 1)
            shown = snapDocSelection(texts, minOf(anchor.start, from), maxOf(anchor.end, to))?.shown
            return shown
        }

        fun place(r: DocRange) = encodePlace(chapter, r)

        // Depo: BookRepository.setHighlight / ReaderScreens.highlight ile aynı.
        fun mark(word: String, place: String?, color: HighlightColor) {
            val trimmed = word.trim()
            if (trimmed.isEmpty()) return
            val existing = entries.firstOrNull { sameHighlight(it.title, trimmed) }
            val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 1, color)
            if (existing == null) {
                entries += Entry(trimmed, HighlightRef.withPlaces(base, listOfNotNull(place)))
                return
            }
            existing.source = HighlightRef.sourceAfterMarking(
                existing.source.takeIf { HighlightRef.color(it) != null } ?: base, place, color,
            )
        }

        fun remove(word: String, place: String?) {
            val trimmed = word.trim()
            val existing = entries.firstOrNull { sameHighlight(it.title, trimmed) } ?: return
            when (val next = HighlightRef.sourceAfterRemoving(existing.source, place)) {
                null -> entries.remove(existing)
                existing.source -> Unit
                else -> existing.source = next
            }
        }

        // refreshHighlights
        val colors get() = entries.mapNotNull { e -> HighlightRef.color(e.source)?.let { highlightKey(e.title) to it } }.toMap()
        val places get() = entries.mapNotNull { e ->
            HighlightRef.places(e.source).takeIf { it.isNotEmpty() }?.let { highlightKey(e.title) to it }
        }.toMap()

        fun spans(): List<List<MarkSpan<HighlightColor>>> =
            markRanges(texts, colors, placesInChapter(places, chapter), placeColorsInChapter(places, chapter))

        fun current(word: String, place: String?) =
            markForPlace(colors, places, word, place, HighlightRef::placeColor)

        /** İşarete dokunma: (kutu metni, kutudaki renk, yer). */
        fun tap(p: Int, offset: Int): Triple<String, HighlightColor?, String>? {
            val m = markAt(spans()[p], offset) ?: return null
            val text = docText(texts, m.whole)
            val place = place(m.anchor ?: m.whole)
            return Triple(text, current(text, place), place)
        }

        /** Ekranda o aralıkta görünen renk (her harf için üstteki işaret). */
        fun paintedColors(r: DocRange): Set<HighlightColor?> {
            val s = spans()
            val out = mutableSetOf<HighlightColor?>()
            for (p in r.start.para..r.end.para) {
                val t = texts.getOrNull(p) ?: continue
                val part = r.paintIn(p, t) ?: continue
                for (o in part) out += s[p].filter { o in it.range }.minByOrNull { it.key.length }?.value
            }
            return out
        }

        fun paintedText(): String = spans().flatMapIndexed { p, l ->
            l.map { texts[p]!!.substring(it.range.first, it.range.last + 1) }
        }.joinToString("|")
    }

    private val failures = mutableListOf<String>()
    private fun check(ok: Boolean, msg: () -> String) {
        if (!ok) failures += msg()
    }

    private fun noCut(texts: List<String?>, r: DocRange): Boolean {
        val st = texts[r.start.para]!!
        val et = texts[r.end.para]!!
        val s = r.start.offset
        val e = r.end.offset
        val okS = s <= 0 || s >= st.length || !(inWordAt(st, s - 1) && inWordAt(st, s))
        val okE = e <= 0 || e >= et.length || !(inWordAt(et, e - 1) && inWordAt(et, e))
        return okS && okE
    }

    private fun balanced(text: String): Boolean {
        val pairs = listOf('(' to ')', '“' to '”', '«' to '»', '[' to ']')
        if (pairs.any { (o, c) -> text.count { it == o } != text.count { it == c } }) return false
        return text.count { it == '"' } % 2 == 0
    }

    /** Bir seçim için tam döngü, bir renk. */
    private fun cycle(name: String, raw: List<String?>, select: (Reader) -> DocRange?, color: HighlightColor, expect: String? = null) {
        val r = Reader(raw)
        val shown = select(r)
        if (shown == null) {
            failures += "$name: seçim yok"; return
        }
        val text = docText(r.texts, shown)
        if (expect != null) check(text == expect) { "$name: kutu «$text» beklenen «$expect»" }
        check(noCut(r.texts, shown)) { "$name: kelime kesik «$text»" }
        check(balanced(text)) { "$name: dengesiz tırnak/parantez «$text»" }
        val place = r.place(shown)
        check(r.current(text, place) == null) { "$name: işaretlemeden önce renk var" }
        r.mark(text, place, color)
        check(r.paintedText() == text.replace("\n\n", "|")) { "$name/$color: boyanan «${r.paintedText()}» kutu «$text»" }
        check(r.paintedColors(shown) == setOf(color)) { "$name/$color: boya rengi ${r.paintedColors(shown)}" }
        check(r.current(text, place) == color) { "$name/$color: kutudaki renk ${r.current(text, place)}" }
        // İşaretin ortasına ve son harfine dokun.
        val mid = shown.start.offset
        val tapped = r.tap(shown.start.para, mid)
        check(tapped?.first == text) { "$name/$color: dokununca «${tapped?.first}» açıldı, kayıt «$text»" }
        check(tapped?.second == color) { "$name/$color: dokununca renk ${tapped?.second}" }
        // Başka renge çevir.
        val other = HighlightColor.entries.first { it != color }
        r.mark(tapped!!.first, tapped.third, other)
        check(r.paintedColors(shown) == setOf(other)) { "$name/$color→$other: yeniden renk ${r.paintedColors(shown)}" }
        check(r.entries.size == 1) { "$name: renk değişince ikinci kayıt ${r.entries.map { it.title }}" }
        r.remove(text, tapped.third)
        check(r.paintedText().isEmpty()) { "$name/$color: kaldırınca kalan «${r.paintedText()}»" }
        check(r.entries.isEmpty()) { "$name/$color: kaldırınca kayıt kaldı" }
    }

    private fun idx(t: String, w: String, from: Int = 0) = t.indexOf(w, from).also { require(it >= 0) { w } }

    // --- Metinler ---
    private val p0 = "Işık ve ılık bir “sabah” geldi; dış kapıdaki diş hekimi (Dr. Ali'nin oğlu) 3.5 saat bekledi."
    private val p1 = "O gün kır evindeki kir, 1.000 kişi ve 2,5 ton yük kaldı: a harfi gibi tek bir şey."
    private val p2 = "أَيْنَ الكِتَابُ؟ هُوَ عَلَى الطَّاوِلَةِ."
    private val p3 = "‘Tren kazası’ dediğimiz şey, Ahmet’in “Nutuk”unu okuduğu gün oldu."
    private val p4 = "bir gün bir adam bir kapıyı açtı ve bir daha kapamadı."
    private val doc = listOf<String?>(p0, "", p1, null, p2, p3, "   ", p4)

    @Test
    fun matris_dortRenk_herSecimTuru() {
        val cases = mutableListOf<Triple<String, (Reader) -> DocRange?, String?>>()
        // Paragraf başı / ortası / sonu, tek harf (kelime içinde), tek kelime.
        listOf(0 to "Işık", 0 to "dış", 0 to "bekledi", 2 to "O", 2 to "kir", 2 to "1.000", 2 to "2,5", 2 to " a ",
            2 to "şey", 4 to "الكِتَابُ", 4 to "أَيْنَ", 4 to "الطَّاوِلَةِ", 5 to "Tren", 5 to "Ahmet’in", 5 to "Nutuk",
            0 to "Ali'nin", 0 to "3.5", 7 to "kapamadı").forEach { (p, w) ->
            val t = doc[p]!!
            val w0 = w.trim()
            val i = idx(t, w) + (w.length - w.trimStart().length)
            val w = w0
            cases += Triple("tekHarf[$w]", { r: Reader -> r.doubleTap(p, i + (w.length - 1) / 2) }, w)
            cases += Triple("kelime[$w]", { r: Reader -> r.doubleTap(p, i) }, w)
        }
        // Çok kelime.
        cases += Triple("cokKelime[ılık…geldi]", { r: Reader -> r.drag(0, idx(p0, "ılık"), 0, idx(p0, "geldi") + 2) }, "ılık bir “sabah” geldi")
        cases += Triple("cokKelime[hekimi…oğlu]", { r: Reader -> r.drag(0, idx(p0, "hekimi"), 0, idx(p0, "oğlu")) }, "hekimi (Dr. Ali'nin oğlu)")
        cases += Triple("cokKelime[Ali…saat]", { r: Reader -> r.drag(0, idx(p0, "Ali"), 0, idx(p0, "saat")) }, "(Dr. Ali'nin oğlu) 3.5 saat")
        cases += Triple("cokKelime[geri sürükle]", { r: Reader -> r.drag(0, idx(p0, "saat"), 0, idx(p0, "Dr")) }, "(Dr. Ali'nin oğlu) 3.5 saat")
        cases += Triple("cokKelime[ton…a]", { r: Reader -> r.drag(2, idx(p1, "ton"), 2, idx(p1, "harfi") - 2) }, "ton yük kaldı: a")
        cases += Triple("cokKelime[kazası dediğimiz]", { r: Reader -> r.drag(5, idx(p3, "kazası"), 5, idx(p3, "dediğimiz")) }, "‘Tren kazası’ dediğimiz")
        cases += Triple("cokKelime[Nutuk okuduğu]", { r: Reader -> r.drag(5, idx(p3, "Nutuk"), 5, idx(p3, "okuduğu")) }, "“Nutuk”unu okuduğu")
        cases += Triple("cokKelime[arapça]", { r: Reader -> r.drag(4, idx(p2, "هُوَ"), 4, idx(p2, "عَلَى")) }, "هُوَ عَلَى")
        cases += Triple("cokKelime[bir adam bir]", { r: Reader -> r.drag(7, idx(p4, "bir", 5), 7, idx(p4, "bir", 12)) }, "bir adam bir")
        // Paragrafın tamamı.
        cases += Triple("paragraf[p0]", { r: Reader -> r.drag(0, 0, 0, p0.length - 2) }, p0)
        cases += Triple("paragraf[p3]", { r: Reader -> r.drag(5, 1, 5, p3.length - 2) }, p3)
        cases += Triple("paragraf[p2]", { r: Reader -> r.drag(4, 0, 4, p2.length - 2) }, p2)
        // Üçlü dokunuş.
        cases += Triple("cumle[p2 ilk]", { r: Reader -> r.tripleTap(4, idx(p2, "الكِتَابُ")) }, "أَيْنَ الكِتَابُ؟")
        cases += Triple("cumle[p0]", { r: Reader -> r.tripleTap(0, idx(p0, "hekimi")) }, p0)
        // İki paragraf (aradaki boş paragraf ve resim atlanıyor).
        cases += Triple("ikiParagraf[p0→p1]", { r: Reader -> r.drag(0, idx(p0, "3.5"), 2, idx(p1, "evindeki")) }, "3.5 saat bekledi.\n\nO gün kır evindeki")
        cases += Triple("ikiParagraf[p1→p2 resim]", { r: Reader -> r.drag(2, idx(p1, "şey"), 4, idx(p2, "الكِتَابُ")) }, null)
        cases += Triple("ikiParagraf[p3→p4 boşluk]", { r: Reader -> r.drag(5, idx(p3, "gün"), 7, idx(p4, "gün")) }, "gün oldu.\n\nbir gün")
        cases += Triple("ikiParagraf[geri]", { r: Reader -> r.drag(7, idx(p4, "gün"), 5, idx(p3, "gün")) }, "gün oldu.\n\nbir gün")

        cases.forEach { (name, sel, expect) ->
            HighlightColor.entries.forEach { c -> cycle(name, doc, sel, c, expect) }
        }
        assertTrue(failures.distinct().joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun tekrarlananMetin_yerBasinaRenk_dortRenkCiftleri() {
        HighlightColor.entries.forEach { a ->
            HighlightColor.entries.forEach { b ->
                val r = Reader(doc)
                val firsts = (0 until 4).map { k ->
                    var from = 0
                    repeat(k) { from = p4.indexOf("bir", from) + 1 }
                    p4.indexOf("bir", from)
                }
                val s1 = r.doubleTap(7, firsts[0])!!
                val s2 = r.doubleTap(7, firsts[2])!!
                r.mark("bir", r.place(s1), a)
                r.mark("bir", r.place(s2), b)
                check(r.paintedColors(s1) == setOf(a)) { "$a/$b: ilk yer ${r.paintedColors(s1)}" }
                check(r.paintedColors(s2) == setOf(b)) { "$a/$b: ikinci yer ${r.paintedColors(s2)}" }
                val s3 = r.doubleTap(7, firsts[1])!!
                check(r.paintedColors(s3) == setOf<HighlightColor?>(null)) { "$a/$b: işaretsiz yer boyalı" }
                check(r.current("bir", r.place(s1)) == a) { "$a/$b: kutu1 ${r.current("bir", r.place(s1))}" }
                check(r.current("bir", r.place(s2)) == b) { "$a/$b: kutu2" }
                check(r.current("bir", r.place(s3)) == null) { "$a/$b: kutu3" }
                // Dokunarak ilkini kaldır: ikinci yer rengini korusun.
                val t1 = r.tap(7, s1.start.offset)!!
                check(t1.second == a) { "$a/$b: dokunma rengi ${t1.second}" }
                r.remove(t1.first, t1.third)
                check(r.paintedColors(s1) == setOf<HighlightColor?>(null)) { "$a/$b: kaldırılan kaldı" }
                check(r.paintedColors(s2) == setOf(b)) { "$a/$b: kalan yer ${r.paintedColors(s2)}" }
                check(r.colors.values.single() == b) { "$a/$b: kart rengi ${r.colors}" }
                // İşaretsiz geçişte kaldır: hiçbir şey gitmesin.
                r.remove("bir", r.place(s3))
                check(r.paintedColors(s2) == setOf(b)) { "$a/$b: işaretsizden kaldır sildi" }
            }
        }
        assertTrue(failures.distinct().joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun iVeI_ayriKelimeler_depoVeBoya() {
        val t = "Dış kapı ve diş. Kır evi ve kir. Işık ışık isik."
        val r = Reader(listOf(t))
        val dis = r.doubleTap(0, idx(t, "Dış"))!!
        r.mark(docText(r.texts, dis), r.place(dis), HighlightColor.RED)
        val dis2 = r.doubleTap(0, idx(t, "diş"))!!
        check(r.current("diş", r.place(dis2)) == null) { "diş kutuda dış'ın rengiyle" }
        r.mark("diş", r.place(dis2), HighlightColor.GREEN)
        check(r.entries.size == 2) { "dış ve diş tek kayıtta: ${r.entries.map { it.title }}" }
        check(r.paintedColors(dis) == setOf(HighlightColor.RED)) { "Dış rengi ${r.paintedColors(dis)}" }
        check(r.paintedColors(dis2) == setOf(HighlightColor.GREEN)) { "diş rengi" }
        // Yersiz (listeden) eski kayıt: "kir" "Kır"ı boyamasın.
        r.entries += Entry("kir", HighlightRef.encode(HighlightRef.KIND_BOOK, 1, HighlightColor.BLUE))
        val kir = DocRange(DocPos(0, idx(t, "Kır")), DocPos(0, idx(t, "Kır") + 3))
        check(r.paintedColors(kir) == setOf<HighlightColor?>(null)) { "kir Kır'ı boyadı" }
        r.entries += Entry("ışık", HighlightRef.encode(HighlightRef.KIND_BOOK, 1, HighlightColor.YELLOW))
        val isik = DocRange(DocPos(0, idx(t, "isik")), DocPos(0, idx(t, "isik") + 4))
        check(r.paintedColors(isik) == setOf<HighlightColor?>(null)) { "ışık isik'i boyadı" }
        val Isik = DocRange(DocPos(0, idx(t, "Işık")), DocPos(0, idx(t, "Işık") + 4))
        check(r.paintedColors(Isik) == setOf(HighlightColor.YELLOW)) { "ışık Işık'ı boyamadı" }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun bosluk_NBSP_satirSonu_paragrafKenari() {
        val a = "Fiyat 3 kg için 2,5 TL idi.   "
        val b = "  Satır bir\nsatır iki burada."
        val r = Reader(listOf(a, b))
        val s = r.drag(0, idx(a, "kg"), 1, idx(b, "iki"))!!
        val text = docText(r.texts, s)
        r.mark(text, r.place(s), HighlightColor.BLUE)
        check(r.paintedText() == text.replace("\n\n", "|")) { "boyanan «${r.paintedText()}» kutu «$text»" }
        // Depo eşleştirmesi: başlık NBSP yerine boşlukla gelse de aynı kayıt.
        r.mark(text.replace(' ', ' ').replace("\nsatır", " satır"), r.place(s), HighlightColor.RED)
        check(r.entries.size == 1) { "NBSP/satır sonu farkı ikinci kayıt açtı" }
        check(r.paintedColors(s) == setOf(HighlightColor.RED)) { "renk değişmedi ${r.paintedColors(s)}" }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun tirnakParantez_ikisiYaDaHicbiri_taramasi() {
        val texts = listOf(
            "Bunlara “sosyal priming” (fark edilmeden zihne yerleştirilen bir kavramın davranışı değiştirmesi) dendi.",
            "O “Gel,” dedi, ve (sonra [kısaca] gitti) «ama» döndü.",
            "Ahmet \"geldi\" ve 'çok' yoruldu, öğrencilerin' kitabı.",
        )
        texts.forEach { t ->
            val r = Reader(listOf(t))
            val starts = t.indices.filter { inWordAt(t, it) && (it == 0 || !inWordAt(t, it - 1)) }
            for (i in starts) for (j in starts) {
                val sel = r.drag(0, i, 0, j) ?: continue
                val text = docText(r.texts, sel)
                check(balanced(text)) { "dengesiz: «$text» ($i,$j) metin «$t»" }
                check(noCut(r.texts, sel)) { "kesik: «$text»" }
            }
        }
        assertTrue(failures.distinct().take(30).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun ucluDokunus_cumleKayitDongusu() {
        val t = "Prof. Dr. Kahneman geldi. “Gel.” Sonra gitti! Değer 3.5 oldu? Plan B. Bitti… Son"
        val r = Reader(listOf(t))
        listOf("Kahneman" to "Prof. Dr. Kahneman geldi.", "Sonra" to "Sonra gitti!", "Değer" to "Değer 3.5 oldu?",
            "Plan" to "Plan B.", "Bitti" to "Bitti", "Son" to "Son").forEach { (w, exp) ->
            val i = t.indexOf(w, if (w == "Son") t.indexOf("…") else 0)
            val s = r.tripleTap(0, i)
            val text = s?.let { docText(r.texts, it) }
            check(text == exp) { "üçlü[$w]: «$text» beklenen «$exp»" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun eskiKayit_yersiz_ikinciGecisBaskaRenk() {
        // Eski kayıt (yeri yok) her yerde boyanıyor; başka renge çevirmek
        // her yeri çeviriyor (bilinçli eski davranış) — yine de tutarlı mı.
        val r = Reader(listOf(p4))
        r.entries += Entry("bir", HighlightRef.encode(HighlightRef.KIND_BOOK, 1, HighlightColor.YELLOW))
        val s = r.doubleTap(0, idx(p4, "adam") - 4)!!
        check(r.current("bir", r.place(s)) == HighlightColor.YELLOW) { "eski kayıt kutuda renksiz" }
        r.mark("bir", r.place(s), HighlightColor.BLUE)
        check(r.paintedColors(s) == setOf(HighlightColor.BLUE)) { "eski kayıt renk" }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun pdfMetin_sayfaIsaretiVeYerler_dortRenk() {
        HighlightColor.entries.forEach { spotColor ->
            HighlightColor.entries.forEach { textColor ->
                var source = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, spotColor), 3, 0.1f, 0.1f, 0.2f, 0.2f)
                val page5 = listOf<String?>("bir kelime ve bir kelime daha.")
                val place5 = encodePlace(5, DocRange(DocPos(0, 4), DocPos(0, 10)))
                source = HighlightRef.sourceAfterMarking(source, place5, textColor)
                fun marks() = listOf(PdfTextMark(highlightKey("kelime"), HighlightRef.color(source)!!, HighlightRef.places(source), HighlightRef.spot(source)?.page))
                // Sayfa 5: yalnız ilk "kelime", textColor.
                val pm5 = pdfTextMarksFor(marks(), 5)
                val sp5 = markRanges(page5, pm5.colors, pm5.places, pm5.placeColors)[0]
                check(sp5.size == 1 && sp5[0].value == textColor) { "$spotColor/$textColor: s5 ${sp5.map { it.range to it.value }}" }
                check(pdfTextCurrent(marks(), "kelime", place5) == textColor) { "$spotColor/$textColor: s5 kutu" }
                // Sayfa 3: sayfa işareti metne göre, spotColor.
                val pm3 = pdfTextMarksFor(marks(), 3)
                val sp3 = markRanges(page5, pm3.colors, pm3.places, pm3.placeColors)[0]
                check(sp3.isNotEmpty() && sp3.all { it.value == spotColor }) { "$spotColor/$textColor: s3 ${sp3.map { it.value }}" }
                val p3 = encodePlace(3, sp3[0].whole)
                check(pdfTextCurrent(marks(), "kelime", p3) == spotColor) { "$spotColor/$textColor: s3 kutu" }
                // Sayfa 3'te kaldır: yalnız sayfa işareti gitsin, sayfa 5 kalsın.
                val after = HighlightRef.sourceAfterRemoving(source, p3)
                check(after != null && HighlightRef.spot(after) == null && HighlightRef.places(after).size == 1) { "$spotColor/$textColor: kaldır $after" }
                if (after != null) {
                    check(HighlightRef.colorAt(after, place5) == textColor) { "$spotColor/$textColor: kalan renk ${HighlightRef.colorAt(after, place5)} ($after)" }
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun kapanisTirnagindanSonrakiCumle_sonNoktalamaDusuyor() {
        listOf(
            "Ali “geldi.” Veli gitti! Son" to ("Veli" to "Veli gitti!"),
            "Bunu (bkz. Ek 2.) Sonra okudum. Bitti" to ("Sonra" to "Sonra okudum."),
            "Ali geldi. Veli gitti! Son" to ("Veli" to "Veli gitti!"),
        ).forEach { (t, q) ->
            val r = Reader(listOf(t))
            val s = r.tripleTap(0, idx(t, q.first))
            val d = r.drag(0, idx(t, q.first), 0, idx(t, q.second.split(' ').last().trimEnd('!', '.')))
            check(s?.let { docText(r.texts, it) } == q.second) { "üçlü «${s?.let { docText(r.texts, it) }}» beklenen «${q.second}» ($t)" }
            check(d?.let { docText(r.texts, it) } == q.second) { "sürükle «${d?.let { docText(r.texts, it) }}» beklenen «${q.second}» ($t)" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun buyukHarfI_disVeDisAyrimi() {
        val t = "Kapı dış tarafta. DIŞ KAPI başlığı. diş ağrısı."
        val r = Reader(listOf(t))
        val dis = r.doubleTap(0, idx(t, "diş"))!!
        r.mark("diş", r.place(dis), HighlightColor.GREEN)
        val caps = r.doubleTap(0, idx(t, "DIŞ"))!!
        check(r.current("DIŞ", r.place(caps)) == null) { "DIŞ kutuda diş'in rengiyle: ${r.current("DIŞ", r.place(caps))}" }
        r.mark("DIŞ", r.place(caps), HighlightColor.YELLOW)
        check(r.entries.size == 2) { "DIŞ (dış) diş kaydına eklendi: ${r.entries.map { it.title + " " + it.source }}" }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun yerBasinaRenk_kartRengiGorunenRenklerdenBiri() {
        val r = Reader(listOf(p4))
        val starts = Regex("bir").findAll(p4).map { it.range.first }.toList()
        r.mark("bir", r.place(r.doubleTap(0, starts[0])!!), HighlightColor.BLUE)
        r.mark("bir", r.place(r.doubleTap(0, starts[1])!!), HighlightColor.YELLOW)
        val third = r.doubleTap(0, starts[2])!!
        r.mark("bir", r.place(third), HighlightColor.GREEN)
        r.remove("bir", r.place(third))
        val visible = listOf(0, 1).map { r.paintedColors(r.doubleTap(0, starts[it])!!).single() }.toSet()
        check(r.colors.values.single() in visible) { "kart rengi ${r.colors.values.single()} görünen ${visible}" }
        // Mavi (çalışılan renk) bir yer varken kayıt sarıya geçiyor mu.
        val r2 = Reader(listOf(p4))
        r2.mark("bir", r2.place(r2.doubleTap(0, starts[0])!!), HighlightColor.BLUE)
        r2.mark("bir", r2.place(r2.doubleTap(0, starts[1])!!), HighlightColor.YELLOW)
        check(r2.colors.values.single() == HighlightColor.BLUE) { "mavi yer varken kayıt rengi ${r2.colors.values.single()} (kelime çalışmadan düşer)" }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun sayilar_ve_kesme() {
        val t = "Oran %50 idi, 50% de olabilir; 1.000'den fazla, -3 derece, 12.5'i ve 3.5."
        val r = Reader(listOf(t))
        listOf("%50" to "50", "50%" to "50", "1.000'den" to "1.000'den", "12.5'i" to "12.5'i", "3.5." to "3.5", "-3" to "3").forEach { (w, exp) ->
            val i = idx(t, w) + w.indexOfFirst { it.isDigit() }
            val s = r.doubleTap(0, i + 1)
            check(s?.let { docText(r.texts, it) } == exp) { "sayı[$w] «${s?.let { docText(r.texts, it) }}» beklenen «$exp»" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}

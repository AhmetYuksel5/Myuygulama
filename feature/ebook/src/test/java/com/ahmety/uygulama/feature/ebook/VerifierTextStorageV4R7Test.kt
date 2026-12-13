package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.ReadingSelectionState
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.inWordAt
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * Doğrulayıcı V4 (metin ve kayıt), 7. tur: gerçek seçim durumu
 * (ReadingSelectionState) + depo kuralı + boyama + dokunuş üzerinden, bir
 * "doğru" modeline karşı rastgele işaretle / dokun / renk değiştir / kaldır.
 */
class VerifierTextStorageV4R7Test {

    private class Sel(raw: List<String?>) {
        val state: ReadingSelectionState
        private val cls = ReadingSelectionState::class.java

        init {
            val kt = Class.forName("com.ahmety.uygulama.core.designsystem.ReadingTextKt")
            val extract = kt.getMethod("extractItalics", String::class.java)
            val items = raw.map { r -> r?.takeIf { it.isNotBlank() }?.let { extract.invoke(null, it) } }
            val ctor = cls.declaredConstructors.first { it.parameterCount == 1 }
            ctor.isAccessible = true
            state = ctor.newInstance(items) as ReadingSelectionState
        }

        private fun m(name: String) = cls.methods.first { it.name.startsWith(name) }
        val texts: List<String?> get() = state.texts
        fun select(a: DocPos, b: DocPos) { m("select\$").invoke(state, a, b) }
        val range: DocRange? get() = m("getRange\$").invoke(state) as DocRange?
        val words: DocRange? get() = m("getWords\$").invoke(state) as DocRange?
        fun clear() = state.clear()

        @Suppress("UNCHECKED_CAST")
        fun marks(
            colors: Map<String, HighlightColor>,
            places: Map<String, List<DocRange>>,
            placeColors: Map<String, Map<DocRange, HighlightColor>>,
        ): List<List<MarkSpan<HighlightColor>>> =
            cls.methods.first { it.name.startsWith("marks\$") && it.parameterCount == 3 }
                .invoke(state, colors, places, placeColors) as List<List<MarkSpan<HighlightColor>>>

        fun longPressDrag(a: DocPos, b: DocPos): Boolean {
            val w = wordNear(texts[a.para]!!, a.offset, preferNext = true) ?: return false
            val anchor = DocRange(DocPos(a.para, w.first), DocPos(a.para, w.last + 1))
            select(anchor.start, anchor.end)
            val t = texts[b.para]!!
            val word = wordNear(t, b.offset, preferNext = b < anchor.start) ?: return false
            select(minOf(anchor.start, DocPos(b.para, word.first)), maxOf(anchor.end, DocPos(b.para, word.last + 1)))
            return true
        }

        fun doubleTap(p: Int, offset: Int): Boolean {
            val word = wordRangeAt(texts[p]!!, offset) ?: return false
            select(DocPos(p, word.first), DocPos(p, word.last + 1))
            return true
        }

        fun tripleTap(p: Int, offset: Int): Boolean {
            if (!doubleTap(p, offset)) return false
            val waiting = words!!
            val bounds = sentenceAt(texts[p]!!, waiting.start.offset)
            if (bounds != null) select(DocPos(p, bounds.first), DocPos(p, bounds.last + 1))
            return true
        }
    }

    private class Entry(var title: String, var source: String)

    /** BookRepository.setHighlight / removeHighlight birebir. */
    private class Repo {
        val entries = mutableListOf<Entry>()
        fun mark(word: String, color: HighlightColor, place: String?) {
            val t = word.trim()
            if (t.isEmpty()) return
            val existing = entries.findHighlight(t) { it.title }
            val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 3, color)
            if (existing == null) {
                entries += Entry(t, HighlightRef.withPlaces(base, listOfNotNull(place)))
                return
            }
            existing.source = HighlightRef.sourceAfterMarking(
                existing.source.takeIf { HighlightRef.color(it) != null } ?: base, place, color,
            )
        }
        fun remove(word: String, place: String?) {
            val existing = entries.findHighlight(word.trim()) { it.title } ?: return
            when (val next = HighlightRef.sourceAfterRemoving(existing.source, place)) {
                null -> entries.remove(existing)
                existing.source -> Unit
                else -> existing.source = next
            }
        }
        val colors get() = entries.mapNotNull { e -> HighlightRef.color(e.source)?.let { highlightKey(e.title) to it } }.toMap()
        val places get() = entries.mapNotNull { e ->
            HighlightRef.places(e.source).takeIf { it.isNotEmpty() }?.let { highlightKey(e.title) to it }
        }.toMap()
    }

    private fun paint(sel: Sel, repo: Repo) =
        sel.marks(repo.colors, placesInChapter(repo.places, 0), placeColorsInChapter(repo.places, 0))

    /** Ekranda bir karakterin görünen rengi: onu kaplayan son eklenen boya. */
    private fun visibleAt(spans: List<MarkSpan<HighlightColor>>, o: Int) = spans.lastOrNull { o in it.range }?.value

    private fun cut(texts: List<String?>, r: DocRange): Boolean {
        val s = texts[r.start.para]!!
        val e = texts[r.end.para]!!
        return (inWordAt(s, r.start.offset - 1) && inWordAt(s, r.start.offset)) ||
            (inWordAt(e, r.end.offset - 1) && inWordAt(e, r.end.offset))
    }

    private fun unbalanced(t: String): Boolean =
        t.count { it == '“' } != t.count { it == '”' } || t.count { it == '(' } != t.count { it == ')' } ||
            t.count { it == '«' } != t.count { it == '»' } || t.count { it == '"' } % 2 != 0

    private val CORPUS = listOf<String?>(
        "Kedi kedi KEDİ kedi'nin kedisi; dış diş DIŞ Diş kır kir KIR.",
        null,
        "bir “kara kedi” (ve bir kara köpek) 3.5 kilo, 1.000 kişi ve 2,5 ton.",
        "",
        "Ali'nin ‘eski’ evi. Prof. Dr. Ahmet geldi! Sonra <i>kara kedi</i> gitti?",
        "Ilık ılık İlik ilik. Işık ışık işik.",
        "أَيْنَ الكِتَابُ؟ الكِتَابُ هُنَا.",
        "kara kedi kara kedi kara kedi",
        "  baştaki boşluk ve bölünmez boşluk  ",
    )

    /** Model: (yer → renk, metin). Ekranda görünen = kutu = kayıt = yeniden boya. */
    @Test
    fun rastgele_modeleKarsi_isaretleDokunDegistirKaldir() {
        val rnd = Random(4720261213)
        val failures = mutableListOf<String>()
        val textParas = CORPUS.indices.filter { !CORPUS[it].isNullOrBlank() }
        repeat(400) { round ->
            val sel = Sel(CORPUS)
            val repo = Repo()
            // Yer (DocRange) → (metin, renk)
            val model = LinkedHashMap<DocRange, Pair<String, HighlightColor>>()
            val log = mutableListOf<String>()
            fun bad(msg: String) { failures += "tur $round: $msg\n   adımlar: ${log.joinToString(" ; ")}\n   kayıtlar: ${repo.entries.map { it.title + "=" + it.source }}" }
            for (step in 0 until 30) {
                if (failures.size > 30) break
                val op = rnd.nextInt(10)
                if (op < 5) {
                    // Yeni seçim.
                    sel.clear()
                    val pa = textParas.random(rnd)
                    val ta = sel.texts[pa]!!
                    val ok = when (rnd.nextInt(4)) {
                        0, 1 -> sel.doubleTap(pa, rnd.nextInt(ta.length + 1))
                        2 -> sel.tripleTap(pa, rnd.nextInt(ta.length + 1))
                        else -> {
                            val pb = textParas.filter { it >= pa }.random(rnd)
                            sel.longPressDrag(DocPos(pa, rnd.nextInt(ta.length + 1)), DocPos(pb, rnd.nextInt(sel.texts[pb]!!.length + 1)))
                        }
                    }
                    if (!ok) continue
                    val r = sel.range ?: continue
                    val text = state(sel)
                    if (text.isBlank()) { bad("boş seçim $r"); break }
                    if (cut(sel.texts, r)) { bad("kesik «$text»"); break }
                    if (unbalanced(text)) { bad("dengesiz «$text»"); break }
                    val place = encodePlace(0, r)
                    val current = markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor)
                    val want = model[r]?.second
                    if (current != want) { bad("seçim «$text» kutu rengi $current model $want"); break }
                    val color = HighlightColor.entries.filter { it != current }.random(rnd)
                    log += "işaretle «$text» $r $color"
                    repo.mark(text, color, place)
                    model[r] = (model[r]?.first ?: text) to color
                } else {
                    // İşarete dokun.
                    val p = textParas.random(rnd)
                    val t = sel.texts[p]!!
                    val o = rnd.nextInt(t.length + 1)
                    val spans = paint(sel, repo)[p]
                    val m = markAt(spans, o) ?: continue
                    val text = docText(sel.texts, m.whole)
                    val placeRange = m.anchor ?: m.whole
                    val place = encodePlace(0, placeRange)
                    val current = markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor)
                    val truth = model[placeRange]
                    if (truth == null) { bad("dokunuş ($p,$o) modelde olmayan yer «$text» $placeRange"); break }
                    if (current != truth.second) { bad("dokunuş «$text» kutu $current model ${truth.second}"); break }
                    if (m.value != truth.second) { bad("dokunuş «$text» boya ${m.value} model ${truth.second}"); break }
                    // Dokunulan harfin görünen rengi açılan işaretinki olmalı.
                    if (o in m.range && visibleAt(spans, o) != m.value) { bad("dokunuş «$text» görünen ${visibleAt(spans, o)} açılan ${m.value}"); break }
                    if (rnd.nextInt(3) == 0) {
                        log += "kaldır «$text» $placeRange"
                        repo.remove(text, place)
                        model.remove(placeRange)
                    } else {
                        val color = HighlightColor.entries.filter { it != current }.random(rnd)
                        log += "renk «$text» $placeRange $color"
                        repo.mark(text, color, place)
                        model[placeRange] = truth.first to color
                    }
                }
                // Değişmez: boya modelle birebir.
                val all = paint(sel, repo)
                val got = all.flatten().map { Triple(it.para, it.range, it.value) }.toSet()
                val exp = model.flatMap { (r, v) ->
                    (r.start.para..r.end.para).mapNotNull { p ->
                        val t = sel.texts.getOrNull(p) ?: return@mapNotNull null
                        r.paintIn(p, t)?.let { Triple(p, it, v.second) }
                    }
                }.toSet()
                if (got != exp) {
                    bad("boya != model\n   fazla=${got - exp}\n   eksik=${exp - got}")
                    break
                }
                // Kayıt rengi görünen renklerden biri; mavi/kırmızı görünürken çalışılmayan renge geçmiyor.
                for (e in repo.entries) {
                    val key = highlightKey(e.title)
                    val vis = model.filter { highlightKey(it.value.first).let { k -> k == key || com.ahmety.uygulama.core.designsystem.sameHighlight(k, e.title) } }.map { it.value.second }.toSet()
                    val c = HighlightRef.color(e.source)
                    if (vis.isNotEmpty() && c !in vis) { bad("kayıt «${e.title}» rengi $c görünenler $vis"); break }
                    if (vis.any { it in HighlightRef.STUDIED_COLORS } && c !in HighlightRef.STUDIED_COLORS) { bad("kayıt «${e.title}» $c çalışılmıyor, görünen $vis"); break }
                }
            }
        }
        if (failures.isNotEmpty()) fail("${failures.size} hata:\n" + failures.take(8).joinToString("\n"))
    }

    private fun state(sel: Sel) = sel.state.text()

    // --- Üçlü dokunuş: sayıyla biten cümle (uygulamanın İngilizce kitapları) ---

    private fun triple(t: String, word: String): String {
        val sel = Sel(listOf(t))
        sel.tripleTap(0, t.indexOf(word) + 1)
        return sel.state.text()
    }

    @Test
    fun ucluDokunus_sayiylaBitenCumle_ingilizce() {
        val cases = listOf(
            "She was 25. Then she moved to Paris." to ("Then" to "Then she moved to Paris."),
            "I counted to 10. Nothing happened." to ("Nothing" to "Nothing happened."),
            "The war ended in World War II. Peace came." to ("Peace" to "Peace came."),
            "He lived at No. 5 for years. It was cold." to ("cold" to "It was cold."),
            "Yaşı 25. Ertesi gün gitti." to ("Ertesi" to "Ertesi gün gitti."),
        )
        val bad = cases.mapNotNull { (t, p) -> triple(t, p.first).takeIf { it != p.second }?.let { "«$t» → «$it» (beklenen «${p.second}»)" } }
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }

    @Test
    fun ucluDokunus_turkceIyiDurumlar() {
        val cases = listOf(
            "Dedem 1. Dünya Savaşı'nda savaştı. Sonra döndü." to ("savaştı" to "Dedem 1. Dünya Savaşı'nda savaştı."),
            "John F. Kennedy was shot. It was 1963." to ("shot" to "John F. Kennedy was shot."),
            "Plan B. Sonra gel." to ("gel" to "Sonra gel."),
            "Fiyat 3.5 lira. Sonra arttı." to ("lira" to "Fiyat 3.5 lira."),
            "“Gel.” Sonra gitti." to ("gitti" to "Sonra gitti."),
            "أَيْنَ الكِتَابُ؟ الكِتَابُ هُنَا." to ("هُنَا" to "الكِتَابُ هُنَا."),
            "Prof. Dr. Kahneman geldi. Sonra gitti." to ("geldi" to "Prof. Dr. Kahneman geldi."),
        )
        val bad = cases.mapNotNull { (t, p) -> triple(t, p.first).takeIf { it != p.second }?.let { "«$t» → «$it» (beklenen «${p.second}»)" } }
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }

    // --- Kelime modülü işaret kayıtlarını değiştiriyor (VocabRepository) ---

    /**
     * VocabRepository.setPassage (karttan "bu bir ifade" / "bu bir kelime")
     * kaynağı `HighlightRef.encode(kind, sourceId, color)` ile baştan yazıyor:
     * kayıtlı yerler (konum=), yer renkleri ve PDF sayfa işareti (yer=) düşüyor.
     * Kitaba dönünce işaret yeri olmayan eski kayıt gibi her geçişte boyanıyor.
     */
    @Test
    fun kelimeModulu_ifadeKelimeDegisimi_yerleriKorumali() {
        val texts = listOf<String?>("kara kedi geldi. Sonra kara kedi gitti. Yine kara kedi.")
        val sel = Sel(texts)
        val repo = Repo()
        val t0 = texts[0]!!
        val k = t0.indexOf("kara kedi", 5)
        sel.longPressDrag(DocPos(0, k + 1), DocPos(0, k + 7)) // ikinci "kara kedi"
        val r = sel.range!!
        val text = sel.state.text()
        repo.mark(text, HighlightColor.RED, encodePlace(0, r))
        val before = paint(sel, repo).flatten().size
        // setPassage(word, passage = false) birebir:
        val e = repo.entries.single()
        e.source = HighlightRef.withPen(e.source, HighlightColor.BLUE)
        val after = paint(sel, repo).flatten()
        val problems = mutableListOf<String>()
        if (before != 1) problems += "önce $before yer boyalı «$text»"
        if (after.size != 1) problems += "kart rengi değişince ${after.size} yer boyanıyor (yalnız seçilen 1 yer olmalı): ${after.map { it.whole }}"
        // PDF sayfa işareti de düşüyor.
        val pdf = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 3, HighlightColor.BLUE), 4, 0.1f, 0.1f, 0.2f, 0.2f)
        val rewritten = HighlightRef.withPen(pdf, HighlightColor.RED)
        if (HighlightRef.spot(rewritten) == null) problems += "PDF sayfa işareti setPassage sonrası kayboluyor"
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    /**
     * VocabRepository.deleteWord/setPassage/renameWord `equals(ignoreCase = true)`,
     * deleteWords ve kart listesi `lowercase()` ile eşleştiriyor: ı/i birleşiyor.
     * "dış" kartını silmek kitaptaki "diş" işaretini de siliyor.
     */
    @Test
    fun kelimeModulu_iVeI_birlesmemeli() {
        val problems = mutableListOf<String>()
        // VocabRepository kart işlemleri (deleteWord/setPassage/renameWord/addWord)
        // sameCardKey, deleteWords ve kart listesi highlightKey ile eşleştiriyor.
        val same: (String, String) -> Boolean = { a, b -> com.ahmety.uygulama.core.designsystem.sameCardKey(a, b) }
        if (same("diş", "dış")) problems += "deleteWord(\"dış\") \"diş\" kaydını da siliyor"
        if (same("kir", "Kır")) problems += "deleteWord(\"Kır\") \"kir\" kaydını da siliyor"
        if (highlightKey("DIŞ") == highlightKey("diş")) problems += "deleteWords/kart listesi: \"DIŞ\" (dış) ile \"diş\" aynı anahtar"
        if (!same("DIŞ", "dış") || !same("KIR", "kır") || !same("İstanbul", "istanbul")) problems += "aynı kelimenin büyük yazımı ayrı kart"
        // Okuyucunun kuralı ayırıyor:
        if (com.ahmety.uygulama.core.designsystem.sameHighlight("dış", "diş")) problems += "okuyucu da birleştiriyor"
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    /**
     * PDF: önce metin görünümünde sayfa 3'teki bir "kelime" SARI, sonra sayfa
     * görünümünde aynı sayfada "kelime" MAVİ işaretleniyor (setPdfHighlight
     * birebir). Metin görünümünde yalnız sarı yer boyalı; kullanıcı onu
     * kaldırıyor. Sayfa görünümündeki mavi işaret ve kelime kartı kalmalı.
     */
    @Test
    fun pdf_metinYeriKaldirinca_sayfaIsaretiSilinmemeli() {
        val page = listOf<String?>("Bu kelime ve o kelime burada.")
        val second = page[0]!!.indexOf("kelime", 5)
        val place = encodePlace(3, DocRange(DocPos(0, second), DocPos(0, second + 6)))
        var src: String? = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 3, HighlightColor.YELLOW), listOf(place))
        // setPdfHighlight: var olan kayıtta yerler kendi renkleriyle korunuyor.
        val spot = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 3, HighlightColor.BLUE), 3, 0.1f, 0.1f, 0.2f, 0.2f)
        src = HighlightRef.withPlaces(spot, HighlightRef.places(HighlightRef.recolored(src!!, HighlightColor.BLUE)))
        val marks = listOfNotNull(pdfTextMarkOf("kelime", src))
        val pm = pdfTextMarksFor(marks, 3)
        val spans = com.ahmety.uygulama.core.designsystem.markRanges(page, pm.colors, pm.places, pm.placeColors)[0]
        val problems = mutableListOf<String>()
        if (spans.map { it.value } != listOf(HighlightColor.YELLOW)) problems += "metin görünümü boya ${spans.map { it.value }}"
        src = HighlightRef.sourceAfterRemoving(src, place)
        if (src == null) problems += "sarı kaldırılınca kayıt bütünüyle silindi: sayfa görünümündeki mavi işaret ve mavi kelime kartı da gitti"
        else if (HighlightRef.spot(src) == null) problems += "sarı kaldırılınca sayfa görünümündeki mavi işaret gitti: $src"
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    @Test
    fun yoklama_zorSecimler() {
        val out = StringBuilder()
        fun drag(raw: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>, aOff: Int = 1, bOff: Int = 1) {
            val sel = Sel(raw)
            val ta = sel.texts[a.first]!!; val tb = sel.texts[b.first]!!
            sel.longPressDrag(DocPos(a.first, ta.indexOf(a.second) + aOff), DocPos(b.first, tb.indexOf(b.second) + bOff))
            out.append("[${a.second}..${b.second}] => «${sel.state.text().replace("\n", "⏎")}» bağlam «${sel.state.context().replace("\n", "⏎")}»\n")
        }
        drag(listOf("“Gel buraya,” dedi. “Hemen", "gel.” Sonra sustu."), 0 to "dedi", 1 to "gel")
        drag(listOf("He said: \"Go home now\" and left."), 0 to "home", 0 to "now")
        drag(listOf("Ahmet’in “Nutuk”unu okudu."), 0 to "Nutuk", 0 to "okudu")
        drag(listOf("(bkz. Ek 2) devam."), 0 to "bkz", 0 to "devam")
        drag(listOf("Bu (çok) güzel."), 0 to "çok", 0 to "güzel")
        drag(listOf("Bu [1] kaynak."), 0 to "Bu", 0 to "1")
        drag(listOf("fiyat %50 indirim; 3,5 TL."), 0 to "50", 0 to "TL")
        drag(listOf("قَالَ: «أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ."), 0 to "أَيْنَ", 0 to "ثُمَّ")
        drag(listOf("Saat 10:30'da geldi."), 0 to "10", 0 to "10")
        drag(listOf("e-posta ve -ler eki"), 0 to "posta", 0 to "posta")
        drag(listOf("'Merhaba' dedi."), 0 to "Merhaba", 0 to "dedi")
        drag(listOf("O 'iyi' biri."), 0 to "O", 0 to "iyi")
        drag(listOf("“Hemen", "gel.” dedi ve sustu."), 1 to "gel", 1 to "sustu")
        drag(listOf("Önce “bir", "iki” dedi."), 0 to "Önce", 1 to "iki")
        drag(listOf("Önce “bir", "iki” dedi."), 0 to "bir", 1 to "iki")
        println(out)
    }

    /** Tırnağın eşi öteki paragrafta: "ikisi ya da hiçbiri" iki paragraflı seçimde de. */
    @Test
    fun ikiParagraf_tirnakIkisiYaDaHicbiri() {
        val bad = mutableListOf<String>()
        fun drag(raw: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>) {
            val sel = Sel(raw)
            val ta = sel.texts[a.first]!!; val tb = sel.texts[b.first]!!
            sel.longPressDrag(DocPos(a.first, ta.indexOf(a.second) + 1), DocPos(b.first, tb.indexOf(b.second) + 1))
            val t = sel.state.text()
            if (unbalanced(t)) bad += "${raw} [${a.second}..${b.second}] => «${t.replace("\n", "⏎")}»"
        }
        drag(listOf("“Gel buraya,” dedi. “Hemen", "gel.” Sonra sustu."), 0 to "dedi", 1 to "gel")
        drag(listOf("Önce “bir", "iki” dedi."), 0 to "Önce", 1 to "iki")
        drag(listOf("Önce (bir", "iki) dedi."), 0 to "Önce", 1 to "iki")
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }
}

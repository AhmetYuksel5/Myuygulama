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
import com.ahmety.uygulama.core.designsystem.markFor
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * Doğrulayıcı V3-gestures, 5. tur: gerçek seçim durumu üzerinden rastgele
 * sürükleme/tutamak/üçlü dokunuş taraması ve kalan uç durumlar.
 */
class VerifierV3GesturesR5Test {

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
        fun text(): String = state.text()
        fun context(): String = state.context()
        fun moveHandle(end: Boolean, pos: DocPos): Boolean {
            val h = Class.forName("com.ahmety.uygulama.core.designsystem.SelectionHandle").enumConstants
            return m("moveHandle\$").invoke(state, h[if (end) 1 else 0], pos) as Boolean
        }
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

    /** BookRepository.setHighlight/removeHighlight ile aynı kural (findHighlight). */
    private class Repo(val bookId: Long = 7) {
        val entries = mutableListOf<Entry>()
        fun mark(word: String, color: HighlightColor, place: String?) {
            val t = word.trim()
            val existing = entries.findHighlight(t) { it.title }
            val base = HighlightRef.encode(HighlightRef.KIND_BOOK, bookId, color)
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
                else -> existing.source = next
            }
        }
        val colors get() = entries.mapNotNull { e -> HighlightRef.color(e.source)?.let { highlightKey(e.title) to it } }.toMap()
        val places get() = entries.mapNotNull { e ->
            HighlightRef.places(e.source).takeIf { it.isNotEmpty() }?.let { highlightKey(e.title) to it }
        }.toMap()
    }

    private fun paint(sel: Sel, repo: Repo, chapter: Int = 0) =
        sel.marks(repo.colors, placesInChapter(repo.places, chapter), placeColorsInChapter(repo.places, chapter))

    private fun tap(sel: Sel, repo: Repo, para: Int, offset: Int): Triple<String, HighlightColor?, String>? {
        val marks = paint(sel, repo)
        val mark = markAt(marks[para], offset) ?: return null
        val text = docText(sel.texts, mark.whole)
        val place = encodePlace(0, mark.anchor ?: mark.whole)
        return Triple(text, markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor), place)
    }

    private fun wholeWords(texts: List<String?>, r: DocRange): String? {
        val s = texts[r.start.para]!!
        val e = texts[r.end.para]!!
        if (inWordAt(s, r.start.offset - 1) && inWordAt(s, r.start.offset)) return "başta kesik"
        if (inWordAt(e, r.end.offset - 1) && inWordAt(e, r.end.offset)) return "sonda kesik"
        return null
    }

    private fun balanced(t: String): String? {
        if (t.count { it == '“' } != t.count { it == '”' }) return "“”"
        if (t.count { it == '(' } != t.count { it == ')' }) return "()"
        if (t.count { it == '«' } != t.count { it == '»' }) return "«»"
        if (t.count { it == '"' } % 2 != 0) return "\""
        return null
    }

    // Dengeli bir derlem: her paragrafın tırnak/parantezi kendi içinde eşli.
    private val CORPUS = listOf<String?>(
        "Kitap okumak güzeldir. Bu sabah o kitabı Ahmet'in evinde okudum ve “çok” sevdim. Akşam yine okuyacağım.",
        null,
        "İkinci paragraf “alıntı ile” (kısa bir parantez) devam eder; fiyat 3.5 lira, nüfus 1.000 kişi, oran 2,5 oldu.",
        "",
        "DIŞ KAPI açıktı ama diş ağrısı vardı. Kır evinde kir yoktu. Işık yandı, ışık söndü.",
        "Prof. Dr. Kahneman “Gel.” dedi. (bkz. Ek 2.) Sonra <i>eğik yazı</i> geldi! Ne? Hayır…",
        "قَالَ الرَّجُلُ: «أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ إِلَى البَيْتِ.",
        "a b c d. Kitap okumak güzeldir.",
    )

    /** Rastgele uzun bas-sürükle, tutamak ve dokunuşlar: değişmez her seferinde. */
    @Test
    fun rastgeleTarama_gorunen_kutu_kayit_yenidenBoya_ayni() {
        val rnd = Random(20261213)
        val failures = mutableListOf<String>()
        val textParas = CORPUS.indices.filter { !CORPUS[it].isNullOrBlank() }
        repeat(3000) { trial ->
            val sel = Sel(CORPUS)
            val pa = textParas.random(rnd)
            val pb = textParas.random(rnd)
            val ta = sel.texts[pa]!!
            val tb = sel.texts[pb]!!
            val kind = rnd.nextInt(5)
            val ok = when (kind) {
                0 -> sel.doubleTap(pa, rnd.nextInt(ta.length + 1))
                1 -> sel.tripleTap(pa, rnd.nextInt(ta.length + 1))
                else -> {
                    val r = sel.longPressDrag(DocPos(pa, rnd.nextInt(ta.length + 1)), DocPos(pb, rnd.nextInt(tb.length + 1)))
                    if (r && kind == 4) {
                        val pc = textParas.random(rnd)
                        sel.moveHandle(rnd.nextBoolean(), DocPos(pc, rnd.nextInt(sel.texts[pc]!!.length + 1)))
                    }
                    r
                }
            }
            if (!ok) return@repeat
            val r = sel.range ?: return@repeat
            val text = sel.text()
            val label = "#$trial k$kind [$text]"
            wholeWords(sel.texts, r)?.let { failures += "$label: $it"; return@repeat }
            balanced(text)?.let { failures += "$label: dengesiz $it"; return@repeat }
            if (text.isBlank()) { failures += "$label: boş"; return@repeat }
            val repo = Repo()
            val color = HighlightColor.entries[trial % 4]
            val place = encodePlace(0, r)
            repo.mark(text, color, place)
            val marks = paint(sel, repo)
            for (p in r.start.para..r.end.para) {
                val t = sel.texts.getOrNull(p) ?: continue
                val want = r.paintIn(p, t)
                val got = marks[p].filter { it.key == highlightKey(text) }.map { it.range }
                if (listOfNotNull(want) != got) { failures += "$label: boya p$p $want != $got"; return@repeat }
                want ?: continue
                for (o in listOf(want.first, (want.first + want.last) / 2, want.last, want.last + 1)) {
                    val hit = tap(sel, repo, p, o)
                    if (hit == null || hit.first != text || hit.second != color) {
                        failures += "$label: dokunuş p$p/$o -> $hit"; return@repeat
                    }
                }
            }
            // Kutudaki şu anki renk ve kaldır: aynı yerden.
            if (markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor) != color) {
                failures += "$label: kutu rengi"
            }
            repo.remove(text, place)
            if (repo.entries.isNotEmpty()) failures += "$label: kaldırılamadı"
        }
        if (failures.isNotEmpty()) fail("${failures.size} hata:\n" + failures.take(25).joinToString("\n"))
    }

    /** Aynı derlemde birikerek: her yer kendi rengini ve metnini açıyor. */
    @Test
    fun rastgeleBirikim_herYerKendiRengi() {
        val rnd = Random(77)
        val failures = mutableListOf<String>()
        val textParas = CORPUS.indices.filter { !CORPUS[it].isNullOrBlank() }
        repeat(200) { round ->
            val sel = Sel(CORPUS)
            val repo = Repo()
            val saved = mutableListOf<Triple<DocRange, String, HighlightColor>>()
            repeat(6) {
                val p = textParas.random(rnd)
                val t = sel.texts[p]!!
                if (!sel.doubleTap(p, rnd.nextInt(t.length + 1))) return@repeat
                val r = sel.range!!
                // Başka bir işaretle çakışan yerleri atla (iç içe ayrı denendi).
                if (saved.any { (o, _, _) -> !(r.end <= o.start || o.end <= r.start) && o != r }) return@repeat
                val color = HighlightColor.entries[rnd.nextInt(4)]
                repo.mark(sel.text(), color, encodePlace(0, r))
                saved.removeAll { it.first == r }
                saved += Triple(r, sel.text(), color)
            }
            // Rastgele birini kaldır.
            if (saved.size > 1 && rnd.nextBoolean()) {
                val gone = saved.removeAt(rnd.nextInt(saved.size))
                repo.remove(gone.second, encodePlace(0, gone.first))
            }
            for ((r, text, color) in saved) {
                val p = r.start.para
                val hit = tap(sel, repo, p, r.start.offset)
                if (hit == null || hit.first != text || hit.second != color) {
                    failures += "tur $round: '$text' $color -> $hit; kayıtlar=${repo.entries.map { it.title + "=" + it.source }}"
                }
            }
            // Fazladan boya yok.
            val painted = paint(sel, repo).flatten().map { it.whole }.toSet()
            if (painted != saved.map { it.first }.toSet()) failures += "tur $round: boyalı ${painted.size} != kayıtlı ${saved.size}"
        }
        if (failures.isNotEmpty()) fail("${failures.size} hata:\n" + failures.take(15).joinToString("\n"))
    }

    private fun triple(t: String, word: String): String {
        val s = Sel(listOf(t))
        s.tripleTap(0, t.indexOf(word) + 1)
        return s.text()
    }

    /** "1. Dünya Savaşı", "II. Abdülhamid": sıra sayısının noktası cümle bitirmiyor. */
    @Test
    fun ucluDokunus_siraSayisi() {
        val failures = mutableListOf<String>()
        fun check(t: String, word: String, want: String) {
            val got = triple(t, word)
            if (got != want) failures += "«$t» '$word': «$got» != «$want»"
        }
        check("Dedem 1. Dünya Savaşı'nda yaralandı. Sonra döndü.", "yaralandı", "Dedem 1. Dünya Savaşı'nda yaralandı.")
        check("Sultan II. Abdülhamid tahta çıktı. Yıl 1876 idi.", "tahta", "Sultan II. Abdülhamid tahta çıktı.")
        check("John F. Kennedy was shot. Everyone cried.", "shot", "John F. Kennedy was shot.")
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    /** Aynı uzunlukta, kesişen iki işaret: dokunuş üstte görüneni açmalı. */
    @Test
    fun kesisenEsitUzunlukIsaretler_dokunusUstteki() {
        val t = "aa bb cc dd."
        val sel = Sel(listOf(t))
        val repo = Repo()
        sel.longPressDrag(DocPos(0, 0), DocPos(0, 4)) // aa bb
        repo.mark(sel.text(), HighlightColor.BLUE, encodePlace(0, sel.range!!))
        sel.longPressDrag(DocPos(0, 3), DocPos(0, 7)) // bb cc
        repo.mark(sel.text(), HighlightColor.RED, encodePlace(0, sel.range!!))
        val spans = paint(sel, repo)[0]
        // AnnotatedString'e sırayla ekleniyor: sonraki üstte.
        val bb = t.indexOf("bb")
        val visibleTop = spans.last { bb in it.range }
        val opened = markAt(spans, bb)!!
        assertEquals("görünen (üstteki) işaret açılmalı", visibleTop.key, opened.key)
    }

    /** Resim (null) araya giren iki paragraflık işaret: kayıt, boya, dokunuş. */
    @Test
    fun resimArada_ikiParagraf() {
        val texts = listOf<String?>("Birinci cümle burada.", null, "İkinci paragraf başlıyor.")
        val sel = Sel(texts)
        sel.longPressDrag(DocPos(0, texts[0]!!.indexOf("burada")), DocPos(2, 2))
        val text = sel.text()
        assertEquals("burada.\n\nİkinci", text)
        val repo = Repo()
        repo.mark(text, HighlightColor.GREEN, encodePlace(0, sel.range!!))
        val m = paint(sel, repo)
        assertEquals(1, m[0].size)
        assertEquals(1, m[2].size)
        assertEquals(text, tap(sel, repo, 2, 1)!!.first)
        assertEquals(HighlightColor.GREEN, tap(sel, repo, 0, texts[0]!!.indexOf("burada"))!!.second)
    }

    /** Başta I olan iki kayıt: kutunun rengi ile deponun değiştirdiği kayıt aynı mı. */
    @Test
    fun basHarfI_ikiKayit_kutuVeDepoAyni() {
        val repo = Repo()
        // "isi" (isin hâli) önce, "ısı" (sıcaklık) sonra kaydedilmiş; cümle başında "Isı".
        repo.entries += Entry("isi", HighlightRef.encode(HighlightRef.KIND_BOOK, 7, HighlightColor.RED))
        repo.entries += Entry("ısı", HighlightRef.encode(HighlightRef.KIND_BOOK, 7, HighlightColor.BLUE))
        val target = repo.entries.findHighlight("Isı") { it.title }!!
        assertEquals("ısı", target.title)
        val shown = repo.colors.markFor("Isı")
        assertEquals("kutu rengi depodaki kaydın rengi olmalı", HighlightRef.color(target.source), shown)
    }

    /** Arapça: harekeli kelime, د. kısaltması, üçlü dokunuş. */
    @Test
    fun arapca_kelimeVeCumle() {
        val t = "قَالَ الرَّجُلُ: «أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ إِلَى البَيْتِ."
        val s = Sel(listOf(t))
        s.doubleTap(0, t.indexOf("الرَّجُلُ") + 4)
        assertEquals("الرَّجُلُ", s.text())
        assertEquals("ثُمَّ ذَهَبَ إِلَى البَيْتِ.", triple(t, "ذَهَبَ"))
        s.longPressDrag(DocPos(0, t.indexOf("أَيْنَ")), DocPos(0, t.indexOf("الكِتَابُ") + 2))
        assertEquals("«أَيْنَ الكِتَابُ؟»", s.text())
    }

    /** Tutamak sonraki paragrafa, sonra başa: kelime kesilmez, eşler dengeli. */
    @Test
    fun tutamak_ucParagraf_ileriGeri() {
        val sel = Sel(CORPUS)
        sel.longPressDrag(DocPos(0, CORPUS[0]!!.indexOf("yine")), DocPos(0, CORPUS[0]!!.indexOf("okuyacağım")))
        assertTrue(sel.moveHandle(true, DocPos(4, CORPUS[4]!!.indexOf("açıktı") + 2)))
        val t1 = sel.text()
        assertTrue(t1, t1.startsWith("yine okuyacağım.") && t1.endsWith("DIŞ KAPI açıktı"))
        assertNotNull(sel.range)
        // Baş tutamağı bitişin ötesine: tek kelime kalır.
        sel.moveHandle(false, DocPos(5, 3))
        assertEquals("açıktı", sel.text())
    }

    private val NASTY = listOf<String?>(
        "Ona ‘tren kazası’ dedim; \"Neden?\" diye sordu. O da (yani (iç içe) parantez) güldü.",
        "students' books ve Ali'nin ‘kitabı’ masada; 12,5 kg ve %3.5 oranı.",
        "BAŞLIK: KIRMIZI KİTAP",
        "“Nereye gidiyorsun?” diye sordu. “Eve.” Sonra sustu… belki de yorgundu.",
        "Sayfa s. 45'te Dr. Ayşe ile Av. Mehmet konuştu. Bitti!",
        "وَقَالَ: \"هَذَا كِتَابٌ\"، ثُمَّ سَكَتَ؟ نَعَمْ.",
    )

    @Test
    fun rastgeleTarama_zorDerlem_birikim() {
        val rnd = Random(4242)
        val failures = mutableListOf<String>()
        val paras = NASTY.indices.toList()
        repeat(400) { round ->
            val sel = Sel(NASTY)
            val repo = Repo()
            val saved = mutableListOf<Triple<DocRange, String, HighlightColor>>()
            repeat(5) {
                val pa = paras.random(rnd)
                val pb = if (rnd.nextInt(3) == 0) paras.random(rnd) else pa
                val ta = sel.texts[pa]!!
                val tb = sel.texts[pb]!!
                when (rnd.nextInt(3)) {
                    0 -> sel.doubleTap(pa, rnd.nextInt(ta.length + 1))
                    1 -> sel.tripleTap(pa, rnd.nextInt(ta.length + 1))
                    else -> sel.longPressDrag(DocPos(pa, rnd.nextInt(ta.length + 1)), DocPos(pb, rnd.nextInt(tb.length + 1)))
                }
                val r = sel.range ?: return@repeat
                val text = sel.text()
                wholeWords(sel.texts, r)?.let { failures += "[$text] $it" }
                balanced(text)?.let { failures += "[$text] dengesiz $it" }
                if (saved.any { (o, _, _) -> !(r.end <= o.start || o.end <= r.start) }) return@repeat
                val color = HighlightColor.entries[rnd.nextInt(4)]
                repo.mark(text, color, encodePlace(0, r))
                saved += Triple(r, text, color)
            }
            for ((r, text, color) in saved) {
                for (p in r.start.para..r.end.para) {
                    val t = sel.texts[p]!!
                    val part = r.paintIn(p, t) ?: continue
                    for (o in listOf(part.first, part.last)) {
                        val hit = tap(sel, repo, p, o)
                        if (hit == null || hit.first != text || hit.second != color) {
                            failures += "tur $round: '$text' $color p$p/$o -> $hit"
                        }
                    }
                }
            }
            val painted = paint(sel, repo).flatten().map { it.whole }.toSet()
            if (painted != saved.map { it.first }.toSet()) failures += "tur $round: boyalı $painted != ${saved.map { it.first }}"
        }
        if (failures.isNotEmpty()) fail("${failures.size} hata:\n" + failures.distinct().take(25).joinToString("\n"))
    }

    /** PDF metin görünümü: sayfa işareti + metin yerleri, rastgele işlem dizisi. */
    @Test
    fun pdf_rastgeleIslemler_boyaKutuKaldirTutarli() {
        val page = listOf<String?>("Kitap okumak güzel. Kitap yine kitap.", "Bir kitap daha.")
        val occ = buildList {
            page.forEachIndexed { p, t ->
                Regex("(?i)kitap").findAll(t!!).forEach { add(DocRange(DocPos(p, it.range.first), DocPos(p, it.range.last + 1))) }
            }
        }
        val rnd = Random(99)
        val failures = mutableListOf<String>()
        val lines = listOf(com.ahmety.uygulama.core.model.PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
        repeat(300) { run ->
            var source: String? = null
            val title = "Kitap"
            val log = mutableListOf<String>()
            repeat(8) { step ->
                val color = HighlightColor.entries[rnd.nextInt(4)]
                when (rnd.nextInt(4)) {
                    0, 1 -> {
                        val pg = rnd.nextInt(3)
                        val place = encodePlace(pg, occ.random(rnd))
                        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, color)
                        source = if (source == null) HighlightRef.withPlaces(base, listOf(place))
                        else HighlightRef.sourceAfterMarking(source!!, place, color)
                        log += "metin $place $color"
                    }
                    2 -> {
                        val pg = rnd.nextInt(3)
                        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, color)
                        val spot = HighlightRef.encodeSpot(base, pg, lines)
                        val kept = source?.let { HighlightRef.places(HighlightRef.recolored(it, color)) }.orEmpty()
                        source = HighlightRef.withPlaces(spot, kept)
                        log += "sayfa $pg $color"
                    }
                    else -> {
                        // Boyalı bir yere dokunup kaldır.
                        val src = source ?: return@repeat
                        val pg = rnd.nextInt(3)
                        val marks = textMarks(title, src)
                        val pm = pdfTextMarksFor(marks, pg)
                        val spans = com.ahmety.uygulama.core.designsystem.markRanges(page, pm.colors, pm.places, pm.placeColors).flatten()
                        if (spans.isEmpty()) return@repeat
                        val span = spans.random(rnd)
                        val place = encodePlace(pg, span.anchor ?: span.whole)
                        val next = HighlightRef.sourceAfterRemoving(src, place)
                        if (next == src) failures += "run $run: boyalı yer kaldırılamadı $place; ${log.joinToString(" / ")} :: $src"
                        source = next
                        log += "kaldır $place"
                        if (next != null) {
                            val after = com.ahmety.uygulama.core.designsystem.markRanges(page, pdfTextMarksFor(textMarks(title, next), pg).let { it.colors }, pdfTextMarksFor(textMarks(title, next), pg).places, pdfTextMarksFor(textMarks(title, next), pg).placeColors).flatten()
                            if (after.any { it.whole == span.whole }) failures += "run $run: kaldırılan yer hâlâ boyalı $place; ${log.joinToString(" / ")} :: $next"
                        }
                    }
                }
                val src = source ?: return@repeat
                val marks = textMarks(title, src)
                for (pg in 0 until 3) {
                    val pm = pdfTextMarksFor(marks, pg)
                    val spans = com.ahmety.uygulama.core.designsystem.markRanges(page, pm.colors, pm.places, pm.placeColors).flatten()
                    for (o in occ) {
                        val painted = spans.firstOrNull { it.whole == o }
                        val text = docText(page, o)
                        val place = encodePlace(pg, painted?.anchor ?: o)
                        val current = pdfTextCurrent(marks, text, place)
                        if (painted?.value != current) {
                            failures += "run $run adım $step: sayfa $pg $o boya=${painted?.value} kutu=$current; ${log.joinToString(" / ")} :: $src"
                        }
                    }
                }
            }
        }
        val kutu = failures.filter { "kutu=" in it }
        if (failures.isNotEmpty()) fail("${failures.size} hata (${kutu.size} boya/kutu):\n" + (kutu.take(6) + failures.distinct().take(4)).joinToString("\n"))
    }

    private fun textMarks(title: String, source: String) = listOfNotNull(
        HighlightRef.color(source)?.let { c ->
            PdfTextMark(highlightKey(title), c, HighlightRef.places(source), HighlightRef.spot(source)?.page)
        },
    )
}

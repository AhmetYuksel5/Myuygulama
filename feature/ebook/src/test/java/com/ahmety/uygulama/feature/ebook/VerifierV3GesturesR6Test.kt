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
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/**
 * Doğrulayıcı V3-gestures, 6. tur: kullanıcının matrisi (4 renk × paragraf
 * başı/ortası/sonu × her seçim türü) gerçek seçim durumundan geçerek, ve
 * üçlü dokunuşun yeni sıra sayısı/baş harf kuralının yan etkileri.
 */
class VerifierV3GesturesR6Test {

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
        fun clear() = state.clear()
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

        /** onDragStart + onDrag (HighlightableParagraph) ile aynı. */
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

    /** BookRepository.setHighlight/removeHighlight + refreshHighlights. */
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

    private fun paint(sel: Sel, repo: Repo) =
        sel.marks(repo.colors, placesInChapter(repo.places, 0), placeColorsInChapter(repo.places, 0))

    /** onTap → markAt → openMark → kutu: (metin, şu anki renk, yer). */
    private fun tap(sel: Sel, repo: Repo, para: Int, offset: Int): Triple<String, HighlightColor?, String>? {
        val mark = markAt(paint(sel, repo)[para], offset) ?: return null
        val text = docText(sel.texts, mark.whole)
        val place = encodePlace(0, mark.anchor ?: mark.whole)
        return Triple(text, markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor), place)
    }

    private fun cut(texts: List<String?>, r: DocRange): String? {
        val s = texts[r.start.para]!!
        val e = texts[r.end.para]!!
        if (inWordAt(s, r.start.offset - 1) && inWordAt(s, r.start.offset)) return "başta kesik"
        if (inWordAt(e, r.end.offset - 1) && inWordAt(e, r.end.offset)) return "sonda kesik"
        return null
    }

    private fun unbalanced(t: String): String? {
        if (t.count { it == '“' } != t.count { it == '”' }) return "“”"
        if (t.count { it == '(' } != t.count { it == ')' }) return "()"
        if (t.count { it == '«' } != t.count { it == '»' }) return "«»"
        if (t.count { it == '"' } % 2 != 0) return "\""
        return null
    }

    private val MATRIX = listOf<String?>(
        "o kitabı “Gel,” dedi (yarın) 3.5 lira ödedi; dış kapı Ali'nin evinde, ama diş ağrısı vardı o.",
        "Kır yolunda kir vardı. İşte ışık! 1.000 kişi, 2,5 oran ve <i>eğik söz</i> burada, sonra o",
        null,
        "قَالَ الرَّجُلُ: «أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ إِلَى البَيْتِ.",
        "a",
        "(Parantezle başlayan uzun bir cümle burada) ve “tırnakla biten bir paragraf.”",
    )

    private enum class Kind { LETTER_OR_TAP, INSIDE_WORD, LONG_PRESS, MULTI_WORD, MULTI_LINE, WHOLE_PARA, TRIPLE, TWO_PARAS }

    private fun gesture(sel: Sel, kind: Kind, p: Int, at: Int): Boolean {
        val t = sel.texts[p]!!
        val next = sel.texts.indices.firstOrNull { it > p && !sel.texts[it].isNullOrBlank() }
        return when (kind) {
            Kind.LETTER_OR_TAP -> sel.doubleTap(p, at)
            Kind.INSIDE_WORD -> {
                val w = wordNear(t, at, preferNext = true) ?: return false
                sel.doubleTap(p, (w.first + w.last + 1) / 2)
            }
            Kind.LONG_PRESS -> sel.longPressDrag(DocPos(p, at), DocPos(p, at))
            Kind.MULTI_WORD -> sel.longPressDrag(DocPos(p, at), DocPos(p, (at + 12).coerceAtMost(t.length)))
            Kind.MULTI_LINE -> sel.longPressDrag(DocPos(p, at), DocPos(p, if (at > t.length / 2) 0 else t.length))
            Kind.WHOLE_PARA -> sel.longPressDrag(DocPos(p, 0), DocPos(p, t.length))
            Kind.TRIPLE -> sel.tripleTap(p, at)
            Kind.TWO_PARAS -> {
                val n = next ?: return false
                sel.longPressDrag(DocPos(p, at), DocPos(n, 3))
            }
        }
    }

    /**
     * Matris: her renk × paragraf başı/ortası/sonu × her seçim türü. Boyanan
     * = kutudaki = kaydedilen = yeniden boyanan; aynı metin başka yerde başka
     * renkle işaretlenince ilki değişmiyor; yalnız o yer kaldırılıyor.
     */
    @Test
    fun matris_renk_konum_secimTuru() {
        val failures = mutableListOf<String>()
        val paras = MATRIX.indices.filter { !MATRIX[it].isNullOrBlank() }
        for (color in HighlightColor.entries) for (p in paras) {
            val t = MATRIX[p]!!
            val positions = listOf(0, t.length / 2, t.length - 1).distinct()
            for (at in positions) for (kind in Kind.entries) {
                val sel = Sel(MATRIX)
                if (!gesture(sel, kind, p, at)) continue
                val r = sel.range ?: continue
                val text = sel.text()
                val label = "$color p$p@$at $kind «$text»"
                cut(sel.texts, r)?.let { failures += "$label: $it" }
                unbalanced(text)?.let { failures += "$label: dengesiz $it" }
                if (text.isBlank()) { failures += "$label: boş"; continue }
                val repo = Repo()
                val place = encodePlace(0, r)
                repo.mark(text, color, place)
                val marks = paint(sel, repo)
                for (q in r.start.para..r.end.para) {
                    val qt = sel.texts.getOrNull(q) ?: continue
                    val want = r.paintIn(q, qt)
                    val got = marks[q].map { it.range }
                    if (listOfNotNull(want) != got) failures += "$label: boya p$q $want != $got"
                    want ?: continue
                    for (o in listOf(want.first, (want.first + want.last) / 2, want.last)) {
                        val hit = tap(sel, repo, q, o)
                        if (hit?.first != text || hit.second != color) failures += "$label: dokunuş p$q/$o → $hit"
                    }
                }
                // Aynı metin başka bir yerde, başka renkle (paragraf 0 başındaki
                // yere benzeyen sahte ama geçerli bir yer: bölüm 1).
                val other = HighlightColor.entries[(color.ordinal + 1) % 4]
                val elsewhere = encodePlace(1, r)
                repo.mark(text, other, elsewhere)
                if (markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor) != color) {
                    failures += "$label: ikinci yer ilkini boyadı ${repo.entries.map { it.source }}"
                }
                val again = paint(sel, repo)[r.start.para].firstOrNull { it.key == highlightKey(text) }
                if (again?.value != color) failures += "$label: yeniden boya ${again?.value}"
                repo.remove(text, place)
                if (paint(sel, repo).flatten().isNotEmpty()) failures += "$label: kaldırılan yer boyalı"
                if (markForPlace(repo.colors, repo.places, text, elsewhere, HighlightRef::placeColor) != other) {
                    failures += "$label: öteki yer gitti"
                }
            }
        }
        if (failures.isNotEmpty()) fail("${failures.size} hata:\n" + failures.distinct().take(30).joinToString("\n"))
    }

    /** Tek harfli kelime başta/ortada/sonda, her biri kendi renginde. */
    @Test
    fun tekHarf_baslangicOrtaSon_ayriRenkler() {
        val t = "o gün geldi, sonra o gitti ve döndü o"
        val sel = Sel(listOf(t))
        val repo = Repo()
        val idx = listOf(0, t.indexOf(" o ") + 1, t.length - 1)
        idx.forEachIndexed { k, i ->
            sel.doubleTap(0, i)
            assertEquals("o", sel.text())
            repo.mark(sel.text(), HighlightColor.entries[k], encodePlace(0, sel.range!!))
        }
        assertEquals(1, repo.entries.size)
        idx.forEachIndexed { k, i ->
            val hit = tap(sel, repo, 0, i)!!
            assertEquals("o", hit.first)
            assertEquals("yer $i", HighlightColor.entries[k], hit.second)
        }
        // "gün" içindeki/çevresindeki hiçbir şey boyalı değil.
        assertEquals(3, paint(sel, repo)[0].size)
        repo.remove("o", encodePlace(0, DocRange(DocPos(0, idx[1]), DocPos(0, idx[1] + 1))))
        assertNull(tap(sel, repo, 0, idx[1]))
        assertEquals(HighlightColor.YELLOW, tap(sel, repo, 0, 0)!!.second)
        assertEquals(HighlightColor.GREEN, tap(sel, repo, 0, t.length - 1)!!.second)
    }

    private fun triple(t: String, word: String): String {
        val s = Sel(listOf(t))
        s.tripleTap(0, t.indexOf(word) + 1)
        return s.text()
    }

    /**
     * Yeni sıra sayısı / Roma rakamı / baş harf kuralının yan etkisi: gerçek
     * cümle sonu bir sonraki cümleyle birleşmemeli.
     */
    @Test
    fun ucluDokunus_siraSayisiYanEtkileri() {
        val failures = mutableListOf<String>()
        fun check(t: String, word: String, want: String) {
            val got = triple(t, word)
            if (got != want) failures += "«$t» '$word': «$got» != «$want»"
        }
        check("I bought a CD. Then I left.", "bought", "I bought a CD.")
        check("He moved to DC. The city was cold.", "moved", "He moved to DC.")
        check("She was 25. He was 30.", "She", "She was 25.")
        check("He got an A. Then he left.", "got", "He got an A.")
        check("Sınavdan 100 aldım, sonra 90. Ertesi gün tatil başladı.", "aldım", "Sınavdan 100 aldım, sonra 90.")
        check("Bu gece MİX. Sonra uyku.", "gece", "Bu gece MİX.")
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    /** Arapça: ؟ cümle sonu, iki paragraf Arapça, kelime kesilmez. */
    @Test
    fun arapca_ucluVeIkiParagraf() {
        val a = "هَلْ قَرَأْتَ الكِتَابَ؟ نَعَمْ قَرَأْتُهُ."
        assertEquals("هَلْ قَرَأْتَ الكِتَابَ؟", triple(a, "قَرَأْتَ"))
        assertEquals("نَعَمْ قَرَأْتُهُ.", triple(a, "نَعَمْ"))
        val texts = listOf<String?>(a, "ثُمَّ ذَهَبَ إِلَى البَيْتِ.")
        val sel = Sel(texts)
        sel.longPressDrag(DocPos(0, a.indexOf("قَرَأْتُهُ") + 3), DocPos(1, 3))
        assertEquals("قَرَأْتُهُ.\n\nثُمَّ", sel.text())
        val repo = Repo()
        repo.mark(sel.text(), HighlightColor.RED, encodePlace(0, sel.range!!))
        assertEquals(sel.text(), tap(sel, repo, 1, 1)!!.first)
        assertEquals(HighlightColor.RED, tap(sel, repo, 0, a.length - 2)!!.second)
    }

    /** ı/i: dış ≠ diş, Kır ≠ kir — ayrı kayıt, ayrı boya. */
    @Test
    fun turkceIveI_ayriKayit() {
        val t = MATRIX[0]!!
        val u = MATRIX[1]!!
        val sel = Sel(listOf(t, u))
        val repo = Repo()
        sel.doubleTap(0, t.indexOf("dış") + 1); repo.mark(sel.text(), HighlightColor.BLUE, encodePlace(0, sel.range!!))
        sel.doubleTap(0, t.indexOf("diş") + 1); repo.mark(sel.text(), HighlightColor.RED, encodePlace(0, sel.range!!))
        sel.doubleTap(1, u.indexOf("Kır") + 1); repo.mark(sel.text(), HighlightColor.GREEN, encodePlace(0, sel.range!!))
        sel.doubleTap(1, u.indexOf("kir") + 1); repo.mark(sel.text(), HighlightColor.YELLOW, encodePlace(0, sel.range!!))
        assertEquals(4, repo.entries.size)
        assertEquals(HighlightColor.BLUE, tap(sel, repo, 0, t.indexOf("dış"))!!.second)
        assertEquals(HighlightColor.RED, tap(sel, repo, 0, t.indexOf("diş"))!!.second)
        assertEquals(HighlightColor.GREEN, tap(sel, repo, 1, u.indexOf("Kır"))!!.second)
        assertEquals(HighlightColor.YELLOW, tap(sel, repo, 1, u.indexOf("kir"))!!.second)
    }

    /**
     * PDF: metin görünümünde konmuş yer sayfa görünümü işaretinden ÖNCE aynı
     * sayfada. Metin yerini kaldırmak, başka bir kelimedeki sayfa görünümü
     * işaretini de siliyor mu?
     */
    @Test
    fun pdf_metinYeriKaldirinca_sayfaIsaretiKalmali() {
        val page = listOf<String?>("Kitap başta. Ortada başka kitap var.")
        val bottom = DocRange(DocPos(0, page[0]!!.lastIndexOf("kitap")), DocPos(0, page[0]!!.lastIndexOf("kitap") + 5))
        val textPlace = encodePlace(3, bottom)
        // 1) Metin görünümünde sondaki "kitap" işaretlendi (sayfa 3).
        var src = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, HighlightColor.BLUE), listOf(textPlace))
        // 2) Sayfa görünümünde baştaki "Kitap" işaretlendi (setPdfHighlight).
        val spot = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, HighlightColor.BLUE), 3, listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f)))
        src = HighlightRef.withPlaces(spot, HighlightRef.places(HighlightRef.recolored(src, HighlightColor.BLUE)))
        // Metin görünümünde sayfa 3: kullanıcı yalnız sondakini boyalı görüyor.
        val marks = listOf(PdfTextMark(highlightKey("Kitap"), HighlightColor.BLUE, HighlightRef.places(src), 3))
        val pm = pdfTextMarksFor(marks, 3)
        val painted = markRanges(page, pm.colors, pm.places, pm.placeColors).flatten().map { it.whole }
        val first = DocRange(DocPos(0, 0), DocPos(0, 5))
        val problems = mutableListOf<String>()
        // Metin görünümü sayfa görünümü işaretinin hangi geçişte olduğunu
        // bilmiyor (metin yeri bağlı değil); o sayfada metin yeri varken
        // bütün geçişleri boyamak hiç işaretlenmemiş kelimeleri boyardı
        // (VerifierTextStorageV4R7Test.pdf_metinYeriKaldirinca_…: yalnız sarı).
        // Yalnız metin yeri boyalı; sayfa işareti sayfa görünümünde.
        if (painted != listOf(bottom)) problems += "metin görünümünde yalnız metin yeri boyalı olmalı: $painted"
        if (first in painted) problems += "bilinmeyen geçiş boyandı"
        // 3) Sondakini kaldır: sayfa görünümündeki baştaki işaret kalmalı.
        val after = HighlightRef.sourceAfterRemoving(src, textPlace)
        if (after == null || HighlightRef.spot(after) == null) problems += "metin yeri kaldırılınca sayfa görünümü işareti de silindi: $after"
        // Kaldırılan sondaki "kitap" metin görünümünde boyalı kalmıyor.
        after?.let { a ->
            val pm2 = pdfTextMarksFor(listOfNotNull(pdfTextMarkOf("Kitap", a)), 3)
            val left = markRanges(page, pm2.colors, pm2.places, pm2.placeColors).flatten()
            if (left.isNotEmpty()) problems += "kaldırınca boyalı kalan: ${left.map { it.whole }}"
        }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    /** Tutamak: RTL paragraftan LTR paragrafa ve geri; kelime kesilmez. */
    @Test
    fun tutamak_rtlLtrGecis() {
        val texts = listOf<String?>(MATRIX[3], MATRIX[0])
        val sel = Sel(texts)
        val a = texts[0]!!
        sel.longPressDrag(DocPos(0, a.indexOf("ذَهَبَ") + 2), DocPos(0, a.indexOf("البَيْتِ") + 2))
        sel.moveHandle(true, DocPos(1, texts[1]!!.indexOf("kitabı") + 3))
        val t1 = sel.text()
        assertEquals("ذَهَبَ إِلَى البَيْتِ.\n\no kitabı", t1)
        sel.moveHandle(false, DocPos(0, a.indexOf("الكِتَابُ") + 2))
        val t2 = sel.text()
        assertEquals("«أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ إِلَى البَيْتِ.\n\no kitabı", t2)
        sel.clear()
    }
}

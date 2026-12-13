package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.ReadingSelectionState
import com.ahmety.uygulama.core.designsystem.decodePlace
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.docTextWithin
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.inWordAt
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameHighlight
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Doğrulayıcı V3-gestures: dokunuş yollarını gerçek seçim durumu
 * (ReadingSelectionState, yansımayla) üzerinden sürüyor; kayıt yolu
 * deponun kuralıyla (sourceAfterMarking / sourceAfterRemoving) aynı.
 */
class VerifierV3GesturesTest {

    // --- Gerçek seçim durumuna yansımayla erişim ---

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

        /** Uzun basıp [a]'dan [b]'ye sürükleme (ReadingText onDragStart/onDrag). */
        fun longPressDrag(a: DocPos, b: DocPos) {
            val w = wordNear(texts[a.para]!!, a.offset, preferNext = true)!!
            val anchor = DocRange(DocPos(a.para, w.first), DocPos(a.para, w.last + 1))
            select(anchor.start, anchor.end)
            val t = texts[b.para]!!
            val word = wordNear(t, b.offset, preferNext = b < anchor.start)!!
            val from = DocPos(b.para, word.first)
            val to = DocPos(b.para, word.last + 1)
            select(minOf(anchor.start, from), maxOf(anchor.end, to))
        }

        /** Çift dokunuş (onDoubleTap). */
        fun doubleTap(p: Int, offset: Int): DocRange {
            val word = wordRangeAt(texts[p]!!, offset)!!
            select(DocPos(p, word.first), DocPos(p, word.last + 1))
            return words!!
        }

        /** Üçüncü dokunuş: çift dokunulan kelimenin cümlesi. */
        fun tripleTap(p: Int, offset: Int) {
            val waiting = doubleTap(p, offset)
            val bounds = sentenceAt(texts[p]!!, waiting.start.offset)
            if (bounds != null) select(DocPos(p, bounds.first), DocPos(p, bounds.last + 1))
        }
    }

    // --- Depo (BookRepository.setHighlight / removeHighlight ile aynı kural) ---

    private class Entry(var title: String, var source: String)

    private class Repo(val bookId: Long = 7) {
        val entries = mutableListOf<Entry>()
        fun mark(word: String, color: HighlightColor, place: String?) {
            val t = word.trim()
            val existing = entries.firstOrNull { sameHighlight(it.title, t) }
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
            val existing = entries.firstOrNull { sameHighlight(it.title, word.trim()) } ?: return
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

    /** Ekranın yolu: seçim → kutu → kayıt. Kutudaki metni ve yeri verir. */
    private fun confirmAndSave(sel: Sel, repo: Repo, color: HighlightColor, chapter: Int = 0): Pair<String, String> {
        val text = sel.text()
        val place = encodePlace(chapter, sel.range!!)
        repo.mark(text, color, place)
        return text to place
    }

    private fun paint(sel: Sel, repo: Repo, chapter: Int = 0) =
        sel.marks(repo.colors, placesInChapter(repo.places, chapter), placeColorsInChapter(repo.places, chapter))

    /** Dokunulan işaret kutuda ne gösteriyor: metin ve şu anki renk (openMark + markForPlace). */
    private fun tap(sel: Sel, repo: Repo, para: Int, offset: Int, chapter: Int = 0): Pair<String, HighlightColor?>? {
        val marks = paint(sel, repo, chapter)
        val mark = markAt(marks[para], offset) ?: return null
        val text = docText(sel.texts, mark.whole)
        val place = encodePlace(chapter, mark.anchor ?: mark.whole)
        return text to markForPlace(repo.colors, repo.places, text, place, HighlightRef::placeColor)
    }

    private fun assertWholeWords(texts: List<String?>, r: DocRange) {
        val s = texts[r.start.para]!!
        val e = texts[r.end.para]!!
        assertTrue("başta kesik: ${s.substring(r.start.offset)}", !(inWordAt(s, r.start.offset - 1) && inWordAt(s, r.start.offset)))
        assertTrue("sonda kesik: ${e.take(r.end.offset)}", !(inWordAt(e, r.end.offset - 1) && inWordAt(e, r.end.offset)))
    }

    private fun bothOrNeither(t: String) {
        assertEquals("“” $t", t.count { it == '“' }, t.count { it == '”' })
        assertEquals("() $t", t.count { it == '(' }, t.count { it == ')' })
        assertEquals("\" $t", 0, t.count { it == '"' } % 2)
        assertEquals("«» $t", t.count { it == '«' }, t.count { it == '»' })
    }

    /**
     * Tam değişmez: görünen seçim == kutu == kayıt == yeniden boyanan; her
     * boyalı karaktere dokunmak aynı metni ve rengi açıyor.
     */
    private fun invariant(sel: Sel, repo: Repo, color: HighlightColor, label: String) {
        val r = sel.range ?: run { fail("$label: seçim yok"); return }
        assertWholeWords(sel.texts, r)
        val (text, _) = confirmAndSave(sel, repo, color)
        bothOrNeither(text)
        val marks = paint(sel, repo)
        for (p in r.start.para..r.end.para) {
            val t = sel.texts.getOrNull(p) ?: continue
            val want = r.paintIn(p, t)
            val got = marks[p].filter { it.key == highlightKey(text) }.map { it.range }
            assertEquals("$label: paragraf $p boyası", listOfNotNull(want), got)
            want ?: continue
            for (o in want.first..want.last + 1) {
                val hit = tap(sel, repo, p, o)
                assertNotNull("$label: $p/$o dokunuşu", hit)
                assertEquals("$label: dokunuş metni", text, hit!!.first)
                assertEquals("$label: dokunuş rengi", color, hit.second)
            }
        }
        // Başka paragrafta iz yok.
        marks.forEachIndexed { p, list ->
            if (p < r.start.para || p > r.end.para) assertTrue("$label: fazladan boya $p", list.none { it.key == highlightKey(text) })
        }
    }

    private val P = listOf<String?>(
        "Kitap okumak güzeldir. Bu sabah o kitabı Ahmet'in evinde okudum ve “çok” sevdim. Akşam yine okuyacağım.",
        "",
        "İkinci paragraf “alıntı ile” (kısa bir parantez) devam eder; fiyat 3.5 lira, nüfus 1.000 kişi, oran 2,5 oldu.",
        "Dış kapı açıktı ama diş ağrısı vardı. Kır evinde kir yoktu. Işık yandı.",
        "قَالَ الرَّجُلُ: «أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ.",
    )

    private fun pos(p: Int, needle: String, delta: Int = 1) = DocPos(p, P[p]!!.indexOf(needle) + delta)

    // --- Matris: dört renk × konum × tür ---

    @Test
    fun matris_dortRenk_konumVeTur() {
        val cases = listOf<Pair<String, (Sel) -> Unit>>(
            "tek harf kelime (o)" to { s -> s.doubleTap(0, P[0]!!.indexOf(" o ") + 1) },
            "kelime içinde tek harf" to { s -> s.longPressDrag(pos(0, "kitabı", 2), pos(0, "kitabı", 3)) },
            "paragraf başı kelime" to { s -> s.doubleTap(0, 1) },
            "paragraf ortası kelime" to { s -> s.doubleTap(0, P[0]!!.indexOf("sabah") + 2) },
            "paragraf sonu kelime" to { s -> s.doubleTap(0, P[0]!!.indexOf("okuyacağım") + 3) },
            "kesmeli kelime" to { s -> s.doubleTap(0, P[0]!!.indexOf("Ahmet") + 1) },
            "çok kelime ortada" to { s -> s.longPressDrag(pos(0, "sabah"), pos(0, "evinde", 2)) },
            "çok kelime baştan" to { s -> s.longPressDrag(pos(0, "Kitap"), pos(0, "güzeldir")) },
            "çok kelime sona" to { s -> s.longPressDrag(pos(0, "yine"), pos(0, "okuyacağım", 4)) },
            "tırnak içinden" to { s -> s.longPressDrag(pos(0, "çok”"), pos(0, "sevdim")) },
            "tırnak+parantez" to { s -> s.longPressDrag(pos(2, "ile”"), pos(2, "parantez", 2)) },
            "ondalık" to { s -> s.doubleTap(2, P[2]!!.indexOf("3.5") + 2) },
            "binlik" to { s -> s.doubleTap(2, P[2]!!.indexOf("1.000") + 1) },
            "virgüllü" to { s -> s.doubleTap(2, P[2]!!.indexOf("2,5") + 2) },
            "geriye sürükleme" to { s -> s.longPressDrag(pos(2, "devam"), pos(2, "İkinci")) },
            "iki paragraf (boş arada)" to { s -> s.longPressDrag(pos(0, "Akşam"), pos(2, "paragraf")) },
            "üç paragraf" to { s -> s.longPressDrag(pos(0, "yine"), pos(3, "kapı")) },
            "bütün paragraf (üçlü dokunuş değil)" to { s -> s.longPressDrag(pos(3, "Dış"), pos(3, "yandı", 2)) },
            "Arapça kelime" to { s -> s.doubleTap(4, P[4]!!.indexOf("الكِتَابُ") + 3) },
            "Arapça öbek" to { s -> s.longPressDrag(pos(4, "أَيْنَ"), pos(4, "الكِتَابُ", 3)) },
            "üçlü dokunuş cümle" to { s -> s.tripleTap(0, P[0]!!.indexOf("sabah") + 1) },
            "üçlü dokunuş Arapça" to { s -> s.tripleTap(4, P[4]!!.indexOf("الرَّجُلُ") + 2) },
        )
        val failures = mutableListOf<String>()
        for (color in HighlightColor.entries) for ((label, act) in cases) {
            val sel = Sel(P)
            val repo = Repo()
            act(sel)
            try {
                invariant(sel, repo, color, "$label/$color")
            } catch (e: AssertionError) {
                failures += "$label/$color: ${e.message} [${sel.text()}]"
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun tekHarfKelimeIcinde_tamKelime() {
        val s = Sel(P)
        s.longPressDrag(pos(0, "kitabı", 2), pos(0, "kitabı", 2))
        assertEquals("kitabı", s.text())
    }

    @Test
    fun iI_ayri_kalir() {
        val s = Sel(P)
        val repo = Repo()
        s.doubleTap(3, P[3]!!.indexOf("Dış") + 1)
        confirmAndSave(s, repo, HighlightColor.BLUE)
        s.doubleTap(3, P[3]!!.indexOf("Kır") + 1)
        confirmAndSave(s, repo, HighlightColor.RED)
        val marks = paint(s, repo)[3]
        val painted = marks.map { P[3]!!.substring(it.range.first, it.range.last + 1) }.sorted()
        assertEquals(listOf("Dış", "Kır"), painted)
        assertNull(tap(s, repo, 3, P[3]!!.indexOf("diş") + 1))
        assertNull(tap(s, repo, 3, P[3]!!.indexOf("kir") + 1))
    }

    // --- Tekrarlanan metin: dört renk dört yerde ---

    @Test
    fun tekrarlananKelime_dortRenkDortYer_kaldirVeYenidenBoya() {
        val t = "bir elma bir armut bir muz bir kiraz bir erik"
        val texts = listOf<String?>(t)
        val s = Sel(texts)
        val repo = Repo()
        val at = Regex("\\bbir\\b").findAll(t).map { it.range.first }.toList()
        val colors = HighlightColor.entries
        colors.forEachIndexed { i, c ->
            s.doubleTap(0, at[i] + 1)
            confirmAndSave(s, repo, c)
        }
        assertEquals(1, repo.entries.size)
        colors.forEachIndexed { i, c ->
            assertEquals("yer $i", "bir" to c, tap(s, repo, 0, at[i] + 1))
            assertEquals("yer $i sağ yarı", "bir" to c, tap(s, repo, 0, at[i] + 3))
        }
        assertNull("beşinci geçiş işaretsiz", tap(s, repo, 0, at[4] + 1))
        // İkinci yeri kaldır.
        repo.remove("bir", encodePlace(0, DocRange(DocPos(0, at[1]), DocPos(0, at[1] + 3))))
        assertNull(tap(s, repo, 0, at[1] + 1))
        listOf(0, 2, 3).forEach { assertEquals("kalan $it", "bir" to colors[it], tap(s, repo, 0, at[it] + 1)) }
        // Üçüncüyü yeşilden sarıya.
        s.doubleTap(0, at[2] + 1)
        confirmAndSave(s, repo, HighlightColor.YELLOW)
        assertEquals("bir" to HighlightColor.YELLOW, tap(s, repo, 0, at[2] + 1))
        assertEquals("bir" to HighlightColor.YELLOW, tap(s, repo, 0, at[0] + 1))
        assertEquals("bir" to HighlightColor.RED, tap(s, repo, 0, at[3] + 1))
        // Boyanan renk de aynı.
        val painted = paint(s, repo)[0].associate { it.range.first to it.value }
        assertEquals(mapOf(at[0] to HighlightColor.YELLOW, at[2] to HighlightColor.YELLOW, at[3] to HighlightColor.RED), painted)
        // Hepsini kaldır: kayıt gider.
        listOf(0, 2, 3).forEach { repo.remove("bir", encodePlace(0, DocRange(DocPos(0, at[it]), DocPos(0, at[it] + 3)))) }
        assertTrue(repo.entries.isEmpty())
    }

    @Test
    fun tekrarlananOzet_ikiParagraf_farkliRenk() {
        val texts = listOf<String?>("Ali geldi. Sonra gitti.", "Ali geldi. Sonra gitti.")
        val s = Sel(texts)
        val repo = Repo()
        s.tripleTap(0, 1)
        confirmAndSave(s, repo, HighlightColor.GREEN)
        s.tripleTap(1, 1)
        confirmAndSave(s, repo, HighlightColor.RED)
        assertEquals("Ali geldi." to HighlightColor.GREEN, tap(s, repo, 0, 2))
        assertEquals("Ali geldi." to HighlightColor.RED, tap(s, repo, 1, 2))
    }

    // --- Tutamaklar ---

    @Test
    fun tutamak_paragraflarArasi_kelimeKesmez() {
        val s = Sel(P)
        s.longPressDrag(pos(0, "sabah"), pos(0, "kitabı"))
        // Son tutamak boş paragrafı atlayıp üçüncü paragrafta bir kelimenin ortasına.
        assertTrue(s.moveHandle(true, pos(2, "paragraf", 3)))
        assertEquals(DocPos(2, P[2]!!.indexOf("paragraf") + 8), s.range!!.end)
        assertWholeWords(s.texts, s.range!!)
        // Sayfanın sonuna (locate: metnin sonu).
        s.moveHandle(true, DocPos(4, P[4]!!.length))
        assertTrue(s.text().endsWith("ذَهَبَ."))
        // Baş tutamak sondan öteye: tek kelime kalır.
        s.moveHandle(false, DocPos(4, P[4]!!.length))
        // Tek kelime: çıplak kelime (kelime kartının anahtarı).
        assertEquals("ذَهَبَ", s.text())
        val repo = Repo()
        invariant(s, repo, HighlightColor.BLUE, "tutamak sonu")
    }

    @Test
    fun tutamak_basTutamakGeri_tirnakDengesi() {
        val s = Sel(P)
        s.longPressDrag(pos(2, "parantez"), pos(2, "devam"))
        bothOrNeither(s.text())
        s.moveHandle(false, pos(2, "alıntı", 2))
        bothOrNeither(s.text())
        assertTrue(s.text(), s.text().startsWith("“alıntı ile”"))
        invariant(s, Repo(), HighlightColor.GREEN, "tutamak tırnak")
    }

    // --- Eğik yazı ---

    @Test
    fun egikYazi_etiketsizKonum() {
        val raw = listOf<String?>("Bu <i>çok güzel</i> bir gün. <i>Sonra</i> gitti.")
        val s = Sel(raw)
        assertEquals("Bu çok güzel bir gün. Sonra gitti.", s.texts[0])
        val t = s.texts[0]!!
        s.longPressDrag(DocPos(0, t.indexOf("çok") + 1), DocPos(0, t.indexOf("bir") + 1))
        assertEquals("çok güzel bir", s.text())
        invariant(s, Repo(), HighlightColor.YELLOW, "eğik")
    }

    // --- Bağlam (kartın cümlesi) ---

    @Test
    fun baglam_ondalikVeKisaltmaKesmez() {
        val s = Sel(listOf("Prof. Dr. Kahneman fiyatı 3.5 lira buldu. Sonra gitti."))
        s.doubleTap(0, s.texts[0]!!.indexOf("lira") + 1)
        assertEquals("Prof. Dr. Kahneman fiyatı 3.5 lira buldu.", s.context())
    }

    // --- Üçlü dokunuş cümle sınırları ---

    private fun triple(t: String, word: String): String {
        val s = Sel(listOf(t))
        s.tripleTap(0, t.indexOf(word) + 1)
        return s.text()
    }

    @Test
    fun ucluDokunus_kisaltmalar() {
        val fails = mutableListOf<String>()
        fun check(t: String, word: String, want: String) {
            val got = triple(t, word)
            if (got != want) fails += "«$t» [$word] → «$got», beklenen «$want»"
        }
        check("Hz. Muhammed Medine'ye gitti. Sonra döndü.", "Muhammed", "Hz. Muhammed Medine'ye gitti.")
        check("Sn. Ahmet Yılmaz toplantıya geldi. Sonra gitti.", "Ahmet", "Sn. Ahmet Yılmaz toplantıya geldi.")
        check("Atatürk Cad. No. 5 adresine gitti. Sonra döndü.", "adresine", "Atatürk Cad. No. 5 adresine gitti.")
        check("St. Louis şehrine vardı. Sonra döndü.", "şehrine", "St. Louis şehrine vardı.")
        check("Gen. Kenan konuştu. Sonra sustu.", "konuştu", "Gen. Kenan konuştu.")
        check("“Nereye gidiyorsun?” diye sordu. Cevap gelmedi.", "sordu", "“Nereye gidiyorsun?” diye sordu.")
        check("“Gel!” dedi. Sonra gitti.", "dedi", "“Gel!” dedi.")
        check("Belki… belki de haklıydı. Sonra sustu.", "haklıydı", "Belki… belki de haklıydı.")
        check("“Gel.” Sonra gitti. Ali geldi.", "Sonra", "Sonra gitti.")
        check("(Bkz. ek.) Sonra gitti. Ali geldi.", "Sonra", "Sonra gitti.")
        check("Fiyat 3.5 lira oldu. Sonra arttı.", "lira", "Fiyat 3.5 lira oldu.")
        check("Prof. Dr. Kahneman geldi. Sonra gitti.", "geldi", "Prof. Dr. Kahneman geldi.")
        check("«أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ.", "ثُمَّ", "ثُمَّ ذَهَبَ.")
        if (fails.isNotEmpty()) fail(fails.joinToString("\n"))
    }

    // --- Mevcut işarete dokunuşlar ---

    @Test
    fun icIceIsaret_kisaUstte_uzunBasisKisa() {
        val t = "Bunlara “sosyal priming” dendi."
        val texts = listOf<String?>(t)
        val s = Sel(texts)
        val repo = Repo()
        s.longPressDrag(DocPos(0, t.indexOf("sosyal") + 1), DocPos(0, t.indexOf("priming") + 1))
        val (phrase, _) = confirmAndSave(s, repo, HighlightColor.RED)
        assertEquals("“sosyal priming”", phrase)
        s.doubleTap(0, t.indexOf("priming") + 1)
        confirmAndSave(s, repo, HighlightColor.BLUE)
        assertEquals("priming" to HighlightColor.BLUE, tap(s, repo, 0, t.indexOf("priming") + 2))
        assertEquals(phrase to HighlightColor.RED, tap(s, repo, 0, t.indexOf("sosyal") + 2))
        // Kapanış tırnağına dokunuş öbeği açar.
        assertEquals(phrase to HighlightColor.RED, tap(s, repo, 0, t.indexOf("”")))
    }

    @Test
    fun ikiParagrafIsaret_ikinciParagraftanDokunus() {
        val texts = listOf<String?>("Birinci paragraf burada biter.", "", "İkinci paragraf burada başlar.")
        val s = Sel(texts)
        val repo = Repo()
        s.longPressDrag(DocPos(0, texts[0]!!.indexOf("burada") + 1), DocPos(2, 2))
        val (text, _) = confirmAndSave(s, repo, HighlightColor.GREEN)
        assertEquals("burada biter.\n\nİkinci", text)
        assertEquals(text to HighlightColor.GREEN, tap(s, repo, 2, 1))
        assertEquals(text to HighlightColor.GREEN, tap(s, repo, 0, texts[0]!!.indexOf("biter")))
        // İkinci paragraftan kaldırmak bütün işareti kaldırır.
        val marks = paint(s, repo)[2]
        val m = markAt(marks, 1)!!
        repo.remove(text, encodePlace(0, m.anchor ?: m.whole))
        assertTrue(repo.entries.isEmpty())
    }

    // --- PDF metin görünümü ---

    @Test
    fun pdf_sayfaIsaretiArtiMetinYeri_herRenkte_tutarli() {
        val pageText = listOf("Bir kelime burada. Kelime yine burada.")
        val failures = mutableListOf<String>()
        for (spotColor in HighlightColor.entries) for (textColor in HighlightColor.entries) {
            val repo = Repo()
            // Sayfa görünümünde 3. sayfada (setPdfHighlight: yeni kayıt).
            repo.entries += Entry(
                "kelime",
                HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 7, spotColor), 3, 0.1f, 0.1f, 0.2f, 0.2f),
            )
            val t = pageText[0]
            val occ = DocRange(DocPos(0, t.indexOf("kelime")), DocPos(0, t.indexOf("kelime") + 6))
            // Metin görünümünde 5. sayfada.
            repo.mark("kelime", textColor, encodePlace(5, occ))
            val marks = repo.entries.map { e ->
                PdfTextMark(highlightKey(e.title), HighlightRef.color(e.source)!!, HighlightRef.places(e.source), HighlightRef.spot(e.source)?.page)
            }
            for (page in listOf(3, 5, 6)) {
                val pm = pdfTextMarksFor(marks, page)
                val s = Sel(pageText)
                val spans = s.marks(pm.colors, pm.places, pm.placeColors)[0]
                val painted = markAt(spans, occ.start.offset + 1)
                val current = pdfTextCurrent(marks, "kelime", encodePlace(page, painted?.let { it.anchor ?: it.whole } ?: occ))
                val expect = when (page) { 3 -> spotColor; 5 -> textColor; else -> null }
                if (painted?.value != expect || current != expect) {
                    failures += "spot=$spotColor text=$textColor page=$page painted=${painted?.value} current=$current"
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun pdf_sayfaSonu_secimDurur() {
        val page = listOf<String?>("İlk paragraf.", "Son paragraf burada biter.")
        val s = Sel(page)
        s.longPressDrag(DocPos(0, 1), DocPos(1, page[1]!!.length))
        assertEquals("İlk paragraf.\n\nSon paragraf burada biter.", s.text())
    }

    @Test
    fun decodePlace_renkEki() {
        val raw = "3:0.4-0.10@BLUE"
        assertEquals(3 to DocRange(DocPos(0, 4), DocPos(0, 10)), decodePlace(raw))
        val (joined, a, b) = docTextWithin(listOf("abc def"), DocRange(DocPos(0, 4), DocPos(0, 7)))
        assertEquals("def", joined.substring(a, b))
    }

    @Test
    fun kenarBosluk_NBSP_yumusakTire() {
        val texts = listOf<String?>("  Ahmet\u00A0Bey geldi.  ", "Bilgi\u00ADsayar başında oturdu.")
        val s = Sel(texts)
        s.longPressDrag(DocPos(0, 3), DocPos(0, 18))
        assertEquals("Ahmet\u00A0Bey geldi.", s.text())
        invariant(s, Repo(), HighlightColor.RED, "NBSP")
        val s2 = Sel(texts)
        s2.doubleTap(1, 2)
        assertEquals("Bilgi\u00ADsayar", s2.text())
        invariant(s2, Repo(), HighlightColor.BLUE, "yumuşak tire")
        val s3 = Sel(texts)
        s3.longPressDrag(DocPos(0, 3), DocPos(1, 3))
        invariant(s3, Repo(), HighlightColor.GREEN, "kenar boşluklu iki paragraf")
    }

    @Test
    fun buyukHarfDIS_disKaydinaKarismamali() {
        assertTrue("DIŞ ile diş aynı kayıt sayılıyor", !sameHighlight("DIŞ", "diş"))
    }

    @Test
    fun kartRengi_kaldirmadanSonraGorunenRenk() {
        val t = "bir elma bir armut bir muz"
        val s = Sel(listOf(t))
        val repo = Repo()
        val at = Regex("\\bbir\\b").findAll(t).map { it.range.first }.toList()
        listOf(HighlightColor.BLUE, HighlightColor.YELLOW, HighlightColor.GREEN).forEachIndexed { i, c ->
            s.doubleTap(0, at[i] + 1); confirmAndSave(s, repo, c)
        }
        repo.remove("bir", encodePlace(0, DocRange(DocPos(0, at[2]), DocPos(0, at[2] + 3))))
        val visible = paint(s, repo)[0].map { it.value }.toSet()
        val card = HighlightRef.color(repo.entries.single().source)
        assertTrue("kart $card görünen $visible", card in visible)
    }
}

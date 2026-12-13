package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.MarkSpan
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.docTextWithin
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
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordNear
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Doğrulayıcı V4 (metin ve kayıt), 6. tur. Okuyucunun bütün yolu:
 * çift/üçlü dokunuş, uzun basıp sürükleme → kutu metni ve bağlamı → depo
 * (findHighlight + sourceAfterMarking, kitap ve makale aynı) → yeniden
 * boyama → işarete dokunma → renk değiştirme → kaldırma.
 */
class VerifierTextStorageV4R6Test {

    private class Entry(val title: String, var source: String, var body: String = "")

    private class Reader(raw: List<String?>, val chapter: Int = 0) {
        val texts: List<String?> = raw.map { it?.takeIf { s -> s.isNotBlank() } }
        val entries = mutableListOf<Entry>()

        fun doubleTap(p: Int, offset: Int): DocRange? {
            val t = texts[p] ?: return null
            val w = wordRangeAt(t, offset) ?: return null
            return snapDocSelection(texts, DocPos(p, w.first), DocPos(p, w.last + 1))?.shown
        }

        /** HighlightableParagraph'ın üçüncü dokunuşu. */
        fun tripleTap(p: Int, offset: Int): DocRange? {
            val t = texts[p] ?: return null
            val w = wordRangeAt(t, offset) ?: return null
            val pending = snapDocSelection(texts, DocPos(p, w.first), DocPos(p, w.last + 1))!!.words
            val b = sentenceAt(t, pending.start.offset) ?: return snapDocSelection(texts, pending.start, pending.end)?.shown
            return snapDocSelection(texts, DocPos(p, b.first), DocPos(p, b.last + 1))?.shown
        }

        fun drag(p1: Int, o1: Int, p2: Int, o2: Int): DocRange? {
            val t1 = texts[p1] ?: return null
            val w = wordNear(t1, o1, preferNext = true) ?: return null
            val anchor = DocRange(DocPos(p1, w.first), DocPos(p1, w.last + 1))
            var shown = snapDocSelection(texts, anchor.start, anchor.end)?.shown
            val t2 = texts[p2] ?: return shown
            val pos = DocPos(p2, o2)
            val word = wordNear(t2, o2, preferNext = pos < anchor.start) ?: return shown
            shown = snapDocSelection(texts, minOf(anchor.start, DocPos(p2, word.first)), maxOf(anchor.end, DocPos(p2, word.last + 1)))?.shown
            return shown
        }

        fun place(r: DocRange) = encodePlace(chapter, r)

        fun context(r: DocRange): String {
            val (joined, s, e) = docTextWithin(texts, r)
            val kt = Class.forName("com.ahmety.uygulama.core.designsystem.ReadingTextKt")
            val m = kt.declaredMethods.first { it.name.startsWith("contextAround") }
            m.isAccessible = true
            return m.invoke(null, joined, s, e) as String
        }

        // BookRepository.setHighlight birebir.
        fun mark(word: String, place: String?, color: HighlightColor) {
            val trimmed = word.trim()
            if (trimmed.isEmpty()) return
            val existing = entries.findHighlight(trimmed) { it.title }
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

        fun spans(): List<List<MarkSpan<HighlightColor>>> =
            markRanges(texts, colors, placesInChapter(places, chapter), placeColorsInChapter(places, chapter))

        fun current(word: String, place: String?) = markForPlace(colors, places, word, place, HighlightRef::placeColor)

        fun tap(p: Int, offset: Int): Triple<String, HighlightColor?, String>? {
            val m = markAt(spans()[p], offset) ?: return null
            val text = docText(texts, m.whole)
            val place = place(m.anchor ?: m.whole)
            return Triple(text, current(text, place), place)
        }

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
    private fun check(ok: Boolean, msg: () -> String) { if (!ok) failures += msg() }
    private fun done() = assertTrue(failures.joinToString("\n"), failures.isEmpty())

    private fun noCut(texts: List<String?>, r: DocRange): Boolean {
        val st = texts[r.start.para]!!
        val et = texts[r.end.para]!!
        val s = r.start.offset
        val e = r.end.offset
        return (s <= 0 || s >= st.length || !(inWordAt(st, s - 1) && inWordAt(st, s))) &&
            (e <= 0 || e >= et.length || !(inWordAt(et, e - 1) && inWordAt(et, e)))
    }

    private fun balanced(text: String): Boolean {
        val pairs = listOf('(' to ')', '“' to '”', '«' to '»', '[' to ']', '‘' to '’')
        // ’ kesme olarak da kullanılıyor: yalnız ‘ varsa denetle.
        if (pairs.any { (o, c) -> (o != '‘' || text.contains('‘')) && text.count { it == o } != text.count { it == c } }) return false
        return text.count { it == '"' } % 2 == 0
    }

    private fun idx(t: String, w: String, from: Int = 0) = t.indexOf(w, from).also { require(it >= 0) { w } }

    private fun cycle(name: String, raw: List<String?>, color: HighlightColor, expect: String?, select: (Reader) -> DocRange?) {
        val r = Reader(raw)
        val shown = select(r) ?: run { failures += "$name: seçim yok"; return }
        val text = docText(r.texts, shown)
        if (expect != null) check(text == expect) { "$name: kutu «$text» beklenen «$expect»" }
        check(noCut(r.texts, shown)) { "$name: kelime kesik «$text»" }
        check(balanced(text)) { "$name: dengesiz «$text»" }
        val place = r.place(shown)
        r.mark(text, place, color)
        check(r.paintedText() == text.replace("\n\n", "|")) { "$name/$color: boyanan «${r.paintedText()}» kutu «$text»" }
        check(r.paintedColors(shown) == setOf(color)) { "$name/$color: boya ${r.paintedColors(shown)}" }
        check(r.current(text, place) == color) { "$name/$color: kutudaki renk ${r.current(text, place)}" }
        for (o in listOf(shown.start.offset, shown.end.offset - 1)) {
            val p = if (o == shown.start.offset) shown.start.para else shown.end.para
            val tapped = r.tap(p, o)
            check(tapped?.first == text) { "$name/$color: dokunuş($p,$o) «${tapped?.first}» kayıt «$text»" }
            check(tapped?.second == color) { "$name/$color: dokunuş renk ${tapped?.second}" }
        }
        val tapped = r.tap(shown.start.para, shown.start.offset) ?: return
        val other = HighlightColor.entries.first { it != color }
        r.mark(tapped.first, tapped.third, other)
        check(r.paintedColors(shown) == setOf(other)) { "$name/$color→$other: ${r.paintedColors(shown)}" }
        check(r.entries.size == 1) { "$name: ikinci kayıt ${r.entries.map { it.title }}" }
        check(HighlightRef.color(r.entries.single().source) == other) { "$name: kayıt rengi ${HighlightRef.color(r.entries.single().source)}" }
        r.remove(text, tapped.third)
        check(r.paintedText().isEmpty() && r.entries.isEmpty()) { "$name/$color: kaldırınca kalan «${r.paintedText()}» ${r.entries.size}" }
    }

    // --- Metinler ---
    private val p0 = "Işık ve ılık bir “sabah” geldi; dış kapıdaki diş hekimi (Dr. Ali'nin oğlu) 3.5 saat bekledi."
    private val p1 = "O gün kır evindeki kir, 1.000 kişi ve 2,5 ton yük kaldı: a harfi gibi tek bir şey."
    private val p2 = "أَيْنَ الكِتَابُ؟ هُوَ عَلَى الطَّاوِلَةِ."
    private val p3 = "‘Tren kazası’ dediğimiz şey, Ahmet’in “Nutuk”unu okuduğu gün oldu."
    private val p4 = "bir gün bir adam bir kapıyı açtı ve bir daha kapamadı."
    private val p5 = "DIŞ KAPI açıktı ve İzmir'e gidildi."
    private val doc = listOf<String?>(p0, "", p1, null, p2, p3, "   ", p4, p5)

    @Test
    fun matris_dortRenk() {
        val cases = mutableListOf<Triple<String, (Reader) -> DocRange?, String?>>()
        // Başta / ortada / sonda tek kelime.
        cases += Triple("baş-kelime", { r -> r.doubleTap(0, 1) }, "Işık")
        cases += Triple("orta-kelime", { r -> r.doubleTap(0, idx(p0, "dış") + 1) }, "dış")
        cases += Triple("son-kelime", { r -> r.doubleTap(0, idx(p0, "bekledi") + 2) }, "bekledi")
        cases += Triple("tek-harf-kelime", { r -> r.doubleTap(2, idx(p1, " a ") + 1) }, "a")
        cases += Triple("harf-içinde", { r -> r.doubleTap(2, idx(p1, "evindeki") + 3) }, "evindeki")
        cases += Triple("ondalık", { r -> r.doubleTap(0, idx(p0, "3.5") + 2) }, "3.5")
        cases += Triple("binlik", { r -> r.doubleTap(2, idx(p1, "1.000") + 3) }, "1.000")
        cases += Triple("virgüllü", { r -> r.doubleTap(2, idx(p1, "2,5") + 2) }, "2,5")
        cases += Triple("kesme", { r -> r.doubleTap(0, idx(p0, "Ali'nin") + 4) }, "Ali'nin")
        cases += Triple("büyük-İ", { r -> r.doubleTap(8, idx(p5, "İzmir") + 1) }, "İzmir'e")
        cases += Triple("büyük-DIŞ", { r -> r.doubleTap(8, 1) }, "DIŞ")
        cases += Triple("arapça", { r -> r.doubleTap(4, 2) }, "أَيْنَ")
        cases += Triple("tırnaklı-kelime", { r -> r.doubleTap(0, idx(p0, "sabah") + 1) }, "sabah")
        // Çok kelime.
        cases += Triple("çok-kelime-baş", { r -> r.drag(0, 0, 0, idx(p0, "bir") + 1) }, "Işık ve ılık bir")
        cases += Triple("çok-kelime-son", { r -> r.drag(0, idx(p0, "3.5"), 0, p0.length - 3) }, "3.5 saat bekledi.")
        cases += Triple("tırnak-yarı", { r -> r.drag(0, idx(p0, "bir"), 0, idx(p0, "sabah") + 2) }, "bir “sabah”")
        cases += Triple("parantez-yarı", { r -> r.drag(0, idx(p0, "hekimi"), 0, idx(p0, "Ali'nin") + 2) }, "hekimi (Dr. Ali'nin oğlu)")
        cases += Triple("tek-tırnak", { r -> r.drag(5, 2, 5, idx(p3, "dediğimiz") + 2) }, "‘Tren kazası’ dediğimiz")
        cases += Triple("nutuk", { r -> r.drag(5, idx(p3, "Ahmet"), 5, idx(p3, "unu") + 1) }, "Ahmet’in “Nutuk”unu")
        cases += Triple("arapça-çok", { r -> r.drag(4, 0, 4, idx(p2, "هُوَ") + 1) }, "أَيْنَ الكِتَابُ؟ هُوَ")
        // Paragraf bütünü ve iki paragraf (boş/resim paragraflar arada).
        cases += Triple("paragraf", { r -> r.drag(7, 0, 7, p4.length - 2) }, p4)
        cases += Triple("üçlü-cümle", { r -> r.tripleTap(2, idx(p1, "kir")) }, p1)
        cases += Triple("iki-paragraf", { r -> r.drag(0, idx(p0, "saat"), 2, idx(p1, "gün") + 1) }, "saat bekledi.\n\nO gün")
        cases += Triple("resim-arası", { r -> r.drag(2, idx(p1, "şey"), 4, 2) }, "şey.\n\nأَيْنَ")
        cases += Triple("boşluk-arası", { r -> r.drag(5, idx(p3, "oldu"), 7, 1) }, "oldu.\n\nbir")
        for (c in HighlightColor.entries) for ((n, sel, exp) in cases) cycle(n, doc, c, exp, sel)
        done()
    }

    @Test
    fun ucluDokunus_turkceSiraSayisi() {
        // "II. Mehmed", "1. Dünya Savaşı": Türkçede sıra sayısı noktası.
        val t = "Fatih Sultan II. Mehmed İstanbul'u fethetti. Sonra döndü."
        val r = Reader(listOf(t))
        val s = r.tripleTap(0, idx(t, "fethetti"))
        check(s != null && docText(r.texts, s) == "Fatih Sultan II. Mehmed İstanbul'u fethetti.") { "II.: «${s?.let { docText(r.texts, it) }}»" }
        val t2 = "Dedem 1. Dünya Savaşı'nda savaştı. Sonra döndü."
        val r2 = Reader(listOf(t2))
        val s2 = r2.tripleTap(0, idx(t2, "savaştı"))
        check(s2 != null && docText(r2.texts, s2) == "Dedem 1. Dünya Savaşı'nda savaştı.") { "1.: «${s2?.let { docText(r2.texts, it) }}»" }
        done()
    }

    @Test
    fun ucluDokunus_cesitli() {
        val list = listOf(
            "“Gel.” Sonra gitti." to ("gitti" to "Sonra gitti."),
            "Ali “geldi.” Veli gitti!" to ("Veli" to "Veli gitti!"),
            "(bkz. Ek 2.) Sonra okudum." to ("okudum" to "Sonra okudum."),
            "Prof. Dr. Kahneman fiyatı 3.5 lira buldu. Sonra." to ("lira" to "Prof. Dr. Kahneman fiyatı 3.5 lira buldu."),
            "“Nereye gidiyorsun?” diye sordu. Cevap yok." to ("diye" to "“Nereye gidiyorsun?” diye sordu."),
            "Plan B. Sonra gel." to ("Sonra" to "Sonra gel."),
            "هَلْ أَنْتَ هُنَا؟ نَعَمْ أَنَا هُنَا." to ("نَعَمْ" to "نَعَمْ أَنَا هُنَا."),
            "(Bu bir test.) Sonra başka." to ("test" to "(Bu bir test.)"),
            "Ali geldi... Sonra Veli." to ("Veli" to "Sonra Veli."),
            "Kitap s. 45 diyor. Bitti." to ("diyor" to "Kitap s. 45 diyor."),
            "Saat 10.30'da geldi. Sonra." to ("geldi" to "Saat 10.30'da geldi."),
            "O dedi ki: “Yarın gel.” Ben de gittim." to ("Yarın" to "O dedi ki: “Yarın gel.”"),
        )
        for ((t, pair) in list) {
            val (w, exp) = pair
            val r = Reader(listOf(t))
            val s = r.tripleTap(0, idx(t, w) + 1)
            val got = s?.let { docText(r.texts, it) }
            check(got == exp) { "üçlü «$t» @$w: «$got» beklenen «$exp»" }
            if (s != null) {
                r.mark(got!!, r.place(s), BLUE)
                check(r.paintedText() == got) { "üçlü boya «${r.paintedText()}» kutu «$got»" }
            }
        }
        done()
    }

    @Test
    fun yerBasinaRenk_dortRenkUcYer() {
        val t = "bir gün bir adam bir kapıyı açtı ve bir daha kapamadı."
        val r = Reader(listOf(t))
        val pos = generateSequence(t.indexOf("bir")) { t.indexOf("bir", it + 1).takeIf { i -> i >= 0 } }.toList()
        val ranges = pos.map { r.doubleTap(0, it)!! }
        val colors = listOf(YELLOW, BLUE, GREEN, RED)
        ranges.zip(colors).forEach { (s, c) -> r.mark("bir", r.place(s), c) }
        check(r.entries.size == 1) { "kayıt sayısı ${r.entries.size}" }
        ranges.zip(colors).forEach { (s, c) ->
            check(r.paintedColors(s) == setOf(c)) { "yer ${s.start.offset}: ${r.paintedColors(s)} beklenen $c" }
            val tp = r.tap(0, s.start.offset)
            check(tp?.second == c) { "dokunuş ${s.start.offset}: ${tp?.second} beklenen $c" }
        }
        // Kayıt rengi görünen bir çalışılan renk olmalı (son seçilen RED).
        check(HighlightRef.color(r.entries[0].source) == RED) { "kayıt rengi ${HighlightRef.color(r.entries[0].source)}" }
        // İkinciyi (BLUE) GREEN yap: öbürleri aynı.
        r.mark("bir", r.place(ranges[1]), GREEN)
        listOf(YELLOW, GREEN, GREEN, RED).zip(ranges).forEach { (c, s) ->
            check(r.paintedColors(s) == setOf(c)) { "renk değişimi sonrası ${s.start.offset}: ${r.paintedColors(s)} beklenen $c" }
        }
        // Sırayla kaldır: kalanlar renklerini korusun, kayıt rengi görünür bir renk olsun.
        val remaining = ranges.zip(listOf(YELLOW, GREEN, GREEN, RED)).toMutableList()
        for (k in listOf(3, 0, 2, 1)) {
            val (s, _) = ranges.zip(listOf(YELLOW, GREEN, GREEN, RED))[k]
            val tp = r.tap(0, s.start.offset)!!
            r.remove(tp.first, tp.third)
            remaining.removeAll { it.first == s }
            remaining.forEach { (rs, c) ->
                check(r.paintedColors(rs) == setOf(c)) { "kaldırma($k) sonrası ${rs.start.offset}: ${r.paintedColors(rs)} beklenen $c" }
            }
            check(r.paintedColors(s) == setOf<HighlightColor?>(null)) { "kaldırılan ($k) hâlâ boyalı" }
            val entry = r.entries.firstOrNull()
            if (remaining.isNotEmpty()) {
                val ec = HighlightRef.color(entry!!.source)
                check(ec in remaining.map { it.second }) { "kaldırma($k) sonrası kayıt rengi $ec görünür değil ${remaining.map { it.second }}" }
            } else {
                check(entry == null) { "hepsi kaldırıldı ama kayıt kaldı" }
            }
        }
        done()
    }

    @Test
    fun yerBasinaRenk_ifade_tekrar() {
        val t = "bir gün geldi ve bir gün gitti."
        val r = Reader(listOf(t))
        val a = r.drag(0, 0, 0, 5)!!
        val b = r.drag(0, idx(t, "bir", 5), 0, idx(t, "gün", 10) + 1)!!
        check(docText(r.texts, a) == "bir gün" && docText(r.texts, b) == "bir gün") { "seçim" }
        r.mark("bir gün", r.place(a), RED)
        r.mark("bir gün", r.place(b), YELLOW)
        check(r.paintedColors(a) == setOf(RED) && r.paintedColors(b) == setOf(YELLOW)) { "iki renk ${r.paintedColors(a)} ${r.paintedColors(b)}" }
        // Aynı yere aynı rengi seçmek: değişiklik yok.
        val before = r.entries[0].source
        r.mark("bir gün", r.place(b), YELLOW)
        check(r.entries[0].source == before) { "aynı renk kaynağı değiştirdi" }
        // Ortadaki "geldi"yi tek kelime işaretle; ifadeye dokunuş hâlâ ifadeyi açsın.
        val g = r.doubleTap(0, idx(t, "geldi"))!!
        r.mark("geldi", r.place(g), BLUE)
        check(r.tap(0, 1)?.first == "bir gün") { "ifade dokunuşu ${r.tap(0, 1)}" }
        check(r.tap(0, idx(t, "geldi"))?.first == "geldi") { "kelime dokunuşu" }
        done()
    }

    @Test
    fun ilikIlik_kutudakiRenkDepoylaAyni() {
        // "ilik" (kemik iliği) ve "ılık" ayrı kayıtlar; cümle başındaki "Ilık".
        val t = "Ilık bir rüzgâr esti. Kemikteki ilik sağlamdı. Su ılık değildi."
        val r = Reader(listOf(t))
        val ilik = r.doubleTap(0, idx(t, "ilik"))!!
        r.mark("ilik", r.place(ilik), GREEN)
        val ilik2 = r.doubleTap(0, idx(t, "ılık"))!!
        r.mark("ılık", r.place(ilik2), BLUE)
        check(r.entries.size == 2) { "iki kayıt olmalı ${r.entries.map { it.title }}" }
        val cap = r.doubleTap(0, 1)!!
        val text = docText(r.texts, cap)
        r.mark(text, r.place(cap), YELLOW)
        val target = r.entries.findHighlight(text) { it.title }
        check(target?.title == "ılık") { "Ilık ${target?.title} kaydına gitti" }
        check(r.paintedColors(cap) == setOf(YELLOW)) { "Ilık boya ${r.paintedColors(cap)}" }
        val tp = r.tap(0, 1)
        check(tp?.second == YELLOW) { "Ilık dokununca kutudaki renk ${tp?.second} (kaldır düğmesi ${if (tp?.second == null) "yok" else "var"})" }
        done()
    }

    @Test
    fun ilikIlik_tersSira() {
        val t = "Ilık bir rüzgâr esti. Kemikteki ilik sağlamdı. Su ılık değildi."
        val r = Reader(listOf(t))
        val ilik2 = r.doubleTap(0, idx(t, "ılık"))!!
        r.mark("ılık", r.place(ilik2), BLUE)
        val ilik = r.doubleTap(0, idx(t, "ilik"))!!
        r.mark("ilik", r.place(ilik), GREEN)
        val cap = r.doubleTap(0, 1)!!
        r.mark("Ilık", r.place(cap), YELLOW)
        val tp = r.tap(0, 1)
        check(tp?.second == YELLOW) { "ters sıra: Ilık kutudaki renk ${tp?.second}" }
        done()
    }

    @Test
    fun calisilanRenk_sariEkleyinceKayitCevrilmesin() {
        val t = "bir gün bir adam bir kapı."
        val r = Reader(listOf(t))
        val pos = generateSequence(t.indexOf("bir")) { t.indexOf("bir", it + 1).takeIf { i -> i >= 0 } }.toList()
        val s = pos.map { r.doubleTap(0, it)!! }
        r.mark("bir", r.place(s[0]), BLUE)
        r.mark("bir", r.place(s[1]), RED)
        r.mark("bir", r.place(s[0]), GREEN)
        r.mark("bir", r.place(s[0]), BLUE)
        val before = HighlightRef.color(r.entries[0].source)
        r.mark("bir", r.place(s[2]), YELLOW)
        val after = HighlightRef.color(r.entries[0].source)
        check(before == after) { "sarı yer eklenince kayıt $before → $after (mavi kelime kırmızı/ifade kartına dönüşüyor)" }
        done()
    }

    @Test
    fun baglam_kartCumlesi() {
        val t = "Önce geldi. Prof. Dr. Kahneman fiyatı 3.5 lira buldu. Sonra gitti."
        val r = Reader(listOf(t))
        val s = r.doubleTap(0, idx(t, "lira"))!!
        check(r.context(s) == "Prof. Dr. Kahneman fiyatı 3.5 lira buldu.") { "bağlam «${r.context(s)}»" }
        val t2 = "Fatih Sultan II. Mehmed İstanbul'u fethetti."
        val r2 = Reader(listOf(t2))
        val s2 = r2.doubleTap(0, idx(t2, "fethetti"))!!
        check(r2.context(s2) == t2) { "bağlam II. «${r2.context(s2)}»" }
        // İki paragraflı seçimin bağlamı: iki paragrafın ilgili cümleleri.
        val two = listOf<String?>("Başlık", "Birinci cümle. İkinci cümle burada.")
        val r3 = Reader(two)
        val s3 = r3.drag(0, 0, 1, 2)!!
        check(r3.context(s3).contains("Başlık") && r3.context(s3).contains("Birinci")) { "iki paragraf bağlam «${r3.context(s3)}»" }
        done()
    }

    @Test
    fun bosluk_nbsp_ve_satirSonu() {
        val t = "Bu kelime ve şu\nsatır."
        val r = Reader(listOf(t))
        val s = r.drag(0, 0, 0, idx(t, "kelime") + 2)!!
        val text = docText(r.texts, s)
        r.mark(text, r.place(s), RED)
        // Depo eşleşmesi: kutudaki metin normal boşlukla gelse de aynı kayıt.
        r.mark("Bu kelime", r.place(s), GREEN)
        check(r.entries.size == 1) { "NBSP: ${r.entries.size} kayıt" }
        check(r.paintedColors(s) == setOf(GREEN)) { "NBSP boya ${r.paintedColors(s)}" }
        val s2 = r.drag(0, idx(t, "şu"), 0, idx(t, "satır") + 1)!!
        val t2 = docText(r.texts, s2)
        r.mark(t2, r.place(s2), BLUE)
        check(r.paintedColors(s2) == setOf(BLUE)) { "satır sonu boya ${r.paintedColors(s2)} «$t2»" }
        r.remove("şu satır.", r.place(s2))
        check(r.paintedColors(s2) == setOf<HighlightColor?>(null)) { "satır sonu kaldırılamadı" }
        done()
    }

    @Test
    fun italik_konumlar() {
        val kt = Class.forName("com.ahmety.uygulama.core.designsystem.ReadingTextKt")
        val m = kt.declaredMethods.first { it.name.startsWith("extractItalics") }
        m.isAccessible = true
        val italic = m.invoke(null, "Bu <i>çok güzel</i> bir gün.")!!
        val text = italic.javaClass.getMethod("getText").invoke(italic) as String
        val r = Reader(listOf(text))
        val s = r.drag(0, idx(text, "çok"), 0, idx(text, "güzel") + 1)!!
        check(docText(r.texts, s) == "çok güzel") { "italik «${docText(r.texts, s)}»" }
        r.mark("çok güzel", r.place(s), YELLOW)
        check(r.paintedText() == "çok güzel") { "italik boya" }
        done()
    }

    @Test
    fun eskiKayit_yersiz() {
        val t = "bir gün bir adam."
        val r = Reader(listOf(t))
        r.entries += Entry("bir", HighlightRef.encode(HighlightRef.KIND_BOOK, 1, BLUE))
        val s = r.doubleTap(0, idx(t, "adam") - 4)!!
        check(r.paintedColors(s) == setOf(BLUE)) { "eski kayıt her yerde" }
        val tp = r.tap(0, s.start.offset)!!
        check(tp.second == BLUE) { "eski kayıt kutu renk ${tp.second}" }
        r.remove(tp.first, tp.third)
        check(r.entries.isEmpty()) { "eski kayıt kaldırılamadı" }
        done()
    }

    @Test
    fun pdfMetin_sayfaIsaretiVeMetinYeri() {
        // Sayfa 2'de sayfa görünümü işareti, sayfa 5'te metin görünümü yeri.
        var src = HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, BLUE), 2, 0.1f, 0.1f, 0.2f, 0.2f)
        val page5 = "Bir kelime burada."
        val place5 = encodePlace(5, DocRange(DocPos(0, 4), DocPos(0, 10)))
        src = HighlightRef.sourceAfterMarking(src, place5, YELLOW)
        fun marks() = listOf(PdfTextMark(highlightKey("kelime"), HighlightRef.color(src)!!, HighlightRef.places(src), HighlightRef.spot(src)?.page))
        // Sayfa 5: yalnız metin yeri, sarı.
        val m5 = pdfTextMarksFor(marks(), 5)
        val spans5 = markRanges(listOf(page5), m5.colors, m5.places, m5.placeColors)[0]
        check(spans5.size == 1 && spans5[0].value == YELLOW) { "s5 boya ${spans5.map { it.value }}" }
        check(pdfTextCurrent(marks(), "kelime", place5) == YELLOW) { "s5 kutu ${pdfTextCurrent(marks(), "kelime", place5)}" }
        // Sayfa 2: metne göre, mavi, açılabilir ve kaldırılabilir.
        val page2 = "Başka kelime yine."
        val m2 = pdfTextMarksFor(marks(), 2)
        val spans2 = markRanges(listOf(page2), m2.colors, m2.places, m2.placeColors)[0]
        val place2 = encodePlace(2, spans2.single().whole)
        check(spans2.single().value == BLUE) { "s2 boya" }
        check(pdfTextCurrent(marks(), "kelime", place2) == BLUE) { "s2 kutu ${pdfTextCurrent(marks(), "kelime", place2)}" }
        // s2'de renk değiştir: sayfa işareti GREEN, s5 sarı kalmalı.
        src = HighlightRef.sourceAfterMarking(src, place2, GREEN)
        val m2b = pdfTextMarksFor(marks(), 2)
        check(markRanges(listOf(page2), m2b.colors, m2b.places, m2b.placeColors)[0].single().value == GREEN) { "s2 yeni renk" }
        val m5b = pdfTextMarksFor(marks(), 5)
        check(markRanges(listOf(page5), m5b.colors, m5b.places, m5b.placeColors)[0].single().value == YELLOW) { "s5 renk değişti" }
        // s2'den kaldır: s5 kalıyor.
        val next = HighlightRef.sourceAfterRemoving(src, place2)
        check(next != null && HighlightRef.spot(next) == null && HighlightRef.places(next).size == 1) { "s2 kaldır: $next" }
        src = next!!
        val m5c = pdfTextMarksFor(marks(), 5)
        check(markRanges(listOf(page5), m5c.colors, m5c.places, m5c.placeColors)[0].singleOrNull()?.value == YELLOW) { "s5 kaldırmadan sonra" }
        done()
    }

    @Test
    fun iVeI_ayriKayitlar() {
        val t = "Kır evindeki kir. DIŞ kapı ve diş ağrısı; dış ses. Işık işte."
        val r = Reader(listOf(t))
        val words = listOf("Kır" to BLUE, "kir" to YELLOW, "DIŞ" to GREEN, "diş" to RED)
        val sel = words.map { (w, c) -> val s = r.doubleTap(0, idx(t, w) + 1)!!; r.mark(docText(r.texts, s), r.place(s), c); s to c }
        check(r.entries.size == 4) { "ı/i: kayıtlar ${r.entries.map { it.title }}" }
        sel.forEach { (s, c) -> check(r.paintedColors(s) == setOf(c)) { "ı/i boya ${docText(r.texts, s)} ${r.paintedColors(s)}" } }
        // "dış" küçük harfle: DIŞ kaydına eklenir, diş'e değil.
        val d = r.doubleTap(0, idx(t, "dış") + 1)!!
        r.mark("dış", r.place(d), GREEN)
        check(r.entries.size == 4 && r.entries.first { it.title == "DIŞ" }.let { HighlightRef.places(it.source).size } == 2) { "dış→DIŞ ${r.entries.map { it.title + HighlightRef.places(it.source) }}" }
        check(r.paintedColors(sel[3].first) == setOf(RED)) { "diş etkilendi" }
        done()
    }
}

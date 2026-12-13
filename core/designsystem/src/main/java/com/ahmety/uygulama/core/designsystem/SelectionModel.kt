package com.ahmety.uygulama.core.designsystem

/**
 * Okuma metninde seçimin tek doğru kaynağı.
 *
 * Kullanıcı "bakanların"dan "değiştirmesi)"ne kadar boyalı bir yer görüp
 * kutuda başka bir metin okudu: boyanan aralık bir yoldan, kutuya giden
 * metin başka bir yoldan (sonradan yapılan düzeltmelerle) kuruluyordu.
 * Artık aralık bir kez burada kuruluyor; boya, önizleme, kutu ve kayıt
 * hep aynı aralıktan okunuyor. Saf Kotlin: birim testinde bütün durumlar
 * tek tek denenebilsin diye Compose'a bağlı değil.
 */

/**
 * Kelimenin içinde kalabilen bağlayıcılar: kesme, tire, yumuşak tire,
 * sıfır genişlikli birleştiriciler. Yalnız iki yanında harf varsa kelimenin
 * parçası sayılıyor; kenarda kalınca noktalama. Eskiden kesme işareti her
 * yerde harf sayılıyordu ve ‘tren kazası’ boyanırken "kazası’" kaydediliyordu.
 */
private fun isJoiner(c: Char): Boolean =
    c == '\'' || c == '’' || c == '-' || c == '‐' || c == '­' ||
        c == '‌' || c == '‍' || c == '⁠'

/** [i] konumundaki karakter bir kelimenin parçası mı (bağlayıcıda iki yana bakılır). */
fun inWordAt(text: String, i: Int): Boolean {
    if (i < 0 || i >= text.length) return false
    val c = text[i]
    if (isWordCore(c)) return true
    return isJoiner(c) && i > 0 && i + 1 < text.length &&
        isWordCore(text[i - 1]) && isWordCore(text[i + 1])
}

/** [offset]'teki kelime; tam kelimenin bittiği yere dokunulmuşsa o kelime. */
fun wordRangeAt(text: String, offset: Int): IntRange? {
    if (text.isEmpty()) return null
    var i = offset.coerceIn(0, text.length - 1)
    if (!inWordAt(text, i)) {
        if (i > 0 && inWordAt(text, i - 1)) i-- else return null
    }
    var s = i
    while (s > 0 && inWordAt(text, s - 1)) s--
    var e = i + 1
    while (e < text.length && inWordAt(text, e)) e++
    return s until e
}

/**
 * Konumdaki kelime; boşluk ya da noktalamaysa en yakını.
 *
 * Sürüklerken parmak kelime arasından geçince seçim donmasın, tırnağa
 * uzun basınca da bir şey seçilsin diye.
 */
fun wordNear(text: String, offset: Int, preferNext: Boolean): IntRange? {
    wordRangeAt(text, offset)?.let { return it }
    if (text.isEmpty()) return null
    val from = offset.coerceIn(0, text.length - 1)
    val forward = (from until text.length).firstOrNull { inWordAt(text, it) }
    val backward = (from downTo 0).firstOrNull { inWordAt(text, it) }
    val pick = if (preferNext) forward ?: backward else backward ?: forward
    return pick?.let { wordRangeAt(text, it) }
}

/**
 * [start, end) aralığının değdiği kelimeler, yalnız harfler: uçlar
 * kelimenin ortasındaysa kelimenin tamamına genişler, kenardaki boşluk
 * ve noktalama atılır. Aralıkta hiç kelime yoksa en yakın kelime.
 */
fun snapWords(text: String, start: Int, end: Int): IntRange {
    if (text.isEmpty()) return IntRange.EMPTY
    val s0 = minOf(start, end).coerceIn(0, text.length)
    val e0 = maxOf(start, end).coerceIn(0, text.length)
    if (e0 <= s0) return wordNear(text, s0, preferNext = false) ?: IntRange.EMPTY
    var s = s0
    if (inWordAt(text, s)) {
        while (s > 0 && inWordAt(text, s - 1)) s--
    } else {
        while (s < e0 && !inWordAt(text, s)) s++
    }
    var e = e0
    if (inWordAt(text, e - 1)) {
        while (e < text.length && inWordAt(text, e)) e++
    } else {
        while (e > s && !inWordAt(text, e - 1)) e--
    }
    if (e <= s) return wordNear(text, s0, preferNext = true) ?: IntRange.EMPTY
    return s until e
}

/** Aralık tek bir kelime mi (arada boşluk ya da noktalama yok). */
fun isSingleWord(text: String, range: IntRange): Boolean =
    !range.isEmpty() && range.all { inWordAt(text, it) }

private val OPEN_TO_CLOSE = mapOf(
    '“' to '”', '‘' to '’', '(' to ')', '[' to ']', '{' to '}', '«' to '»', '‹' to '›', '„' to '“',
)
private val CLOSE_TO_OPEN = mapOf(
    '”' to '“', '’' to '‘', ')' to '(', ']' to '[', '}' to '{', '»' to '«', '›' to '‹',
)
private const val SYMMETRIC = "\"'"
private const val TERMINALS = ".!?…"

/**
 * Kelime aralığını kenarındaki tırnak ve parantezle tamamlar.
 *
 * Kural dengeli olmak: uçtaki açılış ancak kapanışı aralığın içinde ya da
 * hemen sonundaysa alınıyor, kapanış da açılışı içerideyse. «sosyal …
 * değiştirmesi» böylece «“sosyal priming” (fark … değiştirmesi)» oluyor;
 * eskiden baştaki “ atılıp içerideki ” kalıyordu. Cümle sonu noktası yalnız
 * seçim bir cümlenin başından başlıyorsa ya da paragrafın sonuna
 * dayanıyorsa alınıyor: tam cümle "." ile kaydedilsin, ortadan bir öbek
 * gereksiz noktayla gelmesin. Virgül ve iki nokta hiç alınmıyor.
 */
fun punctuate(text: String, range: IntRange): IntRange {
    if (range.isEmpty()) return range
    var s = range.first
    var e = range.last + 1
    fun balance(open: Char, close: Char): Int {
        var b = 0
        for (i in s until e) {
            if (inWordAt(text, i)) continue
            if (text[i] == open) b++ else if (text[i] == close) b--
        }
        return b
    }
    fun symmetricCount(c: Char): Int = (s until e).count { text[it] == c && !inWordAt(text, it) }
    val startsSentence = run {
        var i = s - 1
        while (i >= 0 && (text[i] in OPEN_TO_CLOSE || text[i] in SYMMETRIC)) i--
        while (i >= 0 && text[i] == ' ') i--
        i < 0 || text[i] in TERMINALS || text[i] == '\n' || text[i] == ':'
    }
    var guard = 0
    while (guard++ < 32) {
        val before = if (s > 0) text[s - 1] else null
        val after = if (e < text.length) text[e] else null
        if (before != null && after != null &&
            (OPEN_TO_CLOSE[before] == after || (before == after && before in SYMMETRIC))
        ) {
            s--; e++; continue
        }
        if (before != null && before in OPEN_TO_CLOSE && balance(before, OPEN_TO_CLOSE.getValue(before)) < 0) {
            s--; continue
        }
        if (after != null && after in CLOSE_TO_OPEN && balance(CLOSE_TO_OPEN.getValue(after), after) > 0) {
            e++; continue
        }
        if (before != null && before in SYMMETRIC && symmetricCount(before) % 2 == 1) {
            s--; continue
        }
        if (after != null && after in SYMMETRIC && symmetricCount(after) % 2 == 1) {
            e++; continue
        }
        if (after != null && after in TERMINALS) {
            var t = e
            while (t < text.length && text[t] in TERMINALS) t++
            var rest = t
            while (rest < text.length && (text[rest] in CLOSE_TO_OPEN || text[rest] in SYMMETRIC || text[rest] == ' ')) rest++
            val endsParagraph = rest >= text.length || text[rest] == '\n'
            if (startsSentence || endsParagraph) {
                e = t; continue
            }
        }
        break
    }
    return s until e
}

/**
 * Seçimin son hâli: tek kelimede çıplak kelime (kelime kartının anahtarı),
 * birden çok kelimede dengeli tırnak ve parantezle.
 */
fun snapSelection(text: String, start: Int, end: Int): IntRange {
    val words = snapWords(text, start, end)
    if (words.isEmpty() || isSingleWord(text, words)) return words
    return punctuate(text, words)
}

// --- Paragraflar arası seçim ---

/** Bölümde bir yer: kaçıncı öğe ve o öğenin düz metnindeki karakter. */
data class DocPos(val para: Int, val offset: Int) : Comparable<DocPos> {
    override fun compareTo(other: DocPos): Int =
        if (para != other.para) para.compareTo(other.para) else offset.compareTo(other.offset)
}

/** [start, end) — iki ucu farklı paragraflarda olabilir. */
data class DocRange(val start: DocPos, val end: DocPos) {
    /** Bu aralığın [index]. paragrafa düşen kısmı; düşmüyorsa null. */
    fun partIn(index: Int, length: Int): IntRange? {
        if (index < start.para || index > end.para) return null
        val s = if (index == start.para) start.offset else 0
        val e = if (index == end.para) end.offset else length
        return if (e > s) s until e else null
    }
}

/**
 * Paragraflar arası metindeki ayırıcı. Kitapta ve makalede paragrafın
 * içinde boş satır yok; kaydedilen başlıkta boş satır görülürse orası
 * paragraf sınırıdır ve yeniden boyarken parçalar oradan ayrılıyor.
 */
const val PARAGRAPH_BREAK = "\n\n"

/** Birden çok paragrafı tek metin gibi ele almak için birleştirilmiş hâli. */
private class Joined(texts: List<String?>, from: Int, to: Int) {
    val paras = (from..to).filter { texts.getOrNull(it) != null }
    val starts = IntArray(paras.size)
    val lengths = IntArray(paras.size)
    val text: String = buildString {
        paras.forEachIndexed { k, p ->
            if (k > 0) append(PARAGRAPH_BREAK)
            starts[k] = length
            val t = texts[p]!!
            lengths[k] = t.length
            append(t)
        }
    }

    fun toJoined(pos: DocPos): Int {
        val k = paras.indexOfFirst { it >= pos.para }
        if (k < 0) return text.length
        if (paras[k] != pos.para) return starts[k]
        return starts[k] + pos.offset.coerceIn(0, lengths[k])
    }

    /** Başlangıç ucu: içine düştüğü paragraf. */
    fun startPos(c: Int): DocPos {
        for (k in paras.indices.reversed()) if (c >= starts[k]) {
            return DocPos(paras[k], (c - starts[k]).coerceAtMost(lengths[k]))
        }
        return DocPos(paras.first(), 0)
    }

    /** Bitiş ucu: ucun hemen önündeki karakterin paragrafı. */
    fun endPos(c: Int): DocPos {
        for (k in paras.indices.reversed()) if (c > starts[k]) {
            return DocPos(paras[k], (c - starts[k]).coerceAtMost(lengths[k]))
        }
        return DocPos(paras.first(), 0)
    }
}

/** Seçimin iki hâli: yalnız kelimeler (tutamaklar bunu oynatır) ve gösterilen. */
data class SnappedSelection(val words: DocRange, val shown: DocRange)

/**
 * İki noktadan seçimi kurar; noktalar farklı paragraflarda olabilir.
 *
 * Paragraflar aralarına boş satır konarak tek metin gibi birleştiriliyor ve
 * tek paragraflı seçimle aynı kural ([snapWords], [punctuate]) uygulanıyor:
 * iki paragraflı seçim ayrı bir yol değil.
 */
fun snapDocSelection(texts: List<String?>, a: DocPos, b: DocPos): SnappedSelection? {
    val from = minOf(a, b)
    val to = maxOf(a, b)
    val joined = Joined(texts, from.para, to.para)
    if (joined.paras.isEmpty()) return null
    val words = snapWords(joined.text, joined.toJoined(from), joined.toJoined(to))
    if (words.isEmpty()) return null
    val shown = if (isSingleWord(joined.text, words)) words else punctuate(joined.text, words)
    fun range(r: IntRange) = DocRange(joined.startPos(r.first), joined.endPos(r.last + 1))
    return SnappedSelection(range(words), range(shown))
}

/** Aralığın metni; paragraf sınırları [PARAGRAPH_BREAK] ile. */
fun docText(texts: List<String?>, range: DocRange): String {
    val joined = Joined(texts, range.start.para, range.end.para)
    if (joined.paras.isEmpty()) return ""
    val s = joined.toJoined(range.start)
    val e = joined.toJoined(range.end)
    return if (e > s) joined.text.substring(s, e) else ""
}

/** Aralığın bağlamı için birleştirilmiş metin ve aralığın onun içindeki yeri. */
fun docTextWithin(texts: List<String?>, range: DocRange): Triple<String, Int, Int> {
    val joined = Joined(texts, range.start.para, range.end.para)
    return Triple(joined.text, joined.toJoined(range.start), joined.toJoined(range.end))
}

// --- Kaydedilmiş işaretleri yeniden bulmak ---

/**
 * Büyük/küçük harf ve boşluk farkını silen, UZUNLUĞU KORUYAN katlama.
 *
 * `lowercase()` "İ"yi iki karaktere ("i" + U+0307) çeviriyordu; anahtar
 * metinden bir karakter uzun kalıyor ve içinde İ geçen işaret hiç
 * boyanmıyordu. Burada her karakter tek karaktere iniyor: İ, I, ı → i;
 * her türlü boşluk (bölünmez boşluk dahil) → ' '.
 */
fun foldChar(c: Char): Char = when {
    c == 'İ' || c == 'I' || c == 'ı' -> 'i'
    c.isWhitespace() || c == ' ' -> ' '
    else -> c.lowercaseChar()
}

fun foldText(text: String): String = buildString(text.length) { text.forEach { append(foldChar(it)) } }

/**
 * Kaydedilmiş bir işaretin arama anahtarı.
 *
 * Renk haritası, kutudaki "şu anki renk" ve boyama aynı anahtarı kullanıyor.
 * Paragraf sınırı ([PARAGRAPH_BREAK]) korunuyor; her parça ayrıca kırpılıyor.
 */
fun highlightKey(title: String): String =
    title.trim()
        .split(Regex("\\n[ \\t\\u00A0]*\\n\\s*"))
        .joinToString(PARAGRAPH_BREAK) { foldText(it.trim()) }

/** Bir paragrafta boyanacak bir işaret parçası. */
data class MarkSpan<T>(
    val para: Int,
    val range: IntRange,
    val value: T,
    /** İşaretin anahtarı ([highlightKey]); renk haritasındaki kaydı bulmak için. */
    val key: String,
    /** İşaretin bütünü (birden çok paragrafa yayılabilir). */
    val whole: DocRange,
)

/**
 * [i] konumunda (i-1 ile i arası) kelime sınırı var mı.
 *
 * "bir kavram" "bir kavramın" içinde, "Kahneman" de "Kahneman'ın" içinde
 * boyanmasın: iki yanı da kelimenin parçasıysa sınır yok.
 */
private fun boundaryAt(text: String, i: Int): Boolean {
    if (i <= 0 || i >= text.length) return true
    return !(inWordAt(text, i - 1) && inWordAt(text, i))
}

/**
 * Kaydedilmiş işaretlerin her paragraftaki yerleri.
 *
 * Tek paragraflık işaret, paragrafta kelime sınırına oturan her yerde
 * boyanıyor (kelime kartı kitabın her yerinde görünsün). Birden çok
 * paragrafa yayılan işaret ancak art arda gelen paragraflarda bulunursa:
 * ilk parça bir paragrafın sonunda, aradakiler paragrafın tamamı, son parça
 * sonraki paragrafın başında. Sonuç her paragraf için uzundan kısaya
 * sıralı: kısa işaret üstte boyanıyor ve dokununca o açılıyor.
 */
fun <T> markRanges(texts: List<String?>, marks: Map<String, T>): List<List<MarkSpan<T>>> {
    val out = List(texts.size) { mutableListOf<MarkSpan<T>>() }
    if (marks.isEmpty()) return out
    val folded = texts.map { it?.let(::foldText) }
    val order = texts.indices.filter { texts[it] != null }

    marks.forEach { (rawKey, value) ->
        val key = highlightKey(rawKey)
        if (key.isBlank()) return@forEach
        val parts = key.split(PARAGRAPH_BREAK)
        if (parts.size == 1) {
            val k = parts[0]
            order.forEach { p ->
                val text = texts[p]!!
                val f = folded[p]!!
                var idx = f.indexOf(k)
                while (idx >= 0) {
                    val end = idx + k.length
                    if (boundaryAt(text, idx) && boundaryAt(text, end)) {
                        out[p] += MarkSpan(p, idx until end, value, key, DocRange(DocPos(p, idx), DocPos(p, end)))
                    }
                    idx = f.indexOf(k, idx + 1)
                }
            }
            return@forEach
        }
        for (n in 0..order.size - parts.size) {
            val ps = order.subList(n, n + parts.size)
            val first = folded[ps[0]]!!.trimEnd()
            if (!first.endsWith(parts[0])) continue
            val s = first.length - parts[0].length
            if (!boundaryAt(texts[ps[0]]!!, s)) continue
            val middleOk = (1 until parts.size - 1).all { folded[ps[it]]!!.trim() == parts[it] }
            if (!middleOk) continue
            val lastText = texts[ps.last()]!!
            val last = folded[ps.last()]!!
            val lead = last.length - last.trimStart().length
            if (!last.startsWith(parts.last(), lead)) continue
            val e = lead + parts.last().length
            if (!boundaryAt(lastText, e)) continue
            val whole = DocRange(DocPos(ps[0], s), DocPos(ps.last(), e))
            ps.forEachIndexed { k, p ->
                val len = texts[p]!!.length
                val r = when (k) {
                    0 -> s until first.length
                    parts.size - 1 -> lead until e
                    else -> 0 until len
                }
                if (!r.isEmpty()) out[p] += MarkSpan(p, r, value, key, whole)
            }
        }
    }
    return out.map { list -> list.sortedByDescending { it.key.length } }
}

/** Dokunulan yerdeki işaret: birden çoksa en kısası (üstte boyanan). */
fun <T> markAt(spans: List<MarkSpan<T>>, offset: Int): MarkSpan<T>? =
    spans.filter { offset in it.range }.minByOrNull { it.key.length }

/**
 * Uzun metnin ortasını kısaltır: iki ucu da görünsün.
 *
 * Kutunun başlığı sondan kesiliyordu ve kullanıcı tam da seçimin nerede
 * bittiğine bakıyordu; doğru bir seçim bile yanlış görünüyordu.
 */
fun middleEllipsis(text: String, max: Int = 140): String {
    val flat = text.replace(PARAGRAPH_BREAK, "\n")
    if (flat.length <= max) return flat
    val half = (max - 3) / 2
    var head = flat.take(half)
    var tail = flat.takeLast(half)
    // Kelimenin ortasından kesmesin.
    head.lastIndexOf(' ').takeIf { it > half / 2 }?.let { head = head.take(it) }
    tail.indexOf(' ').takeIf { it in 0 until half / 2 }?.let { tail = tail.drop(it + 1) }
    return "$head … $tail"
}

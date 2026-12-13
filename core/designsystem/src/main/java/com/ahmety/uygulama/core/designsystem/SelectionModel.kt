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
    if (i == 0 || i + 1 >= text.length) return false
    // Sayının içindeki nokta ve virgül ("3.5", "1.000", "2,5"): çift
    // dokunuş sayıyı ortasından kesip yalnız "3"ü seçiyordu.
    if ((c == '.' || c == ',') && text[i - 1].isDigit() && text[i + 1].isDigit()) return true
    return isJoiner(c) && isWordCore(text[i - 1]) && isWordCore(text[i + 1])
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
    '“' to '”', '‘' to '’', '(' to ')', '[' to ']', '{' to '}', '«' to '»', '‹' to '›',
)
private val CLOSE_TO_OPEN = OPEN_TO_CLOSE.entries.associate { (o, c) -> c to o }
private const val SYMMETRIC = "\"'"
private const val TERMINALS = ".!?…"

/**
 * [i]'deki karakterin tırnak/parantez rolü: 1 açılış, -1 kapanış, 0 değil.
 *
 * Düz çift tırnakta açılış mı kapanış mı olduğu yazıdan anlaşılmıyor;
 * paragrafın başından beri kaçıncı tırnak olduğuna bakılıyor (tek sayıda
 * geçtiyse bu kapanış). Düz tek tırnak kesme işaretiyle karışıyor
 * ("students' books"), sayım orada şaşar; o yüzden onda komşulara
 * bakılıyor: önü boşluk, arkası harfse açılış.
 */
private fun roleAt(text: String, i: Int): Int {
    if (i < 0 || i >= text.length || inWordAt(text, i)) return 0
    val c = text[i]
    if (c in OPEN_TO_CLOSE) return 1
    if (c in CLOSE_TO_OPEN) return -1
    if (c == '"') {
        var k = i - 1
        var n = 0
        while (k >= 0 && text[k] != '\n') {
            if (text[k] == '"') n++
            k--
        }
        return if (n % 2 == 0) 1 else -1
    }
    if (c == '\'') {
        val prev = if (i > 0) text[i - 1] else ' '
        val nextIsWord = inWordAt(text, i + 1)
        val prevOpen = prev.isWhitespace() || prev in OPEN_TO_CLOSE || prev == '"'
        return when {
            prevOpen && nextIsWord -> 1
            !prevOpen -> -1
            else -> 0
        }
    }
    return 0
}

/**
 * Tırnağın ya da parantezin eşi; aynı paragrafta yoksa null.
 *
 * Aralarında kaç kelime olduğu önemli değil: «“Gel,” dedi»de kapanıştan
 * önce virgül, «(fark … değiştirmesi)»de sekiz kelime var. Eskiden eş
 * yalnız birkaç kelime içinde ve araya virgül girmeden aranıyordu; bulunamayınca
 * kutuya tek tırnak ya da tek parantez gidiyordu.
 */
private fun partnerOf(text: String, i: Int): Int? {
    val role = roleAt(text, i)
    if (role == 0) return null
    val c = text[i]
    val open = if (role == 1) c else CLOSE_TO_OPEN[c] ?: c
    val close = if (role == 1) OPEN_TO_CLOSE[c] ?: c else c
    var depth = 0
    if (role == 1) {
        var j = i + 1
        while (j < text.length && text[j] != '\n') {
            val r = roleAt(text, j)
            if (text[j] == open && r == 1) depth++
            else if (text[j] == close && r == -1) {
                if (depth == 0) return j
                depth--
            }
            j++
        }
    } else {
        var j = i - 1
        while (j >= 0 && text[j] != '\n') {
            val r = roleAt(text, j)
            if (text[j] == close && r == -1) depth++
            else if (text[j] == open && r == 1) {
                if (depth == 0) return j
                depth--
            }
            j--
        }
    }
    return null
}

/**
 * Kelime aralığını tırnak ve parantezle tamamlar; kural "ikisi ya da hiçbiri".
 *
 * - Aralığın içinde eşi dışarıda kalan bir tırnak/parantez varsa aralık eşine
 *   kadar büyüyor (aynı paragrafta, kaç kelime ötede olursa olsun): «priming
 *   … fark» → «“sosyal priming” (fark … değiştirmesi)», «Sonra “Gel» →
 *   «Sonra “Gel,”». Kullanıcının seçtiği kelimeler hiç atılmıyor; eskiden
 *   eş uzaktaysa ya da araya virgül girdiyse tek tırnak kutuya gidiyordu.
 * - Eşi metinde hiç olmayan tırnak aralığın kenarındaysa atılıyor; iki
 *   kelimenin arasındaysa metnin kendisi dengesiz, olduğu gibi kalıyor.
 * - Seçimi iki yandan saran eş çift («“sosyal priming”») alınıyor.
 * - Cümle sonu noktası yalnız seçim bir cümlenin başından başlıyorsa ya da
 *   paragrafın sonuna dayanıyorsa alınıyor: ortadan bir öbek gereksiz
 *   noktayla gelmesin. Virgül ve iki nokta kenarda hiç alınmıyor.
 *
 * Boya, kutu ve kayıt hep bu aralıktan okunuyor; sonradan yalnız metne
 * uygulanan bir düzeltme yok.
 */
fun punctuate(text: String, range: IntRange): IntRange {
    if (range.isEmpty()) return range
    var s = range.first
    var e = range.last + 1
    val startsSentence = run {
        var i = s - 1
        while (i >= 0 && (text[i] in OPEN_TO_CLOSE || text[i] in SYMMETRIC)) i--
        while (i >= 0 && text[i] == ' ') i--
        i < 0 || text[i] in TERMINALS || text[i] == '\n' || text[i] == ':'
    }
    var guard = 0
    outer@ while (guard++ < 64) {
        // 1. İçerideki eşsiz tırnak/parantez.
        for (i in s until e) {
            if (roleAt(text, i) == 0) continue
            val p = partnerOf(text, i)
            if (p != null && p in s until e) continue
            if (p != null) {
                if (p < s) s = p else e = p + 1
                continue@outer
            }
            val wordBefore = (s until i).any { inWordAt(text, it) }
            val wordAfter = (i + 1 until e).any { inWordAt(text, it) }
            if (!wordBefore) {
                s = i + 1
                while (s < e && text[s].isWhitespace()) s++
                continue@outer
            }
            if (!wordAfter) {
                e = i
                while (e > s && text[e - 1].isWhitespace()) e--
                continue@outer
            }
        }
        // 2. İki yandan saran eş çift.
        if (s > 0 && e < text.length && roleAt(text, s - 1) == 1 && partnerOf(text, s - 1) == e) {
            s--; e++; continue
        }
        // 3. Cümle sonu.
        if (e < text.length && text[e] in TERMINALS) {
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
 * Nokta ile biten kısaltmalar; küçük harfle (Türkçe kurala göre) yazılı.
 * Üçlü dokunuş "Prof. Dr. Kahneman …" cümlesini "Kahneman"dan başlatıyordu.
 */
private val ABBREVIATIONS = setOf(
    "prof", "dr", "doç", "yrd", "öğr", "gör", "av", "müh", "op", "uzm", "arş",
    "vb", "vs", "bkz", "ör", "örn", "s", "sf", "ss", "c", "no", "yy", "krş", "çev", "haz", "der", "ed",
    "mr", "mrs", "ms", "st", "vol", "pp", "etc", "jr", "sr", "fig",
)

/** [i]'deki nokta bir kısaltmanın ya da baş harfin noktası mı (cümleyi bitirmiyor). */
private fun isAbbreviationDot(text: String, i: Int): Boolean {
    if (text[i] != '.') return false
    var j = i - 1
    while (j >= 0 && text[j].isLetter()) j--
    val token = text.substring(j + 1, i)
    if (token.isEmpty()) return false
    // "A. Tversky" gibi baş harf.
    if (token.length == 1 && token[0].isUpperCase()) return true
    if (foldText(token) in ABBREVIATIONS || token.lowercase() in ABBREVIATIONS) return true
    // Ardından küçük harfle devam ediyorsa cümle bitmemiş ("vb. şeyler").
    var k = i + 1
    while (k < text.length && text[k] == ' ') k++
    return k < text.length && text[k].isLetter() && text[k].isLowerCase()
}

/**
 * Konumdaki cümle; boşluklar atılmış hâliyle.
 *
 * Cümle sonu ".", "!", "?" ya da "…" ve ardından boşluk ya da metnin sonu;
 * arkasından gelen kapanış tırnağı ya da parantez de cümleye ait (“Gel.”
 * Sonra gitti. iki cümle). "3.5" sayının içindeki nokta, "Prof." "Dr."
 * "vb." gibi kısaltmalar ve "A." baş harfi cümle bitirmiyor.
 */
fun sentenceAt(text: String, offset: Int): IntRange? {
    if (text.isEmpty()) return null
    val index = offset.coerceIn(0, text.length - 1)
    fun endAfter(i: Int): Int? {
        if (text[i] !in TERMINALS || inWordAt(text, i)) return null
        if (isAbbreviationDot(text, i)) return null
        var j = i + 1
        while (j < text.length && text[j] in TERMINALS) j++
        while (j < text.length && (text[j] in CLOSE_TO_OPEN || text[j] in SYMMETRIC)) j++
        return if (j >= text.length || text[j].isWhitespace()) j else null
    }
    var start = 0
    var i = index - 1
    while (i >= 0) {
        val e = endAfter(i)
        if (e != null && e <= index) {
            start = e
            break
        }
        i--
    }
    var end = text.length
    i = index
    while (i < text.length) {
        val e = endAfter(i)
        if (e != null) {
            end = e
            break
        }
        i++
    }
    while (start < end && text[start].isWhitespace()) start++
    while (end > start && text[end - 1].isWhitespace()) end--
    return if (end - start < 2) null else start until end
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

    /**
     * Boyanacak kısım: [partIn]'in paragraf kenarındaki boşluktan
     * arındırılmışı. Seçim boyası, kayıtlı işaretin boyası ve kutuya giden
     * metin hep bunu kullanıyor; makalede paragraf sonundaki boşluk seçimde
     * boyanıp kayıtta boyanmıyordu.
     */
    fun paintIn(index: Int, text: String): IntRange? {
        val r = partIn(index, text.length) ?: return null
        var s = r.first
        var e = r.last + 1
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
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
    // Boş paragraflar (makalede fazladan boş satır) yok sayılıyor: kayıtta
    // iz bırakmıyorlar, yeniden boyarken de aranmamalılar.
    val paras = (from..to).filter { !texts.getOrNull(it).isNullOrBlank() }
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

/**
 * Aralığın metni; paragraf sınırları [PARAGRAPH_BREAK] ile. Her paragraftan
 * tam olarak boyanan kısım ([DocRange.paintIn]) alınıyor: kutuda görünen
 * metin ekranda boyalı olanla harfi harfine aynı.
 */
fun docText(texts: List<String?>, range: DocRange): String =
    (range.start.para..range.end.para)
        .mapNotNull { p -> texts.getOrNull(p)?.let { t -> range.paintIn(p, t)?.let { t.substring(it.first, it.last + 1) } } }
        .joinToString(PARAGRAPH_BREAK)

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
 * boyanmıyordu. Burada her karakter tek karaktere iniyor; her türlü boşluk
 * (bölünmez boşluk dahil) → ' '.
 *
 * Türkçede i ile ı ayrı harf: "dış" ile "diş", "kir" ile "Kır" ayrı
 * kelimeler. Bu yüzden İ → i, ı → ı kalıyor; noktasız büyük I ise hem
 * Türkçe "Işık"taki ı hem İngilizce "It"teki i olabildiği için olduğu gibi
 * ('I') bırakılıyor ve karşılaştırmada ([sameFolded]) ikisine de uyuyor.
 */
fun foldChar(c: Char): Char = when {
    c == 'İ' -> 'i'
    c == 'I' || c == 'ı' -> c
    c.isWhitespace() || c == '\u00A0' -> ' '
    else -> c.lowercaseChar()
}

fun foldText(text: String): String = buildString(text.length) { text.forEach { append(foldChar(it)) } }

/** Katlanmış iki harf aynı mı: 'I' hem i hem ı ile eşleşir, i ile ı birbiriyle eşleşmez. */
private fun foldedEq(a: Char, b: Char): Boolean =
    a == b ||
        (a == 'I' && (b == 'i' || b == 'ı')) ||
        (b == 'I' && (a == 'i' || a == 'ı'))

/** Katlanmış [hay] metninde [at]'tan başlayarak [needle] var mı. */
private fun matchesAt(hay: String, at: Int, needle: String): Boolean {
    if (at < 0 || at + needle.length > hay.length) return false
    for (k in needle.indices) if (!foldedEq(hay[at + k], needle[k])) return false
    return true
}

/** İki katlanmış anahtar aynı işaret mi. */
fun sameFolded(a: String, b: String): Boolean = a.length == b.length && matchesAt(a, 0, b)

/**
 * İki başlık aynı işaret mi. Depo da (renk değiştirme, kaldırma) boyamayla
 * aynı kuralı kullanıyor: eskiden depo `equals(ignoreCase)` ile arıyordu,
 * boyama ise boşluğu da katlıyordu; boyalı görünen bir işaret
 * kaldırılamıyor, rengi değişince ikinci kayıt açılıyordu.
 */
fun sameHighlight(a: String, b: String): Boolean = sameFolded(highlightKey(a), highlightKey(b))

/** Renk haritasında [word]'ün kaydı; anahtar birebir değilse [sameHighlight] kuralıyla. */
fun <T> Map<String, T>.markFor(word: String): T? {
    val key = highlightKey(word)
    return this[key] ?: entries.firstOrNull { sameFolded(it.key, key) }?.value
}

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
    /**
     * Bu parçayı doğuran kayıtlı yer, kaydedildiği hâliyle; eski (yersiz)
     * işarette null. Kitap yeniden ayrıştırılıp metin kaydıysa [whole]
     * kayıtlı yerden farklı olabilir; kaldırırken ve kutudaki rengi
     * bulurken kayıttaki yer bununla eşleşiyor.
     */
    val anchor: DocRange? = null,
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

/** Anahtarın metindeki bütün geçişleri (kelime sınırına oturanlar). */
private fun occurrences(texts: List<String?>, folded: List<String?>, order: List<Int>, key: String): List<DocRange> {
    val parts = key.split(PARAGRAPH_BREAK)
    val found = mutableListOf<DocRange>()
    if (parts.size == 1) {
        val k = parts[0]
        order.forEach { p ->
            val text = texts[p]!!
            val f = folded[p]!!
            for (idx in 0..f.length - k.length) {
                if (!matchesAt(f, idx, k)) continue
                val end = idx + k.length
                if (boundaryAt(text, idx) && boundaryAt(text, end)) found += DocRange(DocPos(p, idx), DocPos(p, end))
            }
        }
        return found
    }
    for (n in 0..order.size - parts.size) {
        val ps = order.subList(n, n + parts.size)
        val first = folded[ps[0]]!!.trimEnd()
        val s = first.length - parts[0].length
        if (s < 0 || !matchesAt(first, s, parts[0])) continue
        if (!boundaryAt(texts[ps[0]]!!, s)) continue
        val middleOk = (1 until parts.size - 1).all { sameFolded(folded[ps[it]]!!.trim(), parts[it]) }
        if (!middleOk) continue
        val lastText = texts[ps.last()]!!
        val last = folded[ps.last()]!!
        val lead = last.length - last.trimStart().length
        if (!matchesAt(last, lead, parts.last())) continue
        val e = lead + parts.last().length
        if (!boundaryAt(lastText, e)) continue
        found += DocRange(DocPos(ps[0], s), DocPos(ps.last(), e))
    }
    return found
}

/**
 * Kaydedilmiş işaretlerin her paragraftaki yerleri.
 *
 * Yeri kayıtlı işaret ([places] içinde anahtarı olan) yalnız o yerde
 * boyanıyor: ikinci "bir"i seçen kullanıcı paragraftaki bütün "bir"lerin
 * boyandığını görüyordu. Yerin metni değişmişse (kitap yeniden ayrıştırıldı)
 * aynı paragraftaki en yakın geçiş alınıyor. Anahtarı [places]'te olup bu
 * bölümde yeri olmayan işaret bu bölümde hiç boyanmıyor.
 *
 * Yeri kayıtlı olmayan (eski, listeden ya da elle gelen) işaret eskisi gibi
 * kelime sınırına oturan her yerde boyanıyor. Birden çok paragrafa yayılan
 * işaret ancak art arda gelen (boş olmayan) paragraflarda bulunur. Sonuç her
 * paragraf için uzundan kısaya sıralı: kısa işaret üstte boyanıyor ve
 * dokununca o açılıyor.
 */
fun <T> markRanges(
    texts: List<String?>,
    marks: Map<String, T>,
    places: Map<String, List<DocRange>> = emptyMap(),
): List<List<MarkSpan<T>>> {
    val out = List(texts.size) { mutableListOf<MarkSpan<T>>() }
    if (marks.isEmpty()) return out
    val folded = texts.map { it?.let(::foldText) }
    val order = texts.indices.filter { !texts[it].isNullOrBlank() }

    fun paint(whole: DocRange, value: T, key: String, anchor: DocRange? = null) {
        for (p in whole.start.para..whole.end.para) {
            val text = texts.getOrNull(p) ?: continue
            val r = whole.paintIn(p, text) ?: continue
            out[p] += MarkSpan(p, r, value, key, whole, anchor)
        }
    }

    marks.forEach { (rawKey, value) ->
        val key = highlightKey(rawKey)
        if (key.isBlank()) return@forEach
        val anchored = places[rawKey] ?: places[key]
        if (anchored == null) {
            occurrences(texts, folded, order, key).forEach { paint(it, value, key) }
            return@forEach
        }
        if (anchored.isEmpty()) return@forEach
        val all by lazy { occurrences(texts, folded, order, key) }
        anchored.distinct().forEach { place ->
            val exact = place.start.para in texts.indices && place.end.para in texts.indices &&
                place.start <= place.end &&
                sameFolded(highlightKey(docText(texts, place)), key)
            val hit = if (exact) {
                place
            } else {
                all.filter { it.start.para == place.start.para }
                    .minByOrNull { kotlin.math.abs(it.start.offset - place.start.offset) }
            }
            hit?.let { paint(it, value, key, place) }
        }
    }
    return out.map { list -> list.distinct().sortedByDescending { it.key.length } }
}

/**
 * Dokunulan yerdeki işaret: birden çoksa en kısası (üstte boyanan).
 *
 * `getOffsetForPosition` harfin sağ yarısına dokununca bir sonraki konumu
 * veriyor; işaretin son harfinin sağ yarısı boşa düşüyordu ve tek harfli
 * "o" işaretinin yarısı hiçbir şey açmıyordu. İçine düşen işaret yoksa
 * hemen sonunda biten işaret alınıyor (seçimin üstüne dokunma da öyle).
 */
fun <T> markAt(spans: List<MarkSpan<T>>, offset: Int): MarkSpan<T>? =
    spans.filter { offset in it.range }.minByOrNull { it.key.length }
        ?: spans.filter { offset == it.range.last + 1 }.minByOrNull { it.key.length }

/**
 * Kutudaki "şu anki renk": seçilen yer gerçekten bu renkle işaretliyse.
 *
 * Aynı kelime iki yerde geçiyor ve yalnız biri işaretliyse, ötekini seçen
 * kullanıcı kutuda ilkinin rengini seçili görüyordu; o renge dokunmak hiçbir
 * şey yapmıyor, "kaldır" da ilk yerin işaretini siliyordu. [places] her
 * işaretin kayıtlı yerleri (ham, [encodePlace]); yeri olmayan eski işaret
 * her yerde boyandığı için her yerde işaretli sayılıyor.
 */
fun <T> markForPlace(
    colors: Map<String, T>,
    places: Map<String, List<String>>,
    word: String,
    place: String?,
): T? {
    val value = colors.markFor(word) ?: return null
    if (place == null) return value
    val stored = places.markFor(word).orEmpty()
    return if (stored.isEmpty() || place in stored) value else null
}

/**
 * İşaretin kayıtlı yeri, düz metin olarak: `bölüm:paragraf.karakter-paragraf.karakter`.
 *
 * Konum paragrafın etiketsiz ([extractItalics]) metnindeki karakter;
 * paragraf sırası bölümün öğe sırası (resimler dahil), böylece boş
 * paragraflar ve resimler sırayı kaydırmıyor.
 */
fun encodePlace(chapter: Int, range: DocRange): String =
    "$chapter:${range.start.para}.${range.start.offset}-${range.end.para}.${range.end.offset}"

/** [encodePlace]'in tersi; bozuk kayıtta null. */
fun decodePlace(raw: String): Pair<Int, DocRange>? {
    val chapter = raw.substringBefore(':', "").toIntOrNull() ?: return null
    val body = raw.substringAfter(':')
    fun pos(s: String): DocPos? {
        val p = s.substringBefore('.', "").toIntOrNull() ?: return null
        val o = s.substringAfter('.').toIntOrNull() ?: return null
        return DocPos(p, o)
    }
    val a = pos(body.substringBefore('-')) ?: return null
    val b = pos(body.substringAfter('-', "")) ?: return null
    return chapter to DocRange(a, b)
}

/**
 * Bir bölümde boyanacak yerler: anahtar → bu bölümdeki yerler.
 *
 * [byKey] her işaretin kayıtlı yerleri (ham). Yeri hiç olmayan işaret
 * haritaya girmiyor (her yerde boyanır); yeri başka bölümde olan işaret boş
 * listeyle giriyor (bu bölümde boyanmaz).
 */
fun placesInChapter(byKey: Map<String, List<String>>, chapter: Int): Map<String, List<DocRange>> =
    byKey.filterValues { it.isNotEmpty() }.mapValues { (_, raws) ->
        raws.mapNotNull(::decodePlace).filter { it.first == chapter }.map { it.second }
    }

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

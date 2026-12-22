package com.ahmety.uygulama.core.designsystem

import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef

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
/** Cümle sonu: Arapça soru işareti (؟) ve Urduca nokta (۔) da; harekeli metinde cümle onlarla bitiyor. */
private const val TERMINALS = ".!?…؟۔"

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
private fun partnerOf(text: String, i: Int, acrossParagraphs: Boolean = false): Int? {
    // Paragraf sınırı yalnız tek paragraflı aramada duvar. İki paragraflı
    // seçimde («Önce “bir⏎⏎iki”») eş öteki paragrafta kalıyor, açılış tek
    // başına kutuya gidiyordu.
    fun stop(j: Int) = !acrossParagraphs && text[j] == '\n'
    val role = roleAt(text, i)
    if (role == 0) return null
    val c = text[i]
    val open = if (role == 1) c else CLOSE_TO_OPEN[c] ?: c
    val close = if (role == 1) OPEN_TO_CLOSE[c] ?: c else c
    var depth = 0
    if (role == 1) {
        var j = i + 1
        while (j < text.length && !stop(j)) {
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
        while (j >= 0 && !stop(j)) {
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
fun punctuate(text: String, range: IntRange, acrossParagraphs: Boolean = false): IntRange {
    if (range.isEmpty()) return range
    var s = range.first
    var e = range.last + 1
    // Boşluk ve tırnaklar her sırayla atlanıyor: «“Gel.” Sonra gitti.»de
    // önce kapanış tırnağı, sonra nokta geliyor; eskiden yalnız açılış
    // tırnağı atlandığı için ikinci cümle "başlamıyor" sayılıp sonundaki
    // nokta düşüyordu. Cümle sonu [sentenceAt] ile aynı kuralla okunuyor
    // (kısaltma noktası ve küçük harfle süren "?"/"!" cümle bitirmiyor).
    val startsSentence = run {
        var i = s - 1
        while (i >= 0 && (text[i] == ' ' || text[i] in OPEN_TO_CLOSE || text[i] in CLOSE_TO_OPEN || text[i] in SYMMETRIC)) i--
        i < 0 || text[i] == '\n' || text[i] == ':' || sentenceEndAfter(text, i) != null
    }
    var guard = 0
    outer@ while (guard++ < 64) {
        // 1. İçerideki eşsiz tırnak/parantez.
        for (i in s until e) {
            if (roleAt(text, i) == 0) continue
            val p = partnerOf(text, i, acrossParagraphs)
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
        if (s > 0 && e < text.length && roleAt(text, s - 1) == 1 && partnerOf(text, s - 1, acrossParagraphs) == e) {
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
 * Hiçbir zaman cümle bitirmeyen kısaltmalar (unvan ve atıf); hiçbiri
 * sıradan bir kelime değil. Üçlü dokunuş "Prof. Dr. Kahneman …" cümlesini
 * "Kahneman"dan başlatıyordu. Liste bilerek dar: "der", "gör", "av", "no",
 * "s" gibi sıradan kelimeler de listedeydi ve onlarla biten cümle sonraki
 * cümleyle birleşiyordu.
 */
private val ABBREVIATIONS = setOf(
    "prof", "dr", "doç", "yrd", "öğr", "müh", "uzm", "arş", "bkz", "krş", "örn", "çev", "yy",
    "mr", "mrs", "ms", "hz", "cad", "mah", "ltd",
)

/**
 * Yalnız büyük harfle yazılınca kısaltma: "Av. Ayşe", "Op. Dr.", "Öğr. Gör.",
 * "Haz. Ali", "Der. Ali"; küçük harfle sıradan kelime ("av", "gör", "der").
 */
private val CAPITALIZED_ABBREVIATIONS = setOf("av", "op", "gör", "haz", "der", "ör", "sn", "st", "gen", "sok")

/** Yalnız ardından sayı gelince kısaltma: "s. 45", "No. 3", "c. 2", "pp. 12". */
private val NUMBER_ABBREVIATIONS = setOf("s", "sf", "ss", "no", "nr", "c", "vol", "pp", "fig")

/** [i]'den geriye boşluk ve açılış tırnağı atlanınca orası cümle başı mı. */
private fun sentenceStartBefore(text: String, i: Int): Boolean {
    var k = i
    while (k >= 0 && (text[k] == ' ' || text[k] in OPEN_TO_CLOSE || text[k] in SYMMETRIC)) k--
    return k < 0 || text[k] == '\n' || text[k] in TERMINALS
}

/** [i]'deki nokta bir kısaltmanın ya da baş harfin noktası mı (cümleyi bitirmiyor). */
private fun isAbbreviationDot(text: String, i: Int): Boolean {
    if (text[i] != '.') return false
    var j = i - 1
    while (j >= 0 && text[j].isLetter()) j--
    val token = text.substring(j + 1, i)
    var k = i + 1
    while (k < text.length && text[k] == ' ') k++
    val next = text.getOrNull(k)
    if (token.isEmpty()) {
        return next != null && next.isLetter() && next.isUpperCase() && isOrdinalBefore(text, i, token)
    }
    val folded = foldText(token)
    if (folded in ABBREVIATIONS) return true
    if (folded in CAPITALIZED_ABBREVIATIONS && token[0].isUpperCase()) return true
    if (folded in NUMBER_ABBREVIATIONS && next?.isDigit() == true) return true
    val nextUpper = next != null && next.isLetter() && next.isUpperCase()
    // Sıra sayısı: "1. Dünya Savaşı", "II. Abdülhamid", "XIV. Louis". Türkçede
    // büyük harfli kelimeden önce sayıdan sonra gelen nokta sıra sayısının
    // noktası; eskiden cümle bitiyor sayılıyor, üçlü dokunuş ve kart bağlamı
    // "Dünya Savaşı'nda…"dan başlıyordu. "Bölüm 2. Sonra", "Ek II. Sonra"
    // gibi etiket adından sonra gelen sayı sıra sayısı değil; dört haneli
    // sayı da (yıl: "Yıl 1990. Sonra") cümleyi bitirebiliyor.
    if (nextUpper && isOrdinalBefore(text, i, token)) return true
    // Ardından küçük harfle devam ediyorsa cümle bitmemiş ("vb. şeyler").
    if (next != null && next.isLetter() && next.isLowerCase()) return true
    // Tek büyük harf büyük harfli bir ad önünde baş harf: "A. Tversky",
    // "John F. Kennedy", "Ali B. Yılmaz". Yalnız etiket adından sonra
    // ("Plan B. Sonra", "Ek A. Bitti") harf bir seçenek adı, cümle bitebilir.
    // Eskiden cümlenin ilk kelimesinden sonraki harf de cümle sonu sayılıyor,
    // "John F. Kennedy was shot." üçlü dokunuşta "Kennedy was shot." oluyordu.
    if (token.length == 1 && token[0].isUpperCase() && nextUpper) {
        // Tek harfli Roma rakamı sıra sayısıyla anılan addan önce sıra sayısı:
        // "Dedem I. Dünya Savaşı'nda". Baş harf kuralı artık önünde ad
        // istediği için bu ayrıca tutuluyor.
        if (romanValue(token) != null && isOrdinalNoun(foldText(wordAt(text, k)))) {
            return previousWord(text, j)?.let { foldText(it) } !in LABEL_NOUNS
        }
        return isInitial(text, j, k, token)
    }
    return false
}

/**
 * Tek büyük harf + nokta + büyük harfli kelime baş harf mi ("John F. Kennedy",
 * "A. Tversky ve D. Kahneman"). Notta ya da seçenekte harf cümleyi bitirir:
 * "He got an A. Then", "Plan B. Sonra", "Vitamin C. Bitti". Eskiden her büyük
 * harfli kelimeden önceki tek harf baş harf sayılıyor, cümleler birleşiyordu.
 * Ayırt eden: ardından gelen kelime sık bir cümle başı değil, önünde etiket
 * adı ya da tanımlık ("an A", "bir B") yok.
 */
private fun isInitial(text: String, beforeLetter: Int, nextStart: Int, letter: String): Boolean {
    // Tek "I" İngilizcede zamir ya da rakam ("So did I.", "World War I."); baş
    // harf olarak nadir, cümle sonu olarak sık.
    if (letter == "I") return false
    if (isSentenceStarter(foldText(wordAt(text, nextStart)))) return false
    val raw = previousWord(text, beforeLetter) ?: return true
    val previous = foldText(raw)
    if (previous in LABEL_NOUNS || previous in ARTICLES) return false
    // Baş harften önce ya bir ad ("John F. Kennedy") ya da adları bağlayan
    // bir kelime ("Tversky ve D. Kahneman") durur. Küçük harfli başka bir
    // kelimeden sonra ("The answer is B.", "My grade was A.") harf bir cevap
    // ya da not: eskiden ardındaki cümleyle birleşiyordu.
    return raw[0].isUpperCase() || previous in NAME_JOINERS
}

/** İki adı bağlayan kelimeler: ardından gelen tek harf yine baş harf olabilir. */
private val NAME_JOINERS = setOf("ve", "ile", "veya", "and", "or", "by")

/** [start]'tan başlayan harf dizisi (kelimenin ilk harfi). */
private fun wordAt(text: String, start: Int): String {
    var e = start
    while (e < text.length && text[e].isLetter()) e++
    return text.substring(start, e)
}

/** Ardından tek harf gelince o harfin not ya da ad olduğunu gösteren tanımlıklar. */
private val ARTICLES = setOf("a", "an", "the", "bir")

/**
 * Cümlenin en sık başladığı kelimeler: sıra sayısından, Roma rakamından ya da
 * baş harften sonra gelirse o nokta büyük olasılıkla cümlenin sonu.
 */
private val SENTENCE_STARTERS = setOf(
    "the", "then", "this", "that", "these", "those", "there", "it", "he", "she", "we", "they", "ı", "i",
    "you", "but", "and", "so", "a", "an", "in", "on", "at", "after", "before", "when", "while", "if",
    "my", "his", "her", "our", "their", "nothing", "no", "yes", "now", "later", "finally", "however",
    "also", "what", "why", "how", "where", "who", "everyone", "nobody",
    "sonra", "bu", "şu", "o", "ben", "sen", "biz", "siz", "onlar", "ama", "fakat", "ve", "ancak",
    "çünkü", "ardından", "daha", "şimdi", "bitti", "hemen", "yine", "ertesi", "her", "hiç", "evet",
    "hayır", "peki", "oysa", "bunu", "bunun", "onu", "onun", "ne", "neden", "nasıl", "herkes", "kimse",
)

/**
 * Katlanmış [word] sık bir cümle başı mı. Katlama baştaki "I"yı olduğu gibi
 * bıraktığı için "It", "In", "If" listedeki yazımıyla eşleşmiyor, cümle
 * öncekine yapışıyordu.
 */
private fun isSentenceStarter(word: String): Boolean = word.replace('I', 'i') in SENTENCE_STARTERS

/**
 * Ardından numara ya da tek harf gelen etiket adları ("Plan B", "Bölüm 2",
 * "Ek II", "Şekil 3"): oradaki nokta sıra sayısının ya da baş harfin değil,
 * cümlenin noktası olabilir.
 */
private val LABEL_NOUNS = setOf(
    "plan", "ek", "şekil", "tablo", "bölüm", "kısım", "madde", "sayfa", "tip", "grup", "blok",
    "kat", "sınıf", "model", "seçenek", "kapı", "salon", "oda", "hat", "numara", "vitamin", "adım",
    "chapter", "page", "part", "section", "figure", "table", "appendix", "option", "type", "class",
    "step", "room", "gate", "level", "grade", "vol",
)

/** [end]'den (dahil) geriye boşluk atlanınca biten kelime; yoksa null. */
private fun previousWord(text: String, end: Int): String? {
    var p = end
    while (p >= 0 && text[p] == ' ') p--
    if (p < 0 || !text[p].isLetter()) return null
    var w = p
    while (w > 0 && text[w - 1].isLetter()) w--
    return text.substring(w, p + 1)
}

/**
 * [i]'deki noktanın önü bir sıra sayısı mı ("1. Dünya Savaşı", "II. Abdülhamid",
 * "XIV. Louis"); önünde etiket adı yok.
 *
 * Kural bilerek dar: geniş tutulunca gerçek cümle sonları birleşiyordu
 * ("She was 25. He was 30.", "sonra 90. Ertesi gün", "I bought a CD. Then",
 * "World War II. Peace came."). Sayı yalnız ardından sıra sayısıyla anılan
 * bir ad gelince (Dünya, Bölüm, Sınıf, Yüzyıl…) sıra sayısı. Roma rakamı
 * gerçekten Roma rakamıysa (II–XXX; "CD", "DC", "MIX" değil), ardındaki
 * kelime sık bir cümle başı değilse ve rakam bir adın sonunda durmuyorsa
 * ("World War II." gibi İngilizce sondaki rakam cümleyi bitirebilir):
 * önünde cümle başı, küçük harfli kelime ya da unvan ("Sultan II. Mehmed").
 * Tek harfli Roma rakamı ("V.") baş harf kuralına bırakılıyor.
 */
private fun isOrdinalBefore(text: String, i: Int, letters: String): Boolean {
    var k = i + 1
    while (k < text.length && text[k] == ' ') k++
    val next = foldText(wordAt(text, k))
    val start: Int
    if (letters.isEmpty()) {
        var d = i - 1
        while (d >= 0 && text[d].isDigit()) d--
        val digits = i - 1 - d
        if (digits !in 1..3) return false
        val before = text.getOrNull(d)
        if (before != null && !(before == ' ' || before == '\n' || before in OPEN_TO_CLOSE || before in SYMMETRIC)) return false
        if (!isOrdinalNoun(next)) return false
        start = d
    } else {
        val value = romanValue(letters) ?: return false
        if (letters.length < 2 || value > 30) return false
        start = i - letters.length - 1
        val before = text.getOrNull(start)
        if (before != null && before.isLetterOrDigit()) return false
        if (isSentenceStarter(next)) return false
        val previous = previousWordStart(text, start)
        if (previous != null) {
            val word = text.substring(previous, wordAt(text, previous).length + previous)
            val folded = foldText(word)
            val capitalised = word[0].isUpperCase()
            val firstOfSentence = sentenceStartBefore(text, previous - 1)
            if (capitalised && !firstOfSentence && folded !in ROMAN_TITLES) return false
            // Tanımlıktan sonra harf dizisi kısaltma ya da ad: "an IV", "a CD".
            if (folded in ARTICLES) return false
        }
    }
    return previousWord(text, start)?.let { foldText(it) } !in LABEL_NOUNS
}

/** [end]'den (dahil) geriye boşluk atlanınca biten kelimenin başı; yoksa null. */
private fun previousWordStart(text: String, end: Int): Int? {
    var p = end
    while (p >= 0 && text[p] == ' ') p--
    if (p < 0 || !text[p].isLetter()) return null
    while (p > 0 && text[p - 1].isLetter()) p--
    return p
}

/** Geçerli bir Roma rakamının değeri ("XIV" → 14); değilse null ("IIII", "CD" de geçerli: 400). */
internal fun romanValue(letters: String): Int? {
    if (letters.isEmpty()) return null
    val values = letters.map {
        when (it) {
            'I' -> 1; 'V' -> 5; 'X' -> 10; 'L' -> 50; 'C' -> 100; 'D' -> 500; 'M' -> 1000
            else -> return null
        }
    }
    var total = 0
    for (n in values.indices) {
        val v = values[n]
        total += if (n + 1 < values.size && values[n + 1] > v) -v else v
    }
    // Biçimi bozuk yazımlar ("IIII", "VX") Roma rakamı sayılmıyor.
    return total.takeIf { toRoman(it) == letters }
}

private fun toRoman(value: Int): String {
    if (value <= 0) return ""
    val table = listOf(
        1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
        50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
    )
    var rest = value
    return buildString {
        for ((n, s) in table) while (rest >= n) { append(s); rest -= n }
    }
}

/**
 * Sıra sayısından sonra gelen ad ("1. Dünya", "2. Bölüm'de", "3. Sınıfta"):
 * ek almış hâli de sayılıyor. Kısa adlarda ("kat", "lig", "yıl") yalnız
 * kesme işareti ya da bilinen bir ek: "Kate" "kat" değil.
 */
private fun isOrdinalNoun(word: String): Boolean {
    if (word.isEmpty()) return false
    return ORDINAL_NOUNS.any { noun ->
        when {
            word == noun -> true
            !word.startsWith(noun) -> false
            noun.length >= 4 -> true
            else -> word.substring(noun.length) in SHORT_SUFFIXES
        }
    }
}

private val SHORT_SUFFIXES = setOf("ta", "te", "da", "de", "ı", "i", "u", "ü", "ın", "in", "ında", "inde", "ki")

/** Türkçede sıra sayısıyla anılan adlar (katlanmış). */
private val ORDINAL_NOUNS = setOf(
    "dünya", "bölüm", "sınıf", "kat", "madde", "yüzyıl", "asır", "cadde", "sokak", "mahalle", "ordu",
    "lig", "kolordu", "tümen", "alay", "tabur", "tugay", "filo", "fırka", "kısım", "cilt", "baskı",
    "sezon", "hafta", "yıl", "etap", "tur", "ünite", "ders", "kitap", "cumhurbaşkan", "meclis", "dönem",
    "kurultay", "kongre", "olimpiyat", "festival", "sıra", "derece", "nesil", "kuşak", "şube", "daire",
    "blok", "bulvar", "perde", "sahne", "fasıl", "kademe", "basamak", "seviye", "takım", "devre",
    "murat", "mehmet", "mehmed", "selim", "mahmut", "mahmud", "abdülhamid", "abdülhamit", "bayezid", "beyazıt",
)

/** Önünde Roma rakamı (sıra sayısı) duran unvanlar: "Sultan II. Mehmed". */
private val ROMAN_TITLES = setOf(
    "sultan", "kral", "kraliçe", "papa", "padişah", "şah", "çar", "imparator", "imparatoriçe", "prens",
    "prenses", "dük", "han", "hakan",
)

/**
 * [i]'deki işaret cümleyi bitiriyorsa cümlenin bittiği yer (ardından gelen
 * kapanış tırnağı/parantezi dahil), bitirmiyorsa null.
 *
 * Ardından küçük harfle devam eden "?", "!" ve "…" cümleyi bitirmiyor:
 * «“Nereye gidiyorsun?” diye sordu.», «“Gel!” dedi.» ve «Belki… belki de»
 * tek cümle; eskiden üçlü dokunuş "diye sordu"yu tek başına seçiyordu.
 */
private fun sentenceEndAfter(text: String, i: Int): Int? {
    if (i < 0 || i >= text.length) return null
    if (text[i] !in TERMINALS || inWordAt(text, i)) return null
    if (isAbbreviationDot(text, i)) return null
    var j = i + 1
    while (j < text.length && text[j] in TERMINALS) j++
    while (j < text.length && (text[j] in CLOSE_TO_OPEN || text[j] in SYMMETRIC)) j++
    if (j < text.length && !text[j].isWhitespace()) return null
    var k = j
    while (k < text.length && text[k] == ' ') k++
    val next = text.getOrNull(k)
    if (next != null && next.isLetter() && next.isLowerCase()) return null
    return j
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
    fun endAfter(i: Int): Int? = sentenceEndAfter(text, i)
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
        // Kayıtlı yer, metni sonradan kısalmış bir paragrafı gösterebilir (PDF
        // sayfası bir oturum OCR'la, sonrakinde PDFBox'la okundu; kitap yeniden
        // ayrıştırıldı). Sınırlanmazsa boyama sırasında taşan indeks uygulamayı
        // çökertiyor ve o sayfa her açılışta yeniden çöküyordu.
        val s = (if (index == start.para) start.offset else 0).coerceIn(0, length)
        val e = (if (index == end.para) end.offset else length).coerceIn(0, length)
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
    val shown = if (isSingleWord(joined.text, words)) words else punctuate(joined.text, words, acrossParagraphs = from.para != to.para)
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
 * ('I') bırakılıyor ve karşılaştırmada ([sameFolded]) ikisine de uyuyor;
 * bütünü büyük harfli kelimede ise [foldText] onu ı yapıyor.
 */
fun foldChar(c: Char): Char = when {
    c == 'İ' -> 'i'
    c == 'I' || c == 'ı' -> c
    c.isWhitespace() || c == '\u00A0' -> ' '
    else -> c.lowercaseChar()
}

fun foldText(text: String): String {
    val out = CharArray(text.length) { foldChar(text[it]) }
    // Bütünü büyük harfle yazılmış kelimede (en az iki harf) I noktasız ı:
    // Türkçe büyük yazıda i için İ kullanılıyor. «DIŞ» başlığı «diş» kaydına
    // ekleniyor, kart başlığı kutudakinden başka bir kelime oluyordu.
    // Baş harfteki I ("Işık", "In") belirsiz kalıyor. Bedeli: İngilizce büyük
    // harfli "DISH" artık "dish" ile eşleşmiyor (yanlış birleşme yerine ayrı kayıt).
    var i = 0
    while (i < text.length) {
        if (!text[i].isLetter()) { i++; continue }
        var j = i
        while (j < text.length && text[j].isLetter()) j++
        if (j - i >= 2 && (i until j).all { text[it].isUpperCase() }) {
            for (k in i until j) if (text[k] == 'I') out[k] = 'ı'
        }
        i = j
    }
    return String(out)
}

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

/**
 * Kelime listesindeki bir kartın kaydı mı: anahtarları birebir aynı.
 *
 * Kelime modülü kayıtları `equals(ignoreCase)` ve `lowercase()` ile
 * eşleştiriyordu; Türkçede ı/i birleşiyordu: "dış" kartını silmek kitaptaki
 * "diş" işaretini de siliyor, "DIŞ" ile "diş" tek kart oluyordu. Kart listesi
 * kayıtları bu anahtarla tekilleştirdiği için kart işlemleri de aynı anahtara
 * bakıyor; [sameHighlight]'taki "baş harfteki I ikisine de uyar" gevşekliği
 * burada yok, yoksa "Işık" kartı hem "ışık" hem "işık" kaydını silerdi.
 */
fun sameCardKey(a: String, b: String): Boolean = highlightKey(a) == highlightKey(b)

/**
 * Depoda [title]'ın kaydı: önce anahtarı birebir aynı olan, sonra I'yı
 * Türkçe okuyunca (ı) birebir olan, en son [sameHighlight] kuralıyla ilk
 * uyan. Baş harfteki I iki kayda birden uyabiliyor ("Işık" hem "ışık" hem
 * "işık"); hangisine ekleneceği liste sırasına kalmasın.
 */
fun <T> Iterable<T>.findHighlight(title: String, titleOf: (T) -> String): T? {
    val key = highlightKey(title)
    val dotless = key.replace('I', 'ı')
    return firstOrNull { highlightKey(titleOf(it)) == key }
        ?: firstOrNull { highlightKey(titleOf(it)) == dotless }
        ?: firstOrNull { sameHighlight(titleOf(it), title) }
}

/** Renk haritasında [word]'ün kaydı; anahtar birebir değilse [sameHighlight] kuralıyla. */
fun <T> Map<String, T>.markFor(word: String): T? {
    val key = highlightKey(word)
    return this[key] ?: entries.firstOrNull { sameFolded(it.key, key) }?.value
}

// Liste her kurulduğunda her kelime için yeniden derlenmesin.
private val PARAGRAPH_GAP = Regex("\\n[ \\t\\u00A0]*\\n\\s*")

/**
 * Kaydedilmiş bir işaretin arama anahtarı.
 *
 * Renk haritası, kutudaki "şu anki renk" ve boyama aynı anahtarı kullanıyor.
 * Paragraf sınırı ([PARAGRAPH_BREAK]) korunuyor; her parça ayrıca kırpılıyor.
 */
fun highlightKey(title: String): String =
    title.trim()
        .split(PARAGRAPH_GAP)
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
 * en yakın boş geçiş alınıyor, önce aynı paragrafta; bir geçişi tek yer
 * boyuyor. Anahtarı [places]'te olup bu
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
    /** Kendi rengi olan yerler ([placeColorsInChapter]); yoksa kaydın rengi. */
    placeColors: Map<String, Map<DocRange, T>> = emptyMap(),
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
        // Paragrafın dışına taşan uç tam tutmuş sayılmıyor: kırpılmış metin
        // tesadüfen anahtara uysa bile yer artık o paragrafı göstermiyor.
        fun exactAt(place: DocRange) = place.start.para in texts.indices && place.end.para in texts.indices &&
            place.start <= place.end && place.start.offset >= 0 &&
            place.start.offset <= (texts[place.start.para]?.length ?: 0) &&
            place.end.offset <= (texts[place.end.para]?.length ?: 0) &&
            sameFolded(highlightKey(docText(texts, place)), key)
        val distinctPlaces = anchored.distinct()
        val (exactPlaces, drifted) = distinctPlaces.partition(::exactAt)
        val hits = LinkedHashMap<DocRange, DocRange>()
        exactPlaces.forEach { hits[it] = it }
        // Metni değişmiş yerler (kitap yeniden ayrıştırıldı, PDF sayfası başka
        // bir yoldan okunup paragraflara başka bölündü) en yakın geçişe
        // taşınıyor: önce aynı paragraf, sonra yakın paragraflar. Her geçiş
        // tek yere veriliyor; tam tutan yerlerinkiler de dahil. Yoksa iki
        // kayıtlı yer aynı geçişi boyuyor, dokununca biri açılıyor ve
        // "Kaldır" o yeri silse de geçiş ötekiyle boyalı kalıyordu. Eşleme en
        // yakın çiftten başlıyor ki sıradaki ilk yer ötekinin tam yanındaki
        // geçişi kapmasın.
        if (drifted.isNotEmpty()) {
            // Tam tutan yer kayıtta boşlukla da saklanmış olabilir; geçişle
            // birebir aynı olmasa da üstüne binen geçiş onun sayılıyor.
            val taken = ArrayList<DocRange>(exactPlaces)
            fun free(occurrence: DocRange) =
                taken.none { it.start < occurrence.end && occurrence.start < it.end }
            val pairs = drifted.flatMap { place ->
                all.filter { kotlin.math.abs(it.start.para - place.start.para) <= PLACE_DRIFT && free(it) }
                    .map { Triple(place, it, kotlin.math.abs(it.start.para - place.start.para)) }
            }.sortedWith(
                compareBy(
                    { it.third },
                    { kotlin.math.abs(it.second.start.offset - it.first.start.offset) },
                ),
            )
            pairs.forEach { (place, occurrence, _) ->
                if (place in hits || !free(occurrence)) return@forEach
                hits[place] = occurrence
                taken += occurrence
            }
        }
        // Kayıt sırasıyla boyanıyor: eşit uzun işaretlerde sonra gelen üstte.
        distinctPlaces.forEach { place ->
            val hit = hits[place] ?: return@forEach
            val own = placeColors[rawKey]?.get(place) ?: placeColors[key]?.get(place) ?: value
            paint(hit, own, key, place)
        }
    }
    return out.map { list -> list.distinct().sortedByDescending { it.key.length } }
}

/** Kaymış bir yerin aranacağı paragraf uzaklığı. */
private const val PLACE_DRIFT = 8

/**
 * Dokunulan yerdeki işaret: birden çoksa en kısası (üstte boyanan).
 *
 * `getOffsetForPosition` harfin sağ yarısına dokununca bir sonraki konumu
 * veriyor; işaretin son harfinin sağ yarısı boşa düşüyordu ve tek harfli
 * "o" işaretinin yarısı hiçbir şey açmıyordu. İçine düşen işaret yoksa
 * hemen sonunda biten işaret alınıyor (seçimin üstüne dokunma da öyle).
 */
fun <T> markAt(spans: List<MarkSpan<T>>, offset: Int): MarkSpan<T>? =
    topmostShortest(spans.filter { offset in it.range })
        ?: topmostShortest(spans.filter { offset == it.range.last + 1 })

/**
 * Tek dokunuşta açılacak işaret: parmağın gerçekten üstünde durduğu harfe
 * ([char]) bakılarak; birden çok işaret o harfi kapsıyorsa üstte boyanan
 * (en kısa, eşitlerde sonra boyanan).
 *
 * [markAt] imleç konumuna bakıyor ve harfin sağ yarısı bir sonraki konumu
 * veriyor: yan yana iki işaretin ilkinin son harfine dokununca ikincisi,
 * satırın sonundaki boşluğa dokununca satırı bitiren işaret açılıyordu.
 * Harf bilinmiyorsa (satırın dışı) işaret yok: dokunuş çubukları açıp
 * kapatıyor.
 */
fun <T> markAtTap(spans: List<MarkSpan<T>>, char: Int?): MarkSpan<T>? =
    char?.let { c -> topmostShortest(spans.filter { c in it.range }) }

/**
 * [chars] parmağın altındaki ve yakınındaki harfler, yakından uzağa
 * (`charsUnder`): işaretli ilk harfin işareti. Tam altındaki harf işaretliyse
 * o açılıyor; değilse (tek harflik işaretin yanındaki boşluk) parmağa yakın
 * işaretli harf. Hiçbiri işaretli değilse null: dokunuş çubukları açıp kapatır.
 */
fun <T> markAtTap(spans: List<MarkSpan<T>>, chars: List<Int>): MarkSpan<T>? {
    chars.forEach { c -> markAtTap(spans, c)?.let { return it } }
    return null
}

/**
 * En kısa işaret; eşit uzunluktakilerden listede sonraki. Boyama listedeki
 * sırayla ekleniyor, sonraki üstte görünüyor; eskiden ilki (alttaki) seçilip
 * kesişen iki eşit uzun işarette görünen renk yerine alttaki açılıyordu.
 */
private fun <T> topmostShortest(spans: List<MarkSpan<T>>): MarkSpan<T>? {
    val shortest = spans.minOfOrNull { it.key.length } ?: return null
    return spans.last { it.key.length == shortest }
}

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
    /** Yerin kendi rengi (ham yerden, [HighlightRef.placeColor]); yoksa kaydın rengi. */
    placeColor: (String) -> T? = { null },
): T? {
    val value = colors.markFor(word) ?: return null
    if (place == null) return value
    val stored = places.markFor(word).orEmpty()
    if (stored.isEmpty()) return value
    val body = HighlightRef.placeBody(place)
    val raw = stored.firstOrNull { HighlightRef.placeBody(it) == body } ?: return null
    return placeColor(raw) ?: value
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
    // Yerin kendi rengi ekli olabilir ("…@BLUE", HighlightRef.placeColor).
    val bare = HighlightRef.placeBody(raw)
    val chapter = bare.substringBefore(':', "").toIntOrNull() ?: return null
    val body = bare.substringAfter(':')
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
        raws.mapNotNull(::decodePlace).filter { it.first == chapter }.map { it.second }.distinct()
    }

/**
 * Kendi rengi olan yerler: anahtar → (yer → renk). Eki olmayan yer haritada
 * yok; o yer kaydın rengiyle boyanıyor. Aynı metin iki yerde iki renkle
 * işaretlenebilsin diye ([HighlightRef.placeColor]).
 */
fun placeColorsInChapter(byKey: Map<String, List<String>>, chapter: Int): Map<String, Map<DocRange, HighlightColor>> =
    byKey.mapValues { (_, raws) ->
        raws.mapNotNull { raw ->
            val color = HighlightRef.placeColor(raw) ?: return@mapNotNull null
            val (ch, range) = decodePlace(raw) ?: return@mapNotNull null
            if (ch == chapter) range to color else null
        }.toMap()
    }.filterValues { it.isNotEmpty() }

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

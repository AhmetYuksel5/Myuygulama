package com.ahmety.uygulama.feature.subtitles

/** Altyazıdan çıkarılan bir kelime ve filmde geçtiği cümle. */
data class SubtitleWord(
    val word: String,
    val count: Int,
    /** Filmde ilk geçtiği replik; kelime kartında bağlam olarak duruyor. */
    val context: String,
)

/** Listeye önerilen bir kelime; kaydedilince maviye gidiyor. */
data class SubtitlePick(
    val text: String,
    val context: String,
    val count: Int,
)

/**
 * SRT çözümleme ve kelime çıkarma.
 *
 * SRT biçimi: sıra numarası, zaman satırı, bir ya da birkaç metin satırı,
 * boş satır. Bize yalnızca metin satırları gerekiyor.
 */
object SubtitleText {

    // Burada Regex kullanmıyoruz. Bu sınıfa erişince "Beklenmedik hata:
    // ...SubtitleText" alıyorduk; sebebi kesin olarak bilinmiyor ama nesne
    // kurulurken yapılan iş ne kadar azsa o kadar iyi. Elle yazılan
    // tarayıcılar hem daha hızlı hem de tek tek denenebiliyor.

    /**
     * Zaman satırı: "00:01:02,500 --> 00:01:04,000".
     *
     * Yalnızca oka bakmak yetmiyor: replikte de ok geçebiliyor
     * ("The pointer --> north"). Rakam ve iki nokta da arıyoruz.
     */
    private fun isTimeLine(line: String): Boolean {
        val arrow = line.indexOf("-->")
        if (arrow < 0) return false
        val before = line.take(arrow)
        return before.contains(':') && before.any(Char::isDigit)
    }

    /**
     * `<i>`, `{\an8}` gibi biçim etiketlerini atar.
     *
     * Yalnızca kapanışı olan etiketi atıyoruz. Kapanmayan bir işareti etiket
     * saymak "It's 5 < 10, believe me." satırının yarısını yutuyordu.
     */
    private fun stripTags(line: String): String {
        if (!line.contains('<') && !line.contains('{')) return line
        val out = StringBuilder(line.length)
        var index = 0
        while (index < line.length) {
            val char = line[index]
            val closing = when (char) {
                '<' -> '>'
                '{' -> '}'
                else -> null
            }
            val end = closing?.let { line.indexOf(it, index + 1) } ?: -1
            if (end >= 0) {
                index = end + 1
            } else {
                out.append(char)
                index++
            }
        }
        return out.toString()
    }

    /**
     * Etiketleri atar ama italiği bırakır.
     *
     * Okuma ekranı için: `<i>` altyazıda "bu ses sahnede değil" demek —
     * dış ses, telefondaki karşı taraf, radyo. Okurken bilinmesi gereken
     * bir şey, dolayısıyla metinde kalıyor ve okuyucu onu eğik yazıya
     * çeviriyor. `<b>`, `<font …>` ve `{…}` ise yalnızca biçim; gidiyorlar.
     */
    internal fun stripTagsExceptItalic(line: String): String {
        if (!line.contains('<') && !line.contains('{')) return line
        val out = StringBuilder(line.length)
        var index = 0
        while (index < line.length) {
            val char = line[index]
            val closing = when (char) {
                '<' -> '>'
                '{' -> '}'
                else -> null
            }
            val end = closing?.let { line.indexOf(it, index + 1) } ?: -1
            if (end < 0) {
                out.append(char)
                index++
                continue
            }
            val tag = line.substring(index, end + 1)
            if (tag.equals("<i>", ignoreCase = true) || tag.equals("</i>", ignoreCase = true)) {
                out.append(tag.lowercase())
            }
            index = end + 1
        }
        return out.toString()
    }

    /**
     * Satırdaki kelimeler. Harfle başlayan, harf/kesme/tire ile süren
     * diziler. Rakam ve noktalama kelime değil.
     */
    fun tokensOf(line: String): List<String> {
        val found = ArrayList<String>()
        var index = 0
        while (index < line.length) {
            if (!line[index].isWordLetter()) {
                index++
                continue
            }
            val start = index
            while (index < line.length &&
                (line[index].isWordLetter() || line[index] == '\'' || line[index] == '-')
            ) {
                index++
            }
            found.add(line.substring(start, index))
        }
        return found
    }

    /**
     * Kelime harfi. Her alfabenin harfi (Almancanın ü/ß'si, Kiril, Yunan)
     * ve Arap alfabesinin harekeleri; eskiden yalnız a-z vardı ve "Mädchen"
     * iki parçaya bölünüyordu.
     */
    private fun Char.isWordLetter(): Boolean = isLetter() || ArabicText.isArabicLetter(this)

    /** Altyazıdaki konuşma satırları, sırayla. */
    fun lines(srt: String): List<String> = srt
        .replace("\r\n", "\n")
        .split("\n")
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .filterNot { it.all { char -> char.isDigit() } }
        .filterNot { isTimeLine(it) }
        .map { stripTags(it).replace("- ", "").trim() }
        .filter { it.isNotEmpty() }
        .toList()

    /**
     * Filmdeki kelimeler ve ilk geçtikleri replik.
     *
     * Kelimeler küçük harfe indiriliyor; kesme işaretli kısaltmalar
     * ("don't", "we're") ayıklanıyor çünkü sözlükte karşılıkları yok.
     */
    fun words(srt: String): List<SubtitleWord> {
        val counts = LinkedHashMap<String, Int>()
        val contexts = HashMap<String, String>()
        // Bağlam olarak tek satır yerine komşularıyla birlikte veriyoruz:
        // altyazı satırları cümlenin ortasından bölünüyor.
        val all = lines(srt)
        all.forEachIndexed { index, line ->
            val sentence = listOfNotNull(
                all.getOrNull(index - 1),
                line,
                all.getOrNull(index + 1),
            ).joinToString(" ")
            tokensOf(line).forEach { raw ->
                if (raw.contains('\'')) return@forEach
                // Arapça harekeli/harekesiz aynı kelime iki ayrı satır
                // olmasın diye yazım sadeleştiriliyor; Latin harflerinde
                // karşılığı küçük harfe indirmek.
                val word = if (ArabicText.isArabic(raw)) {
                    ArabicText.normalize(raw)
                } else {
                    raw.lowercase().trim('-')
                }
                if (word.length < 3) return@forEach
                counts[word] = (counts[word] ?: 0) + 1
                contexts.putIfAbsent(word, sentence)
            }
        }
        return counts.map { (word, count) ->
            SubtitleWord(word = word, count = count, context = contexts[word].orEmpty())
        }
    }

    /**
     * Altyazının okunabilir hâli: her replik ayrı bir paragraf.
     *
     * Okuma ekranı için cümle birleştirme yanlış birim: Arapça altyazılarda
     * nokta çoğu zaman hiç yok, o yüzden metin iki yüz karakterlik bloklara
     * dönüşüyor ve ekranda tek bir duvar gibi duruyor. Repliğin kendisi
     * zaten doğru birim — filmi izlerken ekranda gördüğün parça o.
     *
     * Repliğin **içine dokunmuyoruz**. Eskiden satırları boşlukla birleştirip
     * baştaki tireleri de siliyorduk; sonuç, iki kişinin karşılıklı
     * konuşmasının tek bir cümleye dönüşmesiydi ve kimin konuştuğu
     * anlaşılmıyordu. Altyazının kendi biçimi zaten bu bilgiyi taşıyor:
     * satır sonu ayrı satır demek, baştaki tire "burada başkası konuşuyor"
     * demek, italik ise sesin sahnede olmadığını (dış ses, telefon, radyo)
     * söylüyor. Üçü de olduğu gibi kalıyor.
     *
     * Atılan tek şey sıra numaraları ve zaman damgaları — okurken işe
     * yaramıyorlar. İtalik dışındaki etiketler de gidiyor; onlar biçimlendirme
     * artığı, anlam taşımıyorlar.
     */
    fun cues(srt: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            val text = current.toString().trim()
            if (text.isNotEmpty()) out += text
            current.clear()
        }

        val lines = srt.replace("\r\n", "\n").split("\n").map { it.trim() }

        // Yalnız rakamdan oluşan satır ancak zaman satırının hemen önündeyse
        // sıra numarası; değilse replik ("3", "2", "1" diye sayan biri).
        fun isCueNumber(index: Int): Boolean {
            if (!lines[index].all { it.isDigit() }) return false
            for (next in index + 1 until lines.size) {
                if (lines[next].isNotEmpty()) return isTimeLine(lines[next])
            }
            return false
        }

        lines.forEachIndexed { index, line ->
            when {
                line.isEmpty() -> flush()
                // Zaman satırı yeni repliğin başı; sıra numarası da öyle.
                isTimeLine(line) -> flush()
                isCueNumber(index) -> flush()
                else -> {
                    val text = stripTagsExceptItalic(line).trim()
                    if (text.isNotEmpty()) {
                        // Satır sonu korunuyor: repliğin ikinci satırı
                        // çoğu zaman ikinci kişinin repliği.
                        if (current.isNotEmpty()) current.append('\n')
                        current.append(text)
                    }
                }
            }
        }
        flush()
        return out
    }

    /**
     * Filmdeki özel adlar.
     *
     * "Janice" bilinmeyen bir kelime değil, bir kişi. Altyazıda özel ad her
     * geçtiğinde büyük harfle başlıyor ve hiçbir zaman küçük harfle
     * geçmiyor; sıradan kelimeler ise satır başında büyük, satır ortasında
     * küçük görünüyor. Ayrım buradan çıkıyor. Yalnız satır başında görülen
     * kelimeye karar veremiyoruz, onu özel ad saymıyoruz.
     */
    fun properNouns(srt: String): Set<String> {
        val capitalized = HashMap<String, Int>()
        val lowercase = HashMap<String, Int>()
        val midSentence = HashMap<String, Int>()

        lines(srt).forEach { line ->
            tokensOf(line).forEachIndexed { index, raw ->
                val key = raw.lowercase()
                if (raw.first().isUpperCase()) {
                    capitalized[key] = (capitalized[key] ?: 0) + 1
                    if (index > 0) midSentence[key] = (midSentence[key] ?: 0) + 1
                } else {
                    lowercase[key] = (lowercase[key] ?: 0) + 1
                }
            }
        }

        return capitalized.keys
            .filter { lowercase[it] == null }
            .filter { (midSentence[it] ?: 0) > 0 }
            .toSet()
    }

    /**
     * Listeye girecek kelimeler.
     *
     * Zorluk eşiği yok: bir kelimenin sıklık listesindeki yeri onu senin
     * için bilinmeyen yapmıyordu, eşik hem bildiğin kelimeleri sokuyor hem
     * bilmediklerini atıyordu. Elenen yalnız kelime olmayanlar: özel adlar
     * (film karakterinin adını öğrenmek kelime öğrenmek değil) ve zaten
     * kaydettiklerin. Sıra filmde kaç kez geçtiğine göre — en çok duyacağın
     * önce; eşitlerde filmdeki ilk geçiş sırası kalıyor.
     *
     * [ranks] yalnız Arapça için: orada özel adı büyük harften ayırt
     * edemiyoruz, yerine sıklık listesinde hiç geçmeyen yazımı ad (ya da
     * yazım hatası) sayıyoruz.
     */
    fun selectWords(
        words: List<SubtitleWord>,
        ranks: Map<String, Int>,
        properNouns: Set<String>,
        alreadySeen: Set<String>,
        limit: Int,
    ): List<SubtitlePick> = words
        .asSequence()
        .filter { it.word !in properNouns }
        .filter { it.word !in alreadySeen }
        .filter { it.word.length >= 3 }
        .filter { !ArabicText.isArabic(it.word) || WordRank.rankOf(it.word, ranks) != null }
        .sortedByDescending { it.count }
        .take(limit)
        .map { SubtitlePick(text = it.word, context = it.context, count = it.count) }
        .toList()
}

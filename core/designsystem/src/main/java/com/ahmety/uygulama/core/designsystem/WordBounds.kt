package com.ahmety.uygulama.core.designsystem

/**
 * Kelime sınırları: seçim hiçbir yolda bir kelimeyi ortasından kesmesin.
 *
 * Kullanıcı "karşılaştırırken saatlik kişi sayısına bakın" seçti, kutuya
 * "rırken saatlik kişi sayısına ba" geldi. Kitap ve PDF okuyucusu seçimi
 * farklı yollardan kuruyor; son adımda hepsi buradaki kurala uğruyor.
 * Saf fonksiyonlar: birim testinde denenebilsinler diye Compose'a bağlı değil.
 */

/**
 * Kelimenin gövdesi: harf, rakam ya da birleşen işaret.
 *
 * Birleşen işaretler (U+0327 çengel, U+0308 iki nokta, Arapça harekeler)
 * harf sayılmıyordu: "ş" ayrık yazılmış bir metinde ("s" + U+0327) kelime
 * o noktada bölünüyor, harekeli Arapçada her harekede kopuyordu.
 */
fun isWordCore(c: Char): Boolean = c.isLetterOrDigit() || when (Character.getType(c).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

/**
 * Kelimenin içinde geçebilen her şey: gövde + kesme işaretleri + tire.
 * "Ahmet'in", "Ahmet’in", "e-posta" tek kelime.
 */
fun isWordChar(c: Char): Boolean = isWordCore(c) || c == '\'' || c == '’' || c == '-'

/**
 * Yazının harflerinin çoğu sağdan sola mı (Arapça, İbranice). Tek harfe
 * bakılmıyor: içinde bir Arapça kelime geçen Türkçe satır da ters diziliyordu.
 */
fun isMostlyRightToLeft(text: String): Boolean {
    var rtl = 0
    var other = 0
    for (c in text) {
        if (!c.isLetter()) continue
        when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
            else -> other++
        }
    }
    return rtl > other
}

/**
 * [start, end) aralığını iki uçta da kelime sınırına genişletir ve
 * kenardaki boşluğu atar.
 *
 * Uç bir kelimenin ortasındaysa (solunda da sağında da kelime harfi
 * varsa) kelimenin başına / sonuna kadar uzatılıyor; zaten sınırdaysa
 * dokunulmuyor. Böylece hangi yoldan gelirse gelsin yarım kelime çıkmıyor.
 */
fun expandToWords(text: String, start: Int, end: Int): IntRange {
    if (text.isEmpty()) return IntRange.EMPTY
    var s = minOf(start, end).coerceIn(0, text.length)
    var e = maxOf(start, end).coerceIn(0, text.length)
    while (s > 0 && s < text.length && isWordChar(text[s - 1]) && isWordChar(text[s])) s--
    while (e > 0 && e < text.length && isWordChar(text[e - 1]) && isWordChar(text[e])) e++
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return s until e
}

/**
 * Kesik bir seçim metnini, aynı sayfanın düz metnine bakarak tamamlar.
 *
 * PDF'te seçim sayfadaki iki noktadan kuruluyor ve platform harf harf
 * seçiyor; uçlar kelimenin ortasına düşebiliyor. Seçilen parça sayfa
 * metninde tek bir yerde geçiyorsa o yerden kelime sınırlarına
 * genişletiliyor. Birden çok yerde geçiyorsa hangisi olduğu bilinemez,
 * null dönüyor (çağıran [completeCutWords]'e düşer). Boşluk farkları
 * (satır sonu, çift boşluk) eşleşmeyi bozmasın diye ikisi de tek boşluğa
 * indiriliyor.
 */
fun snapToPageWords(selected: String, pageText: String): String? {
    val needle = selected.replace(Regex("\\s+"), " ").trim()
    if (needle.isEmpty()) return null
    val page = pageText.replace(Regex("\\s+"), " ")
    val first = page.indexOf(needle)
    if (first < 0 || page.indexOf(needle, first + 1) >= 0) return null
    // Kitaptaki kuralın aynısı: tam kelimeler ve dengeli tırnak/parantez.
    // Yalnız kelimeye genişletmek «sosyal priming” (… değiştirmesi)» gibi
    // açılışı düşmüş, kapanışı kalmış metin veriyordu.
    val range = snapSelection(page, first, first + needle.length)
    return if (range.isEmpty()) null else page.substring(range.first, range.last + 1)
}

/**
 * Kesik seçimi, uçlarındaki kelimelerin tamamını bilerek tamamlar.
 *
 * [edgeWords]: seçimin iki ucundaki noktada duran kelimeler (sırası
 * önemsiz; geriye doğru sürüklenince baştaki uç sondakidir). Seçimin ilk
 * parçası bunlardan birinin sonu ise eksik baş eklenir, son parçası
 * birinin başı ise eksik son eklenir; tek parçalık bir seçim kelimenin
 * ortasındaysa kelimenin tamamı alınır.
 */
fun completeCutWords(selected: String, edgeWords: List<String>): String {
    var text = selected.trim()
    if (text.isEmpty()) return text
    val words = edgeWords
        .map { word -> word.trim().trim { !isWordChar(it) || it == '-' } }
        .filter { it.isNotEmpty() }
    if (words.isEmpty()) return text

    if (text.all(::isWordChar)) {
        // Tek parça: kelimenin ortasından bir dilim olabilir.
        words.firstOrNull { it.length > text.length && it.contains(text) }?.let { return it }
    }
    if (isWordChar(text.first())) {
        val head = text.takeWhile(::isWordChar)
        words.filter { it.length > head.length && it.endsWith(head) }
            .maxByOrNull { it.length }
            ?.let { text = it.dropLast(head.length) + text }
    }
    if (isWordChar(text.last())) {
        val tail = text.takeLastWhile(::isWordChar)
        words.filter { it.length > tail.length && it.startsWith(tail) }
            .maxByOrNull { it.length }
            ?.let { text += it.drop(tail.length) }
    }
    return text
}

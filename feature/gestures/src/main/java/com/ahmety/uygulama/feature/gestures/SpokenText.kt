package com.ahmety.uygulama.feature.gestures

/** Yazıya çevrilen konuşmanın son düzeltmesi; Android'e bağlı değil, bilgisayarda sınanıyor. */
internal object SpokenText {
    /** Bu kadar kelimeden kısa söz cümle sayılmıyor. */
    private const val SENTENCE_WORDS = 4

    /** Noktası yazımın parçası olan kısaltmalar. */
    private val ABBREVIATIONS = setOf("vb", "vs", "vd", "dr", "av", "prof", "doç", "sok", "cad", "mah", "apt", "no", "tel", "şti", "ltd")
    private val SPACE = Regex("\\s+")

    /**
     * Model tek kelimenin bile sonuna nokta koyuyordu (kullanıcı 2026-12-23): dört kelimeden kısa
     * sözde sondaki nokta siliniyor. Soru ve ünlem işareti anlam taşıdığı için kalıyor.
     */
    fun tidy(raw: String): String {
        val text = raw.trim()
        val words = text.split(SPACE)
        if (words.size >= SENTENCE_WORDS || !(text.endsWith('.') || text.endsWith('…'))) return text
        val last = words.last().trimEnd('.', '…')
        // "A.Ş.", "T.C." gibi içinde de nokta olanlar kısaltma.
        if ('.' in last || last.lowercase(java.util.Locale.forLanguageTag("tr")) in ABBREVIATIONS) return text
        return text.trimEnd('.', '…').trimEnd().ifEmpty { text }
    }
}

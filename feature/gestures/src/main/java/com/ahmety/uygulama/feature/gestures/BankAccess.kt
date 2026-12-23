package com.ahmety.uygulama.feature.gestures

import java.util.Locale

/**
 * Banka ve ödeme uygulamalarını tanıma ve para kilidi.
 *
 * Ekran ajanı bu uygulamalarda hiç çalışmıyor (kullanıcı 2026-12-10); açacak bir ayar yok.
 * Para kilidi, düğmenin telefonun kendisinden okunan yazısına bakıyor.
 */
object BankAccess {

    /** Paket adı banka ya da ödeme uygulamasına benziyor mu (Ekrana sor ile aynı kural). */
    fun isBankLike(pkg: String): Boolean = ScreenAsk.isSensitive(pkg)

    private val TR = Locale.forLanguageTag("tr")

    // Para çıkaran ya da işlemi bitiren düğmelerin kelimeleri. Geniş tutuldu:
    // yanlışlıkla kilitlenen bir menü düğmesine kullanıcı kendisi basar, ama
    // kaçırılan bir onay düğmesi geri alınamaz.
    private val MONEY_PHRASES = listOf(
        "onay", "gönder", "satın al", "tamamla", "transfer et", "havale yap", "eft yap",
        "fast yap", "virman", "işlemi bitir", "ödemeyi", "ödeme yap", "öde ", "kabul et", "bağış",
        "para yatır", "para çek", "hemen al", "confirm", "approve", "submit",
    ).map(::fold)

    // Yalnız tek başına kelime olarak: "aktar" ya da "al" kelimenin içinde aransa menüler de kilitlenirdi.
    private val MONEY_WORDS = listOf(
        "öde", "ödeyin", "onayla", "gönder", "tamam", "evet", "devam et", "aktar", "yatır", "al", "sat",
        "send", "pay", "buy", "sell", "ok", "yes", "continue",
    ).map(::fold).toSet()

    // Yalnız düğmenin tüm yazısı buysa: "Para Transferi" ve "Transferler" menüdür, ajan oraya girebilmeli.
    private val MONEY_LABELS = setOf("transfer")

    /** Küçük harf ve noktasız ı yerine i: "CONFIRM" Türkçe kuralla "confırm" oluyor ve tanınmıyordu. */
    private fun fold(text: String): String = text.lowercase(TR).replace('ı', 'i')

    /**
     * Bu yazıyı taşıyan düğmeye ajan basmamalı mı. Yazısız düğme de kilitli:
     * bir onay simgesi olabilir; geri dönmek için ajan zaten "geri" hareketini
     * kullanabiliyor.
     */
    fun isMoneyButton(label: String?): Boolean {
        val text = fold(label?.trim().orEmpty())
        if (text.isEmpty()) return true
        val padded = "$text "
        if (MONEY_PHRASES.any { padded.contains(it) }) return true
        return text.split(Regex("[^\\p{L}]+")).any { it in MONEY_WORDS } ||
            text in MONEY_WORDS || text in MONEY_LABELS
    }
}

package com.ahmety.uygulama.feature.gestures

import java.util.Locale

/** Üstteki arama kartı ile bizim düğmelerdeki adın kararları; Android'e bağlı değil, bilgisayarda sınanıyor. */
internal object CallerCard {
    enum class TopStep { SWIPE, SHOW_NAME, HIDE_NAME, WAIT }

    /**
     * Üstteki kart için sıradaki iş. [found]: şu an görünüyor; [swipes]: bu aramada kaç kez
     * kaldırılmaya çalışıldı; [quietTicks]: son kaydırmadan ya da kartın son görülmesinden beri
     * geçen bakış sayısı. Kart hiç görülmediyse gecikmeli gelebilir diye biraz daha bekleniyor.
     */
    fun topStep(found: Boolean, swipes: Int, quietTicks: Int): TopStep = when {
        // Kart kaydırmadan sonra bir an daha ekranda; hemen ardından ikinci kaydırma yapılmasın.
        found && swipes in 1 until MAX_TOP_SWIPES && quietTicks < 2 -> TopStep.WAIT
        found && swipes < MAX_TOP_SWIPES -> TopStep.SWIPE
        found -> TopStep.HIDE_NAME
        quietTicks >= (if (swipes > 0) 1 else 4) -> TopStep.SHOW_NAME
        else -> TopStep.WAIT
    }

    /** Üst satır ad (yoksa numara), alt satır numara. [label] bildirimin başlığı; "Gelen arama" ad değil. */
    fun callerLines(label: String?, name: String?, number: String?): Pair<String, String> {
        val title = label?.trim()?.takeIf { l -> l.isNotEmpty() && INCOMING_WORDS.none { l.lowercase(TR).contains(it) } }
        val digits = number?.trim().orEmpty()
        fun sameNumber(s: String) = s.none { it.isLetter() } && digits.isNotEmpty() &&
            s.filter { it.isDigit() }.takeLast(10) == digits.filter { it.isDigit() }.takeLast(10)
        val first = name?.trim()?.takeIf { it.isNotEmpty() } ?: title?.takeUnless(::sameNumber)
        return if (first != null) first to digits else (digits.ifEmpty { title.orEmpty() } to "")
    }

    val INCOMING_WORDS = listOf("gelen arama", "gelen sesli arama", "gelen görüntülü arama", "incoming", "arıyor")


    /** Bundan sonra üstteki kart kalkmıyor demektir; durmadan ekran kaydırılmasın. */
    private const val MAX_TOP_SWIPES = 3
    private val TR = Locale.forLanguageTag("tr")
}

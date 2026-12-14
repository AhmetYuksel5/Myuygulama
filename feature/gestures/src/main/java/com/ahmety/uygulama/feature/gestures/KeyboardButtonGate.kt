package com.ahmety.uygulama.feature.gestures

/**
 * Klavye üstü düğmelerin (mikrofon, Pano) kapanırken titrememesi için karar.
 *
 * Klavye kayarak kapanırken penceresi birkaç kare daha listede kalıyor ve
 * her karede üst kenarı biraz aşağıda görünüyor. Önceden düğme ilk aşağı
 * inişte gizleniyor, ama ardından gelen yenilemede klavye hâlâ "açık"
 * sayıldığı için daha aşağıda yeniden kuruluyor, sonra yine gidiyordu;
 * Honor'da bu bir titreme gibi görünüyordu (kullanıcı 2026-12-14). Saf
 * tutuldu ki birim testle denensin.
 */
internal object KeyboardButtonGate {
    /** Kapanma sonrası düğmelerin yeniden kurulmadığı süre. */
    const val COOLDOWN_MS = 700L

    /** Birkaç piksellik oynama (tema, gölge) kapanma sayılmasın. */
    const val SLACK_PX = 8

    /**
     * Klavye kapanıyor mu: kayboldu ya da üst kenarı düğmelerin yerleştiği
     * yerden belirgin biçimde aşağı indi. Düğme yokken ([placedTop] null)
     * karar verilecek bir şey yok.
     */
    fun closing(placedTop: Int?, keyboardTop: Int?): Boolean {
        if (placedTop == null) return false
        if (keyboardTop == null) return true
        return keyboardTop > placedTop + SLACK_PX
    }

    /**
     * Son kapanmadan sonra ne kadar beklenmeli; 0 ise düğme kurulabilir.
     * [animScale] telefonun animasyon hızı ayarı (Geliştirici seçenekleri,
     * standart 1): klavyenin kayışı o oranda uzuyor. 0,5'te titreme yoktu,
     * 1'de vardı (kullanıcı 2026-12-14: Samsung'da yok, Honor'da var); sabit
     * bekleme kayış bitmeden doluyordu.
     */
    fun waitMs(now: Long, closedAt: Long, animScale: Float = 1f): Long {
        if (closedAt <= 0L) return 0L
        val cooldown = (COOLDOWN_MS * animScale.coerceIn(0.5f, 3f)).toLong()
        val left = closedAt + cooldown - now
        return if (left > 0L) left else 0L
    }
}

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
    const val COOLDOWN_MS = 400L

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

    /** Son kapanmadan sonra ne kadar beklenmeli; 0 ise düğme kurulabilir. */
    fun waitMs(now: Long, closedAt: Long): Long {
        if (closedAt <= 0L) return 0L
        val left = closedAt + COOLDOWN_MS - now
        return if (left > 0L) left else 0L
    }
}

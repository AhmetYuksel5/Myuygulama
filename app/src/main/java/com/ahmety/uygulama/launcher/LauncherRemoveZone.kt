package com.ahmety.uygulama.launcher

/**
 * Sürüklerken ekranın altında beliren "Kaldır" alanı. Saf hesap ayrı dursun ki
 * parmağın alana girip girmediği telefonsuz denenebilsin.
 */
internal object RemoveZone {
    /** Alanın boyu (dp): parmak ucu rahat girsin, simgeler de fazla örtülmesin. */
    const val HEIGHT_DP = 72

    /** Kenarlardan boşluk (dp); ekran kenarındaki sayfa geçiş şeridi alanın dışında kalsın. */
    const val SIDE_DP = 16

    /** Parmağın alanda durma süresi (ms); alt sıraya giderken alandan geçen simge kaldırılmasın. */
    const val ARM_MS = 350L

    /** Parmak alanın içinde mi; sınır çizgisi de içeri sayılıyor (alt kenarda titrememesi için). */
    fun contains(x: Float, y: Float, left: Float, top: Float, right: Float, bottom: Float): Boolean =
        right > left && bottom > top && x >= left && x <= right && y >= top && y <= bottom
}

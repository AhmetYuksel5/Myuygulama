package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameButtonsTest {
    private val areaW = 360
    private val areaH = 700
    private val rowW = 190

    @Test fun ustteYerVarsaUstte() =
        assertEquals(20 to 132, FrameButtons.place(20, 200, 150, rowW, areaW, areaH))

    @Test fun ustteYerYoksaAltta() =
        assertEquals(20 to 192, FrameButtons.place(20, 10, 150, rowW, areaW, areaH))

    // Sağ kenardaki dar widget'ta "Ayarla" ekranın dışındaydı.
    @Test fun sagKenardaEkrandaKaliyor() {
        val (x, _) = FrameButtons.place(250, 200, 110, rowW, areaW, areaH)
        assertEquals(areaW - rowW, x)
    }

    // Sayfa boyundaki widget'ta sıra ekranın altındaydı.
    @Test fun sayfaBoyundaIceride() {
        val (_, y) = FrameButtons.place(0, 0, areaH, rowW, areaW, areaH)
        assertTrue(y >= FrameButtons.GAP && y + FrameButtons.HEIGHT <= areaH)
    }

    @Test fun siraEkrandanGenisseSoldanBasliyor() =
        assertEquals(0, FrameButtons.place(50, 200, 100, 500, areaW, areaH).first)
}

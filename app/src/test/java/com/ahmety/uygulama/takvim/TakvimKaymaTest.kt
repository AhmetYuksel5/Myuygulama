package com.ahmety.uygulama.takvim

import org.junit.Assert.assertEquals
import org.junit.Test

class TakvimKaymaTest {

    @Test
    fun `ayni gun kayma korunuyor`() {
        assertEquals(2, gecerliKayma(kayma = 2, yazildigiGun = 20_000L, bugun = 20_000L))
    }

    @Test
    fun `ertesi gun bugunun ayina donuyor`() {
        assertEquals(0, gecerliKayma(kayma = 2, yazildigiGun = 20_000L, bugun = 20_001L))
    }

    @Test
    fun `gunu bilinmeyen eski kayit sayilmiyor`() {
        assertEquals(0, gecerliKayma(kayma = -3, yazildigiGun = Long.MIN_VALUE, bugun = 20_000L))
    }
}

package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NudgeAndHomePromptTest {
    @Test
    fun pencereSagdaVeOrtaninAltinda() {
        val (x, y) = NudgePlace.start(353, 740, left = 10, top = 10, w = 80, h = 100)
        assertEquals(353 - NudgePlace.W - 8, x)
        assertTrue(y + NudgePlace.H / 2 > 740 / 2)
    }

    @Test
    fun pencereTasinanSimgeyiOrtmuyor() {
        for (top in 0..640 step 20) for (left in 0..273 step 21) {
            val (x, y) = NudgePlace.start(353, 740, left, top, w = 80, h = 100)
            val clear = left + 80 <= x || top + 100 <= y || top >= y + NudgePlace.H
            assertTrue("sol=$left üst=$top pencere=$x,$y", clear)
            assertTrue(y in 0..740 - NudgePlace.H)
        }
    }

    @Test
    fun hayirDiyeneBirDahaSorulmuyor() {
        assertTrue(HomePrompt.shouldAsk(isHome = false, declined = false, wasHome = false))
        assertFalse(HomePrompt.shouldAsk(isHome = false, declined = true, wasHome = false))
        assertFalse(HomePrompt.shouldAsk(isHome = true, declined = false, wasHome = true))
    }

    @Test
    fun baslaticiKapatilincaYenidenSoruluyor() =
        assertTrue(HomePrompt.shouldAsk(isHome = false, declined = false, wasHome = true))
}

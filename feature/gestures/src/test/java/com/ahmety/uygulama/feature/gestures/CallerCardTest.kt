package com.ahmety.uygulama.feature.gestures

import com.ahmety.uygulama.feature.gestures.CallerCard.TopStep
import com.ahmety.uygulama.feature.gestures.CallerCard.callerLines
import com.ahmety.uygulama.feature.gestures.CallerCard.topStep
import org.junit.Assert.assertEquals
import org.junit.Test

class CallerCardTest {
    /** Her bakışta kartın görünüp görünmediği verilir; sonda ad aşağıda mı, kaç kaydırma yapıldı. */
    private fun play(vararg found: Boolean): Pair<Boolean, Int> {
        var swipes = 0
        var quiet = 0
        var shown = false
        found.forEach {
            when (topStep(it, swipes, quiet)) {
                TopStep.SWIPE -> { swipes++; quiet = 0; shown = false }
                TopStep.SHOW_NAME -> shown = true
                TopStep.HIDE_NAME -> shown = false
                TopStep.WAIT -> quiet++
            }
        }
        return shown to swipes
    }

    @Test fun kartGidinceAdAsagida() = assertEquals(true to 1, play(true, true, false, false))

    @Test fun kartGitmezseAdAsagidaYok() = assertEquals(false to 3, play(*BooleanArray(20) { true }))

    @Test fun kartHicYoksaBirazBekleyipAdCikiyor() {
        assertEquals(false to 0, play(false, false, false))
        assertEquals(true to 0, play(false, false, false, false, false))
    }

    @Test fun kartGeriGelirseAdGizleniyor() = assertEquals(false to 2, play(true, false, false, true, true, true))

    @Test fun adVeNumara() {
        assertEquals("Örnek Kişi" to "0500 111 22 33", callerLines("Örnek Kişi", null, "0500 111 22 33"))
        assertEquals("0500 111 22 33" to "", callerLines("+90 500 111 22 33", null, "0500 111 22 33"))
        assertEquals("Örnek Kişi" to "05001112233", callerLines("Gelen arama", "Örnek Kişi", "05001112233"))
        assertEquals("Örnek Kişi" to "", callerLines("Örnek Kişi", null, null))
        assertEquals("" to "", callerLines(null, null, null))
    }
}

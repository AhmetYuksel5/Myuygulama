package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardButtonGateTest {
    @Test
    fun dugmeYokkenKapanmaYok() {
        assertFalse(KeyboardButtonGate.closing(null, null))
        assertFalse(KeyboardButtonGate.closing(null, 1500))
    }

    @Test
    fun klavyeKaybolunca_kapaniyor() {
        assertTrue(KeyboardButtonGate.closing(1500, null))
    }

    @Test
    fun asagiKayinca_kapaniyor_kucukOynamaSayilmaz() {
        assertTrue(KeyboardButtonGate.closing(1500, 1600))
        assertFalse(KeyboardButtonGate.closing(1500, 1504))
        assertFalse(KeyboardButtonGate.closing(1500, 1400))
    }

    @Test
    fun bekleme_kapanmadanSonra400ms() {
        assertEquals(0L, KeyboardButtonGate.waitMs(5000, 0))
        assertEquals(700L, KeyboardButtonGate.waitMs(1000, 1000))
        assertEquals(400L, KeyboardButtonGate.waitMs(1300, 1000))
        assertEquals(0L, KeyboardButtonGate.waitMs(1800, 1000))
        // Animasyon hızı yarıyken bekleme de yarı.
        assertEquals(350L, KeyboardButtonGate.waitMs(1000, 1000, 0.5f))
    }
}

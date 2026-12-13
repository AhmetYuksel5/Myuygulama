package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppMessageBarTest {

    @Test
    fun bildirimdeYalnizIbanYaDaNumara() {
        assertEquals(
            "TR330006100519786457841326",
            NotificationCopy.value("Safa\nIBAN: TR33 0006 1005 1978 6457 8413 26 hesaba atabilirsin"),
        )
        assertEquals("05321234567", NotificationCopy.value("Beni şu numaradan ara 0532 123 45 67"))
        assertNull(NotificationCopy.value("Yani yazılar küçük geliyor mesela yazıları büyütmek istiyorum"))
    }

    private fun at(h: Int, m: Int) = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, m)
    }

    @Test
    fun duzenleYalnizIlkOnBesDakikada() {
        assertTrue(EditWindow.open("10:47", at(10, 50)))
        assertTrue(EditWindow.open("10:47", at(11, 2)))
        assertFalse(EditWindow.open("10:47", at(11, 52)))
        assertFalse(EditWindow.open("10:47", at(11, 3)))
        assertTrue(EditWindow.open("23:55", at(0, 5)))
        assertTrue(EditWindow.open("10:48", at(10, 47)))
        assertTrue(EditWindow.open("10:47 PM", at(22, 50)))
        assertFalse(EditWindow.open("10:47 AM", at(22, 50)))
        assertTrue(EditWindow.open(null, at(10, 0)))
        assertTrue(EditWindow.open("Düzenlendi", at(10, 0)))
    }
}

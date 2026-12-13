package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}

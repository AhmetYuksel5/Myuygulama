package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutsTest {

    @Test
    fun whatsAppNumarasiUlkeKoduyla() {
        assertEquals("905321234567", whatsAppDigits("0532 123 45 67"))
        assertEquals("905321234567", whatsAppDigits("532 123 45 67"))
        assertEquals("905321234567", whatsAppDigits("+90 532 123 45 67"))
        assertEquals("447911123456", whatsAppDigits("+44 7911 123456"))
        // Tanınmayan biçim olduğu gibi, yalnız rakamlarıyla.
        assertEquals("4442400", whatsAppDigits("444 24 00"))
    }
}

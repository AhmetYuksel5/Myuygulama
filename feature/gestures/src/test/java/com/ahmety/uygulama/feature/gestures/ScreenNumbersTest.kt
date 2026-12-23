package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenNumbersTest {

    @Test
    fun `numaralar ulusal bicime`() {
        assertEquals(listOf("05321234567"), ScreenNumbers.find("Ara +90 532 123 45 67 lütfen"))
        assertEquals(listOf("02125556677"), ScreenNumbers.find("0212 555 66 77"))
        assertEquals(listOf("05321234567"), ScreenNumbers.find("532 123 4567"))
        assertEquals(listOf("08502220600"), ScreenNumbers.find("0850 222 0 600"))
        assertEquals(listOf("+447911123456"), ScreenNumbers.find("+44 7911 123456"))
        assertEquals(listOf("05321112233", "05334445566"), ScreenNumbers.find("0532 111 22 33\n0533 444 55 66"))
    }

    @Test
    fun `tarih ve iban numara sayilmaz`() {
        assertEquals(emptyList<String>(), ScreenNumbers.find("26.11.2026 14:05"))
        assertEquals(emptyList<String>(), ScreenNumbers.find("TR12 0006 4000 0011 2345 6789 01"))
    }

    @Test
    fun `yan yana numaralar ayrilir`() {
        val both = listOf("02125551122", "05321112233")
        assertEquals(both, ScreenNumbers.find("0212 555 11 22 - 0532 111 22 33"))
        assertEquals(both, ScreenNumbers.find("0212\u00A0555 11 22 / +90 532 111 22 33"))
        assertEquals(listOf("05321112233", "05334445566"), ScreenNumbers.find("0532 111 22 33 0533 444 55 66"))
        assertEquals(listOf("05321112233"), ScreenNumbers.find("0532 111 22 33 12:45"))
        // Kart ve IBAN düzenleri yeni kalıba da takılmasın.
        assertEquals(emptyList<String>(), ScreenNumbers.find("5312 3456 7890 1234"))
        assertEquals(emptyList<String>(), ScreenNumbers.find("TR330006100519786457841326"))
        assertEquals(emptyList<String>(), ScreenNumbers.find("TR33 0006 1005 1978 6457 8413 26"))
    }

    @Test
    fun `whatsapp bicimi`() {
        assertEquals("905321234567", ScreenNumbers.forWhatsApp("05321234567"))
        assertEquals("447911123456", ScreenNumbers.forWhatsApp("+447911123456"))
        assertEquals("0532 123 45 67", ScreenNumbers.pretty("05321234567"))
    }
}

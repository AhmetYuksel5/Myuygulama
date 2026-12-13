package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.ahmety.uygulama.feature.gestures.FreePlacement

class V17ContactIntentTest {
    private val both = listOf(WhatsAppRoute.WHATSAPP, WhatsAppRoute.BUSINESS)

    @Test fun e164Forms() {
        listOf("05321112233", "5321112233", "+90 532 111 22 33", "0090 532 111 22 33", "(0532) 111-22-33", "905321112233")
            .forEach { assertEquals(it, "905321112233", PhoneNumbers.e164Digits(it)) }
        assertEquals("902121234567", PhoneNumbers.e164Digits("0212 123 45 67"))
        assertEquals("4420712345678", PhoneNumbers.e164Digits("+44 20 7123 45678"))
        assertEquals(null, PhoneNumbers.e164Digits("112"))
    }

    // Kişinin iki numarası: kısayol X (WhatsApp'ta değil), Y'nin satırı var.
    // Kendi numarasıyla açılış önce; Y'nin satırı ancak en sonda.
    @Test fun ownNumberSchemeComesBeforeOtherNumbersRow() {
        val rowY = WhatsAppRoute.DataRow(7, WhatsAppRoute.MIME_WHATSAPP, "905559998877@s.whatsapp.net")
        val steps = WhatsAppRoute.plan(listOf(rowY), "05321112233", WhatsAppRoute.WHATSAPP, both)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP), steps.first())
        assertTrue(steps.last() is WhatsAppRoute.Step.Row)
    }

    @Test fun codecRoundTripWeirdName() {
        val c = ContactShortcut(5, "lk|%7C\t", "A|B %25\tC\nD", "+90 532 111 22 33", WhatsAppRoute.BUSINESS)
        val item = HomeItem.ofContact(c).copy(spot = FreePlacement.Spot(1, 2))
        val back = HomeCodec.decode(HomeCodec.encode(listOf(item, HomeItem("com.x"))))
        assertEquals(listOf(item, HomeItem("com.x")), back)
        assertEquals(emptyList<HomeItem>(), HomeCodec.decode("kisi:5:90\t\t\tk=abc"))
        assertEquals(emptyList<HomeItem>(), HomeCodec.decode("yeni:tur\t\t"))
    }
}

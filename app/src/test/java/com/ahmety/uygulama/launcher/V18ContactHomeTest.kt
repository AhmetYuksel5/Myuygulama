package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// V18 doğrulayıcı: ana sayfa bütünleşmesi.
class V18ContactHomeTest {

    @Test
    fun tuhafAdlarGidipGeliyor() {
        listOf("a%7Cb", "%25", "x\ny", "k=v\tz", "%0A%09", "|||", "", "Çağrı Öz").forEach { name ->
            val c = ContactShortcut(7, "lk|%", name, "05321112233", "")
            val item = HomeItem.ofContact(c).copy(spot = Spot(3, 4))
            val back = HomeCodec.decode(HomeCodec.encode(listOf(item, HomeItem("com.a"))))
            assertEquals(listOf(item, HomeItem("com.a")), back)
        }
    }

    @Test
    fun varsayilanlarVeRozet() {
        val item = HomeItem.ofContact(ContactShortcut(1, "", "Ali Veli", "5321112233"))
        assertEquals(IconAction.WhatsApp("5321112233"), item.actionFor(IconGesture.TAP))
        assertEquals(IconAction.Call("5321112233"), item.actionFor(IconGesture.DOUBLE))
        assertEquals(IconAction.None, item.actionFor(IconGesture.UP))
        assertTrue(item.hasDoubleTap)
        assertEquals(DoubleTapBadge.Call, DoubleTapBadge.of(item))
        assertEquals(IconGesture.TAP, SwipeClassifier.tapResult(true, false))
        // Dokunma "Hiçbiri" yapılınca kayıtta kalıyor, varsayılana dönmüyor.
        val none = item.copy(actions = item.actions + (IconGesture.TAP to IconAction.None))
        val back = HomeCodec.decode(HomeCodec.encode(listOf(none))).single()
        assertEquals(IconAction.None, back.actionFor(IconGesture.TAP))
        // Dokunma kaydı silinirse kişi için varsayılan yine WhatsApp.
        val cleared = item.copy(actions = item.actions - IconGesture.TAP)
        val back2 = HomeCodec.decode(HomeCodec.encode(listOf(cleared))).single()
        assertEquals(IconAction.WhatsApp("5321112233"), back2.actionFor(IconGesture.TAP))
    }

    @Test
    fun numaralar() {
        assertEquals("905321112233", PhoneNumbers.e164Digits("0532 111 22 33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("(532) 111-22-33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("+90 532 111 22 33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("0090 532 111 22 33"))
        assertEquals("902125551234", PhoneNumbers.e164Digits("0212 555 12 34"))
        assertEquals(null, PhoneNumbers.e164Digits("112"))
        assertTrue(PhoneNumbers.same("+905321112233", "0532 111 22 33"))
    }

    @Test
    fun planSirasi() {
        val rows = listOf(
            WhatsAppRoute.DataRow(10, WhatsAppRoute.MIME_WHATSAPP, "905550000000@s.whatsapp.net"),
            WhatsAppRoute.DataRow(11, WhatsAppRoute.MIME_WHATSAPP, "905321112233@s.whatsapp.net"),
        )
        val both = listOf(WhatsAppRoute.WHATSAPP, WhatsAppRoute.BUSINESS)
        val p = WhatsAppRoute.plan(rows, "05321112233", null, both)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP), p[0])
        assertEquals(WhatsAppRoute.Step.Row(11, WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.WHATSAPP), p[1])
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.BUSINESS), p[2])
        val b = WhatsAppRoute.plan(rows, "05321112233", WhatsAppRoute.BUSINESS, both)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.BUSINESS), b[0])
        assertTrue(WhatsAppRoute.plan(rows, "05321112233", null, emptyList()).isEmpty())
    }
}

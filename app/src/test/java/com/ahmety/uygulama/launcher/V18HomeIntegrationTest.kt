package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// V18 doğrulayıcı: ana sayfa bütünleşmesi (kayıt geriye uyumu, varsayılanlar, plan sırası).
class V18HomeIntegrationTest {

    private val x = "0532 111 22 33"

    @Test
    fun eskiKayitAynenOkunupYaziliyor() {
        val old = "com.foo\t10\t20\tt=app:com.bar\td=call:0532\nCom.Other\t\t"
        val items = HomeCodec.decode(old)
        assertEquals(2, items.size)
        assertEquals(IconAction.App("com.bar"), items[0].actionFor(IconGesture.TAP))
        assertEquals(IconAction.Call("0532"), items[0].actionFor(IconGesture.DOUBLE))
        assertNull(items[0].contact)
        assertEquals(FreePlacement.Spot(10, 20), items[0].spot)
        assertEquals(IconAction.App("Com.Other"), items[1].actionFor(IconGesture.TAP))
        assertEquals(items, HomeCodec.decode(HomeCodec.encode(items)))
    }

    @Test
    fun bilinmeyenTurVeBozukKisiDusuyor() {
        val raw = "gelecek:tur\t\t\tt=app:x\nkisi:5:905\t\t\tk=5|lk|Ad||\ncom.ok\t\t"
        assertEquals(listOf("com.ok"), HomeCodec.decode(raw).map { it.pkg })
        // Tanınmayan eylem türü dokunmayı kapatmıyor.
        val t = HomeCodec.decode("com.ok\t\t\tt=gelecek:abc")
        assertEquals(IconAction.App("com.ok"), t.single().actionFor(IconGesture.TAP))
    }

    @Test
    fun kisiGidipGeliyorTuhafAdlaVeYerle() {
        val c = ContactShortcut(7, "lk|%\t", "A|b%25\tc\nd", "+90 532 111 22 33", WhatsAppRoute.BUSINESS)
        val item = HomeItem.ofContact(c).copy(spot = FreePlacement.Spot(3, 4))
        val back = HomeCodec.decode(HomeCodec.encode(listOf(item, HomeItem("com.a"))))
        assertEquals(listOf(item, HomeItem("com.a")), back)
        // Dokunma "Hiçbiri" yapılınca kayıttan sonra da hiçbiri kalıyor.
        val none = item.copy(actions = item.actions + (IconGesture.TAP to IconAction.None))
        assertEquals(IconAction.None, HomeCodec.decode(HomeCodec.encode(listOf(none))).single().actionFor(IconGesture.TAP))
    }

    @Test
    fun varsayilanlarRozetVeZamanlama() {
        val item = HomeItem.ofContact(ContactShortcut(1, "k", "Ahmet Can Yüksel", x))
        assertEquals(IconAction.WhatsApp(x), item.actionFor(IconGesture.TAP))
        assertEquals(IconAction.Call(x), item.actionFor(IconGesture.DOUBLE))
        IconGesture.entries.drop(2).forEach { assertEquals(IconAction.None, item.actionFor(it)) }
        assertTrue(item.hasDoubleTap)
        assertEquals(DoubleTapBadge.Call, DoubleTapBadge.of(item))
        assertEquals(IconGesture.TAP, SwipeClassifier.tapResult(true, false))
        assertEquals(IconGesture.DOUBLE, SwipeClassifier.tapResult(true, true))
        assertEquals("AY", ContactInitials.of("Ahmet Can Yüksel"))
        assertEquals("İŞ", ContactInitials.of("ismail şahin"))
        assertEquals("#", ContactInitials.of(""))
    }

    @Test
    fun kimlikYazimdanBagimsizNumaradanBagimli() {
        val a = ContactShortcut(1, "k", "A", "0532 111 22 33")
        val b = ContactShortcut(1, "k", "A", "+905321112233")
        val c = ContactShortcut(1, "k", "A", "0533 111 22 33")
        assertEquals(a.itemId, b.itemId)
        assertNotEquals(a.itemId, c.itemId)
        assertTrue(a.itemId.startsWith(ContactShortcut.PREFIX))
    }

    @Test
    fun numaralar() {
        listOf("05321112233", "5321112233", "+90 532 111 22 33", "0090 532 111 2233", "(0532) 111-22-33", "905321112233")
            .forEach { assertEquals(it, "905321112233", PhoneNumbers.e164Digits(it)) }
        assertEquals("4915112345678", PhoneNumbers.e164Digits("+49 151 12345678"))
        assertNull(PhoneNumbers.e164Digits("112"))
        assertNull(PhoneNumbers.e164Digits("abc"))
    }

    @Test
    fun planSirasi() {
        val inst = listOf(WhatsAppRoute.WHATSAPP, WhatsAppRoute.BUSINESS)
        val own = WhatsAppRoute.DataRow(1, WhatsAppRoute.MIME_WHATSAPP, "905321112233@s.whatsapp.net")
        val other = WhatsAppRoute.DataRow(2, WhatsAppRoute.MIME_BUSINESS, "905339998877@s.whatsapp.net")
        val steps = WhatsAppRoute.plan(listOf(other, own), x, null, inst)
        assertEquals(WhatsAppRoute.Step.Row(1, WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.WHATSAPP), steps.first())
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP), steps[1])
        assertEquals(WhatsAppRoute.Step.Row(2, WhatsAppRoute.MIME_BUSINESS, WhatsAppRoute.BUSINESS), steps.last())
        // Satır yoksa doğrudan whatsapp://, seçilen Business önde.
        val none = WhatsAppRoute.plan(emptyList(), x, WhatsAppRoute.BUSINESS, inst)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.BUSINESS), none.first())
        // Kurulu değilse adım yok (wa.me son çaresine düşer).
        assertTrue(WhatsAppRoute.plan(listOf(own), x, null, emptyList()).isEmpty())
        // Kurulu olmayan uygulamanın satırı plana girmiyor.
        val onlyWa = WhatsAppRoute.plan(listOf(other), x, WhatsAppRoute.BUSINESS, listOf(WhatsAppRoute.WHATSAPP))
        assertTrue(onlyWa.all { it.pkg == WhatsAppRoute.WHATSAPP })
    }
}

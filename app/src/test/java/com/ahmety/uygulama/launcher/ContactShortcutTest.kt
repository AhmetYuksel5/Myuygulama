package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShortcutTest {

    private val esra = ContactShortcut(42, "0r1-ABC", "Esra | Ofis\tTemizlik", "0532 111 22 33", WhatsAppRoute.BUSINESS)

    @Test
    fun kisiKaydiGidipGeliyor() {
        val items = listOf(
            HomeItem("com.android.chrome", Spot(0, 0)),
            HomeItem.ofContact(esra).copy(spot = Spot(84, 0)),
            HomeItem.ofContact(ContactShortcut(0, "", "", "+90 555 000 11 22")),
        )
        val back = HomeCodec.decode(HomeCodec.encode(items))
        assertEquals(items, back)
        assertEquals(esra, back[1].contact)
    }

    @Test
    fun eskiKayitAynenOkunuyor() {
        // Kişi kısayolundan önceki sürümün yazdığı satırlar.
        val old = "com.whatsapp\t12\t40\td=call:0532\nx.y\t\t"
        val items = HomeCodec.decode(old)
        assertEquals(2, items.size)
        assertNull(items[0].contact)
        assertEquals(IconAction.App("com.whatsapp"), items[0].actionFor(IconGesture.TAP))
        assertEquals(IconAction.Call("0532"), items[0].actionFor(IconGesture.DOUBLE))
    }

    @Test
    fun taninmayanTurDusuyor() {
        val raw = listOf(
            "kisi:5:90532\t\t", // kişi alanı yok
            "kisi:6:90532\t\t\tk=abc|x|y", // kimlik sayı değil
            "kisi:7:90532\t\t\tk=7|l|Ad|", // numara boş
            "gelecek:tur\t\t\tz=1", // bilinmeyen tür
            "com.ok\t\t",
        ).joinToString("\n")
        assertEquals(listOf(HomeItem("com.ok")), HomeCodec.decode(raw))
    }

    @Test
    fun uygulamaSatirindakiKisiAlaniYokSayiliyor() {
        val item = HomeCodec.decode("com.ok\t\t\tk=1|l|Ad|0532").single()
        assertNull(item.contact)
        assertEquals("com.ok", item.pkg)
    }

    @Test
    fun kisiVarsayilanlari() {
        val item = HomeItem.ofContact(esra)
        assertEquals(IconAction.WhatsApp(esra.number), item.actionFor(IconGesture.TAP))
        assertEquals(IconAction.Call(esra.number), item.actionFor(IconGesture.DOUBLE))
        assertEquals(IconAction.None, item.actionFor(IconGesture.UP))
        assertTrue(item.hasDoubleTap)
        assertEquals(DoubleTapBadge.Call, DoubleTapBadge.of(item))
        assertTrue(item.pkg.startsWith(ContactShortcut.PREFIX))
        // Çift dokunma kaldırılınca tek dokunma beklemeden çalışmalı.
        val noDouble = item.copy(actions = item.actions - IconGesture.DOUBLE)
        assertFalse(noDouble.hasDoubleTap)
        // Dokunma bile silinse kişi simgesi sohbeti açsın, uygulama aramasın.
        assertEquals(IconAction.WhatsApp(esra.number), item.copy(actions = emptyMap()).actionFor(IconGesture.TAP))
    }

    @Test
    fun ayniKisininIkiNumarasiAyriSimge() {
        val a = ContactShortcut(1, "l", "Ad", "05321112233")
        val b = a.copy(number = "05329998877")
        val c = a.copy(number = "+90 532 111 22 33")
        assertFalse(a.itemId == b.itemId)
        assertEquals(a.itemId, c.itemId)
    }

    @Test
    fun numaraE164() {
        assertEquals("905321112233", PhoneNumbers.e164Digits("0532 111 22 33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("(0532) 111-22-33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("532 111 22 33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("+90 532 111 22 33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("0090 532 111 22 33"))
        assertEquals("905321112233", PhoneNumbers.e164Digits("905321112233"))
        assertEquals("902122223344", PhoneNumbers.e164Digits("0212 222 33 44"))
        assertEquals("4915112345678", PhoneNumbers.e164Digits("+49 151 1234 5678"))
        assertNull(PhoneNumbers.e164Digits("112"))
        assertNull(PhoneNumbers.e164Digits(""))
        assertNull(PhoneNumbers.e164Digits(null))
        assertNull(PhoneNumbers.e164Digits("Ahmet"))
    }

    @Test
    fun ayniNumara() {
        assertTrue(PhoneNumbers.same("05321112233", "+905321112233"))
        assertTrue(PhoneNumbers.same("532 111 22 33", "0090 532 111 2233"))
        assertFalse(PhoneNumbers.same("05321112233", "05321112234"))
        assertFalse(PhoneNumbers.same("", ""))
    }

    @Test
    fun basHarfler() {
        assertEquals("AY", ContactInitials.of("Ahmet Can Yüksel"))
        assertEquals("İ", ContactInitials.of("ismail"))
        assertEquals("EŞ", ContactInitials.of("  esra   şahin "))
        assertEquals("A", ContactInitials.of("Ali 0532"))
        assertEquals("#", ContactInitials.of("0532 111"))
        assertEquals("#", ContactInitials.of(""))
        val i = ContactInitials.colorIndex("Esra", 8)
        assertTrue(i in 0 until 8)
        assertEquals(i, ContactInitials.colorIndex(" esra ", 8))
        assertEquals(0, ContactInitials.colorIndex("x", 0))
    }

    private val both = listOf(WhatsAppRoute.WHATSAPP, WhatsAppRoute.BUSINESS)

    @Test
    fun yolOnceRehberSatiriSonraSema() {
        val rows = listOf(WhatsAppRoute.DataRow(9, WhatsAppRoute.MIME_WHATSAPP, "905321112233@s.whatsapp.net"))
        val plan = WhatsAppRoute.plan(rows, "0532 111 22 33", null, listOf(WhatsAppRoute.WHATSAPP))
        assertEquals(
            listOf(
                WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP),
                WhatsAppRoute.Step.Row(9, WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.WHATSAPP),
            ),
            plan,
        )
    }

    @Test
    fun satirYoksaYalnizSema() {
        val plan = WhatsAppRoute.plan(emptyList(), "5321112233", null, listOf(WhatsAppRoute.WHATSAPP))
        assertEquals(listOf(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP)), plan)
    }

    @Test
    fun whatsAppYoksaPlanBos() {
        assertEquals(emptyList<WhatsAppRoute.Step>(), WhatsAppRoute.plan(emptyList(), "05321112233", null, emptyList()))
    }

    @Test
    fun secilenUygulamaOnde() {
        val rows = listOf(
            WhatsAppRoute.DataRow(1, WhatsAppRoute.MIME_WHATSAPP, "905321112233@s.whatsapp.net"),
            WhatsAppRoute.DataRow(2, WhatsAppRoute.MIME_BUSINESS, "905321112233@s.whatsapp.net"),
        )
        val plan = WhatsAppRoute.plan(rows, "05321112233", WhatsAppRoute.BUSINESS, both)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.BUSINESS), plan[0])
        assertEquals(WhatsAppRoute.Step.Row(2, WhatsAppRoute.MIME_BUSINESS, WhatsAppRoute.BUSINESS), plan[1])
        assertEquals(WhatsAppRoute.WHATSAPP, plan[2].pkg)
    }

    @Test
    fun secimYoksaSatiriOlanUygulamaOnde() {
        val rows = listOf(WhatsAppRoute.DataRow(2, WhatsAppRoute.MIME_BUSINESS, null))
        val plan = WhatsAppRoute.plan(rows, "05321112233", null, both)
        assertEquals(WhatsAppRoute.BUSINESS, plan[0].pkg)
        assertTrue(plan[0] is WhatsAppRoute.Step.Scheme)
        assertTrue(plan[1] is WhatsAppRoute.Step.Row)
    }

    @Test
    fun birdenCokNumaradaTutanSatirOnde() {
        val rows = listOf(
            WhatsAppRoute.DataRow(1, WhatsAppRoute.MIME_WHATSAPP, "905550001122@s.whatsapp.net"),
            WhatsAppRoute.DataRow(2, WhatsAppRoute.MIME_WHATSAPP, "905321112233@s.whatsapp.net"),
        )
        val plan = WhatsAppRoute.plan(rows, "0532 111 22 33", null, listOf(WhatsAppRoute.WHATSAPP))
        // Önce numara; satırlardan bu numaranınki öbüründen önce.
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP), plan[0])
        assertEquals(WhatsAppRoute.Step.Row(2, WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.WHATSAPP), plan[1])
    }

    @Test
    fun baskaNumaraninSatiriNumaradanSonra() {
        val rows = listOf(WhatsAppRoute.DataRow(7, WhatsAppRoute.MIME_WHATSAPP, "905559998877@s.whatsapp.net"))
        val plan = WhatsAppRoute.plan(rows, "05321112233", WhatsAppRoute.WHATSAPP, both)
        assertEquals(
            listOf(
                WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP),
                WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.BUSINESS),
                WhatsAppRoute.Step.Row(7, WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.WHATSAPP),
            ),
            plan,
        )
        // Numara yoksa tek yol satır.
        assertEquals(
            listOf(WhatsAppRoute.Step.Row(7, WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.WHATSAPP)),
            WhatsAppRoute.plan(rows, null, null, both),
        )
        // Başka numaranın Business satırı, seçim yokken Business'ı öne almıyor.
        val biz = listOf(WhatsAppRoute.DataRow(8, WhatsAppRoute.MIME_BUSINESS, "905559998877@s.whatsapp.net"))
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP), WhatsAppRoute.plan(biz, "05321112233", null, both)[0])
    }

    @Test
    fun kurulMayanUygulamaninSatiriAtlaniyor() {
        val rows = listOf(WhatsAppRoute.DataRow(2, WhatsAppRoute.MIME_BUSINESS, null))
        val plan = WhatsAppRoute.plan(rows, "05321112233", WhatsAppRoute.BUSINESS, listOf(WhatsAppRoute.WHATSAPP))
        assertEquals(listOf(WhatsAppRoute.Step.Scheme("905321112233", WhatsAppRoute.WHATSAPP)), plan)
    }

    @Test
    fun eklerkenSecenekler() {
        val wa = WhatsAppRoute.DataRow(1, WhatsAppRoute.MIME_WHATSAPP, null)
        val biz = WhatsAppRoute.DataRow(2, WhatsAppRoute.MIME_BUSINESS, null)
        assertEquals(listOf(WhatsAppRoute.WHATSAPP), WhatsAppRoute.choices(listOf(wa), both))
        assertEquals(both, WhatsAppRoute.choices(listOf(wa, biz), both))
        assertEquals(both, WhatsAppRoute.choices(emptyList(), both))
        assertEquals(listOf(WhatsAppRoute.BUSINESS), WhatsAppRoute.choices(listOf(wa), listOf(WhatsAppRoute.BUSINESS)))
        assertEquals(emptyList<String>(), WhatsAppRoute.choices(listOf(wa), emptyList()))
    }

    @Test
    fun tekVeCiftDokunma() {
        assertEquals(IconGesture.TAP, SwipeClassifier.tapResult(hasDoubleTap = true, secondTapArrived = false))
        assertEquals(IconGesture.DOUBLE, SwipeClassifier.tapResult(hasDoubleTap = true, secondTapArrived = true))
    }
}

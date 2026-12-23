package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardStoreTest {

    @Test
    fun detectTagsRecognizesPhoneIbanUrlAndAddress() {
        val phoneTags = ClipboardStore.detectTags("İletişim: +90 532 123 45 67")
        assertTrue(phoneTags.any { it is ClipboardTag.Phone && it.normalized == "05321234567" })

        val ibanTags = ClipboardStore.detectTags("IBAN: TR33 0006 1005 1978 6457 8413 26")
        assertTrue(ibanTags.any { it is ClipboardTag.Iban && it.iban == "TR330006100519786457841326" })
        // IBAN rakamları yanlışlıkla telefon numarası sanılmamalı.
        assertFalse(ibanTags.any { it is ClipboardTag.Phone })

        val urlTags = ClipboardStore.detectTags("Şuradan bak: https://yesiltemizlik.com.tr/teklif")
        assertTrue(urlTags.any { it is ClipboardTag.Url && it.url == "https://yesiltemizlik.com.tr/teklif" })

        val addrTags = ClipboardStore.detectTags("Atatürk Mah. İnönü Cad. No: 14 Kat: 3 Kadıköy")
        assertTrue(addrTags.any { it is ClipboardTag.Address })
    }

    @Test
    fun sensitiveSourcesAndPasswordFieldsAreIgnored() {
        assertTrue(ClipboardStore.shouldIgnore(sourcePkg = "com.example.app", isPasswordField = true))
        assertTrue(ClipboardStore.shouldIgnore(sourcePkg = "com.example.app", isSensitiveExtra = true))
        assertTrue(ClipboardStore.shouldIgnore(sourcePkg = "com.x8bit.bitwarden"))
        assertTrue(ClipboardStore.shouldIgnore(sourcePkg = "com.agilebits.onepassword"))
        assertFalse(ClipboardStore.shouldIgnore(sourcePkg = "com.whatsapp"))
    }

    @Test
    fun luhnCardNumbersAreFlaggedAsEphemeral() {
        // Test kart numarası (Luhn geçerli)
        assertTrue(ClipboardStore.isEphemeralSecret("4532 0151 1283 0366"))
        assertFalse(ClipboardStore.isEphemeralSecret("4532 0151 1283 0367"))
        assertFalse(ClipboardStore.isEphemeralSecret("Fatura tutarı 12500 TL"))
    }

    @Test
    fun templatePlaceholdersExtractAndFillCleanly() {
        val tpl = "Merhaba {Müşteri}, {Hizmet} için teklifimiz {Tutar} TL. {Müşteri} onaylarsa başlayalım."
        assertEquals(listOf("Müşteri", "Hizmet", "Tutar"), ClipboardStore.extractPlaceholders(tpl))
        val filled = ClipboardStore.fillTemplate(
            tpl,
            mapOf("Müşteri" to "Ahmet Bey", "Hizmet" to "Ofis temizliği", "Tutar" to "12.500"),
        )
        assertEquals(
            "Merhaba Ahmet Bey, Ofis temizliği için teklifimiz 12.500 TL. Ahmet Bey onaylarsa başlayalım.",
            filled,
        )
    }

    @Test
    fun binaryImageBytesCoercedToTextAreJunk() {
        // Ekran görüntüsündeki gerçek örnek: JPEG/EXIF baytları metne dökülmüş.
        val exif = "\uFFFD\uFFFD\uFFFD\uFFFD.ExifMM\u0000*\uFFFDJ \\\uFFFDiRALI-NX1\uFFFD\uFFFD\uFFFD\uFFFD044\uFFFD\uFFFD\uFFFD %Ȓ\uFFFD20"
        assertTrue(ClipboardStore.looksLikeBinaryJunk(exif))
        assertTrue(ClipboardStore.looksLikeBinaryJunk("\u0089PNG\r\n\u001A\n\u0000\u0000\u0000\rIHDR"))
        assertTrue(ClipboardStore.looksLikeBinaryJunk("\uFFFDJFIF\u0000\u0001 bozuk"))

        assertFalse(ClipboardStore.looksLikeBinaryJunk("Merhaba, yarın 10:00'da Kadıköy'deyiz.\nGörüşmek üzere 🙂"))
        assertFalse(ClipboardStore.looksLikeBinaryJunk("Exif verisi nedir? Fotoğrafın çekim bilgileri."))
        // Uzun metinde tek bir bozuk harf kaydı silmemeli.
        assertFalse(ClipboardStore.looksLikeBinaryJunk("Ahmet Y\uFFFDksel ile görüşme notları: teklif hazırlanacak."))
        assertFalse(ClipboardStore.looksLikeBinaryJunk("Sütun1\tSütun2\r\nA\tB"))
    }

    @Test
    fun ibanYalnizsaTaniniyor() {
        org.junit.Assert.assertTrue(ClipboardStore.isIbanOnly("TR12 0001 0012 3456 7890 1234 56"))
        org.junit.Assert.assertTrue(ClipboardStore.isIbanOnly("Ahmed Yüksel\nTR120001001234567890123456"))
        org.junit.Assert.assertFalse(ClipboardStore.isIbanOnly("TR120001001234567890123456 şifre 1234"))
        org.junit.Assert.assertFalse(ClipboardStore.isIbanOnly("merhaba"))
    }

    @Test
    fun boslukluIbanKartSanilmaz() {
        // Bu IBAN'ın dört grubu yan yana Luhn denetiminden de geçiyor.
        val iban = "TR69 0000 0012 3456 7806 1234 56"
        assertFalse(ClipboardStore.isEphemeralSecret(iban))
        assertTrue(ClipboardStore.isEphemeralSecret("$iban\n4532 0151 1283 0366"))
    }

    @Test
    fun adresIcinKapiNumarasiGerekir() {
        fun adres(text: String) = ClipboardStore.detectTags(text).any { it is ClipboardTag.Address }
        assertFalse(adres("Daireyi not ettim, yarın bakarız"))
        assertFalse(adres("Fatura no: 12345 ödendi"))
        assertTrue(adres("Çiçek Sokak no 14 Üsküdar"))
        assertTrue(adres("Bahariye Cad. No:7 Kadıköy"))
    }

    @Test
    fun kopyaYasi() {
        val zone = java.time.ZoneId.of("Europe/Istanbul")
        fun at(day: Int, hour: Int) =
            java.time.LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()
        val now = at(23, 22)
        assertEquals("", ClipboardStore.agoText(0L, now, zone))
        assertEquals("şimdi", ClipboardStore.agoText(now - 30_000L, now, zone))
        assertEquals("5 dk", ClipboardStore.agoText(now - 5 * 60_000L, now, zone))
        assertEquals("23 sa", ClipboardStore.agoText(at(22, 23), now, zone))
        assertEquals("dün", ClipboardStore.agoText(at(22, 9), now, zone))
        assertEquals("2 gün", ClipboardStore.agoText(at(21, 23), now, zone))
        assertEquals("3 gün", ClipboardStore.agoText(at(20, 9), now, zone))
    }

    @Test
    fun kaynakKopyaninAnindakiUygulama() {
        val sources = CopySources()
        assertEquals(CopySources.Source("", false), sources.at(5L))
        sources.note(10L, "com.whatsapp", password = false)
        sources.note(20L, "com.banka.mobil", password = false)
        sources.notePassword(25L, password = true)
        sources.note(30L, "com.android.chrome", password = false)
        // Panel tarayıcıdayken açılsa da kopya bankada, şifre kutusunda yapılmış.
        assertEquals(CopySources.Source("com.banka.mobil", true), sources.at(27L))
        assertEquals("com.banka.mobil", sources.at(20L).pkg)
        // Bankaya geçmeden önceki kopya banka sayılmasın.
        assertEquals("com.whatsapp", sources.at(19L).pkg)
        assertEquals("com.android.chrome", sources.at(99L).pkg)
        assertEquals("", sources.at(9L).pkg)
    }
}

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
}

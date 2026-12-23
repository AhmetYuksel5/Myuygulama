package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAskTitleTest {
    // Geçmişte ve balonda modele giden yönerge değil düğmenin adı görünsün.
    @Test fun hazirDugmeAdiylaGorunur() {
        assertEquals("Öğret", ScreenAskSettings.titleOf(ScreenAskSettings.LEARN_TAG + "Öğretmen gibi davran"))
        assertEquals("Detaylandır", ScreenAskSettings.titleOf(ScreenAskSettings.DETAIL_PROMPT))
        assertEquals("Çevir", ScreenAskSettings.titleOf(ScreenAskSettings.Action.TRANSLATE.prompt))
    }

    @Test fun kendiSorusuAynenKalir() {
        assertEquals("Bu ne demek?", ScreenAskSettings.titleOf("Bu ne demek?"))
        assertEquals("takvim", ScreenAskSettings.titleOf("takvim"))
        assertEquals("Çevir", ScreenAskSettings.titleOf("Çevir"))
    }

    // Tanı satırına kullanıcının yazdığı uzun metin girmesin.
    @Test fun taniSatirindaUzunYaziYok() {
        assertEquals("\"Mesaj\"", VoiceTyping.fieldForLog("Mesaj"))
        val uzun = "Bu mesajın içeriği kayda hiç girmemeli, yalnız boyu yazılmalı."
        assertEquals("<${uzun.length} harf>", VoiceTyping.fieldForLog(uzun))
        assertFalse("satır" in VoiceTyping.fieldForLog("iki\nsatır"))
        assertTrue(VoiceTyping.fieldForLog("").isNotEmpty())
    }

    // Chrome'da seçim, kart açılırken kapanıyor: ilk düğme yine o seçim için olmalı.
    @Test fun acilistakiSecimSurer() {
        fun sor(selected: Boolean = true, repeated: Boolean = false, fresh: Boolean = false, same: Boolean = false) =
            ScreenAskSettings.keepsSelection(selected, repeated, fresh) { same }
        assertTrue(sor(fresh = true))
        // Seçim çevrildi, sonra başka bir düğme: sayfa aynıysa yine o seçim.
        assertTrue(sor(same = true))
        // Sayfa kaydırıldı ya da aynı düğmeye yine basıldı: bütün ekran.
        assertFalse(sor(same = false))
        assertFalse(sor(repeated = true, same = true))
        assertFalse(sor(selected = false, fresh = true))
    }
}

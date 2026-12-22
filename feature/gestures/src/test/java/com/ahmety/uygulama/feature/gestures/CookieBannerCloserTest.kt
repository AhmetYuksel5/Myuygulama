package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieBannerCloserTest {

    private fun reject(text: String) = CookieBannerCloser.isReject(CookieBannerCloser.normalize(text))
    private fun accept(text: String) = CookieBannerCloser.isAccept(CookieBannerCloser.normalize(text))

    @Test
    fun `buyuk I iceren Ingilizce dugmeler taniniyor`() {
        listOf("I decline", "DECLINE", "ONLY ESSENTIAL", "Reject all", "REJECT ALL")
            .forEach { assertTrue(it, reject(it)) }
        listOf("Yalnızca gerekli çerezler", "YALNIZCA GEREKLİ", "Tümünü Reddet", "Reddediyorum ✕")
            .forEach { assertTrue(it, reject(it)) }
        listOf("Accept all", "TÜM ÇEREZLERİ KABUL ET", "Tümünü kabul et", "Alle akzeptieren")
            .forEach { assertTrue(it, accept(it)) }
    }

    @Test
    fun `cerez sozu gecmeyen onaylar cerez bildirimi sayilmiyor`() {
        listOf(
            "Kişisel verilerimin işlenmesine izin veriyorum",
            "Gizlilik politikası",
            "Ayşe Yılmaz yıllık izin talebi",
        ).forEach { assertFalse(it, CookieBannerCloser.mentionsCookies(it)) }
        assertTrue(CookieBannerCloser.mentionsCookies("Bu site ÇEREZ kullanır"))
        assertTrue(CookieBannerCloser.mentionsCookies("WE USE COOKIES"))
    }

    @Test
    fun `alt bilgideki baglanti bildirim degil`() {
        assertFalse(CookieBannerCloser.isNotice("Çerez politikası", clickable = true))
        assertFalse(CookieBannerCloser.isNotice("Çerez politikası", clickable = false))
        assertFalse(CookieBannerCloser.isNotice("Çerez ve kişisel veri aydınlatma metni", clickable = true))
        assertTrue(CookieBannerCloser.isNotice("We use cookies and data to", clickable = false))
    }

    @Test
    fun `bos taramalar arasi aciliyor`() {
        assertEquals(
            listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L),
            (1..7).map(CookieBannerCloser::backoff),
        )
        assertEquals(30_000L, CookieBannerCloser.backoff(500))
    }
}

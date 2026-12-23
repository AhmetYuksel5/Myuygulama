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

    /** Sahte sayfa düğümü: yazı, dokunulur mu, çocuklar. */
    private class Node(val text: String = "", val clickable: Boolean = false, vararg val kids: Node) {
        var parent: Node? = null

        init {
            kids.forEach { it.parent = this }
        }
    }

    private fun button(text: String) = Node(text, true)
    private fun box(vararg kids: Node) = Node("", false, *kids)

    private fun all(node: Node): List<Node> = listOf(node) + node.kids.flatMap { all(it) }

    /** Sayfadaki ilk reddetme düğmesine basılır mıydı. */
    private fun presses(page: Node): Boolean {
        val target = all(page).first { it.clickable && reject(it.text) }
        return CookieBannerCloser.isCookieDialog(
            target,
            CookieBannerCloser.normalize(target.text),
            parentOf = { it.parent },
            childrenOf = { it.kids.asSequence() },
            rawOf = { it.text },
            clickableOf = { it.clickable },
        )
    }

    private val notice = "Bu site deneyiminizi iyileştirmek için çerez kullanıyor."

    @Test
    fun `gercek cerez pencereleri kapatiliyor`() {
        val beside = box(Node(notice), button("Tümünü kabul et"), button("Reddet"))
        val split = box(
            box(Node("Çerezler"), Node(notice), button("Çerez politikası")),
            box(button("Çerez ayarları"), box(button("Reddet"), button("Kabul et"))),
        )
        val necessary = box(Node("Çerezler"), box(button("Yalnızca gerekli"), button("Tümünü kabul et")))
        listOf(beside, split, necessary).forEach {
            assertTrue(presses(it))
            assertTrue(presses(box(box(Node("Haber başlığı")), box(it))))
        }
    }

    @Test
    fun `sayfanin kendi reddet dugmesine basilmiyor`() {
        val invite = box(Node("Toplantı daveti"), button("Kabul et"), button("Reddet"))
        // Sayfanın altında ayrı bir çerez şeridi: onun düğmesi kendi içinde.
        assertFalse(presses(box(invite, box(Node(notice), button("Tamam")))))
        assertFalse(presses(box(invite, box(Node(notice), button("Çerezleri kabul et")))))
        assertFalse(presses(box(box(button("Katıl"), button("Reddet")), box(Node(notice), button("Kabul et")))))
        // Onay listesi: aynı düğmeden satır satır var.
        fun row() = box(Node("Yıllık izin"), button("Onayla"), button("Reddet"))
        assertFalse(presses(box(box(row(), row()), Node(notice))))
        // Alt bilgide yalnız bağlantı.
        assertFalse(presses(box(invite, box(button("Çerez politikası")))))
    }
}

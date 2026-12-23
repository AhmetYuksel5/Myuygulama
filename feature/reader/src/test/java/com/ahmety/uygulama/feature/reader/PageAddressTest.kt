package com.ahmety.uygulama.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageAddressTest {

    @Test
    fun `basligin yanindaki adres ayiklanir`() {
        assertEquals("https://site.com/a", PageAddress.normalize("Güzel yazı https://site.com/a"))
        assertEquals("https://site.com/a", PageAddress.normalize("Başlık\nhttps://site.com/a"))
    }

    @Test
    fun `cumlenin noktalamasi adrese katilmaz`() {
        assertEquals("https://site.com/a", PageAddress.find("Bak: https://site.com/a."))
        assertEquals("https://site.com/a", PageAddress.find("(https://site.com/a)"))
        assertEquals("https://site.com/a", PageAddress.find("(https://site.com/a)."))
        assertEquals("https://site.com/a?b=c", PageAddress.find("https://site.com/a?b=c"))
    }

    @Test
    fun `adresin kendi ayraci kalir`() {
        val wiki = "https://en.wikipedia.org/wiki/Mercury_(planet)"
        assertEquals(wiki, PageAddress.find(wiki))
        assertEquals(wiki, PageAddress.find("($wiki)"))
    }

    @Test
    fun `tek basina yapistirilan adres kesme isaretinde bolunmez`() {
        val cat = "https://en.wikipedia.org/wiki/Schrodinger's_cat"
        assertEquals(cat, PageAddress.normalize(" $cat "))
        assertEquals("https://site.com/a", PageAddress.normalize("https://site.com/a."))
    }

    @Test
    fun `ciplak adres tamamlanir`() {
        assertEquals("https://site.com/yazi", PageAddress.normalize(" site.com/yazi "))
        assertEquals("https://site.com/git?u=https://b.com", PageAddress.normalize("site.com/git?u=https://b.com"))
        assertEquals("Https://site.com", PageAddress.normalize("Https://site.com"))
    }

    @Test
    fun `adres olmayan metin reddedilir`() {
        assertNull(PageAddress.normalize(""))
        assertNull(PageAddress.normalize("merhaba"))
        assertNull(PageAddress.normalize("Bu bir cümle. Adres yok."))
    }

    @Test
    fun `ayni sitede kalan yonlendirmede istenen adres durur`() {
        assertEquals(
            "http://site.com/a",
            PageAddress.toKeep("http://site.com/a", "https://www.site.com/a/?utm=x"),
        )
        assertEquals("https://site.com/a", PageAddress.toKeep("https://t.co/xyz", "https://site.com/a"))
        assertEquals(
            "http://feeds.site.com/~3/x",
            PageAddress.toKeep("http://feeds.site.com/~3/x", "https://site.com/a"),
        )
    }

    @Test
    fun `sayfa olmayan tur elenir`() {
        assertTrue(PageAddress.isPage(null))
        assertTrue(PageAddress.isPage("text/html"))
        assertTrue(PageAddress.isPage("application/xhtml+xml"))
        assertFalse(PageAddress.isPage("application/pdf"))
        assertFalse(PageAddress.isPage("image/jpeg"))
    }
}

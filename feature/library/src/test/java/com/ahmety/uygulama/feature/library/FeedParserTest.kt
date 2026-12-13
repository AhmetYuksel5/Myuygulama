package com.ahmety.uygulama.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gerçek akışlardan (2026-12-13) kısaltılmış örneklerle ayrıştırma. */
class FeedParserTest {

    private fun parse(name: String, base: String): List<RawFeedItem> =
        javaClass.getResourceAsStream("/feeds/$name")!!.use { FeedParser.parse(it, base) }

    @Test
    fun substack_tamMetinGorselVeAltBaslik() {
        val items = parse("substack_stulberg.xml", "https://www.bradstulberg.org")
        assertEquals(2, items.size)
        val first = items[0]
        assertEquals("How Health Trackers Hurt Your Performance", first.title)
        assertTrue(first.link.startsWith("https://www.bradstulberg.org/p/"))
        assertTrue(first.published > 0)
        assertNotNull(first.imageUrl)
        assertTrue(first.imageUrl!!.startsWith("https://"))
        // content:encoded tam yazı; description alt başlık.
        assertTrue(FeedText.wordCount(first.bodyText) > 400)
        assertTrue(FeedText.wordCount(first.summaryText) in 3..80)
        assertFalse(first.bodyText.contains("<p"))
    }

    @Test
    fun wordpress_icerikVeTarih() {
        val items = parse("wordpress_calnewport.xml", "https://calnewport.com")
        assertEquals(3, items.size)
        assertEquals("The Anthropic IPO Concerns Me", items[0].title)
        assertTrue(items.all { it.link.startsWith("https://calnewport.com/") })
        assertTrue(items.all { it.published > 0 })
        assertTrue(items.all { FeedText.wordCount(it.bodyText) > 300 })
        assertFalse(items[0].bodyText.contains("&#8217;"))
    }

    @Test
    fun hbr_onekliAtomVeGoreliBaglanti() {
        val items = parse("hbr.xml", "https://hbr.org")
        assertEquals(6, items.size)
        val first = items[0]
        assertEquals("Which Risks Deserve Your Attention?", first.title)
        // Akışta "/2026/12/which-risks-..." göreli geliyor.
        assertEquals("https://hbr.org/2026/12/which-risks-deserve-your-attention", first.link)
        assertTrue(first.published > 0)
        assertTrue(first.imageUrl!!.startsWith("https://hbr.org/resources/images/"))
        assertTrue("Risk management" in first.categories)
        assertTrue(first.summaryText.startsWith("Too often companies"))
    }

    @Test
    fun atom_icerikVeMedya() {
        val items = parse("atom_dynomight.xml", "https://dynomight.net")
        assertEquals(1, items.size)
        assertTrue(items[0].link.startsWith("https://dynomight.net/"))
        assertTrue(items[0].published > 0)
        assertTrue(FeedText.wordCount(items[0].bodyText) > 500)
    }

    @Test
    fun goreliBaglantiTamamlanirVeHttpsOlur() {
        assertEquals("https://hbr.org/2026/12/x", FeedParser.resolve("https://hbr.org", "/2026/12/x"))
        assertEquals("https://hbr.org/a", FeedParser.resolve("http://hbr.org", "/a"))
        assertEquals("https://ex.com/p", FeedParser.resolve("https://hbr.org", "http://ex.com/p"))
        assertEquals(null, FeedParser.resolve("https://hbr.org", "mailto:a@b.c"))
        assertEquals(null, FeedParser.resolve("https://hbr.org", " "))
    }

    @Test
    fun tarihBicimleri() {
        assertTrue(FeedParser.parseDate("Tue, 08 Dec 2026 12:00:00 GMT") > 0)
        assertTrue(FeedParser.parseDate("Mon, 23 Nov 2026 14:21:34 +0000") > 0)
        assertTrue(FeedParser.parseDate("2026-12-11T13:15:06Z") > 0)
        assertTrue(FeedParser.parseDate("2026-12-12T10:45:29-05:00") > 0)
        assertEquals(0L, FeedParser.parseDate("dün"))
    }

    @Test
    fun bozukAkisHataVerirAmaYutulabilir() {
        val bad = "<rss><channel><item><title>x</title>".byteInputStream()
        assertTrue(runCatching { FeedParser.parse(bad, "https://a.b") }.isFailure)
    }
}

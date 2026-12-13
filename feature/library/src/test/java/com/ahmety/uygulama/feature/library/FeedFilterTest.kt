package com.ahmety.uygulama.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedFilterTest {

    private val day = 86_400_000L
    private val now = 1_797_000_000_000L // 2026-12-13 civarı

    private fun parse(name: String, base: String): List<RawFeedItem> =
        javaClass.getResourceAsStream("/feeds/$name")!!.use { FeedParser.parse(it, base) }

    private fun source(name: String) = FeedSources.ALL.first { it.name == name }

    private fun item(source: String, title: String, ageDays: Long, url: String = "https://x.com/" + title.hashCode()) =
        FeedItem(title = title, source = source, url = url, published = now - ageDays * day)

    @Test
    fun baslikKaraListesi() {
        listOf(
            "10 Ways to Be More Productive",
            "Eight Ways to Love Your Imperfect Country",
            "The Best Laptops for 2026",
            "Black Friday deals on notebooks",
            "Sponsored: Try our app",
            "[Outliers] K.C. Irving: Competing with Giants",
            "Podcast: Steve on focus",
            "Weekly reading list #42",
            "Open thread",
            "Enroll now in my course",
            "Haftalık Burç Yorumları: 14 – 20 Aralık",
            "Your Happiness Calendar for December 2026",
            "Our Favorite Books of 2026",
            "My Next Decision Making Class Launches January 25th!",
            "The 10 Most Popular HBR Articles of November 2026",
        ).forEach { assertTrue(it, FeedFilter.titleBlocked(it)) }
        listOf(
            "The Good Thing About Hard Things",
            "How Health Trackers Hurt Your Performance",
            "Of course you can focus",
            "The links between sleep and memory",
            "4 Mistakes to Avoid When Launching a Breakthrough Product",
        ).forEach { assertFalse(it, FeedFilter.titleBlocked(it)) }
    }

    @Test
    fun videoVePodcastAdresleriDuser() {
        assertTrue(FeedFilter.urlBlocked("https://aeon.co/videos/step-inside"))
        assertTrue(FeedFilter.urlBlocked("https://psyche.co/films/x"))
        assertFalse(FeedFilter.urlBlocked("https://aeon.co/essays/mach-vs-planck"))
    }

    @Test
    fun konuListesi() {
        assertTrue(FeedFilter.onTopic("Help Your Employees Reclaim Focus", ""))
        assertTrue(FeedFilter.onTopic("What ‘Mindfulness’ Misses", ""))
        assertTrue(FeedFilter.onTopic("Özgüven eksikliği ile mücadele etmenin pratik yolları", ""))
        assertTrue(FeedFilter.onTopic("Post-Luddism: işini kaybetme korkusu psikolojiyi nasıl etkiliyor", ""))
        assertTrue(FeedFilter.onTopic("Why Aren’t Activist Investors Targeting Nvidia?", "", listOf("Decision making and problem solving")))
        assertFalse(FeedFilter.onTopic("Why Aren’t Activist Investors Targeting Nvidia?", "Shareholders have stayed away from the chipmaker."))
        assertFalse(FeedFilter.onTopic("Saving the Worst Highway in America", "The BQE is falling apart, sometimes literally."))
        // "rest" gibi kısa kökler sözcük içinde eşleşmesin.
        assertFalse(FeedFilter.onTopic("A new restaurant in town", "interesting food"))
    }

    @Test
    fun hbr_konuSuzgeciVeGoreliBaglanti() {
        val hbr = source("Harvard Business Review")
        val accepted = parse("hbr.xml", hbr.site).mapNotNull { FeedFilter.accept(it, hbr) }
        val titles = accepted.map { it.title }
        assertTrue("Help Your Employees Reclaim Focus" in titles)
        assertTrue("From Functional Expert to Strategic Thinker" in titles)
        assertFalse("Can Nvidia’s Board Govern Jensen Huang?" in titles)
        assertTrue(accepted.all { it.url.startsWith("https://hbr.org/") })
        // Özet akışında uzunluk bilinmiyor, kelime sayısı 0 kalıyor.
        assertTrue(accepted.all { it.words == 0 && it.excerpt.isNotBlank() })
    }

    @Test
    fun substack_ucretliOnizlemeDuser() {
        val src = source("Experimental History")
        val raws = parse("substack_experimental_history.xml", src.site)
        val teaser = raws.first { it.title == "Only insane people use the internet" }
        assertTrue(FeedFilter.isPaywallTeaser(teaser.bodyText))
        assertNull(FeedFilter.accept(teaser, src))
        val writing = raws.first { it.title == "Everything I know about writing" }
        assertNull(FeedFilter.accept(writing, src))
        val full = raws.first { it.title.startsWith("Life has seven secrets") }
        assertFalse(FeedFilter.isPaywallTeaser(full.bodyText))
        val ok = FeedFilter.accept(full, src)
        assertNotNull(ok)
        assertTrue(ok!!.words >= FeedFilter.MIN_WORDS)
    }

    @Test
    fun ucretliYaziIfadesi() {
        assertTrue(FeedFilter.isPaywallTeaser("A short intro. This post is for paid subscribers. Upgrade"))
        assertTrue(FeedFilter.isPaywallTeaser("Some words here. Keep reading with a 7-day free trial"))
        assertFalse(FeedFilter.isPaywallTeaser("word ".repeat(500) + "paid subscribers"))
    }

    @Test
    fun uzunlukSiniriTamMetinAkisinda() {
        // Farnam Street listeden çıktı (akışı yalnız podcast); örnek yine
        // tam metinli bir WordPress akışı olarak işe yarıyor.
        val fs = FeedSource("Farnam Street", "https://fs.blog/feed/", "https://fs.blog", FeedCategory.DECISION)
        val raws = parse("wordpress_fs.xml", fs.site)
        val accepted = raws.mapNotNull { FeedFilter.accept(it, fs) }.map { it.title }
        // [Outliers] karalistede, Ryan Serhant 326 kelimelik video sayfası.
        assertFalse(accepted.any { it.startsWith("[Outliers]") })
        assertFalse(accepted.any { it.startsWith("Ryan Serhant") })

        val short = RawFeedItem("A fine essay", "https://fs.blog/x", now, null, "word ".repeat(300), "", emptyList())
        assertNull(FeedFilter.accept(short, fs))
        val long = short.copy(bodyText = "word ".repeat(900))
        assertEquals(900, FeedFilter.accept(long, fs)!!.words)
        // Özet akışında kısa gövde düşmüyor: yazı açılınca çekiliyor.
        assertNotNull(FeedFilter.accept(short.copy(summaryText = "A meditation on attention and the self in modern life."), source("Psyche")))
    }

    @Test
    fun indigo_burcDuserKonuKalir() {
        val src = source("İndigo Dergisi")
        val accepted = parse("wordpress_indigo.xml", src.site).mapNotNull { FeedFilter.accept(it, src) }.map { it.title }
        assertFalse(accepted.any { it.contains("Burç") })
        assertTrue(accepted.any { it.startsWith("Özgüven eksikliği") })
    }

    @Test
    fun haftalikSinir() {
        val items = (0 until 10).map { item("HBR", "Post $it", ageDays = it.toLong() / 3) } +
            (0 until 2).map { item("Cal Newport", "Cal $it", ageDays = it.toLong()) }
        val capped = FeedFilter.capPerWeek(items, now)
        assertEquals(3, capped.count { it.source == "HBR" })
        assertEquals(2, capped.count { it.source == "Cal Newport" })
        // En yeniler kalıyor.
        assertEquals(setOf("Post 0", "Post 1", "Post 2"), capped.filter { it.source == "HBR" }.map { it.title }.toSet())

        val twoWeeks = (0 until 14).map { item("HBR", "P$it", ageDays = it.toLong()) }
        assertEquals(6, FeedFilter.capPerWeek(twoWeeks, now).size)
    }

    @Test
    fun tekrarAyiklama() {
        val a = item("Atlantic", "The Austerity Economy Is Coming", 1, "https://www.theatlantic.com/ideas/2026/12/x/689563/?utm_source=feed")
        val b = item("Atlantic", "Another title", 1, "https://theatlantic.com/ideas/2026/12/x/689563/")
        val c = item("Annie Duke", "Making Better Decisions in a Data-Rich World", 2, "https://annieduke.substack.com/p/one")
        val d = item("Annie Duke", "Making better decisions in a data-rich world!", 3, "https://annieduke.substack.com/p/two")
        val out = FeedFilter.dedupe(listOf(a, b, c, d))
        assertEquals(listOf(a, c), out)
        assertEquals(
            "https://www.theatlantic.com/ideas/2026/12/x/689563/",
            FeedFilter.normalizeUrl(a.url, keepCase = true),
        )
        assertEquals("https://example.com/p?id=3", FeedFilter.normalizeUrl("https://www.Example.com/p?utm_source=x&id=3#top"))
    }

    @Test
    fun siralamaTazelikVeAgirlik() {
        val fresh = item("A", "Fresh", 0)
        val old = item("B", "Old", 40)
        val ranked = FeedFilter.rank(listOf(old, fresh), mapOf("A" to 1.0, "B" to 1.2), now)
        assertEquals(listOf(fresh, old), ranked)
    }

    @Test
    fun secimUcBesYasindanEskiyiAtar() {
        val src = source("Cal Newport")
        val body = "word ".repeat(800)
        val recent = RawFeedItem("Recent essay", "https://calnewport.com/a", now - day, null, body, "", emptyList())
        val ancient = recent.copy(title = "Ancient essay", link = "https://calnewport.com/b", published = now - 400 * day)
        val out = FeedFilter.select(listOf(src to listOf(recent, ancient)), now)
        assertEquals(listOf("Recent essay"), out.map { it.title })
    }

    @Test
    fun akisSagligi() {
        var h = FeedHealth()
        assertTrue(h.shouldFetch(now))
        h = h.failed(now).failed(now).failed(now)
        assertFalse(h.shouldFetch(now + day / 2))
        assertTrue(h.shouldFetch(now + day + 1))
        h = h.succeeded(now, newest = now - 200 * day)
        assertEquals(0, h.failures)
        // 180 günden uzun sessiz: haftada bir denenir.
        assertFalse(h.shouldFetch(now + day))
        assertTrue(h.shouldFetch(now + 8 * day))
        val map = mapOf("https://a.b/feed" to h)
        assertEquals(map, FeedHealth.decode(FeedHealth.encode(map)))
        assertTrue(FeedHealth.decode("bozuk satır").isEmpty())
    }

    @Test
    fun girisMetni() {
        val text = FeedText.htmlToText("<p>Hello &amp; welcome&#8217;s</p><script>x()</script><p>Second</p>")
        assertEquals("Hello & welcome’s\nSecond", text)
        val ex = FeedText.excerpt("word ".repeat(100))
        assertTrue(ex.endsWith("…") && ex.length <= 262)
        assertEquals("An essay.", FeedText.excerpt("An essay. The post X appeared first on Farnam Street."))
    }

    @Test
    fun sponsorluGirisVeYazarSatiri() {
        val hbr = source("Harvard Business Review")
        val sponsored = RawFeedItem(
            "Why Skills Determine Who Controls AI", "https://hbr.org/sponsored/x", now, null,
            "Sponsor Content from AWS.", "Sponsor Content from AWS and Moody’s.", listOf("Leadership"),
        )
        assertNull(FeedFilter.accept(sponsored, hbr))
        val zen = RawFeedItem(
            "Letting Go of Regrets", "https://zenhabits.net/regrets/", now, null,
            "By Leo Babauta As I write this, darkness comes early.", "", emptyList(),
        )
        assertEquals("As I write this, darkness comes early.", FeedFilter.leadText(zen))
        val indigo = zen.copy(title = "Uykusuzluk neden olur?", bodyText = "Uykusuzluk neden olur? Uyku bozukluğu yaygın.")
        assertEquals("Uyku bozukluğu yaygın.", FeedFilter.leadText(indigo))
    }

    @Test
    fun podcastYoluHerYerdeDuser() {
        assertTrue(FeedFilter.urlBlocked("https://fs.blog/knowledge-project-podcast/ron-johnson/"))
        assertTrue(FeedFilter.urlBlocked("https://example.com/podcasts/ep-12/"))
        assertFalse(FeedFilter.urlBlocked("https://calnewport.com/on-the-value-of-slow-work/"))
        val fs = FeedSource("Farnam Street", "https://fs.blog/feed/", "https://fs.blog", FeedCategory.DECISION)
        val ep = RawFeedItem("Ron Johnson: Building Retail", "https://fs.blog/knowledge-project-podcast/ron-johnson/", now, null, "word ".repeat(2000), "", emptyList())
        assertNull(FeedFilter.accept(ep, fs))
    }

    @Test
    fun psycheAeonKunyesiAtilir() {
        val psyche = "Research on mind wandering challenges the idea that a wandering mind is a failing mind - by Jennifer M Windt & Manuela Kirberg Read on Psyche"
        assertEquals("Research on mind wandering challenges the idea that a wandering mind is a failing mind", FeedText.excerpt(psyche))
        val aeon = "Why boredom may be the most useful feeling we have – by Jane Doe Read on Aeon"
        assertEquals("Why boredom may be the most useful feeling we have", FeedText.excerpt(aeon))
        assertEquals("Stand by me. Read on.", FeedText.excerpt("Stand by me. Read on."))
    }

    @Test
    fun kaynakListesiTemiz() {
        val urls = FeedSources.ALL.map { it.url }
        assertFalse(urls.any { "fs.blog" in it || "channel/health" in it || "evrimagaci" in it })
        assertEquals(urls.size, urls.toSet().size)
    }
}

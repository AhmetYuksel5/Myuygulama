package com.ahmety.uygulama.feature.library

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Locale

/** Akıştan gelen tek bir yazı. */
internal data class FeedItem(
    val title: String,
    val source: String,
    val url: String,
    val published: Long,
)

/**
 * Pocket'taki "Keşfet" listesi: seçilmiş sitelerin RSS/Atom akışlarından
 * sürekli yenilenen okumalar.
 *
 * Kullanıcı elle seçilmiş sabit listeyi bir süre sonra bitirdiği için
 * canlı bir kaynak istedi: verimlilik, kişisel gelişim, psikoloji ve aşırı
 * teknik olmayan teknoloji. Hepsi ücretsiz, anahtar istemeyen akışlar.
 * Sonuç dosyaya önbelleğe alınıyor: sayfa her açıldığında ağ beklenmesin,
 * internet yokken de son liste görünsün. Altı saatte bir tazeleniyor.
 */
internal object ReadingFeed {

    private data class Source(val name: String, val url: String)

    // Her site en fazla birkaç yazıyla katılıyor; çok yazan bir haber sitesi
    // listeyi tek başına doldurmasın.
    private val SOURCES = listOf(
        Source("James Clear", "https://jamesclear.com/feed"),
        Source("Farnam Street", "https://fs.blog/feed/"),
        Source("Ness Labs", "https://nesslabs.com/feed"),
        Source("Cal Newport", "https://www.calnewport.com/feed/"),
        Source("Zen Habits", "https://zenhabits.net/feed"),
        Source("Raptitude", "https://www.raptitude.com/feed/"),
        Source("Mark Manson", "https://markmanson.net/feed"),
        Source("Wait But Why", "https://waitbutwhy.com/feed"),
        Source("Psyche", "https://psyche.co/feed"),
        Source("Aeon", "https://aeon.co/feed.rss"),
        Source("The Atlantic", "https://www.theatlantic.com/feed/channel/health/"),
        Source("Wired Ideas", "https://www.wired.com/feed/category/ideas/latest/rss"),
        Source("MIT Technology Review", "https://www.technologyreview.com/feed/"),
        Source("The Verge", "https://www.theverge.com/rss/index.xml"),
        Source("Lifehacker", "https://lifehacker.com/feed/rss"),
    )

    private const val PER_SOURCE = 4
    private const val MAX_ITEMS = 40
    private const val TTL_MS = 6 * 60 * 60 * 1000L
    private const val CACHE_FILE = "reading_feed.json"

    /** Önbellekteki liste; yoksa boş. Ağ beklemeden ilk çizim için. */
    suspend fun cached(context: Context): List<FeedItem> = withContext(Dispatchers.IO) {
        runCatching { decode(cacheFile(context).readText()) }.getOrDefault(emptyList())
    }

    /** Önbellek eskiyse (ya da [force]) akışları yeniden çeker; başarısızsa eldekini döner. */
    suspend fun refresh(context: Context, force: Boolean = false): List<FeedItem> = withContext(Dispatchers.IO) {
        val file = cacheFile(context)
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < TTL_MS
        val old = cached(context)
        if (fresh && !force && old.isNotEmpty()) return@withContext old

        val fetched = coroutineScope {
            SOURCES.map { src ->
                async { withTimeoutOrNull(15_000) { runCatching { fetch(src) }.getOrNull() }.orEmpty() }
            }.awaitAll()
        }
        // Siteler sırayla dizilsin diye her siteden en yeni yazılar tek tek
        // harmanlanıyor; düz tarih sırası her saat yazan sitelere kalırdı.
        val mixed = buildList {
            val lists = fetched.map { it.sortedByDescending(FeedItem::published).take(PER_SOURCE) }
            for (i in 0 until PER_SOURCE) lists.forEach { l -> l.getOrNull(i)?.let(::add) }
        }.distinctBy { it.url }.take(MAX_ITEMS)

        if (mixed.isEmpty()) return@withContext old
        runCatching { file.writeText(encode(mixed)) }
        mixed
    }

    private fun cacheFile(context: Context) = File(context.filesDir, CACHE_FILE)

    private fun fetch(src: Source): List<FeedItem> {
        val conn = URL(src.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.instanceFollowRedirects = true
        // Bazı siteler kimliksiz istemciyi 403 ile geri çeviriyor.
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) MyUygulama")
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            conn.inputStream.use { parse(it, src.name) }
        } finally {
            conn.disconnect()
        }
    }

    /** RSS (item/link/pubDate) ve Atom (entry/link@href/updated) birlikte okunuyor. */
    private fun parse(input: java.io.InputStream, source: String): List<FeedItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val out = ArrayList<FeedItem>()
        var inItem = false
        var title = ""
        var link = ""
        var date = 0L
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "item", "entry" -> {
                        inItem = true; title = ""; link = ""; date = 0L
                    }
                    "title" -> if (inItem) title = parser.nextText().trim()
                    "link" -> if (inItem) {
                        val href = parser.getAttributeValue(null, "href")
                        val rel = parser.getAttributeValue(null, "rel")
                        if (href != null) {
                            if (link.isEmpty() || rel == "alternate") link = href
                        } else {
                            val text = parser.nextText().trim()
                            if (text.isNotEmpty()) link = text
                        }
                    }
                    "pubDate", "published", "updated", "dc:date" -> if (inItem && date == 0L) {
                        date = parseDate(parser.nextText().trim())
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == "item" || parser.name == "entry") {
                    inItem = false
                    if (title.isNotEmpty() && link.startsWith("http")) {
                        out += FeedItem(cleanTitle(title), source, link, date)
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun cleanTitle(raw: String): String = raw
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&#8217;", "’").replace("&#8216;", "‘")
        .replace("&#8220;", "“").replace("&#8221;", "”").replace("&#8211;", "–")
        .replace("&#8212;", "—").replace("&quot;", "\"").replace("&#039;", "'")
        .trim()

    private fun parseDate(text: String): Long {
        runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss Z")) {
            runCatching { return SimpleDateFormat(pattern, Locale.US).parse(text)!!.time }
        }
        return 0L
    }

    private fun encode(items: List<FeedItem>): String = JSONArray().apply {
        items.forEach {
            put(JSONObject().put("t", it.title).put("s", it.source).put("u", it.url).put("p", it.published))
        }
    }.toString()

    private fun decode(json: String): List<FeedItem> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            FeedItem(o.getString("t"), o.getString("s"), o.getString("u"), o.optLong("p"))
        }
    }
}

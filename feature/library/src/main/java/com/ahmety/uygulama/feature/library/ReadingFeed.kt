package com.ahmety.uygulama.feature.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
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

/** Pocket Keşfet kategorileri. */
internal enum class FeedCategory(val id: String, val label: String) {
    ALL("all", "Tümü"),
    PRODUCTIVITY("productivity", "Verimlilik"),
    PSYCHOLOGY("psychology", "Psikoloji"),
    GROWTH("growth", "Kişisel gelişim"),
    TECH("tech", "Teknoloji"),
    ;

    companion object {
        fun fromId(id: String?): FeedCategory = entries.firstOrNull { it.id == id } ?: GROWTH
    }
}

/** Akıştan gelen tek bir yazı. */
internal data class FeedItem(
    val title: String,
    val source: String,
    val url: String,
    val published: Long,
    val category: FeedCategory = FeedCategory.GROWTH,
    val imageUrl: String? = null,
)

/**
 * Pocket'taki "Keşfet" listesi: seçilmiş sitelerin RSS/Atom akışlarından
 * kategorili ve görselli olarak sürekli yenilenen okumalar.
 */
internal object ReadingFeed {

    private data class Source(val name: String, val url: String, val category: FeedCategory)

    private val SOURCES = listOf(
        Source("James Clear", "https://jamesclear.com/feed", FeedCategory.PRODUCTIVITY),
        Source("Cal Newport", "https://www.calnewport.com/feed/", FeedCategory.PRODUCTIVITY),
        Source("Zen Habits", "https://zenhabits.net/feed", FeedCategory.PRODUCTIVITY),
        Source("Lifehacker", "https://lifehacker.com/feed/rss", FeedCategory.PRODUCTIVITY),
        Source("Psyche", "https://psyche.co/feed", FeedCategory.PSYCHOLOGY),
        Source("Aeon", "https://aeon.co/feed.rss", FeedCategory.PSYCHOLOGY),
        Source("The Atlantic", "https://www.theatlantic.com/feed/channel/health/", FeedCategory.PSYCHOLOGY),
        Source("Farnam Street", "https://fs.blog/feed/", FeedCategory.GROWTH),
        Source("Ness Labs", "https://nesslabs.com/feed", FeedCategory.GROWTH),
        Source("Raptitude", "https://www.raptitude.com/feed/", FeedCategory.GROWTH),
        Source("Mark Manson", "https://markmanson.net/feed", FeedCategory.GROWTH),
        Source("Wait But Why", "https://waitbutwhy.com/feed", FeedCategory.GROWTH),
        Source("Wired Ideas", "https://www.wired.com/feed/category/ideas/latest/rss", FeedCategory.TECH),
        Source("MIT Technology Review", "https://www.technologyreview.com/feed/", FeedCategory.TECH),
        Source("The Verge", "https://www.theverge.com/rss/index.xml", FeedCategory.TECH),
    )

    private const val PER_SOURCE = 8
    private const val MAX_ITEMS = 96
    private const val TTL_MS = 6 * 60 * 60 * 1000L
    private const val CACHE_FILE = "reading_feed_v2.json"
    private const val DISMISS_PREFS = "merkez_pocket_gizli"
    private const val KEY_DISMISSED = "gizli_urller"

    private val IMG_REGEX = Regex("""<img[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)

    fun dismissed(context: Context): Set<String> =
        context.applicationContext.getSharedPreferences(DISMISS_PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_DISMISSED, emptySet()).orEmpty()

    fun dismiss(context: Context, url: String): Set<String> {
        val next = dismissed(context) + url
        context.applicationContext.getSharedPreferences(DISMISS_PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_DISMISSED, next).apply()
        return next
    }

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
        // Siteler sırayla harmanlanıyor: her siteden en yeni yazılar dengeli dizilsin.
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
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) MyUygulama")
        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            conn.inputStream.use { parse(it, src) }
        } finally {
            conn.disconnect()
        }
    }

    /** RSS ve Atom akışlarını başlık, bağlantı, tarih ve kapak görseliyle okur. */
    private fun parse(input: java.io.InputStream, src: Source): List<FeedItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val out = ArrayList<FeedItem>()
        var inItem = false
        var title = ""
        var link = ""
        var date = 0L
        var image: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.lowercase(Locale.US)) {
                    "item", "entry" -> {
                        inItem = true; title = ""; link = ""; date = 0L; image = null
                    }
                    "title" -> if (inItem) title = parser.nextText().trim()
                    "link" -> if (inItem) {
                        val href = parser.getAttributeValue(null, "href")
                        val rel = parser.getAttributeValue(null, "rel")
                        val type = parser.getAttributeValue(null, "type").orEmpty()
                        if (href != null) {
                            if (rel == "enclosure" && type.startsWith("image/") && image == null) {
                                image = href
                            } else if (link.isEmpty() || rel == "alternate") {
                                link = href
                            }
                        } else {
                            val text = parser.nextText().trim()
                            if (text.isNotEmpty()) link = text
                        }
                    }
                    "media:content", "media:thumbnail" -> if (inItem && image == null) {
                        val u = parser.getAttributeValue(null, "url")
                        if (!u.isNullOrBlank() && u.startsWith("http")) image = u
                    }
                    "enclosure" -> if (inItem && image == null) {
                        val u = parser.getAttributeValue(null, "url")
                        val t = parser.getAttributeValue(null, "type").orEmpty()
                        if (!u.isNullOrBlank() && u.startsWith("http") && (t.isEmpty() || t.startsWith("image/"))) {
                            image = u
                        }
                    }
                    "description", "summary", "content", "content:encoded" -> if (inItem && image == null) {
                        val body = runCatching { parser.nextText() }.getOrNull().orEmpty()
                        image = IMG_REGEX.find(body)?.groupValues?.getOrNull(1)
                    }
                    "pubdate", "published", "updated", "dc:date" -> if (inItem && date == 0L) {
                        date = parseDate(parser.nextText().trim())
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase(Locale.US)
                    if (tag == "item" || tag == "entry") {
                        inItem = false
                        if (title.isNotEmpty() && link.startsWith("http")) {
                            out += FeedItem(cleanTitle(title), src.name, link, date, src.category, image)
                        }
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
            put(
                JSONObject()
                    .put("t", it.title)
                    .put("s", it.source)
                    .put("u", it.url)
                    .put("p", it.published)
                    .put("c", it.category.id)
                    .put("i", it.imageUrl ?: ""),
            )
        }
    }.toString()

    private fun decode(json: String): List<FeedItem> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            FeedItem(
                title = o.getString("t"),
                source = o.getString("s"),
                url = o.getString("u"),
                published = o.optLong("p"),
                category = FeedCategory.fromId(o.optString("c")),
                imageUrl = o.optString("i").takeIf { s -> s.startsWith("http") },
            )
        }
    }
}

/** Keşfet kapak küçük resimleri için hafif bellek önbellekli yükleyici. */
internal object FeedImages {
    private val cache = object : LruCache<String, Bitmap>(48) {}

    fun cached(url: String): Bitmap? = cache.get(url)

    suspend fun load(url: String): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        val bmp = runCatching {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 6_000
            conn.readTimeout = 8_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) MyUygulama")
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val bytes = conn.inputStream.use { it.readBytes() }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val target = 200
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) {
                    sample *= 2
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
        if (bmp != null) cache.put(url, bmp)
        bmp
    }
}

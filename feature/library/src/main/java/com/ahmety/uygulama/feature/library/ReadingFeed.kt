package com.ahmety.uygulama.feature.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

/**
 * Pocket'taki "Keşfet" listesi: seçilmiş yazar ve dergilerin akışlarından
 * süzülmüş, kategorili okumalar. Kurallar ve kaynaklar [FeedCore] içinde;
 * burada yalnız ağ, önbellek ve sağlık kaydı var.
 */
internal object ReadingFeed {

    private const val TTL_MS = 6 * 60 * 60 * 1000L
    // Yeni alanlar (giriş, kelime sayısı) geldi; eski önbellek bir kez
    // atılıp yeniden çekiliyor.
    private const val CACHE_FILE = "reading_feed_v3.json"
    private val OLD_CACHE_FILES = listOf("reading_feed_v2.json")
    private const val HEALTH_FILE = "reading_feed_health.tsv"
    private const val DISMISS_PREFS = "merkez_pocket_gizli"
    private const val KEY_DISMISSED = "gizli_urller"

    /** Bir akışın en çok bekleneceği süre; aşan akış o turda boş sayılır. */
    private const val FEED_DEADLINE_MS = 20_000L
    private const val MAX_FEED_BYTES = 4 * 1024 * 1024

    private val refreshLock = Mutex()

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
        // Sekmeye hızlı gidip gelince iki tur aynı anda dosyaya yazmasın.
        refreshLock.withLock { refreshLocked(context, force) }
    }

    private suspend fun refreshLocked(context: Context, force: Boolean): List<FeedItem> {
        val file = cacheFile(context)
        OLD_CACHE_FILES.forEach { runCatching { File(context.filesDir, it).delete() } }
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < TTL_MS
        val old = cached(context)
        if (fresh && !force && old.isNotEmpty()) return old

        val now = System.currentTimeMillis()
        val health = loadHealth(context).toMutableMap()
        val due = FeedSources.ALL.filter { health[it.url]?.shouldFetch(now) ?: true }

        // Her akış kendi işinde ve kendi süresiyle: biri takılsa ya da hata
        // verse öbürleri etkilenmiyor.
        val results: List<Pair<FeedSource, List<RawFeedItem>?>> = coroutineScope {
            due.map { src ->
                async {
                    src to withTimeoutOrNull(FEED_DEADLINE_MS + 2_000) {
                        runInterruptible { runCatching { fetch(src) }.getOrNull() }
                    }
                }
            }.awaitAll()
        }

        val okSources = HashSet<String>()
        val perSource = ArrayList<Pair<FeedSource, List<RawFeedItem>>>()
        results.forEach { (src, items) ->
            val h = health[src.url] ?: FeedHealth()
            if (items == null) {
                health[src.url] = h.failed(now)
            } else {
                health[src.url] = h.succeeded(now, items.maxOfOrNull { it.published } ?: 0L)
                okSources += src.url
                perSource += src to items
            }
        }
        saveHealth(context, health)

        // Bu tur çekilemeyen (ya da bekletilen) akışların eski yazıları
        // listede kalıyor: tek akışın hatası listeyi boşaltmasın.
        val fetchedNames = FeedSources.ALL.filter { it.url in okSources }.map { it.name }.toSet()
        val carried = old.filter { it.source !in fetchedNames }
        val weights = FeedSources.ALL.groupBy { it.name }.mapValues { (_, v) -> v.maxOf { it.weight } }
        val merged = FeedFilter.rank(FeedFilter.select(perSource, now) + carried, weights, now)

        if (merged.isEmpty()) return old
        runCatching { file.writeText(encode(merged)) }
        return merged
    }

    private fun cacheFile(context: Context) = File(context.filesDir, CACHE_FILE)

    private fun loadHealth(context: Context): Map<String, FeedHealth> =
        runCatching { FeedHealth.decode(File(context.filesDir, HEALTH_FILE).readText()) }.getOrDefault(emptyMap())

    private fun saveHealth(context: Context, map: Map<String, FeedHealth>) {
        runCatching { File(context.filesDir, HEALTH_FILE).writeText(FeedHealth.encode(map)) }
    }

    private fun fetch(src: FeedSource): List<RawFeedItem>? {
        val conn = URL(src.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) MyUygulama")
        conn.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml;q=0.9, */*;q=0.8")
        return try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { readLimited(it) } ?: return null
            FeedParser.parse(ByteArrayInputStream(bytes), src.site)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Akışı süre ve boy sınırıyla okur. readTimeout yalnız tek okumayı
     * sınırlıyor; damla damla gelen bir sunucu yenilemeyi dakikalarca
     * tutabiliyordu.
     */
    private fun readLimited(input: java.io.InputStream): ByteArray? {
        val deadline = System.currentTimeMillis() + FEED_DEADLINE_MS
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_FEED_BYTES || System.currentTimeMillis() > deadline) return null
        }
        return out.toByteArray()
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
                    .put("i", it.imageUrl ?: "")
                    .put("e", it.excerpt)
                    .put("w", it.words),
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
                excerpt = o.optString("e"),
                words = o.optInt("w"),
            )
        }
    }
}

/**
 * Keşfet kapak resimleri için bellek önbellekli yükleyici. Kötü duran
 * görseller (küçük simge, upuzun şerit, açılmayan dosya) null döner ve
 * satırda hiç yer tutmaz: boş gri kutu listeyi ucuz gösteriyordu.
 */
internal object FeedImages {
    private val cache = object : LruCache<String, Bitmap>(48) {}
    private val rejected = Collections.synchronizedSet(HashSet<String>())

    fun cached(url: String): Bitmap? = cache.get(url)

    fun isRejected(url: String): Boolean = url in rejected

    suspend fun load(url: String): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        if (url in rejected) return@withContext null
        // Yalnız görsel gerçekten kötüyse kalıcı olarak atlanıyor; ağ
        // hatasında bir sonraki çizimde yeniden deneniyor.
        var bad = false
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
                val w = bounds.outWidth
                val h = bounds.outHeight
                val ratio = if (h > 0) w.toFloat() / h else 0f
                if (w < MIN_SIDE || h < MIN_SIDE * 2 / 3 || ratio < 0.6f || ratio > 2.4f) {
                    bad = true
                    return@runCatching null
                }
                // Satırdaki kare küçük resim 3x ekranda ~260 piksel.
                val target = 320
                var sample = 1
                while (w / (sample * 2) >= target && h / (sample * 2) >= target) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
        when {
            bmp != null -> cache.put(url, bmp)
            bad -> rejected += url
        }
        bmp
    }

    private const val MIN_SIDE = 240
}

package com.ahmety.uygulama.feature.reader

import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.model.EntryType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SaveArticleResult {
    data class Saved(val entryId: Long, val title: String) : SaveArticleResult

    /** [noText]: sayfa geldi ama okunacak metin çıkmadı; gerekçe teknik, ayrıntıya yakışıyor. */
    data class Failed(val reason: String, val noText: Boolean = false) : SaveArticleResult
}

/**
 * URL'den okunabilir makale çıkarıp arşive kaydeder.
 *
 * Kaydedilen makale sıradan bir Entry (tip: ARTICLE) — yani notlarla aynı
 * arama indeksinde, aynı etiket sisteminde. Çevrimdışı okunur; kaynak URL
 * `source` alanında durur.
 */
@Singleton
class ReaderRepository @Inject constructor(
    private val entryRepository: EntryRepository,
    private val images: ArticleImageStore,
) {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun saveFromUrl(rawUrl: String): SaveArticleResult = withContext(Dispatchers.IO) {
        val url = PageAddress.normalize(rawUrl)
            ?: return@withContext SaveArticleResult.Failed("Geçerli bir adres bulunamadı.")

        savedBefore(url)?.let { return@withContext it }

        val page = try {
            fetch(url)
        } catch (e: NotAnArticle) {
            return@withContext SaveArticleResult.Failed(e.reason)
        } catch (e: Exception) {
            return@withContext SaveArticleResult.Failed(
                "Sayfa indirilemedi. Bağlantıyı ve interneti kontrol et.",
            )
        }
        val address = PageAddress.toKeep(requested = url, final = page.url)
        if (address != url) savedBefore(address)?.let { return@withContext it }

        // Göreli resim adresleri yönlendirmeden sonraki siteye göre çözülmeli.
        val article = ArticleExtractor.extract(page.url, page.html)
            ?: return@withContext SaveArticleResult.Failed(
                "Sayfadan okunabilir metin çıkarılamadı; içerik komut dosyasıyla " +
                    "yükleniyor ya da üye duvarının arkasında olabilir.",
                noText = true,
            )

        val body = buildString {
            article.byline?.let { appendLine(it).appendLine() }
            append(article.body)
        }
        // Veritabanı satırı bundan büyükse geri okunamıyor ve bütün liste açılmaz
        // oluyor. Türkçe harf iki bayt: ölçü harf değil bayt.
        if (body.toByteArray().size > MAX_BODY_BYTES) {
            return@withContext SaveArticleResult.Failed("Bu sayfa kaydedilemeyecek kadar uzun.")
        }
        val id = entryRepository.createEntry(
            type = EntryType.ARTICLE,
            title = article.title,
            body = body,
            source = address,
        )
        // Önizleme resmi yazının kendisi kadar önemli değil: alınamazsa
        // makale yine kaydedilmiş sayılıyor, kart resimsiz görünüyor.
        article.image?.let { fetchPreview(it, id) }
        SaveArticleResult.Saved(entryId = id, title = article.title)
    }

    /** Aynı sayfa zaten kayıtlıysa o; ikinci kopya kendi işaretleriyle ayrı duruyordu. */
    private suspend fun savedBefore(url: String): SaveArticleResult.Saved? = try {
        entryRepository.listByType(EntryType.ARTICLE)
            .firstOrNull { it.source == url }
            ?.let { SaveArticleResult.Saved(entryId = it.id, title = it.title) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Liste okunamadıysa yeni kaydı engellemesin.
        null
    }

    /** Kaydedilmiş sayfanın önizleme resmi; yoksa null. */
    fun previewImage(entryId: Long): File? = images.fileFor(entryId)

    /** Makale silinince resmi de gitsin; yoksa dosyalar birikip kalıyor. */
    fun deletePreview(entryId: Long) = images.delete(entryId)

    /**
     * Kapak resmini indirip küçültülmüş hâlde saklar.
     *
     * Büyük dosyanın peşine düşmüyoruz: kartta kaplayacağı yer birkaç yüz
     * piksel, bunun için megabaytlık bir dosyayı çekmenin anlamı yok.
     * Sunucu boyutu bildirmezse indirdiğimiz kadarına bakıp sınırı aşarsa
     * bırakıyoruz.
     */
    private fun fetchPreview(imageUrl: String, entryId: Long) {
        runCatching {
            val request = Request.Builder()
                .url(imageUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "image/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return
                val body = response.body ?: return
                images.save(entryId, readUpTo(body, MAX_IMAGE_BYTES) ?: return)
            }
        }
    }

    /**
     * Paylaşılan metnin içinden URL'yi ayıklar; paylaşımlar çoğu zaman
     * "başlık + link" biçiminde gelir.
     */
    fun findUrl(sharedText: String): String? = PageAddress.find(sharedText)

    /** [url]: yönlendirmelerden sonraki adres. */
    private class Page(val html: String, val url: String)

    /** Gelen şey sayfa değil (PDF, resim, arşiv) ya da aşırı büyük. */
    private class NotAnArticle(val reason: String) : Exception(reason)

    /** Gövde [limit] bayttan uzunsa null; belleğe en çok o kadarı alınıyor. */
    private fun readUpTo(body: ResponseBody, limit: Long): ByteArray? {
        if (body.contentLength() > limit) return null
        val source = body.source()
        return if (source.request(limit + 1)) null else source.readByteArray()
    }

    private fun fetch(url: String): Page {
        val request = Request.Builder()
            .url(url)
            // Gerçekçi mobil tarayıcı kimliği: bazı siteler tanımadıkları
            // istemcileri reddediyor. Cihazın kendi IP'sinden gittiğimiz için
            // bu genelde yeterli.
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .build()

        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body ?: error("Boş yanıt")
            // Bağlantı bir PDF ya da resimse ham baytları makale diye kaydediliyordu.
            // Türünü söylemeyen sunucu geçiyor; PDF orada da başından belli.
            if (!PageAddress.isPage(body.contentType()?.let { "${it.type}/${it.subtype}" })) {
                throw NotAnArticle(NOT_A_PAGE)
            }
            val bytes = readUpTo(body, MAX_HTML_BYTES)
                ?: throw NotAnArticle("Bu sayfa kaydedilemeyecek kadar büyük.")
            if (String(bytes, 0, minOf(bytes.size, 4), Charsets.ISO_8859_1) == "%PDF") throw NotAnArticle(NOT_A_PAGE)

            // Charset önceliği: HTTP başlığı > HTML meta > UTF-8.
            // Eski Türkçe siteler hâlâ windows-1254 ilan edebiliyor.
            val headerCharset = body.contentType()?.charset()
            val charset = headerCharset ?: sniffMetaCharset(bytes) ?: Charsets.UTF_8
            return Page(html = String(bytes, charset), url = response.request.url.toString())
        }
    }

    private fun sniffMetaCharset(bytes: ByteArray): Charset? {
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
        val name = META_CHARSET.find(head)?.groupValues?.getOrNull(1) ?: return null
        return runCatching { Charset.forName(name.trim()) }.getOrNull()
    }

    private companion object {
        /**
         * Gerçekçi mobil tarayıcı kimliği: bazı siteler tanımadıkları
         * istemcileri reddediyor. Cihazın kendi IP'sinden gittiğimiz için
         * bu genelde yeterli.
         */
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        /** Önizleme için bundan büyüğünü indirmenin anlamı yok. */
        const val MAX_IMAGE_BYTES = 3L * 1024 * 1024

        const val MAX_HTML_BYTES = 10L * 1024 * 1024

        /** Veritabanının tek seferde okuyabildiği iki megabaytın güvenli altı. */
        const val MAX_BODY_BYTES = 1_000_000

        const val NOT_A_PAGE = "Bu bağlantı bir web sayfası değil."

        val META_CHARSET = Regex(
            """charset\s*=\s*["']?([\w-]+)""",
            RegexOption.IGNORE_CASE,
        )
    }
}

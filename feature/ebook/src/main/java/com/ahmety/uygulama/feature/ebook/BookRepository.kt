package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.model.PdfRect
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.ahmety.uygulama.core.database.entity.ReadingProgressEntity
import com.ahmety.uygulama.core.database.repository.ReadingProgressRepository
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.database.repository.VocabProgressRepository
import com.ahmety.uygulama.core.model.Entry
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.lookup.TextLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ImportResult {
    data class Imported(
        val entryId: Long,
        val title: String,
        /** PDF'in okuyucusu ayrı; yüklemeden sonra doğru ekrana gidilsin. */
        val pdf: Boolean = false,
    ) : ImportResult
    data class Failed(val reason: String) : ImportResult
}

/**
 * Kitaplar ortak kayıt çekirdeğinde `DOCUMENT` olarak yaşıyor:
 * başlık kitabın adı, gövde yazarı, `source` ise ayrıştırılmış metnin yolu.
 *
 * EPUB'ı her açılışta yeniden ayrıştırmak büyük kitaplarda saniyeler sürüyor;
 * bu yüzden içe aktarırken bir kez ayrıştırıp düz metni yanına yazıyoruz.
 */
@Singleton
class BookRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val entryRepository: EntryRepository,
    private val progressStore: VocabProgressRepository,
    private val covers: BookCoverStore,
    private val progress: ReadingProgressRepository,
    private val openLibrary: OpenLibraryCovers,
) {

    private val readerPrefs = context.getSharedPreferences("merkez_kitap", Context.MODE_PRIVATE)

    /** Yerel kimlikten kalıcı kimliğe; her yazmada veritabanına gitmemek için. */
    private val uuidCache = mutableMapOf<Long, String>()

    /** Eski kaydı taşınmış eserler; bir kez bakmak yetiyor. */
    private val migrated = mutableSetOf<Long>()

    private val booksDir: File
        get() = File(context.filesDir, "kitaplar").apply { mkdirs() }

    /**
     * Son okunan bölüm resimleri. Anahtarda kitap da var: arşiv içindeki yol
     * ("images/00001.jpg") kitaplarda ortak, bir kitapta ötekinin resmi
     * çıkıyordu. Sınır adet değil bayt: altı büyük sayfa taraması çok yer tutuyor.
     */
    private val cachedImages = object : LruCache<String, Bitmap>(IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Okuyucu kapandı; resimler bellekte beklemesin. */
    fun clearImages() = cachedImages.evictAll()

    private fun imageKey(bookId: Long, entryPath: String, maxWidth: Int) = "$bookId|$entryPath|$maxWidth"

    /** Bellekte duran bölüm resmi; ekran geri dönünce yer tutucu göstermesin. */
    fun cachedImage(bookId: Long, entryPath: String, maxWidth: Int): Bitmap? =
        cachedImages.get(imageKey(bookId, entryPath, maxWidth))

    /**
     * Kitaplık. Filmler de burada: altyazı da okunacak bir metin, kitaptan
     * farkı yalnızca nereden geldiği. Süzgeç ekranda.
     */
    /**
     * Kitaplıktakiler. Yüklenen kelime listeleri de aynı kayıt türünü
     * kullanıyor ama okunacak bir metinleri yok; rafta görünmüyorlar.
     */
    fun observeBooks(): Flow<List<Entry>> = entryRepository.observeByType(EntryType.DOCUMENT)
        .map { documents -> documents.filterNot { HighlightRef.isListDocument(it.source) } }

    fun observeHighlights(): Flow<List<Entry>> = entryRepository.observeByType(EntryType.HIGHLIGHT)

    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val stamp = System.currentTimeMillis()
        val epubFile = File(booksDir, "kitap_$stamp.epub")

        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                epubFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
        if (!copied) {
            // Yarım kalan kopya kimsenin göremediği bir yerde duruyordu.
            epubFile.delete()
            return@withContext ImportResult.Failed("Dosya okunamadı.")
        }

        // Uzantıya değil içeriğe bakıyoruz: seçicide gelen ad her zaman
        // doğru olmuyor, hele paylaşımdan gelen dosyalarda.
        if (PdfPages.isPdf(epubFile)) {
            val pdfFile = File(booksDir, "kitap_$stamp.pdf")
            if (!epubFile.renameTo(pdfFile)) {
                epubFile.delete()
                return@withContext ImportResult.Failed("PDF kaydedilemedi.")
            }
            return@withContext importPdf(pdfFile, displayNameOf(uri))
        }

        val book = EpubParser.parse(epubFile)
        if (book == null) {
            epubFile.delete()
            return@withContext ImportResult.Failed(
                "Bu EPUB okunamadı. Dosya bozuk veya kopya koruması olabilir.",
            )
        }

        val textFile = File(booksDir, "kitap_$stamp.json")
        if (!writeBook(textFile, book)) {
            epubFile.delete()
            return@withContext ImportResult.Failed("Kitap kaydedilemedi, telefonda yer kalmamış olabilir.")
        }

        val id = entryRepository.createEntry(
            type = EntryType.DOCUMENT,
            title = book.title,
            body = book.author,
            source = textFile.absolutePath,
        )
        // Kapak bir kez çıkarılıp saklanıyor. Bulunamazsa kitaplık kitabın
        // adından türeyen renkli sırtı gösteriyor; kitap yine yüklenmiş
        // sayılıyor.
        EpubParser.coverBytes(epubFile)?.let { covers.save(id, it) }
        ImportResult.Imported(id, book.title)
    }

    /**
     * PDF'i kitaplığa koyar.
     *
     * Ayrıştırılacak bir şey yok: dosya olduğu gibi duruyor, okuyucu
     * sayfaları açtıkça çiziyor. Kapak olarak ilk sayfa saklanıyor —
     * rafta PDF'ler de kitaplar gibi görünsün.
     */
    private suspend fun importPdf(file: File, displayName: String?): ImportResult {
        val pages = PdfPages.open(file)
        if (pages == null || pages.pageCount == 0) {
            pages?.close()
            file.delete()
            return ImportResult.Failed("Bu PDF açılamadı. Dosya bozuk ya da parolalı olabilir.")
        }

        val title = displayName
            ?.substringBeforeLast('.')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: file.nameWithoutExtension

        val id = entryRepository.createEntry(
            type = EntryType.DOCUMENT,
            title = title,
            body = "${pages.pageCount} sayfa",
            source = "${HighlightRef.PDF_SOURCE_MARKER}:${file.absolutePath}",
        )
        runCatching {
            pages.render(0, COVER_WIDTH)?.let { bitmap ->
                val stream = java.io.ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
                covers.save(id, stream.toByteArray())
                bitmap.recycle()
            }
        }
        pages.close()
        return ImportResult.Imported(id, title, pdf = true)
    }

    /** Seçicinin verdiği dosya adı; PDF'in başlığı için. */
    private fun displayNameOf(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()

    /** Kayıt bir PDF mi. */
    fun isPdf(entry: Entry): Boolean = HighlightRef.isPdfDocument(entry.source)

    /** PDF dosyasını açar; okuyucu sayfaları buradan alıyor. */
    suspend fun openPdf(entryId: Long): PdfPages? = withContext(Dispatchers.IO) {
        val entry = entryRepository.getById(entryId) ?: return@withContext null
        val path = entry.source
            ?.takeIf { HighlightRef.isPdfDocument(it) }
            ?.removePrefix("${HighlightRef.PDF_SOURCE_MARKER}:")
            ?: return@withContext null
        val file = File(path)
        if (!file.exists()) return@withContext null
        // Eski sürümlerin metin kütüphanesi geçici dosya bırakmış olabilir.
        runCatching { File(context.cacheDir, "pdf_metin").deleteRecursively() }
        PdfPages.open(file)
    }

    /** Kaydın başlığı; PDF okuyucusu üst çubuğa yazıyor. */
    suspend fun titleOf(entryId: Long): String =
        entryRepository.getById(entryId)?.title.orEmpty()

    /** PDF'te kaldığın sayfa. */
    suspend fun lastPage(bookId: Long): Int = current(bookId)?.page ?: 0

    /** O sayfanın ne kadarının yukarıda kaldığı (0..1); yalnız sayfaya dönmek okunan satırı aratıyordu. */
    suspend fun lastPageFraction(bookId: Long): Float = ((current(bookId)?.scrollOffset ?: 0) / PAGE_PARTS).coerceIn(0f, 0.999f)

    /** PDF'te [fraction] binde olarak yazılıyor: yakınlaştırma ve ekran değişince piksel tutmuyor. */
    suspend fun saveLastPage(bookId: Long, page: Int, fraction: Float, percent: Int) {
        progress.save(uuidOf(bookId), percent = percent, page = page.coerceAtLeast(0), scrollOffset = kotlin.math.round(fraction * PAGE_PARTS).toInt())
    }

    /**
     * Film altyazısını kitaplığa okunabilir bir belge olarak koyar.
     *
     * Altyazı da bir metin: kitapta yaptığın gibi okuyup mavi/kırmızı
     * işaretleyebilmen için aynı biçime çeviriyoruz. Bölümler on dakikalık
     * bloklar değil, sabit sayıda replik — altyazıda zaman damgasını
     * atıyoruz, elimizde yalnızca sıra kalıyor.
     */
    suspend fun importFilm(
        title: String,
        release: String,
        sentences: List<String>,
    ): Long = withContext(Dispatchers.IO) {
        val stamp = System.currentTimeMillis()
        val chapters = sentences
            .chunked(FILM_CHAPTER_SENTENCES)
            // Adsız: ekran "Kısım 3" diyor, "3. bölüm" yazınca iki ad karışıyordu.
            .map { block -> EpubChapter(title = "", paragraphs = block) }
        val book = EpubBook(title = title, author = release, chapters = chapters)
        val textFile = File(booksDir, "film_$stamp.json")
        // Metni olmayan film rafta duruyor ama açılmıyordu; hata çağırana gidiyor.
        if (!writeBook(textFile, book)) throw IOException("Film metni yazılamadı")

        entryRepository.createEntry(
            type = EntryType.DOCUMENT,
            title = title,
            body = release,
            // "film:" öneki hem kitaplıkta filmi ayırt ettiriyor hem de
            // metnin yolunu taşıyor; eski kayıtlarda yalnız "film" yazıyor.
            source = "${HighlightRef.SUBTITLE_SOURCE_MARKER}:${textFile.absolutePath}",
        )
    }

    /**
     * Eser künyesi için metinden örnek.
     *
     * Altyazıda genelde metnin tamamı sığıyor; kitapta baştan başlayıp
     * sınıra kadar alıyoruz — bir romanın ilk bölümleri dönemi, mekânı ve
     * dilin düzeyini zaten ele veriyor.
     */
    suspend fun sampleFor(title: String, maxChars: Int = SAMPLE_CHARS): String =
        withContext(Dispatchers.IO) {
            val entry = entryRepository.listByType(EntryType.DOCUMENT)
                .firstOrNull { it.title.trim().equals(title.trim(), ignoreCase = true) }
                ?: return@withContext ""
            if (isPdf(entry)) return@withContext pdfSample(entry.id, maxChars)
            val book = loadBook(entry.id) ?: return@withContext ""
            val out = StringBuilder()
            book.chapters.forEach { chapter ->
                chapter.paragraphs.forEach { paragraph ->
                    if (EpubParser.imagePath(paragraph) != null) return@forEach
                    if (out.length >= maxChars) return@withContext out.toString()
                    out.append(paragraph).append('\n')
                }
            }
            out.toString()
        }

    /**
     * PDF'in ilk sayfalarından örnek. Sayfa sayısı sınırlı: metin katmanı
     * olmayan sayfa görüntüden okunuyor ve her biri saniye sürebiliyor.
     */
    private suspend fun pdfSample(entryId: Long, maxChars: Int): String {
        val pages = openPdf(entryId) ?: return ""
        try {
            val out = StringBuilder()
            for (index in 0 until minOf(pages.pageCount, PDF_SAMPLE_PAGES)) {
                if (out.length >= maxChars) break
                pages.pageText(index).paragraphs.forEach { out.append(it).append('\n') }
            }
            return out.toString().take(maxChars)
        } finally {
            pages.close()
        }
    }

    /** Kayıt bir film altyazısı mı, gerçek bir kitap mı. */
    fun isFilm(entry: Entry): Boolean = HighlightRef.isFilmDocument(entry.source)

    /** Ayrıştırılmış metni okur. Kayıt yoksa veya dosya silinmişse null. */
    suspend fun loadBook(entryId: Long): EpubBook? = withContext(Dispatchers.IO) {
        val entry = entryRepository.getById(entryId) ?: return@withContext null
        val raw = entry.source ?: return@withContext null
        val path = raw.removePrefix("${HighlightRef.SUBTITLE_SOURCE_MARKER}:")
        if (path.isBlank() || path == HighlightRef.SUBTITLE_SOURCE_MARKER) return@withContext null
        val file = File(path)
        if (!file.exists()) return@withContext null
        val book = runCatching { decodeBook(file.readText(), entry.title, entry.body) }.getOrNull()
            ?: return@withContext null
        var fixed = book
        if (book.chapters.any { it.title.isNotEmpty() && EpubParser.cleanTitle(it.title).isEmpty() }) {
            fixed = retitle(fixed, file)
        }
        // Dil alanından önce kaydedilmiş kitap: bir kez bakılıp yazılıyor,
        // sonraki açılışlarda kayıttan okunuyor.
        if (fixed.language.isEmpty()) {
            val epub = File(file.path.removeSuffix(".json") + ".epub")
            val declared = if (epub.exists()) EpubParser.declaredLanguage(epub) else ""
            fixed = fixed.copy(
                language = TextLanguage.decide(declared, EpubParser.textSample(fixed.chapters)),
            )
            writeBook(file, fixed)
        }
        // Eski filmlerde bölüm adı "3. bölüm" diye saklı; yalnız filmde
        // boşaltılıyor, kitapta gerçek ad olabilir.
        if (isFilm(entry)) {
            fixed = fixed.copy(
                chapters = fixed.chapters.map {
                    if (FILM_CHAPTER_TITLE.matches(it.title)) it.copy(title = "") else it
                },
            )
        }
        // Ad kayıttan: yeniden adlandırma dosyayı değiştirmiyor, okuyucu eski
        // adı gösterip eser bilgisini de o adla arıyordu.
        fixed.copy(title = entry.title.ifBlank { fixed.title })
    }

    /**
     * Metni dosyaya yazar; olmadıysa false ve eski dosya yerinde. Doğrudan
     * üstüne yazmak yer bittiğinde kitabın tek kopyasını yarım bırakıyordu.
     */
    private fun writeBook(file: File, book: EpubBook): Boolean {
        // Kitap klasöründe değil: oradaki her dosya senkrona gidiyor. Önbellekte
        // de değil: bazı telefonlarda onun kotası ayrı, oradan taşımak başarısız
        // oluyor ve hiçbir kitap eklenemezdi.
        val tmp = File(context.filesDir, file.name + ".tmp")
        val written = runCatching {
            tmp.writeText(encodeBook(book))
            tmp.renameTo(file)
        }.getOrDefault(false)
        if (!written) tmp.delete()
        return written
    }

    /**
     * Bölüm adı olarak dosya adı saklanmış eski bir kitabı düzeltir.
     *
     * Ayrıştırıcı eskiden <title>'ı alıyordu; bazı kitaplarda o "ch003.xhtml"
     * idi ve okuyucu "Sonraki: ch003.xhtml" yazıyordu. Metne dokunmadan
     * yalnız adlar EPUB'ın içindekiler tablosundan yeniden okunuyor:
     * [refresh] gibi bütün kitabı baştan yazmak, ayrıştırıcı değiştiyse
     * paragraf sırasını, dolayısıyla kaldığın yeri oynatabilirdi.
     * Sonuç dosyaya yazılıyor ki her açılışta tekrarlanmasın; bölüm sayısı
     * tutmazsa adlar boşaltılıp yazılıyor, ekran "Bölüm 3" gösteriyor.
     */
    private fun retitle(book: EpubBook, jsonFile: File): EpubBook {
        val epub = File(jsonFile.path.removeSuffix(".json") + ".epub")
        val fresh = if (epub.exists()) EpubParser.parse(epub) else null
        val chapters = book.chapters.mapIndexed { index, chapter ->
            val fromToc = fresh?.chapters
                ?.takeIf { it.size == book.chapters.size }
                ?.get(index)
                ?.title
                .orEmpty()
            chapter.copy(title = EpubParser.cleanTitle(fromToc.ifEmpty { chapter.title }))
        }
        val fixed = book.copy(chapters = chapters)
        writeBook(jsonFile, fixed)
        return fixed
    }

    /**
     * Kitabı EPUB'ından yeniden ayrıştırır.
     *
     * Ayrıştırıcı geliştikçe (resimler, kapak) eski kitaplar geride
     * kalıyor: metin bir kez çıkarılıp saklanıyor ve bir daha
     * bakılmıyor. Arşiv kitabın yanında durduğu için yeniden okumak
     * mümkün; işaretlemeler kelimenin kendisine bağlı olduğundan
     * kayboluyor değil.
     */
    suspend fun refresh(entry: Entry): Boolean = withContext(Dispatchers.IO) {
        val jsonPath = entry.source
            ?.removePrefix("${HighlightRef.SUBTITLE_SOURCE_MARKER}:")
            ?: return@withContext false
        val epub = File(jsonPath.removeSuffix(".json") + ".epub")
        if (!epub.exists()) return@withContext false

        val book = EpubParser.parse(epub) ?: return@withContext false
        if (!writeBook(File(jsonPath), book)) return@withContext false
        EpubParser.coverBytes(epub)?.let { covers.save(entry.id, it) }
        clearImages()
        true
    }

    /** Yeniden taranabilir mi: yanında EPUB dosyası duruyor mu. */
    fun canRefresh(entry: Entry): Boolean {
        val jsonPath = entry.source
            ?.removePrefix("${HighlightRef.SUBTITLE_SOURCE_MARKER}:")
            ?: return false
        return File(jsonPath.removeSuffix(".json") + ".epub").exists()
    }

    /**
     * Bölüm içindeki bir resmi arşivden okur.
     *
     * Resimler yükleme sırasında ayrıca çıkarılmıyor: EPUB dosyası kitabın
     * yanında zaten duruyor ve arşivden tek girdi okumak milisaniyeler
     * sürüyor. Ayrıca çıkarmak aynı baytları ikinci kez saklamak olurdu.
     *
     * Ekrandan büyük resimler okunurken küçültülüyor; bir kitapta üç bin
     * piksellik sayfalar olabiliyor ve tam boy açmak belleği bir anda
     * dolduruyor.
     */
    suspend fun chapterImage(bookId: Long, entryPath: String, maxWidth: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            cachedImage(bookId, entryPath, maxWidth)?.let { return@withContext it }

            val entry = entryRepository.getById(bookId) ?: return@withContext null
            val jsonPath = entry.source
                ?.removePrefix("${HighlightRef.SUBTITLE_SOURCE_MARKER}:")
                ?: return@withContext null
            val epub = File(jsonPath.removeSuffix(".json") + ".epub")
            if (!epub.exists()) return@withContext null

            val bitmap = runCatching {
                ZipFile(epub).use { zip ->
                    val item = zip.getEntry(entryPath) ?: return@use null
                    val bytes = zip.getInputStream(item).use { it.readBytes() }
                    decodeScaled(bytes, maxWidth)
                }
            }.getOrNull()

            // Küçük bir tampon: aynı resmin önünden birkaç kez geçiliyor
            // (aşağı in, yukarı dön) ve her seferinde çözmek gereksiz.
            if (bitmap != null) cachedImages.put(imageKey(bookId, entryPath, maxWidth), bitmap)
            bitmap
        }

    /** Ekrana sığacak kadar küçülterek çözer. */
    private fun decodeScaled(bytes: ByteArray, maxWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        var sample = 1
        while (width > 0 && maxWidth > 0 && width / sample > maxWidth * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        // Örnekleme ikinin katlarıyla gidiyor; ekranın iki katı genişlikte
        // kalan resim dört kat bellek tutuyordu.
        if (maxWidth <= 0 || decoded.width <= maxWidth) return decoded
        val height = (decoded.height.toLong() * maxWidth / decoded.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(decoded, maxWidth, height, true)
    }

    /**
     * Bu belgenin işaretleri.
     *
     * Kitap ve film işaretleri farklı türde ("book" / "subtitle") çünkü
     * kelime listesi kaynağı oradan okuyor; ama okuyucu için ikisi de aynı
     * şey, bu yüzden ikisini birden alıyoruz.
     */
    suspend fun highlightsFor(bookId: Long): List<Entry> =
        entryRepository.listByType(EntryType.HIGHLIGHT)
            .filter { HighlightRef.sourceId(it.source) == bookId && isReadable(it.source) }

    /**
     * Kelimeyi işaretler ya da rengini değiştirir.
     *
     * Aynı kelimeyi ikinci bir cümlede işaretlersen o cümle de saklanıyor:
     * bir kelimenin birden çok anlamı olabiliyor ve hangi bağlamda
     * görüldüğü önemli. İşareti kaldırmak ayrı bir eylem ([removeHighlight]);
     * eskiden aynı renge tekrar dokunmak sessizce siliyordu.
     */
    suspend fun setHighlight(
        bookId: Long,
        word: String,
        contextSentence: String,
        color: HighlightColor,
        place: String? = null,
    ) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        // Boyamayla aynı eşleştirme kuralı: boyalı görünen işaret burada da bulunsun.
        val existing = highlightsFor(bookId).findHighlight(trimmed) { it.title }
        val base = HighlightRef.encode(kindOf(bookId), bookId, color)
        val sentence = contextSentence.trim()

        if (existing == null) {
            entryRepository.createEntry(
                type = EntryType.HIGHLIGHT,
                title = trimmed,
                body = sentence,
                source = HighlightRef.withPlaces(base, listOfNotNull(place)),
            )
            return
        }

        // Kural HighlightRef.sourceAfterMarking'de: rengi yer başına (aynı
        // metnin ikinci geçişini başka renge boyamak ilkini değiştirmiyor),
        // yeri olmayan eski kayıt eskisi gibi her yerde, sayfa görünümü
        // işaretinin sayfası ve dikdörtgeni korunuyor.
        val source = HighlightRef.sourceAfterMarking(
            existing.source?.takeIf { HighlightRef.color(it) != null } ?: base,
            place,
            color,
        )
        if (source != existing.source) {
            entryRepository.updateSource(existing.id, source)
        }
        // Yeni bir bağlam cümlesiyse alt alta ekle.
        val knownSentences = existing.body.lineSequence().map { it.trim() }.toSet()
        if (sentence.isNotBlank() && sentence !in knownSentences) {
            val merged = listOf(existing.body, sentence)
                .filter { it.isNotBlank() }
                .joinToString("\n")
            entryRepository.updateEntry(existing.id, existing.title, merged)
        }
    }

    /**
     * PDF'te bir kelimeyi işaretler.
     *
     * Kitaptakinden tek farkı kaynağa sayfa ve dikdörtgenin eklenmesi:
     * PDF'te metin akmıyor, işaretin sayfada nerede duracağını ayrıca
     * bilmek gerekiyor. Kelime yine kitap işareti olarak kaydediliyor,
     * yani kelime destesine "Kitaptan" diye düşüyor — PDF de bir kitap.
     */
    suspend fun setPdfHighlight(
        bookId: Long,
        word: String,
        context: String,
        color: HighlightColor,
        page: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        lines: List<PdfRect> = emptyList(),
        /** Kelimenin metin görünümündeki yeri, biliniyorsa. */
        link: String? = null,
    ) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val base = HighlightRef.encode(HighlightRef.KIND_BOOK, bookId, color)
        val rects = lines.ifEmpty { listOf(PdfRect(left, top, right, bottom)) }
        val existing = highlightsFor(bookId).findHighlight(trimmed) { it.title }
        // Kural HighlightRef.sourceAfterMarkingSpot'ta: metin görünümünde
        // kaydedilmiş yerler ve başka sayfalardaki sayfa işaretleri kendi
        // renkleriyle korunuyor; eskiden ikinci sayfadaki işaret ilkini siliyordu.
        val source = HighlightRef.sourceAfterMarkingSpot(existing?.source, base, page, rects, link)
        if (existing == null) {
            entryRepository.createEntry(
                type = EntryType.HIGHLIGHT,
                title = trimmed,
                body = context.trim(),
                source = source,
            )
        } else if (source != existing.source) {
            entryRepository.updateSource(existing.id, source)
        }
    }

    /**
     * İşareti kaldırır. Kayıt birden çok yerde işaretliyse ve [place]
     * verilmişse yalnız o yer gidiyor; kelime kartı öteki yerler için kalıyor.
     * Kayıt bütünüyle gidince tekrar satırı da gidiyor ([forgetUnmarked]).
     */
    suspend fun removeHighlight(bookId: Long, word: String, place: String? = null) {
        val trimmed = word.trim()
        val existing = highlightsFor(bookId).findHighlight(trimmed) { it.title } ?: return
        // Kayıtlı yerlerde olmayan bir yer (aynı kelimenin işaretsiz geçişi)
        // hiçbir şeyi silmiyor; kural HighlightRef.sourceAfterRemoving'de.
        when (val next = HighlightRef.sourceAfterRemoving(existing.source, place)) {
            null -> {
                entryRepository.deleteEntry(existing.id)
                forgetUnmarked(listOf(existing))
            }
            existing.source -> Unit
            else -> entryRepository.updateSource(existing.id, next)
        }
    }

    /**
     * Sayfa görünümündeki işareti kaldırır. Metin görünümünde başka yerlerde
     * de işaretliyse kayıt o yerlerle kalıyor; eskiden kayıt bütünüyle
     * siliniyor, metin görünümündeki işaretler de gidiyordu.
     */
    suspend fun removePdfSpot(bookId: Long, word: String, page: Int, lines: List<PdfRect>) {
        val trimmed = word.trim()
        val existing = highlightsFor(bookId).findHighlight(trimmed) { it.title } ?: return
        // Yalnız dokunulan sayfa işareti; kelimenin başka sayfalardaki işaretleri kalıyor.
        when (val next = HighlightRef.sourceAfterRemovingSpot(existing.source, page, lines)) {
            null -> {
                entryRepository.deleteEntry(existing.id)
                forgetUnmarked(listOf(existing))
            }
            existing.source -> Unit
            else -> entryRepository.updateSource(existing.id, next)
        }
    }

    /**
     * Silinen [removed] işaretlerin tekrar satırlarını da siler; kalırsa kelime
     * yeniden işaretlendiğinde eski "öğrendim" damgasıyla geri geliyor ve
     * destede görünmüyor. Aynı kelime başka yerde işaretliyse kart duruyor,
     * ilerlemesi de kalıyor.
     */
    private suspend fun forgetUnmarked(removed: List<Entry>) {
        progressStore.forgetAll(wordsToForget(removed, entryRepository.listByType(EntryType.HIGHLIGHT)))
    }

    /** Kitabın kapak dosyası; yoksa null. */
    fun coverFile(bookId: Long) = covers.fileFor(bookId)

    /**
     * Eserin adını değiştirir.
     *
     * İşaretler esere kimliğiyle bağlı, adıyla değil; ad değişince kelime
     * destesindeki kayıtlar yerinde kalıyor.
     */
    suspend fun rename(bookId: Long, title: String): Boolean {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return false
        val entry = entryRepository.getById(bookId) ?: return false
        if (entry.title == trimmed) return true
        entryRepository.updateEntry(bookId, trimmed, entry.body)
        return true
    }

    /**
     * Kapağı cihazdaki bir görselden koyar.
     *
     * Kapağı olmayan kitaplar rafta birbirine benziyor. Görsel küçültülüp
     * saklanıyor; kaç megabaytlık bir dosya seçildiği önemli değil.
     */
    suspend fun setCover(bookId: Long, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@runCatching false
            covers.save(bookId, bytes)
        }.getOrDefault(false)
    }

    fun clearCover(bookId: Long) = covers.delete(bookId)

    /** Kapağı Open Library'den getirir; bulunamazsa false. */
    suspend fun fetchCover(bookId: Long, title: String): Boolean {
        val bytes = openLibrary.find(title) ?: return false
        return covers.save(bookId, bytes)
    }

    /** Kitapta en son okunan bölüm — kaldığın yerden devam edebilmek için. */
    suspend fun lastChapter(bookId: Long): Int = current(bookId)?.chapter ?: 0

    /**
     * Okunan yer tek kayıtta. Bölüm ile paragraf ayrı yazılınca ikisinin
     * arasında okuyan, yeni bölümü eski bölümün paragrafında açıyordu.
     */
    suspend fun saveSpot(bookId: Long, chapter: Int, paragraph: Int, offset: Int, percent: Int?) {
        progress.save(uuidOf(bookId), chapter = chapter, paragraph = paragraph, scrollOffset = offset, percent = percent)
    }

    /**
     * Okuma yüzdesi.
     *
     * Kitaplıkta her satırın altındaki çizgi için. Kitabı açıp hesaplamak
     * pahalı (bütün bölümleri ayrıştırmak gerekiyor); okurken zaten
     * hesaplanan sayı buraya yazılıyor.
     */
    suspend fun readingPercent(bookId: Long): Int = current(bookId)?.percent ?: 0

    /** Bölüm içinde kaldığın paragraf — bölüm başına atmamak için. */
    /**
     * Kaldığın yer: tepedeki paragraf ve onun ne kadarının yukarıda
     * kaldığı. İkisi birlikte ekranın en üstündeki satırı geri getiriyor.
     */
    suspend fun lastSpot(bookId: Long): Pair<Int, Int> {
        val kayit = current(bookId) ?: return 0 to 0
        return kayit.paragraph to kayit.scrollOffset
    }

    /**
     * Eserin kalıcı kimliği. Kaldığın yer buna bağlı: yerel kimlik iki
     * telefonda farklı olduğu için taşınsa bile yanlış kitabı gösterirdi.
     */
    private suspend fun uuidOf(bookId: Long): String =
        uuidCache[bookId] ?: entryRepository.getById(bookId)?.uuid
            ?.also { uuidCache[bookId] = it }
            .orEmpty()

    /**
     * Kaldığın yer; ilk okumada eski kayıt varsa taşınıyor.
     *
     * Bu bilgi cihazın tercihlerinde duruyordu. Yeni yere geçerken orada
     * kalanı bir kez alıyoruz, yoksa bugüne kadar okunanların hepsi
     * başa dönerdi.
     */
    private suspend fun current(bookId: Long): ReadingProgressEntity? {
        val uuid = uuidOf(bookId)
        if (uuid.isEmpty()) return null
        progress.get(uuid)?.let { return it }
        if (!migrated.add(bookId)) return null

        val page = readerPrefs.getInt("sayfa_$bookId", 0)
        val chapter = readerPrefs.getInt("chapter_$bookId", 0)
        val paragraph = readerPrefs.getInt("paragraph_$bookId", 0)
        val percent = readerPrefs.getInt("percent_$bookId", 0)
        if (page == 0 && chapter == 0 && paragraph == 0 && percent == 0) return null

        progress.save(uuid, chapter, paragraph, page, percent)
        return progress.get(uuid)
    }

    /**
     * PDF'in saklı dili; henüz bakılmadıysa boş.
     *
     * EPUB'ta dil kitabın metin kaydında duruyor; PDF'in öyle bir kaydı
     * yok, sayfa konumu gibi kitap kimliğine bağlı saklanıyor.
     */
    fun pdfLanguage(bookId: Long): String = readerPrefs.getString("dil_$bookId", "").orEmpty()

    fun savePdfLanguage(bookId: Long, language: String) {
        readerPrefs.edit().putString("dil_$bookId", language).apply()
    }

    /**
     * Esere ait işaretleme sayısı: silme kutusunda "kaç kelime gidecek"
     * yazabilmek için. Sayı olmadan seçim körlemesine yapılıyor.
     */
    suspend fun highlightCount(bookId: Long): Int =
        entryRepository.listByType(EntryType.HIGHLIGHT)
            .count { HighlightRef.sourceId(it.source) == bookId }

    /**
     * Kitabı ya da filmi siler.
     *
     * [withHighlights] işaretlemeleri de kaldırıyor. Eskiden hep kalıyorlardı
     * ve kaynağı silinmiş kelimeler listede adsız olarak birikiyordu; tek tek
     * silmekten başka çareleri yoktu. Tekrar programındaki satırları da
     * temizliyoruz, yoksa kelime bir daha işaretlendiğinde eski damgasıyla
     * geri geliyor.
     *
     * Renge bakmıyoruz: kitap gidiyorsa üzerindeki sarı ya da yeşil işaretin
     * de dayanağı kalmıyor.
     */
    suspend fun deleteBook(entry: Entry, withHighlights: Boolean = false) {
        if (withHighlights) {
            val marks = entryRepository.listByType(EntryType.HIGHLIGHT)
                .filter { HighlightRef.sourceId(it.source) == entry.id }
            marks.forEach { entryRepository.deleteEntry(it.id) }
            forgetUnmarked(marks)
        }
        withContext(Dispatchers.IO) {
            entry.source?.let { raw ->
                if (HighlightRef.isPdfDocument(raw)) {
                    runCatching {
                        File(raw.removePrefix("${HighlightRef.PDF_SOURCE_MARKER}:")).delete()
                    }
                    return@let
                }
                // Film kaydının yolu önekli; önek atılmayınca altyazı dosyası hiç
                // silinmiyordu.
                val path = raw.removePrefix("${HighlightRef.SUBTITLE_SOURCE_MARKER}:")
                val json = File(path)
                runCatching { json.delete() }
                // Yanındaki .epub dosyasını da temizle.
                runCatching { File(path.removeSuffix(".json") + ".epub").delete() }
            }
        }
        covers.delete(entry.id)
        // PDF'in saklanan kenar kırpması da; okuyucu bu adla yazıyor.
        readerPrefs.edit().remove("cerceve_${entry.id}").apply()
        entryRepository.deleteEntry(entry.id)
    }

    private fun isReadable(source: String?): Boolean =
        HighlightRef.kind(source) in READABLE_KINDS

    /**
     * İşaret hangi türle kaydedilecek. Filmde işaretlediğin kelime kelime
     * listesinde "Filmden" görünmeli, "Kitaptan" değil.
     */
    private suspend fun kindOf(bookId: Long): String {
        val entry = entryRepository.getById(bookId) ?: return HighlightRef.KIND_BOOK
        return if (isFilm(entry)) HighlightRef.KIND_SUBTITLE else HighlightRef.KIND_BOOK
    }

    private companion object {
        private const val PAGE_PARTS = 1000f

        /** Bölüm resimlerinin bellekte tuttuğu en fazla yer. */
        const val IMAGE_CACHE_BYTES = 24 * 1024 * 1024

        /** PDF'ten künye örneği için bakılan sayfa. */
        const val PDF_SAMPLE_PAGES = 8

        /** Eski film kayıtlarında saklanmış bölüm adı. */
        val FILM_CHAPTER_TITLE = Regex("""\d+\. bölüm""")

        /** PDF kapağı için ilk sayfanın çizileceği genişlik. */
        const val COVER_WIDTH = 640

        /** Bir "bölüm"e kaç replik giriyor. Okuyucunun ilerleme çubuğu için. */
        const val FILM_CHAPTER_SENTENCES = 120

        /** Künye için gönderilecek en fazla karakter (~10 bin token). */
        const val SAMPLE_CHARS = 40_000

        val READABLE_KINDS = setOf(HighlightRef.KIND_BOOK, HighlightRef.KIND_SUBTITLE)
    }

    private fun encodeBook(book: EpubBook): String {
        val chapters = JSONArray()
        book.chapters.forEach { chapter ->
            val paragraphs = JSONArray()
            chapter.paragraphs.forEach { paragraphs.put(it) }
            chapters.put(
                JSONObject().apply {
                    put("t", chapter.title)
                    put("p", paragraphs)
                },
            )
        }
        return JSONObject().apply {
            put("title", book.title)
            put("author", book.author)
            put("chapters", chapters)
            if (book.language.isNotEmpty()) put("lang", book.language)
        }.toString()
    }

    private fun decodeBook(raw: String, fallbackTitle: String, fallbackAuthor: String): EpubBook {
        val root = JSONObject(raw)
        val chaptersJson = root.optJSONArray("chapters") ?: JSONArray()
        val chapters = (0 until chaptersJson.length()).map { index ->
            val chapter = chaptersJson.getJSONObject(index)
            val paragraphsJson = chapter.optJSONArray("p") ?: JSONArray()
            EpubChapter(
                title = chapter.optString("t"),
                paragraphs = (0 until paragraphsJson.length()).map { paragraphsJson.getString(it) },
            )
        }
        return EpubBook(
            title = root.optString("title").ifBlank { fallbackTitle },
            author = root.optString("author").ifBlank { fallbackAuthor },
            chapters = chapters,
            language = root.optString("lang"),
        )
    }
}

/**
 * [removed] işaretlerden tekrar satırı da silinecek kelimeler. Yalnız kelime
 * çalışmasına giden renkler (sarı işaretin tekrar satırı yok) ve yalnız
 * [remaining] içinde aynı kartı ayakta tutan bir işaret kalmayanlar.
 */
internal fun wordsToForget(removed: List<Entry>, remaining: List<Entry>): List<String> {
    fun studied(entry: Entry) = HighlightRef.color(entry.source) in HighlightRef.STUDIED_COLORS
    val alive = remaining.filter(::studied).mapTo(mutableSetOf()) { highlightKey(it.title) }
    return removed.filter { studied(it) && highlightKey(it.title) !in alive }.map { it.title }
}

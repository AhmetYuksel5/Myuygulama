package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.highlightKey
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.AiResult
import com.ahmety.uygulama.core.ai.OpenAiClient
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.lookup.SelectionLookup
import com.ahmety.uygulama.core.lookup.TextLanguage
import com.ahmety.uygulama.core.ai.WorkBriefStore
import android.graphics.Bitmap
import com.ahmety.uygulama.core.model.Entry
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Eser bilgisi penceresinin durumu. */
data class BriefUiState(
    val work: String,
    val text: String,
    val busy: Boolean = false,
    val error: String? = null,
)

data class BookShelfUiState(
    val books: List<Entry> = emptyList(),
    val importing: Boolean = false,
    /** Eklenen dosyanın adı; ilerleme satırında ne eklendiği görünsün diye. */
    val importingName: String? = null,
    val message: String? = null,
    val openBookId: Long? = null,
    /** Yeni yüklenen PDF mi; okuyucusu ayrı. */
    val openBookIsPdf: Boolean = false,
)

/** Raftaki eserin türü: kartın üst satırı ve süzgeç buna bakıyor. */
enum class ShelfKind { BOOK, PDF, FILM }

/**
 * Raftaki bir eser, kartın ihtiyaç duyduğu her şeyle birlikte.
 *
 * Kapak var mı, dosya yeniden okunabilir mi, ilerleme ne — bunlar diske
 * ya da veritabanına gidiyor. Eskiden kart çizilirken soruluyordu;
 * menü her açıldığında ana iş parçacığında dosya aranıyordu. Şimdi bir
 * kez, arka planda hesaplanıyor.
 */
data class ShelfItem(
    val entry: Entry,
    val kind: ShelfKind,
    val percent: Int,
    val hasCover: Boolean,
    val canRefresh: Boolean,
    /** Bölüm (kitap), kısım (film) ya da sayfa (PDF) numarası; 1'den başlar. */
    val position: Int,
)

data class ShelfUi(
    val items: List<ShelfItem> = emptyList(),
    /** 'Okumaya devam et' kartı; yoksa null. */
    val resume: ShelfItem? = null,
    /** İlk liste gelmeden boş raf gösterilmesin diye. */
    val loaded: Boolean = false,
)

data class CoverageUiState(
    val bookId: Long,
    val title: String,
    val assumedKnown: Int,
    val busy: Boolean = false,
    val result: BookCoverage? = null,
    val failed: Boolean = false,
    /** Bu pencereden Kelimeler'e eklenenler; düğme onay işaretine dönsün. */
    val added: Set<String> = emptySet(),
)

/**
 * En son açılan eser.
 *
 * Okuma kaydı (ReadingProgressEntity) ne zaman güncellendiğini tutuyor
 * ama depo bu bilgiyi dışarı vermiyor; 'Okumaya devam et' kartı için
 * ayrı, küçük bir kayıt yeterli. PDF'ler de rafdan açıldığında yazıldığı
 * için kart onları da gösterebiliyor.
 */
@Singleton
class LastOpenedStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("kitaplik_raf", Context.MODE_PRIVATE)

    var bookId: Long?
        get() = prefs.getLong(KEY, 0L).takeIf { it != 0L }
        set(value) = prefs.edit().putLong(KEY, value ?: 0L).apply()

    private companion object {
        const val KEY = "son_acilan"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookShelfViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: BookRepository,
    private val openAi: OpenAiClient,
    private val briefs: WorkBriefStore,
    private val coverageCalculator: BookCoverageCalculator,
    private val lastOpened: LastOpenedStore,
) : ViewModel() {

    /** Açık "ne kadarını anlarım" penceresi. */
    private val _coverage = MutableStateFlow<CoverageUiState?>(null)
    val coverage: StateFlow<CoverageUiState?> = _coverage.asStateFlow()

    fun openCoverage(entry: Entry) {
        _coverage.value = CoverageUiState(
            bookId = entry.id,
            title = entry.title,
            assumedKnown = coverageCalculator.assumedKnown,
        )
        computeCoverage()
    }

    /** Destede olmayan kelimelerden kaç tanesinin bilindiği varsayılsın. */
    fun setAssumedKnown(value: Int) {
        val current = _coverage.value ?: return
        coverageCalculator.assumedKnown = value
        _coverage.value = current.copy(assumedKnown = coverageCalculator.assumedKnown)
        computeCoverage()
    }

    fun closeCoverage() {
        _coverage.value = null
    }

    /**
     * Kapsam penceresindeki bilinmeyen kelimeyi Kelimeler'e ekler.
     *
     * Okurken mavi kalemle işaretlemenin aynısı: kelime esere bağlı bir
     * işaret olarak kaydediliyor, deste onu "Kitaptan" diye görüyor.
     * Bağlam cümlesi yok; kelime metinde onlarca kez geçiyor, hangisinin
     * seçileceği belli değil.
     */
    fun addUnknownWord(word: String) {
        val current = _coverage.value ?: return
        if (word in current.added) return
        _coverage.value = current.copy(added = current.added + word)
        viewModelScope.launch {
            val ok = runCatching {
                repository.setHighlight(current.bookId, word, "", HighlightColor.BLUE)
            }.isSuccess
            if (ok) {
                say("Kelimelere eklendi: $word")
            } else {
                _coverage.value = _coverage.value?.let { it.copy(added = it.added - word) }
                say("Eklenemedi: $word")
            }
        }
    }

    private fun computeCoverage() {
        val current = _coverage.value ?: return
        _coverage.value = current.copy(busy = true)
        viewModelScope.launch {
            val result = runCatching { coverageCalculator.coverage(current.bookId) }.getOrNull()
            val latest = _coverage.value ?: return@launch
            if (latest.bookId != current.bookId) return@launch
            _coverage.value = latest.copy(busy = false, result = result, failed = result == null)
        }
    }

    /**
     * Açık eser bilgisi penceresi. Eser bilgisi, kelime sorgularına eklenen
     * kısa tanıtım; ne dediğini görebilmek gerekiyor, çünkü model eseri
     * yanlış tanırsa bütün kartlar ondan etkileniyor.
     */
    private val _brief = MutableStateFlow<BriefUiState?>(null)
    val brief: StateFlow<BriefUiState?> = _brief.asStateFlow()

    /**
     * Eseri yeniden adlandırır.
     *
     * Eser bilgisi eserin adıyla saklandığı için o da taşınıyor; yoksa ad
     * değişince kelime sorgularının bağlamı sessizce kayboluyordu.
     */
    fun rename(book: Entry, title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank() || trimmed == book.title) return
        viewModelScope.launch {
            if (!repository.rename(book.id, trimmed)) return@launch
            briefs.get(book.title)?.let { brief ->
                briefs.put(trimmed, brief)
                briefs.forget(book.title)
            }
        }
    }

    /** Kapağı cihazdaki bir görselden koyar. */
    fun setCover(bookId: Long, uri: Uri) {
        viewModelScope.launch {
            if (repository.setCover(bookId, uri)) {
                bumpCover()
                say("Kapak değişti")
            } else {
                say("Bu görsel kapak yapılamadı")
            }
        }
    }

    /**
     * Kapağı internetten getirir.
     *
     * Open Library'nin kapsamı dar; bulunamaması olağan bir sonuç, hata
     * değil. O yüzden bulunamayınca elle koyma yolu hatırlatılıyor.
     */
    fun fetchCover(book: Entry) {
        say("Kapak aranıyor…")
        viewModelScope.launch {
            val found = runCatching { repository.fetchCover(book.id, book.title) }
                .getOrDefault(false)
            if (found) bumpCover()
            say(
                if (found) {
                    "Kapak bulundu"
                } else {
                    "Kapak bulunamadı; tarayıcıda arayıp galeriden seçebilirsin"
                },
            )
        }
    }

    fun clearCover(bookId: Long) {
        repository.clearCover(bookId)
        bumpCover()
        say("Kapak kaldırıldı")
    }

    /**
     * Kapak değişince kart yeniden okusun diye artan sayaç. Dosyanın yolu
     * aynı kaldığı için resmin değiştiğini başka türlü anlamanın yolu yok.
     */
    var coverVersion by mutableIntStateOf(0)
        private set

    private fun bumpCover() {
        coverVersion++
        reloadShelf()
    }

    fun openBrief(entry: Entry) {
        _brief.value = BriefUiState(
            work = entry.title,
            text = briefs.get(entry.title).orEmpty(),
        )
    }

    fun closeBrief() {
        _brief.value = null
    }

    fun generateBrief() {
        val current = _brief.value ?: return
        if (current.busy) return
        _brief.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            val sample = runCatching { repository.sampleFor(current.work) }.getOrDefault("")
            if (sample.isBlank()) {
                _brief.value = current.copy(busy = false, error = "Eserin metni bulunamadı.")
                return@launch
            }
            when (val result = openAi.describeWork(current.work, sample)) {
                is AiResult.Ok -> {
                    briefs.put(current.work, result.value)
                    _brief.value = current.copy(text = result.value, busy = false)
                }

                is AiResult.Failed -> _brief.value = current.copy(
                    busy = false,
                    error = result.reason,
                )
            }
        }
    }

    private val _state = MutableStateFlow(BookShelfUiState())
    val state: StateFlow<BookShelfUiState> = _state.asStateFlow()

    /** Durum mesajı; ekran onu snackbar'da gösterip temizliyor. */
    private fun say(message: String) {
        _state.value = _state.value.copy(message = message)
    }

    /** Kayıt bir film altyazısı mı: kitaplıkta ayrı etiket ve süzgeç için. */
    fun isFilm(entry: Entry): Boolean = repository.isFilm(entry)

    val books: StateFlow<List<Entry>> = repository.observeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Rafı yeniden hesaplatan sayaç. Okuyucudan dönünce ilerleme değişmiş
     * oluyor ama kayıt listesi aynı kaldığı için akış kendiliğinden
     * yeniden yayınlamıyor.
     */
    private val reload = MutableStateFlow(0)

    fun reloadShelf() {
        reload.value++
    }

    val shelf: StateFlow<ShelfUi> = combine(repository.observeBooks(), reload) { list, _ -> list }
        .mapLatest { list -> buildShelf(list) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShelfUi())

    private suspend fun buildShelf(list: List<Entry>): ShelfUi = withContext(Dispatchers.IO) {
        val items = list.map { entry ->
            val kind = when {
                repository.isFilm(entry) -> ShelfKind.FILM
                repository.isPdf(entry) -> ShelfKind.PDF
                else -> ShelfKind.BOOK
            }
            val percent = runCatching { repository.readingPercent(entry.id) }.getOrDefault(0)
            val position = runCatching {
                if (kind == ShelfKind.PDF) repository.lastPage(entry.id) else repository.lastChapter(entry.id)
            }.getOrDefault(0) + 1
            ShelfItem(
                entry = entry,
                kind = kind,
                percent = percent,
                hasCover = runCatching { repository.coverFile(entry.id) != null }.getOrDefault(false),
                // PDF'in yanında ayrıştırılacak bir EPUB yok.
                canRefresh = kind != ShelfKind.PDF &&
                    runCatching { repository.canRefresh(entry) }.getOrDefault(false),
                position = position,
            )
        }
        // Devam kartı: en son açılan bitmemiş eser. Açılma kaydı yoksa
        // (ya da o eser silinmiş, bitmişse) yarıda kalanlardan en son
        // dokunulanı; kaydın güncellenme anı dışarı verilmediği için
        // eserin kendi güncellenme anı kullanılıyor.
        val unfinished = items.filter { it.percent < 100 }
        val resume = lastOpened.bookId
            ?.let { id -> unfinished.firstOrNull { it.entry.id == id } }
            ?: unfinished.filter { it.percent > 0 }.maxByOrNull { it.entry.updatedAt }
        ShelfUi(items = items, resume = resume, loaded = true)
    }

    /** Raftan bir eser açılırken: devam kartı onu göstersin. */
    fun markOpened(bookId: Long) {
        lastOpened.bookId = bookId
    }

    fun import(uri: Uri) {
        if (_state.value.importing) return
        _state.value = _state.value.copy(importing = true, importingName = null, message = null)
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { displayNameOf(uri) }
            if (_state.value.importing) _state.value = _state.value.copy(importingName = name)
            when (val result = repository.import(uri)) {
                is ImportResult.Imported -> {
                    lastOpened.bookId = result.entryId
                    _state.value = BookShelfUiState(
                        importing = false,
                        message = "Eklendi: ${result.title}",
                        openBookId = result.entryId,
                        openBookIsPdf = result.pdf,
                    )
                }

                is ImportResult.Failed -> _state.value = BookShelfUiState(
                    importing = false,
                    message = result.reason,
                )
            }
        }
    }

    /** Seçilen dosyanın görünen adı; ilerleme satırı 'Ekleniyor: …' desin. */
    private fun displayNameOf(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    fun consumeOpenRequest() {
        _state.value = _state.value.copy(openBookId = null)
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun delete(entry: Entry, withWords: Boolean = false) {
        viewModelScope.launch { repository.deleteBook(entry, withWords) }
    }

    /**
     * Esere ait işaret sayısı. Silme kutusu açılırken sorulup gösteriliyor:
     * "kelimeleriyle sil" derken kaç kelimeden söz ettiğimiz belli olsun.
     */
    suspend fun highlightCount(entry: Entry): Int = repository.highlightCount(entry.id)

    /** Kitaplık satırındaki ilerleme çizgisi için. */
    suspend fun progressOf(bookId: Long): Int = repository.readingPercent(bookId)

    /** Kitabı EPUB'ından yeniden ayrıştırır (resimler, kapak). */
    fun refresh(entry: Entry) {
        viewModelScope.launch {
            val ok = repository.refresh(entry)
            if (ok) bumpCover()
            say(
                if (ok) {
                    "Dosya yeniden okundu; resimler ve kapak geldi"
                } else {
                    "Yeniden okunamadı: eserin dosyası bulunamadı"
                },
            )
        }
    }

    fun canRefresh(entry: Entry): Boolean = repository.canRefresh(entry)

    /** Kayıt bir PDF mi; okuyucusu ayrı. */
    fun isPdf(entry: Entry): Boolean = repository.isPdf(entry)

    /** Kitabın kapağı; yoksa null ve satır renkli sırta düşüyor. */
    fun coverOf(bookId: Long) = repository.coverFile(bookId)
}

data class ReaderUiState(
    val book: EpubBook? = null,
    val chapterIndex: Int = 0,
    /** Kelime/öbek (küçük harf) -> renk. Paragrafları boyamak için. */
    val highlightColors: Map<String, HighlightColor> = emptyMap(),
    /** Anahtar -> kayıtlı yerler (ham, [encodePlace] biçiminde); yeri olmayan işaret yok. */
    val highlightPlaces: Map<String, List<String>> = emptyMap(),
    val loading: Boolean = true,
    /** Kitabın başından bu bölüme kadarki karakter sayısı. */
    val charsBefore: Int = 0,
    val totalChars: Int = 1,
    val chapterChars: Int = 1,
    /** Film altyazısı mı: 'Bölüm' yerine 'Kısım', 'Kitap' yerine 'Film' denir. */
    val film: Boolean = false,
)

@HiltViewModel
class BookReaderViewModel @Inject constructor(
    private val repository: BookRepository,
    private val entries: EntryRepository,
    private val lastOpened: LastOpenedStore,
    openAi: OpenAiClient,
    briefs: WorkBriefStore,
) : ViewModel() {

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    /** Seçim kutusunun arkası: karşılık, soru, kart. Üç okuyucuda aynı. */
    val words = SelectionLookup(openAi, briefs, viewModelScope) {
        _state.value.book?.title.orEmpty()
    }

    private var bookId: Long = 0L

    /** Bölüm başlangıçlarının karakter toplamı; ilerleme yüzdesi için. */
    private var chapterOffsets: List<Int> = emptyList()

    fun load(id: Long) {
        if (bookId == id && _state.value.book != null) return
        bookId = id
        // Raftaki 'Okumaya devam et' kartı en son açılanı gösteriyor; kitap
        // rafın dışından (bildirim, kelime kartı) açılsa da doğru kalsın.
        lastOpened.bookId = id
        viewModelScope.launch {
            val book = repository.loadBook(id)
            // Dil kitapla birlikte saklı; burada yalnız okunuyor.
            words.autoGloss = book?.language != TextLanguage.TURKISH
            val film = runCatching { entries.getById(id)?.let(repository::isFilm) }
                .getOrNull() ?: false
            val chapters = book?.chapters.orEmpty()
            val lengths = chapters.map { chapter ->
                chapter.paragraphs.sumOf { it.length + 1 }.coerceAtLeast(1)
            }
            chapterOffsets = lengths.runningFold(0) { acc, length -> acc + length }

            val chapter = repository.lastChapter(id)
                .coerceIn(0, (chapters.lastIndex).coerceAtLeast(0))
            _state.value = ReaderUiState(
                book = book,
                chapterIndex = chapter,
                loading = false,
                charsBefore = chapterOffsets.getOrElse(chapter) { 0 },
                totalChars = chapterOffsets.lastOrNull()?.coerceAtLeast(1) ?: 1,
                chapterChars = lengths.getOrElse(chapter) { 1 },
                film = film,
            )
            refreshHighlights()
        }
    }

    /**
     * Kaldığın paragraf. "Bir kez tüketilen" bir değer değil, her seferinde
     * depodan okunuyor: telefonu çevirince ya da tema değişince ekran
     * yeniden kuruluyor ama görünüm modeli yaşamaya devam ettiği için
     * tüketilmiş bir değerle bölümün başına dönülüyordu.
     *
     * Bölüm değiştirmek zaten 0 yazdığı için ileri geçişte metnin başından
     * başlanıyor.
     */
    suspend fun lastSpot(): Pair<Int, Int> = repository.lastSpot(bookId)

    fun selectChapter(index: Int) {
        val chapters = _state.value.book?.chapters.orEmpty()
        val safe = index.coerceIn(0, chapters.lastIndex.coerceAtLeast(0))
        _state.value = _state.value.copy(
            chapterIndex = safe,
            charsBefore = chapterOffsets.getOrElse(safe) { 0 },
            chapterChars = (chapterOffsets.getOrElse(safe + 1) { 0 } -
                chapterOffsets.getOrElse(safe) { 0 }).coerceAtLeast(1),
        )
        viewModelScope.launch {
            repository.saveLastChapter(bookId, safe)
            repository.saveLastParagraph(bookId, 0)
        }
    }

    /** Okurken kaldığın paragrafı kaydeder. */
    fun savePosition(paragraphIndex: Int, offset: Int) {
        viewModelScope.launch { repository.saveLastParagraph(bookId, paragraphIndex, offset) }
    }

    /** Bölüm içindeki bir resim; okuyucu çizerken istiyor. */
    suspend fun chapterImage(entryPath: String, maxWidth: Int): Bitmap? =
        repository.chapterImage(bookId, entryPath, maxWidth)

    /** Okurken hesaplanan yüzdeyi kitaplığın kullanması için saklar. */
    fun saveProgress(percent: Int) {
        if (bookId == 0L) return
        viewModelScope.launch { repository.saveReadingPercent(bookId, percent) }
    }

    /** [place]: seçimin bölümdeki yeri ([encodePlace]); işaret yalnız orada boyanıyor. */
    fun highlight(word: String, contextSentence: String, color: HighlightColor, place: String? = null) {
        viewModelScope.launch {
            repository.setHighlight(bookId, word, contextSentence, color, place)
            refreshHighlights()
        }
    }

    fun removeHighlight(word: String, place: String? = null) {
        viewModelScope.launch {
            repository.removeHighlight(bookId, word, place)
            refreshHighlights()
        }
    }

    private suspend fun refreshHighlights() {
        val entries = repository.highlightsFor(bookId)
        val colors = entries.mapNotNull { entry ->
            val color = HighlightRef.color(entry.source) ?: return@mapNotNull null
            // Katlama uzunluğu koruyor; lowercase() "İ"yi iki karaktere
            // çevirip işareti hiç boyanmaz hâle getiriyordu.
            highlightKey(entry.title) to color
        }.toMap()
        val places = entries
            .mapNotNull { entry ->
                HighlightRef.places(entry.source).takeIf { it.isNotEmpty() }?.let { highlightKey(entry.title) to it }
            }
            .toMap()
        _state.value = _state.value.copy(highlightColors = colors, highlightPlaces = places)
    }
}

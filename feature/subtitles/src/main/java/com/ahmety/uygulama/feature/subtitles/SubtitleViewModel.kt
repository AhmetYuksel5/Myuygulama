package com.ahmety.uygulama.feature.subtitles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SubtitleUiState(
    val query: String = "",
    val year: String = "",
    val busy: Boolean = false,
    val step: String = "",
    val pair: SubtitlePair? = null,
    val picks: List<SubtitlePick> = emptyList(),
    /** Eklenecek olanlar. Baştan hepsi seçili; istemediğini çıkarıyorsun. */
    val chosen: Set<String> = emptySet(),
    /** Zorluk eşiği, 0-100. */
    val difficulty: Int = 60,
    /** Öğrenilen dil: altyazının hangi dilde indirileceği. */
    val language: SubtitleLanguage = SubtitleLanguage.ENGLISH,
    /** Ekranda kalan kısa durum metni (hata ya da "bir şey çıkmadı"). İnsan diliyle. */
    val message: String? = null,
    val failed: Boolean = false,
    /**
     * Hatanın ham hâli (istisna zinciri, sunucu yanıtı). Yalnız 'Ayrıntı'
     * açılınca görünür: ilk bakışta sınıf adı okumak kullanıcıya ne
     * yapacağını söylemiyordu.
     */
    val detail: String? = null,
    /** Hatanın yanındaki düğme ne yapsın; null ise düğme yok. */
    val errorAction: SubtitleErrorAction? = null,
    /**
     * Bir kez gösterilecek başarı bildirimi (snackbar). Ekran gösterince
     * [SubtitleViewModel.consumeNotice] ile siliyor; yoksa döndürünce
     * aynı bildirim yeniden çıkardı.
     */
    val notice: String? = null,
    val configured: Boolean = false,
    /** Film kitaplığa eklendiyse kaydın kimliği; ikinci kez eklenmesin diye. */
    val savedMovieId: Long? = null,
)

/** Hata satırındaki düğmenin işi. */
enum class SubtitleErrorAction { Retry, Settings }

/**
 * Kullanıcıya gösterilecek hata: kısa, düz Türkçe metin + ham ayrıntı.
 *
 * İstemci ve depo hataları kendi cümleleriyle geliyor ("Sunucu 503 döndü",
 * "Bağlantı kurulamadı: Unable to resolve host…"); bunlar ayrıntıya
 * iniyor, ekranda ne olduğu ve ne yapılacağı kalıyor.
 */
data class SubtitleError(
    val message: String,
    val detail: String?,
    val action: SubtitleErrorAction? = SubtitleErrorAction.Retry,
)

internal object SubtitleErrors {

    /**
     * Ham hata metnini insan diline çevirir. İstemci dosyası durum kodunu
     * metne gömüyor; ayrımı o metin üzerinden yapmak zorundayız, sınıf
     * değiştirmeden tipli hata taşımanın yolu yok.
     */
    fun of(reason: String, fallback: String = "Altyazılar getirilemedi."): SubtitleError {
        val text = reason.lowercase()
        return when {
            "bulunamadı" in text && "indirildi" !in text ->
                SubtitleError("Bu film için altyazı bulunamadı.", reason, action = null)

            "anahtarı girilmemiş" in text ->
                SubtitleError("OpenSubtitles hesabı bağlı değil.", reason, SubtitleErrorAction.Settings)

            "içi okunamadı" in text ->
                SubtitleError(
                    "Altyazı indirildi ama okunamadı. Günlük indirme sınırı dolmuş olabilir; " +
                        "altyazı ayarlarına kullanıcı adı ve parolanı girersen sınır artar.",
                    reason,
                    SubtitleErrorAction.Settings,
                )

            "hakkın doldu" in text ->
                SubtitleError(
                    "Günlük indirme sınırı doldu. Kullanıcı adı ve parolanı girersen sınır artar.",
                    reason,
                    SubtitleErrorAction.Settings,
                )

            "reddedildi" in text ->
                SubtitleError(
                    "Anahtar kabul edilmedi. Altyazı ayarlarından yeniden gir.",
                    reason,
                    SubtitleErrorAction.Settings,
                )

            "çok sık" in text ->
                SubtitleError("Çok sık istek gönderildi. Biraz bekleyip yeniden dene.", reason)

            "bağlantı kurulamadı" in text && looksOffline(text) ->
                SubtitleError("İnternet bağlantısı yok. Bağlanınca yeniden dene.", reason)

            "yanıt vermiyor" in text || "sunucusunda hata" in text || "bağlantı kurulamadı" in text ->
                SubtitleError("OpenSubtitles şu an cevap vermiyor. Biraz sonra yeniden dene.", reason)

            "kullanıcı adı ve parola" in text ->
                SubtitleError("Kullanıcı adı ve parolanın ikisi de gerekli.", reason, SubtitleErrorAction.Settings)

            else -> SubtitleError(fallback, reason)
        }
    }

    /** Ad çözülemiyorsa ya da ağ yoksa sunucuyu suçlamak yanlış olur. */
    private fun looksOffline(text: String): Boolean =
        "resolve host" in text || "no address" in text || "network is unreachable" in text ||
            "failed to connect" in text

    /**
     * Hatanın teknik dökümü: sebep zinciri ve çıktığı satır.
     *
     * Yalnız `message` yazınca bazı hatalar tek başına anlamsız kalıyordu
     * (sınıf yüklenemediğinde ileti yalnızca sınıfın adı oluyor). Bu döküm
     * ekranda değil, 'Ayrıntı' açılınca görünüyor.
     */
    fun describe(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }
            .take(3)
            .joinToString(" ← ") {
                "${it::class.java.simpleName}: ${it.message ?: "-"}"
            }
        val frame = error.stackTrace.firstOrNull()?.let {
            "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
        }
        return listOfNotNull(chain, frame).joinToString(" @ ")
    }
}

@HiltViewModel
class SubtitleViewModel @Inject constructor(
    private val repository: SubtitleRepository,
    private val settings: SubtitleSettings,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SubtitleUiState(
            configured = settings.configured,
            difficulty = settings.difficulty,
            language = settings.language,
        ),
    )
    val state: StateFlow<SubtitleUiState> = _state.asStateFlow()

    /**
     * Anahtarın girilip girilmediğini yeniden okur. Ayar penceresi her
     * kapanışta (dışına dokunarak kapatılsa da) ve ekran öne geldiğinde
     * çağrılıyor; eskiden yalnız 'Kapat' düğmesi tazelediği için dışarı
     * dokunup kapatınca "anahtar yok" uyarısı takılı kalıyordu.
     */
    fun refreshConfigured() {
        _state.value = _state.value.copy(configured = settings.configured)
    }

    fun onQueryChange(value: String) {
        _state.value = _state.value.copy(query = value)
    }

    fun onYearChange(value: String) {
        _state.value = _state.value.copy(year = value.filter { it.isDigit() }.take(4))
    }

    /**
     * Kaydırıcı sürüklenirken yalnız ekrandaki değer değişir; saklama ve
     * listeyi yeniden kurma bırakınca ([applyDifficulty]). Her karede diske
     * yazmaya gerek yok.
     */
    fun onDifficultyChange(value: Int) {
        _state.value = _state.value.copy(difficulty = value.coerceIn(0, 100))
    }

    /** Dil değişince eldeki seçim geçersiz: yeni altyazı indirmek gerekiyor. */
    fun onLanguageChange(value: SubtitleLanguage) {
        if (_state.value.busy || _state.value.language == value) return
        settings.language = value
        _state.value = _state.value.copy(
            language = value,
            picks = emptyList(),
            chosen = emptySet(),
            pair = null,
            message = null,
            failed = false,
            detail = null,
            errorAction = null,
        )
    }

    /**
     * Zorluk bırakılınca saklanır. Altyazı zaten indirilmişse yeniden
     * indirmeden liste yeni eşikle kurulur — kaydırıcıyı deneyerek
     * ayarlayabilesin.
     */
    fun applyDifficulty() {
        settings.difficulty = _state.value.difficulty
        val pair = _state.value.pair ?: return
        if (_state.value.busy) return
        viewModelScope.launch { extract(pair) }
    }

    /** Listeden çıkar / geri al. */
    fun toggle(pick: SubtitlePick) {
        val current = _state.value.chosen
        _state.value = _state.value.copy(
            chosen = if (pick.text in current) current - pick.text else current + pick.text,
        )
    }

    /** Hepsini seç; tek tek işaretlemek kırk satırda yorucuydu. */
    fun selectAll() {
        _state.value = _state.value.copy(chosen = _state.value.picks.map { it.text }.toSet())
    }

    /** Hiçbirini seçme; birkaçını eklemek isteyen önce temizleyip seçiyor. */
    fun selectNone() {
        _state.value = _state.value.copy(chosen = emptySet())
    }

    /** Snackbar gösterildi; ikinci kez çıkmasın. */
    fun consumeNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    fun prepare() {
        val current = _state.value
        if (current.busy || current.query.isBlank()) return
        _state.value = current.copy(
            busy = true,
            step = "Altyazılar aranıyor…",
            message = null,
            failed = false,
            detail = null,
            errorAction = null,
            picks = emptyList(),
            chosen = emptySet(),
            pair = null,
            savedMovieId = null,
        )
        viewModelScope.launch {
            // Beklenmedik bir hata ekranı kapatmasın: ne olduğunu yazıp
            // duruyoruz, kullanıcı yeniden deneyebiliyor.
            val outcome = runCatching {
                repository.prepare(current.query, current.year.toIntOrNull(), current.language)
            }
            val error: SubtitleError? = outcome.fold(
                onSuccess = { result ->
                    when (result) {
                        is SubtitleResult.Failed -> SubtitleErrors.of(result.reason)
                        is SubtitleResult.Ok -> null
                    }
                },
                onFailure = { SubtitleError("Altyazılar getirilemedi.", SubtitleErrors.describe(it)) },
            )
            if (error != null) {
                _state.value = _state.value.copy(
                    busy = false,
                    step = "",
                    message = error.message,
                    failed = true,
                    detail = error.detail,
                    errorAction = error.action,
                )
                return@launch
            }
            val pair = (outcome.getOrNull() as SubtitleResult.Ok).value
            _state.value = _state.value.copy(pair = pair)
            extract(pair)
        }
    }

    /**
     * Altyazıdan seçimi kurar. İndirmeden bağımsız: eşik değişince yeniden
     * çağrılıyor.
     */
    private suspend fun extract(pair: SubtitlePair) {
        _state.value = _state.value.copy(busy = true, step = "Zor kelime ve ifadeler seçiliyor…")
        // Çıkarma patlarsa bunu "bir şey bulunamadı" diye göstermek
        // yanıltıyordu: hata olarak gösteriyoruz, sebebi ayrıntıda.
        val extracted = runCatching {
            repository.extract(
                pair = pair,
                minDifficulty = _state.value.difficulty,
                wordLimit = WORD_LIMIT,
                sentenceLimit = SENTENCE_LIMIT,
            )
        }
        val picks = extracted.getOrDefault(emptyList())
        val failure = extracted.exceptionOrNull()
        _state.value = _state.value.copy(
            busy = false,
            step = "",
            picks = picks,
            chosen = picks.map { it.text }.toSet(),
            message = when {
                failure != null -> "Kelimeler seçilemedi."
                picks.isEmpty() -> "Bu zorlukta bir şey çıkmadı. Zorluğu düşürüp yeniden dene."
                else -> null
            },
            failed = failure != null,
            detail = failure?.let { SubtitleErrors.describe(it) },
            errorAction = null,
        )
    }

    /**
     * Filmi yalnızca okumak için kitaplığa ekler.
     *
     * Kelime seçmeden altyazıyı okuyabilmek gerekiyordu; eskiden film ancak
     * en az bir madde eklendiğinde kaydediliyordu.
     */
    fun saveFilm() {
        val current = _state.value
        val pair = current.pair ?: return
        if (current.busy || current.savedMovieId != null) return
        _state.value = current.copy(busy = true, step = "Kitaplığa ekleniyor…")
        viewModelScope.launch {
            val id = runCatching { repository.saveFilm(pair) }.getOrNull()
            _state.value = _state.value.copy(
                busy = false,
                step = "",
                savedMovieId = id,
                notice = if (id == null) {
                    "Kitaplığa eklenemedi"
                } else {
                    "Kitaplığa eklendi; okurken kendin de işaretleyebilirsin"
                },
            )
        }
    }

    fun save() {
        val current = _state.value
        val pair = current.pair ?: return
        val picks = current.picks.filter { it.text in current.chosen }
        if (current.busy || picks.isEmpty()) return
        _state.value = current.copy(busy = true, step = "Ekleniyor…")
        viewModelScope.launch {
            val result = runCatching { repository.save(pair, picks, current.savedMovieId) }.getOrNull()
            if (result == null) {
                // Eklenemediyse listeyi silmiyoruz: seçim kaybolmasın,
                // yeniden denenebilsin.
                _state.value = _state.value.copy(busy = false, step = "", notice = "Eklenemedi, yeniden dene")
                return@launch
            }
            val words = picks.count { !it.sentence }
            val phrases = picks.size - words
            val what = listOfNotNull(
                words.takeIf { it > 0 }?.let { "$it kelime" },
                phrases.takeIf { it > 0 }?.let { "$it ifade" },
            ).joinToString(" ve ")
            _state.value = _state.value.copy(
                busy = false,
                step = "",
                picks = emptyList(),
                chosen = emptySet(),
                // Film bu adımda kaydedildiyse kimliğini tutuyoruz: aynı
                // film "Kitaplığa ekle" ile ikinci kez eklenmesin.
                savedMovieId = result.movieId ?: current.savedMovieId,
                message = null,
                failed = false,
                detail = null,
                notice = "$what eklendi; film Kitaplık'ta da okunabilir",
            )
        }
    }

    private companion object {
        /**
         * Bir filmden çıkarılan en fazla kelime. Sınırsız olsaydı tek filmden
         * üç yüz kelime düşerdi ve tekrar programı boğulurdu.
         */
        const val WORD_LIMIT = 40

        /** Bir filmden alınacak en fazla zor cümle. */
        const val SENTENCE_LIMIT = 15
    }
}

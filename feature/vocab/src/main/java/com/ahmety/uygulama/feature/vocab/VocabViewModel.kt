package com.ahmety.uygulama.feature.vocab

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.AiResult
import com.ahmety.uygulama.core.ai.AiSettings
import com.ahmety.uygulama.core.ai.LearnLanguage
import com.ahmety.uygulama.core.designsystem.ExampleHelp
import com.ahmety.uygulama.core.designsystem.ExampleHelpers
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.sameCardKey
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ahmety.uygulama.core.ai.OpenAiClient
import com.ahmety.uygulama.core.ai.WorkBriefStore
import com.ahmety.uygulama.feature.ebook.BookRepository
import com.ahmety.uygulama.core.database.entity.VocabProgressEntity
import com.ahmety.uygulama.core.model.Collocation
import com.ahmety.uygulama.core.model.VocabDecision
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.VocabSource
import com.ahmety.uygulama.core.model.VocabStatus
import com.ahmety.uygulama.core.model.VocabWord
import com.ahmety.uygulama.core.model.isDueOn
import com.ahmety.uygulama.core.model.startOfDay
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Destenin hangi kelimeleri göstereceği.
 *
 * Kaynak süzgeci ayrı: [VocabFilter.sourceName] belirli bir kitabı ya da
 * filmi seçmeye yarıyor, kip ise öğrenme durumunu süzüyor.
 */
enum class VocabMode(val label: String) {
    /**
     * Varsayılan: öğrenmediğin her kelime. Yeni bir kitap ya da film
     * eklendiğinde ilk görmek istediğin şey bu.
     */
    ALL("Tümü"),

    /** Hiç karar vermediklerin. */
    NEW("Yeni"),

    /** Vadesi gelen tekrarlar. Program çalışmaya başladıkça dolar. */
    TODAY("Tekrar"),

    /** Aşağı atılan, şimdilik gerekmeyenler. */
    IGNORED("Önemsiz"),

    /** Öğrenildi denilenler; gözden geçirmek için. */
    KNOWN("Öğrendiklerim"),
}

/**
 * Kalem süzgeci.
 *
 * Kitapta mavi işaretlediklerin kelime, kırmızı işaretlediklerin ise
 * anlamadığın cümle/cümlecik. İkisi farklı iş: kelime ezberlerken cümle
 * çözümlemesi araya girmesin diye ayrı ayrı çalışılabiliyor.
 */
enum class VocabPen(val label: String) {
    // Sözlükte mavi kalem "Kelime", kırmızı kalem "İfade"; renk adı tek
    // başına anlam taşımasın diye etiket türü söylüyor.
    BOTH("Hepsi"),
    RED("İfade"),
    BLUE("Kelime"),
}

/** Kaynak süzgeci: tümü, yalnız kitaplar, yalnız filmler ya da tek bir başlık. */
data class VocabFilter(
    val source: VocabSource? = null,
    val sourceName: String = "",
    val pen: VocabPen = VocabPen.BOTH,
    /**
     * Yalnız kaynağı silinmiş kelimeler.
     *
     * Kitap ya da film silindiğinde işaretlemeleri kalıyordu; o kelimeler
     * listede adsız duruyor ve hiçbir kaynak çipine düşmüyordu. Toplu
     * silinebilmeleri için önce görülebilmeleri gerekiyor.
     */
    val orphan: Boolean = false,
)

/** Kart hakkında sorulan sorunun durumu. */
data class QuestionUiState(
    val word: VocabWord,
    val asked: String = "",
    val answer: String = "",
    val busy: Boolean = false,
    val error: String? = null,
)

/**
 * Destede verilen kararın kısa bildirimi. Ekran bunu 'Geri al' düğmeli
 * snackbar olarak gösteriyor: yanlış yöne kaydırılan kart tek dokunuşla
 * geri gelsin.
 */
data class DecisionNotice(val message: String)

/** Yapay zekâ anahtarı yokken verilen ileti; ekran buna 'Anahtar ekle' düğmesi koyuyor. */
/** Örnek cümle çevirilerinin tutulduğu dosya. */
private const val EXAMPLE_PREFS = "merkez_ornek_ceviri"

const val AI_KEY_MISSING = "Görsel için OpenAI anahtarı eklenmemiş."

/** Tam listedeki bir satır: kelime, kaynağı ve nerede olduğu. */
data class VocabListItem(
    val word: VocabWord,
    val status: VocabStatus?,
)

data class VocabUiState(
    val deck: List<VocabWord> = emptyList(),
    val mode: VocabMode = VocabMode.ALL,
    val knownCount: Int = 0,
    val learningCount: Int = 0,
    val unsureCount: Int = 0,
    val bookCount: Int = 0,
    val subtitleCount: Int = 0,
    val selectionCount: Int = 0,
    val listCount: Int = 0,
    val articleCount: Int = 0,
    val manualCount: Int = 0,
    /** Kaynağı silinmiş kelime sayısı; sıfırsa çip hiç görünmüyor. */
    val orphanCount: Int = 0,
    /** Seçili kaynakta hiç karar verilmemiş kelime sayısı. */
    val newCount: Int = 0,
    /** Seçili kaynaktaki toplam kelime sayısı. */
    val totalCount: Int = 0,
    /** Kırmızı ve mavi kalemli kelime sayıları (kalem süzgecinden önce). */
    val redCount: Int = 0,
    val blueCount: Int = 0,
    /** Seçili kapsamdaki her kelime, alfabetik: "hepsini gör" listesi için. */
    val list: List<VocabListItem> = emptyList(),
    /** Bugünkü iş: vadesi gelen tekrarlar ve bugünün yeni kelimeleri. */
    val dueReviews: Int = 0,
    val dueNew: Int = 0,
    /** Sonraki tekrarın kaç gün sonra olduğu; deste bitince gösteriliyor. */
    val nextDueInDays: Int? = null,
    /** Süzgeç listesi için: elindeki kitap ve film adları. */
    val sources: List<Pair<VocabSource, String>> = emptyList(),
    /**
     * Süzgeçte her eserin yanında yazan kelime sayısı (kalem süzgecine uyar). Anahtar tür ve
     * ad: filmi olan kitabın adı aynı oluyor, ikisinin kelimeleri tek satırda toplanıyordu.
     */
    val sourceCounts: Map<Pair<VocabSource, String>, Int> = emptyMap(),
    /**
     * Bu kapsamda (kip + süzgeç) şimdiye dek karar verilen kelime sayısı ve
     * oturumun toplamı. Destenin altındaki '3/20' bundan geliyor.
     */
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val filter: VocabFilter = VocabFilter(),
    val loaded: Boolean = false,
    /**
     * Verilen karar sayısı. Karttaki animasyon durumunun anahtarına giriyor:
     * aynı kelime üstte kalsa bile (deste tek kartlıysa ya da "geç" denen
     * kelime yine öne geldiyse) kart yeniden kuruluyor. Bu olmadan kart
     * ekran dışında donup kalıyordu.
     */
    val turn: Int = 0,
) {
    val remaining: Int get() = deck.size

    /** Tekrar destesindeki kelime sayısı. */
    val dueToday: Int get() = dueReviews + dueNew
}

@HiltViewModel
class VocabViewModel @Inject constructor(
    private val repository: VocabRepository,
    private val openAi: OpenAiClient,
    private val aiSettings: AiSettings,
    private val briefs: WorkBriefStore,
    private val books: BookRepository,
    private val images: WordImageStore,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    /**
     * Anlamı getirilen kelimeler (yükleniyor göstergesi için). Birden çok: kartlar yanıttan
     * hızlı geçiliyor; tek kelime tutulurken sonraki kartın isteği sessizce düşüyordu.
     */
    private val _enriching = MutableStateFlow<Set<String>>(emptySet())
    val enriching: StateFlow<Set<String>> = _enriching

    private fun whileEnriching(word: VocabWord, block: suspend () -> Unit) {
        if (word.word in _enriching.value) return
        _enriching.update { it + word.word }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _enriching.update { it - word.word }
            }
        }
    }

    /** Görseli üretilen kelime. */
    private val _imaging = MutableStateFlow<String?>(null)
    val imaging: StateFlow<String?> = _imaging

    /**
     * Görsel dosyaya yazılıyor, veritabanına değil; akış kendiliğinden
     * tetiklenmiyor. Sayaç artınca kart görseli yeniden okuyor.
     */
    private val _imageTurn = MutableStateFlow(0)
    val imageTurn: StateFlow<Int> = _imageTurn

    /** Kartın göstereceği görsel; yoksa null. Dosya okuması arka planda. */
    fun imageOf(word: String): android.graphics.Bitmap? = images.load(word)

    /**
     * Kelime için hatırlatıcı görsel üretir.
     *
     * İsteğe bağlı: her kart açılışında kendiliğinden üretilse hem para
     * yakardı hem beklerdin. Bir kez üretiliyor, sonra dosyadan geliyor.
     */
    fun generateImage(word: VocabWord) {
        if (_imaging.value != null) {
            if (_imaging.value != word.word) _aiMessage.value = "Başka bir görsel hazırlanıyor."
            return
        }
        if (!aiSettings.configured) {
            _aiMessage.value = AI_KEY_MISSING
            return
        }
        _imaging.value = word.word
        viewModelScope.launch {
            when (val result = openAi.generateImage(word.word, word.meaning)) {
                is AiResult.Ok -> {
                    val saved = withContext(Dispatchers.IO) { images.save(word.word, result.value) }
                    _aiMessage.value = if (saved) null else "Görsel kaydedilemedi."
                    if (saved) _imageTurn.value = _imageTurn.value + 1
                }

                is AiResult.Failed -> _aiMessage.value = result.reason
            }
            _imaging.value = null
        }
    }

    private val _aiMessage = MutableStateFlow<String?>(null)
    val aiMessage: StateFlow<String?> = _aiMessage

    /** Kartı yazan sağlayıcının anahtarı var mı (OpenAI, Claude ya da Gemini). */
    val aiConfigured: Boolean get() = aiSettings.wordsConfigured

    // ---- Örnek cümleler: dokununca Türkçesi, kelimeye basılı tutunca anlamı ----

    /** Cümle çevirileri bir kez alınıp saklanıyor; kart her açıldığında istek gitmesin. */
    private val exampleStore = appContext.getSharedPreferences(EXAMPLE_PREFS, Context.MODE_PRIVATE)

    private val _exampleHelp = MutableStateFlow<Map<String, ExampleHelp>>(emptyMap())
    val exampleHelp: StateFlow<Map<String, ExampleHelp>> = _exampleHelp

    private fun helpOf(sentence: String): ExampleHelp = _exampleHelp.value[sentence]
        ?: ExampleHelp(translation = exampleStore.getString(sentence, null).orEmpty())

    private fun putHelp(sentence: String, change: (ExampleHelp) -> ExampleHelp) {
        _exampleHelp.value = _exampleHelp.value + (sentence to change(helpOf(sentence)))
    }

    @androidx.compose.runtime.Composable
    fun rememberExampleHelpers(): ExampleHelpers {
        val help by exampleHelp.collectAsState()
        return ExampleHelpers(help, ::tapExample, ::longPressExampleWord)
    }

    fun tapExample(sentence: String) {
        val current = helpOf(sentence)
        if (current.busy) return
        if (current.translation.isNotBlank()) {
            putHelp(sentence) { it.copy(shown = !it.shown) }
            return
        }
        aiSettings.missingWordKey()?.let {
            _aiMessage.value = it
            return
        }
        putHelp(sentence) { it.copy(busy = true, shown = true) }
        viewModelScope.launch {
            when (val result = openAi.glossWord(sentence)) {
                is AiResult.Ok -> {
                    exampleStore.edit().putString(sentence, result.value).apply()
                    putHelp(sentence) { it.copy(translation = result.value, busy = false, shown = true) }
                }
                is AiResult.Failed -> {
                    putHelp(sentence) { it.copy(busy = false, shown = false) }
                    _aiMessage.value = result.reason
                }
            }
        }
    }

    /** Aynı kelimeye yeniden basılı tutmak anlamı kapatıyor. */
    fun longPressExampleWord(sentence: String, word: String) {
        val current = helpOf(sentence)
        if (current.word == word) {
            putHelp(sentence) { it.copy(word = "", wordMeaning = "") }
            return
        }
        aiSettings.missingWordKey()?.let {
            _aiMessage.value = it
            return
        }
        putHelp(sentence) { it.copy(word = word, wordMeaning = "") }
        viewModelScope.launch {
            when (val result = openAi.glossWord(word, context = sentence)) {
                is AiResult.Ok -> putHelp(sentence) {
                    if (it.word == word) it.copy(wordMeaning = result.value) else it
                }
                is AiResult.Failed -> {
                    putHelp(sentence) { if (it.word == word) it.copy(word = "") else it }
                    _aiMessage.value = result.reason
                }
            }
        }
    }

    fun levelOf(language: LearnLanguage): Int = aiSettings.level(language)

    fun setLevel(language: LearnLanguage, value: Int) = aiSettings.setLevel(language, value)

    /**
     * Kartın sol üstündeki "3/10". Dil kartı yazan modelden; eski kartlarda
     * yalnız Arap harfinden anlaşılabiliyor.
     */
    fun levelLabel(word: VocabWord): String? {
        val code = word.language.ifBlank { if (word.word.any { it in '\u0600'..'\u06FF' }) "ar" else "" }
        val language = LearnLanguage.fromCode(code) ?: return null
        return "${aiSettings.level(language)}/10"
    }

    /** Görsel yalnız OpenAI'den geliyor. */
    val imageConfigured: Boolean get() = aiSettings.configured

    /**
     * Kitaptan gelip sözlükte karşılığı olmayan kelimenin anlamını, tanımını,
     * örneklerini ve öbeklerini yapay zekâyla doldurur. Bağlam cümlesi de
     * gönderiliyor: kelimenin hangi anlamda kullanıldığı oradan anlaşılıyor.
     */
    fun enrich(word: VocabWord) {
        whileEnriching(word) {
            val brief = briefFor(word)
            when (
                val result = openAi.describeWord(
                    word = word.word,
                    context = word.context,
                    passage = word.isPassage,
                    sourceName = word.sourceName,
                    brief = brief,
                )
            ) {
                is AiResult.Ok -> {
                    repository.saveMissing(result.value)
                    _aiMessage.value = null
                    // Deste yeniden hesaplansın: zenginleştirme veritabanında
                    // değil kendi deposunda durduğu için akış kendiliğinden
                    // tetiklenmiyor.
                    session.value = session.value.copy(refresh = session.value.refresh + 1)
                }
                is AiResult.Failed -> _aiMessage.value = result.reason
            }
        }
    }

    /**
     * Eserin künyesi. İlk kelimede bir kez üretilip saklanıyor; sonraki
     * sorgular hazır künyeyi kullanıyor.
     *
     * Ağ hatası ya da metnin bulunamaması akışı durdurmuyor: künyesiz de
     * çalışıyoruz, sadece bağlam biraz zayıf oluyor.
     */
    private suspend fun briefFor(word: VocabWord): String {
        val work = word.sourceName.trim()
        if (work.isBlank()) return ""
        briefs.get(work)?.let { return it }
        val sample = runCatching { books.sampleFor(work) }.getOrElse {
            if (it is CancellationException) throw it
            ""
        }
        if (sample.isBlank()) return ""
        return when (val result = openAi.describeWork(work, sample)) {
            is AiResult.Ok -> result.value.also { briefs.put(work, it) }
            is AiResult.Failed -> ""
        }
    }

    /**
     * Kart hakkında sorulan serbest sorunun durumu.
     *
     * Hazır açıklama her zaman yetmiyor; "peki neden böyle deniyor" diye
     * sorabilmek gerekiyor.
     */
    private val _question = MutableStateFlow<QuestionUiState?>(null)
    val question: StateFlow<QuestionUiState?> = _question

    /** Süren soru; pencere kapanınca bırakılıyor, yanıtı başka kelimenin penceresine düşmesin. */
    private var questionJob: Job? = null

    fun openQuestion(word: VocabWord) {
        questionJob?.cancel()
        _question.value = QuestionUiState(word = word)
    }

    fun closeQuestion() {
        questionJob?.cancel()
        _question.value = null
    }

    fun ask(text: String) {
        val current = _question.value ?: return
        if (current.busy || text.isBlank()) return
        _question.value = current.copy(busy = true, asked = text.trim(), answer = "", error = null)
        questionJob = viewModelScope.launch {
            val word = current.word
            val brief = briefFor(word)
            when (
                val result = openAi.askAbout(
                    word = word.word,
                    question = text,
                    context = word.context,
                    sourceName = word.sourceName,
                    brief = brief,
                    card = cardSummary(word),
                )
            ) {
                is AiResult.Ok -> _question.value = _question.value?.copy(
                    busy = false,
                    answer = result.value,
                )

                is AiResult.Failed -> _question.value = _question.value?.copy(
                    busy = false,
                    error = result.reason,
                )
            }
        }
    }

    /**
     * Kartta hâlihazırda yazan bilgi.
     *
     * Soruyla birlikte gidiyor: model daha önce ne dediğini görmeden
     * cevaplayınca kartın tam tersini söyleyebiliyor ve ortada iki karşıt
     * yanıt kalıyordu. Artık ya kartı doğruluyor ya da açıkça düzeltiyor.
     */
    private fun cardSummary(word: VocabWord): String = buildString {
        if (word.meaning.isNotBlank()) append("Anlam: ").append(word.meaning).append("\n")
        if (word.definition.isNotBlank()) {
            append("Kendi dilinde: ").append(word.definition).append("\n")
        }
        word.examples.forEach { append("Not: ").append(it).append("\n") }
        word.related.forEach { append("Kalıp: ").append(it).append("\n") }
    }.trim()

    /**
     * Soruyu ve yanıtı kelimenin kartına yazar.
     *
     * Sorup öğrendiğin şey kartta kalmalı; ikinci kez aynı soruyu sormak
     * gerekmesin. Bilgi yenilenirken de silinmiyor, çünkü o senin notun.
     */
    fun saveAnswer() {
        val current = _question.value ?: return
        if (current.answer.isBlank()) return
        val note = buildString {
            if (current.asked.isNotBlank()) append(current.asked.trim()).append("\n")
            append(current.answer.trim())
        }
        repository.saveAnswer(current.word, note)
        session.value = session.value.copy(refresh = session.value.refresh + 1)
        _question.value = null
    }

    /** Eseri yanlış okuduysa künyeyi attır; sonraki sorgu yenisini üretir. */
    fun forgetBrief(word: VocabWord) {
        val work = word.sourceName.trim()
        if (work.isNotBlank()) briefs.forget(work)
    }

    fun clearAiMessage() {
        _aiMessage.value = null
    }

    /**
     * Oturumluk durum. `refresh` yapay zekâ yazımından sonra desteyi yeniden
     * hesaplatıyor; `skipped` ise "geç" denen kelimeleri tutuyor — bunlar
     * kalıcı bir karar değil, yalnızca destenin sonuna atılıyor.
     */
    private data class VocabSession(
        val refresh: Int = 0,
        /** Her kararda artıyor; aynı değerle yeniden yayın yapılmasını da önlüyor. */
        val turn: Int = 0,
        val skipped: Set<String> = emptySet(),
        /**
         * Düzenlediğin kelime. Deste alfabetik sıralı olduğu için adı değişen
         * kelime bambaşka bir yere düşüyordu ve karta dönünce onu bulamıyordun;
         * bu kelime bir sonraki karara kadar destenin başında duruyor.
         */
        val pinned: String? = null,
        val filter: VocabFilter = VocabFilter(),
        /** Günlük yeni kelime hedefi; değişince deste yeniden kurulsun diye burada. */
        val dailyNew: Int = 10,
        /**
         * Bu kapsamda karar verilen kelimeler. Kip ya da süzgeç değişince
         * sıfırlanıyor: '3/20' sayacı başka bir destenin kararlarını saymasın.
         */
        val scopeDone: Set<String> = emptySet(),
    )

    private val prefs = VocabPrefs(appContext)

    private val session = MutableStateFlow(
        VocabSession(filter = VocabFilter(pen = prefs.pen), dailyNew = prefs.dailyNew),
    )

    private val mode = MutableStateFlow(VocabMode.ALL)

    private val _swipeThreshold = MutableStateFlow(prefs.swipeThreshold)
    val swipeThreshold: StateFlow<Int> = _swipeThreshold

    private val _fontScale = MutableStateFlow(prefs.fontScale)
    val fontScale: StateFlow<Int> = _fontScale

    val dailyNew: StateFlow<Int> = session
        .map { it.dailyNew }
        .stateIn(viewModelScope, SharingStarted.Eagerly, prefs.dailyNew)


    /**
     * Ana ekrandaki tekrar kartı burada verilen kararı kendiliğinden görmüyor, yarım saatlik
     * yenilemeyi bekliyordu. Ekrandan çıkarken bir kez tazeleniyor; her kararda değil.
     */
    private var widgetStale = false

    fun refreshWidget() {
        if (!widgetStale) return
        widgetStale = false
        widgetScope.launch { runCatching { VocabWidget.refreshAll(appContext) } }
    }

    val uiState: StateFlow<VocabUiState> = combine(
        repository.observeProgress(),
        mode,
        // Kitapta yeni işaretlenen mavi kelime, uygulamayı yeniden başlatmadan
        // burada belirmeli; bu yüzden akış olarak dinliyoruz.
        repository.observeBookWords(),
        session,
    ) { progress, currentMode, bookWords, sessionState ->
        val words = repository.applyEnrichment(bookWords)

        // Kaynak asıl kapsam: bir kitap seçildiğinde bütün sayaçlar ve
        // bölmeler o kitabın içinde çalışıyor. Kaynak seçilmemişse her şey.
        val scoped = words.filter { word ->
            val filter = sessionState.filter
            when {
                // Kaynağı silinmişlerde başlık boş kalıyor; kelimenin
                // kendisiyle seçtiklerim karışmasın diye tür de bakılıyor.
                filter.orphan -> word.isOrphan()
                filter.sourceName.isNotBlank() -> word.sourceName == filter.sourceName &&
                    (filter.source == null || word.source == filter.source)
                filter.source != null -> word.source == filter.source
                else -> true
            }
        }

        // Kalem süzgeci kaynağın içinde çalışıyor: "şu kitabın kırmızıları".
        fun byPen(list: List<VocabWord>) = when (sessionState.filter.pen) {
            VocabPen.BOTH -> list
            VocabPen.RED -> list.filter { it.isPassage }
            VocabPen.BLUE -> list.filter { !it.isPassage }
        }
        val filtered = byPen(scoped)
        // Kaynak çipleri de kaleme uyuyor: kalem kırmızıyken "Filmden (212)"
        // yazıp basınca boş ekran vermek yanıltıcıydı — filmden gelen her
        // kelime mavi.
        val penWords = byPen(words)

        val byCard = schedulesByCard(progress)
        // Anahtar kelime başına bir kez: aşağıda her kelimeye birkaç kez bakılıyor.
        val schedules = words.associate { it.word to byCard[highlightKey(it.word)] }

        // Sayaçlar seçili kaynağın içinden: kitap seçiliyken "öğrendiklerim"
        // bütün kelimelerin toplamını gösterirse seçim işe yaramıyor gibi
        // duruyor.
        fun statusOf(word: VocabWord) = schedules[word.word]?.status

        // "Yeni" = hiç çalışılmamış. Sağa atıp geçtiğin kelime de burada
        // kalıyor: geçmek bir çalışma değil, sadece "şimdi değil".
        fun untouched(word: VocabWord): Boolean {
            val plan = schedules[word.word] ?: return true
            return plan.lastReviewedAt == null &&
                plan.status != VocabStatus.KNOWN &&
                plan.status != VocabStatus.IGNORED
        }

        val known = filtered.count { statusOf(it) == VocabStatus.KNOWN }
        val learning = filtered.count { statusOf(it) == VocabStatus.LEARNING }
        val ignored = filtered.count { statusOf(it) == VocabStatus.IGNORED }
        val untouchedCount = filtered.count { untouched(it) }
        val nowMillis = repository.nowMillis()
        val dayStart = startOfDay(nowMillis, repository.zoneOffsetMillis(nowMillis))

        // Programdaki kelimeler: vadesi gelmiş olanlar en çok bekleyenden
        // başlayarak, sonra kademesi düşük olanlar. Karıştırma yok —
        // "rastgele olmasın" istenen tam olarak buydu.
        fun scheduled(word: VocabWord) = schedules[word.word]
        val due = filtered
            .filter { scheduled(it)?.isDueOn(dayStart) == true }
            .sortedWith(
                compareBy(
                    { scheduled(it)?.dueAt ?: Long.MAX_VALUE },
                    { scheduled(it)?.box ?: 0 },
                    { it.word.lowercase() },
                ),
            )

        // Henüz çalışılmamış kelimeler. Sıra sabit, rastgele değil.
        val fresh = filtered
            .filter { untouched(it) }
            .sortedBy { it.word.lowercase() }

        // Günlük yeni kelime: önce tekrarlar, sonra hedef kadar yeni kelime
        // (Blarma'daki gibi). Bugün öğrenmeye başladıkların hedeften düşüyor;
        // hedef dolunca deste yalnız tekrarlardan oluşuyor.
        val startedToday = byCard.values.count { plan ->
            plan.lastReviewedAt != null &&
                plan.status != VocabStatus.KNOWN &&
                plan.status != VocabStatus.IGNORED &&
                (plan.introducedAt ?: 0L) >= dayStart
        }
        val newToday = fresh.take((sessionState.dailyNew - startedToday).coerceAtLeast(0))

        val deck = when (currentMode) {
            VocabMode.TODAY -> due + newToday
            // Tümü: öğrendiğin ve önemsize attığın dışındaki her kelime.
            // Vadesi gelenler başa geliyor ki tekrar aksamasın.
            VocabMode.ALL -> {
                val dueWords = due.mapTo(HashSet()) { it.word }
                val rest = filtered
                    .filter { it.word !in dueWords }
                    .filter {
                        val status = scheduled(it)?.status
                        status != VocabStatus.KNOWN && status != VocabStatus.IGNORED
                    }
                    .sortedBy { it.word.lowercase() }
                due + rest
            }
            VocabMode.NEW -> fresh

            VocabMode.IGNORED -> filtered.filter {
                scheduled(it)?.status == VocabStatus.IGNORED
            }.sortedBy { it.word.lowercase() }
            VocabMode.KNOWN -> filtered.filter {
                scheduled(it)?.status == VocabStatus.KNOWN
            }.sortedBy { it.word.lowercase() }
        }

        // Bu oturumda "geç" denenler en sona; program sırası bozulmuyor.
        // Düzenlediğin kelime ise en başta: elini attığın kart karşında kalsın.
        val ordered = deck
            .sortedBy { if (it.word in sessionState.skipped) 1 else 0 }
            .sortedBy { if (it.word == sessionState.pinned) 0 else 1 }

        val nextDue = byCard.values
            .mapNotNull { it.dueAt }
            .filter { it >= dayStart + DAY_MILLIS }
            .minOrNull()
            ?.let { ((it - dayStart) / DAY_MILLIS).toInt() }

        VocabUiState(
            deck = ordered,
            mode = currentMode,
            knownCount = known,
            learningCount = learning,
            unsureCount = ignored,
            newCount = untouchedCount,
            totalCount = filtered.size,
            redCount = scoped.count { it.isPassage },
            blueCount = scoped.count { !it.isPassage },
            // Liste de bölmeye uyuyor: "Öğrendiklerim"e basılıyken listede de
            // yalnız onlar olmalı. "Tümü" ise gerçekten tümü — kart destesi
            // öğrendiklerini ve önemsizleri atlıyor, liste atlamıyor.
            list = (if (currentMode == VocabMode.ALL) filtered else deck)
                .sortedBy { it.word.lowercase() }
                .map { VocabListItem(word = it, status = statusOf(it)) },
            bookCount = penWords.count { it.source == VocabSource.BOOK },
            subtitleCount = penWords.count { it.source == VocabSource.SUBTITLE },
            selectionCount = penWords.count { it.source == VocabSource.SELECTION },
            listCount = penWords.count { it.source == VocabSource.LIST },
            articleCount = penWords.count { it.source == VocabSource.ARTICLE },
            manualCount = penWords.count { it.source == VocabSource.MANUAL },
            orphanCount = penWords.count { it.isOrphan() },
            sources = penWords
                .filter { it.sourceName.isNotBlank() }
                .map { it.source to it.sourceName }
                .distinct()
                .sortedBy { it.second.lowercase() },
            sourceCounts = penWords
                .filter { it.sourceName.isNotBlank() }
                .groupingBy { it.source to it.sourceName }
                .eachCount(),
            progressDone = sessionState.scopeDone.size,
            progressTotal = sessionState.scopeDone.size +
                ordered.count { it.word !in sessionState.scopeDone },
            filter = sessionState.filter,
            dueReviews = due.size,
            dueNew = newToday.size,
            nextDueInDays = nextDue,
            loaded = true,
            turn = sessionState.turn,
        )
    }
        // Her karar bütün listeyi yeniden süzüp sıralıyor; ana iş parçacığında uzun liste takılıyordu.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VocabUiState())

    /** Yukarı: öğrendim, bir daha gösterme. */
    fun markKnown(word: VocabWord, revealed: Boolean) =
        decide(word, VocabDecision.LEARNED, revealed)

    /** Sol: çalıştım, tekrar çalışacağım — sıradaki gelsin. */
    fun markLearning(word: VocabWord, revealed: Boolean) =
        decide(word, VocabDecision.STUDIED, revealed)

    /** Aşağı: önemsiz kelimeler arasına at; silme. */
    fun markIgnored(word: VocabWord, revealed: Boolean) =
        decide(word, VocabDecision.IGNORE, revealed)

    /** Sağ: şimdilik geç. Kelime yarına atılıyor, kademesi tükenmiyor. */
    fun skip(word: VocabWord, revealed: Boolean) =
        decide(word, VocabDecision.POSTPONE, revealed)

    /** Mavi (kelime) ile kırmızı (cümle) arasında geçiş. */
    fun setPassage(word: VocabWord, passage: Boolean) {
        viewModelScope.launch {
            repository.setPassage(word, passage)
            session.value = session.value.copy(
                refresh = session.value.refresh + 1,
                turn = session.value.turn + 1,
            )
        }
    }

    /**
     * Elle kelime ekler.
     *
     * Eklenen kelime destede en başa geliyor: yazdığın şeyi hemen karşında
     * görmek, listede aramaktan iyi.
     */
    fun addWord(text: String, passage: Boolean) {
        val target = text.trim()
        if (target.isBlank()) return
        viewModelScope.launch {
            val color = if (passage) HighlightColor.RED else HighlightColor.BLUE
            val added = repository.addWord(target, color)
            widgetStale = true
            _messages.tryEmit(if (added) "“${shortCard(target)}” eklendi" else "“${shortCard(target)}” zaten listende")
            session.value = session.value.copy(
                pinned = target,
                refresh = session.value.refresh + 1,
            )
        }
    }

    /** Listeden tamamen kaldır. */
    fun delete(word: VocabWord) {
        widgetStale = true
        advance(word)
        viewModelScope.launch { repository.deleteWord(word) }
    }

    /**
     * Listede görünen ne varsa hepsini siler.
     *
     * Süzgeç ve arama ne gösteriyorsa o siliniyor — "şu filmden gelenler", "kaynağı
     * silinmişler", "yalnız kırmızılar". Yüz kelimeyi tek tek silmenin
     * karşılığı bu. Kelimeler ekrandan geliyor: arama yalnız orada, burada
     * bütün süzgeç silinince görünmeyen kelimeler de gidiyordu.
     */
    fun deleteListed(targets: List<VocabWord>) {
        if (targets.isEmpty()) return
        widgetStale = true
        viewModelScope.launch { repository.deleteWords(targets) }
    }

    /**
     * Elle düzenlenen kelime bilgisini kaydeder.
     *
     * Kelimenin ya da cümlenin kendisi değiştiyse bu artık başka bir kelime:
     * kitaptaki işaret düzeltiliyor, eski yazıma ait anlam, örnek ve
     * eşdizimler siliniyor. Kart boş kalıyor — yanlış kelimenin bilgisini
     * taşımaktansa boş durması iyi. Yenisini kartın altındaki düğmeyle
     * getiriyorsun; kendiliğinden istek atmıyoruz.
     *
     * Yalnız büyük/küçük harf değiştiyse kelime aynı kelime: bilgisi kalıyor.
     */
    fun saveEdit(original: VocabWord, edited: VocabWord) {
        widgetStale = true
        val same = sameCardKey(edited.word, original.word)
        if (same) {
            repository.saveEdit(mergeEdit(repository.stored(original), original, edited))
        }
        viewModelScope.launch {
            if (same) repository.recaseWord(original, edited.word) else repository.renameWord(original, edited.word)
            session.value = session.value.copy(
                refresh = session.value.refresh + 1,
                pinned = edited.word.trim(),
            )
        }
    }

    /**
     * Kelime bilgisini sıfırdan yeniden getirir.
     *
     * Eski kayıtlarda kelime ailesi, eş/zıt anlamlılar ve karıştırma
     * bölümleri yok — o alanlar sonradan eklendi. Birleştirmek yerine
     * baştan yazıyoruz ki eski, eksik veri kalmasın.
     */
    fun refresh(word: VocabWord) {
        whileEnriching(word) {
            val brief = briefFor(word)
            when (
                val result = openAi.describeWord(
                    word = word.word,
                    context = word.context,
                    passage = word.isPassage,
                    sourceName = word.sourceName,
                    brief = brief,
                )
            ) {
                is AiResult.Ok -> {
                    repository.saveEnrichment(result.value)
                    _aiMessage.value = null
                    session.value = session.value.copy(refresh = session.value.refresh + 1)
                }

                is AiResult.Failed -> _aiMessage.value = result.reason
            }
        }
    }

    /**
     * Var olan bilgiye dokunmadan yapay zekâdan yeni örnek ve öbek ister.
     * "Tam anlayamadım" dediğin kelimede aynı anlamı başka cümlelerde
     * görmek işe yarıyor.
     */
    fun addMoreExamples(word: VocabWord) {
        whileEnriching(word) {
            val brief = briefFor(word)
            when (
                val result = openAi.describeWord(
                    word = word.word,
                    context = word.context,
                    passage = word.isPassage,
                    sourceName = word.sourceName,
                    brief = brief,
                )
            ) {
                is AiResult.Ok -> {
                    val fresh = result.value
                    // Kart istek sürerken düzenlenmiş olabilir; ekleme şu anki hâline yapılıyor.
                    val current = repository.stored(word)
                    repository.saveEdit(
                        current.copy(
                            meaning = current.meaning.ifBlank { fresh.meaning },
                            definition = current.definition.ifBlank { fresh.definition },
                            examples = (current.examples + fresh.examples).distinct(),
                            related = (current.related + fresh.related).distinct(),
                            root = current.root.ifBlank { fresh.root },
                            family = (current.family + fresh.family).distinct(),
                            confusions = (current.confusions + fresh.confusions).distinct(),
                            collocations = mergeCollocations(current.collocations, fresh.collocations),
                        ),
                    )
                    _aiMessage.value = null
                    session.value = session.value.copy(refresh = session.value.refresh + 1)
                }

                is AiResult.Failed -> _aiMessage.value = result.reason
            }
        }
    }

    fun setFilter(filter: VocabFilter) {
        // Kaynak değişse de kalem seçimi korunuyor: iki süzgeç birbirinden
        // bağımsız, kitap değiştirince "yalnız kırmızılar" bozulmamalı.
        val kept = filter.copy(pen = session.value.filter.pen)
        session.value = session.value.copy(
            filter = kept,
            turn = session.value.turn + 1,
            scopeDone = emptySet(),
        )
    }

    /** Süzgeçteki 'Tür' seçimi. Kalıcı: sekme değişince bozulmasın. */
    fun setPen(pen: VocabPen) {
        val current = session.value.filter
        if (current.pen == pen) return
        prefs.pen = pen
        session.value = session.value.copy(
            filter = current.copy(pen = pen),
            turn = session.value.turn + 1,
            scopeDone = emptySet(),
        )
    }

    /** Süzgecin 'Sıfırla'sı: bütün kaynaklar, iki tür birden. */
    fun resetFilter() {
        prefs.pen = VocabPen.BOTH
        session.value = session.value.copy(
            filter = VocabFilter(),
            turn = session.value.turn + 1,
            scopeDone = emptySet(),
        )
    }

    /**
     * Karar verilen kelimeyi destenin sonuna atar ve karar sayacını artırır.
     *
     * İkisi de şart. Durum yazması desteyi her zaman değiştirmiyor; kart
     * anahtarı değişmeyince kart ekran dışında donup kalıyordu.
     */
    private fun advance(word: VocabWord) {
        session.value = session.value.copy(
            turn = session.value.turn + 1,
            skipped = session.value.skipped + word.word,
            // Karar verildi: düzenlenen kelimeyi başta tutmanın anlamı kalmadı.
            pinned = null,
        )
    }

    /**
     * Son kararın geri alınabilmesi için gereken her şey: kelime, karardan
     * önceki tekrar satırı ve kelimenin oturumda zaten atlanmış olup olmadığı.
     */
    private data class LastDecision(
        val word: VocabWord,
        val previous: VocabProgressEntity?,
        val wasSkipped: Boolean,
    )

    private var lastDecision: LastDecision? = null

    private val _notices = MutableSharedFlow<DecisionNotice>(extraBufferCapacity = 1)

    /** Karar bildirimleri; ekran 'Geri al' düğmeli snackbar gösteriyor. */
    val notices: SharedFlow<DecisionNotice> = _notices

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Geri alınacak bir şeyi olmayan kısa bildirimler. */
    val messages: SharedFlow<String> = _messages

    private fun decide(word: VocabWord, decision: VocabDecision, revealed: Boolean) {
        widgetStale = true
        val wasSkipped = word.word in session.value.skipped
        advance(word)
        session.value = session.value.copy(scopeDone = session.value.scopeDone + word.word)
        viewModelScope.launch {
            // Önceki satır karardan önce okunuyor: geri alınca kelime tam
            // olarak eski kademesine dönsün, bir basamak kaybetmesin.
            val previous = repository.progressOf(word.word)
            val next = repository.applyDecision(word.word, decision, revealed)
            lastDecision = LastDecision(word, previous, wasSkipped)
            // Kelimenin ne zaman döneceği görünsün; merdivenin sonundaysa
            // öğrenildiği.
            val due = next.dueAt
            val now = repository.nowMillis()
            val today = startOfDay(now, repository.zoneOffsetMillis(now))
            val days = due?.let { ((it - today) / DAY_MILLIS).coerceAtLeast(1L) }
            val tail = when {
                decision == VocabDecision.STUDIED && next.status == VocabStatus.KNOWN ->
                    "120 gün tamam, öğrenildi"
                decision == VocabDecision.LEARNED -> "öğrenildi"
                decision == VocabDecision.IGNORE -> "önemsiz sayıldı"
                days == 1L -> "yarın"
                days != null -> "$days gün sonra"
                else -> "sonraya kaldı"
            }
            _notices.tryEmit(DecisionNotice("${shortCard(word.word)} · $tail"))
        }
    }

    /**
     * Son kararı geri alır: tekrar satırı eski hâline döner, kart destenin
     * başına gelir. Yanlış yöne kaydırmak sık oluyor ve kelime bir anda
     * 'öğrendiklerim'e kaçınca geri bulmak zordu.
     */
    fun undoLastDecision() {
        val last = lastDecision ?: return
        lastDecision = null
        widgetStale = true
        val word = last.word.word
        session.value = session.value.copy(
            turn = session.value.turn + 1,
            refresh = session.value.refresh + 1,
            skipped = if (last.wasSkipped) session.value.skipped else session.value.skipped - word,
            scopeDone = session.value.scopeDone - word,
            pinned = word,
        )
        viewModelScope.launch { repository.restoreProgress(word, last.previous) }
    }

    fun setMode(newMode: VocabMode) {
        if (mode.value == newMode) return
        mode.value = newMode
        session.value = session.value.copy(scopeDone = emptySet())
    }

    fun setDailyNew(value: Int) {
        prefs.dailyNew = value
        session.value = session.value.copy(dailyNew = prefs.dailyNew)
    }

    fun setSwipeThreshold(value: Int) {
        prefs.swipeThreshold = value
        _swipeThreshold.value = prefs.swipeThreshold
    }

    fun setFontScale(value: Int) {
        prefs.fontScale = value
        _fontScale.value = prefs.fontScale
    }
}

/** Ekran kapanırken de bitmesi gereken widget tazelemesi için; görünüm modeliyle iptal olmuyor. */
private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * Kaynağı silinmiş kelime. Dışarıdan gönderilen ve elle yazılan kelimenin zaten eseri yok;
 * elle eklenenler buraya düşünce grubu temizleyen onları da siliyordu.
 */
internal fun VocabWord.isOrphan(): Boolean =
    sourceName.isBlank() && source != VocabSource.SELECTION && source != VocabSource.MANUAL

/** Bildirimde kartın yazısı: uzun ifade iki satırı doldurup "Geri al"ı sıkıştırmasın. */
internal fun shortCard(text: String, max: Int = 30): String {
    val line = text.trim().replace(Regex("\\s+"), " ")
    if (line.length <= max) return line
    val cut = line.take(max)
    // Kelimenin ortasından kesmemek için son boşluğa dönülüyor; çok geride kalıyorsa olduğu yerden.
    val space = cut.lastIndexOf(' ')
    return (if (space >= max / 2) cut.take(space) else cut).trimEnd(' ', ',', ';', ':', '.') + "…"
}

/**
 * Aynı kalıptaki collocation'ları tek grupta topluyor: "örnek çoğalt" ikinci
 * kez çağrıldığında "fiil +" iki ayrı blok olarak görünmemeli.
 */
private fun mergeCollocations(
    current: List<Collocation>,
    fresh: List<Collocation>,
): List<Collocation> {
    val byPattern = LinkedHashMap<String, MutableList<String>>()
    (current + fresh).forEach { group ->
        val words = byPattern.getOrPut(group.pattern) { mutableListOf() }
        group.words.forEach { word -> if (word !in words) words += word }
    }
    return byPattern.map { (pattern, words) -> Collocation(pattern, words) }
}

private const val DAY_MILLIS = 86_400_000L

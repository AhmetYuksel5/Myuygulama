package com.ahmety.uygulama.textaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.AiResult
import com.ahmety.uygulama.core.ai.AiSettings
import com.ahmety.uygulama.core.ai.OpenAiClient
import com.ahmety.uygulama.core.ai.WordInfo
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.designsystem.sameCardKey
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.VocabWord
import com.ahmety.uygulama.core.model.penFor
import com.ahmety.uygulama.feature.reader.ReaderRepository
import com.ahmety.uygulama.feature.reader.SaveArticleResult
import com.ahmety.uygulama.feature.vocab.VocabRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class TextActionUiState(
    val text: String = "",
    /**
     * Paylaşılan şey bir sayfa bağlantısıysa adres burada durur ve kutu
     * kelime kutusu olmaktan çıkıp okuma listesi kutusuna dönüşür. Boşsa her şey
     * eskisi gibi: seçilen metin kelime olarak işleniyor.
     */
    val url: String? = null,
    /** Sayfanın paylaşımdan gelen adı; yoksa adresin alan adı. */
    val pageTitle: String = "",
    val savingPage: Boolean = false,
    val aiConfigured: Boolean = false,
    val loading: Boolean = false,
    val info: WordInfo? = null,
    /** İnsan diliyle hata: 'Ne oldu. Ne yapmalı.' */
    val error: String? = null,
    /**
     * Hatanın ham hâli (istisna metni, sunucu cevabı). Kutuda yalnız
     * 'Ayrıntı' açılınca görünür; düz metinde kullanıcıyı korkutuyordu.
     */
    val errorDetail: String? = null,
    /**
     * Anahtar girilmemiş. Eskiden "Araçlar → Yapay zekâ" diye yol tarif eden
     * bir hata metniydi; artık tipli durum, kutu doğrudan ayarı açan bir
     * düğme gösteriyor.
     */
    val keyMissing: Boolean = false,
    /**
     * Eklenirken kullanılacak kalem. Seçime bakarak kendiliğinden
     * belirleniyor ama kullanıcı çevirebiliyor.
     */
    val pen: HighlightColor = HighlightColor.BLUE,
    /** Kaydedildikten sonra kutuda görünen kısa bilgi. */
    val saved: String? = null,
    /** Kelimelere eklendi (ya da zaten vardı): düğme 'Eklendi'ye döner. */
    val addedToVocab: Boolean = false,
    /** Okuma listesine kaydedilen makalenin kimliği; 'Aç' onu açar. */
    val savedArticleId: Long? = null,
    /** Soru kutusu açık mı. */
    val asking: Boolean = false,
    val question: String = "",
    val answer: String = "",
    /** [answer] hangi soruya geldi: kutuda bu arada başka bir soru yazılmış olabilir. */
    val askedQuestion: String = "",
    val answering: Boolean = false,
)

/**
 * Başka bir uygulamada seçilen metnin işlendiği ekranın durumu.
 *
 * Yazmalar [NonCancellable] içinde: kullanıcı "ekle"ye basıp kutunun dışına
 * dokunduğunda etkinlik kapanıyor ve viewModelScope iptal ediliyordu; kayıt
 * yarıda kalırdı.
 */
@HiltViewModel
class TextActionViewModel @Inject constructor(
    private val client: OpenAiClient,
    private val settings: AiSettings,
    private val entryRepository: EntryRepository,
    private val vocabRepository: VocabRepository,
    private val readerRepository: ReaderRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TextActionUiState())
    val state: StateFlow<TextActionUiState> = _state.asStateFlow()

    /**
     * En son işlenen paylaşım. Etkinlik `singleTask` olduğu için kutu
     * açıkken ikinci bir metin gelebiliyor; o zaman etkinlik yeniden
     * kurulmadığından yalnız bir "başladı" bayrağı yeni metni yutuyordu.
     */
    private var started: String? = null

    /**
     * Süren sorgular. Metin ya da tür değişince iptal ediliyor: geç gelen
     * cevap yeni kelimenin altında görünüyor ve onun kartına yazılıyordu.
     */
    private var askJob: Job? = null
    private var questionJob: Job? = null

    /** Karta en son yazılan kelime ve not; tür değişip yeniden eklenince aynı not iki kez yazılmasın. */
    private var savedNote: Pair<String, String>? = null

    fun start(raw: String, subject: String? = null, fromShare: Boolean = false) {
        if (started == raw) return
        started = raw
        askJob?.cancel()
        questionJob?.cancel()
        val text = normalize(raw)
        val url = if (fromShare) pageUrl(raw) else null
        _state.value = TextActionUiState(
            text = text,
            url = url,
            pageTitle = url?.let { pageTitle(raw, it, subject) }.orEmpty(),
            aiConfigured = settings.wordsConfigured,
            keyMissing = !settings.wordsConfigured,
            // Tek kelime mavi, ifade kırmızı. Başlangıç değeri; kutunun
            // üstündeki daireden çevrilebiliyor.
            pen = penFor(text),
        )
        // Anahtar varsa kullanıcıyı bir tuşa daha bastırmıyoruz: metni seçip
        // uygulamayı açmak zaten "bunu sorgula" demek. Sayfa paylaşımında
        // sorulacak bir kelime yok; adresi yapay zekâya sormak boşuna.
        if (url == null && settings.wordsConfigured && text.isNotBlank()) ask()
    }

    /**
     * Paylaşılan metin bir sayfa bağlantısı mı?
     *
     * Tarayıcıdan sayfa paylaşınca gelen şey ya yalnızca adres oluyor ya da
     * "Başlık<yeni satır>adres". Adresin dışında kalan kısım bir başlığı
     * aşacak kadar uzunsa bu bir sayfa değil, içinde link geçen bir metindir
     * ve kelime kutusunda kalması gerekir.
     */
    private fun pageUrl(raw: String): String? {
        val url = readerRepository.findUrl(raw) ?: return null
        val rest = raw.replace(url, " ").replace(Regex("\\s+"), " ").trim()
        return url.takeIf { rest.length <= MAX_TITLE_LENGTH }
    }

    /** Kutunun tepesinde görünecek ad: paylaşımın başlığı, yoksa alan adı. */
    private fun pageTitle(raw: String, url: String, subject: String?): String {
        val rest = raw.replace(url, " ").replace(Regex("\\s+"), " ").trim()
        // Adresten sonra kalan tek bir nokta başlık olmasın.
        val named = rest.takeIf { it.any(Char::isLetterOrDigit) } ?: subject?.trim().orEmpty()
        if (named.isNotBlank()) return named
        return url.substringAfter("://").substringBefore('/')
    }

    /**
     * Ayarlardan dönünce anahtar girilmiş olabilir: kutu kapanıp yeniden
     * açılmadan anlam getirilsin. Etkinlik öne her geldiğinde çağrılıyor.
     */
    fun refreshKey() {
        val current = _state.value
        val configured = settings.wordsConfigured
        if (configured == current.aiConfigured) return
        _state.value = current.copy(aiConfigured = configured, keyMissing = !configured)
        if (configured && current.url == null && current.info == null && current.text.isNotBlank()) ask()
    }

    /**
     * Sayfayı okuma listesine indirir.
     *
     * [NonCancellable]: indirme birkaç saniye sürüyor, kullanıcı bu sırada
     * kutunun dışına dokunursa etkinlik kapanır ve kayıt yarıda kalırdı.
     */
    fun saveToPocket() {
        val url = _state.value.url ?: return
        if (_state.value.savingPage) return
        _state.value = _state.value.copy(
            savingPage = true,
            error = null,
            errorDetail = null,
            saved = null,
        )
        viewModelScope.launch {
            withContext(NonCancellable) {
                val result = readerRepository.saveFromUrl(url)
                // Bu arada kutuya başka bir metin geldi: kayıt bitti, sonucu onu ilgilendirmiyor.
                if (_state.value.url != url) return@withContext
                when (result) {
                    is SaveArticleResult.Saved -> _state.value = _state.value.copy(
                        savingPage = false,
                        saved = "Pocket'a eklendi.",
                        savedArticleId = result.entryId,
                    )

                    // Okunabilir metin çıkmadıysa deponun gerekçesi teknik
                    // ("komut dosyasıyla yükleniyor…"); kutuda tek bir
                    // insan cümlesi, aslı 'Ayrıntı'da. Öbür gerekçeler
                    // zaten kısa ve Türkçe.
                    is SaveArticleResult.Failed -> {
                        val technical = result.reason.startsWith("Sayfadan okunabilir")
                        _state.value = _state.value.copy(
                            savingPage = false,
                            error = if (technical) PAGE_ERROR else result.reason,
                            errorDetail = result.reason.takeIf { technical },
                        )
                    }
                }
            }
        }
    }

    /**
     * "Bu bir sayfa değil" dediğimiz yol: kutu kelime kutusuna dönüyor.
     * Ayırma kuralı basit olduğu için yanılabiliyor; elle geri dönebilmek
     * gerekiyor.
     */
    fun useAsWord() {
        val current = _state.value
        if (current.url == null) return
        _state.value = current.copy(url = null, savingPage = false, error = null, errorDetail = null, saved = null)
        if (settings.wordsConfigured && current.text.isNotBlank()) ask()
    }

    fun ask() {
        val text = _state.value.text
        if (text.isBlank() || _state.value.loading) return
        if (!settings.wordsConfigured) {
            _state.value = _state.value.copy(aiConfigured = false, keyMissing = true)
            return
        }
        _state.value = _state.value.copy(loading = true, error = null, errorDetail = null)
        askJob = viewModelScope.launch {
            // Kalem hangisiyse sorgu da o kalıpta: kırmızı "anlamadığım
            // ifade" demek ve çeviri, sade İngilizce, içindeki kalıplar
            // isteniyor; mavi ise sözlük maddesi.
            val passage = _state.value.pen == HighlightColor.RED
            val result = client.describeWord(text, context = text, passage = passage)
            ensureActive()
            when (result) {
                is AiResult.Ok -> _state.value = _state.value.copy(
                    loading = false,
                    info = result.value,
                    error = null,
                    // Kart eklendikten sonra gelen anlam da karta yazılabilsin:
                    // düğme yeniden 'Kelimelere ekle' olur, basınca kart
                    // zenginleştirilir (eskiden 'Ekle' hep basılabiliyordu).
                    addedToVocab = false,
                )

                is AiResult.Failed -> _state.value = aiFailure(
                    _state.value.copy(loading = false),
                    result.reason,
                )
            }
        }
    }

    /** Bilinmeyen kelimeler destesine ekler (kitaptaki mavi işaretlemeyle aynı yer). */
    fun addToVocab() {
        // Kayıt sürerken kutuya yeni bir metin gelebilir; yazılan, basıldığı andaki kart.
        val current = _state.value
        val text = current.text
        if (text.isBlank()) return
        viewModelScope.launch {
            withContext(NonCancellable) {
                val existing = entryRepository.observeByType(EntryType.HIGHLIGHT).first()
                // Türkçe ı/i ayrı ("dış" varken "diş" de eklenir); kart listesiyle aynı anahtar.
                // Yalnız sarı ya da yeşille çizilmiş metin kelime listesinde değil, eklenebilir.
                val already = existing.any { HighlightRef.color(it.source) in HighlightRef.STUDIED_COLORS && sameCardKey(it.title, text) }
                if (!already) {
                    entryRepository.createEntry(
                        type = EntryType.HIGHLIGHT,
                        title = text,
                        // Seçilen metin bağlam olarak da duruyor: kartta
                        // kelimenin geçtiği yeri göstermek için elimizdeki
                        // tek şey bu. Tek kelime seçildiyse bağlam da o
                        // kelime oluyor ve kart onu ayrıca yazmıyor.
                        body = text,
                        source = HighlightRef.encode(
                            kind = HighlightRef.KIND_SELECTION,
                            sourceId = 0L,
                            color = current.pen,
                        ),
                    )
                }
                // Yapay zekâ zaten getirdiyse kartta hazır dursun; sorulan
                // soru varsa cevabı da kartın altına yazılıyor.
                val note = answerNote(current.askedQuestion, current.answer)
                val info = current.info
                if (info != null) {
                    vocabRepository.saveEnrichment(
                        info.copy(
                            word = text,
                            answers = info.answers + listOfNotNull(note),
                        ),
                    )
                } else if (note != null && savedNote != text to note) {
                    // Anlam gelmese de sorunun cevabı karta yazılıyor.
                    vocabRepository.saveAnswer(VocabWord(word = text, meaning = ""), note)
                }
                if (note != null) savedNote = text to note
                if (_state.value.text == text) _state.value = _state.value.copy(
                    saved = if (already) "Bu zaten kelimelerde vardı." else "Kelimelere eklendi.",
                    addedToVocab = true,
                )
            }
        }
    }


    /**
     * Kalemi çevirir: kırmızı ↔ mavi.
     *
     * Elde bir açıklama varsa atılıp yenisi isteniyor. Çevirmenin sebebi
     * zaten "bu yanlış kalıpta geldi" olduğu için eski metni bırakmak
     * kartın kendisiyle çelişmesi demek olurdu.
     */
    fun togglePen() {
        val current = _state.value
        val next = if (current.pen == HighlightColor.RED) {
            HighlightColor.BLUE
        } else {
            HighlightColor.RED
        }
        // Süren sorgu eski türün; bitmesi beklenirse cevabı yeni türün altına düşüyordu.
        askJob?.cancel()
        _state.value = current.copy(
            pen = next,
            loading = false,
            info = null,
            error = null,
            errorDetail = null,
            addedToVocab = false,
        )
        if (settings.wordsConfigured && current.text.isNotBlank()) ask()
    }

    /** Kutunun altındaki soru alanını açar/kapatır. */
    fun toggleQuestion() {
        _state.value = _state.value.copy(asking = !_state.value.asking)
    }

    fun setQuestion(value: String) {
        _state.value = _state.value.copy(question = value)
    }

    /**
     * Metin hakkında ek soru.
     *
     * Gelen açıklama her zaman yetmiyor; "burada neden bu anlama geliyor"
     * diye sorabilmek gerekiyor. Kartın o anki hâli de gönderiliyor ki
     * cevap kendisiyle çelişmesin.
     */
    fun sendQuestion() {
        val current = _state.value
        val text = current.text
        val question = current.question.trim()
        if (text.isBlank() || question.isBlank() || current.answering) return
        if (!settings.wordsConfigured) {
            _state.value = current.copy(aiConfigured = false, keyMissing = true)
            return
        }
        _state.value = current.copy(answering = true, error = null, errorDetail = null)
        questionJob = viewModelScope.launch {
            val result = client.askAbout(text, question, context = text, card = cardSummary())
            ensureActive()
            when (result) {
                is AiResult.Ok -> _state.value = _state.value.copy(
                    answering = false,
                    answer = result.value,
                    askedQuestion = question,
                    // Yeni cevap karta yalnız eklemeyle yazılıyor; ekledikten
                    // sonra sorulan soru için düğme yeniden açılır.
                    addedToVocab = false,
                )

                is AiResult.Failed -> _state.value = aiFailure(
                    _state.value.copy(answering = false),
                    result.reason,
                )
            }
        }
    }

    /**
     * Yapay zekâ hatasını kutuya yazılacak hâle getirir.
     *
     * İstemcinin gerekçesi kimi zaman istisna metni taşıyor ("Bağlantı
     * kurulamadı: Unable to resolve host…"); o kısım yalnız 'Ayrıntı'da
     * kalıyor. Anahtar eksikse hata değil tipli durum: kutu 'Ayarları aç'
     * düğmesini gösteriyor.
     */
    private fun aiFailure(base: TextActionUiState, reason: String): TextActionUiState = when {
        reason.contains("anahtarı girilmemiş") ->
            base.copy(keyMissing = true, error = null, errorDetail = null)

        reason.startsWith("Bağlantı kurulamadı") ->
            base.copy(error = NO_INTERNET, errorDetail = reason)

        // Anahtarın reddi ya da kota gibi kendisi zaten Türkçe ve kısa olan
        // gerekçeler olduğu gibi gösteriliyor.
        reason.length <= SHORT_REASON && !reason.contains('(') ->
            base.copy(error = reason, errorDetail = null)

        else -> base.copy(error = AI_DOWN, errorDetail = reason)
    }

    /** Kartın o anki özeti; soruyu bağlamıyla birlikte sormak için. */
    private fun cardSummary(): String {
        val info = _state.value.info ?: return ""
        return listOf(info.meaning, info.definition)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
    }

    /**
     * Seçim genelde satır sonları ve fazladan boşluk taşıyor; sözlüğe de
     * kayda da tek satır hâlinde gitmeli.
     */
    private fun normalize(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH)

    private companion object {
        /** Yanlışlıkla bütün bir yazının seçilmesine karşı üst sınır. */
        const val MAX_LENGTH = 400

        /** Adresin yanındaki metin bundan uzunsa paylaşılan şey bir sayfa değil. */
        const val MAX_TITLE_LENGTH = 160

        /** Bundan kısa ve parantezsiz gerekçe zaten insan diliyle yazılmış sayılıyor. */
        const val SHORT_REASON = 60

        const val NO_INTERNET = "İnternet bağlantısı yok. Bağlanınca yeniden dene."
        const val AI_DOWN = "Yapay zekâ şu an cevap vermiyor. Biraz sonra yeniden dene."
        const val PAGE_ERROR =
            "Bu sayfa okunamadı. Bazı siteler yazıyı yalnız tarayıcıda gösteriyor."
    }
}

/** Soruldu ve cevaplandıysa karta yazılacak not: sorunun kendisi, altında cevabı. */
internal fun answerNote(question: String, answer: String): String? {
    if (answer.isBlank()) return null
    return buildString {
        if (question.isNotBlank()) append(question.trim()).append("\n")
        append(answer.trim())
    }
}

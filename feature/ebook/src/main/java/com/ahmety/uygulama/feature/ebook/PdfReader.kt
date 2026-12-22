package com.ahmety.uygulama.feature.ebook

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.OpenAiClient
import com.ahmety.uygulama.core.ai.WorkBriefStore
import com.ahmety.uygulama.core.designsystem.CopyableText
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.LoadingState
import com.ahmety.uygulama.core.designsystem.MerkezAlertDialog
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezHighlight
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.PendingHighlight
import com.ahmety.uygulama.core.designsystem.ReaderBarButton
import com.ahmety.uygulama.core.designsystem.ReaderBottomBar
import com.ahmety.uygulama.core.designsystem.ReaderChrome
import com.ahmety.uygulama.core.designsystem.ReaderDisplayDialog
import com.ahmety.uygulama.core.designsystem.ReaderPrefs
import com.ahmety.uygulama.core.designsystem.ReaderScrollIndicator
import com.ahmety.uygulama.core.designsystem.ReaderThemeProvider
import com.ahmety.uygulama.core.designsystem.ReaderTopBar
import com.ahmety.uygulama.core.designsystem.SelectionPreview
import com.ahmety.uygulama.core.designsystem.decodePlace
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.pinchToZoom
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.lookup.SelectionDialogs
import com.ahmety.uygulama.core.lookup.SelectionLookup
import com.ahmety.uygulama.core.lookup.TextLanguage
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import com.ahmety.uygulama.core.model.PdfSpot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

data class PdfUiState(
    val title: String = "",
    val sizes: List<PdfPageSize> = emptyList(),
    /** Belgenin yazı çerçevesi; kırpma kapalıyken tam sayfa. */
    val crop: PdfCrop = PdfCrop.FULL,
    /** Sayfa numarasına göre işaretler; sayfanın üstüne çiziliyorlar. */
    val marks: Map<Int, List<PdfMark>> = emptyMap(),
    /** Metin görünümünde boyanacak işaretler. */
    val textMarks: List<PdfTextMark> = emptyList(),
    /** Açılışta gidilecek sayfa; kaldığın yer. */
    val startPage: Int = 0,
    val loading: Boolean = true,
    val error: String? = null,
)

/**
 * Metin görünümünde boyanacak bir işaret.
 *
 * [places]: metin görünümünde seçildiği yerler (sayfa = bölüm). Sayfa
 * görünümünde konmuş, metinde yeri bilinmeyen işaret yalnız kendi sayfasında
 * ([spotColors]: sayfa → renk) metne göre boyanıyor, bütün belgede değil.
 * [hasSpots]: kaydın sayfa işareti var (metin görünümünde gizlenmiş olsa da);
 * öyle bir kayıt yersiz eski kayıt gibi her yerde boyanmıyor.
 */
data class PdfTextMark(
    val key: String,
    val color: HighlightColor,
    val places: List<String>,
    val spotPage: Int?,
    val spotColors: Map<Int, HighlightColor> = spotPage?.let { mapOf(it to color) }.orEmpty(),
    val hasSpots: Boolean = spotColors.isNotEmpty(),
)

/** Kaydın metin görünümündeki işareti ([PdfReaderViewModel] de bunu kullanıyor). */
fun pdfTextMarkOf(title: String, source: String?): PdfTextMark? {
    val color = HighlightRef.color(source) ?: return null
    val shown = HighlightRef.textSpotPages(source)
    return PdfTextMark(
        key = highlightKey(title),
        color = color,
        places = HighlightRef.places(source),
        spotPage = shown.keys.firstOrNull(),
        spotColors = shown,
        hasSpots = HighlightRef.spots(source).isNotEmpty(),
    )
}

/** Metin görünümünde bir sayfanın renkleri, yerleri ve kendi rengi olan yerleri. */
data class PdfTextPageMarks(
    val colors: Map<String, HighlightColor>,
    val places: Map<String, List<DocRange>>,
    val placeColors: Map<String, Map<DocRange, HighlightColor>> = emptyMap(),
)

/**
 * Metin görünümünde [page] sayfasının boyaması.
 *
 * Kural [pdfTextCurrent] ve HighlightRef.sourceAfterRemoving ile aynı:
 * sayfa görünümü işaretinin sayfasında metin yeri yoksa işaret o sayfada
 * metne göre (kendi rengiyle) boyanıyor ve oradan açılıp kaldırılabiliyor;
 * metin yeri varsa o sayfada yalnız metin yerleri. Başka sayfalarda yalnız
 * metin yerleri.
 */
fun pdfTextMarksFor(marks: List<PdfTextMark>, page: Int): PdfTextPageMarks {
    val colors = HashMap<String, HighlightColor>()
    val places = HashMap<String, List<DocRange>>()
    marks.forEach { mark ->
        val here = placesInChapter(mapOf(mark.key to mark.places), page)[mark.key].orEmpty()
        // Sayfa görünümü işareti bu sayfada metne göre yalnız sayfada metin
        // yeri yokken boyanıyor; o zaman kendi rengiyle, yoksa yerler kaydın
        // rengini alıyor (sayfa işaretinin renginde boyanıyorlardı).
        val spotShown = page in mark.spotColors && here.isEmpty()
        colors[mark.key] = if (spotShown) mark.spotColors.getValue(page) else mark.color
        when {
            spotShown -> Unit
            mark.places.isNotEmpty() || mark.hasSpots -> places[mark.key] = here
        }
    }
    val placeColors = placeColorsInChapter(marks.associate { it.key to it.places }, page)
    return PdfTextPageMarks(colors, places, placeColors)
}

/**
 * Metin görünümündeki kutunun "şu anki rengi": seçilen yer gerçekten
 * işaretliyse ([pdfTextMarksFor] ile aynı kural). Yalnız sayfa görünümünde
 * konmuş işaret yalnız kendi sayfasında işaretli sayılıyor; başka sayfadaki
 * aynı kelime kutuda o renkle görünüp "kaldır"la sayfadaki işareti silmesin.
 * Hem sayfa işareti hem başka sayfada metin yeri olan kayıt, sayfa
 * işaretinin sayfasında boyalı görünüp kutuda işaretsiz çıkıyordu.
 */
fun pdfTextCurrent(marks: List<PdfTextMark>, word: String, place: String?): HighlightColor? {
    val mark = marks.findHighlight(word) { it.key } ?: return null
    if (place == null) return mark.color
    val body = HighlightRef.placeBody(place)
    mark.places.firstOrNull { HighlightRef.placeBody(it) == body }?.let { return HighlightRef.placeColor(it) ?: mark.color }
    val page = decodePlace(place)?.first
    return when {
        mark.hasSpots ->
            mark.spotColors[page]?.takeIf { mark.places.none { decodePlace(it)?.first == page } }
        mark.places.isEmpty() -> mark.color
        else -> null
    }
}

/**
 * Sayfa görünümünde işaretlenen kelimenin metin görünümündeki yeri: kelime
 * sayfanın metninde tek kez geçiyorsa o geçiş, yoksa null (hangisi olduğu
 * bilinmiyor).
 */
fun pdfTextLink(paragraphs: List<String>, page: Int, word: String): String? {
    val key = highlightKey(word)
    if (key.isBlank() || paragraphs.isEmpty()) return null
    val hits = markRanges(paragraphs, mapOf(key to Unit)).flatten().filter { it.key == key }.map { it.whole }.distinct()
    return hits.singleOrNull()?.let { encodePlace(page, it) }
}

/**
 * Sayfa görünümünde dokunulan işaret: noktayı içine alan satır
 * dikdörtgenlerinden en küçüğü (iç içe işaretlerde üstte görünen); hiçbiri
 * içine almıyorsa [slop] kadar yakınındaki en yakın işaret. Tek harflik ya
 * da ince bir satırın işaretine parmakla tam isabet zor; eskiden kıl payı
 * ıskalayan dokunuş işareti açmak yerine çubukları açıp kapatıyordu.
 * Nokta ve pay sayfanın oranı olarak.
 */
fun pdfMarkAt(marks: List<PdfMark>, x: Float, y: Float, slop: Float = PDF_TAP_SLOP): PdfMark? {
    marks.filter { it.spot.contains(x, y) }.minByOrNull { it.spot.area }?.let { return it }
    fun distance(rect: PdfRect): Float {
        val dx = maxOf(rect.left - x, 0f, x - rect.right)
        val dy = maxOf(rect.top - y, 0f, y - rect.bottom)
        return maxOf(dx, dy)
    }
    return marks
        .map { mark -> mark to (mark.spot.lines.minOfOrNull { distance(it) } ?: Float.MAX_VALUE) }
        .filter { it.second <= slop }
        .minWithOrNull(compareBy<Pair<PdfMark, Float>>({ it.second }, { it.first.spot.area }))
        ?.first
}

/** Sayfa görünümünde işarete dokunurken bırakılan pay, sayfanın oranı olarak (A4'te 2 mm kadar). */
const val PDF_TAP_SLOP = 0.008f

/** Sayfaya çizilecek bir işaret. */
data class PdfMark(
    val word: String,
    val spot: PdfSpot,
    val color: HighlightColor,
    /** İşaretlenirken saklanan cümle; kutuya tekrar dokununca gösteriliyor. */
    val context: String = "",
)

@HiltViewModel
class PdfReaderViewModel @Inject constructor(
    private val repository: BookRepository,
    openAi: OpenAiClient,
    briefs: WorkBriefStore,
) : ViewModel() {

    private val _state = MutableStateFlow(PdfUiState())
    val state: StateFlow<PdfUiState> = _state.asStateFlow()

    /** Seçim kutusunun arkası: karşılık, soru, kart. Üç okuyucuda aynı. */
    val words = SelectionLookup(openAi, briefs, viewModelScope) { _state.value.title }

    private var pages: PdfPages? = null
    private var bookId: Long = 0L

    fun load(id: Long, crop: Boolean) {
        if (bookId == id && pages != null) return
        bookId = id
        viewModelScope.launch {
            val title = repository.titleOf(id)
            val opened = repository.openPdf(id)
            if (opened == null) {
                _state.value = PdfUiState(
                    title = title,
                    loading = false,
                    error = "PDF açılamadı. Dosya taşınmış ya da bozulmuş olabilir.",
                )
                return@launch
            }
            pages = opened
            _state.value = PdfUiState(
                title = title,
                sizes = opened.sizes(),
                startPage = repository.lastPage(id),
                loading = false,
            )
            // Dil PDF başına bir kez belirleniyor. Sayfalar göründükten
            // sonra: Android 15 öncesinde örnek metin katmanından okunuyor
            // ve büyük belgede bir iki saniye sürebiliyor, açılış onu
            // beklemesin. Metni okunamayan belgede (taranmış) örnek kısa
            // kalıyor; o zaman karar saklanmıyor, karşılık eskisi gibi
            // gösteriliyor.
            viewModelScope.launch {
                var language = repository.pdfLanguage(id)
                if (language.isEmpty()) {
                    val sample = runCatching { opened.textSample() }.getOrDefault("")
                    if (sample.isNotBlank()) {
                        language = TextLanguage.decide(null, sample)
                        if (TextLanguage.enoughToDecide(sample)) {
                            repository.savePdfLanguage(id, language)
                        }
                    }
                }
                words.autoGloss = language != TextLanguage.TURKISH
            }
            // Çerçeve sayfalar göründükten sonra hesaplanıyor: birkaç
            // sayfa çizmek yarım saniye sürebiliyor ve okumanın önünde
            // beklemek anlamsız.
            if (crop) {
                _state.value = _state.value.copy(crop = opened.contentBox())
            }
            refreshMarks()
        }
    }

    suspend fun render(index: Int, widthPx: Int, crop: PdfCrop): Bitmap? =
        pages?.render(index, widthPx, crop)

    /** Sayfanın satır çerçeveleri; seçimi metin gibi çizmek için. */
    suspend fun lines(index: Int): List<PdfBand> = pages?.lines(index).orEmpty()

    /** Seçimin başladığı kelimenin çerçevesi; seçim onun başına oturuyor. */
    suspend fun wordBoxAt(index: Int, x: Float, y: Float): PdfBand? =
        pages?.wordBoxAt(index, x, y)

    /** İki nokta arasındaki metin; noktalar sayfanın oranı olarak. */
    suspend fun selection(
        index: Int,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
    ): PdfWord? = pages?.selection(index, startX, startY, endX, endY)

    /**
     * Taranmış sayfada seçimi görüntüden okur.
     *
     * PDF'in kendi metni boş dönünce buraya düşülüyor; tanıma bir saniyeye
     * yakın sürdüğü için ayrı bir çağrı olarak duruyor, her seçimde
     * peşinen çalıştırılmıyor.
     */
    suspend fun ocrSelection(
        index: Int,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
    ): OcrOutcome = pages?.ocrSelection(index, startX, startY, endX, endY)
        ?: OcrOutcome.Failed("PDF açık değil.")

    /** Kelimeyi işaretler ve sayfaya çizer. */
    fun mark(word: PdfWord, page: Int, color: HighlightColor) {
        viewModelScope.launch {
            // Kelime sayfanın metninde tek kez geçiyorsa metin görünümündeki
            // yeri belli: işaret orada boyanıyor, oradan kaldırılınca sayfa
            // işareti de gidiyor. Birden çok geçişte hangisi olduğu
            // bilinmiyor; işaret o sayfada metne göre boyanıyor.
            val link = pdfTextLink(pageText(page).paragraphs, page, word.text)
            repository.setPdfHighlight(
                bookId = bookId,
                word = word.text,
                context = word.context,
                color = color,
                page = page,
                left = word.left,
                top = word.top,
                right = word.right,
                bottom = word.bottom,
                lines = word.rects,
                link = link,
            )
            refreshMarks()
        }
    }

    /** Metin görünümü için sayfanın paragrafları. */
    suspend fun pageText(index: Int): PdfPageText = pages?.pageText(index) ?: PdfPageText(emptyList())

    /** Metin görünümünde seçileni işaretler; [place] seçimin sayfadaki yeri. */
    fun markText(word: String, context: String, color: HighlightColor, place: String?) {
        viewModelScope.launch {
            repository.setHighlight(bookId, word, context, color, place)
            refreshMarks()
        }
    }

    fun removeTextMark(word: String, place: String?) {
        viewModelScope.launch {
            repository.removeHighlight(bookId, word, place)
            refreshMarks()
        }
    }

    /**
     * Sayfa görünümünde dokunulan işareti ([page], [lines]) kaldırır; başka
     * sayfalardaki işaretler ve metin görünümündeki yerler kalıyor.
     */
    fun removeMark(word: String, page: Int, lines: List<PdfRect>) {
        viewModelScope.launch {
            repository.removePdfSpot(bookId, word, page, lines)
            refreshMarks()
        }
    }

    private suspend fun refreshMarks() {
        val entries = repository.highlightsFor(bookId)
        val textMarks = entries.mapNotNull { entry -> pdfTextMarkOf(entry.title, entry.source) }
        val grouped = entries
            .flatMap { entry ->
                HighlightRef.spots(entry.source).mapNotNull { spot ->
                    val color = HighlightRef.spotColor(entry.source, spot) ?: return@mapNotNull null
                    PdfMark(entry.title, spot, color, entry.body)
                }
            }
            .groupBy { it.spot.page }
        _state.value = _state.value.copy(marks = grouped, textMarks = textMarks)
    }

    /** Kırpmayı açıp kapatır; kapalıyken çerçeve tam sayfaya dönüyor. */
    fun setCrop(enabled: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                crop = if (enabled) pages?.contentBox() ?: PdfCrop.FULL else PdfCrop.FULL,
            )
        }
    }

    /**
     * Kaldığın yer. Sayfa numarası hem burada saklanıyor hem de kitaplık
     * satırındaki çizgi için yüzdeye çevriliyor.
     */
    fun rememberPage(index: Int) {
        if (bookId == 0L) return
        viewModelScope.launch {
            repository.saveLastPage(bookId, index)
            val total = _state.value.sizes.size
            if (total > 0) {
                repository.saveReadingPercent(bookId, (index + 1) * 100 / total)
            }
        }
    }

    override fun onCleared() {
        pages?.close()
        pages = null
        super.onCleared()
    }
}

/**
 * PDF okuyucusu.
 *
 * Sayfalar resim olarak çiziliyor. Kelime işaretlemek için metne iki ayrı
 * yoldan varılıyor: PDF'in kendi metin katmanı (Android 15 ve üstü) ya da
 * o yoksa sayfanın görüntüsünden yazı tanıma.
 *
 * Sayfalar önceden değil, göründükçe çiziliyor; sekiz yüz sayfalık bir
 * belgeyi baştan çizmek hem beklemek hem belleği doldurmak olurdu. Ölçüler
 * bir kez okunuyor ki liste kaydırırken zıplamasın.
 */
@OptIn(FlowPreview::class)
@Composable
fun PdfReaderRoute(
    bookId: Long,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: PdfReaderViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val prefs = remember { ReaderPrefs(context) }
    var chromeVisible by remember { mutableStateOf(true) }
    var cropOn by remember { mutableStateOf(prefs.pdfCrop) }
    // Basılı tutup bırakılan aralık; metni okumak askıya alınmış bir iş
    // olduğu için hareket ile sonuç arasında bir adım var.
    //
    // Seçim etkinin içinde sıfırlanmıyor: anahtarı etkinin kendisi
    // değiştirirse yeniden derleme çalışan işi iptal ediyor ve metin hiç
    // okunmuyor. Onun yerine her seçime bir sıra numarası veriliyor.
    var tapped by remember { mutableStateOf<TapSpot?>(null) }
    var selectionSerial by remember { mutableLongStateOf(0L) }
    // Görüntüden yazı tanınırken; parmak kalktıktan sonra bir saniye
    // kadar sürüyor ve hiçbir şey olmuyormuş gibi görünmesin diye.
    var reading by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Pick?>(null) }
    // Yazı tanıma çalışmadıysa: ham neden yalnız 'Ayrıntı'da gösteriliyor.
    var ocrFailure by remember { mutableStateOf<String?>(null) }
    val snackbar = rememberMerkezSnackbar()
    // Tema burada da değiştirilebiliyor (Görünüm); okuma şeması ona bağlı.
    var theme by remember { mutableStateOf(prefs.theme) }
    var showDisplay by remember { mutableStateOf(false) }
    // Metin görünümü: yazı yakınlaştırmadan, okuyucunun boyutunda.
    var textMode by remember { mutableStateOf(prefs.pdfTextMode) }
    var fontSize by remember { mutableStateOf(prefs.fontSizeSp) }
    var marginDp by remember { mutableStateOf(prefs.marginDp) }
    var textPending by remember { mutableStateOf<PendingHighlight?>(null) }
    var textPlace by remember { mutableStateOf<String?>(null) }
    var textPreview by remember { mutableStateOf<String?>(null) }
    var showGoTo by remember { mutableStateOf(false) }
    // Görünüm (Metin/sayfa) ya da yazı boyu değişince dönülecek yer.
    var readingPlace by remember { mutableStateOf<PageAnchor?>(null) }
    var placeSerial by remember { mutableLongStateOf(0L) }
    // Parmak basılıyken seçilen aralık; sayfanın üstünde canlı gösteriliyor.
    var dragging by remember { mutableStateOf<DragBox?>(null) }
    // Seçimin çizileceği satır çerçeveleri. Sürükleme başlayınca yükleniyor:
    // metni olan sayfada anında geliyor, taranmış sayfada tanıma kadar
    // sürüyor ve o ana kadar parmağın dikdörtgeni çiziliyor.
    var bandPage by remember { mutableStateOf(-1) }
    var bands by remember { mutableStateOf<List<PdfBand>>(emptyList()) }
    // Seçimin başladığı kelime. Kelimenin ortasından tutulsa bile seçim
    // kelimenin başından başlasın diye; bırakırken böyle bir kural yok.
    var anchor by remember { mutableStateOf<PdfBand?>(null) }
    // Parmağın o an üstünde olduğu kelime. Seçim harf harf değil kelime
    // kelime uzuyor: bir kelimeye dokunmak o kelimenin tamamını seçiyor,
    // yana kaydırmak kelime ekliyor.
    var focus by remember { mutableStateOf<PdfBand?>(null) }
    val scope = rememberCoroutineScope()

    // İki yol var ve sırası önemli. Önce PDF'in kendi metni deneniyor:
    // varsa anında ve harfi harfine doğru. Yoksa — taranmış belgede ya da
    // Android 15'in altındaki telefonlarda — sayfanın görüntüsünden yazı
    // tanınıyor. İkincisi bir saniyeye yakın sürdüğü için peşinen değil,
    // ancak birincisi boş dönünce çalıştırılıyor.
    LaunchedEffect(tapped) {
        val spot = tapped ?: return@LaunchedEffect
        val word = viewModel.selection(spot.page, spot.x, spot.y, spot.endX, spot.endY)
        if (word != null) {
            picking = Pick(spot.page, word)
            return@LaunchedEffect
        }
        reading = true
        val outcome = viewModel.ocrSelection(spot.page, spot.x, spot.y, spot.endX, spot.endY)
        reading = false
        when (outcome) {
            is OcrOutcome.Word -> picking = Pick(spot.page, outcome.word)
            // Boş seçim sık ve zararsız: pencere açıp okumayı bölmeye
            // değmiyor, kısa bir bildirim yetiyor.
            is OcrOutcome.Empty -> snackbar.show("Bu noktada kelime bulunamadı")
            is OcrOutcome.Failed -> ocrFailure = outcome.message
        }
    }

    LaunchedEffect(dragging?.page) {
        val page = dragging?.page ?: return@LaunchedEffect
        if (bandPage == page) return@LaunchedEffect
        val loaded = viewModel.lines(page)
        bandPage = page
        bands = loaded
    }

    // Sürükleme başladığında bir kez: tutulan kelimenin çerçevesi.
    LaunchedEffect(dragging?.page, dragging?.start) {
        val drag = dragging
        // Önceki sürüklemenin kelimeleri bir sonrakine sarkmasın.
        anchor = null
        focus = null
        if (drag == null) return@LaunchedEffect
        anchor = viewModel.wordBoxAt(drag.page, drag.start.x, drag.start.y)
    }

    // Parmak gezerken altındaki kelime. Sorgu sırayla yapılıyor ve yenisi
    // geldiğinde eskisi bırakılıyor; parmağın her karesi için ayrı bir
    // sorgu birikmiyor.
    LaunchedEffect(dragging?.page) {
        val page = dragging?.page ?: return@LaunchedEffect
        snapshotFlow { dragging?.end }
            .distinctUntilChanged()
            .collectLatest { end ->
                focus = end?.let { viewModel.wordBoxAt(page, it.x, it.y) }
            }
    }

    LaunchedEffect(bookId) { viewModel.load(bookId, cropOn) }

    // Yakınlaştırma. İki değer var: [zoom] parmak altında anında değişiyor
    // ve yerleşimi büyütüyor; [renderZoom] parmak durunca ona yetişip
    // sayfayı o çözünürlükte yeniden çizdiriyor. Tek değerle yapılsaydı
    // her karede sayfa yeniden çizilirdi.
    var zoom by remember { mutableFloatStateOf(prefs.pdfZoom) }
    var renderZoom by remember { mutableFloatStateOf(prefs.pdfZoom) }
    var zoomLocked by remember { mutableStateOf(prefs.pdfZoomLocked) }

    LaunchedEffect(Unit) {
        snapshotFlow { zoom }
            .debounce(220)
            .collect { settled ->
                renderZoom = settled
                prefs.pdfZoom = settled
            }
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val density = LocalDensity.current
    val renderWidthPx = with(density) { (screenWidthDp * renderZoom).roundToPx() }

    // Liste durumu en dışta: alt çubuktaki konum ve 'Sayfaya git' de ona
    // bakıyor.
    val listState = rememberLazyListState()
    val ready = !state.loading && state.error == null

    // Kaldığın sayfaya bir kez gidiliyor; ölçüler geldikten sonra, yoksa
    // liste henüz boşken atlama kayboluyor. İki görünümün dışında: eskiden
    // sayfa görünümüne her dönüşte açılıştaki sayfaya atlanıyordu, metin
    // görünümünde açılan PDF ise hiç atlamayıp kaldığın yeri ilk sayfayla
    // eziyordu. Süreç yeniden kurulunca liste kendi yerini hatırlıyor.
    var restored by rememberSaveable(bookId) { mutableStateOf(false) }
    LaunchedEffect(ready, state.sizes.size) {
        if (!ready || restored || state.sizes.isEmpty()) return@LaunchedEffect
        if (state.startPage > 0) {
            listState.scrollToItem(state.startPage.coerceAtMost(state.sizes.lastIndex))
        }
        restored = true
    }
    // Görünen sayfa değiştikçe saklanıyor. Uygulamayı kapatınca değil
    // anında: telefon uygulamayı arka planda öldürürse kaldığın yer
    // kaybolmasın. Kaldığın yere dönülmeden saklanmıyor.
    LaunchedEffect(listState, restored) {
        if (!restored) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { viewModel.rememberPage(it) }
    }
    val keepPlace = {
        readingPlace = listState.anchor(++placeSerial)
    }

    ReaderThemeProvider(theme) {
        ReaderChrome(
            // Yüklenirken ya da hata varken çubuklar hep açık: geri dönmenin
            // görünür yolu orada.
            visible = chromeVisible || !ready,
            top = { ReaderTopBar(title = state.title, onBack = onBack) },
            bottom = {
                if (ready) {
                    val page by remember(listState) {
                        derivedStateOf { listState.firstVisibleItemIndex + 1 }
                    }
                    val total = state.sizes.size
                    val zoomPercent = (zoom * 100).toInt()
                    ReaderBottomBar(
                        progress = if (total > 0) page.toFloat() / total else 0f,
                        positionText = if (zoomPercent > 100) {
                            "Sayfa $page/$total · ${MerkezFormat.percent(zoomPercent)}"
                        } else {
                            "Sayfa $page/$total"
                        },
                        onPositionClick = { showGoTo = true },
                        // İki geçiş sayının yanında: okurken lazım olan
                        // ayarlar bunlar. Etiketli, çünkü kırpma simgesi tek
                        // başına bir şey anlatmıyordu.
                        startActions = {
                            ReaderBarButton(
                                icon = MerkezIcons.ListLines,
                                label = "Metin",
                                checked = textMode,
                                onClick = {
                                    keepPlace()
                                    textMode = !textMode
                                    prefs.pdfTextMode = textMode
                                    textPreview = null
                                },
                            )
                            if (!textMode) ReaderBarButton(
                                icon = MerkezIcons.Crop,
                                label = "Kenar",
                                checked = cropOn,
                                onClick = {
                                    cropOn = !cropOn
                                    prefs.pdfCrop = cropOn
                                    viewModel.setCrop(cropOn)
                                },
                            )
                            if (!textMode) ReaderBarButton(
                                icon = if (zoomLocked) MerkezIcons.Lock else MerkezIcons.LockOpen,
                                label = "Kilit",
                                checked = zoomLocked,
                                onClick = {
                                    zoomLocked = !zoomLocked
                                    prefs.pdfZoomLocked = zoomLocked
                                },
                            )
                        },
                        endActions = {
                            ReaderBarButton(
                                icon = MerkezIcons.TextSize,
                                label = "Görünüm",
                                onClick = { showDisplay = true },
                            )
                        },
                    )
                }
            },
            modifier = modifier,
        ) {
            Box(Modifier.fillMaxSize()) {
                when {
                    state.loading -> LoadingState(
                        text = "Açılıyor…",
                        modifier = Modifier.align(Alignment.Center),
                    )

                    state.error != null -> ErrorState(
                        message = state.error.orEmpty(),
                        actionLabel = "Geri dön",
                        onAction = onBack,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    textMode -> PdfTextPages(
                        state = state,
                        listState = listState,
                        viewModel = viewModel,
                        fontSizeSp = fontSize,
                        margin = marginDp.dp,
                        topPadding = MerkezSizes.rowOneLine + MerkezSpacing.sm,
                        bottomPadding = MerkezSizes.readerBar +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + MerkezSpacing.md,
                        restoreTo = readingPlace,
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onSelection = { page, text, context, place ->
                            textPending = PendingHighlight(text, context)
                            textPlace = place?.let { encodePlace(page, it) }
                        },
                        onPreview = { textPreview = it },
                    )

                    else -> PdfPages(
                        state = state,
                        listState = listState,
                        viewModel = viewModel,
                        restoreTo = readingPlace,
                        zoom = zoom,
                        zoomLocked = zoomLocked,
                        onZoom = { zoom = it },
                        screenWidthDp = screenWidthDp,
                        renderWidthPx = renderWidthPx,
                        anchor = anchor,
                        focus = focus,
                        dragging = dragging,
                        bandPage = bandPage,
                        bands = bands,
                        onBands = { page, loaded ->
                            bandPage = page
                            bands = loaded
                        },
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onPick = { picking = it },
                        onDragging = { dragging = it },
                        onSelected = { index, from, to ->
                            selectionSerial++
                            tapped = TapSpot(
                                page = index,
                                x = from.x,
                                y = from.y,
                                endX = to.x,
                                endY = to.y,
                                serial = selectionSerial,
                            )
                        },
                    )
                }

                // Çubuklar gizliyken de kaçıncı sayfada olunduğu görünsün;
                // sağ kenardaki tutamakla hızlı gezinilebilsin (kullanıcı 2026-12-09).
                if (ready) {
                    val page by remember(listState) {
                        derivedStateOf { listState.firstVisibleItemIndex + 1 }
                    }
                    ReaderScrollIndicator(
                        listState = listState,
                        pageLabel = "Sayfa $page / ${state.sizes.size}",
                        showLabel = !chromeVisible,
                        // Tutamak çubukların altında kalıp tutulamıyordu.
                        topPadding = MerkezSizes.rowOneLine,
                        bottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                            if (chromeVisible) MerkezSizes.readerBar else 0.dp,
                    )
                }

                textPreview?.takeIf { textMode }?.let { text ->
                    SelectionPreview(
                        text = text,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = MerkezSpacing.lg)
                            .padding(top = if (chromeVisible) MerkezSizes.rowOneLine + MerkezSpacing.sm else MerkezSpacing.lg),
                    )
                }

                // Tanıma sürerken. Sayfanın üstünde küçük bir hap:
                // parmak kalktıktan sonra bir saniye kadar bir şey
                // olmuyormuş gibi görünüyordu.
                if (reading) {
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(MerkezSpacing.lg),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                            modifier = Modifier.padding(
                                horizontal = MerkezSpacing.lg,
                                vertical = MerkezSpacing.sm,
                            ),
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(MerkezSizes.progressInline),
                            )
                            Text(
                                text = "Yazı okunuyor…",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        // Kitaptaki kutunun aynısı, aynı modülden: kalemler, karşılık, soru,
        // kart. Okuma temasının içinde çağrılıyor ki pencereler de onu giysin.
        SelectionDialogs(
            request = picking?.let { PendingHighlight(it.word.text, it.word.context) },
            current = picking?.current,
            lookup = viewModel.words,
            onPick = { color, keepContext ->
                picking?.let { pick ->
                    viewModel.mark(
                        word = if (keepContext) pick.word else pick.word.copy(context = ""),
                        page = pick.page,
                        color = color,
                    )
                }
                picking = null
            },
            onRemove = {
                picking?.let { viewModel.removeMark(it.word.text, it.page, it.word.rects) }
                picking = null
            },
            onDismiss = { picking = null },
        )

        // Metin görünümündeki seçimin kutusu; kitaptakinin aynısı.
        SelectionDialogs(
            request = textPending,
            current = textPending?.let { pending -> pdfTextCurrent(state.textMarks, pending.word, textPlace) },
            lookup = viewModel.words,
            onPick = { color, keepContext ->
                textPending?.let { request ->
                    viewModel.markText(
                        word = request.word,
                        context = if (keepContext) request.sentence else "",
                        color = color,
                        place = textPlace,
                    )
                }
                textPending = null
            },
            onRemove = {
                textPending?.let { viewModel.removeTextMark(it.word, textPlace) }
                textPending = null
            },
            onDismiss = { textPending = null },
        )

        // Sayfa görünümünde yazı boyutu ve kenar yok (sayfa bir resim);
        // metin görünümünde kitaptaki gibi ikisi de var.
        if (showDisplay) {
            ReaderDisplayDialog(
                theme = theme,
                fontSizeSp = fontSize,
                marginDp = marginDp,
                onTheme = { theme = it; prefs.theme = it },
                // Metin yeni boya göre yeniden diziliyor; okunan yer korunuyor.
                onFontSize = {
                    if (textMode) keepPlace()
                    fontSize = it
                    prefs.fontSizeSp = it
                },
                onMargin = {
                    if (textMode) keepPlace()
                    marginDp = it
                    prefs.marginDp = it
                },
                onDismiss = { showDisplay = false },
                themeOnly = !textMode,
            )
        }

        if (showGoTo) {
            GoToPageDialog(
                total = state.sizes.size,
                current = listState.firstVisibleItemIndex + 1,
                onGo = { target ->
                    showGoTo = false
                    scope.launch { listState.scrollToItem(target - 1) }
                },
                onDismiss = { showGoTo = false },
            )
        }

        ocrFailure?.let { detail ->
            OcrFailedDialog(detail = detail, onDismiss = { ocrFailure = null })
        }
    }
}

/**
 * Sayfaların listesi: yakınlaştırma, yana kaydırma, seçim.
 *
 * Okuyucunun gövdesi ayrı bileşende duruyor ki çubuklar ve pencereler
 * (okuma teması, ReaderChrome) dışarıda kalsın; davranış eskisiyle aynı.
 */
@Composable
private fun PdfPages(
    state: PdfUiState,
    listState: LazyListState,
    viewModel: PdfReaderViewModel,
    restoreTo: PageAnchor?,
    zoom: Float,
    zoomLocked: Boolean,
    onZoom: (Float) -> Unit,
    screenWidthDp: Dp,
    renderWidthPx: Int,
    anchor: PdfBand?,
    focus: PdfBand?,
    dragging: DragBox?,
    bandPage: Int,
    bands: List<PdfBand>,
    onBands: (Int, List<PdfBand>) -> Unit,
    onToggleChrome: () -> Unit,
    onPick: (Pick) -> Unit,
    onDragging: (DragBox?) -> Unit,
    onSelected: (Int, Offset, Offset) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val horizontal = rememberScrollState()
    // Güncel yakınlaştırma; yakınlaştırma hareketinin içinden okunuyor.
    val zoomNow by rememberUpdatedState(zoom)
    // Metin görünümünden dönünce okunan yere (sayfa ve sayfanın içindeki oran).
    LaunchedEffect(restoreTo) {
        val target = restoreTo ?: return@LaunchedEffect
        listState.restore(target, state.sizes.size)
    }
    // Satır çerçeveleri görünen sayfa için, daha parmak değmeden
    // hazırlanıyor. Sürükleme başlayınca yüklemek geç kalıyordu: taranmış
    // sayfada yazı tanıma bir saniye sürüyor ve seçimin ilk saniyesi boş
    // geçiyordu. Sayfa değişirse yarıda kalan tanıma bırakılıyor. (Kaldığın
    // sayfa okuyucunun kendisinde saklanıyor, iki görünüm için de.)
    LaunchedEffect(listState, state.sizes.size) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collectLatest { page ->
                val loaded = viewModel.lines(page)
                onBands(page, loaded)
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Yakınlaştırınca sayfa ekrandan geniş oluyor; yana
            // kaydırma buradan. Dikey kaydırma listenin kendi
            // işi, iki eksen birbirine karışmıyor.
            .horizontalScroll(horizontal)
            .pinchToZoom(enabled = !zoomLocked) { change, centroid ->
                val current = zoomNow
                val next = (current * change).coerceIn(
                    ReaderPrefs.MIN_ZOOM,
                    ReaderPrefs.MAX_ZOOM,
                )
                val step = next / current
                onZoom(next)
                // Parmakların ortasındaki nokta yerinde kalsın:
                // her şey [step] katı büyüdüğü için o noktanın
                // kenara uzaklığı da aynı katta artıyor, iki
                // kaydırma da o kadar ilerletiliyor. Bu olmadan
                // sayfa hep sol üstünden büyüyordu.
                if (step != 1f) {
                    scope.launch {
                        horizontal.scrollTo(
                            ((horizontal.value + centroid.x) * step - centroid.x)
                                .roundToInt()
                                .coerceAtLeast(0),
                        )
                        listState.scrollToItem(
                            listState.firstVisibleItemIndex,
                            ((listState.firstVisibleItemScrollOffset + centroid.y) *
                                step - centroid.y)
                                .roundToInt()
                                .coerceAtLeast(0),
                        )
                    }
                }
            },
    ) {
        // Alt boşluk gezinti çubuğunu da içeriyor: okuyucu sürükleyici,
        // dış çerçeve bu boşluğu vermiyor; son sayfanın altı çubuğun
        // arkasında kalmasın.
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .width(screenWidthDp * zoom)
                .fillMaxHeight(),
            contentPadding = PaddingValues(
                start = if (zoom > 1f) 0.dp else MerkezSpacing.xs,
                end = if (zoom > 1f) 0.dp else MerkezSpacing.xs,
                top = MerkezSpacing.sm,
                bottom = MerkezSpacing.sm + navBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
        ) {
            // Seçimin kelimelere oturmuş iki ucu.
            //
            // Tutulan kelime ile parmağın üstündeki kelime
            // hangisi önce geliyorsa seçim ondan başlıyor ve
            // diğerinin sonunda bitiyor; iki kelimenin de
            // tamamı içeride kalıyor. Geriye doğru sürüklemek
            // de böylece çalışıyor.
            val span: (Offset, Offset) -> Pair<Offset, Offset> = { from, to ->
                val held = anchor
                val under = focus
                when {
                    held == null -> from to to
                    under == null -> wordStart(held) to wordEnd(held)
                    comesFirst(held, under) -> wordStart(held) to wordEnd(under)
                    else -> wordStart(under) to wordEnd(held)
                }
            }

            items(state.sizes.size) { index ->
                PdfPage(
                    index = index,
                    pageSize = state.sizes[index],
                    crop = state.crop,
                    marks = state.marks[index].orEmpty(),
                    widthPx = renderWidthPx,
                    render = viewModel::render,
                    onTap = { spot ->
                        // İşaretli bir kelimeye dokunmak onu
                        // düzenlemek demek: rengini değiştir ya
                        // da kaldır. Boş yere dokunmak çubukları
                        // açıp kapatmaya devam ediyor.
                        // Yalnız satır dikdörtgenlerinin içi sayılıyor; iç
                        // içe işaretlerde en küçüğü (üstte görünen) açılıyor.
                        val hit = pdfMarkAt(state.marks[index].orEmpty(), spot.x, spot.y)
                        if (hit == null) {
                            onToggleChrome()
                        } else {
                            onPick(
                                Pick(
                                    page = index,
                                    word = PdfWord(
                                        text = hit.word,
                                        left = hit.spot.left,
                                        top = hit.spot.top,
                                        right = hit.spot.right,
                                        bottom = hit.spot.bottom,
                                        context = hit.context,
                                        lines = hit.spot.lines,
                                    ),
                                    current = hit.color,
                                ),
                            )
                        }
                    },
                    selecting = if (dragging?.page == index) {
                        dragging?.let { drag ->
                            val (from, to) = span(drag.start, drag.end)
                            drag.copy(start = from, end = to)
                        }
                    } else {
                        null
                    },
                    lines = if (bandPage == index) bands else emptyList(),
                    onSelecting = { start, end ->
                        onDragging(
                            if (start == null || end == null) {
                                null
                            } else {
                                DragBox(index, start, end)
                            },
                        )
                    },
                    onSelected = { start, end ->
                        val (from, to) = span(start, end)
                        onSelected(index, from, to)
                    },
                )
            }
        }
    }
}

/**
 * 'Sayfaya git': sayıyı yazıp doğrudan atlamak. Yüzlerce sayfalık belgede
 * kaydırarak bir sayfaya varmak dakikalar sürüyordu.
 */
@Composable
private fun GoToPageDialog(
    total: Int,
    current: Int,
    onGo: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val target = text.trim().toIntOrNull()?.takeIf { it in 1..total }
    val go = { target?.let(onGo) ?: Unit }
    MerkezConfirmDialog(
        title = "Sayfaya git",
        confirmLabel = "Git",
        onConfirm = { go() },
        onDismiss = onDismiss,
        confirmEnabled = target != null,
    ) {
        MerkezTextField(
            value = text,
            onValueChange = { value -> text = value.filter { it.isDigit() }.take(6) },
            label = "Sayfa numarası",
            placeholder = "$current",
            supporting = "1 ile $total arasında",
            isError = text.isNotBlank() && target == null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Go,
            ),
            onImeAction = { go() },
        )
    }
}

/**
 * Yazı tanıma hiç çalışmadı. Ne yapılacağı açıkça, ham neden yalnız
 * 'Ayrıntı'da: model ilk kullanımda indiği için çoğu zaman beklemek yetiyor.
 */
@Composable
private fun OcrFailedDialog(detail: String, onDismiss: () -> Unit) {
    var showDetail by remember { mutableStateOf(false) }
    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bu sayfadaki yazı okunamadı") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                Text(
                    "Yazı tanıma telefona ilk kullanımda iniyor. İnternete bağlanıp " +
                        "birkaç dakika sonra yeniden dene.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (detail.isNotBlank()) {
                    MerkezTextButton(onClick = { showDetail = !showDetail }) {
                        Text(if (showDetail) "Ayrıntıyı gizle" else "Ayrıntı")
                    }
                    if (showDetail) CopyableText(detail, label = "Ayrıntı")
                }
            }
        },
        confirmButton = { MerkezTextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/**
 * İki kelimeden hangisi metinde önce geliyor.
 *
 * Aynı satırdaysalar soldaki, değilse yukarıdaki. Satır kararı dikey
 * örtüşmeye bakıyor: kutuların tepe noktaları aynı satırda bile birkaç
 * piksel oynuyor.
 */
private fun comesFirst(a: PdfBand, b: PdfBand): Boolean {
    val sameRow = a.bottom > b.top && b.bottom > a.top
    return if (sameRow) a.left <= b.left else a.top < b.top
}

/** Kelimenin başı; tam kenar bazen kelimenin dışına düştüğü için bir tık içi. */
private fun wordStart(word: PdfBand) = Offset(
    word.left + (word.right - word.left) * 0.05f,
    (word.top + word.bottom) / 2f,
)

/** Kelimenin sonu. */
private fun wordEnd(word: PdfBand) = Offset(
    word.right - (word.right - word.left) * 0.05f,
    (word.top + word.bottom) / 2f,
)

/**
 * Büyütecin parmaktan yüksekliği.
 *
 * Elin büyütecin altında kalmaması gerekiyor; bir parmak boyu kadar
 * yukarıda duruyor.
 */
private val MAGNIFIER_LIFT = 110.dp

/** Camın ölçüsü: bir satır metni rahat alacak kadar geniş, o kadar yüksek. */
private val MAGNIFIER_WIDTH = 240.dp
private val MAGNIFIER_HEIGHT = 76.dp

/**
 * Büyütme oranı.
 *
 * Sayfa ekran genişliğinde çizildiği için kaynakta fazladan çözünürlük
 * yok; iki kattan fazlası okunaklılık katmıyor, yalnızca bulanıklaştırıyor.
 */
private const val MAGNIFIER_ZOOM = 2f

/** Parmak basılıyken sürüklenen aralık; sayfanın üstünde çiziliyor. */
private data class DragBox(val page: Int, val start: Offset, val end: Offset)

/** Seçilen aralık: hangi sayfa, nereden nereye (sayfanın oranı olarak). */
private data class TapSpot(
    val page: Int,
    val x: Float,
    val y: Float,
    val endX: Float,
    val endY: Float,
    /**
     * Her seçim için artan sıra numarası.
     *
     * Bu olmadan aynı yeri iki kez seçmek işe yaramıyordu: değer eşit
     * olduğu için etkinin anahtarı değişmiyor ve etki yeniden
     * başlamıyordu.
     */
    val serial: Long,
)

/**
 * Renk kutusunda bekleyen seçim.
 *
 * [current] doluysa var olan bir işaret düzenleniyor demektir: kutuda o
 * renk seçili görünüyor ve "Kaldır" çıkıyor.
 */
private data class Pick(
    val page: Int,
    val word: PdfWord,
    val current: HighlightColor? = null,
)

@Composable
private fun PdfPage(
    index: Int,
    pageSize: PdfPageSize,
    crop: PdfCrop,
    marks: List<PdfMark>,
    widthPx: Int,
    render: suspend (Int, Int, PdfCrop) -> Bitmap?,
    /** Sayfaya dokunuldu; nokta sayfanın oranı olarak. */
    onTap: (Offset) -> Unit,
    /** Parmak basılıyken sürüklenen aralık; bu sayfada değilse null. */
    selecting: DragBox?,
    /** Sayfanın satır çerçeveleri; seçim bunlara göre çiziliyor. */
    lines: List<PdfBand>,
    /** Sürüklerken: aralık ekranda gösterilsin diye. Bitince ikisi de null. */
    onSelecting: (start: Offset?, end: Offset?) -> Unit,
    onSelected: (start: Offset, end: Offset) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    // Algılayıcılar yalnız sayfa ya da kırpma değişince yeniden kuruluyor ve
    // ilk dokunuşta yakaladıkları geri çağrıyı tutuyor. O geri çağrı da o
    // anki işaret listesini görüyordu: yeni işaret dokununca açılmıyor,
    // rengi değişen işaret kutuda eski rengiyle, kaldırılan işaret yine
    // açılıyordu; seçimin uçları da eski kalıyordu. Hep son hâli okunuyor.
    val tap by rememberUpdatedState(onTap)
    val selectingNow by rememberUpdatedState(onSelecting)
    val selectedNow by rememberUpdatedState(onSelected)
    // Seçim şeridi marka renginde; okuma şemasından geliyor.
    val selectionTint = MaterialTheme.colorScheme.primary
    val bitmap by produceState<ImageBitmap?>(null, index, widthPx, crop) {
        value = render(index, widthPx, crop)?.asImageBitmap()
    }

    // Satırlar gelmeden çizilen tahmini şerit nereye kadar uzanabilir:
    // kırpılmış sayfanın kenarından biraz içerisi, kabaca metin sütunu.
    val textEdges = remember(crop) {
        val inset = crop.width * 0.04f
        (crop.left + inset)..(crop.right - inset)
    }

    // Parmağın altındaki nokta, piksel olarak. Büyüteç oraya bakıyor;
    // Unspecified'ken büyüteç hiç görünmüyor.
    var lens by remember(index) { mutableStateOf(Offset.Unspecified) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Kırpılmış çerçevenin oranı (en / boy).
            //
            // Bölme bir süre ters yazılıydı ve kırpmanın bütün belirtisi
            // oradan geliyordu: yanlardan ne kadar çok kırpılırsa kutu o
            // kadar kısalıyor, resim ortalanıp üstten ve alttan
            // kesiliyordu. Kırpma kutusunun kendisiyle ilgisi yoktu.
            //
            // Kırpılmış sayfanın eni = sayfa_eni × kırpma_eni, boyu da
            // sayfa_boyu × kırpma_boyu; oran ikisinin bölümü.
            .aspectRatio(pageSize.ratio * crop.width / crop.height)
            .pointerInput(index, crop) {
                val scope = this
                detectTapGestures { offset ->
                    val boxWidth = scope.size.width.toFloat().coerceAtLeast(1f)
                    val boxHeight = scope.size.height.toFloat().coerceAtLeast(1f)
                    tap(
                        Offset(
                            crop.left + (offset.x / boxWidth) * crop.width,
                            crop.top + (offset.y / boxHeight) * crop.height,
                        ),
                    )
                }
            }
            // Metin seçme: parmağı basılı tut, istersen sürükle, bırak.
            // Okurken beklenen hareket bu; çift dokunuş metin kutularının
            // yöntemi, sayfa okurken kimse denemiyor.
            .pointerInput(index, crop) {
                // Ölçü **hareket anında** okunuyor, blok başında değil.
                // Blok bileşen ekrana eklenirken çalışıyor ve o sırada
                // ölçüm henüz yapılmamış oluyor: sıfıra bölmeyi önleyen
                // alt sınır yüzünden her dokunuş sayfanın aynı köşesine
                // düşüyor, seçim de hep boş dönüyordu. Bir önceki
                // sürümde ölçü geri çağrının içinde okunduğu için sorun
                // görünmemişti.
                //
                // Buradaki ölçü bileşenin piksel ölçüsü, sayfanın kendi
                // ölçüsü değil; adları çakışmasın diye parametre pageSize.
                val scope = this
                fun fractionOf(offset: Offset): Offset {
                    val boxWidth = scope.size.width.toFloat().coerceAtLeast(1f)
                    val boxHeight = scope.size.height.toFloat().coerceAtLeast(1f)
                    return Offset(
                        crop.left + (offset.x / boxWidth) * crop.width,
                        crop.top + (offset.y / boxHeight) * crop.height,
                    )
                }

                var start = Offset.Zero
                var end = Offset.Zero
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        start = fractionOf(offset)
                        end = start
                        lens = offset
                        selectingNow(start, end)
                    },
                    onDrag = { change, _ ->
                        end = fractionOf(change.position)
                        lens = change.position
                        selectingNow(start, end)
                    },
                    onDragEnd = {
                        lens = Offset.Unspecified
                        selectedNow(start, end)
                        selectingNow(null, null)
                    },
                    onDragCancel = {
                        lens = Offset.Unspecified
                        selectingNow(null, null)
                    },
                )
            },
    ) {
        // Sayfanın kendisi kırpılıyor, dıştaki kutu değil: büyüteç
        // sayfanın üstüne taşabilsin diye. Kırpma dışta olduğunda cam
        // sayfanın tepesinde kesiliyor ve parmağın altına inmek zorunda
        // kalıyordu.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.extraSmall)
                // Sayfa çizilene kadar okuma şemasının kapsayıcı tonu:
                // Gece temasında beyaz bir kutu parlamasın.
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
        bitmap?.let { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                // Fit, FillWidth değil: oran bir kıl payı şaşsa bile
                // sayfanın bir parçası kesilmiyor, en fazla kenarda
                // birkaç piksel boşluk kalıyor.
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // İşaretler sayfanın üstüne çiziliyor. Yerleri sayfanın oranı
        // olarak saklandığı için yakınlaştırma ve kırpma değişse de
        // kelimenin üstünde duruyorlar.
        if (marks.isNotEmpty() || selecting != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val boxWidth = this.size.width
                val boxHeight = this.size.height

                // Parmak altındaki aralık: ne seçtiğini bırakmadan görmek
                // için. Gerçek kelime sınırları bırakınca belli oluyor.
                selecting?.let { drag ->
                    // Seçim satır satır çiziliyor: ilk satır tutulan yerden
                    // satır sonuna, aradakiler baştan sona, son satır satır
                    // başından bırakılan yere. Parmağın çizdiği dikdörtgen
                    // değil — metin seçimi kutu değildir.
                    //
                    // Satırlar henüz gelmediyse şeritler parmağa bakılarak
                    // tahmin ediliyor; gelince tahminin yerini alıyorlar.
                    selectionBands(
                        lines = lines,
                        startX = drag.start.x,
                        startY = drag.start.y,
                        endX = drag.end.x,
                        endY = drag.end.y,
                        edges = textEdges,
                    ).forEach { band ->
                        val left = (band.left - crop.left) / crop.width * boxWidth
                        val right = (band.right - crop.left) / crop.width * boxWidth
                        val top = (band.top - crop.top) / crop.height * boxHeight
                        val bottom = (band.bottom - crop.top) / crop.height * boxHeight
                        drawRect(
                            color = selectionTint.copy(alpha = 0.25f),
                            topLeft = Offset(left, top),
                            size = Size(
                                (right - left).coerceAtLeast(6f),
                                (bottom - top).coerceAtLeast(6f),
                            ),
                        )
                    }
                }
                // Her satır ayrı: seçilmeyen kelimeler boyanmasın.
                marks.forEach { mark ->
                    mark.spot.lines.forEach { rect ->
                        val left = (rect.left - crop.left) / crop.width * boxWidth
                        val top = (rect.top - crop.top) / crop.height * boxHeight
                        val right = (rect.right - crop.left) / crop.width * boxWidth
                        val bottom = (rect.bottom - crop.top) / crop.height * boxHeight
                        if (right <= left || bottom <= top) return@forEach
                        drawRect(
                            color = markPaint(mark.color).copy(alpha = 0.38f),
                            topLeft = Offset(left, top),
                            size = Size(right - left, bottom - top),
                        )
                    }
                }
            }
        }
        }

        // Büyüteç.
        //
        // Platformun hazır büyüteci (Modifier.magnifier) hiçbir şey
        // göstermiyordu ve neden göstermediğini buradan görmenin yolu yok.
        // Sayfanın resmi zaten elimizde; onun bir parçasını büyütüp
        // çizmek hem her sürümde aynı çalışıyor hem de yerini ve boyunu
        // biz seçiyoruz.
        val page = bitmap
        if (page != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Parmağın yeri çizim sırasında okunuyor, bileşen kurulurken
                // değil: yoksa parmağın her kıpırdayışı yerleşimi yeniden
                // hesaplatırdı, oysa değişen tek şey çizim.
                if (!lens.isSpecified) return@Canvas
                val boxWidth = this.size.width
                val boxHeight = this.size.height
                if (boxWidth <= 0f || boxHeight <= 0f) return@Canvas

                val glassWidth = MAGNIFIER_WIDTH.toPx().coerceAtMost(boxWidth)
                val glassHeight = MAGNIFIER_HEIGHT.toPx()

                // Yatayda sayfanın dışına taşmıyor.
                val centerX = lens.x.coerceIn(
                    glassWidth / 2f,
                    (boxWidth - glassWidth / 2f).coerceAtLeast(glassWidth / 2f),
                )
                // Cam **her zaman** parmağın üstünde. Sayfanın tepesinde
                // yer kalmadığında sayfanın dışına taşıyor: dıştaki kutu
                // kırpmadığı için orası çizilebiliyor. Parmağın altına
                // inmek seçtiğin yeri elinle kapatmak demekti.
                val left = centerX - glassWidth / 2f
                val top = lens.y - MAGNIFIER_LIFT.toPx() - glassHeight / 2f

                // Kaynak: parmağın çevresinde, büyütme oranınca küçük bir
                // alan. Önce kutu pikselinde hesaplanıyor, çünkü seçim
                // şeritleri de aynı çerçeveye göre çizilecek.
                val windowWidth = glassWidth / MAGNIFIER_ZOOM
                val windowHeight = glassHeight / MAGNIFIER_ZOOM
                val windowLeft = (lens.x - windowWidth / 2f)
                    .coerceIn(0f, (boxWidth - windowWidth).coerceAtLeast(0f))
                val windowTop = (lens.y - windowHeight / 2f)
                    .coerceIn(0f, (boxHeight - windowHeight).coerceAtLeast(0f))

                val scaleX = page.width / boxWidth
                val scaleY = page.height / boxHeight

                val corner = CornerRadius(glassHeight / 2f)
                val frame = Rect(Offset(left, top), Size(glassWidth, glassHeight))
                val shape = Path().apply { addRoundRect(RoundRect(frame, corner)) }

                clipPath(shape) {
                    // Sayfa saydam gelirse camın arkası boş kalmasın.
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(left, top),
                        size = Size(glassWidth, glassHeight),
                    )
                    drawImage(
                        image = page,
                        srcOffset = IntOffset(
                            (windowLeft * scaleX).roundToInt(),
                            (windowTop * scaleY).roundToInt(),
                        ),
                        srcSize = IntSize(
                            (windowWidth * scaleX).roundToInt().coerceAtLeast(1),
                            (windowHeight * scaleY).roundToInt().coerceAtLeast(1),
                        ),
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(
                            glassWidth.roundToInt().coerceAtLeast(1),
                            glassHeight.roundToInt().coerceAtLeast(1),
                        ),
                    )

                    // Seçim camın içinde de görünüyor. Büyütecin işe
                    // yaraması için neyin seçildiğini göstermesi gerekiyor;
                    // yalnız sayfayı büyütmek "nereye bastım" sorusuna
                    // cevap veriyor ama "neyi seçtim" sorusuna vermiyor.
                    selecting?.let { drag ->
                        selectionBands(
                            lines = lines,
                            startX = drag.start.x,
                            startY = drag.start.y,
                            endX = drag.end.x,
                            endY = drag.end.y,
                            edges = textEdges,
                        ).forEach { band ->
                            val bandLeft = (band.left - crop.left) / crop.width * boxWidth
                            val bandRight = (band.right - crop.left) / crop.width * boxWidth
                            val bandTop = (band.top - crop.top) / crop.height * boxHeight
                            val bandBottom = (band.bottom - crop.top) / crop.height * boxHeight
                            drawRect(
                                color = selectionTint.copy(alpha = 0.3f),
                                topLeft = Offset(
                                    (bandLeft - windowLeft) * MAGNIFIER_ZOOM + left,
                                    (bandTop - windowTop) * MAGNIFIER_ZOOM + top,
                                ),
                                // Parmak daha kıpırdamadıysa şerit sıfır
                                // enli oluyor; camda da bir iz kalsın.
                                size = Size(
                                    ((bandRight - bandLeft) * MAGNIFIER_ZOOM)
                                        .coerceAtLeast(8f),
                                    ((bandBottom - bandTop) * MAGNIFIER_ZOOM)
                                        .coerceAtLeast(8f),
                                ),
                            )
                        }
                    }
                }
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.2f),
                    topLeft = Offset(left, top),
                    size = Size(glassWidth, glassHeight),
                    cornerRadius = corner,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
    }
}

/**
 * İşaret rengi; kitaptaki kalemlerle aynı kaynaktan. PDF sayfası tema ne
 * olursa olsun beyaz kâğıt olarak çiziliyor, o yüzden hep açık sayfa tonu.
 */
private fun markPaint(color: HighlightColor): Color = MerkezHighlight.mark(color, darkPage = false)

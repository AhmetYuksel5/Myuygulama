package com.ahmety.uygulama.feature.reader

import android.content.Context
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.OpenAiClient
import com.ahmety.uygulama.core.ai.WorkBriefStore
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.database.repository.VocabProgressRepository
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.HighlightableParagraph
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.rememberReadingSelection
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.selectionHandles
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.LoadingState
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezReadingType
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.PendingHighlight
import com.ahmety.uygulama.core.designsystem.ReaderBarButton
import com.ahmety.uygulama.core.designsystem.ReaderBottomBar
import com.ahmety.uygulama.core.designsystem.ReaderChrome
import com.ahmety.uygulama.core.designsystem.ReaderDisplayDialog
import com.ahmety.uygulama.core.designsystem.ReaderPrefs
import com.ahmety.uygulama.core.designsystem.ReaderThemeProvider
import com.ahmety.uygulama.core.designsystem.ReaderTopBar
import com.ahmety.uygulama.core.designsystem.SelectionPreview
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.lookup.SelectionDialogs
import com.ahmety.uygulama.core.lookup.SelectionLookup
import com.ahmety.uygulama.core.lookup.TextLanguage
import com.ahmety.uygulama.core.model.Entry
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import javax.inject.Inject

data class SaveArticleUiState(
    val saving: Boolean = false,
    /** Kayıt olmadıysa nedeni. */
    val failure: SaveArticleResult.Failed? = null,
    val savedEntryId: Long? = null,
)

@HiltViewModel
class SaveArticleViewModel @Inject constructor(
    private val readerRepository: ReaderRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SaveArticleUiState())
    val uiState: StateFlow<SaveArticleUiState> = _uiState.asStateFlow()

    /**
     * Pencere kayıt sürerken kapatıldıysa sonucun gideceği yer. Pencere
     * gitmiş olsa da iş yarıda bırakılmıyor: kullanıcı beklemek istemedi,
     * vazgeçmek istemedi.
     */
    private var detached: Pair<(Long) -> Unit, (String) -> Unit>? = null

    fun save(url: String) {
        if (_uiState.value.saving) return
        _uiState.value = SaveArticleUiState(saving = true)
        viewModelScope.launch {
            // İndirme yarıda kesilmesin: pencere kapanınca da sürüyor.
            val result = withContext(NonCancellable) { readerRepository.saveFromUrl(url) }
            val background = detached
            detached = null
            when (result) {
                is SaveArticleResult.Saved -> if (background != null) {
                    _uiState.value = SaveArticleUiState()
                    background.first(result.entryId)
                } else {
                    _uiState.value = SaveArticleUiState(savedEntryId = result.entryId)
                }

                is SaveArticleResult.Failed -> if (background != null) {
                    _uiState.value = SaveArticleUiState()
                    background.second(result.message)
                } else {
                    _uiState.value = SaveArticleUiState(failure = result)
                }
            }
        }
    }

    /** Pencere kapandı ama kayıt sürüyor; sonuç bildirimle gelecek. */
    fun continueInBackground(onSaved: (Long) -> Unit, onFailed: (String) -> Unit) {
        if (_uiState.value.saving) {
            detached = onSaved to onFailed
        } else {
            reset()
        }
    }

    /** Pencere yeniden açıldı: sonucu yeniden pencere gösterir. */
    fun attach() {
        detached = null
        if (!_uiState.value.saving) reset()
    }

    /** Panodaki metinden sayfa adresi; yoksa null. */
    fun findUrl(text: String): String? = readerRepository.findUrl(text)

    fun reset() {
        _uiState.value = SaveArticleUiState()
    }
}

/** Metin çıkmadıysa gerekçe teknik ve uzun; ekranda kısa hâli duruyor. */
private val SaveArticleResult.Failed.message: String
    get() = if (noText) "Bu sayfa okunamadı" else reason

/** URL yapıştırıp makale kaydetme penceresi. */
@Composable
fun SaveArticleDialog(
    onDismiss: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: SaveArticleViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var url by remember { mutableStateOf("") }
    val snackbar = rememberMerkezSnackbar()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    // Panoda bir adres varsa hazır gelsin: makale çoğu zaman tarayıcıdan
    // "bağlantıyı kopyala" ile geliyor ve yapıştırmak ayrı bir adımdı.
    LaunchedEffect(Unit) {
        viewModel.attach()
        val copied = runCatching { clipboard.getText()?.text }.getOrNull()
        copied?.let(viewModel::findUrl)?.let { if (url.isBlank()) url = it }
    }

    LaunchedEffect(state.savedEntryId) {
        state.savedEntryId?.let {
            viewModel.reset()
            onSaved(it)
        }
    }

    // 'Vazgeç' kayıt sürerken de çalışıyor: pencere kapanır, iş sürer ve
    // bitince bildirim gelir. Eskiden kayıt bitene kadar pencereden
    // çıkmanın yolu yoktu.
    val dismiss = {
        if (state.saving) {
            viewModel.continueInBackground(
                onSaved = { id ->
                    snackbar.show("Pocket'a kaydedildi", actionLabel = "Aç", onAction = { onSaved(id) })
                },
                onFailed = { snackbar.show(it) },
            )
        } else {
            viewModel.reset()
        }
        onDismiss()
    }
    val canSave = url.isNotBlank() && !state.saving
    val save = { if (canSave) viewModel.save(url.trim()) }

    MerkezConfirmDialog(
        title = "Makale kaydet",
        confirmLabel = "Kaydet",
        onConfirm = { save() },
        onDismiss = dismiss,
        confirmEnabled = canSave,
    ) {
        MerkezTextField(
            value = url,
            onValueChange = { url = it },
            label = "Sayfa adresi",
            placeholder = "https://…",
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            onImeAction = { save() },
            pasteButton = true,
        )
        if (state.saving) {
            InlineProgress("Sayfa indiriliyor…")
        }
        state.failure?.let { failure ->
            ErrorState(
                message = failure.message,
                detail = failure.reason.takeIf { failure.noText },
                inline = true,
            )
        }
    }
}

@HiltViewModel
class ArticleViewModel @Inject constructor(
    private val entryRepository: EntryRepository,
    private val readerRepository: ReaderRepository,
    private val progressStore: VocabProgressRepository,
    openAi: OpenAiClient,
    briefs: WorkBriefStore,
) : ViewModel() {

    private val _entry = MutableStateFlow<Entry?>(null)
    val entry: StateFlow<Entry?> = _entry.asStateFlow()

    /**
     * Kayıt arandı mı. Makale silinmişse [entry] null kalıyor; bu olmadan
     * yükleniyor ile bulunamadı ayırt edilemiyordu ve ekran boş kalıyordu.
     */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /**
     * Seçim kutusunun arkası: karşılık, soru, kart. E-kitapla aynı
     * modülden — Pocket bir süre kalemlerden ibaret bir kutuyla kaldı,
     * çünkü kutu her okuyucuda ayrı kurulmuştu.
     */
    val words = SelectionLookup(openAi, briefs, viewModelScope) { _entry.value?.title.orEmpty() }

    /** Bu sayfada işaretli kelime/öbek (küçük harf) -> renk. */
    private val _colors = MutableStateFlow<Map<String, HighlightColor>>(emptyMap())
    val colors: StateFlow<Map<String, HighlightColor>> = _colors.asStateFlow()

    /** İşaretlerin kayıtlı yerleri (anahtar -> ham yerler); yeri olmayan işaret yok. */
    private val _places = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val places: StateFlow<Map<String, List<String>>> = _places.asStateFlow()

    /** Yazının başındaki görsel; kaydederken indirilmişse. */
    private val _cover = MutableStateFlow<ImageBitmap?>(null)
    val cover: StateFlow<ImageBitmap?> = _cover.asStateFlow()

    private var articleId: Long = 0L

    fun load(id: Long) {
        articleId = id
        viewModelScope.launch {
            val loadedEntry = entryRepository.getById(id)
            // Türkçe yazıda karşılık sorulmuyor. Makalenin ayrı bir kaydı
            // yok; metin zaten bellekte ve ilk birkaç bin harfe bakmak
            // açılış başına bir kez, seçim başına değil.
            words.autoGloss = !TextLanguage.looksTurkish(loadedEntry?.body.orEmpty())
            // Kapak yazıdan önce hazır olmalı: kaldığın yer kapakla ölçülmüş,
            // kapaksız listede daha aşağıya denk geliyordu. Dosyadan okuma ana
            // iş parçacığında yapılmıyor, kaydırmayı takıyor.
            _cover.value = withContext(Dispatchers.IO) {
                runCatching {
                    readerRepository.previewImage(id)
                        ?.let { BitmapFactory.decodeFile(it.absolutePath) }
                        ?.asImageBitmap()
                }.getOrNull()
            }
            _entry.value = loadedEntry
            _loaded.value = true
            refresh()
        }
    }

    /**
     * Kelimeyi işaretler ya da rengini değiştirir.
     *
     * Kitaptaki işaretlemeyle aynı davranış: aynı kelime başka bir
     * cümlede de işaretlenirse o cümle de saklanıyor, çünkü bir kelimenin
     * birden çok anlamı olabiliyor.
     */
    fun highlight(word: String, contextSentence: String, color: HighlightColor, place: String? = null) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val marks = marks()
            // Boyamayla aynı eşleştirme kuralı: boyalı görünen işaret burada da bulunsun.
            val existing = marks.findHighlight(trimmed) { it.title }
            val base = HighlightRef.encode(HighlightRef.KIND_ARTICLE, articleId, color)
            val sentence = contextSentence.trim()

            if (existing == null) {
                entryRepository.createEntry(
                    type = EntryType.HIGHLIGHT,
                    title = trimmed,
                    body = sentence,
                    source = HighlightRef.withPlaces(base, listOfNotNull(place)),
                )
            } else {
                // Kitaptakiyle aynı kural: renk yer başına (ikinci geçişi başka
                // renge boyamak ilkini değiştirmiyor), yeri olmayan eski kayıt
                // eskisi gibi her yerde.
                val source = HighlightRef.sourceAfterMarking(
                    existing.source?.takeIf { HighlightRef.color(it) != null } ?: base,
                    place,
                    color,
                )
                if (source != existing.source) {
                    entryRepository.updateSource(existing.id, source)
                }
                val known = existing.body.lineSequence().map { it.trim() }.toSet()
                if (sentence.isNotBlank() && sentence !in known) {
                    val merged = listOf(existing.body, sentence)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    entryRepository.updateEntry(existing.id, existing.title, merged)
                }
            }
            refresh()
        }
    }

    /** Birden çok yerde işaretli kayıtta yalnız [place] gidiyor; yoksa kayıt silinir. */
    fun removeHighlight(word: String, place: String? = null) {
        val trimmed = word.trim()
        viewModelScope.launch {
            val existing = marks().findHighlight(trimmed) { it.title }
            if (existing != null) {
                // Kayıtlı yerlerde olmayan bir yer (aynı kelimenin işaretsiz
                // geçişi) hiçbir şeyi silmiyor.
                when (val next = HighlightRef.sourceAfterRemoving(existing.source, place)) {
                    null -> {
                        entryRepository.deleteEntry(existing.id)
                        forgetIfUnmarked(existing)
                    }
                    existing.source -> Unit
                    else -> entryRepository.updateSource(existing.id, next)
                }
            }
            refresh()
        }
    }

    /**
     * Silinen işaretin tekrar satırı da gidiyor (kitaptakiyle aynı kural);
     * kalırsa kelime yeniden işaretlenince eski "öğrendim" damgasıyla geliyor
     * ve destede görünmüyor. Aynı kelime başka yerde işaretliyse kart sürüyor.
     */
    private suspend fun forgetIfUnmarked(removed: Entry) {
        fun studied(entry: Entry) = HighlightRef.color(entry.source) in HighlightRef.STUDIED_COLORS
        if (!studied(removed)) return
        val key = highlightKey(removed.title)
        val alive = entryRepository.listByType(EntryType.HIGHLIGHT)
            .any { studied(it) && highlightKey(it.title) == key }
        if (!alive) progressStore.forget(removed.title)
    }

    /**
     * Makaleyi siler. Kapak resmi de gidiyor; yoksa dosyalar birikiyor
     * (Okuma listesindeki silmeyle aynı).
     */
    fun delete(onDone: () -> Unit) {
        val id = articleId
        viewModelScope.launch {
            entryRepository.deleteEntry(id)
            readerRepository.deletePreview(id)
            onDone()
        }
    }

    /** Bu sayfaya ait işaretleme kayıtları. */
    private suspend fun marks(): List<Entry> = entryRepository
        .listByType(EntryType.HIGHLIGHT)
        .filter {
            HighlightRef.kind(it.source) == HighlightRef.KIND_ARTICLE &&
                HighlightRef.sourceId(it.source) == articleId
        }

    private suspend fun refresh() {
        val all = marks()
        _places.value = all
            .mapNotNull { entry ->
                HighlightRef.places(entry.source).takeIf { it.isNotEmpty() }?.let { highlightKey(entry.title) to it }
            }
            .toMap()
        _colors.value = all
            .mapNotNull { entry ->
                val color = HighlightRef.color(entry.source) ?: return@mapNotNull null
                // Katlama uzunluğu koruyor: "İ" içeren işaret de boyansın.
                highlightKey(entry.title) to color
            }
            .toMap()
    }
}

/**
 * Kaydedilmiş sayfanın okuma ekranı: sakin tipografi, dikkat dağıtan yok.
 *
 * İşaretleme kitaptakiyle aynı: çift dokunuş kelimeyi, üçüncü dokunuş
 * cümleyi, uzun basıp sürüklemek araya giren her şeyi seçiyor. Eskiden
 * paragrafa uzun basınca paragrafın tamamı alıntılanıyordu; iki okuma
 * ekranının birbirine benzememesi için bir sebep yok.
 *
 * Ekran sürükleyici: alt sekme çubuğu yok, çubuklar dokununca açılıp
 * kapanıyor, durum çubuğunun arkası okuma temasıyla boyanıyor.
 */
@OptIn(FlowPreview::class)
@Composable
fun ArticleRoute(
    entryId: Long,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ArticleViewModel = hiltViewModel(),
) {
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val colors by viewModel.colors.collectAsStateWithLifecycle()
    val cover by viewModel.cover.collectAsStateWithLifecycle()
    LaunchedEffect(entryId) { viewModel.load(entryId) }

    var pending by remember { mutableStateOf<PendingHighlight?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }

    // Kitap okuyucusuyla aynı tercihler. İki okuma ekranının ayrı
    // davranması için bir sebep yoktu; makale tarafında hiç ayar yoktu.
    val context = LocalContext.current
    val prefs = remember { ReaderPrefs(context) }
    val memory = remember { ArticleMemory(context) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var fontSize by remember { mutableStateOf(prefs.fontSizeSp) }
    var marginDp by remember { mutableStateOf(prefs.marginDp) }
    var showDisplay by remember { mutableStateOf(false) }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Kutudaki seçimin makaledeki yeri; işaret kaydedilince yalnız orada boyanıyor.
    var pendingPlace by remember { mutableStateOf<String?>(null) }
    val places by viewModel.places.collectAsStateWithLifecycle()
    val articlePlaces = remember(places) { placesInChapter(places, 0) }
    val articlePlaceColors = remember(places) { placeColorsInChapter(places, 0) }

    val listState = rememberLazyListState()

    // Kaldığın yer makale başına saklanıyor: uzun bir yazıya dönünce
    // baştan aramak gerekmesin.
    var restored by remember(entryId) { mutableStateOf(false) }
    // Silinen makalenin yeri yeniden yazılmasın.
    var deleted by remember(entryId) { mutableStateOf(false) }
    LaunchedEffect(entry?.id) {
        if (entry == null || restored) return@LaunchedEffect
        memory.position(entryId)?.let { (index, offset) ->
            listState.scrollToItem(index, offset)
        }
        restored = true
    }
    LaunchedEffect(listState, restored) {
        if (!restored) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .debounce(400)
            .collect { (index, offset) -> if (!deleted) memory.savePosition(entryId, index, offset) }
    }
    // Bekleme yüzünden son kaydırma kaybolmasın: geri basınca hemen çıkılıyor
    // ve son yer henüz yazılmamış olabiliyor; ekrandan çıkarken bir kez daha.
    LifecycleStartEffect(entryId) {
        onStopOrDispose {
            if (restored && !deleted) {
                memory.savePosition(entryId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
    }

    val paragraphs = remember(entry?.body) { entry?.body?.split("\n\n").orEmpty() }
    // Makalenin tek seçimi: paragraflar arası seçim de buradan.
    val selection = rememberReadingSelection(paragraphs)
    val site = entry?.source?.let { siteOf(it) }

    ReaderThemeProvider(theme) {
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        ReaderChrome(
            visible = chromeVisible || entry == null,
            top = {
                ReaderTopBar(
                    title = entry?.let { it.title.ifBlank { site ?: "Adsız" } }.orEmpty(),
                    onBack = onBack,
                    actions = {
                        if (entry != null) {
                            Box {
                                MerkezIconButton(onClick = { menuOpen = true }, tip = "Diğer seçenekler") {
                                    Icon(MerkezIcons.MoreVert, contentDescription = "Diğer seçenekler")
                                }
                                ArticleMenu(
                                    expanded = menuOpen,
                                    hasSource = entry?.source != null,
                                    onDismiss = { menuOpen = false },
                                    onOpenOriginal = {
                                        menuOpen = false
                                        entry?.source?.let { openOriginal(context, it) }
                                    },
                                    onShare = {
                                        menuOpen = false
                                        entry?.let { shareArticle(context, it) }
                                    },
                                    onDelete = {
                                        menuOpen = false
                                        confirmDelete = true
                                    },
                                )
                            }
                        }
                    },
                )
            },
            bottom = {
                if (entry != null) {
                    val progress by remember(listState) {
                        derivedStateOf {
                            val total = listState.layoutInfo.totalItemsCount
                            when {
                                total == 0 -> 0f
                                !listState.canScrollForward -> 1f
                                else -> listState.firstVisibleItemIndex.toFloat() / total
                            }
                        }
                    }
                    val percent = MerkezFormat.percent((progress * 100).roundToInt())
                    ReaderBottomBar(
                        progress = progress,
                        positionText = if (colors.isEmpty()) {
                            percent
                        } else {
                            "$percent · ${MerkezFormat.count(colors.size, "işaret")}"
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
            val article = entry
            when {
                article == null && !loaded -> LoadingState(
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentHeight(),
                )

                article == null -> ErrorState(
                    message = "Makale bulunamadı",
                    actionLabel = "Geri dön",
                    onAction = onBack,
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentHeight(),
                )

                // Geniş ekranda (yatay, tablet) satır sayfa boyunca uzayınca
                // göz satır başını kaybediyor; metin ortada okunur genişlikte.
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .widthIn(max = MaxReadingWidth)
                            .fillMaxSize()
                            .selectionHandles(selection),
                        // Üstte ve altta çubukların boyu kadar boşluk: başlık
                        // ve son satır açık çubukların arkasında kalmasın.
                        contentPadding = PaddingValues(
                            start = marginDp.dp,
                            end = marginDp.dp,
                            top = MerkezSizes.rowOneLine + MerkezSpacing.sm,
                            bottom = MerkezSizes.readerBar + navBottom + MerkezSpacing.md,
                        ),
                        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
                    ) {
                        item(key = "baslik") {
                            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                                // Sayfanın kendi kapak görseli. Süs olsun diye
                                // duruyor: yazının hangi yazı olduğunu bir
                                // bakışta hatırlatıyor.
                                cover?.let { image ->
                                    Image(
                                        bitmap = image,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(MaterialTheme.shapes.medium),
                                    )
                                }
                                Text(
                                    text = article.title.ifBlank { "Adsız" },
                                    style = MerkezReadingType.title,
                                    color = if (article.title.isBlank()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                site?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        items(paragraphs.size) { index ->
                            HighlightableParagraph(
                                index = index,
                                selection = selection,
                                colors = colors,
                                places = articlePlaces,
                                placeColors = articlePlaceColors,
                                textColor = theme.text,
                                fontSizeSp = fontSize,
                                // Metne tek dokunuş çubukları açıp kapatıyor.
                                onZoneTap = { chromeVisible = !chromeVisible },
                                onSelection = { text, sentence ->
                                    pending = PendingHighlight(text, sentence)
                                    pendingPlace = selection.lastPlace?.let { encodePlace(0, it) }
                                },
                                onPreview = { preview = it },
                            )
                        }
                    }

                    preview?.let { text ->
                        SelectionPreview(
                            text = text,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = MerkezSpacing.lg)
                                .padding(
                                    top = if (chromeVisible) {
                                        MerkezSizes.rowOneLine + MerkezSpacing.sm
                                    } else {
                                        MerkezSpacing.sm
                                    },
                                ),
                        )
                    }
                }
            }
        }

        if (showDisplay) {
            ReaderDisplayDialog(
                theme = theme,
                fontSizeSp = fontSize,
                marginDp = marginDp,
                onTheme = { theme = it; prefs.theme = it },
                onFontSize = { fontSize = it; prefs.fontSizeSp = it },
                onMargin = { marginDp = it; prefs.marginDp = it },
                onDismiss = { showDisplay = false },
            )
        }

        if (confirmDelete) {
            MerkezConfirmDialog(
                title = "Makale silinsin mi?",
                text = "Makale ve kapak resmi bu telefondan silinir.",
                confirmLabel = "Sil",
                destructive = true,
                onConfirm = {
                    confirmDelete = false
                    deleted = true
                    memory.forget(entryId)
                    viewModel.delete(onBack)
                },
                onDismiss = { confirmDelete = false },
            )
        }

        // Okuma temasının içinde: seçim kutusu ve kart da onu giyiyor.
        SelectionDialogs(
            request = pending,
            // Yalnız seçilen yer işaretliyse: aynı kelimenin işaretsiz ikinci
            // geçişi kutuda ilkinin rengiyle görünmesin.
            current = pending?.let { markForPlace(colors, places, it.word, pendingPlace, HighlightRef::placeColor) },
            lookup = viewModel.words,
            onPick = { color, keepContext ->
                pending?.let { request ->
                    viewModel.highlight(
                        place = pendingPlace,
                        word = request.word,
                        contextSentence = if (keepContext) request.sentence else "",
                        color = color,
                    )
                }
                pending = null
            },
            onRemove = {
                pending?.let { viewModel.removeHighlight(it.word, pendingPlace) }
                pending = null
            },
            onDismiss = { pending = null },
        )
    }
}

/** Üç eylem: menü kuralına göre simgeli açılır liste. */
@Composable
private fun ArticleMenu(
    expanded: Boolean,
    hasSource: Boolean,
    onDismiss: () -> Unit,
    onOpenOriginal: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (hasSource) {
            DropdownMenuItem(
                text = { Text("Orijinali aç") },
                leadingIcon = { Icon(MerkezIcons.OpenExternal, contentDescription = null) },
                onClick = onOpenOriginal,
            )
        }
        DropdownMenuItem(
            text = { Text("Paylaş") },
            leadingIcon = { Icon(MerkezIcons.Share, contentDescription = null) },
            onClick = onShare,
        )
        // Silme en sonda ve hata renginde.
        DropdownMenuItem(
            text = { Text("Sil", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(MerkezIcons.Trash, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            onClick = onDelete,
        )
    }
}

/** Adresin site kısmı: "https://www.ornek.com/yazi" → "ornek.com". */
private fun siteOf(url: String): String =
    url.substringAfter("://").substringBefore('/').removePrefix("www.")

/** Sayfanın kendisini tarayıcıda açar; açacak uygulama yoksa sessizce geçer. */
private fun openOriginal(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Başlık ve adres paylaşılır; metnin tamamı değil, yazı başkasının. */
private fun shareArticle(context: Context, article: Entry) {
    val text = listOfNotNull(article.title.takeIf { it.isNotBlank() }, article.source)
        .joinToString("\n")
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, article.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * Makale ekranının küçük hafızası: kaldığın yer.
 * Okuma tercihleri ([ReaderPrefs]) kitapla ortak; bunlar yalnız makaleye ait.
 */
private class ArticleMemory(context: Context) {
    private val prefs = context.getSharedPreferences("makale_okuyucu", Context.MODE_PRIVATE)

    /** Liste öğesi sırası ve kaydırma payı; hiç okunmadıysa null. */
    fun position(id: Long): Pair<Int, Int>? {
        val raw = prefs.getString("$KEY_POSITION$id", null) ?: return null
        val index = raw.substringBefore(':').toIntOrNull() ?: return null
        val offset = raw.substringAfter(':', "0").toIntOrNull() ?: 0
        return index to offset
    }

    fun savePosition(id: Long, index: Int, offset: Int) {
        prefs.edit().putString("$KEY_POSITION$id", "$index:$offset").apply()
    }

    /** Makale silinince yeri de gider; yoksa anahtarlar birikiyor. */
    fun forget(id: Long) {
        prefs.edit().remove("$KEY_POSITION$id").apply()
    }

    private companion object {
        const val KEY_POSITION = "konum_"
    }
}

/** Okuyucu sütununun en geniş hâli; kenar boşlukları bunun içinde. */
private val MaxReadingWidth = 680.dp

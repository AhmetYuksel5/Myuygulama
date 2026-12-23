package com.ahmety.uygulama.feature.vocab

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.LoadingState
import com.ahmety.uygulama.core.designsystem.MerkezScreenColumn
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.merkezColors
import com.ahmety.uygulama.core.designsystem.rememberHostSnackbar
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.model.VocabSource
import com.ahmety.uygulama.core.model.VocabWord

/**
 * Kelimeler sekmesi: başlık, kip çipleri, deste ya da liste ve bütün
 * pencereler. Pencerelerin içi VocabSheets.kt'de, deste VocabDeck.kt'de,
 * liste VocabList.kt'de; burada yalnız hangi pencerenin açık olduğu
 * tutuluyor ki hepsi tek bir yerden yönetilsin.
 */
@Composable
fun VocabRoute(
    modifier: Modifier = Modifier,
    onOpenAiKeys: () -> Unit = {},
    viewModel: VocabViewModel = hiltViewModel(),
    wordListViewModel: WordListImportViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val threshold by viewModel.swipeThreshold.collectAsStateWithLifecycle()
    val importState by wordListViewModel.state.collectAsStateWithLifecycle()
    // Dosya türü serbest: .csv cihazdan cihaza farklı türlerle geliyor ve
    // daraltmak kendi dosyanı seçememene yol açıyor.
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(wordListViewModel::load) }
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val dailyNew by viewModel.dailyNew.collectAsStateWithLifecycle()
    val enrichingWords by viewModel.enriching.collectAsStateWithLifecycle()
    val imagingWord by viewModel.imaging.collectAsStateWithLifecycle()
    val imageTurn by viewModel.imageTurn.collectAsStateWithLifecycle()
    val aiMessage by viewModel.aiMessage.collectAsStateWithLifecycle()
    val question by viewModel.question.collectAsStateWithLifecycle()
    // remember ile sarmıyoruz: anahtar Ayarlar'dan yeni girildiyse bu ekrana
    // dönüldüğünde düğmenin hemen görünmesi gerekiyor.
    val aiReady = viewModel.aiConfigured
    val snackbar = rememberMerkezSnackbar()
    val cardHost = remember { SnackbarHostState() }
    val cardSnackbar = rememberHostSnackbar(cardHost)
    val openKeys by rememberUpdatedState(onOpenAiKeys)

    var showSettings by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    // Kart destesi mi, tam liste mi. Liste "hepsini bir arada gör" için;
    // kart çalışmak için.
    var listView by rememberSaveable { mutableStateOf(false) }
    // Arama burada duruyor: toplu silme de yalnız ekranda görünenleri silmeli.
    var query by rememberSaveable { mutableStateOf("") }
    val listed = remember(state.list, query) { matching(state.list, query) }
    var menuWord by remember { mutableStateOf<VocabWord?>(null) }
    // Listeden açılan kart. Destedekinden farkı: karar verilmiyor, sadece
    // bakılıyor.
    var cardWord by remember { mutableStateOf<VocabWord?>(null) }
    var editWord by remember { mutableStateOf<VocabWord?>(null) }
    var deleteWord by remember { mutableStateOf<VocabWord?>(null) }
    var confirmPurge by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val openAdd = {
        wordListViewModel.clearMessage()
        showAdd = true
    }

    // Karar bildirimi geri alınabilir: yanlış yöne kaydırılan kart tek
    // dokunuşla geri geliyor. Toast geri alma düğmesi taşıyamıyordu.
    LaunchedEffect(viewModel) {
        viewModel.notices.collect { notice ->
            snackbar.showUndo(notice.message, onUndo = viewModel::undoLastDecision)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbar.show(it) }
    }
    // Kapanan kartın bildirimi beklemede kalıyor, sonra açılan başka kartın üstünde çıkıyordu.
    val cardShown = cardWord != null
    LaunchedEffect(cardShown) {
        if (!cardShown) cardHost.currentSnackbarData?.dismiss()
    }
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.refreshWidget() }
    }

    // Yapay zekâ hataları eskiden kartın altında kırmızı bir satırdı ve
    // dokununca kayboluyordu; çoğu zaman anahtar sorunuydu ve çözüm başka
    // sayfadaydı. Snackbar doğrudan oraya götürüyor.
    LaunchedEffect(aiMessage) {
        val message = aiMessage ?: return@LaunchedEffect
        // Düğme yalnız anahtar sorununda: bağlantı ya da sunucu hatasını
        // Anahtarlar sayfası çözmüyor, oraya götürmek yanıltıcıydı.
        val keyProblem = message == AI_KEY_MISSING ||
            message.contains("anahtarı girilmemiş") ||
            message.startsWith("Anahtar reddedildi")
        // Kart penceresi ekranın üstünde; ileti altta kalınca hiç görünmüyordu.
        val target = if (cardWord != null) cardSnackbar else snackbar
        target.show(
            message = message,
            actionLabel = when {
                message == AI_KEY_MISSING -> "Anahtar ekle"
                keyProblem -> "Ayarlar"
                else -> null
            },
            onAction = if (keyProblem) ({ openKeys() }) else null,
        )
        viewModel.clearAiMessage()
    }

    // Deste kartı açıkken (anlam yüzü) alt başlık ve kip seçicileri
    // gizleniyor; açık yüz bütün yüksekliği kullanabilsin.
    var cardOpen by remember { mutableStateOf(false) }
    val focus = cardOpen && !listView

    MerkezScreenColumn(
        title = "Kelimeler",
        subtitle = if (focus) null else vocabSubtitle(state),
        onTitleClick = { showFilter = true },
        modifier = modifier,
        scrollable = false,
        // Liste satırları kenara kadar uzanıyor (dalga tam genişlikte);
        // kenar boşluğunu her bölüm kendisi veriyor.
        gutter = false,
        actions = {
            VocabActions(
                filterActive = !state.filter.isDefault,
                listView = listView,
                canPurge = listed.isNotEmpty(),
                onFilter = { showFilter = true },
                onToggleView = { listView = !listView },
                onAdd = openAdd,
                onSettings = { showSettings = true },
                onPurge = { confirmPurge = true },
            )
        },
    ) {
        androidx.compose.animation.AnimatedVisibility(visible = !focus) {
            // Mavi/kırmızı seçimi süzgece girmeden (kullanıcı 2026-12-10):
            // kip çiplerinin solunda iki renkli nokta.
            androidx.compose.foundation.layout.Row(
                // Dokunma alanı noktadan geniş; nokta başlığın hizasına yakın kalsın.
                modifier = Modifier.padding(start = MerkezSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PenDots(pen = state.filter.pen, onPen = viewModel::setPen)
                ModeChips(
                    state = state,
                    onMode = viewModel::setMode,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = MerkezSpacing.xs, end = MerkezSpacing.gutter),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            // Boş durum ve yükleniyor göstergesi ortada dursun; deste ve
            // liste zaten bütün alanı dolduruyor.
            contentAlignment = Alignment.Center,
        ) {
            when {
                !state.loaded -> LoadingState()
                listView -> WordList(
                    state = state,
                    rows = listed,
                    query = query,
                    onQueryChange = { query = it },
                    onSelect = { cardWord = it },
                    onMenu = { menuWord = it },
                    onResetFilter = viewModel::resetFilter,
                    onShowBothPens = { viewModel.setPen(VocabPen.BOTH) },
                )
                else -> VocabDeck(
                    state = state,
                    thresholdDp = threshold,
                    fontScale = fontScale,
                    aiReady = aiReady,
                    enrichingWords = enrichingWords,
                    imagingWord = imagingWord,
                    imageTurn = imageTurn,
                    viewModel = viewModel,
                    onMenu = { menuWord = it },
                    onAdd = openAdd,
                    onOpenAiKeys = onOpenAiKeys,
                    onRevealedChange = { cardOpen = it },
                )
            }
        }
    }

    if (showFilter) {
        FilterSheet(
            state = state,
            onPick = viewModel::setFilter,
            onPen = viewModel::setPen,
            onReset = viewModel::resetFilter,
            onDismiss = { showFilter = false },
        )
    }

    if (showAdd) {
        AddWordSheet(
            importState = importState,
            onPickFile = { filePicker.launch(arrayOf("*/*")) },
            onAdd = viewModel::addWord,
            onDismiss = { showAdd = false },
        )
    }

    if (confirmPurge) {
        PurgeDialog(
            state = state,
            count = listed.size,
            query = query.trim(),
            onConfirm = {
                confirmPurge = false
                viewModel.deleteListed(listed.map { it.word })
            },
            onDismiss = { confirmPurge = false },
        )
    }

    if (showSettings) {
        VocabSettingsSheet(
            threshold = threshold,
            onThresholdChange = viewModel::setSwipeThreshold,
            fontScale = fontScale,
            onFontScaleChange = viewModel::setFontScale,
            dailyNew = dailyNew,
            onDailyNewChange = viewModel::setDailyNew,
            levelOf = viewModel::levelOf,
            onLevelChange = viewModel::setLevel,
            onDismiss = { showSettings = false },
        )
    }

    question?.let { current ->
        QuestionSheet(
            state = current,
            onAsk = viewModel::ask,
            onSave = viewModel::saveAnswer,
            onDismiss = viewModel::closeQuestion,
        )
    }

    cardWord?.let { word ->
        // Listeden açılan kartta da anlamı getirebilmek gerekiyor: çoğu
        // kelimeye ilk kez orada bakıyorsun. Kelime güncel listeden
        // okunuyor ki yapay zekâ doldurunca kart da yenilensin.
        val fresh = state.list.firstOrNull { it.word.word == word.word }?.word ?: word
        WordCardDialog(
            word = fresh,
            snackbarHost = cardHost,
            fontScale = fontScale,
            image = wordImage(fresh.word, imageTurn, viewModel::imageOf),
            imaging = imagingWord == fresh.word,
            onGenerateImage = if (viewModel.imageConfigured) ({ viewModel.generateImage(fresh) }) else null,
            enriching = fresh.word in enrichingWords,
            onEnrich = if (aiReady) ({ viewModel.enrich(fresh) }) else null,
            onAsk = if (aiReady) ({ viewModel.openQuestion(fresh) }) else null,
            onMoreExamples = if (aiReady) ({ viewModel.addMoreExamples(fresh) }) else null,
            onOpenAiKeys = onOpenAiKeys,
            onEdit = { editWord = fresh },
            onMenu = { menuWord = fresh },
            onDismiss = { cardWord = null },
            levelLabel = viewModel.levelLabel(fresh),
            exampleHelp = viewModel.rememberExampleHelpers(),
        )
    }

    menuWord?.let { word ->
        WordMenuSheet(
            word = word,
            aiReady = aiReady,
            onEdit = { editWord = word },
            onTogglePen = { viewModel.setPassage(word, !word.isPassage) },
            onRefreshBrief = if (word.sourceName.isNotBlank()) {
                {
                    viewModel.forgetBrief(word)
                    viewModel.refresh(word)
                }
            } else {
                null
            },
            onRefresh = { viewModel.refresh(word) },
            onMoreExamples = { viewModel.addMoreExamples(word) },
            onDelete = { deleteWord = word },
            onDismiss = { menuWord = null },
        )
    }

    deleteWord?.let { word ->
        DeleteWordDialog(
            word = word,
            onConfirm = {
                deleteWord = null
                // Silinen kelimenin kartı açıksa kapansın; boş bir kart
                // ekranda kalmasın.
                if (cardWord?.word == word.word) cardWord = null
                viewModel.delete(word)
            },
            onDismiss = { deleteWord = null },
        )
    }

    editWord?.let { word ->
        WordEditDialog(
            word = word,
            onSave = { edited ->
                editWord = null
                if (cardWord?.word == word.word) cardWord = edited
                viewModel.saveEdit(original = word, edited = edited)
            },
            onDismiss = { editWord = null },
        )
    }
}

/** "4 tekrar · 10 yeni": yalnız bugünkü iş, yoksa satır da yok. Kapsam da yazılınca başlık kesiliyordu. */
private fun vocabSubtitle(state: VocabUiState): String? = listOfNotNull(
    "${state.dueReviews} tekrar".takeIf { state.dueReviews > 0 },
    "${state.dueNew} yeni".takeIf { state.dueNew > 0 },
).joinToString(" · ").ifEmpty { null }

/** Süzgeç varsayılandaysa (her kaynak, iki tür) başlıktaki süzgeç simgesinde nokta yok. */
internal val VocabFilter.isDefault: Boolean
    get() = source == null && sourceName.isBlank() && !orphan && pen == VocabPen.BOTH

/** Seçili kaynağın adı; toplu silme penceresinde yazıyor. */
internal fun scopeLabel(filter: VocabFilter): String = when {
    filter.sourceName.isNotBlank() -> filter.sourceName
    filter.orphan -> "Kaynağı silinmiş"
    filter.source != null -> filter.source!!.groupLabel()
    else -> "Tüm kelimeler"
}

/**
 * Kaynak grubunun süzgeçteki adı. Modeldeki etiketler ('Pocket'tan',
 * 'Kendim') eski sözlükten kalma ve başka modüller de onları okuyor;
 * görünen adlar burada, sözlüğe göre.
 */
internal fun VocabSource.groupLabel(): String = when (this) {
    VocabSource.BOOK -> "Kitaplar"
    VocabSource.SUBTITLE -> "Filmler"
    VocabSource.ARTICLE -> "Makaleler"
    VocabSource.MANUAL -> "Elle eklediklerim"
    VocabSource.LIST -> "Yüklenen listeler"
    VocabSource.SELECTION -> "Başka uygulamalardan"
}

/** Tek bir kelimenin nereden geldiği; eser adı yoksa liste satırında bu yazıyor. */
internal fun VocabSource.kindLabel(): String = when (this) {
    VocabSource.BOOK -> "Kitap"
    VocabSource.SUBTITLE -> "Film"
    VocabSource.ARTICLE -> "Makale"
    VocabSource.MANUAL -> "Elle eklendi"
    VocabSource.LIST -> "Liste"
    VocabSource.SELECTION -> "Başka uygulama"
}

/** Kalem rengi: mavi kelime, kırmızı ifade. Kırmızı hata renginden ayrı bir ton. */
@Composable
internal fun penColor(passage: Boolean): Color =
    if (passage) MaterialTheme.merkezColors.penPhrase else MaterialTheme.merkezColors.penWord

internal fun penLabel(passage: Boolean): String = if (passage) "İfade" else "Kelime"

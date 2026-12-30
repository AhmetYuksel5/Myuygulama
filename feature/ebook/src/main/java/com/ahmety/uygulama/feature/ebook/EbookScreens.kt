package com.ahmety.uygulama.feature.ebook

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.HighlightableParagraph
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.LoadingState
import com.ahmety.uygulama.core.designsystem.MerkezActionSheet
import com.ahmety.uygulama.core.designsystem.MerkezAlertDialog
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezCard
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezEmptyState
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezGlyphs
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezReadingType
import com.ahmety.uygulama.core.designsystem.MerkezProgressBar
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSegmented
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.MerkezTonalButton
import com.ahmety.uygulama.core.designsystem.MonogramTile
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
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsStepperRow
import com.ahmety.uygulama.core.designsystem.SheetAction
import com.ahmety.uygulama.core.designsystem.SheetSection
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.merkezColors
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.rememberReadingSelection
import com.ahmety.uygulama.core.designsystem.selectionHandles
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.core.lookup.SelectionDialogs
import com.ahmety.uygulama.core.model.HighlightRef
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** Kitaplık: raf, devam kartı, ekleme. */
@Composable
fun BookShelfRoute(
    onOpenBook: (id: Long, pdf: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSubtitles: () -> Unit = {},
    viewModel: BookShelfViewModel = hiltViewModel(),
) {
    val shelfUi by viewModel.shelf.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var shelf by rememberSaveable { mutableStateOf(Shelf.ALL) }
    val brief by viewModel.brief.collectAsStateWithLifecycle()
    val coverSearch by viewModel.coverSearch.collectAsStateWithLifecycle()
    val snackbar = rememberMerkezSnackbar()
    var addSheet by remember { mutableStateOf(false) }

    // Okuyucudan dönünce ilerleme değişmiş oluyor; kayıt listesi aynı
    // kaldığı için raf kendiliğinden yenilenmiyor.
    LaunchedEffect(Unit) { viewModel.reloadShelf() }

    // Belge seçici: EPUB'ların MIME türü cihazdan cihaza değiştiği için
    // her dosyayı seçtirip doğrulamayı ayrıştırıcıya bırakıyoruz.
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.import(uri) }

    // Kapağı değiştirilecek eser; görsel seçici tek olduğu için hangisi
    // için açıldığını burada tutuyoruz.
    var coverFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val target = coverFor
        coverFor = null
        if (uri != null && target != null) viewModel.setCover(target, uri)
    }

    val shelfContext = LocalContext.current

    LaunchedEffect(state.openBookId) {
        state.openBookId?.let {
            viewModel.consumeOpenRequest()
            onOpenBook(it, state.openBookIsPdf)
        }
    }

    // Bütün durum mesajları tek yoldan: eskiden rafın üstünde, dokununca
    // kapanan gri bir yazı olarak kalıyordu ve listeyi aşağı itiyordu.
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.show(it)
            viewModel.clearMessage()
        }
    }

    val open: (ShelfItem) -> Unit = { item ->
        viewModel.markOpened(item.entry.id)
        onOpenBook(item.entry.id, item.kind == ShelfKind.PDF)
    }
    // Eski 'EPUB yükle' düğmesi ekleme sürerken kapalıydı; görünüm modeli
    // ikinci dosyayı sessizce yok saydığı için seçici hiç açılmasın.
    val pickBook = { if (!state.importing) picker.launch(arrayOf("*/*")) }

    val items = shelfUi.items
    val empty = shelfUi.loaded && items.isEmpty()
    // Filmler de burada: altyazı da okunacak bir metin. Karışmasınlar
    // diye süzgeç, ikisi birden varken görünüyor.
    val films = items.count { it.kind == ShelfKind.FILM }
    val showFilter = films > 0 && films < items.size
    val active = if (showFilter) shelf else Shelf.ALL
    val shown = items.filter { item ->
        when (active) {
            Shelf.ALL -> true
            Shelf.BOOKS -> item.kind != ShelfKind.FILM
            Shelf.FILMS -> item.kind == ShelfKind.FILM
        }
    }

    // Üç eserden azında rafın kendisi zaten bir bakışlık; süzgeç seçiliyken
    // de listenin başında başka türden bir eser durmasın.
    val resume = shelfUi.resume.takeIf { active == Shelf.ALL && items.size >= RESUME_MIN_ITEMS }

    // Rafın iki kartı da aynı menüyü taşıyor: devam kartındaki eser aşağıda
    // yinelenmediği için silme ve kapak seçenekleri orada da olmalı.
    val card: @Composable (ShelfItem, Boolean, Modifier) -> Unit = { item, featured, cardModifier ->
        BookCard(
            modifier = cardModifier,
            item = item,
            featured = featured,
            searchingCover = item.entry.id in coverSearch,
            cover = viewModel::coverOf,
            coverVersion = viewModel.coverVersion,
            onOpen = { open(item) },
            onBrief = { viewModel.openBrief(item.entry) },
            onRefresh = if (item.canRefresh) {
                { viewModel.refresh(item.entry) }
            } else {
                null
            },
            onDelete = { withWords -> viewModel.delete(item.entry, withWords) },
            countWords = { viewModel.highlightCount(item.entry) },
            onRename = { title -> viewModel.rename(item.entry, title) },
            onPickCover = {
                coverFor = item.entry.id
                coverPicker.launch(arrayOf("image/*"))
            },
            // Kapağı olmayan kitap rafta tanınmıyor. Uygulamanın
            // içinden görsel indirmek yerine tarayıcıda arama
            // açılıyor: bulunan resmi telefona kaydedip "Galeriden
            // kapak seç" ile koyuyorsun.
            onSearchCover = {
                val what = if (item.kind == ShelfKind.FILM) "film afişi" else "kitap kapağı"
                val query = Uri.encode("${item.entry.title} $what")
                runCatching {
                    shelfContext.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.google.com/search?tbm=isch&q=$query"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
            onClearCover = { viewModel.clearCover(item.entry.id) },
            onFetchCover = { viewModel.fetchCover(item.entry) },
        )
    }

    MerkezScreen(
        title = "Kitaplık",
        modifier = modifier,
        floatingActionButton = {
            // Boş rafta ana eylem boş durumun kendi düğmesi; ikinci bir
            // 'Ekle' aynı işi iki yerde gösterirdi.
            if (!empty) {
                ExtendedFloatingActionButton(
                    onClick = { addSheet = true },
                    icon = { Icon(MerkezIcons.Add, contentDescription = null) },
                    text = { Text("Ekle") },
                )
            }
        },
    ) {
        if (state.importing) {
            item(key = "importing") {
                InlineProgress(
                    text = state.importingName?.let { "Ekleniyor: $it" } ?: "Ekleniyor…",
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(vertical = MerkezSpacing.xs),
                )
            }
        }

        // Raf hesaplanırken boş sayfa "kitap yok" gibi okunuyordu.
        if (!shelfUi.loaded) {
            item(key = "loading") { LoadingState() }
        }

        if (empty) {
            item(key = "empty") {
                MerkezEmptyState(
                    title = "Raf boş",
                    glyph = { MerkezGlyphs.Shelf() },
                    actionLabel = "Kitap ekle",
                    onAction = pickBook,
                    secondaryLabel = "Film ekle",
                    onSecondary = onOpenSubtitles,
                )
            }
        }

        resume?.let {
            // Anahtarda eser de var: kart başka esere geçince açık kalan silme ya
            // da ad penceresi yeni esere uygulanmasın.
            item(key = "resume-${it.entry.id}") {
                card(it, true, Modifier.animateItem().padding(bottom = MerkezSpacing.sm))
            }
        }

        if (showFilter) {
            item(key = "filter") {
                MerkezSegmented(
                    options = Shelf.entries.toList(),
                    selected = active,
                    onSelect = { shelf = it },
                    label = { it.label },
                    modifier = Modifier.padding(bottom = MerkezSpacing.sm),
                )
            }
        }

        items(shown.filter { it.entry.id != resume?.entry?.id }, key = { it.entry.id }) { item ->
            card(item, false, Modifier.animateItem().padding(bottom = MerkezSpacing.xs))
        }
    }

    if (addSheet) {
        MerkezActionSheet(
            onDismiss = { addSheet = false },
            title = "Ne eklensin?",
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction(
                            label = "Dosyadan kitap",
                            icon = MerkezIcons.Book,
                            onClick = pickBook,
                            supporting = if (state.importing) "Önceki dosya ekleniyor" else null,
                            enabled = !state.importing,
                        ),
                        SheetAction(
                            label = "Film altyazısı ara",
                            icon = MerkezIcons.Subtitle,
                            onClick = onOpenSubtitles,
                        ),
                    ),
                ),
            ),
        )
    }

    brief?.let { current ->
        BriefSheet(
            state = current,
            onGenerate = viewModel::generateBrief,
            onDismiss = viewModel::closeBrief,
        )
    }
}

/** Bundan az eserde 'Okumaya devam et' kartı çıkmıyor. */
private const val RESUME_MIN_ITEMS = 3

/** Kitaplık süzgeci. */
private enum class Shelf(val label: String) { ALL("Tümü"), BOOKS("Kitaplar"), FILMS("Filmler") }

/** Kartın üst satırı: türü her zaman söylüyor, kart boyları eşit kalsın. */
private fun ShelfKind.label(): String = when (this) {
    ShelfKind.BOOK -> "Kitap"
    ShelfKind.PDF -> "PDF"
    ShelfKind.FILM -> "Film"
}

/** Kaldığın yer: kitapta bölüm, filmde kısım, PDF'te sayfa. */
private fun ShelfItem.positionLabel(): String = when (kind) {
    ShelfKind.BOOK -> "Bölüm $position"
    ShelfKind.FILM -> "Kısım $position"
    ShelfKind.PDF -> "Sayfa $position"
}

/**
 * 'Okumaya devam et' kartı.
 *
 * Rafta en çok yapılan iş kaldığın kitaba dönmek; uzun bir rafta onu
 * aramak gerekmesin diye en üstte, büyük kapakla duruyor.
 */
@Composable
private fun ResumeCard(
    item: ShelfItem,
    coverVersion: Int,
    cover: (Long) -> File?,
    searchingCover: Boolean,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MerkezCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpen,
        contentPadding = PaddingValues(
            start = MerkezSpacing.md,
            top = MerkezSpacing.md,
            bottom = MerkezSpacing.md,
            end = MerkezSpacing.xxs,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShelfCover(
                item = item,
                coverVersion = coverVersion,
                cover = cover,
                searching = searchingCover,
                modifier = Modifier
                    .padding(end = MerkezSpacing.md)
                    .size(width = ResumeCoverWidth, height = ResumeCoverHeight),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
            ) {
                Text(
                    "Okumaya devam et",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                EntryTitle(item.entry.title)
                Text(
                    "${MerkezFormat.percent(item.percent)} · ${item.positionLabel()}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Rafın birincil eylemi 'Ekle' düğmesi; kartın tamamı zaten
                // tıklanıyor, bu düğme dolu olursa ekranda iki birincil olurdu.
                MerkezTonalButton(onClick = onOpen, modifier = Modifier.padding(top = MerkezSpacing.xxs)) {
                    Text("Devam et")
                }
            }
            CardMenuButton(onMenu)
        }
    }
}

/** Kapak; internette aranırken üstünde küçük bir halka dönüyor. */
@Composable
private fun ShelfCover(
    item: ShelfItem,
    coverVersion: Int,
    cover: (Long) -> File?,
    searching: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        // Kitabın kendi kapağı; yoksa adından türeyen renkli bir sırt.
        // Renk kitabın adından geldiği için her açılışta aynı: kapağı
        // olmayan kitaplar da rafta tanınıyor.
        MonogramTile(
            seed = item.entry.title,
            label = item.entry.title.ifBlank { "?" },
            image = bookCover(item.entry.id, coverVersion, item.hasCover, cover),
            shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.fillMaxSize(),
        )
        if (searching) {
            // Kendi zemini var: halka koyu ya da renkli kapağın üstünde kaybolmasın.
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(MerkezSpacing.xxs)
                        .size(MerkezSizes.progressInline)
                        .semantics { contentDescription = "Kapak aranıyor" },
                )
            }
        }
    }
}

@Composable
private fun CardMenuButton(onClick: () -> Unit) {
    MerkezIconButton(onClick = onClick, tip = "Seçenekler") {
        Icon(MerkezIcons.MoreVert, contentDescription = "Seçenekler")
    }
}

/** Eser adı; ad yoksa soluk 'Adsız' ("(adsız kitap)" yerine). */
@Composable
private fun EntryTitle(title: String, minLines: Int = 1) {
    Text(
        text = title.ifBlank { "Adsız" },
        style = MaterialTheme.typography.titleMedium,
        color = if (title.isBlank()) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        maxLines = 2,
        minLines = minLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Eser bilgisi penceresi (eski adı 'Künye').
 *
 * Eser bilgisi kelime sorgularına sessizce ekleniyor; modelin eseri nasıl
 * tanıdığını görebilmek gerekiyor, çünkü yanlış tanırsa o eserden gelen
 * bütün kartlar ondan etkileniyor.
 */
@Composable
private fun BriefSheet(
    state: BriefUiState,
    onGenerate: () -> Unit,
    onDismiss: () -> Unit,
) {
    MerkezSheet(
        onDismiss = onDismiss,
        title = "Eser bilgisi",
        subtitle = state.work.ifBlank { "Adsız" },
    ) {
        if (state.text.isNotBlank()) {
            Text(state.text, style = MaterialTheme.typography.bodyMedium)
        }
        // Yer hep ayrılı: gösterge gelip gidince düğme zıplamasın.
        Box(Modifier.heightIn(min = MerkezSizes.icon)) {
            if (state.busy) InlineProgress("Oluşturuluyor…")
        }
        state.error?.let { ErrorState(message = it, inline = true) }
        MerkezTonalButton(enabled = !state.busy, onClick = onGenerate) {
            Text(if (state.text.isBlank()) "Oluştur" else "Yenile")
        }
    }
}

private val ResumeCoverWidth = 56.dp
private val ResumeCoverHeight = 80.dp
private val CardCoverWidth = 46.dp
private val CardCoverHeight = 66.dp

@Composable
private fun BookCard(
    item: ShelfItem,
    cover: (Long) -> File?,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onBrief: () -> Unit,
    onRefresh: (() -> Unit)?,
    onDelete: (withWords: Boolean) -> Unit,
    countWords: suspend () -> Int,
    /** Kapak değişince artıyor; kart resmi yeniden okusun diye. */
    coverVersion: Int,
    onRename: (String) -> Unit,
    onPickCover: () -> Unit,
    onSearchCover: () -> Unit,
    onClearCover: () -> Unit,
    onFetchCover: () -> Unit,
    /** Kapağı internette aranıyor. */
    searchingCover: Boolean = false,
    /** Listenin başındaki 'Okumaya devam et' kartı; menüsü aynı. */
    featured: Boolean = false,
) {
    val book = item.entry
    val film = item.kind == ShelfKind.FILM
    val pdf = item.kind == ShelfKind.PDF
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    if (featured) {
        ResumeCard(
            item = item,
            coverVersion = coverVersion,
            cover = cover,
            searchingCover = searchingCover,
            onOpen = onOpen,
            onMenu = { menuOpen = true },
            modifier = modifier,
        )
    } else {
        MerkezCard(
            modifier = modifier.fillMaxWidth(),
            onClick = onOpen,
            contentPadding = PaddingValues(
                start = MerkezSpacing.sm,
                top = MerkezSpacing.sm,
                bottom = MerkezSpacing.sm,
                end = MerkezSpacing.xxs,
            ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShelfCover(
                    item = item,
                    coverVersion = coverVersion,
                    cover = cover,
                    searching = searchingCover,
                    modifier = Modifier
                        .padding(end = MerkezSpacing.sm)
                        .size(width = CardCoverWidth, height = CardCoverHeight),
                )
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        text = item.kind.label(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    // İki satırlık yer hep ayrılı: kısa adlı kitapların kartı
                    // kısa, uzun adlılarınki uzun kalınca raf dalgalı duruyordu.
                    EntryTitle(book.title, minLines = 2)
                    Spacer(Modifier.weight(1f))
                    ShelfMeta(item)
                }
                // Menüde yıkıcı bir eylem (Sil) ve dokuz eylem var; menü kuralı
                // gereği gruplu alt pencere.
                CardMenuButton { menuOpen = true }
            }
        }
    }

    if (menuOpen) {
        val kapak = buildList {
            // Open Library yalnız kitapları tanıyor.
            if (!film) add(SheetAction("Kapağı otomatik bul", MerkezIcons.Sparkle, onFetchCover))
            add(SheetAction("Galeriden kapak seç", MerkezIcons.Image, onPickCover))
            add(SheetAction("Kapağı tarayıcıda ara", MerkezIcons.OpenExternal, onSearchCover))
            if (item.hasCover) add(SheetAction("Kapağı kaldır", MerkezIcons.Close, onClearCover))
        }
        val bilgi = buildList {
            add(SheetAction("Eser bilgisi", MerkezIcons.Info, onBrief))
        }
        val duzen = buildList {
            add(SheetAction("Yeniden adlandır", MerkezIcons.Edit, { renaming = true }))
            // Ayrıştırıcı geliştikçe eski kitaplar geride kalıyor; metin bir
            // kez çıkarılıp saklanıyor. EPUB yanında durduğu için yeniden
            // okumak mümkün.
            if (onRefresh != null) {
                add(
                    SheetAction(
                        "Dosyayı yeniden oku",
                        MerkezIcons.Refresh,
                        onRefresh,
                    ),
                )
            }
        }
        MerkezActionSheet(
            onDismiss = { menuOpen = false },
            title = book.title.ifBlank { "Adsız" },
            sections = listOf(
                SheetSection("Kapak", kapak),
                SheetSection("Bilgi", bilgi),
                SheetSection("Düzen", duzen),
                SheetSection(
                    actions = listOf(
                        SheetAction("Sil", MerkezIcons.Trash, { confirmDelete = true }, destructive = true),
                    ),
                ),
            ),
        )
    }

    if (renaming) {
        RenameDialog(
            initial = book.title,
            onSave = {
                onRename(it)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }

    if (confirmDelete) {
        DeleteDialog(
            film = film,
            countWords = countWords,
            onDelete = { withWords ->
                confirmDelete = false
                onDelete(withWords)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * Kartın son satırı; her kartta var ki kart boyları eşit kalsın.
 * Başlanmadıysa yazar (ya da sayfa sayısı) ve 'Başlanmadı', başladıysa
 * ilerleme çubuğu ve sonunda yüzde.
 */
@Composable
private fun ShelfMeta(item: ShelfItem) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (item.percent > 0) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            modifier = Modifier.heightIn(min = MerkezSizes.progressInline),
        ) {
            MerkezProgressBar(progress = item.percent / 100f, modifier = Modifier.weight(1f))
            Text(
                MerkezFormat.percent(item.percent),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = muted,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = MerkezSpacing.xxl),
            )
        }
    } else {
        Text(
            text = listOf(item.entry.body.trim(), "Başlanmadı")
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Yeniden adlandırma: tek alan, klavyenin Bitti tuşu kaydeder. */
@Composable
private fun RenameDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    // Pencere ad değiştirmek için açıldı; ayrıca alana dokunmak gerekmesin.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val save = { if (draft.isNotBlank()) onSave(draft) }
    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeniden adlandır") },
        text = {
            MerkezTextField(
                value = draft,
                onValueChange = { draft = it },
                label = "Ad",
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                onImeAction = save,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        confirmButton = {
            MerkezTextButton(enabled = draft.isNotBlank(), onClick = save) { Text("Kaydet") }
        },
        dismissButton = { MerkezTextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

/**
 * Silme onayı. İki ayrı silme var; seçim radyo satırlarında, fiil sağda.
 * Kutu açılırken kelimeler sayılıyor: kaç kelimenin gideceğini görmeden
 * seçim yapmak körlemesine oluyor.
 */
@Composable
private fun DeleteDialog(
    film: Boolean,
    countWords: suspend () -> Int,
    onDelete: (withWords: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // -1 "henüz sayılmadı" demek.
    var wordCount by remember { mutableIntStateOf(-1) }
    var withWords by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { wordCount = runCatching { countWords() }.getOrDefault(0) }
    val counting = wordCount < 0
    val nesne = if (film) "Film" else "Kitap"
    MerkezConfirmDialog(
        title = "$nesne silinsin mi?",
        confirmLabel = "Sil",
        destructive = true,
        confirmEnabled = !counting,
        onConfirm = { onDelete(withWords && wordCount > 0) },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.selectableGroup()) {
            DeleteOption(
                label = if (film) "Yalnız filmi sil" else "Yalnız kitabı sil",
                supporting = null,
                selected = !withWords,
                enabled = !counting,
                onSelect = { withWords = false },
            )
            // Sayım sürerken ikinci satırın yeri ayrılı: sayı gelince
            // pencere boy değiştirip düğmeler kaçmasın.
            Box(Modifier.heightIn(min = MerkezSizes.rowTwoLine), contentAlignment = Alignment.CenterStart) {
                if (counting) {
                    InlineProgress("Kelimeler sayılıyor…", Modifier.padding(start = MerkezSpacing.xs))
                } else {
                    DeleteOption(
                        label = "Kelimeleriyle birlikte sil",
                        supporting = if (wordCount > 0) {
                            "${MerkezFormat.count(wordCount, "kelime")} Kelimeler'den de silinir"
                        } else {
                            "Bu eserde işaretli kelime yok"
                        },
                        selected = withWords,
                        enabled = wordCount > 0,
                        onSelect = { withWords = true },
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteOption(
    label: String,
    supporting: String?,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (supporting != null) MerkezSizes.rowTwoLine else MerkezSizes.rowOneLine)
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            val alpha = if (enabled) 1f else 0.38f
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
            supporting?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                )
            }
        }
    }
}

/**
 * Okuma ekranı.
 *
 * Dokunuş okuma arayüzünü (üstte geri ve ad, altta ilerleme, İçindekiler
 * ve Görünüm) açıp kapatıyor. Sayfa çevirme yok: metin kaydırılarak
 * okunuyor, dokunma bölgeleri okurken yanlışlıkla tetikleniyordu.
 *
 * Bölümün sonunda açık bir "sonraki bölüm" kartı var.
 */
@Composable
fun BookReaderRoute(
    bookId: Long,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: BookReaderViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(bookId) { viewModel.load(bookId) }

    val context = LocalContext.current
    val prefs = remember { ReaderPrefs(context) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var fontSize by remember { mutableStateOf(prefs.fontSizeSp) }
    var marginDp by remember { mutableStateOf(prefs.marginDp) }

    var pending by remember { mutableStateOf<PendingHighlight?>(null) }
    // Kutudaki seçimin bölümdeki yeri; işaret kaydedilince yalnız orada boyanıyor.
    var pendingPlace by remember { mutableStateOf<String?>(null) }
    // Sürüklerken seçtiğin metin. Ekranın üstünde duruyor: parmağın altında
    // kalanı göremiyordun.
    var preview by remember { mutableStateOf<String?>(null) }
    var chromeVisible by remember { mutableStateOf(true) }
    var showIndex by remember { mutableStateOf(false) }
    var showDisplay by remember { mutableStateOf(false) }

    ReaderThemeProvider(theme) {
        when {
            state.loading -> Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingState()
            }

            state.book == null -> Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(
                    message = if (state.film) "Film açılamadı" else "Kitap açılamadı",
                    detail = "Dosya silinmiş olabilir; rafa yeniden ekle.",
                    actionLabel = "Geri dön",
                    onAction = onBack,
                )
            }

            else -> {
                val book = state.book!!
                val chapter = book.chapters.getOrNull(state.chapterIndex)
                val listState = rememberLazyListState()

                // Kitap ilk açıldığında bıraktığın **satıra** dön.
                //
                // Yalnız paragrafa dönmek yetmiyordu: uzun bir paragrafın
                // ortasındayken kitabı kapatıp açınca o paragrafın başına
                // düşüyor ve okunan yer aranıyordu. Paragrafın ne kadarının
                // yukarıda kaldığı da saklanıyor, ikisi birlikte ekranın
                // tepesindeki satırı geri getiriyor.
                // Yere dönülmeden saklanmıyor, yoksa bölümün başı asıl yeri eziyordu.
                var placed by remember(state.chapterIndex, book) { mutableStateOf(false) }
                LaunchedEffect(state.chapterIndex, book) {
                    val last = (chapter?.paragraphs?.lastIndex ?: 0).coerceAtLeast(0)
                    val (target, offset) = viewModel.lastSpot()
                    runCatching {
                        listState.scrollToItem(target.coerceIn(0, last), offset.coerceAtLeast(0))
                    }
                    placed = true
                }
                // Çıkarken beklemeden: kaydırıp hemen geri basınca ya da ana ekrana dönünce son
                // yer yazılmadan kalıyor, kitap eski yerinden açılıyordu (kullanıcı 2026-12-30).
                LifecycleStartEffect(state.chapterIndex, book) {
                    val chapterIndex = state.chapterIndex
                    onStopOrDispose {
                        if (placed) {
                            viewModel.savePosition(chapterIndex, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                        }
                    }
                }

                // Nerede kaldığını sürekli değil, durulunca kaydediyoruz.
                LaunchedEffect(listState, state.chapterIndex) {
                    // Bekleyen kayıt hangi bölümde başladıysa onun: yazılırken
                    // okunan durum yeni bölüm olabilir.
                    val chapterIndex = state.chapterIndex
                    snapshotFlow {
                        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                    }
                        .collectLatest { (index, offset) ->
                            delay(400)
                            if (placed) viewModel.savePosition(chapterIndex, index, offset)
                        }
                }

                // Çubukta ve çubuklar gizliyken beliren hapta aynı yazı. Kitapta
                // sayfa yok; basılı kitap gibi her 1500 harf bir sayfa sayılıyor,
                // yazı boyutu değişince numara oynamasın diye.
                val unit = if (state.film) "Kısım" else "Bölüm"
                val positionText by remember(state, listState) {
                    derivedStateOf {
                        val (page, pages) = readingPage(state, listState)
                        "$unit ${state.chapterIndex + 1}/${book.chapters.size} · Sayfa $page/$pages"
                    }
                }
                val percent by remember(state, listState) {
                    derivedStateOf { readingPercent(state, listState) }
                }
                // Kitaplıktaki ilerleme çizgisi için saklanıyor: orada
                // yeniden hesaplamak bütün bölümleri ayrıştırmak demek.
                LaunchedEffect(percent) { viewModel.saveProgress(percent) }

                val toggleChrome = { chromeVisible = !chromeVisible }
                // Bölümün tek seçimi: iki paragrafa yayılan seçim de buradan.
                // Resimler metin değil, seçimde atlanıyor.
                val selectionTexts = remember(chapter) {
                    chapter?.paragraphs.orEmpty().map { if (EpubParser.imagePath(it) != null) null else it }
                }
                val selection = rememberReadingSelection(selectionTexts)
                val chapterPlaces = remember(state.highlightPlaces, state.chapterIndex) {
                    placesInChapter(state.highlightPlaces, state.chapterIndex)
                }
                val chapterPlaceColors = remember(state.highlightPlaces, state.chapterIndex) {
                    placeColorsInChapter(state.highlightPlaces, state.chapterIndex)
                }
                LaunchedEffect(selection) { preview = null }
                // Geri önce seçimi bırakıyor, kitap elinden kaçmasın.
                val selecting by remember(selection) { derivedStateOf { selection.active } }
                BackHandler(enabled = selecting) {
                    selection.clear()
                    preview = null
                }
                // Resimlerin en-boy oranı; geri kaydırınca satırın yeri belli olsun.
                val imageRatios = remember(book) { mutableStateMapOf<String, Float>() }

                ReaderChrome(
                    visible = chromeVisible,
                    modifier = modifier,
                    top = { ReaderTopBar(title = book.title.ifBlank { "Adsız" }, onBack = onBack) },
                    bottom = {
                        ReaderBottomBar(
                            progress = percent / 100f,
                            positionText = positionText,
                            onPositionClick = { showIndex = true },
                            startActions = {
                                ReaderBarButton(MerkezIcons.ListLines, "İçindekiler", { showIndex = true })
                            },
                            endActions = {
                                ReaderBarButton(MerkezIcons.TextSize, "Görünüm", { showDisplay = true })
                            },
                        )
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // Paragraf aralarına ve boşluklara denk gelen
                            // dokunuşlar da arayüzü açıp kapatsın.
                            .pointerInput(state.chapterIndex, selection) {
                                // Seçim varken boşluğa dokunmak önce seçimi bırakır.
                                detectTapGestures {
                                    if (selection.clear()) preview = null else toggleChrome()
                                }
                            },
                    ) {
                        // Arapça metin sağdan sola okunuyor: satırların hizası
                        // da, paragrafların başlangıcı da o yöne göre. Yalnız
                        // okuma alanını çeviriyoruz — çubuklar arayüzün
                        // parçası, onlar yerinde kalıyor.
                        val rtl = remember(book) { EpubParser.isRightToLeft(book.chapters) }
                        // Çubuklar metnin üstüne biniyor; ilk ve son satır
                        // onların altında kalmasın diye o kadar boşluk.
                        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize().selectionHandles(selection),
                                contentPadding = PaddingValues(
                                    start = marginDp.dp,
                                    end = marginDp.dp,
                                    top = MerkezSizes.rowOneLine + MerkezSpacing.md,
                                    bottom = navBottom + MerkezSizes.readerBar + MerkezSpacing.huge,
                                ),
                                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                            ) {
                                itemsIndexed(chapter?.paragraphs.orEmpty()) { index, paragraph ->
                                    // Resimler de akışta bir "paragraf" olarak
                                    // duruyor; metnin arasına girdiği yerde
                                    // çiziliyorlar.
                                    val imagePath = EpubParser.imagePath(paragraph)
                                    if (imagePath != null) {
                                        key(imagePath) {
                                            ChapterImage(
                                                path = imagePath,
                                                cached = viewModel::cachedImage,
                                                load = viewModel::chapterImage,
                                                ratios = imageRatios,
                                            )
                                        }
                                    } else {
                                        HighlightableParagraph(
                                            index = index,
                                            selection = selection,
                                            colors = state.highlightColors,
                                            places = chapterPlaces,
                                            placeColors = chapterPlaceColors,
                                            textColor = MaterialTheme.colorScheme.onSurface,
                                            fontSizeSp = fontSize,
                                            onZoneTap = { toggleChrome() },
                                            onSelection = { text, sentence ->
                                                pending = PendingHighlight(text, sentence)
                                                pendingPlace = selection.lastPlace?.let {
                                                    encodePlace(state.chapterIndex, it)
                                                }
                                            },
                                            onPreview = { preview = it },
                                        )
                                    }
                                }

                                // Bölüm sonunda ölü nokta bırakmıyoruz.
                                item {
                                    ChapterEndCard(
                                        film = state.film,
                                        hasNext = state.chapterIndex < book.chapters.lastIndex,
                                        // Dosya adı ("ch003.xhtml") ad sayılmıyor;
                                        // boş kalırsa düğme "Sonraki bölüm" yazar.
                                        nextTitle = EpubParser.cleanTitle(
                                            book.chapters
                                                .getOrNull(state.chapterIndex + 1)
                                                ?.title
                                                .orEmpty(),
                                        ),
                                        onNext = { viewModel.selectChapter(state.chapterIndex + 1) },
                                    )
                                }
                            }
                        }

                        // Çubuklar gizliyken de kaçıncı sayfada olunduğu görünsün
                        // (kullanıcı 2026-12-09).
                        ReaderScrollIndicator(
                            listState = listState,
                            pageLabel = positionText,
                            showLabel = !chromeVisible,
                            topPadding = MerkezSizes.rowOneLine,
                            // Alt çubuk açıkken tutamak onun arkasına girmesin.
                            bottomPadding = navBottom + if (chromeVisible) MerkezSizes.readerBar else 0.dp,
                        )

                        preview?.let { text ->
                            SelectionPreview(
                                text = text,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(horizontal = MerkezSpacing.gutter)
                                    // Üst çubuk açıkken seçilen metin onun arkasında kalıyordu.
                                    .padding(top = MerkezSpacing.sm + if (chromeVisible) MerkezSizes.rowOneLine else 0.dp),
                            )
                        }
                    }
                }

                if (showIndex) {
                    ChapterIndexSheet(
                        chapters = book.chapters,
                        current = state.chapterIndex,
                        film = state.film,
                        onPick = { viewModel.selectChapter(it) },
                        onDismiss = { showIndex = false },
                    )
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
            }
        }

        // Kutu, karşılık, soru ve kart ortak modülden; PDF ve Okuma
        // listesinde de aynısı. Okuma temasında açılsın diye tema veriliyor.
        SelectionDialogs(
            request = pending,
            // Yalnız seçilen yer işaretliyse: aynı kelimenin işaretsiz ikinci
            // geçişi kutuda ilkinin rengiyle görünmesin.
            current = pending?.let { markForPlace(state.highlightColors, state.highlightPlaces, it.word, pendingPlace, HighlightRef::placeColor) },
            lookup = viewModel.words,
            onPick = { color, keepContext ->
                pending?.let { request ->
                    viewModel.highlight(
                        word = request.word,
                        contextSentence = if (keepContext) request.sentence else "",
                        color = color,
                        place = pendingPlace,
                    )
                }
                pending = null
            },
            onRemove = {
                pending?.let { viewModel.removeHighlight(it.word, pendingPlace) }
                pending = null
            },
            onDismiss = { pending = null },
            theme = theme,
        )
    }
}

/**
 * Bölüm içindeki bir resim, kendi en-boy oranıyla sayfanın genişliğinde.
 *
 * Boyu ilk seferde bilinmiyor ve o zaman yer tutulmuyor ki metin gereksiz
 * yere aşağı itilmesin. Bir kez görülen resmin oranı [ratios]'ta kalıyor:
 * yukarı kaydırınca satır önce boş, sonra resim boyunda açılıyor ve metin
 * altından kayıyordu.
 *
 * Dokunuşu yok: arkadaki okuma alanı alıyor, metindeki gibi önce seçimi
 * bırakıyor, sonra çubukları açıp kapatıyor.
 */
@Composable
private fun ChapterImage(
    path: String,
    cached: (String, Int) -> Bitmap?,
    load: suspend (String, Int) -> Bitmap?,
    ratios: MutableMap<String, Float>,
) {
    val widthPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.roundToPx()
    }
    val first = remember(path, widthPx) { cached(path, widthPx)?.asImageBitmap() }
    val bitmap by produceState(first, path, widthPx) {
        val image = value ?: load(path, widthPx)?.asImageBitmap()
        value = image
        // Arşivde yoksa yeri de kalkıyor, sayfada boşluk kalmasın.
        if (image == null) ratios.remove(path) else ratios[path] = image.width.toFloat() / image.height
    }

    val image = bitmap
    if (image == null) {
        ratios[path]?.let { Spacer(Modifier.fillMaxWidth().aspectRatio(it)) }
    } else {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraSmall),
        )
    }
}

/**
 * Kapağı dosyadan okur. Ana iş parçacığında değil: rafta on kitap varsa on
 * JPEG açılıyor ve kaydırma takılıyor. Kapak yoksa (bilgi görünüm
 * modelinden geliyor) dosyaya hiç gidilmiyor.
 */
@Composable
private fun bookCover(bookId: Long, version: Int, hasCover: Boolean, cover: (Long) -> File?): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, bookId, version, hasCover) {
        value = if (!hasCover) {
            null
        } else {
            withContext(Dispatchers.IO) {
                cover(bookId)
                    ?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
                    ?.asImageBitmap()
            }
        }
    }
    return state.value
}

/**
 * Kitabın başından okunan yere kadarki karakter; bölüm sayısı değil karakter
 * sayısı esas.
 *
 * Sade bir fonksiyon: `@Composable` olsaydı kendi yeniden başlatma kapsamı
 * olmaz, `layoutInfo` okuması çağıranın kapsamına yazılır ve her kaydırma
 * karesinde bütün okuma ekranı yeniden bestelenirdi.
 *
 * Paragraf indeksine ek olarak ilk görünen paragrafın piksel kayması da
 * hesaba katılıyor: uzun paragraflı bölümlerde yüzde sayfa çevirdikçe
 * yerinde sayıp sonra sıçrıyordu.
 *
 * Son bölümün sonuna gelindiyse kitabın tamamı: tepedeki paragrafa göre
 * hesap hiçbir zaman sona varmıyor, bitmiş kitap rafta %97'de kalıyordu.
 */
private fun readChars(state: ReaderUiState, listState: LazyListState): Float {
    val info = listState.layoutInfo
    val chapters = state.book?.chapters.orEmpty()
    // Satır sayısı bölümünkiyle tutmuyorsa (yeni bölüm daha yerleşmedi)
    // liste hâlâ öncekinin sonunda; ona bakıp "bitti" demeyelim.
    val laidOut = info.totalItemsCount == chapters.getOrNull(state.chapterIndex)?.paragraphs.orEmpty().size + 1
    if (state.chapterIndex == chapters.lastIndex && laidOut && !listState.canScrollForward) {
        return state.totalChars.toFloat()
    }
    val total = info.totalItemsCount.coerceAtLeast(1)
    val index = listState.firstVisibleItemIndex
    val size = info.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: 0
    val partial = if (size > 0) (listState.firstVisibleItemScrollOffset.toFloat() / size).coerceIn(0f, 1f) else 0f
    val within = ((index + partial) / total).coerceIn(0f, 1f)
    return state.charsBefore + state.chapterChars * within
}

/** Tahmini sayfa: kaçıncı sayfa ve toplam; her [CHARS_PER_PAGE] harf bir sayfa. */
private fun readingPage(state: ReaderUiState, listState: LazyListState): Pair<Int, Int> {
    val pages = ((state.totalChars + CHARS_PER_PAGE - 1) / CHARS_PER_PAGE).coerceAtLeast(1)
    val page = (readChars(state, listState) / CHARS_PER_PAGE).toInt() + 1
    return page.coerceIn(1, pages) to pages
}

private const val CHARS_PER_PAGE = 1500

private fun readingPercent(state: ReaderUiState, listState: LazyListState): Int =
    ((readChars(state, listState) / state.totalChars.toFloat()) * 100f).toInt().coerceIn(0, 100)

/**
 * Bölümün sonu. Düğme okuma şemasının birincil rengini alıyor
 * (ReaderThemeProvider içinde): gece temasında parlak mor bir leke
 * olmasın diye.
 */
@Composable
private fun ChapterEndCard(
    film: Boolean,
    hasNext: Boolean,
    nextTitle: String,
    onNext: () -> Unit,
) {
    val unit = if (film) "Kısım" else "Bölüm"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MerkezSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
    ) {
        Text(
            text = when {
                hasNext -> "$unit bitti"
                film -> "Film bitti"
                else -> "Kitap bitti"
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasNext) {
            MerkezButton(onClick = onNext) {
                Text(
                    text = if (nextTitle.isBlank()) "Sonraki ${unit.lowercase(MerkezFormat.TR)}" else "Sonraki: $nextTitle",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * İçindekiler: okuma temasında alt pencere.
 *
 * Liste okuduğun bölümde açılıyor. Kırk bölümlük bir kitapta her seferinde
 * birinci bölümden başlıyor, kaldığın yeri bulmak için elle kaydırman
 * gerekiyordu.
 */
@Composable
private fun ChapterIndexSheet(
    chapters: List<EpubChapter>,
    current: Int,
    film: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    MerkezSheet(
        onDismiss = onDismiss,
        title = "İçindekiler",
        edgeToEdge = true,
        scrollable = false,
    ) {
        val close = rememberCloseSheet()
        val listState = rememberLazyListState()
        LaunchedEffect(current) {
            runCatching { listState.scrollToItem((current - 2).coerceAtLeast(0)) }
        }
        val unit = if (film) "Kısım" else "Bölüm"
        LazyColumn(state = listState) {
            itemsIndexed(chapters) { index, chapter ->
                val selected = index == current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MerkezSizes.rowOneLine)
                        .height(IntrinsicSize.Min)
                        .clickable(role = Role.Button) { close { onPick(index) } },
                ) {
                    // Okuduğun bölümü renkten başka bir şey de söylesin:
                    // çubuk ve kalın yazı.
                    Box(
                        modifier = Modifier
                            .width(MerkezSpacing.xxs)
                            .fillMaxHeight()
                            .padding(vertical = MerkezSpacing.sm)
                            .let { if (selected) it.background(MaterialTheme.colorScheme.primary) else it },
                    )
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = MerkezSpacing.md)
                            .widthIn(min = MerkezSpacing.xl),
                    )
                    Text(
                        text = EpubParser.cleanTitle(chapter.title).ifBlank { "$unit ${index + 1}" },
                        style = if (selected) {
                            MerkezReadingType.chapter.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MerkezReadingType.chapter
                        },
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(
                                start = MerkezSpacing.xs,
                                end = MerkezSpacing.gutter,
                                top = MerkezSpacing.sm,
                                bottom = MerkezSpacing.sm,
                            ),
                    )
                }
            }
        }
    }
}

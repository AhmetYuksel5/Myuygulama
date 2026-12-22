@file:OptIn(ExperimentalFoundationApi::class)

package com.ahmety.uygulama.feature.library

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.MerkezCard
import com.ahmety.uygulama.core.designsystem.MerkezEmptyState
import com.ahmety.uygulama.core.designsystem.MerkezGlyphs
import com.ahmety.uygulama.core.designsystem.MerkezHighlight
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezOutlinedButton
import com.ahmety.uygulama.core.designsystem.MerkezReadingType
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSegmented
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTonalButton
import com.ahmety.uygulama.core.designsystem.MonogramTile
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.highlightPaint
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.model.Entry
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightRef
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keep benzeri not panosu: renkli kartlar, iki sütunlu serbest yükseklikli
 * dizilim, karttan doğrudan işaretlenebilen liste maddeleri ve fotoğraflar.
 */
@Composable
fun NotesRoute(
    onOpenNote: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val createdNoteId by viewModel.createdNoteId.collectAsStateWithLifecycle()
    var showArchive by remember { mutableStateOf(false) }

    // Yeni not oluşturulunca doğrudan editöre geçiyoruz; boş bir satır
    // listeye düşüp kullanıcının ayrıca dokunmasını beklemek fazladan adım olurdu.
    LaunchedEffect(createdNoteId) {
        createdNoteId?.let {
            viewModel.consumeCreatedNote()
            onOpenNote(it)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, bottom = 12.dp),
            ) {
                Text(
                    text = if (showArchive) "Arşiv" else "Notlar",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                // Arşiv, gösterilecek bir yer olmadan sessiz silmeye dönüşüyordu.
                if (state.archivedNotes.isNotEmpty() || showArchive) {
                    MerkezOutlinedButton(onClick = { showArchive = !showArchive }) {
                        Text(
                            if (showArchive) {
                                "Notlara dön"
                            } else {
                                "Arşiv (${state.archivedNotes.size})"
                            },
                        )
                    }
                }
            }

            if (showArchive && state.archivedNotes.isEmpty()) {
                Text(
                    text = "Arşivde not yok.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp),
                )
            }

            if (!showArchive && state.loaded && state.notes.isEmpty()) {
                Text(
                    text = "Henüz not yok. Sağ alttaki düğmeyle ilk notunu yazabilirsin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp),
                )
            }

            // İki sütunlu duvar dizilimi: kartlar kendi yüksekliklerinde kalıyor.
            // (Lazy bir ızgara yerine düz Column; kişisel not sayısı için fazlasıyla yeterli
            // ve sürüm farkı olan deneysel API'lere bağımlılık getirmiyor.)
            val visible = if (showArchive) state.archivedNotes else state.notes
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0, 1).forEach { column ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        visible.filterIndexed { index, _ -> index % 2 == column }
                            .forEach { note ->
                                NoteCard(
                                    note = note,
                                    archived = showArchive,
                                    onOpen = { onOpenNote(note.id) },
                                    onTogglePin = { viewModel.togglePinned(note) },
                                    onToggleArchive = { viewModel.archive(note) },
                                    onDelete = { viewModel.delete(note) },
                                    onToggleItem = { index -> viewModel.toggleChecklist(note, index) },
                                )
                            }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { viewModel.createNote() },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(MerkezIcons.Add, contentDescription = "Not yaz")
        }
    }
}

@Composable
private fun NoteCard(
    note: Entry,
    archived: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
    onToggleItem: (Int) -> Unit,
) {
    val style = remember(note.source) { NoteStyle.decode(note.source) }
    val background = noteColor(style.colorIndex)
    val textColor = noteTextColor(style.colorIndex)
    var menuOpen by remember { mutableStateOf(false) }

    val items = remember(note.body) { parseChecklist(note.body) }
    val images = remember(note.body) { parseImagePaths(note.body) }
    val text = remember(note.body) { plainBody(note.body) }

    Surface(
        color = background,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onOpen, onLongClick = { menuOpen = true }),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            images.firstOrNull()?.let { path ->
                NoteImage(
                    path = path,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
            }

            if (note.title.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (style.pinned) {
                        Text(
                            text = " 📌",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            if (text.isNotBlank()) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor.copy(alpha = 0.85f),
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
                if (items.isNotEmpty()) Spacer(Modifier.height(6.dp))
            }

            // Liste maddeleri karttan doğrudan işaretlenebiliyor — Keep'te olduğu gibi.
            items.take(8).forEachIndexed { index, item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleItem(index) },
                ) {
                    Checkbox(
                        checked = item.checked,
                        onCheckedChange = { onToggleItem(index) },
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.checked) textColor.copy(alpha = 0.5f) else textColor,
                        textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (items.size > 8) {
                Text(
                    text = "+${items.size - 8} madde daha",
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.7f),
                )
            }

            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!archived) {
                    DropdownMenuItem(
                        text = { Text(if (style.pinned) "Sabitlemeyi kaldır" else "Üste sabitle") },
                        onClick = {
                            menuOpen = false
                            onTogglePin()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (archived) "Arşivden çıkar" else "Arşivle") },
                    onClick = {
                        menuOpen = false
                        onToggleArchive()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Sil") },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun NoteImage(path: String, modifier: Modifier = Modifier) {
    val bitmap = rememberNoteImage(path)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .height(120.dp)
                .clip(MaterialTheme.shapes.small),
        )
    }
}

/** Pocket'ın iki sayfası; segmentle değişir, başlık sabit kalır. */
private enum class PocketPage { Articles, Quotes }

/**
 * Pocket: kaydedilen makaleler, makalelerde işaretlenen alıntılar ve
 * çevrimiçi akışlardan sürekli yenilenen okuma önerileri (Keşfet).
 */
@Composable
fun PocketRoute(
    onOpenArticle: (Long) -> Unit,
    onAddArticle: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saving by viewModel.savingSuggestion.collectAsStateWithLifecycle()
    // Sekmeden çıkıp dönünce aynı sayfa açık kalsın.
    var page by rememberSaveable { mutableStateOf(PocketPage.Articles) }
    val snackbar = rememberMerkezSnackbar()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Keşfet: önce önbellekteki liste hemen çiziliyor, ardından eskiyse
    // arka planda tazeleniyor.
    var feed by remember { mutableStateOf(emptyList<FeedItem>()) }
    var feedLoading by remember { mutableStateOf(false) }
    var feedCategory by rememberSaveable { mutableStateOf(FeedCategory.ALL) }
    var feedShown by rememberSaveable { mutableStateOf(FEED_PAGE) }
    var dismissedUrls by remember { mutableStateOf(ReadingFeed.dismissed(context)) }
    // Son deneme akışların hiçbirine ulaşamadıysa söylenecek söz; liste
    // boşsa sayfada, doluysa yalnız "Yenile"ye basınca görünüyor.
    var feedError by remember { mutableStateOf<String?>(null) }
    fun loadFeed(force: Boolean) {
        scope.launch {
            feedLoading = true
            try {
                if (feed.isEmpty()) feed = ReadingFeed.cached(context)
                val result = ReadingFeed.refresh(context, force)
                feed = result.items
                feedError = if (result.failed) feedErrorText(context) else null
                if (force && feed.isNotEmpty()) feedError?.let { snackbar.show(it) }
            } finally {
                feedLoading = false
            }
        }
    }
    fun dismissSuggestion(url: String) {
        dismissedUrls = ReadingFeed.dismiss(context, url)
        snackbar.showUndo(
            message = "Yazı gizlendi",
            onUndo = { dismissedUrls = ReadingFeed.restore(context, url) },
        )
    }
    // İndirme sürerken başka sekmeye geçildiyse okuyucu orada açılmasın;
    // makale zaten kaydedildi, listenin başında duruyor.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val openSaved: (Long) -> Unit = { id ->
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) onOpenArticle(id)
    }
    LaunchedEffect(Unit) { loadFeed(force = false) }

    // Silme geri alınabilir: kayıt hemen gizlenir, 'Geri al' gelmezse
    // silinir. Kimlik kümede kalıyor, çünkü veritabanı akışı kaydı bir an
    // sonra düşürüyor; kümeden erken çıkarılsa satır bir kez geri yanıp
    // sönüyordu. Kimlikler yeniden kullanılmadığı için zararı yok.
    var hidden by remember { mutableStateOf(emptySet<Long>()) }
    val articles = state.articles.filterNot { it.id in hidden }
    val quotes = state.highlights.filterNot { it.id in hidden }

    fun deleteWithUndo(entry: Entry, message: String) {
        hidden = hidden + entry.id
        snackbar.showUndo(
            message = message,
            onUndo = { hidden = hidden - entry.id },
            onExpire = { viewModel.delete(entry) },
        )
    }

    // Boş makale listesinde ana eylem zaten boş durumun düğmesi; FAB ikinci
    // kez aynı şeyi söylemesin.
    val showFab = state.loaded && !(page == PocketPage.Articles && articles.isEmpty())

    MerkezScreen(
        title = "Pocket",
        modifier = modifier,
        gutter = false,
        actions = {
            if (page == PocketPage.Articles) {
                if (feedLoading) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.padding(horizontal = MerkezSpacing.sm).size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    MerkezIconButton(onClick = { loadFeed(force = true) }, tip = "Yenile") {
                        Icon(MerkezIcons.Refresh, contentDescription = "Yenile")
                    }
                }
            }
        },
        floatingActionButton = {
            if (showFab) {
                ExtendedFloatingActionButton(
                    onClick = onAddArticle,
                    icon = { Icon(MerkezIcons.Add, contentDescription = null) },
                    text = { Text("Makale kaydet") },
                )
            }
        },
    ) {
        // Segment her zaman görünür: alıntılar eskiden yalnız varsa çıkan
        // bir düğmenin arkasındaydı ve "kaydettim ama nerede?" diye
        // aranıyordu.
        item(key = "segment") {
            MerkezSegmented(
                options = PocketPage.entries,
                selected = page,
                onSelect = { page = it },
                label = {
                    when (it) {
                        PocketPage.Articles -> "Makaleler"
                        PocketPage.Quotes -> "Alıntılar"
                    }
                },
                count = { if (it == PocketPage.Quotes) quotes.size else null },
                modifier = Modifier.padding(
                    horizontal = MerkezSpacing.gutter,
                    vertical = MerkezSpacing.xs,
                ),
            )
        }

        if (!state.loaded) return@MerkezScreen

        when (page) {
            PocketPage.Quotes -> {
                if (quotes.isEmpty()) {
                    item(key = "quotes-empty") {
                        MerkezEmptyState(
                            title = "Alıntı yok",
                            glyph = { MerkezGlyphs.Quote() },
                        )
                    }
                }
                items(quotes, key = { it.id }) { entry ->
                    val articleId = HighlightRef.sourceId(entry.source)
                    val articleTitle = state.articles
                        .firstOrNull { it.id == articleId }
                        ?.title
                        ?.takeIf { it.isNotBlank() }
                    QuoteRow(
                        entry = entry,
                        articleTitle = articleTitle,
                        modifier = Modifier.animateItem(),
                        // Kaynak "article:34;color=…" biçiminde; önek atılıp
                        // sayıya çevrilince renk kuyruğu yüzünden hep null
                        // çıkıyor, alıntıya dokunmak hiçbir şey açmıyordu.
                        onClick = { articleId?.let(onOpenArticle) },
                        onDelete = { deleteWithUndo(entry, "Alıntı silindi") },
                    )
                }
            }

            PocketPage.Articles -> {
                if (articles.isEmpty()) {
                    item(key = "articles-empty") {
                        MerkezEmptyState(
                            title = "Kaydedilen makale yok",
                            glyph = { MerkezGlyphs.Pages() },
                            actionLabel = "Makale kaydet",
                            onAction = onAddArticle,
                        )
                    }
                }

                items(articles, key = { it.id }) { entry ->
                    val url = entry.source?.takeIf { it.startsWith("http") }
                    ArticleRow(
                        // Kaydedilen ya da silinen satır sıçramak yerine
                        // yerine akıyor.
                        modifier = Modifier.animateItem(),
                        entry = entry,
                        preview = viewModel::previewFile,
                        onClick = { onOpenArticle(entry.id) },
                        onOpenOriginal = url?.let { { runCatching { uriHandler.openUri(it) } } },
                        onDelete = { deleteWithUndo(entry, "Makale silindi") },
                    )
                }

                // Keşfet: çevrimiçi akışlardan gelen güncel okumalar.
                // Kaydedilenler listeden düşüyor; dokununca tarayıcıya çıkmadan
                // doğrudan uygulama içi okuyucuda açılıyor.
                val saved = state.articles.mapNotNull { it.source }.toSet()
                val live = feed.filterNot { it.url in saved || it.url in dismissedUrls }
                if (live.isNotEmpty()) {
                    item(key = "feed-header") {
                        SectionHeader(
                            text = "Keşfet",
                            modifier = Modifier.padding(
                                start = MerkezSpacing.xxs,
                                end = MerkezSpacing.gutter,
                            ),
                        )
                    }
                    // Yalnız yazısı olan kategoriler: boş çıkan bir çip
                    // dokununca listeyi boşaltıyordu.
                    val categories = listOf(FeedCategory.ALL) +
                        FeedCategory.entries.filter { c -> c != FeedCategory.ALL && live.any { it.category == c } }
                    val activeCategory = feedCategory.takeIf { it in categories } ?: FeedCategory.ALL
                    item(key = "feed-categories") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xxs),
                            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                        ) {
                            categories.forEach { cat ->
                                androidx.compose.material3.FilterChip(
                                    selected = activeCategory == cat,
                                    onClick = {
                                        if (activeCategory != cat) {
                                            feedCategory = cat
                                            feedShown = FEED_PAGE
                                        }
                                    },
                                    label = { Text(cat.label) },
                                )
                            }
                        }
                    }
                    val filteredLive = if (activeCategory == FeedCategory.ALL) {
                        live
                    } else {
                        live.filter { it.category == activeCategory }
                    }
                    val visibleLive = filteredLive.take(feedShown)
                    items(visibleLive, key = { "feed:" + it.url }) { item ->
                        EditorialRow(
                            modifier = Modifier.animateItem(),
                            title = item.title,
                            excerpt = item.excerpt,
                            meta = feedMeta(item),
                            imageUrl = item.imageUrl,
                            saving = saving == item.url,
                            onOpen = {
                                viewModel.openSuggestion(
                                    url = item.url,
                                    onOpened = openSaved,
                                    onFailed = { snackbar.show(it) },
                                )
                            },
                            onSave = { viewModel.saveSuggestion(item.url) { snackbar.show(it) } },
                            onDismiss = { dismissSuggestion(item.url) },
                        )
                    }
                    if (filteredLive.size > feedShown) {
                        item(key = "feed-more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = MerkezSpacing.md),
                                contentAlignment = Alignment.Center,
                            ) {
                                MerkezOutlinedButton(onClick = { feedShown += FEED_PAGE }) {
                                    Text("Daha fazla")
                                }
                            }
                        }
                    }
                }
                if (feed.isEmpty() && !feedLoading) {
                    feedError?.let { message ->
                        item(key = "feed-error") {
                            ErrorState(
                                message = message,
                                actionLabel = "Yeniden dene",
                                onAction = { loadFeed(force = true) },
                                inline = true,
                            )
                        }
                    }
                }
                // Elle seçilmiş klasikler: akış gelmezse (ilk açılış, internet
                // yok) sayfa boş kalmasın.
                val open = ARTICLE_SUGGESTIONS.filterNot { it.url in saved || it.url in dismissedUrls }
                if (open.isNotEmpty()) {
                    item(key = "suggestions-header") {
                        SectionHeader(
                            text = "Klasikler",
                            modifier = Modifier.padding(
                                start = MerkezSpacing.xxs,
                                end = MerkezSpacing.gutter,
                            ),
                        )
                    }
                    items(open, key = { it.url }) { suggestion ->
                        EditorialRow(
                            modifier = Modifier.animateItem(),
                            title = suggestion.title,
                            excerpt = suggestion.note.substringAfter(" · ", ""),
                            meta = suggestion.note.substringBefore(" · "),
                            imageUrl = null,
                            saving = saving == suggestion.url,
                            onOpen = {
                                viewModel.openSuggestion(
                                    url = suggestion.url,
                                    onOpened = openSaved,
                                    onFailed = { snackbar.show(it) },
                                )
                            },
                            onSave = { viewModel.saveSuggestion(suggestion.url) { snackbar.show(it) } },
                            onDismiss = { dismissSuggestion(suggestion.url) },
                        )
                    }
                }
            }
        }
    }
}

/** Kenarsız sayfada satırın içi: solda sayfa kenarı, sağda ⋮'nin kendi dolgusu. */
private val RowPadding = PaddingValues(
    start = MerkezSpacing.gutter,
    end = MerkezSpacing.xs,
    top = MerkezSpacing.sm,
    bottom = MerkezSpacing.sm,
)

/** Satırlar arası ince çizgi; yazının hizasında, kenara değmiyor. */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = MerkezSpacing.gutter),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/**
 * Kaydedilmiş bir sayfanın satırı.
 *
 * Kart yok — düz satır, altında ince bir çizgi; kartların her satırda
 * ürettiği kenar kalabalığı yerine listeye tek bir ritim veriyor. Resim
 * sağda ve küçük; yoksa site adının baş harfi duruyor.
 */
@Composable
private fun ArticleRow(
    entry: Entry,
    preview: (Long) -> File?,
    onClick: () -> Unit,
    onOpenOriginal: (() -> Unit)?,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = articleImage(entry.id, entry.createdAt, preview)
    val minutes = remember(entry.id) { FeedText.readingMinutes(FeedText.wordCount(entry.body)) }
    val site = remember(entry.source) { siteOf(entry.source) }

    Column(modifier) {
        MerkezListRow(
            headline = entry.title.ifBlank { "Adsız" },
            headlineMaxLines = 3,
            // Başlık okuma yazısıyla: Keşfet'teki yazılarla aynı ses.
            headlineStyle = SavedTitleStyle,
            // Künye bodySmall: başlık göz taranan şey, site ve süre ikincil.
            meta = listOfNotNull(site, "$minutes dk").joinToString(" · "),
            onClick = onClick,
            contentPadding = RowPadding,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonogramTile(
                        seed = entry.source ?: entry.title,
                        label = site ?: entry.title,
                        image = image,
                        // 3:2 oranı makale görsellerinin çoğuna uyuyor.
                        modifier = Modifier.size(
                            width = MerkezSizes.thumb * 1.5f,
                            height = MerkezSizes.thumb,
                        ),
                    )
                    RowMenu(onOpenOriginal = onOpenOriginal, onDelete = onDelete)
                }
            },
        )
        RowDivider()
    }
}

/**
 * Makalede işaretlenen bir yer.
 *
 * Soldaki çubuk işaretin rengi: mavi bilmediğin kelime, kırmızı ifade.
 * Cümle okuma yazısıyla (Literata) dizilir, çünkü bu makalenin kendisinden
 * bir parça; işaretlenen sözcük üstte küçük etiket olarak durur.
 */
@Composable
private fun QuoteRow(
    entry: Entry,
    articleTitle: String?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sentence = entry.body.trim()
    val meta = buildList {
        articleTitle?.let(::add)
        entry.tags.forEach { add("#${it.name}") }
    }.joinToString(" · ").takeIf { it.isNotBlank() }

    Column(modifier) {
        MerkezListRow(
            headline = sentence.ifBlank { entry.title.ifBlank { "Adsız" } },
            overline = entry.title.takeIf { sentence.isNotBlank() && it.isNotBlank() },
            headlineStyle = MerkezReadingType.body(15.sp),
            headlineMaxLines = 3,
            meta = meta,
            accent = HighlightRef.color(entry.source)?.let(MerkezHighlight::dot),
            onClick = onClick,
            contentPadding = RowPadding,
            trailing = { RowMenu(onOpenOriginal = null, onDelete = onDelete) },
        )
        RowDivider()
    }
}

/** Satırın ⋮ menüsü. Silme hata renginde ve en sonda. */
@Composable
private fun RowMenu(onOpenOriginal: (() -> Unit)?, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        MerkezIconButton(onClick = { open = true }, tip = "Seçenekler") {
            Icon(MerkezIcons.MoreVert, contentDescription = "Seçenekler")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onOpenOriginal != null) {
                DropdownMenuItem(
                    text = { Text("Orijinali aç") },
                    leadingIcon = { Icon(MerkezIcons.OpenExternal, contentDescription = null) },
                    onClick = {
                        open = false
                        onOpenOriginal()
                    },
                )
            }
            val error = MaterialTheme.colorScheme.error
            DropdownMenuItem(
                text = { Text("Sil") },
                leadingIcon = { Icon(MerkezIcons.Trash, contentDescription = null) },
                colors = MenuDefaults.itemColors(textColor = error, leadingIconColor = error),
                onClick = {
                    open = false
                    onDelete()
                },
            )
        }
    }
}

/** Keşfet'te bir sayfada gösterilen yazı sayısı; "Daha fazla" bu kadar ekler. */
private const val FEED_PAGE = 8

/**
 * Dergi satırı başlığı: okuma yazısı (Literata), sıkı ama nefes alan
 * satır aralığı. Okuyucudaki başlığın küçüğü; açınca aynı yazıyla devam.
 */
private val FeedTitleStyle = MerkezReadingType.title.copy(
    fontSize = 19.sp,
    lineHeight = 26.sp,
    letterSpacing = 0.sp,
)

/** Kaydedilen makale başlığı: Keşfet'ten bir kademe küçük, liste sık. */
private val SavedTitleStyle = MerkezReadingType.title.copy(
    fontSize = 17.sp,
    lineHeight = 24.sp,
    letterSpacing = 0.sp,
)

/**
 * Keşfet'te bir yazı. Dergi içindekiler sayfası gibi: büyük serif başlık,
 * iki üç satır giriş, en altta tek sessiz künye satırı. Görsel yalnız
 * gerçekten varsa ve düzgün duruyorsa sağda çıkar; yoksa yazı tüm genişliği
 * alır, boş kutu kalmaz. Dokununca okuyucuda açılır; ⋮ ve uzun basış aynı
 * menüyü açar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorialRow(
    title: String,
    excerpt: String,
    meta: String,
    imageUrl: String?,
    saving: Boolean,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .padding(
                        start = MerkezSpacing.gutter,
                        end = MerkezSpacing.gutter,
                        top = MerkezSpacing.lg,
                    ),
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = FeedTitleStyle,
                        color = colors.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (excerpt.isNotBlank()) {
                        Spacer(Modifier.height(MerkezSpacing.xs))
                        Text(
                            text = excerpt,
                            style = MerkezReadingType.body(15.sp),
                            color = colors.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                imageUrl?.let { FeedThumb(it) }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = MerkezSpacing.gutter, end = MerkezSpacing.xs, bottom = MerkezSpacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (saving) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = MerkezSpacing.sm)
                            .size(MerkezSizes.iconSmall),
                        strokeWidth = 2.dp,
                    )
                } else {
                    MerkezIconButton(onClick = onSave, tip = "Kaydet") {
                        Icon(
                            MerkezIcons.Bookmark,
                            contentDescription = "Kaydet",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(MerkezSizes.iconSmall),
                        )
                    }
                }
                Box {
                    MerkezIconButton(onClick = { menuOpen = true }, tip = "Seçenekler") {
                        Icon(
                            MerkezIcons.MoreVert,
                            contentDescription = "Seçenekler",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(MerkezSizes.iconSmall),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Bir daha gösterme") },
                            leadingIcon = { Icon(MerkezIcons.EyeOff, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onDismiss()
                            },
                        )
                    }
                }
            }
            RowDivider()
        }
    }
}

/** Sağdaki kare görsel; yüklenmeden ya da kötü çıkarsa hiç yer tutmaz. */
@Composable
private fun FeedThumb(url: String) {
    if (FeedImages.isRejected(url)) return
    val bmp by produceState(initialValue = FeedImages.cached(url), key1 = url) {
        if (value == null) value = FeedImages.load(url)
    }
    val image = bmp ?: return
    Image(
        bitmap = image.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .padding(top = MerkezSpacing.xxs)
            .size(FEED_THUMB)
            .clip(MaterialTheme.shapes.small),
    )
}

private val FEED_THUMB = 84.dp

@Composable
fun NoteEditorRoute(
    noteId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NoteEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tagInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Compose ekranında Toast yok: dış Scaffold'un bildirim kanalı.
    val snackbar = rememberMerkezSnackbar()

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = copyImageToNotes(context, uri)
                if (path != null) {
                    viewModel.addImage(path)
                } else {
                    snackbar.show("Fotoğraf eklenemedi")
                }
            }
        }
    }

    LaunchedEffect(noteId) { viewModel.load(noteId) }

    // Ekrandan çıkarken kaydediyoruz; not defterinde "kaydet" düğmesi olmamalı.
    androidx.compose.runtime.DisposableEffect(noteId) {
        onDispose { viewModel.save() }
    }

    // Düz kaydırılabilir sütun (tembel liste değil): madde ekranın dışına
    // kayınca yok edilip yazdığın alanın odağı kaybolmasın. Not başına madde
    // sayısı az olduğu için geri dönüşüme gerek yok.
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(noteColor(state.colorIndex))
            // imePadding kaydırmadan önce: klavye alanı kaydırılabilir
            // içeriğin içine değil, kaydırma penceresinin kendisine
            // uygulanmalı; aksi hâlde son maddeye odaklanınca zıplıyor.
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        run {
            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                label = { Text("Başlık") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.images.isNotEmpty()) {
            run {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.images.forEach { path ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            NoteImage(path = path, modifier = Modifier.width(150.dp))
                            MerkezTextButton(onClick = { viewModel.removeImage(path) }) {
                                Text("Kaldır", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        run {
            OutlinedTextField(
                value = state.plain,
                onValueChange = viewModel::onPlainChange,
                label = { Text("Not") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Liste maddeleri: ham "[ ] madde" metni yerine gerçek kutucuklar.
        state.items.forEachIndexed { index, item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Checkbox(
                    checked = item.checked,
                    onCheckedChange = { viewModel.toggleItem(index) },
                )
                OutlinedTextField(
                    value = item.text,
                    onValueChange = { viewModel.onItemTextChange(index, it) },
                    placeholder = { Text("Madde") },
                    singleLine = true,
                    textStyle = if (item.checked) {
                        LocalTextStyle.current.copy(textDecoration = TextDecoration.LineThrough)
                    } else {
                        LocalTextStyle.current
                    },
                    modifier = Modifier.weight(1f),
                )
                MerkezIconButton(onClick = { viewModel.removeItem(index) }, tip = "Maddeyi sil") {
                    Icon(MerkezIcons.Close, contentDescription = "Maddeyi sil")
                }
            }
        }

        run {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MerkezOutlinedButton(onClick = { viewModel.addChecklistItem() }) {
                    Text("Madde ekle")
                }
                MerkezOutlinedButton(onClick = { pickImage.launch("image/*") }) {
                    Text("Fotoğraf")
                }
            }
        }

        Text("Renk", style = MaterialTheme.typography.labelLarge)
        run {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0 until NOTE_COLOR_COUNT).forEach { index ->
                    val selected = index == state.colorIndex
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(noteColor(index), CircleShape)
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { viewModel.setColor(index) },
                    )
                }
            }
        }

        if (state.tags.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.tags.forEach { tag -> AssistChip(onClick = {}, label = { Text("#$tag") }) }
            }
        }

        run {
            OutlinedTextField(
                value = tagInput,
                onValueChange = { tagInput = it },
                label = { Text("Etiket ekle") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = {
                    viewModel.addTag(tagInput)
                    tagInput = ""
                },
                label = { Text("Etiketle") },
            )
            AssistChip(onClick = onBack, label = { Text("Bitti") })
        }
    }
}

@Composable
fun SearchRoute(
    onOpenNote: (Long) -> Unit,
    onOpenArticle: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                viewModel.onQueryChange(it)
            },
            label = { Text("Her şeyde ara") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        when {
            !state.searched -> Text(
                text = "Notlar, makaleler, alıntılar, kelimeler ve görevler tek " +
                    "indeksten aranıyor.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            state.results.isEmpty() -> Text(
                text = "Sonuç yok.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.results, key = { it.id }) { entry ->
                    EntryCard(
                        entry = entry,
                        onClick = {
                            when (entry.type) {
                                EntryType.NOTE -> onOpenNote(entry.id)
                                EntryType.ARTICLE -> onOpenArticle(entry.id)
                                // Alıntı, alındığı makaleyi açar; aksi hâlde
                                // sonuca dokunmak hiçbir şey yapmıyordu.
                                // Kaynak "article:34;color=…": sayıyı
                                // ortak çözücü ayıklıyor, renk kuyruğu
                                // sayıyı bozmasın. Yalnız makale işareti:
                                // kitap/film kimliği makale diye açılmasın.
                                EntryType.HIGHLIGHT -> entry.source
                                    ?.takeIf {
                                        HighlightRef.kind(it) == HighlightRef.KIND_ARTICLE
                                    }
                                    ?.let(HighlightRef::sourceId)
                                    ?.let(onOpenArticle)
                                else -> Unit
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Kartın resmi. Dosyadan okuma ana iş parçacığında yapılmıyor: listede on
 * kart varsa on JPEG açılıyor ve kaydırma takılıyor.
 *
 * Resim kayıttan sonra iniyor: yeni kaydedilen makalede bir süre daha
 * bakılıyor, yoksa satır sayfadan çıkılana kadar resimsiz kalıyordu.
 */
@Composable
private fun articleImage(entryId: Long, createdAt: Long, preview: (Long) -> File?): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, entryId) {
        while (true) {
            value = withContext(Dispatchers.IO) {
                preview(entryId)
                    ?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
                    ?.asImageBitmap()
            }
            if (value != null || System.currentTimeMillis() - createdAt > PREVIEW_WAIT_MS) break
            delay(PREVIEW_RETRY_MS)
        }
    }
    return state.value
}

/** Yeni kaydedilen makalenin resmi en çok bu kadar bekleniyor. */
private const val PREVIEW_WAIT_MS = 60_000L
private const val PREVIEW_RETRY_MS = 2_000L

/** Akışlara ulaşılamadı: bağlantı yoksa onu, varsa yalnız olmadığını söyler. */
private fun feedErrorText(context: Context): String {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val online = manager?.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    return if (online) "Yenilenemedi" else "İnternet yok"
}

/** Adresin görünen adı: "www." ve yol atılıyor. */
private fun siteOf(source: String?): String? = source
    ?.substringAfter("://")
    ?.substringBefore('/')
    ?.removePrefix("www.")
    ?.takeIf { it.isNotBlank() }

@Composable
private fun EntryCard(
    entry: Entry,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }

    MerkezCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(MerkezSpacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            // İşaretin rengi: mavi bilmediğin kelime, kırmızı ifade.
            // Uygulamanın en ayırt edici fikri, tam da onu tutan listede
            // görünmüyordu.
            HighlightRef.color(entry.source)?.let { color ->
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp, top = 4.dp)
                        .size(width = 4.dp, height = 34.dp)
                        .clip(CircleShape)
                        .background(highlightPaint(color)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title.ifBlank { "(başlıksız)" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.body.isNotBlank()) {
                    Text(
                        text = entry.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val meta = buildList {
                    add(typeLabel(entry.type))
                    entry.tags.forEach { add("#${it.name}") }
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (onDelete != null) {
                Box {
                    MerkezIconButton(onClick = { menuOpen = true }, tip = "Seçenekler") {
                        Icon(MerkezIcons.MoreVert, contentDescription = "Seçenekler")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Sil") },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun typeLabel(type: EntryType): String = when (type) {
    EntryType.NOTE -> "Not"
    EntryType.ARTICLE -> "Makale"
    EntryType.DOCUMENT -> "Doküman"
    EntryType.HIGHLIGHT -> "Alıntı"
    EntryType.WORD -> "Kelime"
    EntryType.TASK -> "Görev"
    EntryType.NEWS -> "Haber"
}

/** Kaydedilmeye hazır bekleyen bir yazı. */
private data class ArticleSuggestion(
    val title: String,
    val note: String,
    val url: String,
)

/**
 * Öneri listesi.
 *
 * Pocket'ın keşif akışı uygulamayla birlikte kapandı; yerine koyacak bir
 * kaynak yok. Bu yüzden liste elle seçilmiş ve uygulamanın içinde duruyor:
 * verimlilik ve zaman yönetimi üzerine, yıllardır yerinde duran yazılar.
 */
private val ARTICLE_SUGGESTIONS = listOf(
    ArticleSuggestion(
        title = "Maker's Schedule, Manager's Schedule",
        note = "Paul Graham · gün neden parçalanınca iş çıkmıyor",
        url = "https://www.paulgraham.com/makersschedule.html",
    ),
    ArticleSuggestion(
        title = "Good and Bad Procrastination",
        note = "Paul Graham · her erteleme kötü değil",
        url = "https://www.paulgraham.com/procrastination.html",
    ),
    ArticleSuggestion(
        title = "Life is Short",
        note = "Paul Graham · zamanın gerçekten neye gittiği",
        url = "https://www.paulgraham.com/vb.html",
    ),
    ArticleSuggestion(
        title = "How to Do Great Work",
        note = "Paul Graham · uzun ve sindire sindire okunacak",
        url = "https://www.paulgraham.com/greatwork.html",
    ),
    ArticleSuggestion(
        title = "Why Procrastinators Procrastinate",
        note = "Wait But Why · ertelemenin içeriden anlatımı",
        url = "https://waitbutwhy.com/2013/10/why-procrastinators-procrastinate.html",
    ),
    ArticleSuggestion(
        title = "Your Life in Weeks",
        note = "Wait But Why · ömrü tek sayfada görmek",
        url = "https://waitbutwhy.com/2014/05/life-weeks.html",
    ),
    ArticleSuggestion(
        title = "Hell Yeah or No",
        note = "Derek Sivers · neye evet denir",
        url = "https://sive.rs/hyn",
    ),
    ArticleSuggestion(
        title = "Structured Procrastination",
        note = "John Perry · ertelemeyi işe koşmak",
        url = "https://www.structuredprocrastination.com/",
    ),
)

/** "Kaynak · 8 dk · 3 gün önce"; bilinmeyen parça yazılmaz. */
private fun feedMeta(item: FeedItem): String {
    val parts = mutableListOf(item.source)
    // Özet akışlarında yazının boyu bilinmiyor; tahmin yazılmıyor.
    if (item.words > 0) parts += "${FeedText.readingMinutes(item.words)} dk"
    if (item.published > 0L) {
        parts += FeedText.ageLabel(item.published, System.currentTimeMillis(), ZoneId.systemDefault())
    }
    return parts.joinToString(" · ")
}

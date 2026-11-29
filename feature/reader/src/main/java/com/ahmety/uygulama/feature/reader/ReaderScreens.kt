package com.ahmety.uygulama.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import android.graphics.BitmapFactory
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.ai.OpenAiClient
import com.ahmety.uygulama.core.ai.WorkBriefStore
import com.ahmety.uygulama.core.lookup.SelectionDialogs
import com.ahmety.uygulama.core.lookup.SelectionLookup
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.HighlightableParagraph
import com.ahmety.uygulama.core.designsystem.PendingHighlight
import com.ahmety.uygulama.core.designsystem.ReaderDisplayDialog
import com.ahmety.uygulama.core.designsystem.ReaderPrefs
import com.ahmety.uygulama.core.designsystem.SelectionPreview
import com.ahmety.uygulama.core.model.Entry
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SaveArticleUiState(
    val saving: Boolean = false,
    val message: String? = null,
    val savedEntryId: Long? = null,
)

@HiltViewModel
class SaveArticleViewModel @Inject constructor(
    private val readerRepository: ReaderRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SaveArticleUiState())
    val uiState: StateFlow<SaveArticleUiState> = _uiState.asStateFlow()

    fun save(url: String) {
        if (_uiState.value.saving) return
        _uiState.value = SaveArticleUiState(saving = true)
        viewModelScope.launch {
            when (val result = readerRepository.saveFromUrl(url)) {
                is SaveArticleResult.Saved -> _uiState.value = SaveArticleUiState(
                    message = "Kaydedildi: ${result.title}",
                    savedEntryId = result.entryId,
                )

                is SaveArticleResult.Failed -> _uiState.value = SaveArticleUiState(
                    message = result.reason,
                )
            }
        }
    }

    fun reset() {
        _uiState.value = SaveArticleUiState()
    }
}

/** URL yapıştırıp makale kaydetme kutusu. */
@Composable
fun SaveArticleDialog(
    onDismiss: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: SaveArticleViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var url by remember { mutableStateOf("") }

    LaunchedEffect(state.savedEntryId) {
        state.savedEntryId?.let {
            viewModel.reset()
            onSaved(it)
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!state.saving) {
                viewModel.reset()
                onDismiss()
            }
        },
        title = { Text("Makale kaydet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Adresi yapıştır; sayfa indirilir, okunabilir hâle " +
                        "getirilir ve çevrimdışı saklanır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("https://…") },
                    singleLine = true,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.saving) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 4.dp))
                }
                state.message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank() && !state.saving,
                onClick = { viewModel.save(url) },
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            TextButton(enabled = !state.saving, onClick = {
                viewModel.reset()
                onDismiss()
            }) {
                Text("Kapat")
            }
        },
    )
}

@HiltViewModel
class ArticleViewModel @Inject constructor(
    private val entryRepository: EntryRepository,
    private val readerRepository: ReaderRepository,
    openAi: OpenAiClient,
    briefs: WorkBriefStore,
) : ViewModel() {

    private val _entry = MutableStateFlow<Entry?>(null)
    val entry: StateFlow<Entry?> = _entry.asStateFlow()

    /**
     * Seçim kutusunun arkası: karşılık, soru, kart. E-kitapla aynı
     * modülden — Pocket bir süre kalemlerden ibaret bir kutuyla kaldı,
     * çünkü kutu her okuyucuda ayrı kurulmuştu.
     */
    val words = SelectionLookup(openAi, briefs, viewModelScope) { _entry.value?.title.orEmpty() }

    /** Bu sayfada işaretli kelime/öbek (küçük harf) -> renk. */
    private val _colors = MutableStateFlow<Map<String, HighlightColor>>(emptyMap())
    val colors: StateFlow<Map<String, HighlightColor>> = _colors.asStateFlow()

    /** Yazının başındaki görsel; kaydederken indirilmişse. */
    private val _cover = MutableStateFlow<ImageBitmap?>(null)
    val cover: StateFlow<ImageBitmap?> = _cover.asStateFlow()

    private var articleId: Long = 0L

    fun load(id: Long) {
        articleId = id
        viewModelScope.launch {
            _entry.value = entryRepository.getById(id)
            refresh()
            // Dosyadan okuma ana iş parçacığında yapılmıyor: küçük bir JPEG
            // bile açılırken kaydırmayı takıyor.
            _cover.value = withContext(Dispatchers.IO) {
                readerRepository.previewImage(id)
                    ?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    ?.asImageBitmap()
            }
        }
    }

    /**
     * Kelimeyi işaretler ya da rengini değiştirir.
     *
     * Kitaptaki işaretlemeyle aynı davranış: aynı kelime başka bir
     * cümlede de işaretlenirse o cümle de saklanıyor, çünkü bir kelimenin
     * birden çok anlamı olabiliyor.
     */
    fun highlight(word: String, contextSentence: String, color: HighlightColor) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val marks = marks()
            val existing = marks.firstOrNull { it.title.equals(trimmed, ignoreCase = true) }
            val source = HighlightRef.encode(HighlightRef.KIND_ARTICLE, articleId, color)
            val sentence = contextSentence.trim()

            if (existing == null) {
                entryRepository.createEntry(
                    type = EntryType.HIGHLIGHT,
                    title = trimmed,
                    body = sentence,
                    source = source,
                )
            } else {
                if (HighlightRef.color(existing.source) != color) {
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

    fun removeHighlight(word: String) {
        val trimmed = word.trim()
        viewModelScope.launch {
            marks()
                .firstOrNull { it.title.equals(trimmed, ignoreCase = true) }
                ?.let { entryRepository.deleteEntry(it.id) }
            refresh()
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
        _colors.value = marks()
            .mapNotNull { entry ->
                val color = HighlightRef.color(entry.source) ?: return@mapNotNull null
                entry.title.lowercase() to color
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
 */
@Composable
fun ArticleRoute(
    entryId: Long,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ArticleViewModel = hiltViewModel(),
) {
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    val colors by viewModel.colors.collectAsStateWithLifecycle()
    val cover by viewModel.cover.collectAsStateWithLifecycle()
    LaunchedEffect(entryId) { viewModel.load(entryId) }

    var pending by remember { mutableStateOf<PendingHighlight?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }

    // Kitap okuyucusuyla aynı tercihler. İki okuma ekranının ayrı
    // davranması için bir sebep yoktu; makale tarafında hiç ayar yoktu.
    val context = LocalContext.current
    val prefs = remember { ReaderPrefs(context) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var fontSize by remember { mutableStateOf(prefs.fontSizeSp) }
    var marginDp by remember { mutableStateOf(prefs.marginDp) }
    var showDisplay by remember { mutableStateOf(false) }

    val article = entry ?: return

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = marginDp.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Sayfanın kendi kapak görseli. Süs olsun diye duruyor:
            // yazının hangi yazı olduğunu bir bakışta hatırlatıyor.
            cover?.let { image ->
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
            Text(
                text = article.title,
                style = MaterialTheme.typography.headlineMedium,
                color = theme.text,
            )
            article.source?.let { source ->
                Text(
                    text = source.substringAfter("://").substringBefore('/')
                        .removePrefix("www."),
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.text.copy(alpha = 0.65f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (colors.isEmpty()) {
                        "Kelimeye çift dokun → işaretle"
                    } else {
                        "${colors.size} işaret"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.text.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showDisplay = true }) {
                    Icon(
                        MerkezIcons.TextSize,
                        contentDescription = "Görünüm",
                        tint = theme.text.copy(alpha = 0.75f),
                    )
                }
            }

            article.body.split("\n\n").forEach { paragraph ->
                HighlightableParagraph(
                    raw = paragraph,
                    colors = colors,
                    textColor = theme.text,
                    fontSizeSp = fontSize,
                    onSelection = { text, sentence ->
                        pending = PendingHighlight(text, sentence)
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
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )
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

    SelectionDialogs(
        request = pending,
        current = pending?.let { colors[it.word.lowercase()] },
        lookup = viewModel.words,
        onPick = { color, keepContext ->
            pending?.let { request ->
                viewModel.highlight(
                    word = request.word,
                    contextSentence = if (keepContext) request.sentence else "",
                    color = color,
                )
            }
            pending = null
        },
        onRemove = {
            pending?.let { viewModel.removeHighlight(it.word) }
            pending = null
        },
        onDismiss = { pending = null },
    )
}

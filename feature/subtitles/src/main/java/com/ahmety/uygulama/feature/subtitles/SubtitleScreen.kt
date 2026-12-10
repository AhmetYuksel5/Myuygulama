package com.ahmety.uygulama.feature.subtitles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.ExpandableSettingsGroup
import com.ahmety.uygulama.core.designsystem.InlineEmpty
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.MerkezBottomActionBar
import com.ahmety.uygulama.core.designsystem.MerkezCard
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezReadingType
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.SettingsChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusPill
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsRow
import kotlin.math.roundToInt

/**
 * Film izlemeden önce hazırlık.
 *
 * Filmin adı yazılıyor; aynı sürüme ait öğrenilen dildeki ve Türkçe
 * altyazı indiriliyor, öğrenilen dildekinden seviyene göre bilmediğin
 * kelimeler ve ifadeler çıkarılıyor. Listeyi onaylayınca destene giriyor ve
 * filmi izlemeden önce çalışabiliyorsun.
 */
@Composable
fun SubtitleRoute(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: SubtitleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val snackbar = rememberMerkezSnackbar()
    val focus = LocalFocusManager.current

    // Ayarlar tek bir paylaşılan kayıtta; ekran öne her geldiğinde yeniden
    // okuyoruz ki uyarı kartı eski durumda takılı kalmasın.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshConfigured() }

    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.show(it)
            viewModel.consumeNotice()
        }
    }

    val inputsEnabled = state.configured && !state.busy
    val search = {
        focus.clearFocus()
        viewModel.prepare()
    }
    val chosenCount = state.picks.count { it.text in state.chosen }
    val wordCount = state.picks.count { !it.sentence }
    // Grup adı her yeniden çizimde iki kez aranıyordu; sonuç değişmedikçe
    // bir kez hesaplanıyor.
    val match = remember(state.pair) {
        state.pair?.let { pair ->
            val turkish = pair.turkish ?: return@let MatchState.None
            val group = ReleaseMatch.groupOf(pair.english.release)
            if (group != null && group == ReleaseMatch.groupOf(turkish.release)) MatchState.Same else MatchState.Different
        }
    }

    MerkezScreen(
        title = "Altyazı arama",
        modifier = modifier,
        onBack = onBack,
        actions = {
            IconButton(onClick = { showSettings = true }) {
                Icon(MerkezIcons.Settings, contentDescription = "Altyazı ayarları")
            }
        },
        bottomBar = {
            if (state.pair != null) {
                MerkezBottomActionBar(
                    primaryLabel = "Seçilenleri ekle ($chosenCount)",
                    onPrimary = viewModel::save,
                    primaryEnabled = chosenCount > 0 && !state.busy,
                    // Film yalnız okumak için de eklenebilmeli: kelime
                    // seçmek zorunda değilsin. Eklendiyse düğme kalkıyor ki
                    // aynı film iki kez eklenmesin.
                    secondaryLabel = if (state.savedMovieId == null) "Kitaplığa ekle" else null,
                    onSecondary = if (state.savedMovieId == null) viewModel::saveFilm else null,
                )
            }
        },
    ) {
        if (!state.configured) {
            item(key = "baglan") {
                StatusCard(
                    title = "OpenSubtitles hesabı bağlı değil",
                    tone = StatusTone.Neutral,
                    actionLabel = "Bağla",
                    onAction = { showSettings = true },
                    modifier = Modifier.padding(bottom = MerkezSpacing.sm),
                )
            }
        }

        item(key = "form") {
            SettingsGroup {
                // Öğrenilen dil: altyazının hangi dilde indirileceği. Türkçe
                // tarafı sabit, karşılaştırmak için o duruyor.
                // On iki dil yan yana sığmıyor: satırda seçili dil, dokununca liste.
                SettingsChoiceRow(
                    title = "Öğrendiğin dil",
                    choices = SubtitleLanguage.entries.map { Choice(it, it.label) },
                    selected = state.language,
                    onSelect = viewModel::onLanguageChange,
                    enabled = inputsEnabled,
                )
                Row(
                    modifier = Modifier
                        .settingsRow()
                        .fillMaxWidth()
                        .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                ) {
                    SubtitleField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChange,
                        label = "Film adı",
                        enabled = inputsEnabled,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onImeAction = { if (state.query.isNotBlank()) search() },
                        modifier = Modifier.weight(1f),
                    )
                    SubtitleField(
                        value = state.year,
                        onValueChange = viewModel::onYearChange,
                        label = "Yıl",
                        placeholder = "isteğe bağlı",
                        enabled = inputsEnabled,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Search,
                        ),
                        onImeAction = { if (state.query.isNotBlank()) search() },
                        modifier = Modifier.width(YearFieldWidth),
                    )
                }
                // Zorluk indirmeden sonra da oynatılabiliyor: bırakınca
                // liste yeni eşikle yeniden kuruluyor, yeniden indirme yok.
                SettingsSliderRow(
                    title = "Zorluk",
                    value = state.difficulty.toFloat(),
                    onValueChange = { viewModel.onDifficultyChange(it.roundToInt()) },
                    onValueChangeFinished = viewModel::applyDifficulty,
                    valueRange = 0f..100f,
                    valueLabel = { value ->
                        val bucket = difficultyWord(value.roundToInt())
                        // Eklemeden sonra liste boşalıyor; o an "0 kelime"
                        // demek yanıltır, sayı yalnız liste ya da "bir şey
                        // çıkmadı" iletisi varken gösteriliyor.
                        val counted = state.pair != null && !state.busy &&
                            (state.picks.isNotEmpty() || state.message != null)
                        if (counted) "$bucket · $wordCount kelime" else bucket
                    },
                    startLabel = "Kolay",
                    endLabel = "Zor",
                    enabled = inputsEnabled,
                )
            }
        }

        item(key = "getir") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MerkezSpacing.sm)
                    .heightIn(min = MerkezSizes.touch),
                verticalArrangement = Arrangement.Center,
            ) {
                if (state.busy) {
                    InlineProgress(state.step, modifier = Modifier.padding(vertical = MerkezSpacing.sm))
                } else {
                    val searchEnabled = state.configured && state.query.isNotBlank()
                    val searchModifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MerkezSizes.touch)
                    // Sonuç gelince birincil eylem alttaki "Seçilenleri ekle";
                    // ekranda iki dolu düğme olmasın diye arama ikincile iniyor.
                    if (state.pair == null) {
                        Button(onClick = search, enabled = searchEnabled, modifier = searchModifier) {
                            Text("Altyazıları getir")
                        }
                    } else {
                        OutlinedButton(onClick = search, enabled = searchEnabled, modifier = searchModifier) {
                            Text("Altyazıları getir")
                        }
                    }
                }
            }
        }

        state.message?.let { message ->
            item(key = "mesaj") {
                if (state.failed) {
                    MerkezCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = MerkezSpacing.sm),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        ErrorState(
                            message = message,
                            detail = state.detail,
                            actionLabel = when (state.errorAction) {
                                SubtitleErrorAction.Settings -> "Ayarları aç"
                                SubtitleErrorAction.Retry -> "Yeniden dene"
                                null -> null
                            },
                            onAction = when (state.errorAction) {
                                SubtitleErrorAction.Settings -> ({ showSettings = true })
                                SubtitleErrorAction.Retry -> search
                                null -> null
                            },
                            inline = true,
                        )
                    }
                } else {
                    InlineEmpty(message)
                }
            }
        }

        val pair = state.pair
        if (pair == null) {
            if (!state.busy && state.message == null && state.configured) {
                item(key = "bos") { InlineEmpty("Film adını yazıp altyazıları getir") }
            }
        } else {
            item(key = "film") {
                MerkezCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MerkezSpacing.sm),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        text = pair.movie + if (pair.year > 0) " (${pair.year})" else "",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(
                            start = MerkezSpacing.md,
                            end = MerkezSpacing.md,
                            top = MerkezSpacing.sm,
                        ),
                    )
                    when (match) {
                        MatchState.Same -> StatusLine("Türkçe altyazı da var · zamanlama uyumlu", StatusTone.Ok)
                        MatchState.Different ->
                            StatusLine("Türkçe altyazı farklı sürüm; zamanlama kayabilir", StatusTone.Warning)
                        else -> StatusLine("Türkçe altyazı yok", StatusTone.Neutral)
                    }
                }
            }
            item(key = "surum") {
                // Ham sürüm adları çoğu zaman gerekmiyor; zamanlama kayarsa
                // hangi kopyayı indireceğini bilmek için burada duruyor.
                ExpandableSettingsGroup(title = "Sürüm ayrıntıları") {
                    ReleaseRow("${state.language.label} altyazı", pair.english.release)
                    ReleaseRow("Türkçe altyazı", pair.turkish?.release ?: "Yok")
                }
            }

            if (state.picks.isNotEmpty()) {
                item(key = "baslik") {
                    val allChosen = chosenCount == state.picks.size
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = MerkezSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${state.picks.size} öğe · $chosenCount seçili",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = if (allChosen) viewModel::selectNone else viewModel::selectAll,
                            enabled = !state.busy,
                        ) { Text(if (allChosen) "Hiçbirini" else "Tümünü seç") }
                    }
                }
                // Önek şart: sabit öğelerin anahtarları ("film", "form"…)
                // aynı zamanda İngilizce kelime; listede o kelime çıkınca
                // LazyColumn aynı anahtarı iki kez görüp çöküyordu.
                items(state.picks, key = { "pick:" + it.text }) { pick ->
                    PickRow(
                        pick = pick,
                        checked = pick.text in state.chosen,
                        enabled = !state.busy,
                        onToggle = { viewModel.toggle(pick) },
                    )
                }
            }
        }
    }

    if (showSettings) {
        SubtitleSettingsSheet(
            onDismiss = {
                showSettings = false
                viewModel.refreshConfigured()
            },
            onChanged = viewModel::refreshConfigured,
        )
    }
}

/** Türkçe altyazının öğrenilen dildekiyle aynı sürümden olup olmadığı. */
private enum class MatchState { Same, Different, None }

/** Yıl alanı dört rakam ve etiket için yeter; film adı geri kalanı alıyor. */
private val YearFieldWidth = 120.dp

/**
 * Zorluk puanının kelimesi. Kaydırıcıda ham sayı (60) bir şey
 * söylemiyordu; kova kelimesi ne beklemen gerektiğini söylüyor.
 */
private fun difficultyWord(value: Int): String = when {
    value < 40 -> "Kolay"
    value < 60 -> "Orta"
    value < 80 -> "Zor"
    else -> "Çok zor"
}

/**
 * Kit alanının devre dışı bırakılabilen ikizi.
 *
 * Hesap bağlı değilken film adı yazılabiliyordu ama hiçbir şey
 * getirilemiyordu; kitin alanı `enabled` almadığı için burada aynı
 * görünümde küçük bir kopya var.
 */
@Composable
private fun SubtitleField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    keyboardOptions: KeyboardOptions,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = placeholder?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        enabled = enabled,
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        keyboardOptions = keyboardOptions,
        keyboardActions = KeyboardActions(onSearch = { onImeAction() }),
    )
}

/** Sürüm ayrıntılarında bir satır: hangi altyazı, ham sürüm adı. */
@Composable
private fun ReleaseRow(title: String, release: String) {
    Column(
        modifier = Modifier
            .settingsRow()
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowTwoLine)
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
        verticalArrangement = Arrangement.Center,
    ) {
        // Satır başlığı: temanın varsayılan arayüz yazısı (Manrope 16).
        Text(title)
        Text(
            release.ifBlank { "Adsız" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Listedeki bir öğe: kelime ya da zor ifade.
 *
 * İşaret kutusu şart: "hepsini ekle"den başka seçenek olmayınca istemediğin
 * kelimeyi çıkarmanın yolu kalmıyordu. Hepsi seçili başlıyor, çıkarmak sana
 * kalıyor. Bütün satır dokunma alanı: küçük kutuyu tutturmak zordu.
 *
 * Kelime ve ifade filmden okunan metin olduğu için okuma yazı tipiyle
 * (Literata) dizilir; arayüz yazısıyla karışmasın.
 */
@Composable
private fun PickRow(
    pick: SubtitlePick,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = MerkezSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(MerkezSpacing.xxs))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pick.text,
                style = if (pick.sentence) {
                    MerkezReadingType.body(15.sp)
                } else {
                    MerkezReadingType.bodyStrong(16.sp)
                },
            )
            if (!pick.sentence && pick.context.isNotBlank()) {
                Text(
                    text = pick.context,
                    style = MerkezReadingType.body(14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!pick.sentence && pick.count > 1) {
                Spacer(Modifier.height(MerkezSpacing.xxs))
                Text(
                    text = "${pick.count} kez",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Ham puan yerine kelime: eşiği neye göre kaydıracağını sayıdan
        // çok "zor / çok zor" söylüyor.
        val word = difficultyWord(pick.difficulty)
        StatusPill(word, if (pick.difficulty >= 80) StatusTone.Warning else StatusTone.Neutral)
    }
}

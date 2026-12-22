package com.ahmety.uygulama.feature.vocab

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ahmety.uygulama.core.ai.LearnLanguage
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.ExpandableSettingsGroup
import com.ahmety.uygulama.core.designsystem.InfoButton
import com.ahmety.uygulama.core.designsystem.InfoSheet
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.MerkezActionSheet
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezReadingType
import com.ahmety.uygulama.core.designsystem.MerkezSegmented
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSnackbarHost
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsStepperRow
import com.ahmety.uygulama.core.designsystem.SheetAction
import com.ahmety.uygulama.core.designsystem.SheetSection
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.WordCard
import com.ahmety.uygulama.core.designsystem.parseCollocations
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.core.model.VocabSource
import com.ahmety.uygulama.core.model.VocabWord
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Süzgeç
// ---------------------------------------------------------------------------

/**
 * Kaynak ve tür süzgeci tek pencerede.
 *
 * Eskiden kaynak başlığa dokununca açılan bir listeydi, tür ise başlıktaki
 * üç durumlu bir kare simgeydi; simgenin ne yaptığı ilk basışta
 * anlaşılmıyordu. Seçim canlı uygulanıyor, pencere açık kalıyor: kaynak ve
 * tür birlikte ayarlanabilsin.
 */
@Composable
internal fun FilterSheet(
    state: VocabUiState,
    onPick: (VocabFilter) -> Unit,
    onPen: (VocabPen) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val filter = state.filter
    val groups = buildList {
        add(Triple("Tümü", state.totalCountAllSources(), VocabFilter()))
        listOf(
            VocabSource.BOOK to state.bookCount,
            VocabSource.SUBTITLE to state.subtitleCount,
            VocabSource.ARTICLE to state.articleCount,
            VocabSource.MANUAL to state.manualCount,
            VocabSource.LIST to state.listCount,
            VocabSource.SELECTION to state.selectionCount,
        ).forEach { (source, count) ->
            // Boş kaynak listede yer kaplamasın; ama seçiliyse görünmeli ki
            // neyin seçili olduğu belli olsun.
            val selected = filter.sourceName.isBlank() && !filter.orphan && filter.source == source
            if (count > 0 || selected) add(Triple(source.groupLabel(), count, VocabFilter(source = source)))
        }
        // Kaynağı silinmiş kelimeler; buradan toplu temizlenebilsinler.
        if (state.orphanCount > 0 || filter.orphan) {
            add(Triple("Kaynağı silinmiş", state.orphanCount, VocabFilter(orphan = true)))
        }
    }

    MerkezSheet(onDismiss = onDismiss, edgeToEdge = true) {
        // Sıfırla başlıkta: eser listesi uzayınca en alttaki düğmeye kaydırmak gerekiyordu.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = MerkezSpacing.gutter, end = MerkezSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Süzgeç",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            MerkezTextButton(onClick = onReset, enabled = !filter.isDefault) { Text("Sıfırla") }
        }
        SectionHeader("Tür", Modifier.padding(start = MerkezSpacing.xxs))
        MerkezSegmented(
            options = listOf(VocabPen.BOTH, VocabPen.BLUE, VocabPen.RED),
            selected = filter.pen,
            onSelect = onPen,
            label = { it.label },
            dot = { pen ->
                when (pen) {
                    VocabPen.BOTH -> null
                    VocabPen.BLUE -> penColor(false)
                    VocabPen.RED -> penColor(true)
                }
            },
            modifier = Modifier.padding(horizontal = MerkezSpacing.gutter),
        )
        SectionHeader("Kaynak", Modifier.padding(start = MerkezSpacing.xxs))
        groups.forEach { (label, count, target) ->
            val selected = filter.sourceName.isBlank() &&
                filter.source == target.source &&
                filter.orphan == target.orphan
            RadioRow(label, count, selected) { onPick(target) }
        }
        // Tek tek eserler: "şu kitaptan" ya da "şu filmden" çalışmak.
        if (state.sources.isNotEmpty()) {
            SectionHeader("Eserler", Modifier.padding(start = MerkezSpacing.xxs))
            state.sources.forEach { (source, name) ->
                val selected = filter.sourceName == name && filter.source == source
                RadioRow(name, state.sourceCounts[source to name], selected) {
                    onPick(VocabFilter(source = source, sourceName = name))
                }
            }
        }
    }
}

/**
 * 'Tümü' satırındaki sayı. Kaynak sayaçları kaleme göre süzülmüş bütün
 * kelimeler üzerinden; seçili kaynağın toplamı değil, hepsinin toplamı.
 */
private fun VocabUiState.totalCountAllSources(): Int =
    bookCount + subtitleCount + articleCount + manualCount + listCount + selectionCount

/** Seçim listesindeki satır: bütün satır dokunulur, sağda radyo düğmesi. */
@Composable
private fun RadioRow(label: String, count: Int?, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = MerkezSpacing.gutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
    ) {
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RadioButton(selected = selected, onClick = null)
    }
}

// ---------------------------------------------------------------------------
// Kelime ekle
// ---------------------------------------------------------------------------

/**
 * Elle kelime ekleme ve dosyadan liste yükleme.
 *
 * Kaynağı olmayan kelimeler için: aklına gelen, birinden duyduğun, uygulama
 * dışında bir yerde gördüğün. Tür yazdıkça kendiliğinden belirleniyor —
 * tek kelime 'Kelime', boşluklu 'İfade' — ama elle değiştirilebiliyor.
 * Toplu ekleme de aynı kapıdan: "ekle" bir tane de olabilir yüz tane de.
 */
@Composable
internal fun AddWordSheet(
    importState: WordListImportUiState,
    onPickFile: () -> Unit,
    onAdd: (text: String, passage: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    // Kullanıcı türe dokunmadıysa yazılana bakarak belirleniyor.
    var override by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val passage = override ?: text.trim().any { it.isWhitespace() }

    MerkezSheet(onDismiss = onDismiss, title = "Kelime ekle") {
        val close = rememberCloseSheet()
        val add = {
            if (text.isNotBlank()) {
                val value = text
                close { onAdd(value, passage) }
            }
        }
        MerkezTextField(
            value = text,
            onValueChange = { text = it },
            label = "Kelime ya da ifade",
            onImeAction = add,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "Tür",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MerkezSegmented(
            options = listOf(false, true),
            selected = passage,
            onSelect = { override = it },
            label = ::penLabel,
        )
        MerkezButton(
            onClick = add,
            enabled = text.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(MerkezSizes.touch),
        ) { Text("Ekle") }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsActionRow(
                title = "Dosyadan liste yükle",
                icon = MerkezIcons.Folder,
                enabled = !importState.busy,
                onClick = onPickFile,
                modifier = Modifier.weight(1f),
            )
            InfoButton(
                InfoSpec(
                    title = "Dosya biçimi",
                    text = "Dosya .txt ya da .csv olabilir. İlk satır listenin adı, " +
                        "sonraki her satır bir kelime.",
                ),
            )
        }
        if (importState.busy) {
            InlineProgress("Yükleniyor…")
        }
        importState.message?.let { message ->
            StatusLine(
                text = message,
                tone = if (importState.failed) StatusTone.Error else StatusTone.Ok,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Toplu silme
// ---------------------------------------------------------------------------

/**
 * Listedekilerin hepsini silme onayı. Kapsam ayrı satırlarda yazıyor:
 * tek cümlede "kaynak, kalem, bölme" sıralanınca neyin silineceği
 * okunmuyordu. Elli kelimeden çoğunda ikinci bir onay isteniyor; bu işlem
 * geri alınamıyor.
 */
@Composable
internal fun PurgeDialog(
    state: VocabUiState,
    count: Int,
    query: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var sure by remember { mutableStateOf(false) }
    val needsSure = count > 50
    MerkezConfirmDialog(
        title = "$count kelime silinsin mi?",
        confirmLabel = "Sil",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        confirmEnabled = !needsSure || sure,
    ) {
        val body = MaterialTheme.typography.bodyMedium
        Text("Kaynak: ${scopeLabel(state.filter)}", style = body)
        Text("Tür: ${state.filter.pen.label}", style = body)
        Text("Durum: ${state.mode.label}", style = body)
        if (query.isNotEmpty()) Text("Arama: “$query”", style = body)
        Text("Kitaptaki işaretler ve tekrar geçmişi de silinir. Geri alınamaz.", style = body)
        if (needsSure) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MerkezSizes.touch)
                    .toggleable(value = sure, role = Role.Checkbox, onValueChange = { sure = it }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = sure, onCheckedChange = null)
                Text(
                    "Evet, hepsini sil",
                    modifier = Modifier.padding(start = MerkezSpacing.xs),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Kelime ayarları
// ---------------------------------------------------------------------------

/**
 * Kelime destesinin ayarları. Ayrı sayfa değil alt pencere: üç ayar için
 * sekmeden çıkıp dönmeye değmiyor. Saklanan değerler, aralıklar ve adımlar
 * eskisiyle aynı; yalnız gösterim insan diline çevrildi.
 */
@Composable
internal fun VocabSettingsSheet(
    threshold: Int,
    onThresholdChange: (Int) -> Unit,
    fontScale: Int,
    onFontScaleChange: (Int) -> Unit,
    dailyNew: Int,
    onDailyNewChange: (Int) -> Unit,
    levelOf: (LearnLanguage) -> Int,
    onLevelChange: (LearnLanguage, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    // Kaydırırken canlı değer; saklama parmak kalkınca. Her ara değerde
    // yazmak tercih dosyasını gereksiz yere döndürüyordu.
    var liveThreshold by remember(threshold) { mutableFloatStateOf(threshold.toFloat()) }
    var liveScale by remember(fontScale) { mutableFloatStateOf(fontScale.toFloat()) }
    var showInfo by remember { mutableStateOf(false) }

    MerkezSheet(onDismiss = onDismiss, title = "Kelime ayarları") {
        // Seviye dil başına: Arapçaya yeni başlayan İngilizcede ileri olabilir.
        var language by rememberSaveable { mutableStateOf(LearnLanguage.ENGLISH) }
        var liveLevel by remember(language) { mutableFloatStateOf(levelOf(language).toFloat()) }
        SettingsGroup(title = "Seviye") {
            SettingsChoiceRow(
                title = "Dil",
                choices = LearnLanguage.entries.map { Choice(it, it.label) },
                selected = language,
                onSelect = { language = it },
            )
            SettingsSliderRow(
                title = "Seviyem",
                value = liveLevel,
                onValueChange = { liveLevel = it },
                onValueChangeFinished = { onLevelChange(language, liveLevel.roundToInt()) },
                valueRange = 1f..10f,
                step = 1f,
                valueLabel = { "${it.roundToInt()}/10" },
                startLabel = "Yeni başlayan",
                endLabel = "İleri",
            )
        }
        SettingsGroup(title = "Kart") {
            SettingsSliderRow(
                title = "Kaydırma mesafesi",
                value = liveThreshold,
                onValueChange = { liveThreshold = it },
                onValueChangeFinished = { onThresholdChange(liveThreshold.roundToInt()) },
                valueRange = 20f..160f,
                step = 5f,
                valueLabel = { distanceWord(it.roundToInt()) },
                startLabel = "Kısa",
                endLabel = "Uzun",
            )
            SettingsSliderRow(
                title = "Kart yazı boyutu",
                value = liveScale,
                onValueChange = { liveScale = it },
                onValueChangeFinished = { onFontScaleChange(liveScale.roundToInt()) },
                valueRange = 80f..180f,
                step = 10f,
                valueLabel = { "%${it.roundToInt()}" },
                startLabel = "Küçük",
                endLabel = "Büyük",
                preview = {
                    // Kartın yüzündeki yazı tipiyle örnek: ölçeğin kartta
                    // nasıl duracağı ayarlarken görülsün. Pencereye sığsın
                    // diye kart boyunun yarısından başlıyor.
                    Text(
                        text = "Aa",
                        style = MerkezReadingType.cardWord.copy(
                            fontSize = (PREVIEW_BASE_SP * liveScale / 100f).sp,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
        }
        SettingsGroup(title = "Tekrar") {
            SettingsStepperRow(
                title = "Günlük yeni kelime",
                value = dailyNew,
                onValueChange = onDailyNewChange,
                range = 0..50,
                step = 5,
                valueLabel = { if (it == 0) "Yok" else "$it kelime" },
            )
            SettingsActionRow(
                title = "Tekrar nasıl işler?",
                icon = MerkezIcons.Info,
                onClick = { showInfo = true },
            )
        }
    }
    if (showInfo) {
        InfoSheet(
            spec = InfoSpec(
                title = "Tekrar nasıl işler?",
                text = "Çalıştım dediğin kelime 1, 3, 7, 30 ve 120 gün sonra yeniden " +
                    "karşına gelir. Anlamına bakarak geçtiysen bir sonraki basamağa " +
                    "çıkmaz. 120. günü de geçen kelime öğrenilmiş sayılır.",
            ),
            onDismiss = { showInfo = false },
        )
    }
}

private const val PREVIEW_BASE_SP = 24

/** Kaydırma mesafesinin kelimesi; saklanan değer yoğunluktan bağımsız bir uzunluk. */
private fun distanceWord(value: Int): String = when {
    value <= 35 -> "Çok kısa"
    value <= 60 -> "Kısa"
    value <= 95 -> "Orta"
    value <= 130 -> "Uzun"
    else -> "Çok uzun"
}

// ---------------------------------------------------------------------------
// Soru sor
// ---------------------------------------------------------------------------

/**
 * Kart hakkında serbest soru.
 *
 * Hazır açıklama her zaman yetmiyor: "peki neden böyle deniyor", "ben bunu
 * nerede kullanırım" gibi sorular kalıyor. Kelimenin kendisi, geçtiği cümle
 * ve eser bilgisi soruyla birlikte gidiyor. Cevap üstte, soru alanı altta:
 * klavye açıkken cevap gözden kaybolmasın.
 */
@Composable
internal fun QuestionSheet(
    state: QuestionUiState,
    onAsk: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable(state.word.word) { mutableStateOf("") }
    MerkezSheet(onDismiss = onDismiss, title = "Soru sor", subtitle = state.word.word) {
        if (state.busy || state.answer.isNotBlank() || state.error != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(MerkezSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                ) {
                    if (state.asked.isNotBlank()) {
                        Text(
                            text = state.asked,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.busy) InlineProgress("Düşünüyor…")
                    if (state.answer.isNotBlank()) {
                        // Cevap okunan içerik: kartın gövdesiyle aynı yazı.
                        Text(state.answer, style = MerkezReadingType.cardBody)
                    }
                    state.error?.let { StatusLine(it, StatusTone.Error) }
                }
            }
            if (!state.busy && state.answer.isNotBlank()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MerkezTextButton(onClick = onSave) { Text("Karta kaydet") }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        ) {
            val canAsk = !state.busy && text.isNotBlank()
            MerkezTextField(
                value = text,
                onValueChange = { text = it },
                label = "Soru",
                singleLine = false,
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(
                onClick = { onAsk(text) },
                enabled = canAsk,
                modifier = Modifier.size(MerkezSizes.touch),
            ) {
                Icon(MerkezIcons.Send, contentDescription = "Sor")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Kelime menüsü
// ---------------------------------------------------------------------------

/**
 * Kelime kartına uzun basınca ya da listede ⋮'ye dokununca çıkan menü.
 * Başlıkta kelime ve anlamı: listeden gelindiğinde "bu neydi?" diye
 * kalmasın.
 */
@Composable
internal fun WordMenuSheet(
    word: VocabWord,
    aiReady: Boolean,
    onEdit: () -> Unit,
    onTogglePen: () -> Unit,
    onRefreshBrief: (() -> Unit)?,
    onRefresh: () -> Unit,
    onMoreExamples: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sections = buildList {
        add(
            SheetSection(
                actions = listOf(
                    SheetAction(
                        if (word.isPassage) "İfadeyi düzenle" else "Kelimeyi düzenle",
                        MerkezIcons.Edit,
                        onEdit,
                    ),
                    SheetAction(
                        if (word.isPassage) "Kelime olarak işaretle" else "İfade olarak işaretle",
                        MerkezIcons.Swap,
                        onTogglePen,
                    ),
                ),
            ),
        )
        if (aiReady) {
            add(
                SheetSection(
                    title = "Yapay zekâ",
                    actions = buildList {
                        add(SheetAction("Anlamı yeniden getir", MerkezIcons.Refresh, onRefresh))
                        add(SheetAction("Daha çok örnek", MerkezIcons.Add, onMoreExamples))
                        // Eseri yanlış tanımışsa bilgisini attırmak gerekiyor;
                        // sonraki sorgu yenisini üretiyor.
                        onRefreshBrief?.let {
                            add(SheetAction("Eser bilgisini yenile", MerkezIcons.Book, it))
                        }
                    },
                ),
            )
        }
        add(SheetSection(actions = listOf(SheetAction("Sil", MerkezIcons.Trash, onDelete, destructive = true))))
    }
    MerkezActionSheet(
        onDismiss = onDismiss,
        sections = sections,
        title = word.word,
        subtitle = word.meaning.ifBlank { word.definition }.takeIf { it.isNotBlank() },
    )
}

/** Tek kelime silme onayı: işaret de kalkıyor, bu yüzden geri alınamıyor. */
@Composable
internal fun DeleteWordDialog(word: VocabWord, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MerkezConfirmDialog(
        title = "“${word.word}” silinsin mi?",
        text = "Kitapta ya da filmde bıraktığın işaret de kalkar. Yeniden işaretlersen geri gelir.",
        confirmLabel = "Sil",
        destructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

// ---------------------------------------------------------------------------
// Tam ekran pencereler: listeden açılan kart ve düzenleme
// ---------------------------------------------------------------------------

/**
 * Tam ekran pencerenin üst çubuğu: solda ✕, ortada başlık, sağda eylemler.
 * Kitin üst çubuğu geri oku taşıyor; tam ekran pencere ise bir sayfa değil,
 * kapatılan bir katman — işareti ✕ olmalı.
 */
@Composable
private fun DialogTopBar(
    title: String,
    onClose: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(MerkezSizes.topBar)
            .padding(horizontal = MerkezSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MerkezIconButton(onClick = onClose, tip = "Kapat") {
            Icon(MerkezIcons.Close, contentDescription = "Kapat", modifier = Modifier.size(MerkezSizes.iconSmall))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = MerkezSpacing.xxs)
                .semantics { heading() },
        )
        actions()
    }
}

/**
 * Listeden açılan kart.
 *
 * Destedekinin aynısı, ama açık hâlde ve karar vermeden: listeye "şu
 * kelime neydi" diye bakmaya geliyorsun, sağa sola atmaya değil. Kart
 * etkileşimli: yüzü çevrilebilir, uzun basınca menü açılır.
 */
@Composable
internal fun WordCardDialog(
    word: VocabWord,
    snackbarHost: SnackbarHostState,
    fontScale: Int,
    image: androidx.compose.ui.graphics.ImageBitmap?,
    imaging: Boolean,
    onGenerateImage: (() -> Unit)?,
    enriching: Boolean,
    onEnrich: (() -> Unit)?,
    onAsk: (() -> Unit)?,
    onMoreExamples: (() -> Unit)?,
    onOpenAiKeys: () -> Unit,
    onEdit: () -> Unit,
    onMenu: () -> Unit,
    onDismiss: () -> Unit,
    levelLabel: String? = null,
    exampleHelp: com.ahmety.uygulama.core.designsystem.ExampleHelpers? = null,
) {
    var revealed by rememberSaveable(word.word) { mutableStateOf(true) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                DialogTopBar(
                    title = penLabel(word.isPassage),
                    onClose = onDismiss,
                ) {
                    MerkezIconButton(onClick = onEdit, tip = "Düzenle") {
                        Icon(MerkezIcons.Edit, contentDescription = "Düzenle")
                    }
                    MerkezIconButton(onClick = onMenu, tip = "Kelime seçenekleri") {
                        Icon(MerkezIcons.MoreVert, contentDescription = "Kelime seçenekleri")
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = MerkezSpacing.md,
                            end = MerkezSpacing.md,
                            bottom = MerkezSpacing.md,
                        ),
                ) {
                    WordCard(
                        word = word,
                        tint = Color.Transparent,
                        fontScale = fontScale,
                        image = image,
                        imaging = imaging,
                        onGenerateImage = onGenerateImage,
                        interactive = true,
                        revealed = revealed,
                        onToggleReveal = {
                            revealed = !revealed
                            val empty = word.meaning.isBlank() && word.definition.isBlank()
                            if (revealed && empty && !enriching) onEnrich?.invoke()
                        },
                        onLongPress = onMenu,
                        enriching = enriching,
                        onEnrich = onEnrich,
                        onAsk = onAsk,
                        onMoreExamples = onMoreExamples,
                        // Aynı pencere her kelime için yeniden kullanılıyor;
                        // konum kelimeye bağlanmazsa yeni kart öncekinin
                        // bıraktığı yerden açılıyor.
                        scrollState = rememberSaveable(
                            word.word,
                            revealed,
                            saver = ScrollState.Saver,
                        ) { ScrollState(0) },
                        onOpenAiSettings = onOpenAiKeys,
                        levelLabel = levelLabel,
                        exampleHelp = exampleHelp,
                    )
                    MerkezSnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

/**
 * Kelime bilgisini elle düzenleme.
 *
 * Tam ekran: on alanlık bir form küçük pencerede kayarken klavye alanların
 * yarısını kapatıyordu. Sık düzeltilenler üstte, ayrıntılar kapalı bir
 * grupta. Örnekler ve öbekler satır satır yazılıyor; boş satırlar atılıyor.
 */
@Composable
internal fun WordEditDialog(
    word: VocabWord,
    onSave: (VocabWord) -> Unit,
    onDismiss: () -> Unit,
) {
    // Listelerin formdaki yazısı; alan değişti mi buna bakılarak anlaşılıyor.
    val synonymText = word.synonyms.joinToString(", ")
    val antonymText = word.antonyms.joinToString(", ")
    val familyText = word.family.joinToString(", ")
    val exampleText = word.examples.joinToString("\n")
    val confusionText = word.confusions.joinToString("\n")
    val collocationText = word.collocations.joinToString("\n") { "${it.pattern}: ${it.words.joinToString(", ")}" }

    // Kelimenin kendisi de düzenlenebiliyor: kitaptan gelen metin bazen
    // bozuk ("shittyjobs"), bazen yanlış yeri seçmiş oluyorsun.
    var text by rememberSaveable(word.word) { mutableStateOf(word.word) }
    var meaning by rememberSaveable(word.word) { mutableStateOf(word.meaning) }
    var definition by rememberSaveable(word.word) { mutableStateOf(word.definition) }
    var examples by rememberSaveable(word.word) { mutableStateOf(exampleText) }
    var synonyms by rememberSaveable(word.word) { mutableStateOf(synonymText) }
    var antonyms by rememberSaveable(word.word) { mutableStateOf(antonymText) }
    var root by rememberSaveable(word.word) { mutableStateOf(word.root) }
    var family by rememberSaveable(word.word) { mutableStateOf(familyText) }
    var confusions by rememberSaveable(word.word) { mutableStateOf(confusionText) }
    var collocations by rememberSaveable(word.word) { mutableStateOf(collocationText) }

    fun commaList(value: String) = value.split(',').map { it.trim() }.filter { it.isNotBlank() }
    fun lineList(value: String) = value.lines().map { it.trim() }.filter { it.isNotBlank() }

    val changed = text.trim() != word.word.trim() || meaning != word.meaning ||
        definition != word.definition || examples != exampleText || synonyms != synonymText ||
        antonyms != antonymText || root != word.root || family != familyText ||
        confusions != confusionText || collocations != collocationText
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = { if (changed) confirmDiscard = true else onDismiss() }

    // Dokunulmayan alan olduğu gibi kalıyor: maddesinde virgül olan bir liste
    // yazıya dökülüp yeniden bölününce başka maddelere ayrılıyordu.
    val save = {
        onSave(
            word.copy(
                word = text.trim().ifBlank { word.word },
                meaning = meaning.trim(),
                definition = definition.trim(),
                examples = if (examples == exampleText) word.examples else lineList(examples),
                synonyms = if (synonyms == synonymText) word.synonyms else commaList(synonyms),
                antonyms = if (antonyms == antonymText) word.antonyms else commaList(antonyms),
                root = root.trim(),
                family = if (family == familyText) word.family else commaList(family),
                confusions = if (confusions == confusionText) word.confusions else lineList(confusions),
                collocations = if (collocations == collocationText) {
                    word.collocations
                } else {
                    parseCollocations(collocations)
                },
                answers = word.answers,
            ),
        )
    }

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                DialogTopBar(
                    title = if (word.isPassage) "İfadeyi düzenle" else "Kelimeyi düzenle",
                    onClose = requestClose,
                ) {
                    MerkezIconButton(onClick = save, tip = "Kaydet") {
                        Icon(MerkezIcons.Check, contentDescription = "Kaydet")
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = MerkezSpacing.gutter,
                            end = MerkezSpacing.gutter,
                            bottom = MerkezSpacing.xl,
                        ),
                    verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                ) {
                    MerkezTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = penLabel(word.isPassage),
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MerkezTextField(
                        value = meaning,
                        onValueChange = { meaning = it },
                        label = "Türkçe karşılık",
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MerkezTextField(
                        value = definition,
                        onValueChange = { definition = it },
                        label = "Tanım",
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MerkezTextField(
                        value = examples,
                        onValueChange = { examples = it },
                        label = "Örnekler",
                        singleLine = false,
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ExpandableSettingsGroup(title = "Ayrıntılar") {
                        Column(
                            modifier = Modifier
                                .settingsRow()
                                .fillMaxWidth()
                                .padding(MerkezSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                        ) {
                            MerkezTextField(
                                value = synonyms,
                                onValueChange = { synonyms = it },
                                label = "Eş anlamlılar",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MerkezTextField(
                                value = antonyms,
                                onValueChange = { antonyms = it },
                                label = "Zıt anlamlılar",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MerkezTextField(
                                value = root,
                                onValueChange = { root = it },
                                label = "Kök",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MerkezTextField(
                                value = family,
                                onValueChange = { family = it },
                                label = "Aynı kökten kelimeler",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MerkezTextField(
                                value = confusions,
                                onValueChange = { confusions = it },
                                label = "Sık karıştırılanlar",
                                trailing = {
                                    InfoButton(InfoSpec("Sık karıştırılanlar", "Her satır: kelime — fark"))
                                },
                                singleLine = false,
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MerkezTextField(
                                value = collocations,
                                onValueChange = { collocations = it },
                                label = "Birlikte kullanılanlar",
                                trailing = {
                                    InfoButton(InfoSpec("Birlikte kullanılanlar", "Her satır: kalıp: kelime, kelime"))
                                },
                                singleLine = false,
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        if (confirmDiscard) {
            MerkezConfirmDialog(
                title = "Değişiklikler atılsın mı?",
                confirmLabel = "At",
                destructive = true,
                onConfirm = onDismiss,
                onDismiss = { confirmDiscard = false },
            )
        }
    }
}

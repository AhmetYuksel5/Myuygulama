package com.ahmety.uygulama.ui.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.AgentProvider
import com.ahmety.uygulama.core.ai.AgentUsageRow
import com.ahmety.uygulama.core.ai.AiSettings
import com.ahmety.uygulama.core.designsystem.ActionEmphasis
import com.ahmety.uygulama.core.designsystem.ExpandableSettingsGroup
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.InlineEmpty
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.RowAction
import com.ahmety.uygulama.core.designsystem.SettingsButtonRow
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.AgentJob
import com.ahmety.uygulama.feature.gestures.AgentScheduler
import com.ahmety.uygulama.feature.gestures.BankAccess
import com.ahmety.uygulama.feature.gestures.SettingsMap
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject

/** Telefondaki bir banka uygulaması; simgesi arka planda yüklenir. */
data class BankItem(val pkg: String, val label: String, val icon: ImageBitmap?)

data class AgentUiState(
    val provider: AgentProvider = AgentProvider.GEMINI,
    val geminiConfigured: Boolean = false,
    val claudeConfigured: Boolean = false,
    val planner: Boolean = true,
    val escalate: Boolean = true,
    val jobs: List<AgentJob> = emptyList(),
    // Silinip 'Geri al' süresi dolmamış görevler; listede gizli durur.
    val hiddenJobs: Set<Long> = emptySet(),
    val exactAllowed: Boolean = true,
    /** null: liste daha yüklenmedi (boş durum yanlışlıkla görünmesin). */
    val banks: List<BankItem>? = null,
    val allowedBanks: Set<String> = emptySet(),
    val usage: List<AgentUsageRow> = emptyList(),
    val usageSince: Long = 0,
    /** Ayar haritasındaki satır sayısı; 0 ise hiç taranmadı. */
    val mapLines: Int = 0,
)

@HiltViewModel
class AgentSettingsViewModel @Inject constructor(
    private val settings: AiSettings,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(AgentUiState())

    /**
     * Ekranın tek doğruluk kaynağı. Görevler ajan konuşurken eklenebiliyor,
     * izinler sistem ayarlarında değişiyor; bu yüzden sayfa her öne
     * geldiğinde yeniden okunuyor, remember{} kopyası tutulmuyor.
     */
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        _state.update {
            it.copy(
                provider = settings.agentProvider,
                geminiConfigured = settings.geminiConfigured,
                claudeConfigured = settings.claudeConfigured,
                planner = settings.claudePlanner,
                escalate = settings.claudeEscalate,
                jobs = AgentScheduler.list(context),
                exactAllowed = AgentScheduler.exactAllowed(context),
                allowedBanks = BankAccess.allowed(context),
                usage = settings.agentUsage(),
                usageSince = settings.agentUsageSince(),
                mapLines = SettingsMap.lineCount(context),
            )
        }
        // Paket sorgusu ve simgeler ana iş parçacığını tutmasın.
        viewModelScope.launch {
            val banks = withContext(Dispatchers.IO) { loadBanks() }
            _state.update { it.copy(banks = banks) }
        }
    }

    private fun loadBanks(): List<BankItem> {
        val pm = context.packageManager
        // Simge satırda iconCircle boyunda çiziliyor; daha küçük yüklenirse
        // büyütülürken bulanıklaşıyor.
        val size = (MerkezSizes.iconCircle.value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        return BankAccess.installedBanks(context).map { (pkg, label) ->
            val icon = runCatching { pm.getApplicationIcon(pkg).toBitmap(size, size).asImageBitmap() }.getOrNull()
            BankItem(pkg, label, icon)
        }
    }

    fun setProvider(provider: AgentProvider) {
        settings.agentProvider = provider
        refresh()
    }

    fun setPlanner(value: Boolean) {
        settings.claudePlanner = value
        _state.update { it.copy(planner = value) }
    }

    fun setEscalate(value: Boolean) {
        settings.claudeEscalate = value
        _state.update { it.copy(escalate = value) }
    }

    fun setBank(pkg: String, on: Boolean) {
        BankAccess.setAllowed(context, pkg, on)
        _state.update { it.copy(allowedBanks = BankAccess.allowed(context)) }
    }

    /** Silme kalıbı: önce gizle, 'Geri al' gelmezse kesin sil. */
    fun hideJob(id: Long) = _state.update { it.copy(hiddenJobs = it.hiddenJobs + id) }

    fun restoreJob(id: Long) = _state.update { it.copy(hiddenJobs = it.hiddenJobs - id) }

    fun removeJob(id: Long) {
        AgentScheduler.remove(context, id)
        _state.update { it.copy(hiddenJobs = it.hiddenJobs - id, jobs = AgentScheduler.list(context)) }
    }

    /** false: erişilebilirlik hizmeti kapalı ya da tarama zaten sürüyor. */
    fun startMap(): Boolean = SettingsMap.start(context)

    fun clearMap() {
        SettingsMap.clear(context)
        _state.update { it.copy(mapLines = 0) }
    }

    fun mapText(): String = SettingsMap.saved(context)

    fun resetUsage() {
        settings.resetAgentUsage()
        _state.update { it.copy(usage = settings.agentUsage(), usageSince = settings.agentUsageSince()) }
    }
}

/**
 * Ekran ajanı: hangi yapay zekâ, zamanlanmış görevler, bankalar, harcama.
 *
 * Eski Yapay zekâ sayfasından ayrıldı; anahtarlar 'Anahtarlar ve modeller'
 * sayfasında. Ajan günlüğü ve token ayrıntısı Sorun giderme'de: günlük
 * kullanımda kimse onlara bakmıyor, sayfayı kalabalıklaştırıyordu.
 */
@Composable
fun AgentSettingsScreen(
    onBack: () -> Unit,
    onOpenKeys: () -> Unit,
    onOpenNotes: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AgentSettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    var usageOpen by rememberSaveable { mutableStateOf(false) }
    var mapOpen by rememberSaveable { mutableStateOf(false) }
    var mapClear by rememberSaveable { mutableStateOf(false) }

    val visibleJobs = state.jobs.filter { it.id !in state.hiddenJobs }
    val claude = state.provider == AgentProvider.CLAUDE
    val keyMissing = if (claude) !state.claudeConfigured else !state.geminiConfigured

    MerkezScreen(title = "Ekran ajanı", onBack = onBack, modifier = modifier) {
        settingsGroup(
            key = "ajan",
            title = "Ajan",
            info = InfoSpec(
                title = "Ekran ajanı",
                text = "Görev verdiğinde ekranı okuyup senin yerine dokunarak ve yazarak uygular. Banka uygulamalarında, izin vermediysen güvenlik için kendiliğinden durur.",
            ),
        ) {
            SettingsSegmentedRow(
                title = "Hangi yapay zekâ",
                options = AgentProvider.entries,
                selected = state.provider,
                onSelect = viewModel::setProvider,
                label = { providerName(it) },
                summary = if (claude) "Daha güçlü, daha pahalı" else "Hızlı ve ucuz",
            )
            if (keyMissing) {
                StatusLine(
                    text = "${providerName(state.provider)} anahtarı yok",
                    tone = StatusTone.Warning,
                    actionLabel = "Anahtar ekle",
                    onAction = onOpenKeys,
                )
            }
        }

        settingsGroup(
            key = "gorevler",
            title = "Zamanlanmış görevler",
            info = InfoSpec(
                title = "Zamanlanmış görevler",
                text = "Ajana saatiyle görev verdiğinde (“yarın 9'da…”, “her sabah 8.30'da…”) burada listelenir ve saatinde kendiliğinden çalışır.",
            ),
        ) {
            if (visibleJobs.isEmpty()) {
                InlineEmpty(
                    "Zamanlanmış görev yok · Ajana ‘her sabah 9'da …’ diyerek ekleyebilirsin",
                    modifier = Modifier.settingsRow(),
                )
            }
            visibleJobs.forEach { job ->
                MerkezListRow(
                    headline = job.task,
                    supporting = AgentScheduler.describe(job),
                    modifier = Modifier.settingsRow(),
                    contentPadding = PaddingValues(start = MerkezSpacing.md, end = MerkezSpacing.xs, top = MerkezSpacing.sm, bottom = MerkezSpacing.sm),
                    trailing = {
                        IconButton(onClick = {
                            viewModel.hideJob(job.id)
                            snackbar.showUndo(
                                message = "Görev silindi",
                                onUndo = { viewModel.restoreJob(job.id) },
                                onExpire = { viewModel.removeJob(job.id) },
                            )
                        }) {
                            Icon(MerkezIcons.Trash, contentDescription = "Görevi sil", modifier = Modifier.size(MerkezSizes.iconSmall))
                        }
                    },
                )
            }
            if (!state.exactAllowed) {
                StatusLine(
                    text = "Tam saatinde çalışması için izin gerekli",
                    tone = StatusTone.Warning,
                    actionLabel = "İzin ver",
                    onAction = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    .setData(Uri.parse("package:" + context.packageName)),
                            )
                        }
                    },
                )
            }
        }

        settingsGroup(
            key = "bankalar",
            title = "Bankalar",
            footer = "Ajan para gönderen düğmelere asla basmaz; IBAN gizlenir.",
        ) {
            val banks = state.banks
            when {
                banks == null -> Unit
                banks.isEmpty() -> InlineEmpty("Telefonda banka uygulaması bulunamadı", modifier = Modifier.settingsRow())
                else -> banks.forEach { bank ->
                    BankSwitchRow(
                        bank = bank,
                        checked = bank.pkg in state.allowedBanks,
                        onCheckedChange = { viewModel.setBank(bank.pkg, it) },
                    )
                }
            }
        }

        settingsGroup(
            key = "harita",
            title = "Ayar haritası",
            footer = "Ajan Ayarlar'da yolunu bu haritadan bulur. Tarama yalnız menüleri açar; anahtarlara ve silme düğmelerine dokunmaz.",
            info = InfoSpec(
                title = "Ayar haritası",
                text = "Telefonun Ayarlar menülerini bir kez gezip neyin nerede olduğunu kaydeder. Birkaç dakika sürer, yapay zekâ kullanılmaz. Taramada telefona dokunma; bitince bu sayfaya dönülür. Telefon güncellenip menüler değişirse yeniden tara.",
            ),
        ) {
            SettingsNavRow(
                title = "Haritayı gör",
                onClick = { mapOpen = true },
                value = if (state.mapLines > 0) MerkezFormat.count(state.mapLines, "satır") else "Taranmadı",
                enabled = state.mapLines > 0,
            )
            SettingsButtonRow(
                actions = buildList {
                    add(
                        RowAction(
                            label = if (state.mapLines > 0) "Yeniden tara" else "Ayarları tara",
                            onClick = {
                                if (!viewModel.startMap()) {
                                    snackbar.show("Kenar ve imleç hizmeti kapalı ya da tarama sürüyor")
                                }
                            },
                        ),
                    )
                    if (state.mapLines > 0) {
                        add(RowAction(label = "Sil", onClick = { mapClear = true }, emphasis = ActionEmphasis.Destructive))
                    }
                },
                modifier = Modifier.settingsRow(),
            )
        }

        settingsGroup(key = "harcama") {
            val total = state.usage.sumOf { it.usd }
            SettingsNavRow(
                title = "Harcama",
                onClick = { usageOpen = true },
                value = MerkezFormat.money(total),
                summary = sinceLabel(state.usageSince, state.usage.isEmpty()),
            )
        }

        item(key = "gelismis") {
            ExpandableSettingsGroup(title = "Gelişmiş", summary = "Plan, güçlü model, ajan notları") {
                SettingsSwitchRow(
                    title = "Zor işte önce plan yapılsın",
                    checked = state.planner,
                    onCheckedChange = viewModel::setPlanner,
                    summary = "Claude seçiliyken · daha pahalı",
                    enabled = claude,
                    info = InfoSpec(
                        title = "Zor işte önce plan yapılsın",
                        text = "Her turun başında güçlü model ekrana bir kez bakıp adım planı yazar; seçili model bu plana göre uygular.",
                    ),
                )
                SettingsSwitchRow(
                    title = "Takılırsa güçlü modele geç",
                    checked = state.escalate,
                    onCheckedChange = viewModel::setEscalate,
                    summary = "Claude seçiliyken · sonra yeniden iner",
                    info = InfoSpec(
                        title = "Takılırsa güçlü modele geç",
                        text = "Hızlı model takılırsa Dengeli model (en az 4 adım), o da takılırsa Güçlü model (en az 3 adım) devralır; sonra birer basamak iner.",
                    ),
                )
                SettingsNavRow(
                    title = "Ajan notları",
                    onClick = onOpenNotes,
                    summary = "Ajanın hatırladıkları · Drive ile eşitlenir",
                )
            }
        }
    }

    if (mapOpen) {
        SettingsMapSheet(text = remember { viewModel.mapText() }, onDismiss = { mapOpen = false })
    }
    if (mapClear) {
        MerkezConfirmDialog(
            title = "Ayar haritası silinsin mi?",
            confirmLabel = "Sil",
            onConfirm = {
                viewModel.clearMap()
                mapClear = false
            },
            onDismiss = { mapClear = false },
            destructive = true,
        )
    }
    if (usageOpen) {
        UsageSheet(
            rows = state.usage,
            onReset = viewModel::resetUsage,
            onDismiss = { usageOpen = false },
        )
    }
}

private fun providerName(provider: AgentProvider): String = when (provider) {
    AgentProvider.GEMINI -> "Gemini"
    AgentProvider.CLAUDE -> "Claude"
}

// Türkçede ayrılma eki ayın son ünlüsüne ve ünsüzüne göre değişiyor
// ("Kasım'dan", "Eylül'den", "Mart'tan"); ay adları sabit olduğu için
// kuralı işletmek yerine on iki eki yazmak daha güvenli.
private val MONTHS_FROM = listOf(
    "Ocak'tan", "Şubat'tan", "Mart'tan", "Nisan'dan", "Mayıs'tan", "Haziran'dan",
    "Temmuz'dan", "Ağustos'tan", "Eylül'den", "Ekim'den", "Kasım'dan", "Aralık'tan",
)

private fun sinceLabel(since: Long, empty: Boolean): String {
    if (empty) return "Henüz harcama yok"
    if (since <= 0) return "Liste fiyatıyla yaklaşık"
    val at = Calendar.getInstance(MerkezFormat.TR).apply { timeInMillis = since }
    val now = Calendar.getInstance(MerkezFormat.TR)
    val day = at.get(Calendar.DAY_OF_MONTH)
    return if (at.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
        "$day ${MONTHS_FROM[at.get(Calendar.MONTH)]} beri"
    } else {
        "Başlangıç: " + MerkezFormat.date(since)
    }
}

/** Sayaçtaki model etiketi dostça ada: Haiku/Sonnet/Opus kimlik ailesi adı, kullanıcıya bir şey söylemiyor. */
private fun usageName(label: String): String = when (label) {
    "Haiku" -> "Claude · Hızlı"
    "Sonnet" -> "Claude · Dengeli"
    "Opus" -> "Claude · Güçlü"
    "Gemini" -> "Gemini"
    else -> "Claude · diğer"
}

/**
 * Harcama alt penceresi: model başına adım ve yaklaşık dolar. Token
 * gösterilmiyor; ayrıntı Sorun giderme'de.
 */
@Composable
private fun UsageSheet(rows: List<AgentUsageRow>, onReset: () -> Unit, onDismiss: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val tnum = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    MerkezSheet(onDismiss = onDismiss, title = "Harcama", subtitle = "Ekran ajanının yapay zekâ harcaması") {
        if (rows.isEmpty()) {
            Text(
                "Henüz harcama yok",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column {
                rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MerkezSizes.touch)
                            .padding(vertical = MerkezSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                    ) {
                        Text(usageName(row.label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        UsageCell("${MerkezFormat.thousands(row.steps)} adım", tnum, MaterialTheme.colorScheme.onSurfaceVariant)
                        UsageCell(MerkezFormat.money(row.usd), tnum, MaterialTheme.colorScheme.onSurface)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MerkezSizes.touch),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Toplam", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    UsageCell(
                        MerkezFormat.money(rows.sumOf { it.usd }),
                        MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Text(
            "Liste fiyatıyla yaklaşık",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (rows.isNotEmpty()) {
            SettingsButtonRow(
                listOf(RowAction("Sayacı sıfırla", onClick = { confirm = true }, emphasis = ActionEmphasis.Destructive)),
            )
        }
    }
    if (confirm) {
        MerkezConfirmDialog(
            title = "Harcama sayacı sıfırlansın mı?",
            text = "Bütün modellerin adım ve harcama sayıları sıfırdan başlar.",
            confirmLabel = "Sıfırla",
            destructive = true,
            onConfirm = {
                confirm = false
                onReset()
            },
            onDismiss = { confirm = false },
        )
    }
}

/** Sağa yaslı sabit genişlikli hücre: sayılar alt alta hizalı dursun. */
@Composable
private fun UsageCell(text: String, style: TextStyle, color: Color) {
    Text(
        text,
        style = style,
        color = color,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.widthIn(min = MerkezSizes.rowTwoLine + MerkezSpacing.lg),
    )
}

/**
 * Banka anahtarı satırı, uygulamanın kendi simgesiyle. Kitteki satır
 * yalnız vektör simge alıyor; bankayı adından çok simgesinden tanıyoruz.
 * Satırın tamamı anahtar (Role.Switch), kit satırlarıyla aynı davranış.
 */
@Composable
private fun BankSwitchRow(bank: BankItem, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .settingsRow(hasIcon = true)
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
    ) {
        if (bank.icon != null) {
            Image(bank.icon, contentDescription = null, modifier = Modifier.size(MerkezSizes.iconCircle))
        } else {
            Icon(
                MerkezIcons.Bank,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(MerkezSizes.iconCircle).padding(MerkezSpacing.xs),
            )
        }
        Text(bank.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            thumbContent = if (checked) {
                { Icon(MerkezIcons.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            },
        )
    }
}

/** Harita uzun olabiliyor (yüzlerce satır); arama kutusuyla süzülerek okunuyor. */
@Composable
private fun SettingsMapSheet(text: String, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val lines = remember(text) { text.lines().filter { it.isNotBlank() } }
    val shown = remember(lines, query) {
        val q = query.trim().lowercase(java.util.Locale.forLanguageTag("tr"))
        if (q.isEmpty()) lines else lines.filter { it.lowercase(java.util.Locale.forLanguageTag("tr")).contains(q) }
    }
    MerkezSheet(onDismiss = onDismiss, title = "Ayar haritası", subtitle = MerkezFormat.count(lines.size, "satır"), scrollable = false) {
        com.ahmety.uygulama.core.designsystem.MerkezSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Ayarlarda ara",
        )
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(shown.size) { i ->
                Text(
                    text = shown[i].removePrefix("Ayarlar › "),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = MerkezSpacing.xs),
                )
            }
        }
    }
}

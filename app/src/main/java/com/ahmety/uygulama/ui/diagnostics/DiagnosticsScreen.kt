package com.ahmety.uygulama.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.ai.AgentUsageRow
import com.ahmety.uygulama.core.ai.AiSettings
import com.ahmety.uygulama.core.designsystem.CopyableText
import com.ahmety.uygulama.core.designsystem.ExpandableSettingsGroup
import com.ahmety.uygulama.core.designsystem.MerkezBottomActionBar
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.AccessibilityGuard
import com.ahmety.uygulama.feature.gestures.AgentLog
import com.ahmety.uygulama.feature.gestures.CallButtons
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Harcama sayacı core:ai'deki tercih dosyasında; ajanın kendi sayacı
 * feature:gestures içinde internal olduğu için okuma oradan değil buradan.
 */
@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val settings: AiSettings,
) : ViewModel() {
    fun usage(): List<AgentUsageRow> = settings.agentUsage()
    fun usageSince(): Long = settings.agentUsageSince()
    fun resetUsage() = settings.resetAgentUsage()
}

/** Sorun giderme sayfasının bir anlık görüntüsü; ON_RESUME'da yeniden okunuyor. */
private data class DiagnosticsSnapshot(
    val exits: String,
    val crash: String?,
    val canRestore: Boolean,
    val restoredCount: Int,
    val adbNoTimeout: Boolean,
    val wirelessAdbOn: Boolean,
    val lastCall: String,
    val lastVoiceField: String,
    val agentLog: String,
    val usage: List<AgentUsageRow>,
    val usageSince: Long,
)

private fun readSnapshot(context: Context, viewModel: DiagnosticsViewModel) = DiagnosticsSnapshot(
    exits = AccessibilityGuard.exitHistory(context),
    crash = AccessibilityGuard.lastCrash(context),
    canRestore = AccessibilityGuard.canRestore(context),
    restoredCount = AccessibilityGuard.restoredCount(context),
    adbNoTimeout = AccessibilityGuard.isAdbTimeoutDisabled(context),
    wirelessAdbOn = AccessibilityGuard.isWirelessAdbOn(context),
    lastCall = CallButtons.lastSeen(context),
    lastVoiceField = com.ahmety.uygulama.feature.gestures.VoiceTyping.lastField(context),
    agentLog = AgentLog.saved(context),
    usage = viewModel.usage(),
    usageSince = viewModel.usageSince(),
)

/** Harcamanın jetonlu dökümü; Ekran ajanı sayfası yalnız doları gösteriyor. */
private fun usageText(rows: List<AgentUsageRow>, since: Long): String = buildString {
    if (since > 0) append(MerkezFormat.date(since)).append(" tarihinden beri\n")
    rows.forEach { row ->
        append(row.label).append(": ")
            .append(MerkezFormat.count(row.steps.toInt(), "adım")).append(" · ")
            .append(MerkezFormat.thousands(row.inputTokens)).append(" girdi jetonu · ")
            .append(MerkezFormat.thousands(row.outputTokens)).append(" çıktı jetonu")
        if (row.usd > 0) append(" · ").append(MerkezFormat.money(row.usd))
        append('\n')
    }
    val total = rows.sumOf { it.usd }
    if (total > 0) append("Toplam ").append(MerkezFormat.money(total)).append(" (liste fiyatıyla yaklaşık)")
}.trimEnd()

private enum class PendingDelete { Crash, AgentLog, Usage }

/**
 * Sorun giderme: tanı malzemesinin tek yeri.
 *
 * Bu kayıtlar eskiden Tek elle imleç, Aramalar ve Yapay zekâ sayfalarında
 * günlük ayarların arasına serpiştirilmişti; bir sorun bildirirken üç
 * sayfa gezmek gerekiyordu. Şimdi hepsi burada ve tek düğmeyle kopyalanıyor.
 */
@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    viewModel: DiagnosticsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    var snap by remember { mutableStateOf(readSnapshot(context, viewModel)) }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }

    // ADB izni bilgisayardan, kablosuz hata ayıklama sistem ayarlarından
    // değişiyor; sayfaya dönünce eski durum kalmasın.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) snap = readSnapshot(context, viewModel)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun copy(label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        snackbar.show("Kopyalandı")
    }

    fun fullReport(): String = buildString {
        fun section(title: String, body: String?) {
            append("== ").append(title).append(" ==\n")
            append(body?.takeIf { it.isNotBlank() } ?: "Kayıt yok").append("\n\n")
        }
        section("Kapanma geçmişi", snap.exits)
        section("Son çökme raporu", snap.crash)
        section("Son arama bildirimi", snap.lastCall)
        section("Sesli yazma: son kutu", snap.lastVoiceField)
        section("Ajan günlüğü", snap.agentLog)
        section("Ayrıntılı harcama", usageText(snap.usage, snap.usageSince))
    }.trimEnd()

    when (pendingDelete) {
        PendingDelete.Crash -> MerkezConfirmDialog(
            title = "Çökme raporu silinsin mi?",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                AccessibilityGuard.clearCrash(context)
                snap = snap.copy(crash = null)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
        PendingDelete.AgentLog -> MerkezConfirmDialog(
            title = "Ajan günlüğü silinsin mi?",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                AgentLog.clear(context)
                snap = snap.copy(agentLog = "")
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
        PendingDelete.Usage -> MerkezConfirmDialog(
            title = "Harcama sayacı sıfırlansın mı?",
            text = "Bütün modellerin adım, jeton ve dolar toplamı silinir.",
            confirmLabel = "Sıfırla",
            destructive = true,
            onConfirm = {
                viewModel.resetUsage()
                snap = snap.copy(usage = emptyList(), usageSince = 0L)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
        null -> Unit
    }

    MerkezScreen(
        title = "Sorun giderme",
        onBack = onBack,
        bottomBar = {
            MerkezBottomActionBar(
                primaryLabel = "Tüm kayıtları kopyala",
                onPrimary = { copy("Sorun giderme kayıtları", fullReport()) },
            )
        },
    ) {
        item(key = "giris") {
            Text(
                text = "Bir sorun bildirirken bu kayıtları kopyalayıp gönder.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
            )
        }

        settingsGroup(key = "kenar", title = "Kenar ve imleç") {
            LogBlock(title = "Kapanma geçmişi", text = snap.exits, label = "Kapanma geçmişi")
            LogBlock(
                title = "Son çökme raporu",
                text = snap.crash.orEmpty(),
                label = "Çökme raporu",
                onDelete = { pendingDelete = PendingDelete.Crash },
            )
        }

        item(key = "adb") {
            ExpandableSettingsGroup(
                title = "Kablosuz hata ayıklama (ADB)",
                summary = if (snap.canRestore) {
                    "İzin verildi · ${MerkezFormat.count(snap.restoredCount, "kez")} yeniden açıldı"
                } else {
                    "Bilgisayardan bir kez izin gerekiyor"
                },
            ) {
                if (snap.canRestore) {
                    SettingsSwitchRow(
                        title = "ADB yetkisi süresiz kalsın",
                        summary = "Kablosuz bağlantı izni bir hafta sonra düşmez",
                        checked = snap.adbNoTimeout,
                        onCheckedChange = { next ->
                            if (AccessibilityGuard.setAdbTimeoutDisabled(context, next)) {
                                snap = snap.copy(adbNoTimeout = AccessibilityGuard.isAdbTimeoutDisabled(context))
                            } else {
                                snackbar.show("Ayar yazılamadı. Bilgisayardan verilen izin gerekiyor")
                            }
                        },
                    )
                    SettingsSwitchRow(
                        title = "Kablosuz hata ayıklama açık kalsın",
                        checked = snap.wirelessAdbOn,
                        onCheckedChange = { next ->
                            if (AccessibilityGuard.setWirelessAdb(context, next)) {
                                snap = snap.copy(wirelessAdbOn = AccessibilityGuard.isWirelessAdbOn(context))
                            } else {
                                snackbar.show("Kablosuz hata ayıklama değiştirilemedi")
                            }
                        },
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .settingsRow()
                            .padding(MerkezSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                    ) {
                        StatusCard(
                            title = "Bu ayarlar için bilgisayardan bir kez izin vermek gerekiyor",
                            tone = StatusTone.Neutral,
                            summary = "Komutu bilgisayarda bir kez çalıştır. Sonra kenar ve imleç kapanırsa kendiliğinden yeniden açılabilir.",
                        )
                        CopyableText(text = AccessibilityGuard.ADB_COMMAND, label = "ADB komutu", maxLines = 3)
                    }
                }
            }
        }

        settingsGroup(key = "aramalar", title = "Aramalar") {
            LogBlock(title = "Son arama bildirimi", text = snap.lastCall, label = "Arama bildirimi")
        }

        settingsGroup(key = "sesli", title = "Sesli yazma") {
            LogBlock(title = "Son yazılan kutu", text = snap.lastVoiceField, label = "Sesli yazma kutusu")
        }
        settingsGroup(key = "ajan", title = "Ekran ajanı") {
            LogBlock(
                title = "Ajan günlüğü",
                text = snap.agentLog,
                label = "Ajan günlüğü",
                onDelete = { pendingDelete = PendingDelete.AgentLog },
            )
            LogBlock(
                title = "Ayrıntılı harcama",
                text = if (snap.usage.isEmpty()) "" else usageText(snap.usage, snap.usageSince),
                label = "Harcama",
                emptyText = "Henüz harcama yok",
                onDelete = { pendingDelete = PendingDelete.Usage },
                deleteLabel = "Sayacı sıfırla",
            )
        }
    }
}

/**
 * Grup içinde başlıklı bir kayıt: kopyalanabilir metin ve isteğe bağlı
 * silme. Silme ayrık ve hata renginde, kopyalamanın yanında yanlışlıkla
 * basılmasın diye sağa yaslı.
 */
@Composable
private fun LogBlock(
    title: String,
    text: String,
    label: String,
    emptyText: String = "Kayıt yok",
    onDelete: (() -> Unit)? = null,
    deleteLabel: String = "Sil",
) {
    Column(
        modifier = Modifier
            .settingsRow()
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Satır başlığıyla aynı stil (varsayılan metin stili).
            Text(title, modifier = Modifier.weight(1f))
            if (onDelete != null && text.isNotBlank()) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(deleteLabel) }
            }
        }
        if (text.isBlank()) {
            Text(
                emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            CopyableText(text = text, label = label)
        }
    }
}

package com.ahmety.uygulama.ui.gestures

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.ActionEmphasis
import com.ahmety.uygulama.core.designsystem.AppPickerSheet
import com.ahmety.uygulama.core.designsystem.IconCircle
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.PickerApp
import com.ahmety.uygulama.core.designsystem.RowAction
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsButtonRow
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.NotificationFilterService
import com.ahmety.uygulama.feature.gestures.NotificationFilterStore
import com.ahmety.uygulama.feature.gestures.NotificationRule
import com.ahmety.uygulama.feature.gestures.OtpOverlay
import com.ahmety.uygulama.feature.gestures.SeenNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bildirim süzgecinin ayarları.
 *
 * Kural yazmanın kolay yolu son gelen bildirimlerden seçmek: hangi
 * uygulamadan geldiğini ve tam metnini kullanıcının bilmesi gerekmiyor.
 * Elle eklerken de uygulama paket adıyla değil seçiciden seçiliyor.
 */
@Composable
fun NotificationFilterScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val store = remember { NotificationFilterStore(context) }
    var enabled by remember { mutableStateOf(NotificationFilterStore.isEnabled(context)) }
    var otpOverlay by remember { mutableStateOf(OtpOverlay.isEnabled(context)) }
    var rules by remember { mutableStateOf(store.rules()) }
    var recent by remember { mutableStateOf(NotificationFilterService.recent()) }
    var hidden by remember { mutableIntStateOf(store.hiddenCount) }
    // Düzenlenen kural taslağı; null ise alt pencere kapalı.
    var draft by remember { mutableStateOf<NotificationRule?>(null) }
    // Düzenlenen kuralın sırası; null ise yeni kural.
    var editing by remember { mutableStateOf<Int?>(null) }
    // Ayrıntısı açık bildirim.
    var detail by remember { mutableStateOf<SeenNotification?>(null) }

    fun refresh() {
        enabled = NotificationFilterStore.isEnabled(context)
        recent = NotificationFilterService.recent()
        hidden = store.hiddenCount
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun save(next: List<NotificationRule>) {
        rules = next
        store.save(next)
    }

    // Silme hemen uygulanır; yanlışlıkla olduysa snackbar'dan aynı sıraya
    // geri konur. Onay penceresi tek kural için fazla soru.
    fun remove(index: Int) {
        val removed = rules.getOrNull(index) ?: return
        save(rules.toMutableList().apply { removeAt(index) })
        snackbar.showUndo(
            message = "Kural silindi",
            onUndo = {
                val now = store.rules().toMutableList()
                now.add(index.coerceAtMost(now.size), removed)
                save(now)
            },
        )
    }

    val openAccess = {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    MerkezScreen(title = "Bildirim engelleyici", onBack = onBack) {
        item(key = "service") {
            ToolServiceStatus(
                name = "Bildirim erişimi",
                enabled = enabled,
                onOpen = openAccess,
                restrictedHint = true,
            )
        }

        settingsGroup(key = "otp") {
            FeatureSwitchRow("Bildirim engelleyici", com.ahmety.uygulama.feature.gestures.FeatureSwitch.NOTIFICATIONS)
            SettingsSwitchRow(
                title = "Doğrulama kodu penceresi",
                checked = otpOverlay,
                onCheckedChange = {
                    otpOverlay = it
                    OtpOverlay.setEnabled(context, it)
                },
            )
        }

        settingsGroup(
            key = "rules",
            title = "Kurallar",
            footer = if (hidden > 0) "Şimdiye kadar ${MerkezFormat.count(hidden, "bildirim")} gizlendi" else null,
        ) {
            if (rules.isEmpty()) {
                EmptyLine("Kural yok")
            }
            rules.forEachIndexed { index, rule ->
                RuleRow(rule = rule, onEdit = { editing = index; draft = rule }, onDelete = { remove(index) })
            }
            SettingsActionRow(
                title = "Kural ekle",
                icon = MerkezIcons.Add,
                onClick = { editing = null; draft = NotificationRule("", "") },
            )
        }

        item(key = "recent") {
            // Grup başlığında eylem var; kitin tembel grup yardımcısı eylem
            // almadığı için başlık ve kart elle alt alta konuyor. Column açık
            // yazıldı: tek öğede iki kök bırakmak dizilişi listeye bırakırdı.
            Column {
                SectionHeader(
                    text = "Son bildirimler",
                    action = {
                        MerkezIconButton(onClick = { refresh() }, tip = "Yenile") {
                            Icon(
                                MerkezIcons.Refresh,
                                contentDescription = "Yenile",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
                SettingsGroup {
                    if (recent.isEmpty()) {
                        EmptyLine("Bildirim yok")
                    }
                    recent.forEach { seen ->
                        SeenRow(
                            seen,
                            onOpen = { detail = seen },
                            onHide = { editing = null; draft = NotificationRule(seen.pkg, fullText(seen)) },
                        )
                    }
                }
            }
        }
    }

    draft?.let { current ->
        // Pencere önce kapanıp sonra kaydediyor; kapanış 'editing'i boşalttığı
        // için sıra burada tutuluyor, yoksa düzenlenen kural ikinci kez ekleniyordu.
        val at = editing
        RuleSheet(
            initial = current,
            onSave = { rule ->
                save(if (at != null && at in rules.indices) rules.toMutableList().apply { set(at, rule) } else rules + rule)
                refresh()
            },
            onDismiss = { draft = null; editing = null },
            editing = at != null,
        )
    }

    detail?.let { seen ->
        SeenSheet(
            seen = seen,
            onHide = {
                detail = null
                editing = null
                draft = NotificationRule(seen.pkg, fullText(seen))
            },
            onDismiss = { detail = null },
        )
    }
}

/** Bildirimin bütün yazısı: kural kutusuna bu konuyor, kullanıcı istediği ifadeyi bırakıyor. */
private fun fullText(seen: SeenNotification): String =
    listOf(seen.title, seen.text).filter { it.isNotBlank() }.joinToString("\n")

/**
 * Bildirimin ayrıntısı (kullanıcı 2026-12-19: "üzerine tıklayınca bütün bildirimin ne
 * yazdığını görebilmek gerekir"); listede yazı tek iki satırda kesiliyor.
 */
@Composable
private fun SeenSheet(seen: SeenNotification, onHide: () -> Unit, onDismiss: () -> Unit) {
    MerkezSheet(onDismiss = onDismiss, title = seen.app.ifBlank { "Bilinmeyen uygulama" }) {
        val close = rememberCloseSheet()
        androidx.compose.foundation.text.selection.SelectionContainer {
            Column(Modifier.fillMaxWidth()) {
                if (seen.title.isNotBlank()) {
                    Text(seen.title, style = MaterialTheme.typography.titleMedium)
                }
                if (seen.text.isNotBlank()) {
                    Text(
                        seen.text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = MerkezSpacing.xs),
                    )
                }
            }
        }
        SettingsButtonRow(
            alignEnd = true,
            actions = listOf(
                RowAction("Kapat", onClick = { close {} }, emphasis = ActionEmphasis.Text),
                RowAction("Gizle", onClick = { close { onHide() } }, emphasis = ActionEmphasis.Primary),
            ),
        )
    }
}

/** Kural satırı: kimden ve hangi yazı gizleniyor; sağda çöp kutusu. */
@Composable
private fun RuleRow(rule: NotificationRule, onEdit: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val app = if (rule.pkg.isBlank()) null else remember(rule.pkg) { appName(context, rule.pkg) }
    MerkezListRow(
        headline = if (rule.text.isBlank()) "Bütün bildirimleri" else "“${rule.text}”",
        supporting = when {
            rule.pkg.isBlank() -> "Her uygulama"
            app != null -> app
            else -> "Bilinmeyen uygulama · ${rule.pkg}"
        },
        modifier = Modifier.settingsRow(hasIcon = true),
        contentPadding = PaddingValues(start = MerkezSpacing.md, end = MerkezSpacing.xxs, top = MerkezSpacing.sm, bottom = MerkezSpacing.sm),
        leading = { AppIcon(rule.pkg) },
        // Dokununca kural düzenleniyor (kullanıcı 2026-12-19: "değiştirmek istediğimde").
        onClick = onEdit,
        trailing = {
            MerkezIconButton(onClick = onDelete, tip = "Kuralı sil") {
                Icon(MerkezIcons.Trash, contentDescription = "Kuralı sil")
            }
        },
    )
}

/** Son gelen bildirim: hangi uygulama, başlık, metin; 'Gizle' kural penceresini açar. */
@Composable
private fun SeenRow(seen: SeenNotification, onOpen: () -> Unit, onHide: () -> Unit) {
    val title = seen.title.ifBlank { seen.text }
    MerkezListRow(
        overline = seen.app.ifBlank { "Bilinmeyen uygulama" },
        headline = title.ifBlank { "Başlıksız" },
        headlineStyle = MaterialTheme.typography.titleSmall,
        headlineMaxLines = 1,
        supporting = seen.text.takeIf { it.isNotBlank() && seen.title.isNotBlank() },
        onClick = onOpen,
        modifier = Modifier.settingsRow(),
        contentPadding = PaddingValues(start = MerkezSpacing.md, end = MerkezSpacing.xxs, top = MerkezSpacing.sm, bottom = MerkezSpacing.sm),
        trailing = { MerkezTextButton(onClick = onHide) { Text("Gizle") } },
    )
}

/**
 * Kural alt penceresi. Uygulama artık seçiciden seçiliyor: eskiden yalnız
 * son bildirimlerden gelen kuralda uygulama vardı, elle eklenen kural hep
 * "her uygulama" için oluyordu.
 */
@Composable
private fun RuleSheet(
    initial: NotificationRule,
    onSave: (NotificationRule) -> Unit,
    onDismiss: () -> Unit,
    editing: Boolean = false,
) {
    val context = LocalContext.current
    var pkg by remember(initial) { mutableStateOf(initial.pkg) }
    var text by remember(initial) { mutableStateOf(initial.text) }
    var picking by remember { mutableStateOf(false) }
    val canSave = text.isNotBlank() || pkg.isNotBlank()

    MerkezSheet(onDismiss = onDismiss, title = if (editing) "Kuralı düzenle" else "Bildirimi gizle") {
        val close = rememberCloseSheet()
        SettingsGroup {
            SettingsNavRow(
                title = "Uygulama",
                onClick = { picking = true },
                value = when {
                    pkg.isBlank() -> "Her uygulama"
                    else -> appName(context, pkg) ?: "Bilinmeyen uygulama"
                },
            )
        }
        MerkezTextField(
            value = text,
            onValueChange = { text = it },
            label = "İçinde geçen yazı",
            modifier = Modifier.fillMaxWidth(),
            // Bildirimin bütün yazısı geliyor; gizlenecek ifade dışındakiler silinir.
            singleLine = false,
            minLines = 3,
        )
        SettingsButtonRow(
            alignEnd = true,
            actions = listOf(
                RowAction("Vazgeç", onClick = { close {} }, emphasis = ActionEmphasis.Text),
                RowAction(
                    if (editing) "Kaydet" else "Gizle",
                    onClick = {
                        val rule = NotificationRule(pkg, text.trim())
                        close { onSave(rule) }
                    },
                    emphasis = ActionEmphasis.Primary,
                    enabled = canSave,
                ),
            ),
        )
    }

    if (picking) {
        val apps by produceState<List<PickerApp>?>(null) { value = loadPickerApps(context) }
        AppPickerSheet(
            title = "Uygulama",
            apps = apps,
            onDismiss = { picking = false },
            onPick = { pkg = it.id },
            allAppsLabel = "Her uygulama",
        )
    }
}

/** Uygulamanın kendi ikonu; kural her uygulama içinse ya da paket yoksa zil. */
@Composable
private fun AppIcon(pkg: String) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { MerkezSizes.iconCircle.roundToPx() }.coerceAtLeast(1)
    // İkon çözme IO'da: birkaç kural ana iş parçacığında çözülünce sayfa takılıyordu.
    val icon by produceState<ImageBitmap?>(null, pkg) {
        if (pkg.isBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(pkg).toBitmap(sizePx, sizePx).asImageBitmap()
            }.getOrNull()
        }
    }
    val bitmap = icon
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier
                .size(MerkezSizes.iconCircle)
                .clip(MaterialTheme.shapes.small),
        )
    } else {
        IconCircle(MerkezIcons.Bell)
    }
}

/** Uygulamanın görünen adı; kaldırılmışsa null (çağıran 'Bilinmeyen uygulama' der). */
private fun appName(context: Context, pkg: String): String? = runCatching {
    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrNull()

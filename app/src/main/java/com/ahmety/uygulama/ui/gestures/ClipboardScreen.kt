package com.ahmety.uygulama.ui.gestures

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.ActionEmphasis
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezActionSheet
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSearchField
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.RowAction
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsButtonRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.SheetAction
import com.ahmety.uygulama.core.designsystem.SheetSection
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.ClipboardItem
import com.ahmety.uygulama.feature.gestures.ClipboardSnippet
import com.ahmety.uygulama.feature.gestures.ClipboardStore
import com.ahmety.uygulama.feature.gestures.VoiceTyping

/**
 * Pano geçmişi, sabitlenenler ve hazır metin kalıplarının yönetim ekranı.
 */
@Composable
fun ClipboardScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ClipboardStore.isEnabled(context)) }
    val voicePrefs = remember { context.getSharedPreferences(VoiceTyping.PREFS, Context.MODE_PRIVATE) }
    var clipButton by remember { mutableStateOf(voicePrefs.getBoolean(VoiceTyping.KEY_CLIPBOARD_BUTTON, false)) }
    var items by remember { mutableStateOf(ClipboardStore.items(context)) }
    var snippets by remember { mutableStateOf(ClipboardStore.snippets(context)) }
    var query by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableIntStateOf(PAGE) }
    var editingSnippet by remember { mutableStateOf<ClipboardSnippet?>(null) }
    var addingSnippet by remember { mutableStateOf(false) }
    // Eylemleri açık olan kopya ve hazır metin.
    var openItem by remember { mutableStateOf<ClipboardItem?>(null) }
    var openSnippet by remember { mutableStateOf<ClipboardSnippet?>(null) }
    var editingItem by remember { mutableStateOf<ClipboardItem?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // Silinip 'Geri al' süresi dolmamış olanlar; listede gizli durur.
    var hiddenIds by remember { mutableStateOf(emptySet<String>()) }
    val snackbar = rememberMerkezSnackbar()
    val edge by rememberEdgeServiceState()

    fun refresh() {
        items = ClipboardStore.items(context)
        snippets = ClipboardStore.snippets(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MyUygulama", text))
        // Android 13 ve üstünde sistem kendi kopyalama balonunu gösteriyor.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbar.show("Kopyalandı")
    }

    /** Önce gizle, 'Geri al' gelmezse kesin sil. */
    fun deleteWithUndo(id: String, message: String, delete: () -> Unit) {
        hiddenIds = hiddenIds + id
        snackbar.showUndo(
            message = message,
            onUndo = { hiddenIds = hiddenIds - id },
            onExpire = {
                delete()
                refresh()
                hiddenIds = hiddenIds - id
            },
        )
    }

    val visibleItems = items.filter { it.id !in hiddenIds }
    val visibleSnippets = snippets.filter { it.id !in hiddenIds }
    val unpinned = visibleItems.count { !it.pinned }
    val needle = MerkezFormat.fold(query.trim())
    val filteredItems = if (needle.isEmpty()) {
        visibleItems
    } else {
        visibleItems.filter { MerkezFormat.fold(it.text).contains(needle) }
    }

    MerkezScreen(title = "Pano", onBack = onBack, modifier = modifier) {
        settingsGroup(key = "genel") {
            // Kopyaları da klavye düğmesini de hizmet yürütüyor.
            if (enabled || clipButton) EdgeServiceLine(edge)
            SettingsSwitchRow(
                title = "Pano geçmişini kaydet",
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    ClipboardStore.setEnabled(context, it)
                },
            )
            // Pano düğmesinin ayarı Pano'nun kendi sayfasında (kullanıcı
            // 2026-12-11); tercih yine klavye düğmelerinin dosyasında, çünkü
            // düğmeyi klavye açılınca sesli yazma kodu çiziyor.
            SettingsSwitchRow(
                title = "Klavyenin üstünde Pano düğmesi",
                checked = clipButton,
                onCheckedChange = {
                    clipButton = it
                    voicePrefs.edit().putBoolean(VoiceTyping.KEY_CLIPBOARD_BUTTON, it).apply()
                },
            )
        }

        settingsGroup(
            key = "hazir_metinler",
            title = "Hazır metinler",
            info = InfoSpec(
                title = "Doldurulacak yerler",
                text = "Metnin içine süslü ayraçla {Tarih} ya da {Tutar} gibi bir ad yaz. " +
                    "Metni kullanırken bu yerler sorulur.",
            ),
        ) {
            if (visibleSnippets.isEmpty()) EmptyLine("Hazır metin yok")
            visibleSnippets.forEach { snip ->
                MerkezListRow(
                    headline = snip.title,
                    supporting = snip.body,
                    headlineStyle = MaterialTheme.typography.titleSmall,
                    headlineMaxLines = 1,
                    onClick = { openSnippet = snip },
                    modifier = Modifier.settingsRow(),
                    contentPadding = RowPadding,
                )
            }
            SettingsActionRow(title = "Hazır metin ekle", icon = MerkezIcons.Add, onClick = { addingSnippet = true })
        }

        settingsGroup(key = "gecmis", title = "Geçmiş") {
            if (visibleItems.isNotEmpty()) {
                MerkezSearchField(
                    query = query,
                    onQueryChange = {
                        query = it
                        limit = PAGE
                    },
                    placeholder = "Panoda ara",
                    modifier = Modifier
                        .settingsRow()
                        .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                )
            }
            if (filteredItems.isEmpty()) EmptyLine(if (visibleItems.isEmpty()) "Pano boş" else "Eşleşme yok")
            filteredItems.take(limit).forEach { item ->
                MerkezListRow(
                    headline = item.text,
                    overline = if (item.pinned) "Sabitli" else null,
                    headlineStyle = MaterialTheme.typography.bodyMedium,
                    headlineMaxLines = 3,
                    onClick = { openItem = item },
                    modifier = Modifier.settingsRow(),
                    contentPadding = RowPadding,
                )
            }
            if (filteredItems.size > limit) {
                SettingsActionRow(title = "Daha fazla göster", icon = MerkezIcons.ChevronDown, onClick = { limit += PAGE })
            }
            if (unpinned > 0) {
                SettingsActionRow(
                    title = "Sabitlenmeyenleri temizle",
                    icon = MerkezIcons.Trash,
                    destructive = true,
                    onClick = { confirmClear = true },
                )
            }
        }
    }

    openItem?.let { item ->
        MerkezActionSheet(
            onDismiss = { openItem = null },
            title = preview(item.text),
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction("Kopyala", MerkezIcons.Copy, onClick = { copyToClipboard(item.text) }),
                        SheetAction(
                            if (item.pinned) "Sabitlemeyi kaldır" else "Sabitle",
                            MerkezIcons.Pin,
                            onClick = {
                                ClipboardStore.togglePin(context, item.id)
                                refresh()
                            },
                        ),
                        SheetAction("Düzenle", MerkezIcons.Edit, onClick = { editingItem = item }),
                        SheetAction(
                            "Sil",
                            MerkezIcons.Trash,
                            destructive = true,
                            onClick = { deleteWithUndo(item.id, "Kopya silindi") { ClipboardStore.deleteItem(context, item.id) } },
                        ),
                    ),
                ),
            ),
        )
    }

    openSnippet?.let { snip ->
        MerkezActionSheet(
            onDismiss = { openSnippet = null },
            title = snip.title,
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction("Kopyala", MerkezIcons.Copy, onClick = { copyToClipboard(snip.body) }),
                        SheetAction("Düzenle", MerkezIcons.Edit, onClick = { editingSnippet = snip }),
                        SheetAction(
                            "Sil",
                            MerkezIcons.Trash,
                            destructive = true,
                            onClick = { deleteWithUndo(snip.id, "Hazır metin silindi") { ClipboardStore.deleteSnippet(context, snip.id) } },
                        ),
                    ),
                ),
            ),
        )
    }

    if (confirmClear) {
        MerkezConfirmDialog(
            title = "${MerkezFormat.count(unpinned, "kopya")} silinsin mi?",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                confirmClear = false
                ClipboardStore.clearUnpinned(context)
                refresh()
            },
            onDismiss = { confirmClear = false },
        )
    }

    editingItem?.let { editing ->
        ClipEditSheet(
            initial = editing.text,
            onDismiss = { editingItem = null },
            onSave = {
                ClipboardStore.updateText(context, editing.id, it)
                refresh()
            },
        )
    }

    val activeEdit = editingSnippet
    if (addingSnippet || activeEdit != null) {
        SnippetEditorSheet(
            initial = activeEdit,
            onDismiss = {
                addingSnippet = false
                editingSnippet = null
            },
            onSave = { title, body ->
                ClipboardStore.saveSnippet(context, title, body, activeEdit?.id)
                refresh()
            },
        )
    }
}

/** Bir seferde gösterilen kopya sayısı; bütün geçmiş (150) birden çizilmesin. */
private const val PAGE = 80

private val RowPadding = PaddingValues(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm)

/** Kopya binlerce harf olabiliyor; kutu kendi içinde kaysın ki Kaydet ekranda kalsın. */
private val MaxTextHeight = 240.dp

/** Uzun kopyanın eylem penceresi başlığı: ilk satırın başı. */
private fun preview(text: String): String {
    val line = text.trim().lineSequence().first()
    return if (line.length <= 60) line else line.take(60).trimEnd() + "…"
}

@Composable
private fun ClipEditSheet(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    // Bilerek kalıcı değil: telefon çevrilince pencere kapanıyor, saklanan yazı sonra
    // düzenlenen başka bir kopyanın kutusuna gelip onun üstüne kaydedilirdi.
    var text by remember { mutableStateOf(initial) }
    MerkezSheet(onDismiss = onDismiss, title = "Kopyayı düzenle") {
        val close = rememberCloseSheet()
        MerkezTextField(
            value = text,
            onValueChange = { text = it },
            label = "Metin",
            singleLine = false,
            minLines = 3,
            modifier = Modifier.heightIn(max = MaxTextHeight),
        )
        SaveRow(enabled = text.isNotBlank(), onCancel = { close {} }, onSave = { close { onSave(text) } })
    }
}

@Composable
private fun SnippetEditorSheet(
    initial: ClipboardSnippet?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember { mutableStateOf(initial?.body.orEmpty()) }
    MerkezSheet(onDismiss = onDismiss, title = if (initial == null) "Hazır metin ekle" else "Hazır metni düzenle") {
        val close = rememberCloseSheet()
        MerkezTextField(value = title, onValueChange = { title = it }, label = "Başlık")
        MerkezTextField(
            value = body,
            onValueChange = { body = it },
            label = "Metin",
            singleLine = false,
            minLines = 3,
            modifier = Modifier.heightIn(max = MaxTextHeight),
        )
        SaveRow(
            enabled = title.isNotBlank() && body.isNotBlank(),
            onCancel = { close {} },
            onSave = { close { onSave(title, body) } },
        )
    }
}

@Composable
private fun SaveRow(enabled: Boolean, onCancel: () -> Unit, onSave: () -> Unit) {
    SettingsButtonRow(
        alignEnd = true,
        actions = listOf(
            RowAction("Vazgeç", onClick = onCancel, emphasis = ActionEmphasis.Text),
            RowAction("Kaydet", onClick = onSave, emphasis = ActionEmphasis.Primary, enabled = enabled),
        ),
    )
}

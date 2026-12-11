package com.ahmety.uygulama.ui.gestures

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.feature.gestures.VoiceTyping
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.feature.gestures.ClipboardItem
import com.ahmety.uygulama.feature.gestures.ClipboardSnippet
import com.ahmety.uygulama.feature.gestures.ClipboardStore
import java.util.Locale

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
    var query by remember { mutableStateOf("") }
    var editingSnippet by remember { mutableStateOf<ClipboardSnippet?>(null) }
    var addingSnippet by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var editingItem by remember { mutableStateOf<ClipboardItem?>(null) }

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
        Toast.makeText(context, "Kopyalandı", Toast.LENGTH_SHORT).show()
    }

    val normQ = query.trim().lowercase(Locale.forLanguageTag("tr"))
    val filteredItems = if (normQ.isEmpty()) {
        items
    } else {
        items.filter { it.text.lowercase(Locale.forLanguageTag("tr")).contains(normQ) }
    }

    MerkezScreen(title = "Pano", onBack = onBack, modifier = modifier) {
        settingsGroup(key = "genel") {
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

        settingsGroup(key = "hazir_metinler", title = "Hazır metinler") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MerkezSpacing.md),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (snippets.isEmpty()) {
                    Text(
                        text = "Hazır metin yok.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snippets.forEach { snip ->
                        SnippetRow(
                            snippet = snip,
                            onCopy = { copyToClipboard(snip.body) },
                            onEdit = { editingSnippet = snip },
                            onDelete = {
                                ClipboardStore.deleteSnippet(context, snip.id)
                                refresh()
                            },
                        )
                    }
                }
                OutlinedButton(onClick = { addingSnippet = true }) {
                    Text("Hazır metin ekle")
                }
            }
        }

        settingsGroup(key = "gecmis", title = "Geçmiş") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MerkezSpacing.md),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Ara") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filteredItems.isEmpty()) {
                    Text(
                        text = if (items.isEmpty()) "Pano boş." else "Eşleşme yok.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    filteredItems.take(80).forEach { item ->
                        HistoryRow(
                            item = item,
                            expanded = expandedId == item.id,
                            onToggle = { expandedId = if (expandedId == item.id) null else item.id },
                            onEdit = { editingItem = item },
                            onCopy = { copyToClipboard(item.text) },
                            onTogglePin = {
                                ClipboardStore.togglePin(context, item.id)
                                refresh()
                            },
                            onDelete = {
                                ClipboardStore.deleteItem(context, item.id)
                                expandedId = null
                                refresh()
                            },
                        )
                    }
                }
                if (items.any { !it.pinned }) {
                    TextButton(onClick = {
                        ClipboardStore.clearUnpinned(context)
                        refresh()
                    }) {
                        Text("Sabitlenmeyenleri temizle", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    editingItem?.let { editing ->
        ClipEditDialog(
            initial = editing.text,
            onDismiss = { editingItem = null },
            onSave = {
                ClipboardStore.updateText(context, editing.id, it)
                editingItem = null
                refresh()
            },
        )
    }

    val activeEdit = editingSnippet
    if (addingSnippet || activeEdit != null) {
        SnippetEditorDialog(
            initial = activeEdit,
            onDismiss = {
                addingSnippet = false
                editingSnippet = null
            },
            onSave = { title, body ->
                ClipboardStore.saveSnippet(context, title, body, activeEdit?.id)
                addingSnippet = false
                editingSnippet = null
                refresh()
            },
        )
    }
}

@Composable
private fun SnippetRow(
    snippet: ClipboardSnippet,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { menuOpen = true }
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(snippet.title, style = MaterialTheme.typography.titleSmall)
            Text(
                snippet.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (menuOpen) {
            FloatingActionBarPopup(
                actions = listOf(
                    PopupBarAction("Kopyala") { menuOpen = false; onCopy() },
                    PopupBarAction("Düzenle") { menuOpen = false; onEdit() },
                    PopupBarAction("Sil", danger = true) { menuOpen = false; onDelete() },
                ),
                onDismiss = { menuOpen = false },
            )
        }
    }
}

/** Metne dokununca tıpkı metin seçme çubuğu gibi üzerinde yatay eylem kutucuğu çıkar. */
@Composable
private fun HistoryRow(
    item: ClipboardItem,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.pinned) {
                Text("Sabitli", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (expanded) {
            FloatingActionBarPopup(
                actions = listOf(
                    PopupBarAction("Kopyala") { onToggle(); onCopy() },
                    PopupBarAction(if (item.pinned) "Kaldır" else "Sabitle") { onToggle(); onTogglePin() },
                    PopupBarAction("Düzenle") { onToggle(); onEdit() },
                    PopupBarAction("Sil", danger = true) { onToggle(); onDelete() },
                ),
                onDismiss = onToggle,
            )
        }
    }
}

private data class PopupBarAction(
    val label: String,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)

/** Metin seçince çıkan "Kopyala | Yapıştır" araç çubuğu gibi yüzen yatay kutucuk. */
@Composable
private fun FloatingActionBarPopup(
    actions: List<PopupBarAction>,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val yOffset = with(density) { (-44).dp.roundToPx() }
    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(0, yOffset),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                actions.forEachIndexed { idx, action ->
                    if (idx > 0) {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 8.dp)
                                .width(1.dp)
                                .height(16.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (action.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clickable(onClick = action.onClick)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipEditDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kopyayı düzenle") },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), maxLines = 8)
        },
        confirmButton = { Button(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

@Composable
private fun SnippetEditorDialog(
    initial: ClipboardSnippet?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember(initial) { mutableStateOf(initial?.body.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Hazır metin ekle" else "Hazır metni düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Başlık (ör. IBAN, Teklif)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Metin (boşluk için {Alan})") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && body.isNotBlank(),
                onClick = { onSave(title, body) },
            ) { Text("Kaydet") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Vazgeç") }
        },
    )
}

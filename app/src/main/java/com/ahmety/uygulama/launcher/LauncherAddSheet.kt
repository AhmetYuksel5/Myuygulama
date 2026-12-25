package com.ahmety.uygulama.launcher

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ana sayfaya eklenebilecekler; sıra pencerede soldan sağa, yukarıdan aşağı. */
internal enum class AddKind(val label: String) {
    APP("Uygulama"),
    SHORTCUT("Kısayol"),
    FOLDER("Klasör"),
    WIDGET("Widget"),
    CONTACT("Kişi"),
    PAGE("Sayfa"),
}

private fun AddKind.icon(): ImageVector = when (this) {
    AddKind.APP -> MerkezIcons.Apps
    AddKind.SHORTCUT -> MerkezIcons.OpenExternal
    AddKind.FOLDER -> MerkezIcons.Folder
    AddKind.WIDGET -> MerkezIcons.Widgets
    AddKind.CONTACT -> MerkezIcons.Phone
    AddKind.PAGE -> MerkezIcons.Cards
}

/**
 * Boş alan menüsündeki "Ekle": üçlü iki sıra büyük kutucuk (kullanıcı
 * 2026-12-15: "Uygulama, kısayol, klasör, widget, kişi çıksın; tasarımı
 * işlevi kötü olmasın"). Kutucuk başparmakla rahat basılacak boyda.
 */
@Composable
internal fun AddSheet(onDismiss: () -> Unit, onPick: (AddKind) -> Unit) {
    val home by LauncherStore.state.collectAsState()
    MerkezSheet(onDismiss = onDismiss, title = "Ekle", edgeToEdge = true) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AddKind.entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { kind ->
                        // Sayfa sınırı dolunca dokunmak hiçbir şey yapmıyordu; artık soluk duruyor.
                        val full = kind == AddKind.PAGE && home.pages >= HomePages.MAX
                        Column(
                            Modifier
                                .weight(1f)
                                .alpha(if (full) 0.38f else 1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(enabled = !full) { onPick(kind) }
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(kind.icon(), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.size(10.dp))
                            Text(kind.label, fontSize = 14.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
        }
    }
}

/**
 * Uygulama kısayolu seçme: kısayolu olan her uygulama başlık, altında
 * kısayolları. Dokununca ana sayfaya, menünün açıldığı sayfaya ekleniyor.
 */
@Composable
internal fun ShortcutPickerSheet(onDismiss: () -> Unit, onPicked: () -> Unit, page: Int) {
    val context = LocalContext.current
    // Kısayolları yalnız varsayılan ana ekran okuyabiliyor; seçim yapılıp dönülünce liste yeniden okunuyor.
    var isHome by remember { mutableStateOf(isDefaultHome(context)) }
    LifecycleResumeEffect(Unit) {
        isHome = isDefaultHome(context)
        onPauseOrDispose { }
    }
    val groups by produceState<List<Pair<LauncherApp, List<LoadedShortcut>>>?>(null, isHome) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching { allShortcuts(context, LauncherPlatform.apps(context)) }.getOrDefault(emptyList())
        }
    }
    val chats = rememberChatPicker { id, label ->
        val added = LauncherStore.addShortcut(id, label, page)
        Toast.makeText(context, if (added) "Ana ekrana eklendi" else "Zaten ana ekranda", Toast.LENGTH_SHORT).show()
        onPicked()
    }
    MerkezSheet(onDismiss = onDismiss, title = "Kısayol", edgeToEdge = true, scrollable = false) {
        val list = groups
        when {
            list == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() && !isHome && chats.pickers.isEmpty() -> MerkezButton(
                onClick = { openHomeSettings(context) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.sm),
            ) { Text("Varsayılan ana ekran yap") }
            list.isEmpty() && chats.pickers.isEmpty() -> Text("Kısayol bulunamadı", modifier = Modifier.padding(24.dp))
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                items(chats.pickers, key = { "sohbet/" + it.component.flattenToShortString() }) { ChatPickerRow(it) { chats.open(it) } }
                list.forEach { (app, shortcuts) ->
                    item(key = "h" + app.pkg) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(app.pkg, 22)
                            Spacer(Modifier.width(10.dp))
                            Text(app.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    items(shortcuts, key = { app.pkg + "/" + it.info.id }) { s ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val added = pinToHome(context, s, page)
                                    Toast.makeText(context, if (added) "Ana ekrana eklendi" else "Zaten ana ekranda", Toast.LENGTH_SHORT).show()
                                    onPicked()
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val bmp = s.icon
                            if (bmp != null) Image(bmp, null, Modifier.size(32.dp)) else Spacer(Modifier.size(32.dp))
                            Spacer(Modifier.width(16.dp))
                            Text(s.label, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }
}

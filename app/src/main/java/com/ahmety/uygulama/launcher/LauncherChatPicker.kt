package com.ahmety.uygulama.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toBitmap
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing

/**
 * WhatsApp'ın kendi "sohbet kısayolu" ekranı (kullanıcı 2026-12-25: "WhatsApp sohbet diye bir
 * seçenek olsa, ona tıklayıp gider sohbeti seçerdik"). Öneriler yalnız son sohbetler; gruplar
 * çoğu zaman orada yok. Bu ekranda bütün sohbetler ve gruplar aranıp seçiliyor.
 */
internal class ChatPicker(val component: ComponentName, val label: String)

internal fun chatPickers(context: Context): List<ChatPicker> {
    val pm = context.packageManager
    return listOf("com.whatsapp", "com.whatsapp.w4b").flatMap { pkg ->
        runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT).setPackage(pkg), 0) }
            .getOrNull().orEmpty()
            .filter { it.activityInfo.exported && it.activityInfo.permission == null }
            .map { ChatPicker(ComponentName(pkg, it.activityInfo.name), it.loadLabel(pm).toString()) }
    }
}

internal class ChatPickerState(val pickers: List<ChatPicker>, val open: (ChatPicker) -> Unit)

/** [onPicked]: seçilen sohbetin kısayol kimliği ve adı; vazgeçilirse çağrılmıyor. */
@Composable
internal fun rememberChatPicker(onPicked: (id: String, label: String) -> Unit): ChatPickerState {
    val context = LocalContext.current
    val picked by rememberUpdatedState(onPicked)
    var pkg by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) return@rememberLauncherForActivityResult
        val saved = readShortcut(context, pkg, data)
        if (saved == null) {
            Toast.makeText(context, "Kısayol alınamadı", Toast.LENGTH_SHORT).show()
        } else {
            picked(saved.first, saved.second)
        }
    }
    return remember {
        ChatPickerState(chatPickers(context)) { p ->
            pkg = p.component.packageName
            runCatching { launcher.launch(Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(p.component)) }
                .onFailure { Toast.makeText(context, "Açılamadı", Toast.LENGTH_SHORT).show() }
        }
    }
}

/** Uygulama kısayolu yeni usulle (sistem isteği) ya da eski usulle (niyet, ad, resim) veriyor. */
private fun readShortcut(context: Context, pkg: String, data: Intent): Pair<String, String>? {
    val request = runCatching { context.getSystemService(LauncherApps::class.java)?.getPinItemRequest(data) }.getOrNull()
    if (request != null) return PinnedShortcuts.accept(context, request)
    @Suppress("DEPRECATION")
    val target = IntentCompat.getParcelableExtra(data, Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java) ?: return null
    @Suppress("DEPRECATION")
    val label = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME).orEmpty()
    @Suppress("DEPRECATION")
    val icon = IntentCompat.getParcelableExtra(data, Intent.EXTRA_SHORTCUT_ICON, Bitmap::class.java) ?: runCatching {
        val res = IntentCompat.getParcelableExtra(data, Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource::class.java)
        val owner = context.packageManager.getResourcesForApplication(res!!.packageName)
        owner.getDrawable(owner.getIdentifier(res.resourceName, null, null), null).toBitmap(192, 192)
    }.getOrNull()
    return PinnedShortcuts.acceptLegacy(context, pkg, target, label, icon)
}

@Composable
internal fun ChatPickerRow(picker: ChatPicker, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(picker.component.packageName, 32)
        Text(picker.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

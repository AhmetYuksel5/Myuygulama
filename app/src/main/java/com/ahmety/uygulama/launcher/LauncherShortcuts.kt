package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.provider.Settings
import android.util.DisplayMetrics
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Menüde gösterilecek kısayolun saf özeti; sıralama mantığı testte Android'siz denensin diye. */
data class ShortcutRef(val id: String, val label: String, val rank: Int)

object LauncherShortcutModel {
    const val MAX = 5

    /** Sistem sırayı garanti etmiyor; uygulamanın verdiği rank'e göre ilk beşi, adı boşları atarak. */
    fun pick(all: List<ShortcutRef>): List<ShortcutRef> =
        all.filter { it.label.isNotBlank() }.distinctBy { it.id }.sortedBy { it.rank }.take(MAX)
}

private class LoadedShortcut(val info: ShortcutInfo, val label: String, val icon: ImageBitmap?)

/** Kısayolları yalnız varsayılan ana ekran okuyabiliyor; yetki sorusu bu yüzden tek yerde. */
private fun launcherApps(context: Context) = context.getSystemService(LauncherApps::class.java)

private fun hasHostPermission(context: Context) =
    runCatching { launcherApps(context)?.hasShortcutHostPermission() == true }.getOrDefault(false)

private fun loadShortcuts(context: Context, pkg: String): List<LoadedShortcut> {
    val la = launcherApps(context) ?: return emptyList()
    if (!hasHostPermission(context)) return emptyList()
    // Android 11+'da sohbet kısayolları (WhatsApp'ın son sohbetleri gibi) "önbellekte"
    // tutuluyor; bu bayrak olmadan liste o uygulamalarda boş geliyordu.
    val cached = if (android.os.Build.VERSION.SDK_INT >= 30) LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED else 0
    val query = LauncherApps.ShortcutQuery()
        .setPackage(pkg)
        .setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                cached,
        )
    val infos = runCatching { la.getShortcuts(query, Process.myUserHandle()) }.getOrNull().orEmpty()
        .filter { it.isEnabled }
    val byId = infos.associateBy { it.id }
    val refs = infos.map { ShortcutRef(it.id, (it.shortLabel ?: it.longLabel ?: "").toString(), it.rank) }
    return LauncherShortcutModel.pick(refs).mapNotNull { ref ->
        val info = byId[ref.id] ?: return@mapNotNull null
        val icon = runCatching {
            la.getShortcutIconDrawable(info, DisplayMetrics.DENSITY_DEFAULT)?.toBitmap(48, 48)?.asImageBitmap()
        }.getOrNull()
        LoadedShortcut(info, ref.label, icon)
    }
}

/**
 * Simge menüsünün üstündeki uygulama kısayolları. Okuma IO'da; yetki
 * yoksa ya da liste boşsa hiç satır çıkmıyor.
 */
@Composable
internal fun AppShortcutMenuItems(pkg: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val list by produceState(emptyList<LoadedShortcut>(), pkg) {
        value = withContext(Dispatchers.IO) { runCatching { loadShortcuts(context, pkg) }.getOrDefault(emptyList()) }
    }
    list.forEach { s ->
        DropdownMenuItem(
            text = { Text(s.label) },
            leadingIcon = s.icon?.let { bmp -> { Image(bmp, null, Modifier.size(24.dp)) } },
            onClick = {
                onDone()
                runCatching {
                    launcherApps(context)?.startShortcut(s.info, null, null)
                }
            },
        )
    }
}

/** Sistem bizi ana ekran seçtiyse HOME niyeti bize çözülüyor; ayarlardaki durum satırı bundan. */
internal fun isDefaultHome(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val res = runCatching { context.packageManager.resolveActivity(intent, 0) }.getOrNull()
    return res?.activityInfo?.packageName == context.packageName
}

/** Bazı üreticilerde HOME ayarı yok; o zaman genel varsayılan uygulamalar sayfası. */
internal fun openHomeSettings(context: Context) {
    val tries = listOf(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
    for (action in tries) {
        val ok = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (ok) return
    }
}

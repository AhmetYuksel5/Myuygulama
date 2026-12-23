package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.provider.Settings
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
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Menüde gösterilecek kısayolun saf özeti; sıralama mantığı testte Android'siz denensin diye. */
data class ShortcutRef(val id: String, val label: String, val rank: Int)

object LauncherShortcutModel {
    const val MAX = 5

    /** Sistem sırayı garanti etmiyor; uygulamanın verdiği rank'e göre ilk beşi, adı boşları atarak. */
    fun pick(all: List<ShortcutRef>, max: Int = MAX): List<ShortcutRef> =
        all.filter { it.label.isNotBlank() }.distinctBy { it.id }.sortedBy { it.rank }.take(max)
}

internal class LoadedShortcut(val info: ShortcutInfo, val label: String, val icon: ImageBitmap?)

/** Kısayolları yalnız varsayılan ana ekran okuyabiliyor; yetki sorusu bu yüzden tek yerde. */
private fun launcherApps(context: Context) = context.getSystemService(LauncherApps::class.java)

private fun hasHostPermission(context: Context) =
    runCatching { launcherApps(context)?.hasShortcutHostPermission() == true }.getOrDefault(false)

private fun loadShortcuts(context: Context, pkg: String, max: Int = LauncherShortcutModel.MAX): List<LoadedShortcut> {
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
    // Listelerde en büyük 32 dp çiziliyor; 48 pikselden büyütülünce bulanık duruyordu.
    val metrics = context.resources.displayMetrics
    val side = (32 * metrics.density).roundToInt().coerceAtLeast(1)
    val refs = infos.map { ShortcutRef(it.id, (it.shortLabel ?: it.longLabel ?: "").toString(), it.rank) }
    return LauncherShortcutModel.pick(refs, max).mapNotNull { ref ->
        val info = byId[ref.id] ?: return@mapNotNull null
        val icon = runCatching {
            la.getShortcutIconDrawable(info, metrics.densityDpi)?.toBitmap(side, side)?.asImageBitmap()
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

/** Harekete atanabilecek bir kısayol ve sahibi uygulamanın adı. */
internal class GestureShortcut(val label: String, val appLabel: String, val shortcut: LoadedShortcut)

private val WHATSAPPS = listOf("com.whatsapp", "com.whatsapp.w4b")

/**
 * Harekete atanabilecek kısayollar (kullanıcı 2026-12-20: "hareketlerden birine WhatsApp
 * grubu koymak istiyorum"). WhatsApp'ınkiler (son sohbetler ve gruplar, sabitlenenler) önde
 * ve daha çok; sonra öteki uygulamalarınki. Yetki yoksa (varsayılan ana ekran değiliz) boş.
 */
internal fun gestureShortcuts(context: Context, apps: List<LauncherApp>): List<GestureShortcut> {
    if (!hasHostPermission(context)) return emptyList()
    // Uygulamalar Türkçe sırada geliyor; bu sıralama sırayı bozmadan yalnız WhatsApp'ı öne alıyor.
    val ordered = apps.sortedBy { it.pkg !in WHATSAPPS }
    return ordered.flatMap { app ->
        loadShortcuts(context, app.pkg, max = if (app.pkg in WHATSAPPS) 40 else LauncherShortcutModel.MAX)
            .map { GestureShortcut(it.label, app.label, it) }
    }
}

/**
 * Seçilen kısayolu sisteme sabitler (son sohbet kısayolları zamanla düşüyor; sabitlenen
 * kalıyor) ve hareketin saklayacağı kimliği verir.
 */
internal fun pinForGesture(context: Context, s: LoadedShortcut): String? {
    val la = launcherApps(context) ?: return null
    val pkg = s.info.`package`
    val pinned = runCatching {
        la.getShortcuts(
            LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
            Process.myUserHandle(),
        )
    }.getOrNull().orEmpty().map { it.id }
    runCatching { la.pinShortcuts(pkg, (pinned + s.info.id).distinct(), Process.myUserHandle()) }
    val id = PinnedShortcuts.itemId(pkg, s.info.id)
    PinnedShortcuts.saveLabel(context, id, s.label)
    return id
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

/**
 * Kısayolu olan bütün uygulamalar, [apps] sırasıyla ("Ekle › Kısayol" listesi).
 * Yetki yoksa (varsayılan ana ekran değiliz) boş.
 */
internal fun allShortcuts(context: Context, apps: List<LauncherApp>): List<Pair<LauncherApp, List<LoadedShortcut>>> {
    if (!hasHostPermission(context)) return emptyList()
    return apps.mapNotNull { app ->
        loadShortcuts(context, app.pkg).takeIf { it.isNotEmpty() }?.let { app to it }
    }
}

/**
 * Kısayolu ana sayfaya sabitler: sistem kaydına (uygulama kısayolu silse de
 * çalışsın diye) ve ana sayfaya [page] sayfasında. Sabitleme listesi
 * uygulama başına tek parça: eskilerin üstüne yazmasın diye önce okunuyor.
 */
internal fun pinToHome(context: Context, s: LoadedShortcut, page: Int): Boolean {
    val la = launcherApps(context) ?: return false
    val pkg = s.info.`package`
    val pinned = runCatching {
        la.getShortcuts(
            LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
            Process.myUserHandle(),
        )
    }.getOrNull().orEmpty().map { it.id }
    runCatching { la.pinShortcuts(pkg, (pinned + s.info.id).distinct(), Process.myUserHandle()) }
    val id = PinnedShortcuts.itemId(pkg, s.info.id)
    saveShortcutIcon(context, la, s.info, id)?.let { LauncherStore.setCustomIcon(id, it) }
    return LauncherStore.addShortcut(id, s.label, page)
}

private fun saveShortcutIcon(context: Context, la: LauncherApps, info: ShortcutInfo, id: String): CustomIcon.Image? = runCatching {
    la.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)
        ?.toBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888)
}.getOrNull()?.let { LauncherIconFiles.saveBitmap(context, id, it) }

/**
 * Sabitlenmiş kısayolun kendi simgesini sistemden yeniden okuyup dosyaya yazar; okunamazsa
 * (varsayılan ana ekran değiliz, kısayol silinmiş) null. Diske yazıyor: ana iş parçacığında çağrılmaz.
 */
internal fun reloadShortcutIcon(context: Context, itemId: String): CustomIcon.Image? {
    val (pkg, shortcutId) = PinnedShortcuts.parse(itemId) ?: return null
    val la = launcherApps(context) ?: return null
    val info = runCatching {
        la.getShortcuts(
            LauncherApps.ShortcutQuery().setPackage(pkg).setShortcutIds(listOf(shortcutId))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
            Process.myUserHandle(),
        )
    }.getOrNull()?.firstOrNull() ?: return null
    return saveShortcutIcon(context, la, info, itemId)
}

/**
 * Başlatıcının telefondaki simgesi (manifestte ayrı, varsayılan kapalı giriş).
 * Başlatıcıyı kullanmayanın uygulama listesinde ikinci bir simge durmasın
 * (kullanıcı 2026-12-17: "varsayılan olarak simge gelmesin, aktif edilince gözüksün").
 */
object LauncherIcon {
    private const val PREFS = "baslatici_simge"
    private const val K_MIGRATED = "ilk_karar"

    private fun component(context: Context) =
        android.content.ComponentName(context.packageName, "com.ahmety.uygulama.launcher.LauncherIcon")

    fun isOn(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(component(context)) ==
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun set(context: Context, on: Boolean) {
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                component(context),
                if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP,
            )
        }
    }

    /**
     * Bir kez: başlatıcıyı zaten ana ekran yapmış olanda simge açık başlasın; güncellemeyle
     * simgesi kaybolmasın. Öbür herkeste kapalı kalıyor.
     */
    fun migrate(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getBoolean(K_MIGRATED, false)) return
        if (isDefaultHome(context)) set(context, true)
        p.edit().putBoolean(K_MIGRATED, true).apply()
    }
}

package com.ahmety.uygulama.ui.gestures

import android.content.Context
import android.content.Intent
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.ahmety.uygulama.core.designsystem.PickerApp
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cihazdaki bir uygulama: paket adı ve kullanıcıya görünen adı. */
data class AppInfo(val packageName: String, val label: String)

/**
 * Türkçe sıralama: `lowercase()` ile sıralayınca "Çevir", "Şikayet" ve
 * "İş" gibi adlar Z'den sonraya düşüyordu; Collator harfleri alfabedeki
 * yerine koyuyor.
 */
private fun turkishCollator(): Collator =
    Collator.getInstance(Locale("tr")).apply { strength = Collator.SECONDARY }

/**
 * Cihazdaki başlatılabilir uygulamaları alfabetik döndürür.
 *
 * Kenar hareketine "şu uygulamayı aç" atarken seçim listesi buradan
 * geliyor. Eskiden kendi ana ekranımızın parçasıydı; ana ekran kalkınca
 * hareketler ekranıyla birlikte kaldı — tek kullanıcısı o.
 *
 * Sorgu birkaç yüz uygulamada yavaş; çağıran taraf listeyi kutu açılınca
 * bir kez hazırlıyor.
 */
fun loadLaunchableApps(context: Context): List<AppInfo> {
    val packages = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val collator = turkishCollator()
    return runCatching {
        packages.queryIntentActivities(intent, 0)
            .mapNotNull { resolved ->
                val name = resolved.activityInfo?.packageName ?: return@mapNotNull null
                AppInfo(name, resolved.loadLabel(packages).toString())
            }
            .distinctBy { it.packageName }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }.getOrDefault(emptyList())
}

/** Seçicideki ikon boyu; satırdaki 40'lık kutuyla aynı. */
private const val PICKER_ICON_DP = 40

/**
 * Uygulama ikonları süreç boyunca saklanıyor: seçici her açılışta yüzlerce
 * ikonu yeniden çözerse alt pencere saniyelerce boş kalıyordu. 300 ikon
 * 40'lık kutuda birkaç MB eder; sınır yine de bellek sıkışınca eskileri
 * bıraksın diye var.
 */
private val iconCache = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/**
 * Ortak uygulama seçicisinin ([com.ahmety.uygulama.core.designsystem.AppPickerSheet])
 * listesi: ikonlu, Türkçe sıralı.
 *
 * Paket yöneticisi sorgusu ve ikon çözme ana iş parçacığında yapılırsa
 * pencere açılırken takılıyordu; bu yüzden askıya alınan fonksiyon ve IO.
 */
suspend fun loadPickerApps(context: Context): List<PickerApp> = withContext(Dispatchers.IO) {
    val packages = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val collator = turkishCollator()
    val sizePx = (PICKER_ICON_DP * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    runCatching {
        packages.queryIntentActivities(intent, 0)
            .distinctBy { it.activityInfo?.packageName }
            .mapNotNull { resolved ->
                val name = resolved.activityInfo?.packageName ?: return@mapNotNull null
                val label = resolved.loadLabel(packages).toString()
                val icon = iconCache.get(name) ?: runCatching {
                    resolved.loadIcon(packages).toBitmap(sizePx, sizePx).asImageBitmap()
                }.getOrNull()?.also { iconCache.put(name, it) }
                PickerApp(id = name, label = label, icon = icon)
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }.getOrDefault(emptyList())
}

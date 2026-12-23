package com.ahmety.uygulama.launcher

import android.app.Activity
import android.app.ActivityOptions
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.util.SizeF
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSearchField
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import java.text.Collator
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Başlatıcının widget barındırması. Widget'ı canlı tutan şey AppWidgetHost:
 * dinlerken sağlayıcının her güncellemesi (liste kaydırma, kutucuk işareti,
 * saat) görünüme işleniyor. Host süreç boyunca tek: her ekran kendi hostunu
 * kursaydı aynı kimlikle ikinci dinleyici öncekini sessizce düşürürdü.
 * Dinleme etkinliğin onStart/onStop'una bağlı (LauncherActivity).
 */
object LauncherWidgets {
    /** Eski denemeyle aynı kimlik: o zaman ayrılmış kimlikler de temizlensin. */
    private const val HOST_ID = 0x4D45524B
    const val REQ_CONFIGURE = 0x5743

    @Volatile
    private var host: AppWidgetHost? = null

    fun host(context: Context): AppWidgetHost =
        host ?: synchronized(this) {
            host ?: AppWidgetHost(context.applicationContext, HOST_ID).also { host = it }
        }

    fun manager(context: Context): AppWidgetManager = AppWidgetManager.getInstance(context.applicationContext)

    fun startListening(context: Context) {
        runCatching { host(context).startListening() }
    }

    fun stopListening(context: Context) {
        runCatching { host(context).stopListening() }
    }

    /** Eklenirken ilk boyu ekrana sığdırmak için ana sayfanın son ölçüsü (dp). */
    @Volatile
    var areaW = 360

    @Volatile
    var areaH = 640

    /**
     * Ekleme akışındaki widget: kimlik ayrıldı, izin ya da kurulum ekranı
     * bekleniyor. Kurulumdan dönünce etkinlik yeniden kurulmuş olabileceği
     * için Compose durumunda değil burada.
     */
    private data class Pending(val id: Int, val w: Int, val h: Int, val provider: String, val page: Int)

    @Volatile
    private var pending: Pending? = null

    /**
     * Kimlik ayırıp sistemin izniyle bağlamaya çalışır; izin ekranı gerekiyorsa niyeti döner.
     * [page]: widget'ın konacağı, seçerken açık olan sayfa.
     */
    fun begin(activity: Activity, info: AppWidgetProviderInfo, page: Int): Intent? {
        val pending0 = pending
        if (pending0 != null) cancel(activity)
        val id = runCatching { host(activity).allocateAppWidgetId() }.getOrNull()
        if (id == null) {
            toast(activity, "Widget eklenemedi")
            return null
        }
        val density = activity.resources.displayMetrics.density
        val (w, h) = WidgetSizing.initial(
            (info.minWidth / density).roundToInt(),
            (info.minHeight / density).roundToInt(),
            areaW,
            areaH,
        )
        pending = Pending(id, w, h, info.provider.flattenToString(), page)
        val bound = runCatching {
            manager(activity).bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)
        }.getOrDefault(false)
        if (bound) {
            configureOrFinish(activity)
            return null
        }
        return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
    }

    /** "İzin ver" ekranından dönüş. */
    fun afterBind(activity: Activity, ok: Boolean) {
        if (pending == null) return
        if (ok) configureOrFinish(activity) else cancel(activity)
    }

    /**
     * Sağlayıcının kurulum ekranı varsa önce o (ör. hangi listenin
     * görüneceği). Host'un kendi çağrısı kullanılıyor: kurulum etkinliği
     * başka profilde ya da dışa kapalı olsa da sistem açabiliyor.
     */
    private fun configureOrFinish(activity: Activity) {
        val p = pending ?: return
        val info = manager(activity).getAppWidgetInfo(p.id)
        if (info == null) {
            cancel(activity)
            return
        }
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) {
            finish()
            return
        }
        val started = runCatching {
            host(activity).startAppWidgetConfigureActivityForResult(activity, p.id, 0, REQ_CONFIGURE, configureOptions())
        }.isSuccess
        // Kurulum ekranı açılamadıysa widget yine de konuyor; çoğu varsayılanla çalışır.
        if (!started) finish()
    }

    /**
     * Android 14'ten beri kurulum ekranını sistemin bekleyen niyeti açıyor ve
     * gönderen açıkça izin vermezse arka plan açılışı sayılıp engelleniyor;
     * hata da vermediği için widget sessizce eklenmiyordu.
     */
    private fun configureOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else {
            null
        }

    /**
     * Konmuş widget'ın kurulum ekranını yeniden açıyor. Bekleyen ekleme
     * olmadığı için dönüş [onActivityResult]'ta sessizce yutuluyor.
     */
    fun reconfigure(activity: Activity, id: Int): Boolean {
        val info = manager(activity).getAppWidgetInfo(id) ?: return false
        if (info.configure == null) return false
        return runCatching {
            host(activity).startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIGURE, configureOptions())
        }.isSuccess
    }

    /** Etkinliğin onActivityResult'ı buraya yönlendiriyor. */
    fun onActivityResult(context: Context, requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQ_CONFIGURE) return false
        if (pending == null) return true
        if (resultCode == Activity.RESULT_OK) finish() else cancel(context)
        return true
    }

    private fun finish() {
        val p = pending ?: return
        pending = null
        LauncherStore.addWidget(HomeWidget(p.id, null, p.w, p.h, p.provider, p.page))
    }

    private fun cancel(context: Context) {
        val p = pending ?: return
        pending = null
        runCatching { host(context).deleteAppWidgetId(p.id) }
    }

    fun remove(context: Context, id: Int) {
        runCatching { host(context).deleteAppWidgetId(id) }
        LauncherStore.removeWidget(id)
    }

    /**
     * Sağlayıcısı kalkmış widget'lar düşüyor; kayıtta olmayan ama sistemde
     * bize ayrılmış kimlikler (yarıda kalan ekleme, eski deneme) geri
     * veriliyor. Uygulama güncellenirken widget bir an tanınmıyor: paket
     * hâlâ kuruluysa dokunulmuyor.
     */
    suspend fun prune(context: Context) = withContext(Dispatchers.IO) {
        val manager = manager(context)
        val pm = context.packageManager
        val widgets = LauncherStore.state.value.widgets
        val gone = widgets.filter { w ->
            manager.getAppWidgetInfo(w.id) == null && !installed(pm, w.providerPackage)
        }.mapTo(HashSet()) { it.id }
        val known = widgets.mapTo(HashSet()) { it.id }
        val busy = pending?.id
        val orphans = runCatching { host(context).appWidgetIds.toList() }.getOrDefault(emptyList())
            .filter { it !in known && it != busy }
        withContext(Dispatchers.Main) {
            gone.forEach { runCatching { host(context).deleteAppWidgetId(it) } }
            orphans.forEach { runCatching { host(context).deleteAppWidgetId(it) } }
            LauncherStore.dropWidgets(gone)
        }
    }

    private fun installed(pm: PackageManager, pkg: String): Boolean =
        pkg.isNotEmpty() && runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess

    /** Seçicide yazan boy, hücre olarak. Android 12 öncesi hücre bildirmiyor, en küçük boydan hesaplanıyor. */
    fun cells(context: Context, info: AppWidgetProviderInfo): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            return info.targetCellWidth to info.targetCellHeight
        }
        val d = context.resources.displayMetrics.density
        fun of(px: Int) = kotlin.math.ceil((px / d + 30f) / 70f).toInt().coerceAtLeast(1)
        return of(info.minWidth) to of(info.minHeight)
    }

    /** Sağlayıcının boyutlandırma sınırları, dp. */
    fun limits(context: Context, info: AppWidgetProviderInfo): WidgetSizing.Limits {
        val d = context.resources.displayMetrics.density
        fun dp(px: Int) = (px / d).roundToInt()
        return WidgetSizing.limits(
            minWidth = dp(info.minWidth),
            minHeight = dp(info.minHeight),
            minResizeWidth = dp(info.minResizeWidth),
            minResizeHeight = dp(info.minResizeHeight),
        )
    }

    /**
     * Sağlayıcıya yeni boyu bildirir; Android 12'nin boya göre görünüm
     * seçen widget'ları da doğru düzeni buradan seçiyor. Aynı boy ikinci kez
     * gönderilmiyor: her bildirim sağlayıcıda yeniden çizim demek.
     */
    fun applySize(view: AppWidgetHostView, wDp: Int, hDp: Int) {
        val key = wDp to hDp
        if (view.tag == key) return
        view.tag = key
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp.toFloat(), hDp.toFloat())))
            } else {
                @Suppress("DEPRECATION")
                view.updateAppWidgetSize(Bundle(), wDp, hDp, wDp, hDp)
            }
        }
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    /** Seçicideki bir uygulamanın widget'ları. */
    data class ProviderGroup(val pkg: String, val label: String, val widgets: List<Provider>)

    data class Provider(val info: AppWidgetProviderInfo, val label: String)

    suspend fun providers(context: Context): List<ProviderGroup> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val collator = Collator.getInstance(Locale.forLanguageTag("tr")).apply { strength = Collator.SECONDARY }
        runCatching {
            manager(context).installedProviders
                // Yalnız kendi uygulamasının içinden eklenmek isteyenler listede yok.
                .filter {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0
                }
                .groupBy { it.provider.packageName }
                .map { (pkg, infos) ->
                    val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
                        .getOrDefault(pkg)
                    val widgets = infos.map { Provider(it, runCatching { it.loadLabel(pm) }.getOrNull() ?: label) }
                        .sortedWith { a, b -> collator.compare(a.label, b.label) }
                    ProviderGroup(pkg, label, widgets)
                }
                .sortedWith { a, b -> collator.compare(a.label, b.label) }
        }.getOrDefault(emptyList())
    }

    private val previews = object : LruCache<ComponentName, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: ComponentName, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Önizleme resmi; yoksa sağlayıcının simgesi. Büyük resimler küçültülüyor. */
    @Composable
    fun rememberPreview(info: AppWidgetProviderInfo): ImageBitmap? {
        val context = LocalContext.current
        val image by produceState(previews.get(info.provider), info.provider) {
            if (value == null) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val dpi = context.resources.displayMetrics.densityDpi
                        val d = info.loadPreviewImage(context, dpi) ?: info.loadIcon(context, dpi) ?: return@runCatching null
                        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: PREVIEW_MAX
                        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: PREVIEW_MAX
                        val scale = minOf(1f, PREVIEW_MAX.toFloat() / maxOf(iw, ih))
                        d.toBitmap((iw * scale).roundToInt().coerceAtLeast(1), (ih * scale).roundToInt().coerceAtLeast(1))
                            .asImageBitmap()
                    }.getOrNull()?.also { previews.put(info.provider, it) }
                }
            }
        }
        return image
    }

    private const val PREVIEW_MAX = 480
}

/**
 * Sistemin widget görünümü. Dokunuşlar doğrudan ona gidiyor: üstünde ya da
 * atasında dokunuşu tüketen bir Compose algılayıcısı yok (yalnız basılı
 * tutmayı izleyen, kıpırdamada hemen çekilen sarmalayıcı). Kutucuk, liste
 * kaydırma ve düğmeler sağlayıcının kendi davranışıyla çalışıyor.
 */
@Composable
fun HostedWidget(
    widget: HomeWidget,
    info: AppWidgetProviderInfo,
    wDp: Int,
    hDp: Int,
    reportW: Int = wDp,
    reportH: Int = hDp,
    modifier: Modifier = Modifier,
) {
    val corner = LauncherStore.state.collectAsState().value.widgetCornerDp
    val cornerPx = with(LocalDensity.current) { corner.dp.toPx() }
    AndroidView(
        // Compose kırpması AndroidView'ın çizimini her sürümde kesmiyor; görünümün
        // kendi dış çizgisiyle birlikte ikisi birden köşeyi garanti ediyor.
        modifier = modifier.size(wDp.dp, hDp.dp).clip(RoundedCornerShape(corner.dp)),
        factory = { ctx ->
            LauncherWidgets.host(ctx).createView(ctx, widget.id, info).apply {
                // Kenar boşluğunu biz veriyoruz; sistemin eski varsayılan payı widget'ı küçültüyordu.
                setPadding(0, 0, 0, 0)
            }
        },
        update = { view ->
            LauncherWidgets.applySize(view, reportW, reportH)
            view.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, cornerPx)
                }
            }
            view.clipToOutline = cornerPx > 0f
            view.invalidateOutline()
        },
    )
}

/** Widget seçici: uygulamaya göre gruplu, önizlemeli, aranabilir. */
@Composable
fun WidgetPicker(onClose: () -> Unit, onPick: (AppWidgetProviderInfo) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val groups by produceState<List<LauncherWidgets.ProviderGroup>?>(null) { value = LauncherWidgets.providers(context) }
    val shown = remember(groups, query) {
        val all = groups.orEmpty()
        if (query.isBlank()) {
            all
        } else {
            all.mapNotNull { g ->
                if (LauncherSearch.score(g.label, query) > 0) {
                    g
                } else {
                    g.widgets.filter { LauncherSearch.score(it.label, query) > 0 }
                        .takeIf { it.isNotEmpty() }?.let { g.copy(widgets = it) }
                }
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerkezSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Widget ara",
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = MerkezSpacing.gutter, top = MerkezSpacing.xs, bottom = MerkezSpacing.xs),
                )
                MerkezIconButton(onClick = onClose, tip = "Kapat") { Icon(MerkezIcons.Close, contentDescription = "Kapat") }
            }
            if (groups == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            if (query.isNotBlank() && shown.isEmpty()) {
                Text(
                    "Sonuç yok",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(MerkezSpacing.lg),
                )
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = MerkezSpacing.lg)) {
                items(shown, key = { it.pkg }) { group ->
                    Column(Modifier.padding(vertical = MerkezSpacing.xs)) {
                        Row(
                            Modifier.padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                        ) {
                            val icon = LauncherPlatform.rememberIcon(group.pkg)
                            if (icon != null) Image(icon, null, Modifier.size(28.dp))
                            Text(group.label, style = MaterialTheme.typography.titleSmall)
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = MerkezSpacing.gutter),
                            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                        ) {
                            items(group.widgets, key = { it.info.provider.flattenToString() }) { p ->
                                WidgetCard(p, onClick = { onPick(p.info) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCard(p: LauncherWidgets.Provider, onClick: () -> Unit) {
    val context = LocalContext.current
    val preview = LauncherWidgets.rememberPreview(p.info)
    val (cols, rows) = remember(p.info) { LauncherWidgets.cells(context, p.info) }
    Column(
        Modifier
            .width(148.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(MerkezSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .size(width = 140.dp, height = 104.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) {
                Image(
                    preview,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(MerkezSpacing.xs),
                )
            }
        }
        Text(
            p.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = MerkezSpacing.xxs),
        )
        // Boyu görünmeden seçilen widget sayfaya sığmayabiliyor.
        Text(
            "$cols × $rows",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

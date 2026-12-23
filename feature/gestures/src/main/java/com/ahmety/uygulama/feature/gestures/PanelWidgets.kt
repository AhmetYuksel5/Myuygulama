package com.ahmety.uygulama.feature.gestures

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.RemoteViews
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * Yüzen butonun panelindeki widget'lar ve takvim barı (kullanıcı 2026-12-22:
 * "yüzen butona basınca çıkan ekranda widget koyabiliyor muyuz; takvim barını da").
 *
 * Başlatıcınınkinden ayrı bir widget hostu: ana sayfadaki widget'lar o hostta
 * duruyor, burada eklenenler kendi kimlikleriyle bu hostta. Panel açıkken
 * dinleniyor (içerik canlı), kapanınca bırakılıyor: kapalıyken pil harcamıyor.
 */
object PanelWidgets {
    private const val HOST_ID = 0x50414E4C
    private const val PREFS = "merkez_panel_widget"
    private const val KEY_LIST = "liste"
    private const val KEY_CALENDAR = "takvim"
    const val DEFAULT_HEIGHT_DP = 140

    /** Takvim barının görünümü; uygulama (takvim kodunun sahibi) açılışta veriyor. */
    @Volatile
    var calendarView: ((Context) -> RemoteViews?)? = null

    /** Takvimde ay değişince açık paneldeki takvim tazelensin. */
    @Volatile
    internal var onCalendarChanged: (() -> Unit)? = null

    fun calendarChanged() {
        onCalendarChanged?.invoke()
    }

    data class Entry(val id: Int, val heightDp: Int)

    @Volatile
    private var host: AppWidgetHost? = null

    fun host(context: Context): AppWidgetHost =
        host ?: synchronized(this) {
            host ?: AppWidgetHost(context.applicationContext, HOST_ID).also { host = it }
        }

    fun manager(context: Context): AppWidgetManager = AppWidgetManager.getInstance(context.applicationContext)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun entries(context: Context): List<Entry> =
        prefs(context).getString(KEY_LIST, "").orEmpty().split(',').mapNotNull { part ->
            val bits = part.split(':')
            val id = bits.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            Entry(id, bits.getOrNull(1)?.toIntOrNull() ?: DEFAULT_HEIGHT_DP)
        }

    private fun save(context: Context, list: List<Entry>) {
        prefs(context).edit().putString(KEY_LIST, list.joinToString(",") { "${it.id}:${it.heightDp}" }).apply()
    }

    fun add(context: Context, id: Int, heightDp: Int = DEFAULT_HEIGHT_DP) {
        save(context, entries(context).filterNot { it.id == id } + Entry(id, heightDp))
    }

    fun remove(context: Context, id: Int) {
        runCatching { host(context).deleteAppWidgetId(id) }
        save(context, entries(context).filterNot { it.id == id })
    }

    fun setHeight(context: Context, id: Int, heightDp: Int) {
        save(context, entries(context).map { if (it.id == id) it.copy(heightDp = heightDp) else it })
    }

    fun calendarOn(context: Context): Boolean = prefs(context).getBoolean(KEY_CALENDAR, false)

    fun setCalendarOn(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_CALENDAR, on).apply()

    fun startListening(context: Context) {
        runCatching { host(context).startListening() }
    }

    fun stopListening(context: Context) {
        runCatching { host(context).stopListening() }
    }

    /** Widget'ın canlı görünümü; sağlayıcısı kaldırılmışsa null. */
    internal fun view(context: Context, entry: Entry, widthDp: Int): AppWidgetHostView? {
        val info = manager(context).getAppWidgetInfo(entry.id) ?: return null
        val view = runCatching { host(context).createView(context, entry.id, info) }.getOrNull() ?: return null
        // Sağlayıcıya boyu söyle: Android 12'nin boya göre düzen seçen widget'ları doğru düzeni seçsin.
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp.toFloat(), entry.heightDp.toFloat())))
            } else {
                @Suppress("DEPRECATION")
                view.updateAppWidgetSize(Bundle(), widthDp, entry.heightDp, widthDp, entry.heightDp)
            }
        }
        return view
    }

    /** Takvim barı; uygulama henüz vermediyse ya da kurulamadıysa null. */
    internal fun calendar(context: Context, parent: android.view.ViewGroup): View? =
        runCatching {
            val themed = cardThemed(context)
            calendarView?.invoke(themed)?.apply(themed, parent)
        }.getOrNull()

    /**
     * Takvimin renkleri kaynaklardan (values-night) geliyor ve telefonun gece kipine bakıyor;
     * altındaki kart ise uygulamanın temasına. İkisi ayrıyken koyu üstüne koyu yazı çıkıyordu:
     * gece kipi kartın kendi renginden belirleniyor.
     */
    private fun cardThemed(context: Context): Context {
        val dark = Color.luminance(OverlayStyle.palette(context).surfaceInner) < 0.5f
        val config = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return ContextThemeWrapper(context.createConfigurationContext(config), android.R.style.Theme_DeviceDefault_DayNight)
    }

    /** Kaydedilen widget'ın adı (ayar ekranındaki liste için). */
    fun label(context: Context, id: Int): String =
        manager(context).getAppWidgetInfo(id)?.let { info ->
            runCatching { info.loadLabel(context.packageManager) }.getOrNull()
        } ?: "Widget"
}

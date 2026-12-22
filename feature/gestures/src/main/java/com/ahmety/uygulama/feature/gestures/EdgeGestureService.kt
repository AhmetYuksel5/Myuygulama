package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Ekranın kenar(lar)ındaki ince şeritten yapılan kaydırmaları sistem
 * komutlarına çevirir. Fluid NG'nin yaptığı işin aynısı — ama kapalı kaynak
 * bir APK'ya değil, kendi uygulamana yetki vermiş oluyorsun.
 *
 * **Güvenlik notu:** `accessibility_service_config.xml` içinde
 * `canRetrieveWindowContent="false"`; servis ekran içeriğini **okuyamaz**,
 * yalnızca jesti alıp global komut tetikler.
 *
 * Katman `TYPE_ACCESSIBILITY_OVERLAY` ile çiziliyor. Sağ ve sol kenar bağımsız;
 * ikisi aynı anda etkin olabiliyor. Ayarlar SharedPreferences dinleyicisiyle
 * canlı uygulanıyor — kalınlık/uzunluk/konum değişince katman anında yeniden
 * çiziliyor, servisi kapatıp açmaya gerek kalmıyor.
 */
/*
 * Artık kendi başına bir servis değil, imleç servisinin üst sınıfı.
 * İki ayrı erişilebilirlik izni istemek kafa karıştırıyordu; tek servis
 * hem kenar şeridini hem imleci taşıyor. Her biri kendi ayarıyla açılıp
 * kapanmaya devam ediyor.
 */
open class EdgeGestureService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private val edgeViews = mutableListOf<View>()
    // View.getHandler() pencereden ayrılınca null döndüğü için iç sınıfta gölgelenmesin diye ayrı ad.
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var settings: GestureSettings

    // Kilit ekranında şerit görünmesin; durum değişince katman baştan kurulur.
    private val lock = LockWatcher(this) { mainHandler.post { rebuild() } }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // Saydamlık dışındaki her ayar için en basit ve doğru yol: baştan çiz.
        // Saydamlık birer birer gidiyor ve düğme basılı tutulunca saniyede
        // onlarca değer geçiyor; her birinde katmanı kurup yıkmak göz
        // kırptırıyordu. Onda yalnız şeridin boyası değişiyor.
        if (key == "opacity") {
            mainHandler.post { applyOpacity() }
        } else {
            mainHandler.post { rebuild() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        settings = GestureSettings(this)
        settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        ClipboardWatcher.start(this)
        lock.start()
        rebuild()
        waCevirmen = com.ahmety.uygulama.feature.gestures.wacevirmen.WaCevirmen(this).also { it.start() }
        waPrefs = getSharedPreferences("waai_prefs", MODE_PRIVATE).also {
            it.registerOnSharedPreferenceChangeListener(waListener)
        }
        applyWaEvents()
    }

    private var waCevirmen: com.ahmety.uygulama.feature.gestures.wacevirmen.WaCevirmen? = null
    private var waPrefs: android.content.SharedPreferences? = null
    private val waListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "assistantActive") mainHandler.post { applyWaEvents() }
    }

    /**
     * WhatsApp çevirmeni mesaja dokunmayı, uzun basmayı ve ekran içeriğini
     * izlemek zorunda. Bunlar yalnız çevirmen açıkken dinleniyor: kapalıyken
     * her ekran değişikliğinde servisi uyandırmak pil harcardı.
     */
    internal fun applyWaEvents() {
        val info = serviceInfo ?: return
        val extra = AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        val on = waPrefs?.getBoolean("assistantActive", false) == true
        info.eventTypes = if (on) info.eventTypes or extra else info.eventTypes and extra.inv()
        // Çerez penceresini kapatmak sayfa değişikliklerini duymayı istiyor; yalnız ayar açıkken
        // (kullanıcı 2026-12-20: "çerez mevzusu olmadı": bu haber hiç gelmiyordu). Buraya ayar
        // değişince geliniyor: on saniyelik eski değere bakılırsa abonelik ters kalıyordu.
        CookieBannerCloser.invalidate()
        if (CookieBannerCloser.wanted(this)) info.eventTypes = info.eventTypes or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        info.flags = if (on) {
            info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        } else {
            info.flags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv()
        }
        runCatching { serviceInfo = info }
    }

    /**
     * Pencere içeriğini okumuyoruz; bu olay yalnız bir nabız olarak
     * kullanılıyor.
     *
     * Şerit, olmaması gereken bir anda kaybolduysa (bir yayın kaçtı, kilit
     * durumu yanlış okundu) ekranda herhangi bir pencere değişince geri
     * geliyor. Kurulması gerekmiyorsa [rebuild] zaten hemen çıkıyor.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        CookieBannerCloser.onEvent(this, event)
        // Sayfa değişikliği haberi çerez için açıldıysa öteki işlere gitmiyor: onlar bu haberi
        // yalnız WhatsApp çevirmeni açıkken alıyordu, öyle kalsın.
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            waPrefs?.getBoolean("assistantActive", false) != true
        ) return
        ClipboardWatcher.onAccessibilityEvent(this, event)
        WhatsAppMessageBar.onEvent(this, event)
        waCevirmen?.let { wa -> runCatching { wa.onAccessibilityEvent(event) } }
        // Öne gelen uygulama buradan öğreniliyor; "önceki uygulamaya geç"
        // bu sıraya bakıyor. Yalnız pencere değişiminde: sesli yazma için
        // gelen odak ve klavye haberleri uygulama değişimi değil, sayılsa
        // listeye yazı kutusu sınıfları karışırdı.
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val className = event.className?.toString()
            val text = event.text?.joinToString(" ").orEmpty()
            // Chrome'dan kurulan web uygulamasının (Yeşil Temizlik) adı
            // pencerenin başlığında; sayfanın kendi başlığı başka olabiliyor
            // ve uygulama tanınmayıp listeye hiç girmiyordu.
            val title = if (className != null && ".webapps." in className) "${activeTitle()} $text" else text
            AppHistory.record(this, event.packageName?.toString(), className, title)
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            val covering = systemUiCovering()
            if (covering != SystemUi.covering) {
                SystemUi.covering = covering
                onSystemUiChanged(covering)
            }
            // Son uygulamalar açıkken bildirim çubuğu, kontrol merkezi ya da ekran
            // görüntüsü önizlemesi açılırsa panel kenara çekiliyor; onlar panelin
            // altında kalıyordu (kullanıcı 2026-12-09).
            if (RecentAppsPanel.showing) RecentAppsPanel.setCovered(covering || RecentAppsPanel.newSystemPanel(this))
        }
        // Son uygulamalar panelinde içerik görünsün: öne gelen ekranın görüntüsü.
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            GestureSettings(this).ownRecents
        ) {
            AppThumbnails.schedule(this)
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            RecentAppsPanel.onWindowChanged(event.packageName?.toString())
        }
        if (!::settings.isInitialized) return
        if (edgeViews.isEmpty() && settings.enabled && !lock.locked) rebuild()
    }

    override fun onInterrupt() = Unit


    private fun activeTitle(): String = runCatching {
        windows.firstOrNull { it.isActive && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.title?.toString()
    }.getOrNull().orEmpty()

    /**
     * Ekran görüntüsü önizlemesi ekranda mı. Merkez'in katmanları onun
     * üstünde kalıyor, önizlemeye dokunulamıyordu.
     *
     * Bildirim perdesi ve kontrol merkezi bilerek sayılmıyor: önce onlarda da
     * katmanlar çekiliyordu, ama o zaman imleç ve kısayollar perdede
     * kullanılamıyordu. Önizleme penceresi adından tanınıyor; adı
     * bildirilmeyen telefonda hiçbir şey çekilmiyor.
     */
    private fun systemUiCovering(): Boolean = runCatching {
        windows.any { window ->
            window.type == AccessibilityWindowInfo.TYPE_SYSTEM &&
                window.title?.toString()?.contains("screenshot", ignoreCase = true) == true
        }
    }.getOrDefault(false)

    /** Sistem penceresi açıldı ya da kapandı; şeritler çekiliyor ya da geri geliyor. */
    protected open fun onSystemUiChanged(covering: Boolean) {
        if (!::settings.isInitialized) return
        if (covering) removeAll() else mainHandler.post { rebuild() }
    }

    override fun onDestroy() {
        // Bağlanma tamamlanmadan servis öldürülebilir; lateinit'e körlemesine
        // dokunmak süreci çökertir.
        if (::settings.isInitialized) {
            settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        }
        ClipboardWatcher.stop(this)
        // Kart bu servisin penceresiydi; servis ölünce geçersiz kalıyor.
        runCatching { ScreenAsk.release(this) }
        waPrefs?.unregisterOnSharedPreferenceChangeListener(waListener)
        waCevirmen?.let { runCatching { it.stop() } }
        waCevirmen = null
        ClipboardPanel.close(this, animated = false)
        lock.stop()
        mainHandler.removeCallbacksAndMessages(null)
        GestureFeedback.releaseTone()
        removeAll()
        super.onDestroy()
    }

    /**
     * Kenar şeritlerini öteki katmanların üstüne alır: sonradan açılan tam
     * ekran bir panel (son uygulamalar) şeritleri örtünce kenardan geri
     * hareketi çalışmıyordu.
     */
    protected fun raiseEdges() {
        mainHandler.post { if (::settings.isInitialized) rebuild() }
    }

    private fun rebuild() {
        removeAll()
        if (!settings.enabled) return
        if (SystemUi.covering) return
        // Kilit ekranında şerit yok: orada jestlerin karşılığı yok ve
        // saatin üstünde duran çubuk göze batıyordu.
        if (lock.locked) return
        val manager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = manager
        if (settings.showLeft) addEdge(manager, onRight = false)
        if (settings.showRight) addEdge(manager, onRight = true)
    }

    private fun addEdge(manager: WindowManager, onRight: Boolean) {
        val density = resources.displayMetrics.density
        val widthPx = (settings.widthDp * density).toInt().coerceAtLeast(4)
        val heightPx = (settings.heightDp * density).toInt().coerceAtLeast(48)

        val view = EdgeTouchView(this, onRight, density)
        view.background = edgeBackground(widthPx)

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            y = (settings.verticalOffsetDp * density).toInt()
        }

        runCatching {
            manager.addView(view, params)
            edgeViews += view
        }
    }

    /** Saydamlığı, katmanı yeniden kurmadan şeritlere uygular. */
    private fun applyOpacity() {
        if (edgeViews.isEmpty()) return
        val density = resources.displayMetrics.density
        val widthPx = (settings.widthDp * density).toInt().coerceAtLeast(4)
        edgeViews.forEach { view -> view.background = edgeBackground(widthPx) }
    }

    /** Şeridin boyası: rengin RGB'si ayardan, alfası saydamlıktan. */
    private fun edgeBackground(widthPx: Int): GradientDrawable {
        val alpha = (settings.opacityPercent * 255 / 100).coerceIn(0, 255)
        val tintedColor = (settings.colorArgb and 0x00FFFFFF) or (alpha shl 24)
        return GradientDrawable().apply {
            cornerRadius = widthPx / 2f
            setColor(tintedColor)
        }
    }

    private fun removeAll() {
        // Yalnız şeritlerin kendi bekleyen işleri iptal ediliyor.
        //
        // Eskiden buradan `removeCallbacksAndMessages(null)` çağrılıyordu ve
        // bu, sıradaki **yeniden kurma** isteğini de siliyordu: kilit açılma
        // ile ekran açılma yayınları peş peşe geldiğinde ilki çalışırken
        // ikincisini siliyor, şerit bir daha görünmüyordu.
        edgeViews.forEach { view ->
            (view as? EdgeTouchView)?.cancelPending()
            runCatching { windowManager?.removeView(view) }
        }
        edgeViews.clear()
    }

    /** Tek bir kenar şeridinin dokunuşlarını yorumlayan görünüm. */
    private inner class EdgeTouchView(
        context: Context,
        private val onRight: Boolean,
        private val density: Float,
    ) : View(context) {

        private var downX = 0f
        private var downY = 0f
        private var longPressFired = false

        /** Son "kısa dokunuş" anı; ikincisi yeterince hızlı gelirse çift dokunuş. */
        private var lastTapAt = 0L

        /** Şerit kaldırılırken bekleyen uzun basış çalışmasın. */
        fun cancelPending() {
            mainHandler.removeCallbacks(longPressRunnable)
        }

        private val longPressRunnable = Runnable {
            longPressFired = true
            perform(settings.longPressAction, GestureSettings.GESTURE_LONG)
        }

        /**
         * Jest navigasyonu açıkken sistemin "kenardan içeri çek = geri" hareketi
         * bizim şeridimizle çakışıyor. Bu çağrı sisteme "bu dikdörtgende senin
         * kenar hareketin çalışmasın" diyor; şeridin dışında sistem normal
         * çalışmaya devam ediyor. Yani şerit üzerinde bizim jestimiz baskın.
         *
         * Android kenar başına en fazla 200dp'lik dışlama kabul ediyor; şerit
         * daha uzunsa fazlası sistemde kalır (ayar ekranında uyarıyoruz).
         */
        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            runCatching {
                systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val threshold = SWIPE_THRESHOLD_DP * density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    longPressFired = false
                    mainHandler.postDelayed(longPressRunnable, settings.longPressMs.toLong())
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    // Belirgin hareket başladıysa bu bir kaydırma; uzun basışı iptal et.
                    if (abs(event.rawX - downX) > threshold || abs(event.rawY - downY) > threshold) {
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (longPressFired) return true // eylem zaten tetiklendi

                    val dy = event.rawY - downY
                    val dx = event.rawX - downX
                    // İçeri = şeritten ekranın ortasına doğru (sağ kenarda sola, solda sağa).
                    val inward = if (onRight) -dx else dx

                    // Yön ayrımı sabit "hangisi büyük" kuralı yerine ayarlanan
                    // açıyla yapılıyor: geri ile aşağı çekme birbirine karışıyordu.
                    val angle = Math.toDegrees(
                        atan2(abs(dy).toDouble(), abs(inward).toDouble()),
                    )
                    val moved = hypot(dx.toDouble(), dy.toDouble()) > threshold

                    // Kaydırmayan dokunuş: ikincisi yeterince hızlı gelirse
                    // çift dokunuş. Tek dokunuşun eylemi yok, bu yüzden
                    // birincisini bekletmeye gerek kalmıyor — çift dokunuş
                    // anında çalışıyor.
                    if (!moved) {
                        val now = event.eventTime
                        if (now - lastTapAt in 1..DOUBLE_TAP_MS) {
                            lastTapAt = 0L
                            perform(settings.doubleTapAction, GestureSettings.GESTURE_DOUBLE)
                        } else {
                            lastTapAt = now
                        }
                        return true
                    }
                    lastTapAt = 0L

                    val action = when {
                        angle <= settings.backAngleDegrees && inward > 0 ->
                            settings.swipeInAction to GestureSettings.GESTURE_IN

                        angle > settings.backAngleDegrees && dy < 0 ->
                            settings.swipeUpAction to GestureSettings.GESTURE_UP

                        angle > settings.backAngleDegrees && dy > 0 ->
                            settings.swipeDownAction to GestureSettings.GESTURE_DOWN

                        else -> null
                    }
                    if (action != null) perform(action.first, action.second)
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    return true
                }
            }
            return true
        }
    }

    private fun perform(action: GestureAction, gestureKey: String) {
        if (action == GestureAction.NONE) return
        UpdatePing.kick(this)
        val ok = when (action) {
            GestureAction.OPEN_APP -> openApp(gestureKey)
            // Panel açıksa geri onu kapatıyor; arkadaki uygulamaya gitmesin.
            // Ekrana sor açıksa geri, ayarda seçilen şeyi yapıyor.
            GestureAction.BACK -> if (ScreenAsk.handleBack(this)) {
                true
            } else if (ClipboardPanel.showing) {
                ClipboardPanel.close(this)
                true
            } else if (RecentAppsPanel.showing) {
                RecentAppsPanel.hide(this)
                true
            } else {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            GestureAction.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            GestureAction.RECENTS -> openRecents(this)
            GestureAction.SYSTEM_RECENTS -> {
                // Bizim panel açıksa önce o kalksın, sistemin ekranı üstüne binmesin.
                if (RecentAppsPanel.showing) RecentAppsPanel.hide(this)
                performGlobalAction(GLOBAL_ACTION_RECENTS)
            }
            GestureAction.LAST_APP -> switchToLastApp(this)
            GestureAction.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            GestureAction.QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            GestureAction.LOCK_SCREEN -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            GestureAction.SCREENSHOT -> ScreenAsk.takeScreenshot(this)
            GestureAction.POWER_DIALOG -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            GestureAction.ASK_SCREEN -> ScreenAsk.open(this)
            GestureAction.SCREEN_AGENT -> ScreenAgent.open(this)
            GestureAction.CLIPBOARD -> ClipboardPanel.open(this)
            GestureAction.NONE -> false
        }
        if (ok) {
            GestureFeedback.vibrate(this, settings)
            GestureFeedback.beep(settings)
        }
    }

    /**
     * Jeste atanan uygulamayı açar. Şerit erişilebilirlik katmanında olduğu
     * için etkinliği yeni bir görevde başlatmak zorundayız.
     */
    private fun openApp(gestureKey: String): Boolean {
        val packageName = settings.appFor(gestureKey)
        if (packageName.isBlank()) return false
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { startActivity(intent) }.isSuccess
    }

    companion object {
        private const val SWIPE_THRESHOLD_DP = 24f

        /** İki dokunuş arasındaki en uzun süre; sistemin varsayılanıyla aynı. */
        private const val DOUBLE_TAP_MS = 300L

        fun isRunning(context: Context): Boolean = GestureSettings(context).enabled
    }
}

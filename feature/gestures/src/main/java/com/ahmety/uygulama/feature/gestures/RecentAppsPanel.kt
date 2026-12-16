package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.adb.LocalAdb
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * "Son uygulamalar" eylemi: ayara göre kendi panelimiz ya da sistemin ekranı.
 */
internal fun openRecents(service: AccessibilityService): Boolean =
    if (GestureSettings(service).ownRecents) {
        RecentAppsPanel.show(service)
    } else {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
    }

/**
 * Uygulamanın kendi son uygulamalar paneli.
 *
 * Bazı telefonlarda sistemin son uygulamalar ekranı kayıyor, sırayı
 * karıştırıyor. Sıra "önceki uygulama" geçişinin tuttuğu kayıttan geliyor;
 * her kartta uygulamanın son ekranı ([AppThumbnails]) duruyor.
 *
 * Düzen: aynı anda dört kart, okuma sırasıyla (1 sol üst, 2 sağ üst…);
 * 1 içinde olunan uygulama. Eskiler aşağı kaydırınca geliyor. Kart boyu
 * yuvaya göre: yarım görünen kart yok.
 *
 * Dokunulan kart büyüyerek ekranı kaplıyor ve uygulama onun arkasında,
 * sistem animasyonu olmadan açılıyor; panel ancak uygulamanın penceresi
 * gelince kalkıyor. Önceden panel önce soluyor, sonra uygulama kendi
 * animasyonuyla geliyordu; arada eski uygulama görünüp titriyordu.
 */
/** Gösterilecek uygulama listesi: açık olan başta, tekrarsız ve düşmeden. */
internal fun buildAppList(current: String?, snapshot: List<String>, count: Int): List<String> =
    (listOfNotNull(current) + snapshot).distinct().take(count)

internal object RecentAppsPanel {

    private val handler = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var column: LinearLayout? = null
    private var grid: View? = null
    private var hint: TextView? = null
    private var countLabel: TextView? = null
    private var settingsButton: android.widget.ImageButton? = null
    private var undoStrip: View? = null
    private val cards = mutableListOf<View>()
    private var settingsMode = false

    /**
     * "Tümünü temizle"ye basıldı ama kayıt henüz silinmedi: 4 sn geri
     * alınabilsin diye silme panel kapanırken ya da süre dolunca yapılıyor.
     */
    private var pendingClear: Runnable? = null
    private var pendingClearContext: Context? = null

    // Açılış geçişinin durumu: panel ancak ikisi de olunca kalkıyor.
    private var launching: String? = null
    private var zoomDone = false
    private var windowSeen = false

    val showing: Boolean get() = root != null

    /** Panel açılırken içinde olunan uygulama. */
    private var current: String? = null

    fun show(service: AccessibilityService): Boolean {
        if (root != null) {
            if (launching == null) hide(service)
            return true
        }
        val snapshot = AppHistory.snapshot(service, COUNT)
        val head = snapshot.firstOrNull()
        val front = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        val frontApp = AppHistory.appFor(service, front)
        // Ana ekrandaysak "Açık" kart yok; öndeki pencere listedeyse o, değilse
        // (banka uygulaması, klavye, diyalog) geçmişin başındaki gerçek uygulama açık sayılır.
        current = when {
            AppHistory.isAtHome() -> null
            frontApp != null && frontApp in snapshot -> frontApp
            else -> head
        }
        // Kartında güncel görüntüsü olsun: panel görüntü alındıktan sonra açılıyor.
        if (opening) return true
        if (current != null) {
            opening = true
            var done = false
            val go: (Bitmap?) -> Unit = { shot ->
                if (!done) {
                    done = true
                    openTimeout?.let { handler.removeCallbacks(it) }
                    opening = false
                    present(service, shot)
                }
            }
            // Görüntü isteği hiç dönmezse panel "açılıyor"da kilitli kalıp bir
            // daha açılmıyordu; en geç 1,5 sn sonra görüntüsüz açılıyor.
            openTimeout = Runnable { go(null) }
            handler.postDelayed(openTimeout!!, OPEN_TIMEOUT_MS)
            AppThumbnails.capture(service) { shot -> go(shot) }
            return true
        }
        return present(service, null)
    }

    private var opening = false
    private var openTimeout: Runnable? = null

    private fun present(service: AccessibilityService, backdropShot: Bitmap? = null): Boolean {
        if (root != null) return true
        val apps = buildAppList(current, AppHistory.snapshot(service, COUNT), COUNT)
        if (apps.isEmpty()) {
            // Panel açılmadığı için mesajın gidecek kartı yok; kısa bildirim yeterli.
            OverlayStyle.toast(service, "Henüz son uygulama yok. Uygulamalar arasında geçtikçe dolar.")
            return false
        }
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val d = service.resources.displayMetrics.density
        this.service = java.lang.ref.WeakReference(service)
        settingsMode = false
        launching = null

        val frame = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    hide(service)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        frame.setOnClickListener { hide(service) }

        val nav = navInset(manager, service)
        val statusBar = OverlayStyle.statusBarHeight(service)
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (nav > 0) screenHeight(manager, service) - nav - statusBar else ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            if (nav > 0) 0 else WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Panel durum çubuğu ile gezinme çubuğu arasına tam oturuyor: alttaki
            // gezinme düğmelerini örtmez, açılış animasyonunun hizası da kaymaz.
            if (nav > 0) {
                gravity = Gravity.TOP
                y = statusBar
            }
        }
        windowManager = manager
        windowParams = params
        background(service, frame, backdropShot)

        val stack = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = false
            clipChildren = false
        }
        column = stack
        val p = OverlayStyle.palette(service, hud = true)
        hint = OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Bilgisini açmak istediğin uygulamaya dokun", color = p.muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(d, OverlayStyle.Space.XS))
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        stack.addView(hint)
        stack.addView(header(service, d))
        stack.addView(undoBar(service, p, d))
        val built = buildGrid(service, apps, d)
        grid = built
        stack.addView(built)

        frame.addView(
            stack,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ).apply { setMargins(dp(d, SIDE), 0, dp(d, SIDE), bottomMargin(service, d)) },
        )

        val shown = runCatching {
            manager.addView(frame, params)
            root = frame
            blurView = frame
        }.isSuccess
        if (shown) {
            covered = false
            baselineSystem = largeSystemWindows(service)
            // Kenar şeritleri ve imleç panelin üstünde: kenardan geri hareketi çalışsın.
            QuickCursorService.raise()
            if (animate(service)) {
                enter(frame, stack, d)
                blurTo(blurTarget, SCRIM_MS, STANDARD)
            } else {
                blurTo(blurTarget, 0L, STANDARD)
            }
        }
        return shown
    }

    /** Servisten: öne bir pencere geldi; açılış geçişi bunu bekliyor. */
    fun onWindowChanged(pkg: String?) {
        if (pkg != null && pkg == launching) {
            windowSeen = true
            // Bir kare daha bekle: uygulamanın ilk karesi çizilmiş olsun.
            handler.post { finishLaunch() }
        }
    }

    private var covered = false

    /** Panel açılırken ekranda zaten olan büyük sistem pencereleri; bunlar sayılmıyor. */
    private var baselineSystem: Set<Int> = emptySet()

    /**
     * Ekranı belirgin kaplayan sistem pencereleri (bildirim çubuğu, kontrol
     * merkezi, ekran görüntüsü önizlemesi). Geniş olması da şart: Honor'da
     * hareketle gezinmede kenarlarda boydan boya ince sistem pencereleri var;
     * yalnız yüksekliğe bakınca panel açılır açılmaz kendini gizliyordu
     * (kullanıcı 2026-12-10: "son uygulamalar çalışmıyor").
     */
    private fun largeSystemWindows(service: AccessibilityService): Set<Int> = runCatching {
        val m = service.resources.displayMetrics
        val r = android.graphics.Rect()
        service.windows.filter { w ->
            if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) return@filter false
            if (w.root?.packageName?.toString() == service.packageName) return@filter false
            w.getBoundsInScreen(r)
            r.width() > m.widthPixels * 0.5f && r.height() > m.heightPixels * 0.15f
        }.map { it.id }.toSet()
    }.getOrDefault(emptySet())

    /** Panel açıldıktan sonra yeni bir büyük sistem penceresi belirdi mi. */
    fun newSystemPanel(service: AccessibilityService): Boolean =
        !AccessibilityCloser.isRunning && (largeSystemWindows(service) - baselineSystem).isNotEmpty()

    /**
     * Panel açıkken arkadaki Ayarlar penceresine geri tuşu gönderebilmek için
     * odağı çok kısa süre bırakır, sonra geri alır.
     */
    fun passBackThrough(action: () -> Unit) {
        val view = root
        val params = windowParams
        if (view == null || params == null) {
            action()
            return
        }
        val wasFocusable = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
        if (wasFocusable) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            runCatching { windowManager?.updateViewLayout(view, params) }
        }
        handler.postDelayed({
            action()
            if (wasFocusable && root === view) {
                handler.postDelayed({
                    if (root === view && !covered) {
                        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                        runCatching { windowManager?.updateViewLayout(view, params) }
                    }
                }, 120L)
            }
        }, 40L)
    }

    /**
     * Sistem panelleri (bildirim çubuğu, kontrol merkezi, ekran görüntüsü
     * önizlemesi) bizim panelin altında kalıyordu: erişilebilirlik penceresi
     * onlardan üstte. Onlar açıkken panel görünmez olup dokunuşu bırakıyor,
     * kapanınca yerine dönüyor.
     */
    fun setCovered(value: Boolean) {
        val view = root ?: return
        val params = windowParams ?: return
        if (value == covered) return
        covered = value
        val hidden = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.flags = if (value) params.flags or hidden else params.flags and hidden.inv()
        params.alpha = if (value) 0f else 1f
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    fun hide(service: AccessibilityService) {
        covered = false
        val view = root ?: return
        if (launching != null) return
        // Geri al süresi dolmadan kapandı: temizlik artık kesin.
        commitClear()
        blurTo(0, if (animate(service)) EXIT_MS else 0L, EXIT)
        root = null
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val remove = { runCatching { manager?.removeView(view) } }
        if (!animate(service)) {
            remove()
            return
        }
        val d = service.resources.displayMetrics.density
        column?.animate()?.alpha(0f)?.translationY(16f * d)?.setDuration(EXIT_MS)?.setInterpolator(EXIT)?.start()
        view.animate().alpha(0f).setDuration(EXIT_MS + 20).setInterpolator(EXIT).withEndAction { remove() }.start()
    }

    // ---- Görünüm ----

    /**
     * Arka plan: içinde olunan ekranın bulanık kopyası. `show()` zaten taze
     * ekran görüntüsünü çektiği için ikinci kez çekim yapılmıyor; gelene kadar
     * koyu düz zemin duruyor.
     */
    private fun background(
        service: AccessibilityService,
        frame: FrameLayout,
        backdropShot: Bitmap?,
    ) {
        blurTarget = 0
        frame.setBackgroundColor(0xE6121418.toInt())
        if (backdropShot != null) {
            frame.post { applyBackdrop(service, frame, backdropShot) }
        } else {
            AppThumbnails.capture(service) { result -> frame.post { applyBackdrop(service, frame, result) } }
        }
    }

    private fun applyBackdrop(service: AccessibilityService, frame: FrameLayout, shot: Bitmap?) {
        if (shot == null || root !== frame) return
        val image = ImageView(service).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setImageBitmap(shot)
                // Daha bulanık (kullanıcı 2026-12-09: "yeteri kadar bulanık değil").
                setRenderEffect(RenderEffect.createBlurEffect(BG_BLUR, BG_BLUR, Shader.TileMode.CLAMP))
            } else {
                // Ucuz bulanıklık: çok küçük görüntü, büyütürken süzülüyor.
                setImageBitmap(
                    Bitmap.createScaledBitmap(
                        shot,
                        (shot.width / 48).coerceAtLeast(1),
                        (shot.height / 48).coerceAtLeast(1),
                        true,
                    ),
                )
            }
            alpha = 0f
        }
        val shade = View(service).apply {
            background = gradient(0xB3101318.toInt(), 0xE60B0D10.toInt())
            alpha = 0f
        }
        frame.addView(image, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(shade, 1, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        image.animate().alpha(1f).setDuration(150).start()
        shade.animate().alpha(1f).setDuration(150).start()
    }

    /** Gezinme çubuğunun alttaki gerçek yüksekliği (gizliyse 0). */
    private fun navInset(manager: WindowManager, context: Context): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.currentWindowMetrics.windowInsets
                .getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
        } else {
            OverlayStyle.navBarHeight(context)
        }

    private fun screenHeight(manager: WindowManager, context: Context): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.currentWindowMetrics.bounds.height()
        } else {
            context.resources.displayMetrics.heightPixels + OverlayStyle.navBarHeight(context)
        }

    private var windowManager: WindowManager? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var blurTarget = 0
    private var blurAnimator: ValueAnimator? = null
    private var blurView: View? = null

    /** Pencere arkası bulanıklığını yumuşakça değiştirir; bulanıklık yoksa bir şey yapmaz. */
    private fun blurTo(target: Int, duration: Long, interpolator: android.animation.TimeInterpolator) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val params = windowParams ?: return
        if (params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND == 0) return
        val view = blurView ?: return
        blurAnimator?.cancel()
        if (duration <= 0L) {
            params.blurBehindRadius = target
            runCatching { windowManager?.updateViewLayout(view, params) }
            return
        }
        blurAnimator = ValueAnimator.ofInt(params.blurBehindRadius, target).apply {
            this.duration = duration
            this.interpolator = interpolator
            addUpdateListener {
                params.blurBehindRadius = it.animatedValue as Int
                runCatching { windowManager?.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun gradient(top: Int, bottom: Int) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))

    /** Başlık ve düğmeler: kartların hemen üstünde, başparmağa yakın. */
    private fun header(service: AccessibilityService, d: Float): View {
        val p = OverlayStyle.palette(service, hud = true)
        val block = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(d, 4), 0, 0, dp(d, OverlayStyle.Space.XS))
        }
        // Sayı ve "yana kaydır" ipucu kalabalık ediyordu (kullanıcı 2026-12-06);
        // yazı yalnız liste boşalınca görünüyor.
        val count = OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, color = p.muted, maxLines = 2).apply {
            visibility = View.GONE
        }
        countLabel = count
        block.addView(
            count,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(d, 2) },
        )
        // Başlık yok, düğmeler yazısız simge ve sağa yaslı (kullanıcı
        // 2026-12-06): kartlara yer kalsın, sağ başparmak da kolay ulaşsın.
        val buttons = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val settings = OverlayStyle.iconButton(
            service, p, R.drawable.mz_ic_info, "Uygulama bilgisi",
            onClick = { toggleSettings(service, d) },
            tint = p.onSurface,
        )
        ViewCompat.setStateDescription(settings, "Kapalı")
        settingsButton = settings
        buttons.addView(settings)
        // Android kapatılan uygulamayı haber vermiyor; liste kendiliğinden boşalmıyor.
        buttons.addView(
            OverlayStyle.iconButton(
                service, p, R.drawable.mz_ic_trash, "Tümünü temizle",
                onClick = { clearAll(service, d) },
                tint = p.onSurface,
            ),
        )
        block.addView(
            buttons,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        return block
    }

    /**
     * Temizlikten sonra 4 sn duran "Temizlendi · Geri al" şeridi. Tek
     * dokunuşla bütün liste gidiyordu; yanlışlıkla basılınca geri getirmenin
     * yolu yoktu.
     */
    private fun undoBar(service: AccessibilityService, p: OverlayStyle.Palette, d: Float): View {
        val bar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val pad = dp(d, OverlayStyle.Space.MD)
            setPadding(pad, 0, dp(d, OverlayStyle.Space.XXS), 0)
            background = OverlayStyle.rippleBackground(
                service,
                p,
                p.surface,
                dp(d, OverlayStyle.Radius.BUBBLE).toFloat(),
                p.stroke,
            )
            elevation = dp(d, OverlayStyle.Size.ELEVATION_HUD).toFloat()
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        bar.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY, "Temizlendi"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        bar.addView(
            OverlayStyle.button(service, p, "Geri al", OverlayStyle.Tone.TEXT) { undoClear(service, d) },
        )
        return LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setPadding(0, 0, 0, dp(d, OverlayStyle.Space.SM))
            visibility = View.GONE
            undoStrip = this
        }
    }

    /** Listeyi görünüşte boşaltır; kayıttan silme 4 sn sonra ya da panel kapanınca. */
    private fun clearAll(service: AccessibilityService, d: Float) {
        if (launching != null || pendingClear != null) return
        GestureFeedback.tick(service)
        val keep = listOfNotNull(current)
        val run = Runnable {
            commitClear()
            hide(service)
        }
        pendingClear = run
        pendingClearContext = service.applicationContext ?: service
        handler.postDelayed(run, UNDO_MS)
        replaceGrid(service, keep, d)
        undoStrip?.visibility = View.VISIBLE
    }

    private fun undoClear(service: AccessibilityService, d: Float) {
        val run = pendingClear ?: return
        handler.removeCallbacks(run)
        pendingClear = null
        pendingClearContext = null
        undoStrip?.visibility = View.GONE
        val apps = buildAppList(current, AppHistory.snapshot(service, COUNT), COUNT)
        replaceGrid(service, apps, d)
    }

    /** Bekleyen temizliği kayda geçirir; bekleyen yoksa bir şey yapmaz. */
    private fun commitClear() {
        val run = pendingClear ?: return
        handler.removeCallbacks(run)
        pendingClear = null
        pendingClearContext?.let { context ->
            // Listeden silinenler gerçekten de kapansın: Shizuku -> Wi-Fi varsa ADB ->
            // çevrimdışıyken erişilebilirlik kapatıcısı.
            val cleared = AppHistory.snapshot(context, COUNT).filter { it != current && it != context.packageName }
            val svc = service?.get()
            cleared.forEach { pkg ->
                when {
                    ShizukuCloser.status() == ShizukuCloser.Status.READY -> ShizukuCloser.forceStop(context, pkg)
                    LocalAdb.isPaired(context) && LocalAdb.hasWifi(context) -> LocalAdb.forceStop(context, pkg) {
                        svc?.let { AccessibilityCloser.enqueue(it, pkg) }
                    }
                    svc != null -> AccessibilityCloser.enqueue(svc, pkg)
                }
            }
            AppHistory.clearOthers(context)
        }
        pendingClearContext = null
    }

    /** Izgarayı verilen listeyle yeniden kurar; liste boşsa ızgara gizlenir. */
    private fun replaceGrid(service: AccessibilityService, apps: List<String>, d: Float) {
        val stack = column ?: return
        val old = grid ?: return
        val index = stack.indexOfChild(old)
        stack.removeView(old)
        val fresh = if (apps.isEmpty()) {
            countLabel?.text = "Liste boş"
            countLabel?.visibility = View.VISIBLE
            cards.clear()
            Space(service)
        } else {
            buildGrid(service, apps, d)
        }
        grid = fresh
        stack.addView(fresh, index)
        // Satır sayısı değişince (ör. iki sıradan bire) taşma da değişiyor.
        (stack.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.bottomMargin = bottomMargin(service, d)
            stack.layoutParams = it
        }
        if (settingsMode) applySettingsMode(service, d)
        if (animate(service)) {
            fresh.alpha = 0f
            fresh.animate().alpha(1f).setDuration(200).setInterpolator(EMPHASIZED).start()
        }
    }

    private fun toggleSettings(service: Context, d: Float) {
        settingsMode = !settingsMode
        applySettingsMode(service, d)
    }

    /**
     * Bilgi kipini düğmeye, ipucuna ve kartlara yansıtır. Açıkken düğme
     * dolu vurgu rengine geçer: kipin açık olduğu yalnız ipucu satırından
     * anlaşılmıyordu.
     */
    private fun applySettingsMode(service: Context, d: Float) {
        val p = OverlayStyle.palette(service, hud = true)
        val on = settingsMode
        settingsButton?.let {
            // Açıkken vurgu renginde dolu daire; kapalıyken düz simge.
            it.imageTintList = android.content.res.ColorStateList.valueOf(if (on) p.onAccentContainer else p.onSurface)
            it.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(p.ripple),
                if (on) GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.accentContainer) } else null,
                GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF000000.toInt()) },
            )
            ViewCompat.setStateDescription(it, if (on) "Açık" else "Kapalı")
        }
        hint?.visibility = if (on) View.VISIBLE else View.GONE
        cards.forEach { card ->
            (card.tag as? GradientDrawable)?.setStroke(
                dp(d, if (on) 2 else 1),
                if (on) p.accent else p.stroke,
            )
        }
    }

    /**
     * İki sütunlu kartlar, okuma sırasıyla; görünen alan iki sıra.
     */
    private fun buildGrid(service: AccessibilityService, apps: List<String>, d: Float): View {
        cards.clear()
        val metrics = service.resources.displayMetrics
        val gap = dp(d, GAP)
        // Geniş kart; görüntü üstten hizalı, alt kısmı kırpılıyor. Ekran
        // oranında daraltılmış kart denendi, beğenilmedi.
        val width = cardWidthPx(service)
        // Daha uzun kart (kullanıcı 2026-12-06, iki kez): ekranın daha çoğu
        // görünsün. Başlık kalktığı için yer var; iki sıra ekranın %80'ini geçmesin.
        val height = (width * 2.05f).toInt().coerceAtMost(((metrics.heightPixels * 0.80f).toInt() - gap) / 2)

        fun row(left: String?, right: String?) = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            addView(slot(service, left, d, width, height), LinearLayout.LayoutParams(width, height))
            addView(Space(service), LinearLayout.LayoutParams(gap, 1))
            addView(slot(service, right, d, width, height), LinearLayout.LayoutParams(width, height))
        }

        // Okuma sırası: 1 sol üst (açık uygulama), 2 sağ üst, 3 ve 4 altında;
        // aşağı kaydırınca 5, 6…
        val rows = (apps.size + 1) / 2
        // Alt sıra ekranın altından %25 taşıyor: sol üst kart sağ başparmağa
        // yaklaşsın (kullanıcı 2026-12-06). Tek sırada taşma yok, o sıra kesilmesin.
        overflow = if (rows >= 2) (height * OVERFLOW).toInt() else 0
        val list = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            // Sona kaydırınca son sıra gezinme çubuğunun üstüne tam çıkabilsin.
            if (overflow > 0) setPadding(0, 0, 0, overflow + dp(d, 12))
            for (r in 0 until rows) {
                if (r > 0) addView(Space(service), LinearLayout.LayoutParams(1, gap))
                addView(row(apps.getOrNull(r * 2), apps.getOrNull(r * 2 + 1)))
            }
        }
        // Aynı anda iki sıra, yani dört kart görünüyor; fazlası kaydırılarak.
        val visible = minOf(rows, VISIBLE_ROWS)
        val viewport = visible * height + (visible - 1) * gap
        val scroll = object : android.widget.ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(viewport, MeasureSpec.EXACTLY))
            }

            // Altta taşma var, sadece yukarı kaydırırken üst kenar yumuşakça erisin.
            override fun getBottomFadingEdgeStrength(): Float = 0f
        }
        countLabel?.visibility = View.GONE
        return scroll.apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(d, 48))
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            clipChildren = false
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    /** Kart genişliği; küçük görüntü de bu genişlikte saklanıyor ki büyütülmesin. */
    fun cardWidthPx(context: Context): Int {
        val m = context.resources.displayMetrics
        return (m.widthPixels - 2 * dp(m.density, SIDE) - dp(m.density, GAP)) / 2
    }

    /** Son kurulan ızgaranın alt kenardan taşan kısmı (piksel). */
    private var overflow = 0

    private fun bottomMargin(service: AccessibilityService, d: Float): Int =
        // Pencere zaten gezinme çubuğunun üstünde bitiyor; ayrıca pay gerekmiyor.
        if (overflow > 0) -overflow else dp(d, 24)

    private fun slot(service: AccessibilityService, pkg: String?, d: Float, width: Int, height: Int): View =
        if (pkg == null) Space(service) else card(service, pkg, d, width, height)

    /** Kart: uygulamanın son ekranı, üstte karartılmış şeritte simge ve ad. */
    private fun card(service: AccessibilityService, pkg: String, d: Float, width: Int, height: Int): View {
        val p = OverlayStyle.palette(service, hud = true)
        val radius = dp(d, p.cardRadius).toFloat()
        val shape = GradientDrawable().apply {
            cornerRadius = radius
            setColor(p.surface)
            setStroke(dp(d, 1), p.stroke)
        }
        val shot = AppThumbnails.get(service, pkg)
        val name = label(service, pkg)
        val card = FrameLayout(service).apply {
            background = shape
            tag = shape
            clipToOutline = true
            isClickable = true
            // Dokunuş görünsün: görüntünün üstünde dalga (DESIGN §5, her dokunulur dalga taşır).
            foreground = OverlayStyle.ripple(p, radius)
            contentDescription = if (pkg == current) "$name, açık" else name
            // Şerit ve görüntü çerçevenin üstünü örtmesin; "Uygulama bilgisi"
            // kipinin renkli çerçevesi görünsün.
            val edge = dp(d, 2)
            setPadding(edge, edge, edge, edge)
        }
        val strip = dp(d, LABEL_STRIP)
        if (shot != null) {
            // Görüntünün durum çubuğu kesiliyor, yerine ad şeridi geliyor: ad
            // uygulamanın kendi başlığının üstüne binip okunmaz oluyordu
            // (kullanıcı 2026-12-06).
            val scale = width.toFloat() / shot.width
            val statusInShot = OverlayStyle.statusBarHeight(service) * shot.width.toFloat() /
                service.resources.displayMetrics.widthPixels
            card.addView(
                ImageView(service).apply {
                    setImageBitmap(shot)
                    scaleType = ImageView.ScaleType.MATRIX
                    imageMatrix = Matrix().apply {
                        setScale(scale, scale)
                        postTranslate(0f, -kotlin.math.round(statusInShot * scale))
                    }
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    topMargin = strip
                },
            )
        } else {
            // Görüntü yok (henüz çekilmedi ya da banka gibi izin vermiyor).
            card.addView(
                ImageView(service).apply {
                    setImageDrawable(AppIcons.get(service, pkg))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                FrameLayout.LayoutParams(dp(d, 56), dp(d, 56), Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = (height * 0.4f).toInt() - dp(d, 28)
                },
            )
        }
        val label = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            // Ad kartın tepesinde kendi düz şeridinde: hangi uygulama olduğu
            // ilk bakışta, görüntüden bağımsız okunsun.
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(d, 10), 0, dp(d, 10), 0)
            setBackgroundColor(p.surface)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(
                ImageView(service).apply { setImageDrawable(AppIcons.get(service, pkg)) },
                LinearLayout.LayoutParams(dp(d, OverlayStyle.Size.ICON), dp(d, OverlayStyle.Size.ICON)),
            )
            addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL, name, maxLines = 1).apply {
                    setPadding(dp(d, OverlayStyle.Space.XS), 0, 0, 0)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                },
            )
        }
        card.addView(label, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, strip, Gravity.TOP))
        if (pkg == current) {
            card.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.MICRO, "Açık", color = p.onAccentContainer).apply {
                    setPadding(dp(d, 10), dp(d, 4), dp(d, 10), dp(d, 4))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    background = GradientDrawable().apply {
                        cornerRadius = dp(d, OverlayStyle.Radius.BADGE).toFloat()
                        setColor(p.accentContainer)
                    }
                },
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    // Ad üstte olduğu için işaret alt köşede.
                    Gravity.BOTTOM or Gravity.END,
                ).apply { setMargins(0, 0, dp(d, 10), dp(d, 10)) },
            )
        }
        // TalkBack kullanıcısı kaydıramıyor; uzun basışın ne yaptığı söylensin.
        ViewCompat.replaceAccessibilityAction(
            card,
            AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            "Listeden kaldır",
            null,
        )

        card.setOnClickListener {
            if (launching != null) return@setOnClickListener
            if (settingsMode) {
                hide(service)
                runCatching {
                    service.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            } else {
                // Açık uygulamaya dokunmak yalnız paneli kapatıyor: zaten orada.
                if (pkg == current) hide(service) else open(service, pkg, card, label, shot)
            }
        }
        // Kapatılan uygulamayı Android haber vermiyor; elle çıkarılıyor.
        card.setOnLongClickListener {
            remove(service, pkg, card)
            true
        }
        card.setOnTouchListener(Swipe(service, pkg, card))
        cards += card
        return card
    }

    // ---- Hareket ----

    /** Açılış: arka plan yavaşça, kartlar en yeniden başlayarak süzülüyor. */
    private fun enter(frame: View, stack: LinearLayout, d: Float) {
        frame.alpha = 0f
        frame.animate().alpha(1f).setDuration(SCRIM_MS).setInterpolator(STANDARD).start()
        // Kartlar sırayla, 1 numaradan başlayarak geliyor.
        cards.forEachIndexed { i, card ->
            card.alpha = 0f
            card.translationY = 24f * d
            card.scaleX = 0.94f
            card.scaleY = 0.94f
            card.animate()
                .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(STAGGER_MS * i.coerceAtMost(3))
                .setDuration(CARD_MS)
                .setInterpolator(EMPHASIZED)
                .start()
        }
        for (i in 0 until stack.childCount - 1) {
            val view = stack.getChildAt(i)
            view.alpha = 0f
            view.animate().alpha(1f).setStartDelay(120).setDuration(200).start()
        }
    }

    /**
     * Dokunulan kartın görüntüsü büyüyerek tam ekran oluyor; uygulama onun
     * arkasında, sistem animasyonu olmadan açılıyor. Panel uygulamanın
     * penceresi gelince kalkıyor, arada eski uygulama hiç görünmüyor.
     */
    private fun open(service: AccessibilityService, pkg: String, card: View, label: View, shot: Bitmap?) {
        val frame = root ?: return
        val d = service.resources.displayMetrics.density
        GestureFeedback.vibrateOnce(service, 10L)
        launching = pkg
        zoomDone = false
        windowSeen = false

        // Geri kalanlar soluyor.
        cards.filter { it !== card }.forEach {
            it.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setStartDelay(0).setDuration(120).start()
        }
        for (i in 0 until (column?.childCount ?: 1) - 1) column?.getChildAt(i)?.animate()?.alpha(0f)?.setDuration(120)?.start()
        label.animate().alpha(0f).setDuration(120).start()

        // Kartın üstüne, ekranı kaplayacak bir "hayalet" görüntü.
        val from = IntArray(2).also { card.getLocationInWindow(it) }
        val start = RectF(from[0].toFloat(), from[1].toFloat(), from[0] + card.width.toFloat(), from[1] + card.height.toFloat())
        val end = RectF(0f, 0f, frame.width.toFloat(), frame.height.toFloat())
        val now = RectF(start)
        var radius = 24f * d
        // Kartta görüntü ad şeridinin altından, durum çubuğu kesilmiş başlıyor;
        // hayalet de oradan başlamazsa ilk karede yukarı zıplıyordu.
        val startOff = dp(d, LABEL_STRIP) - OverlayStyle.statusBarHeight(service) *
            card.width.toFloat() / service.resources.displayMetrics.widthPixels
        val ghost = ImageView(service).apply {
            if (shot != null) {
                setImageBitmap(shot)
                scaleType = ImageView.ScaleType.MATRIX
            } else {
                setBackgroundColor(OverlayStyle.palette(service, hud = true).surface)
                setImageDrawable(AppIcons.get(service, pkg))
                scaleType = ImageView.ScaleType.CENTER
            }
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(now.left.toInt(), now.top.toInt(), now.right.toInt(), now.bottom.toInt(), radius)
                }
            }
            clipToOutline = true
        }
        frame.addView(ghost, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        fun place(t: Float) {
            now.set(
                lerp(start.left, end.left, t), lerp(start.top, end.top, t),
                lerp(start.right, end.right, t), lerp(start.bottom, end.bottom, t),
            )
            radius = lerp(24f * d, 0f, t)
            if (shot != null) {
                val scale = now.width() / shot.width
                ghost.imageMatrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(now.left, now.top + startOff * (1 - t))
                }
            }
            ghost.invalidateOutline()
        }
        place(0f)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (animate(service)) ZOOM_MS else 0L
            interpolator = STANDARD
            addUpdateListener { place(it.animatedValue as Float) }
            withEnd {
                zoomDone = true
                finishLaunch()
            }
            start()
        }

        // Uygulama yakınlaşmayla aynı anda başlıyor; açılışı geçişle örtüşsün.
        handler.postDelayed({
            val options = runCatching { ActivityOptions.makeCustomAnimation(service, 0, 0).toBundle() }.getOrNull()
            val ok = launchPackage(service, pkg, options)
            if (ok) {
                AppHistory.promote(service, pkg)
            } else {
                launching = null
                windowSeen = true
                zoomDone = true
                hide(service)
            }
        }, LAUNCH_DELAY_MS)
        // Pencere haberi gelmezse de panel kalksın.
        handler.postDelayed({
            windowSeen = true
            finishLaunch()
        }, LAUNCH_TIMEOUT_MS)
        this.service = java.lang.ref.WeakReference(service)
    }

    private var service: java.lang.ref.WeakReference<AccessibilityService>? = null

    private fun finishLaunch() {
        if (launching == null || !zoomDone || !windowSeen) return
        launching = null
        commitClear()
        handler.removeCallbacksAndMessages(null)
        val view = root ?: return
        root = null
        val manager = service?.get()?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        // Görüntü ekranı kaplarken bulanıklık kalkıyor; yoksa solma sırasında
        // yeni uygulama bir an bulanık görünüp birden netleşiyordu.
        blurAnimator?.cancel()
        windowParams?.let { params ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) params.blurBehindRadius = 0
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            runCatching { manager?.updateViewLayout(view, params) }
        }
        // Bayat görüntü yerine uygulamanın kendisi: kısa bir solmayla.
        view.animate().alpha(0f).setDuration(120).setInterpolator(null)
            .withEndAction { runCatching { manager?.removeView(view) } }.start()
    }

    /** Uzun basma: kart uçarak çıkıyor, yerine kalanlar diziliyor; panel yeniden açılmıyor. */
    private fun remove(service: AccessibilityService, pkg: String, card: View, fling: Int = 0, haptic: Boolean = true) {
        val d = service.resources.displayMetrics.density
        // Sürüklerken zaten tıkladıysa ikinci kez titremesin.
        if (haptic) GestureFeedback.tick(service)
        val wasCurrent = pkg == current
        if (wasCurrent) current = null
        AppHistory.forget(service, pkg)
        AppThumbnails.forget(service, pkg)
        close(service, pkg, wasCurrent)
        val leave = if (fling != 0) {
            // Yana fırlatıldı: parmağın gittiği yönde ekrandan çıkıyor.
            val screen = service.resources.displayMetrics.widthPixels.toFloat()
            card.animate().translationX(fling * screen).rotation(fling * 14f).alpha(0f)
                .setDuration(FLING_MS).setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
        } else {
            card.animate().scaleX(0.9f).scaleY(0.9f).translationY(-24f * d).alpha(0f)
                .setDuration(200).setInterpolator(EXIT)
        }
        leave
            .withEndAction {
                // Temizlik geri alınabilir beklerken kayıt henüz dolu; oradan
                // okunursa temizlenen uygulamalar geri dönerdi.
                val apps = if (pendingClear != null) {
                    listOfNotNull(current)
                } else {
                    buildAppList(current, AppHistory.snapshot(service, COUNT), COUNT)
                }
                if (apps.isEmpty()) {
                    hide(service)
                    return@withEndAction
                }
                replaceGrid(service, apps, d)
            }.start()
    }

    /**
     * Uygulamayı gerçekten kapatır:
     * 1) Shizuku hazırsa sessizce `am force-stop` (Wi-Fi gerekmez),
     * 2) Kablosuz hata ayıklama eşleşmiş ve Wi-Fi bağlıysa ADB ile `am force-stop`,
     * 3) Wi-Fi yoksa ya da bağlantı başarısızsa erişilebilirlik servisiyle
     *    "Uygulama bilgileri → Zorla durdur" üzerinden çevrimdışı kapatır.
     */
    private fun close(service: AccessibilityService, pkg: String, wasCurrent: Boolean) {
        // Kendi paketimizi sonlandırmak erişilebilirlik hizmetini de öldürür
        // (kenar ve imleç kapanır); MyUygulama kartı yalnız listeden düşer,
        // açıksa ana ekrana geçilir.
        if (pkg == service.packageName) {
            if (wasCurrent) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return
        }
        if (ShizukuCloser.status() == ShizukuCloser.Status.READY) {
            if (wasCurrent) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                handler.postDelayed({ ShizukuCloser.forceStop(service, pkg) }, 120L)
            } else {
                ShizukuCloser.forceStop(service, pkg)
            }
            return
        }
        if (LocalAdb.isPaired(service) && LocalAdb.hasWifi(service)) {
            val fallback = { AccessibilityCloser.enqueue(service, pkg) }
            if (wasCurrent) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                handler.postDelayed({ LocalAdb.forceStop(service, pkg, fallback) }, 120L)
            } else {
                LocalAdb.forceStop(service, pkg, fallback)
            }
            return
        }
        if (wasCurrent) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            handler.postDelayed({ AccessibilityCloser.enqueue(service, pkg) }, 160L)
        } else {
            AccessibilityCloser.enqueue(service, pkg)
        }
    }

    /**
     * Kartı yana sürükleyip fırlatmak. Kart parmağı izliyor, uzaklaştıkça
     * dönüp soluyor; yeterince uzağa ya da hızlı atılırsa kapanıyor, değilse
     * yerine dönüyor. Yatay hareket başlamadan dokunma ve dikey kaydırma
     * eskisi gibi kalıyor.
     */
    private class Swipe(
        private val service: AccessibilityService,
        private val pkg: String,
        private val card: View,
    ) : View.OnTouchListener {
        private val slop = android.view.ViewConfiguration.get(service).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var swiping = false
        private var ticked = false
        private var velocity: android.view.VelocityTracker? = null

        override fun onTouch(v: View, event: android.view.MotionEvent): Boolean {
            if (launching != null) return false
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    swiping = false
                    ticked = false
                    velocity?.recycle()
                    velocity = android.view.VelocityTracker.obtain().apply { addMovement(event) }
                }

                android.view.MotionEvent.ACTION_MOVE -> {
                    velocity?.addMovement(event)
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!swiping && kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        swiping = true
                        card.cancelLongPress()
                        card.isPressed = false
                        // Dikey kaydırma bu hareketi kendine almasın.
                        card.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (swiping) {
                        val progress = (kotlin.math.abs(dx) / card.width).coerceIn(0f, 1f)
                        card.translationX = dx
                        card.rotation = dx / card.width * 10f
                        card.alpha = 1f - progress * 0.7f
                        // Xiaomi gibi: kart biraz kayınca, bırakmadan önce bir kez tık;
                        // kapansa da yerine dönse de (kullanıcı 2026-12-06).
                        if (!ticked && progress > HAPTIC_AT) {
                            ticked = true
                            GestureFeedback.tick(service)
                        }
                        return true
                    }
                }

                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    val tracker = velocity
                    velocity = null
                    if (!swiping) {
                        tracker?.recycle()
                        return false
                    }
                    swiping = false
                    tracker?.addMovement(event)
                    tracker?.computeCurrentVelocity(1000)
                    val speed = tracker?.xVelocity ?: 0f
                    tracker?.recycle()
                    val dx = card.translationX
                    val d = service.resources.displayMetrics.density
                    val flung = event.actionMasked == android.view.MotionEvent.ACTION_UP &&
                        (kotlin.math.abs(dx) > card.width * 0.35f || kotlin.math.abs(speed) > 1200f * d)
                    if (flung) {
                        val direction = if ((if (kotlin.math.abs(speed) > 1200f * d) speed else dx) > 0) 1 else -1
                        remove(service, pkg, card, direction, haptic = !ticked)
                    } else {
                        // Yerine yaylanarak dönüyor.
                        card.animate().translationX(0f).rotation(0f).alpha(1f)
                            .setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(1.2f)).start()
                    }
                    return true
                }
            }
            return false
        }
    }

    // ---- Yardımcılar ----

    private fun ValueAnimator.withEnd(block: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) = block()
        })
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun dp(d: Float, v: Int) = (v * d).toInt()

    private fun label(context: Context, pkg: String): String = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Sistem animasyonları kapatıldıysa panel de kıpırdamasın. */
    private fun animate(context: Context): Boolean = OverlayStyle.animationScale(context) > 0f

    private const val COUNT = 10
    private const val VISIBLE_ROWS = 2
    private const val LABEL_STRIP = 30
    private const val SIDE = 10
    private const val GAP = 10
    private const val OVERFLOW = 0.25f
    private const val HAPTIC_AT = 0.18f
    private const val UNDO_MS = 4000L
    private const val BLUR_DP = 40
    private const val BG_BLUR = 75f
    private const val OPEN_TIMEOUT_MS = 1_500L
    private const val SCRIM_MS = 280L
    private const val CARD_MS = 380L
    private const val STAGGER_MS = 30L
    private const val EXIT_MS = 180L
    private const val FLING_MS = 240L
    private const val ZOOM_MS = 320L
    private const val LAUNCH_DELAY_MS = 80L
    private const val LAUNCH_TIMEOUT_MS = 700L

    // Material'in yumuşak eğrileri.
    private val STANDARD = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val EMPHASIZED = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    private val EXIT = PathInterpolator(0.3f, 0f, 1f, 1f)
}

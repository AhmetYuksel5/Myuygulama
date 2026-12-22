package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * Uygulama geçişinden sonra ekranın ortasında beliren yarı saydam şerit.
 *
 * Simgeler yerinde duruyor, yalnız vurgu kutusu aktif uygulamanın üstüne
 * kayıyor. İlk sürüm her geçişte sırayı yeniden diziyordu (en yenisi
 * başta); iki uygulama arasında gidip gelirken simgeler yer değiştiriyor,
 * göz neyin nerede olduğunu kaybediyordu. Artık uygulama kümesi aynı
 * kaldıkça sıra da aynı kalıyor.
 *
 * Pencere yalnız şerit kadar: dışına dokunmak arkadaki uygulamaya gidiyor.
 */
internal object AppCarousel {

    private var root: View? = null
    private var highlight: View? = null
    private var order: List<String> = emptyList()
    private val handler = Handler(Looper.getMainLooper())
    private val close = Runnable { timeUp() }

    fun show(service: AccessibilityService, notice: String? = null) {
        val count = QuickCursorSettings(service).carouselCount
        val recent = AppHistory.snapshot(service, count)
        if (recent.size < 2) return
        val active = recent.first()

        // Aynı uygulamalar arasında dolaşılıyorsa sıra korunuyor.
        val sameSet = order.size == recent.size && order.toSet() == recent.toSet()
        if (!sameSet) order = recent

        val shown = root
        if (sameSet && shown != null) {
            // Silinirken yeni geçiş geldiyse şerit yeniden belirginleşsin.
            shown.animate().cancel()
            shown.alpha = 1f
            moveHighlight(order.indexOf(active), animate = true)
            restartTimer(service)
            return
        }
        hide()
        build(service, active, notice)
        restartTimer(service)
    }

    /**
     * Geçilecek uygulama: her zaman bir önceki.
     *
     * Önceki sürüm şeritteki sabit sıranın bir sağındakine gidiyordu; üç
     * uygulamada bu, bir öncekine değil sırayla üçüncüsüne düşmek demekti.
     * Şerit sırası yalnız gösterim için sabit; hedef kullanım sırasından.
     */
    fun nextTarget(service: AccessibilityService): String? {
        val front = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return AppHistory.previous(service, front)
    }

    private fun build(service: AccessibilityService, active: String, notice: String? = null) {
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val p = OverlayStyle.palette(service, hud = true)
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val cellWidth = dp(CELL_DP)
        val cellHeight = dp(CELL_HEIGHT_DP) + extraTextHeight(service)

        // Dış kart: HUD yüzeyi, köşe 24. Ad satırı ve "Unutuldu" notu da içinde.
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(p.cardRadius).toFloat()
                setColor(p.surface)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            elevation = dp(OverlayStyle.Size.ELEVATION_HUD).toFloat()
            val pad = dp(OverlayStyle.Space.SM)
            setPadding(pad, pad, pad, pad)
        }
        val frame = FrameLayout(service)
        val marker = View(service).apply {
            // Köşe = kart köşesi − dolgu: iç içe köşeler paralel dursun.
            background = GradientDrawable().apply {
                cornerRadius = dp((p.cardRadius - OverlayStyle.Space.SM).coerceAtLeast(0)).toFloat()
                setColor(p.accentContainer)
            }
        }
        // Yükseklik sabit: "ebeveyn kadar" verilince kaydırılabilir pencere
        // tam ekran boyu açılıyor, şerit ekranı boydan boya kaplıyordu.
        frame.addView(marker, FrameLayout.LayoutParams(cellWidth, cellHeight))

        val row = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        val packages = service.packageManager
        val cellRadius = dp((p.cardRadius - OverlayStyle.Space.SM).coerceAtLeast(0)).toFloat()
        order.forEach { name ->
            val label = runCatching {
                packages.getApplicationLabel(packages.getApplicationInfo(name, 0)).toString()
            }.getOrDefault(name)
            val cell = LinearLayout(service).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(8), dp(8), dp(8), dp(6))
                background = OverlayStyle.ripple(p, cellRadius)
                contentDescription = label
                setOnClickListener {
                    val now = AppHistory.snapshot(service, 1).firstOrNull()
                    if (name != now && launchPackage(service, name)) {
                        AppHistory.promote(service, name)
                        moveHighlight(order.indexOf(name), animate = true)
                    }
                    restartTimer(service)
                }
                // Uzun basış: kapatılmış uygulamayı listeden çıkar. Şerit
                // yeni listeyle baştan çiziliyor; ne olduğu notla söyleniyor,
                // yoksa şerit sessizce kısalıyor ve yanlış basış fark edilmiyordu.
                setOnLongClickListener {
                    AppHistory.forget(service, name)
                    GestureFeedback.vibrateOnce(service, 25L)
                    order = emptyList()
                    val now = AppHistory.snapshot(service, 1).firstOrNull()
                    hide()
                    if (now != null) show(service, notice = "Unutuldu")
                    true
                }
            }
            androidx.core.view.ViewCompat.replaceAccessibilityAction(
                cell,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                "Listeden kaldır",
                null,
            )
            cell.addView(
                ImageView(service).apply {
                    setImageDrawable(AppIcons.get(service, name))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                },
            )
            cell.addView(
                // 12 en küçük okunur boy; uzun adlar sonda üç noktayla kısalıyor.
                OverlayStyle.text(service, p, OverlayStyle.TextRole.MICRO, label, maxLines = 1).apply {
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxWidth = dp(CELL_DP - 8)
                    gravity = Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    setPadding(0, dp(4), 0, 0)
                },
            )
            row.addView(cell, LinearLayout.LayoutParams(cellWidth, cellHeight))
        }
        frame.addView(row)
        card.addView(frame)
        if (notice != null) {
            card.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, notice, color = p.muted).apply {
                    gravity = Gravity.CENTER
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(OverlayStyle.Space.XS) },
            )
        }

        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }

        // Gölge pencere kenarında kesilmesin diye kartın çevresinde saydam pay.
        val window = FrameLayout(service).apply {
            val pad = dp(OverlayStyle.Size.WINDOW_PAD)
            setPadding(pad, pad, pad, pad)
            clipToPadding = false
            clipChildren = false
            addView(card)
        }

        runCatching {
            manager.addView(window, params)
            root = window
            highlight = marker
            QuickCursorService.raise()
            // İlk açılışta vurgu, geçilmeden önceki uygulamanın üstünden
            // yeni uygulamaya kayarak geliyor: geçişin yönü görülsün.
            val from = order.indexOf(active).let { if (it == 0) 1 else 0 }
            moveHighlight(from, animate = false)
            moveHighlight(order.indexOf(active), animate = true)
            // Animasyon ölçeği 0 ise hiç kıpırdamadan görünür.
            if (OverlayStyle.animationScale(service) > 0f) {
                card.alpha = 0f
                card.animate().alpha(1f).setDuration(120).withLayer().start()
            }
        }
    }

    /** Büyük yazı ayarında ad satırının fazladan boyu; hücre sabit kalınca adın altı kesiliyordu. */
    private fun extraTextHeight(context: Context): Int {
        val line = OverlayStyle.TextRole.MICRO.sp * OverlayStyle.TextRole.MICRO.lineMultiplier
        val scaled = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, line, context.resources.displayMetrics,
        ).toInt()
        return (scaled - OverlayStyle.dp(context, line)).coerceAtLeast(0)
    }

    private fun moveHighlight(index: Int, animate: Boolean) {
        val marker = highlight ?: return
        if (index < 0) return
        val x = index * CELL_DP * marker.resources.displayMetrics.density
        if (animate && OverlayStyle.animationScale(marker.context) > 0f) {
            marker.animate()
                .translationX(x)
                .setDuration(220)
                .setInterpolator(DecelerateInterpolator())
                .start()
        } else {
            marker.animate().cancel()
            marker.translationX = x
        }
    }

    private fun restartTimer(context: Context) {
        handler.removeCallbacks(close)
        // Silinirken dokunulduysa ya da yeni geçiş geldiyse yeniden belirginleşsin.
        root?.let { it.animate().cancel(); it.alpha = 1f }
        val settings = QuickCursorSettings(context)
        fadeOnClose = settings.carouselFade
        handler.postDelayed(close, settings.carouselVisibleMs.toLong())
    }

    private var fadeOnClose = false

    /** Süre dolunca: ayar açıksa yavaşça silinerek, değilse birden. */
    private fun timeUp() {
        val view = root ?: return
        if (!fadeOnClose || OverlayStyle.animationScale(view.context) == 0f) {
            hide()
            return
        }
        // Tek katmanda soluyor: katmansız solmada yarı saydam zemin ve
        // simgeler ayrı ayrı saydamlaşıp titriyordu (kullanıcı 2026-12-13).
        view.animate().alpha(0f).setDuration(FADE_MS).withLayer().withEndAction {
            if (root === view) hide()
        }.start()
    }

    fun hide() {
        handler.removeCallbacks(close)
        val view = root ?: return
        view.animate().cancel()
        root = null
        highlight = null
        val manager = view.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        runCatching { manager?.removeView(view) }
    }

    private const val CELL_DP = 80
    private const val CELL_HEIGHT_DP = 88
    private const val FADE_MS = 350L
}

package com.ahmety.uygulama.feature.gestures.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupMenu
import kotlin.math.max

/**
 * Yazı kutusunun bulunduğu kap. Android'in kendi metin seçimi (basılı tutunca
 * kelimeyi seçmek, tutamaklarla genişletmek, Kes / Kopyala / Yapıştır /
 * Tümünü seç) bir "eylem kipi"ne dayanıyor. Uygulama ekranlarında bu kipi
 * pencerenin süsü (DecorView) açıyor; bizim kartlar gibi WindowManager'a
 * doğrudan eklenen pencerelerde süs yok, kip açılmıyor ve seçim yarıda
 * kalıyordu: menü çıkmıyor, kelime seçilmiyor, kutu takılıyordu (kullanıcı
 * 2026-12-07). Kipi burada biz açıyoruz; seçimi, tutamakları ve düğmelerin
 * işini yine Android yapıyor, biz yalnız düğmeleri yüzen kutucukta gösteriyoruz.
 */
class TextActionHost(context: Context, private val palette: OverlayStyle.Palette) : LinearLayout(context) {

    private var current: FloatingMode? = null

    override fun startActionModeForChild(originalView: View, callback: ActionMode.Callback, type: Int): ActionMode? {
        if (type != ActionMode.TYPE_FLOATING) return super.startActionModeForChild(originalView, callback, type)
        current?.finish()
        val mode = FloatingMode(originalView, callback)
        // Menü nesnesini Android'in kendi menü sınıfından alıyoruz; seçim
        // kodunun eklediği düğmeler (Kes, Kopyala, Yapıştır, Tümünü seç…)
        // olduğu gibi içine düşüyor.
        if (!callback.onCreateActionMode(mode, mode.menu)) return null
        current = mode
        mode.invalidate()
        return mode
    }

    /**
     * Kart ilk dokunuşta odak alıyor; odak gelmeden açılan menüde Yapıştır
     * yoktu (odaksız pencere panoyu göremiyor). Odak gelince menü yenileniyor.
     */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) current?.invalidate()
    }

    override fun onDetachedFromWindow() {
        current?.finish()
        super.onDetachedFromWindow()
    }

    private inner class FloatingMode(
        private val origin: View,
        private val callback: ActionMode.Callback,
    ) : ActionMode() {
        private val menuHolder = PopupMenu(context, origin)
        private val handler = Handler(Looper.getMainLooper())
        private val wm = context.getSystemService(WindowManager::class.java)
        private var bar: LinearLayout? = null
        private var holder: android.widget.HorizontalScrollView? = null
        // Kart klavyeyle yukarı kayınca ya da sürüklenince kutucuk da gelsin.
        private val follow = android.view.ViewTreeObserver.OnPreDrawListener { place(); true }
        private var finished = false
        private var title: CharSequence? = null
        private var subtitle: CharSequence? = null
        private var custom: View? = null
        private val showAgain = Runnable { holder?.visibility = View.VISIBLE; place() }

        init {
            type = TYPE_FLOATING
        }

        override fun setTitle(title: CharSequence?) { this.title = title }
        override fun setTitle(resId: Int) { title = if (resId != 0) context.getText(resId) else null }
        override fun setSubtitle(subtitle: CharSequence?) { this.subtitle = subtitle }
        override fun setSubtitle(resId: Int) { subtitle = if (resId != 0) context.getText(resId) else null }
        override fun setCustomView(view: View?) { custom = view }
        override fun getTitle(): CharSequence? = title
        override fun getSubtitle(): CharSequence? = subtitle
        override fun getCustomView(): View? = custom
        override fun getMenu(): Menu = menuHolder.menu
        override fun getMenuInflater(): MenuInflater = MenuInflater(context)

        override fun invalidate() {
            if (finished) return
            callback.onPrepareActionMode(this, menu)
            rebuild()
        }

        override fun invalidateContentRect() {
            place()
        }

        /** Tutamak sürüklenirken kutucuk aradan çekiliyor; bırakınca geri geliyor. */
        override fun hide(duration: Long) {
            val b = holder ?: return
            handler.removeCallbacks(showAgain)
            if (duration == 0L) {
                showAgain.run()
                return
            }
            b.visibility = View.INVISIBLE
            val wait = if (duration < 0) DEFAULT_HIDE_MS else duration.coerceAtMost(MAX_HIDE_MS)
            handler.postDelayed(showAgain, wait)
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            holder?.visibility = if (hasWindowFocus) View.VISIBLE else View.INVISIBLE
        }

        override fun finish() {
            if (finished) return
            finished = true
            handler.removeCallbacks(showAgain)
            removeBar()
            if (current === this) current = null
            callback.onDestroyActionMode(this)
        }

        private fun removeBar() {
            val h = holder ?: return
            holder = null
            bar = null
            runCatching { origin.viewTreeObserver.removeOnPreDrawListener(follow) }
            runCatching { wm?.removeView(h) }
        }

        private fun rebuild() {
            val p = palette
            val items = (0 until menu.size()).map { menu.getItem(it) }
                .filter { it.isVisible && !it.title.isNullOrBlank() }
            if (items.isEmpty()) {
                removeBar()
                return
            }
            val b = bar ?: LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val pad = OverlayStyle.dp(context, 4)
                setPadding(pad, 0, pad, 0)
            }
            b.removeAllViews()
            items.forEachIndexed { i, item ->
                if (i > 0) {
                    b.addView(
                        View(context).apply { setBackgroundColor(p.stroke) },
                        LayoutParams(max(1, OverlayStyle.dp(context, 1)), OverlayStyle.dp(context, 16)),
                    )
                }
                b.addView(
                    OverlayStyle.text(
                        context, p, OverlayStyle.TextRole.LABEL, item.title ?: "",
                        color = if (item.isEnabled) p.onSurface else p.muted, maxLines = 1,
                    ).apply {
                        isEnabled = item.isEnabled
                        gravity = Gravity.CENTER
                        minHeight = OverlayStyle.dp(context, OverlayStyle.Size.CHIP_TOUCH)
                        background = OverlayStyle.ripple(p, OverlayStyle.dp(context, OverlayStyle.Radius.PANEL).toFloat())
                        val h = OverlayStyle.dp(context, OverlayStyle.Space.SM)
                        setPadding(h, 0, h, 0)
                        setOnClickListener { click(item) }
                    },
                )
            }
            if (holder == null) {
                // Düğmeler ekrana sığmazsa (otomatik doldur, düz metin yapıştır…)
                // kutucuk yana kayıyor; hiçbiri ekran dışında kalmasın.
                val margin = OverlayStyle.dp(context, 8)
                val maxW = context.resources.displayMetrics.widthPixels - 2 * margin
                val h = object : android.widget.HorizontalScrollView(context) {
                    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                        super.onMeasure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), heightMeasureSpec)
                    }
                }.apply {
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    background = GradientDrawable().apply {
                        cornerRadius = OverlayStyle.dp(context, p.bubbleRadius).toFloat()
                        setColor(p.surface)
                        setStroke(max(1, OverlayStyle.dp(context, 1)), p.stroke)
                    }
                    clipToOutline = true
                    elevation = OverlayStyle.dp(context, 12).toFloat()
                    addView(b)
                    // Düğmeler değişince yeni genişlikle yeniden yerleşsin.
                    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
                }
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    windowType(),
                    // Odak almıyor: klavye ve yazı kutusu yerinde kalsın. Ekrana
                    // kartla aynı kurallarla yerleşiyor (gezinme çubuğu itmesin).
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    if (android.os.Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
                }
                if (runCatching { wm?.addView(h, lp) }.isFailure) return
                holder = h
                bar = b
                com.ahmety.uygulama.feature.gestures.QuickCursorService.raise()
                origin.viewTreeObserver.addOnPreDrawListener(follow)
            }
            holder?.post { place() }
        }

        private fun click(item: MenuItem) {
            // Kes / Kopyala / Yapıştır / Tümünü seç'in işini Android'in seçim
            // kodu yapıyor; seçim neyse ona uygulanıyor.
            val handled = runCatching { callback.onActionItemClicked(this, item) }.getOrDefault(false)
            if (!handled) {
                item.intent?.let { intent ->
                    runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                finish()
            }
        }

        /** Kutucuk seçimin hemen üstünde; yer yoksa altında, tutamakların altına. */
        private fun place() {
            val b = holder ?: return
            if (!origin.isAttachedToWindow) return
            val rect = Rect()
            val cb = callback as? Callback2
            if (cb != null) cb.onGetContentRect(this, origin, rect) else rect.set(0, 0, origin.width, origin.height)
            val loc = IntArray(2)
            origin.getLocationOnScreen(loc)
            rect.offset(loc[0], loc[1])
            val w = if (b.width > 0) b.width else b.measuredWidth
            val h = if (b.height > 0) b.height else b.measuredHeight
            val screenW = context.resources.displayMetrics.widthPixels
            val margin = OverlayStyle.dp(context, 8)
            val gap = OverlayStyle.dp(context, 8)
            val x = (rect.centerX() - w / 2).coerceIn(margin, max(margin, screenW - w - margin))
            val topRoom = rect.top - h - gap
            // Android'in verdiği alan tutamakları zaten içeriyor; altına konunca
            // ayrıca pay bırakılmıyor.
            val y = if (topRoom > OverlayStyle.statusBarHeight(context)) topRoom else rect.bottom + gap
            val lp = b.layoutParams as? WindowManager.LayoutParams ?: return
            if (lp.x == x && lp.y == y) return
            lp.x = x
            lp.y = y
            runCatching { wm?.updateViewLayout(b, lp) }
        }

        private fun windowType(): Int =
            if (context is android.accessibilityservice.AccessibilityService) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
    }

    private companion object {
        const val DEFAULT_HIDE_MS = 2_000L
        const val MAX_HIDE_MS = 3_000L
    }
}

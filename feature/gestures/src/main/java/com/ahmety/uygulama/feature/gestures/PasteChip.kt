package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * Yazı kutusuna uzun basınca çıkan küçük "Pano" çipi.
 *
 * Sistemin "Yapıştır / Tümünü seç" çubuğuna başka uygulama düğme
 * ekleyemiyor; kullanıcı panoyu tam orada istedi (2026-12-06). Hizmet uzun
 * basışı duyup kutunun hemen üstüne (yer yoksa altına) odak almayan bir çip
 * koyuyor; dokununca hızlı pano paneli açılıyor ve seçilen öğe aynı kutuya
 * yapıştırılıyor. Birkaç saniye sonra ya da pencere değişince kayboluyor.
 * Şifre kutularında ve hassas uygulamalarda çıkmıyor.
 */
internal object PasteChip {

    private const val SHOW_MS = 5_000L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private val hideRunnable = Runnable { root?.let { removeNow(it) } }

    fun onAccessibilityEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        event ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val node = event.source ?: return
                val pkg = event.packageName?.toString().orEmpty()
                if (!node.isEditable || node.isPassword) return
                if (pkg == service.packageName) return
                if (runCatching { ScreenAsk.isSensitive(pkg) }.getOrDefault(false)) return
                val bounds = Rect().also(node::getBoundsInScreen)
                if (bounds.isEmpty) return
                show(service, bounds)
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> hide()
        }
    }

    fun hide() {
        val view = root ?: return
        removeNow(view)
    }

    private fun removeNow(view: View) {
        mainHandler.removeCallbacks(hideRunnable)
        if (root === view) root = null
        runCatching { view.context.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun show(service: AccessibilityService, field: Rect) {
        hide()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val p = OverlayStyle.palette(service)
        val chip = OverlayStyle.chip(service, p, "Pano", icon = R.drawable.mz_ic_copy) {
            hide()
            ClipboardPanel.open(service)
        }
        chip.elevation = OverlayStyle.dp(service, 6).toFloat()

        val gap = OverlayStyle.dp(service, 4)
        val chipH = OverlayStyle.dp(service, OverlayStyle.Size.CHIP_TOUCH)
        // Sistem çubuğu genelde kutunun üstünde çıkıyor; çip onunla
        // çakışmasın diye kutunun sağ ucuna yaslı ve çubuğun bir sıra üstünde.
        val above = field.top - chipH * 2 - gap
        val y = if (above > OverlayStyle.dp(service, 24)) above else field.bottom + gap
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            val screenW = service.resources.displayMetrics.widthPixels
            x = (screenW - field.right).coerceAtLeast(OverlayStyle.dp(service, 8))
            this.y = y
        }
        val shown = runCatching { manager.addView(chip, params) }.isSuccess
        if (!shown) return
        root = chip
        mainHandler.postDelayed(hideRunnable, SHOW_MS)
    }
}

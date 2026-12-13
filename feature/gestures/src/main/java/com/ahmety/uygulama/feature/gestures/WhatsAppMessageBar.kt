package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.Locale

/**
 * WhatsApp'ta mesaja dokununca üstünde küçük çubuk: Kopyala, kendi
 * mesajındaysa Düzenle (kullanıcı 2026-12-13).
 *
 * WhatsApp'ta mesaja kısa dokunmak bir şey yapmıyor; kopyalamak ya da
 * düzenlemek için basılı tutup menüde aramak gerekiyor. Düzenle o yolu
 * kullanıcının yerine yürüyor: mesaja basılı tutar, araç çubuğunda ya da ⋮
 * menüsünde "Düzenle"yi bulup basar. WhatsApp düzenlemeye yalnız ilk 15
 * dakikada izin veriyor; daha eskide menüde Düzenle yok, çubuk bunu söylüyor.
 */
object WhatsAppMessageBar {

    private const val PREFS = "merkez_whatsapp_cubuk"
    private const val KEY_ON = "acik"
    private val PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    private const val SHOW_MS = 4_000L

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private val hideRunnable = Runnable { hide() }

    fun isEnabled(service: android.content.Context) =
        service.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_ON, true)

    fun setEnabled(context: android.content.Context, on: Boolean) =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()

    fun onEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            hide()
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED || pkg !in PACKAGES) return
        if (!isEnabled(service)) return
        val source = runCatching { event.source }.getOrNull() ?: return
        val message = messageRow(source) ?: return
        val text = messageText(message) ?: return
        val own = isOwn(message)
        val bounds = Rect().also { message.getBoundsInScreen(it) }
        show(service, message, text, own, bounds)
    }

    /** Dokunulan düğümden yukarı çıkıp mesaj satırını bulur. */
    private fun messageRow(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(6) {
            val current = n ?: return null
            if (find(current) { it.viewIdResourceName?.endsWith(":id/message_text") == true } != null) return current
            n = current.parent
        }
        return null
    }

    private fun messageText(row: AccessibilityNodeInfo): String? =
        find(row) { it.viewIdResourceName?.endsWith(":id/message_text") == true }
            ?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Kendi mesajın mı: WhatsApp yalnız giden mesajda iletim işaretini
     * (tik) "status" kimliğiyle koyuyor.
     */
    private fun isOwn(row: AccessibilityNodeInfo): Boolean =
        find(row) { it.viewIdResourceName?.endsWith(":id/status") == true } != null

    private fun find(node: AccessibilityNodeInfo, depth: Int = 0, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (depth > 12) return null
        if (match(node)) return node
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            find(child, depth + 1, match)?.let { return it }
        }
        return null
    }

    private fun show(
        service: AccessibilityService,
        message: AccessibilityNodeInfo,
        text: String,
        own: Boolean,
        bounds: Rect,
    ) {
        hide()
        val wm = service.getSystemService(WindowManager::class.java) ?: return
        val p = OverlayStyle.palette(service)
        val bar = OverlayStyle.card(service, p).apply {
            orientation = LinearLayout.HORIZONTAL
            val pad = OverlayStyle.dp(service, OverlayStyle.Space.XXS)
            setPadding(pad, pad, pad, pad)
        }
        bar.addView(
            OverlayStyle.chip(service, p, "Kopyala", icon = com.ahmety.uygulama.core.designsystem.R.drawable.mz_ic_copy) {
                hide()
                copy(service, text)
            },
        )
        if (own) {
            bar.addView(
                OverlayStyle.chip(service, p, "Düzenle", icon = com.ahmety.uygulama.core.designsystem.R.drawable.mz_ic_edit) {
                    hide()
                    edit(service, message)
                }.apply {
                    (layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.marginStart =
                        OverlayStyle.dp(service, OverlayStyle.Space.XXS)
                },
            )
        }
        bar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val screenW = service.resources.displayMetrics.widthPixels
        val gap = OverlayStyle.dp(service, OverlayStyle.Space.XXS)
        val top = OverlayStyle.statusBarHeight(service)
        // Mesajın üstünde; yer yoksa altında. Yatayda mesajın hizasında.
        val above = bounds.top - bar.measuredHeight - gap
        val y = if (above > top) above else bounds.bottom + gap
        val x = bounds.left.coerceIn(gap, (screenW - bar.measuredWidth - gap).coerceAtLeast(gap))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
        if (runCatching { wm.addView(bar, params) }.isFailure) return
        root = bar
        handler.postDelayed(hideRunnable, SHOW_MS)
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        val view = root ?: return
        root = null
        runCatching { view.context.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun copy(service: AccessibilityService, text: String) {
        val cm = service.getSystemService(ClipboardManager::class.java) ?: return
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("WhatsApp", text)) }
        // Android 13+ kopyalandığını kendisi gösteriyor; eskisinde kısa yazı.
        if (android.os.Build.VERSION.SDK_INT < 33) OverlayStyle.toast(service, "Kopyalandı")
    }

    /**
     * Mesaja basılı tutar, sonra "Düzenle"yi arar: önce araç çubuğunda, yoksa
     * ⋮ menüsünü açıp orada. Ekran her adımda biraz geç güncellendiği için
     * birkaç kez bakılıyor.
     */
    private fun edit(service: AccessibilityService, message: AccessibilityNodeInfo) {
        val target = clickableUp(message, longClick = true) ?: message
        if (!target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            OverlayStyle.toast(service, "Mesaj seçilemedi.")
            return
        }
        var tries = 0
        var openedMenu = false
        fun step() {
            tries++
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
            val windows = runCatching { service.windows }.getOrNull().orEmpty().mapNotNull { runCatching { it.root }.getOrNull() }
            val all = (listOfNotNull(root) + windows).distinct()
            val editNode = all.firstNotNullOfOrNull { r -> find(r) { labelOf(it) in EDIT_WORDS } }
            if (editNode != null) {
                (clickableUp(editNode) ?: editNode).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            if (!openedMenu) {
                val more = all.firstNotNullOfOrNull { r -> find(r) { labelOf(it) in MORE_WORDS } }
                if (more != null) {
                    openedMenu = true
                    (clickableUp(more) ?: more).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            }
            if (tries < 8) {
                handler.postDelayed({ step() }, 250L)
            } else {
                OverlayStyle.toast(service, "Düzenle yok; WhatsApp yalnız ilk 15 dakikada izin veriyor.")
            }
        }
        handler.postDelayed({ step() }, 300L)
    }

    private fun labelOf(node: AccessibilityNodeInfo): String =
        (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase(Locale("tr")).orEmpty()

    private val EDIT_WORDS = setOf("düzenle", "edit")
    private val MORE_WORDS = setOf("diğer seçenekler", "daha fazla seçenek", "more options")

    private fun clickableUp(node: AccessibilityNodeInfo, longClick: Boolean = false): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(5) {
            val current = n ?: return null
            if (if (longClick) current.isLongClickable else current.isClickable) return current
            n = current.parent
        }
        return null
    }
}

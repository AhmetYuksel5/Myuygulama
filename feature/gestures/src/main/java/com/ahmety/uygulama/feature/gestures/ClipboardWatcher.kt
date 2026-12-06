package com.ahmety.uygulama.feature.gestures

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

/**
 * Arka planda kopyalanan metinleri yakalayıp [ClipboardStore]'a kaydeder.
 *
 * İki yolla çalışır:
 * 1. `READ_CLIPBOARD` izni verilmişse [ClipboardManager.OnPrimaryClipChangedListener]
 *    her kopyada anında tetiklenir (en sağlam yol).
 * 2. İzin yoksa bile erişilebilirlik servisi "Kopyala" / "Copy" düğmesine
 *    basıldığını gördüğünde kısa bir gecikmeyle panoyu okumayı dener.
 *
 * Banka, şifre yöneticisi, şifre kutusu ve Android 13+ hassas pano bayrağı
 * taşıyan kopyalar hiç kaydedilmez.
 */
internal object ClipboardWatcher {

    private val handler = Handler(Looper.getMainLooper())
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var appContext: Context? = null

    @Volatile
    private var lastForegroundPkg: String = ""

    @Volatile
    private var lastFocusedPassword: Boolean = false

    @Volatile
    private var suppressUntilMs: Long = 0L

    @Volatile
    private var lastSuppressedText: String = ""

    private val COPY_LABELS = setOf("kopyala", "copy", "tümünü kopyala", "copy all", "bağlantıyı kopyala", "copy link")

    fun start(context: Context) {
        val ctx = context.applicationContext
        if (listener != null) return
        appContext = ctx
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val l = ClipboardManager.OnPrimaryClipChangedListener {
            captureNow(ctx)
        }
        listener = l
        runCatching { cm.addPrimaryClipChangedListener(l) }
    }

    fun stop(context: Context) {
        val l = listener ?: return
        listener = null
        val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { cm?.removePrimaryClipChangedListener(l) }
        handler.removeCallbacksAndMessages(null)
    }

    /** Bizim panelimiz yapıştırma için panoya yazdığında aynı öğeyi tekrar yakalamayalım. */
    fun suppressNext(text: String, windowMs: Long = 1_500L) {
        lastSuppressedText = text.trim()
        suppressUntilMs = System.currentTimeMillis() + windowMs
    }

    /** Erişilebilirlik olaylarından aktif uygulama, şifre alanı ve Kopyala tıklamalarını izler. */
    fun onAccessibilityEvent(context: Context, event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            pkg.isNotEmpty() && pkg != context.packageName
        ) {
            lastForegroundPkg = pkg
            lastFocusedPassword = false
        }
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        ) {
            lastFocusedPassword = event.isPassword || (runCatching { event.source?.isPassword }.getOrDefault(false) == true)
        }
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val clicked = buildString {
                event.text?.forEach { append(it).append(' ') }
                event.contentDescription?.let { append(it) }
            }.trim().lowercase(Locale.forLanguageTag("tr"))
            if (clicked.isNotEmpty() && COPY_LABELS.any { clicked == it || clicked.contains(it) }) {
                handler.postDelayed({ captureNow(context.applicationContext) }, 220L)
            }
        }
    }

    fun captureNow(context: Context) {
        if (!ClipboardStore.isEnabled(context)) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        if (clip.itemCount <= 0) return

        val sensitiveExtra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }

        val text = runCatching { clip.getItemAt(0)?.coerceToText(context)?.toString() }
            .getOrNull().orEmpty().trim()
        if (text.isEmpty()) return

        val now = System.currentTimeMillis()
        if (now <= suppressUntilMs && text == lastSuppressedText) return

        ClipboardStore.addCopy(
            context = context,
            rawText = text,
            sourcePkg = lastForegroundPkg,
            isPasswordField = lastFocusedPassword,
            isSensitiveExtra = sensitiveExtra,
            nowMs = now,
        )
    }
}

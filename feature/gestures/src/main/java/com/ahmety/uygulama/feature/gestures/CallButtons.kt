package com.ahmety.uygulama.feature.gestures

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Gelen aramada başparmak hizasında Cevapla / Reddet.
 *
 * Bir uygulama açıkken arama gelince Android cevaplama düğmelerini ekranın
 * en üstündeki bildirimde gösteriyor; tek elle oraya uzanmak zor. Aramanın
 * bildirimi gelince aynı iki düğme ekranın altında da beliriyor ve doğrudan
 * bildirimin kendi düğmelerini tetikliyor: yeni bir izin gerekmiyor, arama
 * uygulamasının kendisi cevaplıyor. Arama açılınca, reddedilince ya da
 * bitince düğmeler kayboluyor. Telefon uygulaması zaten tam ekransa çıkmıyor.
 */
object CallButtons {

    private const val PREFS = "merkez_arama_dugmeleri"
    private const val KEY_ON = "acik"

    private val handler = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var shownKey: String? = null

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        if (!on) handler.post { hide() }
    }

    /** Bildirim dinleyicisinden: yeni ya da güncellenen bildirim. */
    internal fun onPosted(context: Context, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (n.category != Notification.CATEGORY_CALL) return
        val answer = pendingIntent(n, "android.answerIntent", ANSWER_WORDS)
        val decline = pendingIntent(n, "android.declineIntent", DECLINE_WORDS)
        // Cevaplama düğmesi yoksa arama gelen arama değil (açılmış ya da giden):
        // alt düğmeler kalkıyor.
        if (answer == null || decline == null || !isEnabled(context)) {
            if (sbn.key == shownKey) handler.post { hide() }
            return
        }
        handler.post { show(sbn.key, sbn.packageName, answer, decline) }
    }

    internal fun onRemoved(sbn: StatusBarNotification) {
        if (sbn.key == shownKey) handler.post { hide() }
    }

    /** Aramanın bildirimindeki düğme: önce arama stilinin kendi alanı, yoksa yazısına göre. */
    @Suppress("DEPRECATION")
    private fun pendingIntent(n: Notification, extra: String, words: List<String>): PendingIntent? {
        n.extras?.getParcelable<PendingIntent>(extra)?.let { return it }
        return n.actions?.firstOrNull { action ->
            val title = action.title?.toString()?.lowercase(TR).orEmpty()
            words.any { title.contains(it) }
        }?.actionIntent
    }

    private fun show(key: String, callPackage: String, answer: PendingIntent, decline: PendingIntent) {
        val service = QuickCursorService.current() ?: return
        // Telefon uygulaması zaten önde (tam ekran arama ekranı): düğmeleri zaten orada.
        val front = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull().orEmpty()
        if (front == callPackage || front.contains("incallui") || front.contains("dialer")) return
        hide()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val d = service.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16f), 0, dp(16f), 0)
        }
        fun pill(label: String, color: Int, intent: PendingIntent) = TextView(service).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = 32f * d
                setColor(color)
            }
            elevation = 10f * d
            isClickable = true
            setOnClickListener {
                runCatching { intent.send() }
                hide()
            }
        }
        row.addView(
            pill("Reddet", DECLINE_COLOR, decline),
            LinearLayout.LayoutParams(0, dp(64f), 1f).apply { marginEnd = dp(12f) },
        )
        row.addView(
            pill("Cevapla", ANSWER_COLOR, answer),
            LinearLayout.LayoutParams(0, dp(64f), 1f),
        )
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Düğmelerin dışı alttaki uygulamaya geçiyor; klavye ve odak alınmıyor.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM
            // Başparmak hizası: ekranın alt beşte biri.
            y = (service.resources.displayMetrics.heightPixels * 0.18f).toInt()
        }
        runCatching {
            manager.addView(row, params)
            root = row
            shownKey = key
        }
        // Çalan arama en geç bir dakikada biter; bildirim haberi kaçarsa düğmeler kalmasın.
        handler.postDelayed({ if (shownKey == key) hide() }, TIMEOUT_MS)
    }

    private fun hide() {
        val view = root ?: return
        root = null
        shownKey = null
        val service = QuickCursorService.current() ?: return
        runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private val TR = Locale.forLanguageTag("tr")
    private val ANSWER_WORDS = listOf("cevapla", "yanıtla", "answer", "kabul")
    private val DECLINE_WORDS = listOf("reddet", "decline", "reject", "kapat")
    private const val TIMEOUT_MS = 60_000L
    private const val ANSWER_COLOR = 0xFF2E7D32.toInt()
    private const val DECLINE_COLOR = 0xFFD93025.toInt()
}

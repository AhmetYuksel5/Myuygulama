package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gelen aramada başparmak hizasında Cevapla / Reddet.
 *
 * Bir uygulama açıkken arama gelince cevaplama düğmeleri ekranın en
 * üstünde kalıyor; tek elle oraya uzanmak zor. Düğmeler iki yerden açılıyor:
 * aramanın bildirimi (WhatsApp böyle) ve telefonun "çalıyor" durumu (Honor'un
 * kendi telefon uygulaması gelen aramayı standart bildirimle göstermiyor;
 * yalnız bildirime bakınca normal aramalarda düğmeler hiç çıkmıyordu).
 *
 * Basınca sırayla denenen yollar: bildirimin kendi düğmesi, ekrandaki arama
 * penceresinin "Yanıtla / Reddet" düğmesine erişilebilirlikle basmak,
 * Android'in aramayı cevapla / bitir komutu (aramaları yanıtlama izni).
 */
object CallButtons {

    private const val PREFS = "merkez_arama_dugmeleri"
    private const val KEY_ON = "acik"
    private const val KEY_LAST_SEEN = "son_arama_bildirimi"

    private val handler = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var shownKey: String? = null

    // Son çalan aramanın bildirim düğmeleri; telefon durumundan açılan
    // düğmeler de varsa bunları kullanıyor.
    private var answerIntent: PendingIntent? = null
    private var declineIntent: PendingIntent? = null
    private var callPackage: String = ""

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        if (!on) handler.post { hide() }
    }

    /** Android'in cevapla / bitir komutu için izin var mı. */
    fun canControlCalls(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    /** Son görülen arama bildiriminin özeti; tanı için Aramalar sayfasında gösteriliyor. */
    fun lastSeen(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_SEEN, "").orEmpty()

    /** Bildirim dinleyicisinden: yeni ya da güncellenen bildirim. */
    internal fun onPosted(context: Context, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val callLike = n.category == Notification.CATEGORY_CALL || CALL_PACKAGES.any { sbn.packageName.contains(it) }
        if (!callLike) return
        remember(context, sbn, n)
        val answer = pendingIntent(n, "android.answerIntent", ANSWER_WORDS)
        val decline = pendingIntent(n, "android.declineIntent", DECLINE_WORDS)
        if (answer == null || decline == null) {
            // Cevaplama düğmesi yoksa arama gelen arama değil (açılmış ya da giden).
            if (sbn.key == shownKey) handler.post { hide() }
            return
        }
        answerIntent = answer
        declineIntent = decline
        callPackage = sbn.packageName
        if (isEnabled(context)) handler.post { show(sbn.key) }
    }

    internal fun onRemoved(sbn: StatusBarNotification) {
        if (sbn.key == shownKey) handler.post { hide() }
    }

    /** Telefon durumu (AfterCallReceiver'dan): çalınca düğmeler, açılınca ya da bitince kapanıyor. */
    internal fun onPhoneState(context: Context, state: String) {
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> if (isEnabled(context)) {
                // Bildirim biraz sonra gelebiliyor; gelirse onun düğmeleri de kullanılıyor.
                handler.postDelayed({ if (root == null) show(KEY_RINGING) }, 600L)
            }
            else -> handler.post {
                hide()
                answerIntent = null
                declineIntent = null
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun pendingIntent(n: Notification, extra: String, words: List<String>): PendingIntent? {
        n.extras?.getParcelable<PendingIntent>(extra)?.let { return it }
        return n.actions?.firstOrNull { action ->
            val title = action.title?.toString()?.lowercase(TR).orEmpty()
            words.any { title.contains(it) }
        }?.actionIntent
    }

    /** Tanı kaydı: hangi uygulama, hangi tür, hangi düğmeler. */
    private fun remember(context: Context, sbn: StatusBarNotification, n: Notification) {
        val time = SimpleDateFormat("d MMM HH:mm:ss", TR).format(Date())
        val actions = n.actions?.joinToString(", ") { it.title?.toString().orEmpty() }.orEmpty()
        val keys = n.extras?.keySet()?.filter { it.contains("Intent") || it.contains("call", true) }.orEmpty()
        val text = "$time · ${sbn.packageName} · tür=${n.category} · düğmeler=[$actions] · alanlar=$keys"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_SEEN, text).apply()
    }

    private fun show(key: String) {
        val service = QuickCursorService.current() ?: return
        // Telefon uygulaması tam ekran açıksa düğmeleri zaten parmak hizasında.
        if (fullScreenCall(service)) return
        hide()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val d = service.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16f), 0, dp(16f), 0)
        }
        fun pill(label: String, color: Int, onClick: () -> Unit) = TextView(service).apply {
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
                onClick()
                hide()
            }
        }
        row.addView(
            pill("Reddet", DECLINE_COLOR) { decline(service) },
            LinearLayout.LayoutParams(0, dp(64f), 1f).apply { marginEnd = dp(12f) },
        )
        row.addView(
            pill("Cevapla", ANSWER_COLOR) { answer(service) },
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
        // Çalan arama en geç bir dakikada biter; haber kaçarsa düğmeler kalmasın.
        handler.postDelayed({ if (shownKey == key) hide() }, TIMEOUT_MS)
    }

    private fun answer(service: AccessibilityService) {
        if (answerIntent?.let { runCatching { it.send() }.isSuccess } == true) return
        if (clickCallButton(service, ANSWER_WORDS)) return
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.getSystemService(TelecomManager::class.java)?.acceptRingingCall() }
        }
    }

    private fun decline(service: AccessibilityService) {
        if (declineIntent?.let { runCatching { it.send() }.isSuccess } == true) return
        if (clickCallButton(service, DECLINE_WORDS)) return
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.getSystemService(TelecomManager::class.java)?.endCall() }
        }
    }

    /** Ekrandaki arama penceresinde (ya da bildirimde) yazısı uyan düğmeye basar. */
    private fun clickCallButton(service: AccessibilityService, words: List<String>): Boolean {
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
        var visited = 0
        fun find(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 30 || visited > 1500) return null
            visited++
            val label = (node.text ?: node.contentDescription)?.toString()?.lowercase(TR).orEmpty()
            if (label.isNotEmpty() && words.any { label.contains(it) }) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target != null) return target
            }
            for (i in 0 until node.childCount) find(node.getChild(i), depth + 1)?.let { return it }
            return null
        }
        for (root in roots) {
            val target = find(root, 0) ?: continue
            if (runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return true
        }
        return false
    }

    /** Telefon uygulamasının arama ekranı ekranı (neredeyse) kaplıyor mu. */
    private fun fullScreenCall(service: AccessibilityService): Boolean {
        val height = service.resources.displayMetrics.heightPixels
        val rect = Rect()
        return runCatching { service.windows }.getOrNull().orEmpty().any { window ->
            val pkg = runCatching { window.root?.packageName?.toString() }.getOrNull().orEmpty()
            if (CALL_PACKAGES.none { pkg.contains(it) } && pkg != callPackage) return@any false
            window.getBoundsInScreen(rect)
            rect.height() > height * 0.7f
        }
    }

    private fun hide() {
        val view = root ?: return
        root = null
        shownKey = null
        val service = QuickCursorService.current() ?: return
        runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private const val KEY_RINGING = "telefon-caliyor"
    private val TR = Locale.forLanguageTag("tr")
    private val ANSWER_WORDS = listOf("cevapla", "yanıtla", "yanitla", "answer", "kabul")
    private val DECLINE_WORDS = listOf("reddet", "decline", "reject")
    // Telefon uygulamaları: Honor'un kişiler/telefon uygulaması ve Android'in arama ekranı.
    private val CALL_PACKAGES = listOf("incallui", "dialer", "contacts", "telecom", "phone")
    private const val TIMEOUT_MS = 60_000L
    private const val ANSWER_COLOR = 0xFF2E7D32.toInt()
    private const val DECLINE_COLOR = 0xFFD93025.toInt()
}

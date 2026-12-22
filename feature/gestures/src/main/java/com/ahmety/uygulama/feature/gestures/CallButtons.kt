package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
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

    /** Bildirimin başlığı (arayanın adı ya da numarası); düğmelerin üstünde gösteriliyor. */
    private var callerLabel: String? = null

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
        callerLabel = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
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
                restoreRinger(context)
                answerIntent = null
                declineIntent = null
                callerLabel = null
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
        // Telefon uygulaması tam ekran açıksa düğmeleri zaten parmak hizasında;
        // bizimkiler de çıkarsa ekranda iki takım Cevapla/Reddet oluyordu.
        // Kilitliyken gelen arama her zaman tam ekran açılır.
        if (phoneLocked(service) || fullScreenCall(service)) return
        hide()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val d = service.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val p = OverlayStyle.palette(service, hud = true)
        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16f), 0, dp(16f), dp(8f))
            clipToPadding = false
            clipChildren = false
        }
        // Kim arıyor: bildirim söylediyse küçük bir HUD kartında. Düğmeler
        // ekranın altında, arama ekranı üstte; kimin aradığını görmek için
        // yukarı bakmak gerekmesin.
        val caller = callerLabel?.takeIf { it.isNotBlank() }
        if (caller != null) {
            column.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL, caller, maxLines = 1).apply {
                    gravity = Gravity.CENTER
                    val padH = dp(OverlayStyle.Space.MD.toFloat())
                    val padV = dp(OverlayStyle.Space.XS.toFloat())
                    setPadding(padH, padV, padH, padV)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(OverlayStyle.Radius.BUBBLE.toFloat()).toFloat()
                        setColor(p.surface)
                        setStroke(maxOf(1, dp(1f)), p.stroke)
                    }
                    elevation = dp(OverlayStyle.Size.ELEVATION_HUD.toFloat()).toFloat()
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(12f) },
            )
        }
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipToPadding = false
            clipChildren = false
        }
        fun pill(label: String, description: String, tone: OverlayStyle.Tone, icon: Int, onClick: () -> Unit) =
            OverlayStyle.button(service, p, label, tone, icon = icon, heightDp = OverlayStyle.Size.BIG_BUTTON) {
                onClick()
                hide()
            }.apply {
                // Uzaktan okunsun diye büyük; üç düğme yan yana sığsın diye 16.
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                contentDescription = description
                elevation = dp(OverlayStyle.Size.ELEVATION_HUD.toFloat()).toFloat()
                setOnTouchListener(PressScale)
            }
        row.addView(
            pill("Reddet", "Aramayı reddet", OverlayStyle.Tone.DANGER, R.drawable.mz_ic_call_end) { decline(service) },
            LinearLayout.LayoutParams(0, dp(64f), 1f).apply { marginEnd = dp(12f) },
        )
        // Üçüncü, gri: ne cevap ne ret (kullanıcı 2026-12-22: "bir işle ilgileniyorum, reddetmek
        // de istemiyorum; arkada çalmaya devam etsin ama ses ve görüntü olmasın").
        row.addView(
            pill("Sessiz", "Aramayı sessize al", OverlayStyle.Tone.NEUTRAL, R.drawable.mz_ic_bell_off) { silence(service) },
            LinearLayout.LayoutParams(0, dp(64f), 0.8f).apply { marginEnd = dp(12f) },
        )
        row.addView(
            pill("Cevapla", "Aramayı cevapla", OverlayStyle.Tone.CALL, R.drawable.mz_ic_phone) { answer(service) },
            LinearLayout.LayoutParams(0, dp(64f), 1f),
        )
        column.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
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
            manager.addView(column, params)
            root = column
            OverlayStyle.animateIn(column, OverlayStyle.Position.BOTTOM)
            shownKey = key
            QuickCursorService.raise()
        }
        // Çalan arama en geç bir dakikada biter; haber kaçarsa düğmeler kalmasın.
        handler.postDelayed({ if (shownKey == key) hide() }, TIMEOUT_MS)
        watchFullScreen(key)
    }

    /**
     * Arama ekranı çoğu zaman düğmelerimiz çıktıktan sonra tam ekrana
     * büyüyor (üstten inen şerit → tam ekran, ya da ekran kilitleniyor).
     * O an bizimkiler çekilsin; yoksa iki takım düğme üst üste duruyor.
     */
    private fun watchFullScreen(key: String) {
        handler.postDelayed({
            if (shownKey != key) return@postDelayed
            val service = QuickCursorService.current() ?: return@postDelayed
            if (phoneLocked(service) || fullScreenCall(service)) hide() else watchFullScreen(key)
        }, WATCH_MS)
    }

    private fun phoneLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /**
     * Sıra (kullanıcı 2026-12-05: "Yanıtla'ya basınca görüşme açılmıyor"):
     * önce sistemin kendi komutu (arama izni varsa en güvenilir yol), sonra
     * bildirimin düğmesi. Android 14 arka plandan gönderilen bildirim
     * düğmesini sessizce engelliyordu; gönderim "başarılı" görünüp hiçbir şey
     * olmuyor, öbür yollar da denenmiyordu. Artık arka plan izniyle
     * gönderiliyor ve bir saniye sonra telefon hâlâ çalıyorsa ekrandaki
     * düğmeye basılıyor.
     */
    private fun answer(service: AccessibilityService) {
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.getSystemService(TelecomManager::class.java)?.acceptRingingCall() }
        } else {
            answerIntent?.let { sendAllowed(it) }
        }
        handler.postDelayed({
            if (stillRinging(service)) {
                if (!clickCallButton(service, ANSWER_WORDS)) answerIntent?.let { sendAllowed(it) }
            }
        }, 1000L)
    }

    private fun decline(service: AccessibilityService) {
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.getSystemService(TelecomManager::class.java)?.endCall() }
        } else {
            declineIntent?.let { sendAllowed(it) }
        }
        handler.postDelayed({
            if (stillRinging(service)) {
                if (!clickCallButton(service, DECLINE_WORDS)) declineIntent?.let { sendAllowed(it) }
            }
        }, 1000L)
    }

    /**
     * Süren görüşmeyi bitirir (görüşme sırasındaki butondan). İzin varsa telefonun
     * kendi yoluyla, yoksa arama ekranındaki "Sonlandır" düğmesine basılarak.
     */
    internal fun endCall(service: AccessibilityService): Boolean {
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            val ok = runCatching { service.getSystemService(TelecomManager::class.java)?.endCall() == true }.getOrDefault(false)
            if (ok) return true
        }
        return clickCallButton(service, END_WORDS, callScreenOnly = true)
    }

    /** Sessize almadan önceki zil durumu; arama bitince ya da açılınca geri konuyor. */
    private var savedRingerMode: Int? = null

    /** Sessize almak için gereken izin (Rahatsız Etmeyin erişimi) var mı. */
    fun canSilence(context: Context): Boolean =
        runCatching {
            context.getSystemService(android.app.NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
        }.getOrDefault(false)

    /**
     * Arama sürüyor ama zil ve titreşim susuyor, arama ekranı önden çekiliyor. Telefonun
     * zil kipi arama bitince eski hâline dönüyor. İzin yoksa onu veren ayar sayfası açılıyor.
     */
    private fun silence(service: AccessibilityService) {
        val audio = service.getSystemService(android.media.AudioManager::class.java) ?: return
        if (!canSilence(service)) {
            OverlayStyle.toast(service, "Sessize almak için Rahatsız Etmeyin erişimi ver")
            runCatching {
                service.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        if (savedRingerMode == null) savedRingerMode = audio.ringerMode
        runCatching { audio.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT }
        // Bazı telefonlar zil kipine rağmen sesi kısmıyor: akışın kendisi de susturuluyor.
        runCatching { audio.adjustStreamVolume(android.media.AudioManager.STREAM_RING, android.media.AudioManager.ADJUST_MUTE, 0) }
        // Görüntü: tam ekran arama ekranı ana ekrana inip üstte küçük bildirime dönüşüyor.
        runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }
    }

    private fun restoreRinger(context: Context) {
        val mode = savedRingerMode ?: return
        savedRingerMode = null
        val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return
        runCatching { audio.adjustStreamVolume(android.media.AudioManager.STREAM_RING, android.media.AudioManager.ADJUST_UNMUTE, 0) }
        runCatching { audio.ringerMode = mode }
    }

    /** Bildirim düğmesini arka plandan etkinlik açma izniyle gönderir. */
    private fun sendAllowed(intent: PendingIntent): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            val options = android.app.ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
            intent.send(null, 0, null, null, null, null, options)
        } else {
            intent.send()
        }
    }.isSuccess

    /** Zil hâlâ çalıyor mu: ses düzeni zil kipindeyse arama yanıtlanmadı. */
    private fun stillRinging(service: AccessibilityService): Boolean =
        service.getSystemService(android.media.AudioManager::class.java)?.mode ==
            android.media.AudioManager.MODE_RINGTONE

    /** Ekrandaki arama penceresinde (ya da bildirimde) yazısı uyan düğmeye basar. */
    private fun clickCallButton(service: AccessibilityService, words: List<String>, callScreenOnly: Boolean = false): Boolean {
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
            // Görüşme sürerken başka bir uygulama öndeyse onun düğmelerine basılmasın.
            .filter { r -> !callScreenOnly || CALL_PACKAGES.any { r.packageName?.toString().orEmpty().contains(it) } }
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
    // "Kapat" ya da yalnız "bitir" yok: arama ekranında "Mikrofonu kapat" gibi düğmeler de var.
    private val END_WORDS = listOf("sonlandır", "aramayı bitir", "görüşmeyi bitir", "end call", "hang up")
    // Telefon uygulamaları: Honor'un kişiler/telefon uygulaması ve Android'in arama ekranı.
    private val CALL_PACKAGES = listOf("incallui", "dialer", "contacts", "telecom", "phone")
    private const val TIMEOUT_MS = 60_000L
    private const val WATCH_MS = 400L

    /**
     * Basılıyken düğme %97'ye iner: büyük hapta dalga tek başına zor
     * seçiliyordu, basıldığı eldeki his ile de anlaşılsın. Dokunuşu
     * tüketmez, tıklama yine düğmeye gider.
     */
    private object PressScale : View.OnTouchListener {
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val animate = OverlayStyle.animationScale(v.context) > 0f
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (animate) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    if (animate) v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
            }
            return false
        }
    }
}

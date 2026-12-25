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
import android.os.SystemClock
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
    private const val KEY_BACKDROP = "zemin"
    private const val KEY_LAST_SEEN = "son_arama_bildirimi"
    private const val KEY_SAVED_RINGER = "onceki_zil_kipi"

    private val handler = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var shownKey: String? = null

    // Son çalan aramanın bildirim düğmeleri; telefon durumundan açılan
    // düğmeler de varsa bunları kullanıyor.
    private var answerIntent: PendingIntent? = null
    private var declineIntent: PendingIntent? = null
    private var callPackage: String = ""

    /** [answerIntent] ve arkadaşlarının geldiği bildirim; o kalkınca hepsi siliniyor. */
    private var callKey: String? = null

    /** Bildirimin başlığı (arayanın adı ya da numarası); düğmelerin üstünde gösteriliyor. */
    private var callerLabel: String? = null
    private var callerBox: LinearLayout? = null
    private var callerName: android.widget.TextView? = null
    private var callerNumberView: android.widget.TextView? = null

    /** Çalan telefon aramasının numarası ve rehberdeki adı; WhatsApp aramasında boş. */
    private var ringNumber: String? = null
    private var ringName: String? = null

    /**
     * Üstteki arama bildirimi (kullanıcı 2026-12-23: "yukarıyı gizlerse aşağıda isim gözüksün,
     * gizleyemezsek hem aşağıda hem yukarıda gözükmesin"). Arama boyunca sayılıyor; düğmeler
     * tazelenince sıfırlanırsa kaydırma baştan başlardı.
     */
    private var topSwipes = 0
    private var topQuietTicks = 0
    private var callerShown = false

    /** Telefonun son durumu ve çalan aramanın süren bir görüşmenin üstüne gelip gelmediği. */
    private var lastState: String? = null
    private var overCall = false

    /**
     * Düğmelerden birine basılan an. Çalan aramanın bildirimi tazelenince düğmeler geri
     * gelmesin diye; arama bitince sıfırlanıyor, haber kaçarsa bir dakika sonra geçersiz.
     */
    private var handledAt = 0L

    // Adlı işler: arama bitince ya da düğmeler kapanınca iptal edilebilsin. Önceki aramanın
    // bir dakikalık süresi, arkasından gelen aramanın düğmelerini erken kapatıyordu.
    private val ringRunnable = Runnable { if (root == null) show(KEY_RINGING) }
    private val timeoutRunnable = Runnable { hide() }
    private val watchRunnable = Runnable { watchFullScreen() }

    /**
     * Üç düğmenin arkasındaki zemin (kullanıcı 2026-12-22: "saf butonlar ortada tuhaf
     * kaçıyor; sisli beyaz bulut ya da siyah kısım gibi, seçenekli olsun").
     */
    enum class Backdrop(val key: String, val label: String) {
        NONE("yok", "Yok"),
        MIST("sis", "Sisli"),
        DARK("koyu", "Koyu"),
        GLASS("cam", "Cam"),
    }

    fun backdrop(context: Context): Backdrop {
        val key = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BACKDROP, null)
        return Backdrop.entries.firstOrNull { it.key == key } ?: Backdrop.NONE
    }

    fun setBackdrop(context: Context, b: Backdrop) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BACKDROP, b.key).apply()

    /** Zeminin renkleri: dolgu, kenar çizgisi (0 = yok). Ayarlardaki önizleme de bunları kullanıyor. */
    fun backdropColors(b: Backdrop): Pair<Int, Int> = when (b) {
        Backdrop.NONE -> 0 to 0
        Backdrop.MIST -> 0xC8F4F5F7.toInt() to 0x66FFFFFF
        Backdrop.DARK -> 0xF0121212.toInt() to 0
        Backdrop.GLASS -> 0x99202124.toInt() to 0x59FFFFFF
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        if (!on) {
            handler.removeCallbacks(ringRunnable)
            handler.post { hide() }
        }
    }

    /** Android'in cevapla / bitir komutu için izin var mı. */
    fun canControlCalls(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    /** Son görülen arama bildiriminin özeti; tanı için Aramalar sayfasında gösteriliyor. */
    fun lastSeen(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_SEEN, "").orEmpty()

    /** Bildirim dinleyicisinden: yeni ya da güncellenen bildirim. */
    internal fun onPosted(context: Context, sbn: StatusBarNotification) {
        recoverRinger(context)
        val n = sbn.notification ?: return
        val callLike = n.category == Notification.CATEGORY_CALL || CALL_PACKAGES.any { sbn.packageName.contains(it) }
        if (!callLike) return
        remember(context, sbn, n)
        val answer = pendingIntent(n, "android.answerIntent", ANSWER_WORDS)
        val decline = pendingIntent(n, "android.declineIntent", DECLINE_WORDS)
        if (answer == null || decline == null) {
            // Cevaplama düğmesi yoksa arama gelen arama değil (açılmış ya da giden).
            callOver(sbn.key)
            return
        }
        // Başka bir arama: öncekinde düğmeye basılmış olması bunu ilgilendirmiyor. Telefonun
        // bildirimi "çalıyor" haberinden sonra gelebiliyor, o aynı arama.
        val samePhoneCall = lastState == TelephonyManager.EXTRA_STATE_RINGING && isPhoneApp(sbn.packageName)
        if (sbn.key == silencedKey) {
            // Sessize alınan arama hâlâ çalıyor (bildirimi kaldırılıp yeniden geldi): zil şimdi açılmasın.
            handler.removeCallbacks(restoreCheck)
            handler.postDelayed(restoreCheck, TIMEOUT_MS)
        } else if (sbn.key != callKey && !samePhoneCall) {
            handledAt = 0L
            resetTop()
        }
        callKey = sbn.key
        answerIntent = answer
        declineIntent = decline
        callPackage = sbn.packageName
        callerLabel = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        if (!isEnabled(context)) return
        handler.post {
            // Aynı arama tazelendi (ad, fotoğraf): düğmeler yeniden kurulursa başlamış dokunuş kayboluyor.
            if (root != null && shownKey == sbn.key) {
                fillCaller()
            } else {
                show(sbn.key)
            }
        }
    }

    internal fun onRemoved(sbn: StatusBarNotification) = callOver(sbn.key)

    /** [key] bildirimindeki arama artık çalmıyor. */
    private fun callOver(key: String) {
        // Üstteki kart kaldırılınca telefonun bildirimi de düşebiliyor; telefon hâlâ çalıyor.
        // Biten aramayı telefon durumu ayrıca haber veriyor.
        if (lastState == TelephonyManager.EXTRA_STATE_RINGING && key == callKey && isPhoneApp(callPackage)) return
        if (key == shownKey) handler.post { hide() }
        if (key == callKey) {
            // Önce düğmeler kapanıyor: o an basılıyorsa bildirimin düğmesi hâlâ elde olsun. Bildirim
            // hemen aynı kimlikle yeniden geldiyse bilgiler artık yenisinin, silinmiyor.
            val ended = answerIntent
            handler.post {
                if (key == callKey && answerIntent === ended) clearCall()
                if (silencedKey == null) handledAt = 0L
            }
        }
        if (key == silencedKey) {
            handler.removeCallbacks(restoreCheck)
            handler.postDelayed(restoreCheck, 3_000L)
        }
    }

    /** Biten aramanın bilgisi silinir; yoksa sonraki aramada onun adı ve düğmeleri kullanılıyordu. */
    private fun clearCall() {
        callKey = null
        answerIntent = null
        declineIntent = null
        callPackage = ""
        callerLabel = null
        resetTop()
    }

    private fun resetTop() {
        topSwipes = 0
        topQuietTicks = 0
        callerShown = false
    }

    /** Telefon durumu (AfterCallReceiver'dan): çalınca düğmeler, açılınca ya da bitince kapanıyor. */
    internal fun onPhoneState(context: Context, state: String, number: String? = null) {
        recoverRinger(context)
        val previous = lastState
        lastState = state
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                if (previous != state) {
                    overCall = previous == TelephonyManager.EXTRA_STATE_OFFHOOK
                    handledAt = 0L
                    ringNumber = null
                    ringName = null
                    resetTop()
                }
                // Numara ayrı bir yayınla geliyor; numarasız yayın gelen numarayı silmesin.
                if (!number.isNullOrBlank() && number != ringNumber) {
                    ringNumber = number
                    findName(context.applicationContext ?: context, number)
                }
                if (isEnabled(context)) {
                    // Bildirim biraz sonra gelebiliyor; gelirse onun düğmeleri de kullanılıyor.
                    handler.removeCallbacks(ringRunnable)
                    handler.postDelayed(ringRunnable, 600L)
                }
            }
            else -> {
                handler.removeCallbacks(ringRunnable)
                handler.post {
                    hide()
                    restoreRinger(context)
                    clearCall()
                    ringNumber = null
                    ringName = null
                    overCall = false
                    handledAt = 0L
                }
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
        // Bu aramada zaten bir düğmeye basıldı (ör. sessize alındı).
        if (handledAt != 0L && SystemClock.elapsedRealtime() - handledAt < TIMEOUT_MS) return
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
        val look = backdrop(service)
        val (fill, line) = backdropColors(look)
        // Ad ve düğmeler tek zeminin üstünde; zemin yoksa adın kendi küçük kartı var.
        val panel = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipToPadding = false
            clipChildren = false
            if (look != Backdrop.NONE) {
                background = GradientDrawable().apply {
                    cornerRadius = dp(52f).toFloat()
                    setColor(fill)
                    if (line != 0) setStroke(maxOf(1, dp(1f)), line)
                }
                elevation = dp(6f).toFloat()
                setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
            }
        }
        val onLook = when (look) {
            Backdrop.NONE -> p.onSurface
            Backdrop.MIST -> 0xFF1B1D21.toInt()
            Backdrop.DARK, Backdrop.GLASS -> 0xFFFFFFFF.toInt()
        }
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val nameWidth = dp(248f)
        val name = OverlayStyle.text(service, p, OverlayStyle.TextRole.TITLE, "", color = onLook, maxLines = 1).apply {
            gravity = Gravity.CENTER
            maxWidth = nameWidth
        }
        val number = OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL, "", color = onLook, maxLines = 1).apply {
            gravity = Gravity.CENTER
            maxWidth = nameWidth
            alpha = 0.8f
        }
        val box = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            addView(name, LinearLayout.LayoutParams(wrap, wrap))
            addView(number, LinearLayout.LayoutParams(wrap, wrap))
            if (look == Backdrop.NONE) {
                val padH = dp(OverlayStyle.Space.MD.toFloat())
                val padV = dp(OverlayStyle.Space.XS.toFloat())
                setPadding(padH, padV, padH, padV)
                background = GradientDrawable().apply {
                    cornerRadius = dp(p.bubbleRadius.toFloat()).toFloat()
                    setColor(p.surface)
                    setStroke(maxOf(1, dp(1f)), p.stroke)
                }
                elevation = dp(OverlayStyle.Size.ELEVATION_HUD.toFloat()).toFloat()
            }
        }
        callerBox = box
        callerName = name
        callerNumberView = number
        fillCaller()
        panel.addView(box, LinearLayout.LayoutParams(wrap, wrap).apply { bottomMargin = dp(12f) })
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipToPadding = false
            clipChildren = false
        }
        // Yazısız, yuvarlak, telefonun kendi arama düğmeleri gibi (kullanıcı 2026-12-22: üç hap
        // yan yana sığmıyor, yazılar "Redd et", "Ceva pla" diye kırılıyordu). Ad ekran okuyucu
        // ve basılı tutunca çıkan yazı için duruyor.
        fun round(description: String, fill: Int, icon: Int, onClick: () -> Unit) =
            android.widget.ImageView(service).apply {
                setImageResource(icon)
                imageTintList = android.content.res.ColorStateList.valueOf(com.ahmety.uygulama.core.designsystem.MerkezTokens.Fixed.ON_FILL)
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                val pad = dp(20f)
                setPadding(pad, pad, pad, pad)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(fill)
                }
                contentDescription = description
                tooltipText = description
                elevation = dp(OverlayStyle.Size.ELEVATION_HUD.toFloat()).toFloat()
                isClickable = true
                setOnClickListener {
                    handledAt = SystemClock.elapsedRealtime()
                    onClick()
                    hide()
                }
                setOnTouchListener(PressScale)
            }
        val size = dp(68f)
        val gap = dp(36f)
        row.addView(
            round("Aramayı reddet", com.ahmety.uygulama.core.designsystem.MerkezTokens.Fixed.DANGER, R.drawable.mz_ic_call_end) { decline(service) },
            LinearLayout.LayoutParams(size, size).apply { marginEnd = gap },
        )
        // Ortada gri: ne cevap ne ret (kullanıcı 2026-12-22: "arkada çalmaya devam etsin ama
        // ses ve görüntü olmasın").
        row.addView(
            round("Aramayı sessize al", SILENCE_GRAY, R.drawable.mz_ic_bell_off) { silence(service) },
            LinearLayout.LayoutParams(size, size).apply { marginEnd = gap },
        )
        // Hoparlör ayrı bir büyük düğme değil, cevaplanın köşesinde küçük rozet (kullanıcı 2026-12-25:
        // "hoparlörlü açma da olsun ama her taraf dolu olmasın"). Dokunma alanı görünenden büyük.
        val green = com.ahmety.uygulama.core.designsystem.MerkezTokens.Fixed.CALL
        val badge = round("Hoparlörle cevapla", 0xFFFFFFFF.toInt(), R.drawable.mz_ic_speaker) {
            answer(service)
            speakerOn(service)
        }.apply {
            imageTintList = android.content.res.ColorStateList.valueOf(green)
            val out = dp(7f)
            background = android.graphics.drawable.InsetDrawable(background, out)
            val pad = out + dp(6f)
            setPadding(pad, pad, pad, pad)
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) =
                    outline.setOval(out, out, view.width - out, view.height - out)
            }
        }
        val badgeSize = dp(44f)
        val over = dp(14f)
        val corner = android.widget.FrameLayout(service).apply {
            clipToPadding = false
            clipChildren = false
            addView(
                round("Aramayı cevapla", green, R.drawable.mz_ic_phone) { answer(service) },
                android.widget.FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.START),
            )
            addView(badge, android.widget.FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.TOP or Gravity.END))
        }
        // Kutu rozet kadar taşıyor, eksi pay onu satırın ölçüsünden düşüyor: öbür düğmeler kaymıyor
        // ve rozetin taşan kısmı da dokunuluyor.
        row.addView(
            corner,
            LinearLayout.LayoutParams(size + over, size + over).apply {
                gravity = Gravity.BOTTOM
                topMargin = -over
                marginEnd = -over
            },
        )
        panel.addView(row, LinearLayout.LayoutParams(wrap, wrap))
        column.addView(panel, LinearLayout.LayoutParams(wrap, wrap))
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
        handler.postDelayed(timeoutRunnable, TIMEOUT_MS)
        handler.postDelayed(watchRunnable, WATCH_MS)
    }

    /**
     * Arama ekranı çoğu zaman düğmelerimiz çıktıktan sonra tam ekrana
     * büyüyor (üstten inen şerit → tam ekran, ya da ekran kilitleniyor).
     * O an bizimkiler çekilsin; yoksa iki takım düğme üst üste duruyor.
     */
    private fun watchFullScreen() {
        if (root == null) return
        val service = QuickCursorService.current() ?: return
        if (phoneLocked(service) || fullScreenCall(service)) {
            hide()
            return
        }
        tidyTop(service)
        handler.postDelayed(watchRunnable, WATCH_MS)
    }

    private fun tidyTop(service: AccessibilityService) {
        val card = topCard(service, callerLabel ?: ringName)
        when (CallerCard.topStep(card != null, topSwipes, topQuietTicks)) {
            CallerCard.TopStep.SWIPE -> {
                topSwipes++
                topQuietTicks = 0
                callerShown = false
                card?.let { swipeUp(service, it) }
            }
            CallerCard.TopStep.SHOW_NAME -> callerShown = true
            CallerCard.TopStep.HIDE_NAME -> callerShown = false
            CallerCard.TopStep.WAIT -> topQuietTicks++
        }
        fillCaller()
    }

    /** Aşağıdaki ad ve numara; yalnız üstteki kart gidince görünüyor. */
    private fun fillCaller() {
        val box = callerBox ?: return
        val phoneCall = lastState == TelephonyManager.EXTRA_STATE_RINGING &&
            (callPackage.isEmpty() || isPhoneApp(callPackage))
        val (name, number) = CallerCard.callerLines(callerLabel, ringName.takeIf { phoneCall }, ringNumber.takeIf { phoneCall })
        callerName?.text = name
        callerNumberView?.text = number
        callerNumberView?.visibility = if (number.isEmpty()) View.GONE else View.VISIBLE
        val show = callerShown && name.isNotEmpty()
        if (show && box.visibility != View.VISIBLE && OverlayStyle.animationScale(box.context) > 0f) {
            box.alpha = 0f
            box.animate().alpha(1f).setDuration(160L).start()
        }
        box.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun findName(context: Context, number: String) {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        Thread {
            val uri = android.net.Uri.withAppendedPath(
                android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(number),
            )
            val found = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: return@Thread
            handler.post {
                if (ringNumber == number) {
                    ringName = found
                    fillCaller()
                }
            }
        }.start()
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
        val intent = answerIntent
        if (isInternetCall(service)) {
            throughNotification(service, intent, ANSWER_WORDS)
            return
        }
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.getSystemService(TelecomManager::class.java)?.acceptRingingCall() }
        } else {
            intent?.let { sendAllowed(it) }
        }
        handler.postDelayed({
            if (stillRinging(service)) {
                if (!clickCallButton(service, ANSWER_WORDS)) intent?.let { sendAllowed(it) }
            }
        }, 1000L)
    }

    /**
     * Cevaplanınca hoparlörü açar. Yeni Android'de sesin yolunu yalnız telefon uygulaması
     * değiştirebiliyor; önce sistem komutu deneniyor, ses hoparlöre geçmediyse arama ekranı
     * açılıp oradaki "Hoparlör"e basılıyor.
     */
    private fun speakerOn(service: AccessibilityService) {
        val internet = isInternetCall(service)
        val pkg = callPackage
        val inCall: (String) -> Boolean = { if (internet) it == pkg else isPhoneApp(it) }
        var asked = false
        fun attempt(left: Int) {
            if (left <= 0) {
                OverlayStyle.toast(service, "Hoparlör açılamadı")
                return
            }
            val mode = audioMode(service)
            val talking = mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION
            if (!talking) {
                // Daha bağlanmadı ya da arama hiç açılmadı.
                if (left > 1) handler.postDelayed({ attempt(left - 1) }, SPEAKER_STEP_MS)
                return
            }
            if (speakerActive(service)) {
                if (asked) releaseSpeakerAfterCall(service)
                return
            }
            if (!asked) {
                asked = true
                setSpeaker(service, true)
                handler.postDelayed({ attempt(left - 1) }, SPEAKER_STEP_MS)
                return
            }
            // İşe yaramayan istek geri alınıyor: ortada kalırsa sonraki görüşme de hoparlörle açılabilir.
            setSpeaker(service, false)
            if (clickCallButton(service, SPEAKER_WORDS, inCall)) return
            if (!internet) {
                @Suppress("MissingPermission")
                runCatching { service.getSystemService(TelecomManager::class.java)?.showInCallScreen(false) }
            }
            handler.postDelayed({ attempt(left - 1) }, SPEAKER_STEP_MS)
        }
        handler.postDelayed({ attempt(16) }, SPEAKER_STEP_MS)
    }

    @Suppress("DEPRECATION")
    private fun setSpeaker(context: Context, on: Boolean) {
        runCatching { context.getSystemService(android.media.AudioManager::class.java)?.isSpeakerphoneOn = on }
    }

    /** Hoparlör isteği yalnız bu görüşme için; görüşme bitince geri alınıyor. */
    private fun releaseSpeakerAfterCall(context: Context) {
        handler.postDelayed({
            val mode = audioMode(context)
            if (mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION) {
                releaseSpeakerAfterCall(context)
            } else {
                setSpeaker(context, false)
            }
        }, 3_000L)
    }

    @Suppress("DEPRECATION")
    private fun speakerActive(context: Context): Boolean = runCatching {
        val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= 31) {
            audio.communicationDevice?.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else {
            audio.isSpeakerphoneOn
        }
    }.getOrDefault(false)

    private fun decline(service: AccessibilityService) {
        val intent = declineIntent
        if (isInternetCall(service)) {
            throughNotification(service, intent, DECLINE_WORDS)
            return
        }
        // Bir görüşme sürerken telefonun "bitir" komutu çalan aramayı değil o görüşmeyi
        // kapatıyor: ikinci arayanı reddederken konuşulan müşterinin yüzüne kapanırdı.
        if (overCall || audioMode(service) == android.media.AudioManager.MODE_IN_CALL) {
            if (!clickCallButton(service, DECLINE_WORDS, ::isCallWindow) && (intent == null || !sendAllowed(intent))) {
                OverlayStyle.toast(service, "Arama reddedilemedi")
            }
            return
        }
        if (canControlCalls(service)) {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.getSystemService(TelecomManager::class.java)?.endCall() }
        } else {
            intent?.let { sendAllowed(it) }
        }
        handler.postDelayed({
            if (stillRinging(service)) {
                if (!clickCallButton(service, DECLINE_WORDS)) intent?.let { sendAllowed(it) }
            }
        }, 1000L)
    }

    /** Çalan, telefon hattından değil WhatsApp gibi bir uygulamadan gelen arama mı. */
    private fun isInternetCall(context: Context): Boolean =
        shownKey != KEY_RINGING && callPackage.isNotEmpty() && !isPhoneApp(callPackage) &&
            // Telefonun arama uygulaması başka bir şey seçilmiş olabilir (Truecaller gibi).
            runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull() != callPackage

    /**
     * İnternet araması bildirimin kendi düğmesiyle cevaplanıyor ya da reddediliyor. Telefonun
     * komutları bu aramaları görmüyor; "bitir" o sırada süren normal görüşmeyi kapatırdı.
     * Android gönderimi sessizce engelleyebildiği için bir saniye sonra bildirim hâlâ
     * çalıyor diyorsa ekrandaki düğmeye basılıyor.
     */
    private fun throughNotification(service: AccessibilityService, intent: PendingIntent?, words: List<String>) {
        val key = callKey
        if (intent == null || !sendAllowed(intent)) {
            clickCallButton(service, words, ::isCallWindow)
            return
        }
        handler.postDelayed({
            if (key != null && callKey == key) clickCallButton(service, words, ::isCallWindow)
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
        // Başka bir uygulama öndeyse onun düğmelerine basılmasın.
        return clickCallButton(service, END_WORDS, ::isPhoneApp)
    }

    /** Sessize alınan aramanın bildirimi ve sessize alma anı. */
    private var silencedKey: String? = null
    private var silencedAt = 0L
    private var app: Context? = null
    private var ringerRecovered = false

    /**
     * Zili geri koyan yedek yol. WhatsApp aramasında telefonun durumu değişmiyor, zili geri
     * koyacak haber gelmiyordu; telefon sonraki aramalarda da sessiz kalıyordu. Hâlâ
     * çalıyorsa birkaç saniye sonra yeniden bakılıyor.
     */
    private val restoreCheck: Runnable = Runnable { checkRinger() }

    private fun checkRinger() {
        val context = app ?: return
        val ringing = lastState == TelephonyManager.EXTRA_STATE_RINGING ||
            audioMode(context) == android.media.AudioManager.MODE_RINGTONE
        if (ringing && SystemClock.elapsedRealtime() - silencedAt < SILENCE_MAX_MS) {
            handler.removeCallbacks(restoreCheck)
            handler.postDelayed(restoreCheck, 3_000L)
            return
        }
        handledAt = 0L
        restoreRinger(context)
    }

    /** Uygulama sessize alınmış arama sırasında kapanıp açıldıysa zil yine geri konuyor. */
    private fun recoverRinger(context: Context) {
        if (ringerRecovered) return
        ringerRecovered = true
        if (!ringerPrefs(context).contains(KEY_SAVED_RINGER)) return
        app = context.applicationContext
        silencedAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(restoreCheck)
        handler.postDelayed(restoreCheck, 3_000L)
    }

    private fun ringerPrefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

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
            // Sessize alınmadı; ayardan dönünce düğmeler yine çıkabilsin.
            handledAt = 0L
            OverlayStyle.toast(service, "Sessize almak için Rahatsız Etmeyin erişimi ver")
            runCatching {
                service.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        lastCaller = callerLabel ?: ringName
        // Dosyada duruyor: uygulama o sırada yeniden başlarsa eski zil kipi unutulmasın.
        if (!ringerPrefs(service).contains(KEY_SAVED_RINGER)) {
            ringerPrefs(service).edit().putInt(KEY_SAVED_RINGER, audio.ringerMode).apply()
        }
        app = service.applicationContext
        ringerRecovered = true
        silencedKey = callKey ?: shownKey
        silencedAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(restoreCheck)
        handler.postDelayed(restoreCheck, TIMEOUT_MS)
        runCatching { audio.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT }
        // Bazı telefonlar zil kipine rağmen sesi kısmıyor: akışın kendisi de susturuluyor.
        runCatching { audio.adjustStreamVolume(android.media.AudioManager.STREAM_RING, android.media.AudioManager.ADJUST_MUTE, 0) }
        // Görüntü: tam ekran arama ekranı varsa ana ekrana iniyor, sonra üstteki arama
        // bildirimi yukarı kaydırılıp durum çubuğuna kaldırılıyor (kullanıcı 2026-12-22:
        // "sessize al dediğimde yukarıdaki butonlar da kaybolsun"). Arama bildirim panelinde
        // durmaya devam ediyor, oradan yine cevaplanabiliyor.
        if (fullScreenCall(service)) runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }
        handler.postDelayed({ swipeAwayHeadsUp(service) }, 450L)
    }

    /** Üstteki gelen arama bildirimini yukarı kaydırıp ekrandan kaldırır. */
    private fun swipeAwayHeadsUp(service: AccessibilityService) {
        topCard(service, lastCaller)?.let { swipeUp(service, it) }
    }

    /** Üstte duran gelen arama kartının yeri; görünmüyorsa null. */
    private fun topCard(service: AccessibilityService, caller: String?): Rect? {
        val words = CallerCard.INCOMING_WORDS + listOfNotNull(caller?.lowercase(TR)?.takeIf { it.isNotBlank() })
        val screenH = service.resources.displayMetrics.heightPixels
        val r = Rect()
        return runCatching { service.windows }.getOrNull().orEmpty().firstNotNullOfOrNull { window ->
            val root = runCatching { window.root }.getOrNull() ?: return@firstNotNullOfOrNull null
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg == service.packageName) return@firstNotNullOfOrNull null
            if (pkg != "com.android.systemui" && CALL_PACKAGES.none { pkg.contains(it) }) return@firstNotNullOfOrNull null
            // Kartta ad da "gelen arama" da yazmayabiliyor; cevapla ile reddet yan yanaysa o da arama.
            val node = findText(root, words, 0)
                ?: findText(root, ANSWER_WORDS, 0)?.takeIf { findText(root, DECLINE_WORDS, 0) != null }
                ?: return@firstNotNullOfOrNull null
            // Bildirimin kartı: yazının birkaç üstündeki, ekranın üst yarısında kalan en geniş kutu.
            var card: AccessibilityNodeInfo = node
            var up: AccessibilityNodeInfo? = node.parent
            var hops = 0
            while (up != null && hops < 6) {
                up.getBoundsInScreen(r)
                if (r.height() > screenH * 0.35f) break
                card = up
                up = up.parent
                hops++
            }
            // Durum çubuğundaki küçük arama simgesi kart değil.
            Rect().also { card.getBoundsInScreen(it) }
                .takeIf { it.height() > dp(service, 40f) && it.top < screenH / 2 && it.bottom > 0 }
        }
    }

    private fun swipeUp(service: AccessibilityService, target: Rect) {
        val x = target.exactCenterX()
        val path = android.graphics.Path().apply {
            moveTo(x, target.exactCenterY())
            lineTo(x, (target.top - dp(service, 120f)).coerceAtLeast(0).toFloat())
        }
        runCatching {
            service.dispatchGesture(
                android.accessibilityservice.GestureDescription.Builder()
                    .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 180L))
                    .build(),
                null,
                null,
            )
        }
    }

    private fun findText(node: AccessibilityNodeInfo?, words: List<String>, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > 25 || !node.isVisibleToUser) return null
        val label = (node.text ?: node.contentDescription)?.toString()?.lowercase(TR).orEmpty()
        if (label.isNotEmpty() && words.any { label.contains(it) }) return node
        for (i in 0 until node.childCount) findText(runCatching { node.getChild(i) }.getOrNull(), words, depth + 1)?.let { return it }
        return null
    }

    private fun dp(context: Context, v: Float): Int = (v * context.resources.displayMetrics.density).toInt()

    /** Sessize alınan aramanın arayanı; düğmeler kapanınca [callerLabel] silinse de bildirimi bulmak için. */
    private var lastCaller: String? = null

    private const val SILENCE_GRAY = 0xFF5F6368.toInt()

    private fun restoreRinger(context: Context) {
        handler.removeCallbacks(restoreCheck)
        silencedKey = null
        val mode = ringerPrefs(context).getInt(KEY_SAVED_RINGER, -1)
        if (mode < 0) return
        ringerPrefs(context).edit().remove(KEY_SAVED_RINGER).apply()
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
        audioMode(service) == android.media.AudioManager.MODE_RINGTONE

    private fun audioMode(context: Context): Int? =
        runCatching { context.getSystemService(android.media.AudioManager::class.java)?.mode }.getOrNull()

    private fun isPhoneApp(pkg: String): Boolean = CALL_PACKAGES.any { pkg.contains(it) }

    /** Aramanın görünebileceği pencere: telefon, arayan uygulama ya da bildirim. */
    private fun isCallWindow(pkg: String): Boolean =
        isPhoneApp(pkg) || pkg.contains("systemui") || (callPackage.isNotEmpty() && pkg == callPackage)

    /** Telefon uygulamasının açık pencerelerinde yazanlar; görüşülen numarayı bulmak için. */
    internal fun callScreenText(service: AccessibilityService): String {
        val out = StringBuilder()
        var visited = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40 || visited > 1500 || !node.isVisibleToUser) return
            visited++
            node.text?.let { out.append(it).append('\n') }
            node.contentDescription?.let { out.append(it).append('\n') }
            for (i in 0 until node.childCount) walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
        }
        runCatching { service.windows }.getOrNull().orEmpty()
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { isPhoneApp(it.packageName?.toString().orEmpty()) }
            .forEach { walk(it, 0) }
        return out.toString()
    }

    /** Ekrandaki arama penceresinde (ya da bildirimde) yazısı uyan düğmeye basar. */
    private fun clickCallButton(
        service: AccessibilityService,
        words: List<String>,
        inPackage: (String) -> Boolean = { true },
    ): Boolean {
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
            .filter { inPackage(it.packageName?.toString().orEmpty()) }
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
            val root = runCatching { window.root }.getOrNull() ?: return@any false
            val pkg = root.packageName?.toString().orEmpty()
            if (!isPhoneApp(pkg) && pkg != callPackage) return@any false
            window.getBoundsInScreen(rect)
            if (rect.height() <= height * 0.7f) return@any false
            // Açık bir WhatsApp sohbeti ya da rehber de bu boyda; arama ekranı sanılınca düğmeler
            // hiç çıkmıyordu. Yalnız arama ekranı olan uygulamalarda boy yetiyor.
            CALL_SCREENS.any { pkg.contains(it) } || (ANSWER_WORDS + DECLINE_WORDS).any { word ->
                runCatching { root.findAccessibilityNodeInfosByText(word) }.getOrNull().orEmpty()
                    .any { n -> listOf(n.text, n.contentDescription).any { (it?.length ?: 0) in 1..40 } }
            }
        }
    }

    private fun hide() {
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(watchRunnable)
        val view = root ?: return
        root = null
        callerBox = null
        callerName = null
        callerNumberView = null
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
    private val SPEAKER_WORDS = listOf("hoparlör", "hoparlor", "speaker")
    private const val SPEAKER_STEP_MS = 500L
    // Telefon uygulamaları: Honor'un kişiler/telefon uygulaması ve Android'in arama ekranı.
    private val CALL_PACKAGES = listOf("incallui", "dialer", "contacts", "telecom", "phone")
    // Bunların penceresi hep arama ekranı; ötekilerin rehberi, sohbeti de var.
    private val CALL_SCREENS = listOf("incallui", "telecom")
    private const val TIMEOUT_MS = 60_000L

    /** Hiçbir arama bu kadar çalmıyor; "çalıyor" haberi takılı kalsa da zil geri konuyor. */
    private const val SILENCE_MAX_MS = 5 * 60_000L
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

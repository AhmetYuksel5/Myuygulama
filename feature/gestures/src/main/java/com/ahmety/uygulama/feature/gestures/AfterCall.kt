package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.CountdownBar
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * Görüşme bitince üstte küçük kart: WhatsApp'tan yaz, SMS gönder, geri ara.
 *
 * My Asistan'ın görüşme sonu kartından alındı, sade hâliyle: yalnız bu üç
 * iş. Kayıtlı olmayan bir numaraya WhatsApp'tan yazmak için numarayı
 * kaydetmek gerekmiyor. Kart ekranın üstünde ya da altında, küçük; kendi kendine kapanıyor
 * (süre ayarlanabilir), dokununca sayaç duruyor. Numara arama kaydından
 * okunuyor; bunun için arama kaydı ve telefon durumu izni gerekiyor.
 */
object AfterCall {

    private const val PREFS = "merkez_arama_sonu"
    private const val KEY_ON = "acik"
    private const val KEY_SECONDS = "sure"
    private const val KEY_BOTTOM = "altta"
    private const val KEY_LAST_STATE = "son_durum"
    private const val KEY_LIVE_NUMBER = "gorusme_numarasi"
    private const val KEY_HELD_NUMBER = "bekletilen_numara"
    private const val KEY_LOG_BEFORE = "onceki_son_arama"

    /** Seçilebilen süreler, saniye; 0 = kapanmasın. */
    // 0 = elle kapanır (kullanıcı 2026-12-15: "3 5 saniye ve elle kapat").
    val DURATIONS = listOf(3, 5, 0)

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var rootCard: View? = null

    /** Arama kaydı arka planda okunuyor; ana iş parçacığı imleci ve şeritleri çiziyor. */
    private val worker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }

    /** Yeni arama başlayınca artıyor; önceki aramanın bekleyen kartı böyle iptal oluyor. */
    @Volatile
    private var round = 0

    /** Konuşurken arayan ikinci kişinin çalmaya başladığı an. */
    @Volatile
    private var secondRangAt = 0L

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ON, true)
    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_ON, on).apply()
    // Kalkan 10 sn seçeneğini seçmiş olan 5'e düşüyor; ayarda seçili görünmeyen değer kalmasın.
    fun seconds(context: Context) = prefs(context).getInt(KEY_SECONDS, 5).let { if (it in DURATIONS) it else 5 }
    fun setSeconds(context: Context, value: Int) = prefs(context).edit().putInt(KEY_SECONDS, value).apply()

    /** Kart ekranın altında mı (kullanıcı 2026-12-11: "üstte ya da altta seçilebilsin"). */
    fun atBottom(context: Context) = prefs(context).getBoolean(KEY_BOTTOM, false)
    fun setAtBottom(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_BOTTOM, value).apply()

    /** Kartın açıldığı yer; kapanırken aynı yöne gitsin diye saklanıyor. */
    private var shownAt = OverlayStyle.Position.TOP

    fun hasPermissions(context: Context): Boolean =
        listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG).all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    /** Telefon durumu değişti; konuşma (OFFHOOK) bitip boşta kalınınca kart. */
    internal fun onState(context: Context, state: String, number: String? = null) {
        val app = context.applicationContext
        val previous = prefs(app).getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        // Görüşme bitince numara siliniyor; kart hangi aramanın bittiğini bundan biliyor.
        val live = liveNumber(app)
        if (previous == TelephonyManager.EXTRA_STATE_OFFHOOK && state == TelephonyManager.EXTRA_STATE_RINGING) {
            // Konuşurken ikinci kişi arıyor: açılmazsa görüşme ilk kişiyle sürüyor.
            secondRangAt = System.currentTimeMillis()
            prefs(app).edit().putString(KEY_HELD_NUMBER, prefs(app).getString(KEY_LIVE_NUMBER, null)).apply()
        }
        prefs(app).edit().putString(KEY_LAST_STATE, state).apply()
        rememberLiveNumber(app, state, number)
        if (state != TelephonyManager.EXTRA_STATE_IDLE) {
            // Aynı durum numaralı ve numarasız iki kez haber veriliyor; ikincisi yeni sayılmıyor.
            if (state != previous) round++
            // Önceki aramanın kartı yeni aramanın ekranının üstünde kalmasın.
            handler.post { close() }
            if (previous == TelephonyManager.EXTRA_STATE_IDLE) rememberLogBefore(app)
            if (previous == TelephonyManager.EXTRA_STATE_RINGING && state == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                restoreHeldNumber(app)
            }
            return
        }
        if (previous != TelephonyManager.EXTRA_STATE_OFFHOOK) return
        if (!isEnabled(app) || !hasPermissions(app)) return
        waitForRow(app, live)
    }

    /** Arama başlarken kayıttaki son satırın zamanı: bitince ondan yeni satır aranıyor. */
    private fun rememberLogBefore(app: Context) {
        prefs(app).edit().remove(KEY_LOG_BEFORE).apply()
        if (!hasPermissions(app)) return
        worker.execute {
            val rows = recentCalls(app) ?: return@execute
            prefs(app).edit().putLong(KEY_LOG_BEFORE, rows.firstOrNull()?.date ?: 0L).apply()
        }
    }

    /**
     * Biten aramanın satırı çıkınca kartı açar. Bazı telefonlar satırı geç yazıyor; tek
     * seferde en üstteki satır alınınca kartta bir önceki aramanın kişisi çıkıyordu.
     * Başlangıç bilinmiyorsa (uygulama arama sırasında başlamış) tek deneme yapılıyor.
     */
    private fun waitForRow(app: Context, live: String?) {
        val mine = round
        val before = prefs(app).getLong(KEY_LOG_BEFORE, -1L)
        worker.execute {
            runCatching {
                val tries = if (before < 0) 1 else WAIT_TRIES
                val since = if (before < 0) System.currentTimeMillis() - 2 * 60 * 60_000L else before
                for (i in 1..tries) {
                    Thread.sleep(if (before < 0) 1_200L else if (i == 1) 700L else 500L)
                    if (round != mine) return@runCatching
                    val row = CallRows.ended(recentCalls(app).orEmpty(), since, live, last = i == tries) ?: continue
                    handler.post { if (round == mine) show(app, row.number, row.name) }
                    return@runCatching
                }
            }
        }
    }

    /**
     * Konuşurken arayan ikinci kişi açılmadıysa görüşülen numara yine ilk kişininki; yoksa
     * görüşme butonundaki WhatsApp yanlış kişiyi açıyordu. Açıldıysa kayıtta henüz satır
     * olmadığı için numara onunki kalıyor.
     */
    private fun restoreHeldNumber(app: Context) {
        val held = prefs(app).getString(KEY_HELD_NUMBER, null) ?: return
        val mine = round
        // Kayıt çalma başlangıcını tutuyor. Aynı kişinin daha önceki cevapsız araması, bu kez
        // açılmış olan aramasını açılmamış göstermesin.
        val since = secondRangAt - 10_000L
        handler.postDelayed({
            if (round != mine) return@postDelayed
            worker.execute {
                val row = recentCalls(app)?.firstOrNull() ?: return@execute
                val second = liveNumber(app) ?: return@execute
                if (round == mine && row.date > since && row.type in CallRows.NOT_TALKED && CallRows.clean(row.number) == second) {
                    prefs(app).edit().putString(KEY_LIVE_NUMBER, held).apply()
                }
            }
        }, 1_500L)
    }

    /**
     * Görüşmedeki kişinin numarası; yüzen butonun panelinde en üstte duruyor
     * (kullanıcı 2026-12-11: rehberdeki kişide görüşme ekranında numara
     * yazmıyor, panel boş kalıyordu). Numarayı telefon, durum haberiyle
     * veriyor (arama kaydı izni varsa); görüşme bitince siliniyor.
     */
    private fun rememberLiveNumber(context: Context, state: String, number: String?) {
        val edit = prefs(context).edit()
        when {
            state == TelephonyManager.EXTRA_STATE_IDLE -> edit.remove(KEY_LIVE_NUMBER).remove(KEY_HELD_NUMBER)
            !number.isNullOrBlank() -> edit.putString(KEY_LIVE_NUMBER, number)
        }
        edit.apply()
    }

    /** Görüşme sürüyorsa konuşulan numara, yoksa null. */
    internal fun liveNumber(context: Context): String? {
        val state = prefs(context).getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        if (state == TelephonyManager.EXTRA_STATE_IDLE) return null
        return prefs(context).getString(KEY_LIVE_NUMBER, null)?.let { CallRows.clean(it) }
    }

    private const val WAIT_TRIES = 16

    /** Kaydın en yeni satırları, yeniden eskiye; okunamadıysa null. */
    private fun recentCalls(context: Context): List<CallRow>? = runCatching {
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.TYPE),
            null,
            null,
            "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            val rows = ArrayList<CallRow>()
            while (rows.size < 10 && c.moveToNext()) {
                rows += CallRow(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2), c.getInt(3))
            }
            rows
        }
    }.getOrNull()

    private fun show(context: Context, rawNumber: String, name: String) {
        val service = QuickCursorService.current() ?: return
        close()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        // Etkileşimli kart: telefonun açık/koyu temasını izler (DESIGN §5).
        val p = OverlayStyle.palette(service)
        val full = CallRows.clean(rawNumber)
        val number = full ?: rawNumber.filter { it.isDigit() || it == '+' }

        val card = OverlayStyle.card(service, p).apply {
            // Başlık satırı ✕ yüzünden zaten 48; üstüne kartın kendi payı boşluk yapıyordu.
            setPadding(paddingLeft, OverlayStyle.dp(service, OverlayStyle.Space.XXS), paddingRight, paddingBottom)
        }
        var bar: CountdownBar? = null
        // Pencerenin kökü kartın her dokunuşunu (düğmeler dahil) görüyor:
        // herhangi bir dokunuş sayacı durdurur, kullanıcı okuyor ya da karar veriyor.
        val window = object : FrameLayout(service) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    bar?.let { b ->
                        b.cancel()
                        b.visibility = View.GONE
                    }
                }
                return super.dispatchTouchEvent(event)
            }
        }.apply {
            // Gölge pencerenin kenarında kesilmesin diye saydam pay.
            val pad = OverlayStyle.dp(service, OverlayStyle.Size.WINDOW_PAD)
            setPadding(pad, pad, pad, pad)
            clipToPadding = false
            clipChildren = false
        }

        val top = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = OverlayStyle.dp(service, OverlayStyle.Size.TOUCH)
        }
        top.addView(
            OverlayStyle.text(
                service,
                p,
                OverlayStyle.TextRole.LABEL,
                name.ifBlank { ScreenNumbers.pretty(number) },
                maxLines = 1,
            ).apply { isAccessibilityHeading = true },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        top.addView(
            OverlayStyle.closeButton(service, p) { close() },
            LinearLayout.LayoutParams(
                OverlayStyle.dp(service, OverlayStyle.Size.TOUCH),
                OverlayStyle.dp(service, OverlayStyle.Size.TOUCH),
            ).apply { marginEnd = -OverlayStyle.dp(service, OverlayStyle.Space.XS) },
        )
        card.addView(top)

        val actions = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        // Hep tek satır (kullanıcı 2026-12-25: "bazı kısa telefonlarda alt satıra geçiyor"): her düğme
        // yazısı kadar pay alıyor; sığmazsa önce simgeler, o da olmazsa yazılar kalkıyor.
        val gap = OverlayStyle.dp(service, OverlayStyle.Space.XS)
        val iconSize = OverlayStyle.dp(service, OverlayStyle.Size.ICON)
        val inner = OverlayStyle.cardWidth(service) - 2 * OverlayStyle.dp(service, OverlayStyle.Space.MD)
        val ruler = OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL).paint
        val labels = if (full != null) listOf("SMS", "Ara", "WhatsApp") else listOf("SMS", "Ara")
        val look = CallRows.fit(labels.map { ruler.measureText(it) }, iconSize + gap, 2 * gap, inner - (labels.size - 1) * gap)
        val withIcons = look != CallRows.Look.TEXT
        val withText = look != CallRows.Look.ICON
        fun action(label: String, fill: Int, line: Int?, color: Int, icon: Int, onClick: () -> Unit) {
            val share = if (withText) ruler.measureText(label) + (if (withIcons) iconSize + gap else 0) + 2 * gap else 1f
            val button = object : LinearLayout(service) {
                override fun getAccessibilityClassName(): CharSequence = "android.widget.Button"
            }.apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                contentDescription = label
                background = OverlayStyle.rippleBackground(
                    service, p, fill,
                    OverlayStyle.dp(service, p.corner(OverlayStyle.Size.BUTTON)).toFloat(), line,
                )
                isFocusable = true
                setOnClickListener {
                    close()
                    onClick()
                }
                if (withIcons) {
                    addView(
                        ImageView(service).apply {
                            setImageResource(icon)
                            imageTintList = ColorStateList.valueOf(color)
                        },
                        LinearLayout.LayoutParams(iconSize, iconSize).apply { if (withText) marginEnd = gap },
                    )
                }
                if (withText) {
                    addView(
                        OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL, label, color = color, maxLines = 1).apply {
                            isSingleLine = true
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                    )
                }
            }
            actions.addView(
                button,
                LinearLayout.LayoutParams(0, OverlayStyle.dp(service, OverlayStyle.Size.BUTTON), share).apply {
                    if (actions.childCount > 0) marginStart = gap
                },
            )
        }
        val business = runCatching { service.packageManager.getLaunchIntentForPackage(BUSINESS) != null }
            .getOrDefault(false)
        val whatsapp = runCatching { service.packageManager.getLaunchIntentForPackage(WHATSAPP) != null }
            .getOrDefault(false)
        val wa = "https://wa.me/${ScreenNumbers.forWhatsApp(number)}"
        // Tam üç düğme (kullanıcı 2026-12-11): WhatsApp, SMS, Ara. Business
        // ayrı düğme değil; yalnız o kuruluysa WhatsApp düğmesi onu açıyor.
        action("SMS", p.field, p.stroke, p.onSurface, R.drawable.mz_ic_sms) {
            open(service, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
        }
        // Doğrudan arıyor (kullanıcı 2026-12-11); arama izni yoksa numara
        // yazılı arama ekranı açılıyor.
        action("Ara", p.field, p.stroke, p.onSurface, R.drawable.mz_ic_phone) {
            open(service, ScreenNumbers.callIntent(service, number))
        }
        // WhatsApp en sağda, başparmağın altında (kullanıcı 2026-12-25). 444'lü gibi kısa numarada WhatsApp yok: yanlış bir adres açılıyordu.
        if (full != null) {
            action(
                "WhatsApp", OverlayStyle.Fixed.WHATSAPP, null, OverlayStyle.Fixed.ON_FILL,
                R.drawable.mz_ic_chat,
            ) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(wa))
                when {
                    whatsapp -> intent.setPackage(WHATSAPP)
                    business -> intent.setPackage(BUSINESS)
                }
                open(service, intent)
            }
        }
        card.addView(
            actions,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = OverlayStyle.dp(service, OverlayStyle.Space.XXS)
            },
        )

        // Kalan süre görünsün; "Elle kapat" seçiliyse çubuk yok.
        val seconds = seconds(context)
        if (seconds > 0) {
            val countdown = OverlayStyle.countdownBar(service, p, seconds * 1_000L) {
                if (root === window) close()
            }
            bar = countdown
            card.addView(
                countdown,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = OverlayStyle.dp(service, OverlayStyle.Space.SM)
                },
            )
        }
        window.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Kartın dışı alttaki uygulamaya geçiyor; ekranı kaplamıyor, odak almıyor.
        val position = if (atBottom(context)) OverlayStyle.Position.BOTTOM else OverlayStyle.Position.TOP
        shownAt = position
        val params = OverlayStyle.layoutParams(service, position, focusable = false)
        runCatching {
            manager.addView(window, params)
            root = window
            rootCard = card
            OverlayStyle.animateIn(card, position)
            // Fare imleci kartın altında kalıyordu (kullanıcı 2026-12-09); kart
            // sonra eklendiği için imleç yeniden en üste alınıyor.
            QuickCursorService.raise()
        }
    }

    private fun open(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Birden çok kez çağrılabilir (süre dolarken ✕'ye basılması gibi); ikincisi bir şey yapmaz. */
    private fun close() {
        val view = root ?: return
        val card = rootCard
        root = null
        rootCard = null
        val service = QuickCursorService.current() ?: return
        val remove = { runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }; Unit }
        if (card == null) remove() else OverlayStyle.animateOut(card, shownAt, remove)
    }

    private const val WHATSAPP = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"
}

/** Arama kaydından bir satır. */
internal class CallRow(val number: String, val name: String, val date: Long, val type: Int)

/** Biten aramanın kaydını seçen saf hesap; Android'siz sınanabilsin diye ayrı. */
internal object CallRows {
    enum class Look { FULL, TEXT, ICON }

    /** Düğmelerin tek satıra sığan en dolu hâli; [icon] simge ve boşluğu, [pad] iki yan payı, [room] satırın eni. */
    fun fit(texts: List<Float>, icon: Int, pad: Int, room: Int): Look {
        val text = texts.sum() + texts.size * pad
        return when {
            text + texts.size * icon <= room -> Look.FULL
            text <= room -> Look.TEXT
            else -> Look.ICON
        }
    }

    /** Konuşulmamış aramalar: görüşme sürerken arayan ikinci kişinin satırı da böyle düşüyor. */
    val NOT_TALKED = setOf(
        CallLog.Calls.MISSED_TYPE,
        CallLog.Calls.REJECTED_TYPE,
        CallLog.Calls.BLOCKED_TYPE,
        CallLog.Calls.VOICEMAIL_TYPE,
    )

    /** Kayıttaki numara; "00" ile yazılan yabancı numara "+" ile yazılmış sayılıyor. */
    fun clean(raw: String): String? {
        val t = raw.trim()
        return ScreenNumbers.normalize(if (t.startsWith("00")) "+" + t.drop(2) else t)
    }

    /**
     * Biten görüşmenin satırı ([rows] yeniden eskiye): [since]'ten sonra başlamış, konuşulmuş
     * ve numarası tutan. Numara tutmuyorsa satır henüz yazılmamış olabilir; en yenisi ancak
     * [last] denemede alınıyor.
     */
    fun ended(rows: List<CallRow>, since: Long, live: String?, last: Boolean): CallRow? {
        val talked = rows.filter { it.date > since && it.number.isNotBlank() && it.type !in NOT_TALKED }
        if (live == null) return talked.firstOrNull()
        return talked.firstOrNull { clean(it.number) == live } ?: talked.firstOrNull()?.takeIf { last }
    }
}

/** Telefon durumu: çalıyor, konuşuluyor, boşta. */
class AfterCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        InCallBar.onPhoneState(context, state)
        // Numara yalnız arama kaydı izni olan uygulamaya, ayrı bir yayınla
        // geliyor; numarasız yayın da geldiği için boşsa eskisi korunuyor.
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        CallButtons.onPhoneState(context, state, number)
        AfterCall.onState(context, state, number)
    }
}

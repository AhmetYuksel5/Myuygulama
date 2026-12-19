package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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

    /** Seçilebilen süreler, saniye; 0 = kapanmasın. */
    // 0 = elle kapanır (kullanıcı 2026-12-15: "3 5 saniye ve elle kapat").
    val DURATIONS = listOf(3, 5, 0)

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var rootCard: View? = null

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
        val previous = prefs(context).getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        prefs(context).edit().putString(KEY_LAST_STATE, state).apply()
        rememberLiveNumber(context, state, number)
        if (state != TelephonyManager.EXTRA_STATE_IDLE || previous != TelephonyManager.EXTRA_STATE_OFFHOOK) return
        if (!isEnabled(context) || !hasPermissions(context)) return
        val app = context.applicationContext
        // Arama kaydına satırın yazılması biraz sürüyor.
        handler.postDelayed({
            val last = lastCall(app) ?: return@postDelayed
            show(app, last.first, last.second)
        }, 1_200L)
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
            state == TelephonyManager.EXTRA_STATE_IDLE -> edit.remove(KEY_LIVE_NUMBER)
            !number.isNullOrBlank() -> edit.putString(KEY_LIVE_NUMBER, number)
        }
        edit.apply()
    }

    /** Görüşme sürüyorsa konuşulan numara, yoksa null. */
    internal fun liveNumber(context: Context): String? {
        val state = prefs(context).getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        if (state == TelephonyManager.EXTRA_STATE_IDLE) return null
        return prefs(context).getString(KEY_LIVE_NUMBER, null)?.let { ScreenNumbers.normalize(it) }
    }

    /** Son aramanın (numara, ad); iki dakikadan eskiyse ya da gizli numaraysa null. */
    private fun lastCall(context: Context): Pair<String, String>? = runCatching {
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
            null,
            null,
            "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            if (!c.moveToFirst()) return@use null
            val number = c.getString(0).orEmpty()
            val name = c.getString(1).orEmpty()
            val date = c.getLong(2)
            if (number.isBlank() || System.currentTimeMillis() - date > 2 * 60 * 60_000L) return@use null
            number to name
        }
    }.getOrNull()

    private fun show(context: Context, rawNumber: String, name: String) {
        val service = QuickCursorService.current() ?: return
        close()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        // Etkileşimli kart: telefonun açık/koyu temasını izler (DESIGN §5).
        val p = OverlayStyle.palette(service)
        val number = ScreenNumbers.normalize(rawNumber) ?: rawNumber.filter { it.isDigit() || it == '+' }

        val card = OverlayStyle.card(service, p)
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

        val actions = OverlayStyle.wrapRow(service)
        fun action(label: String, tone: OverlayStyle.Tone, icon: Int, onClick: () -> Unit) =
            OverlayStyle.button(service, p, label, tone, icon = icon) {
                close()
                onClick()
            }
        val business = runCatching { service.packageManager.getLaunchIntentForPackage(BUSINESS) != null }
            .getOrDefault(false)
        val whatsapp = runCatching { service.packageManager.getLaunchIntentForPackage(WHATSAPP) != null }
            .getOrDefault(false)
        val wa = "https://wa.me/${ScreenNumbers.forWhatsApp(number)}"
        // Tam üç düğme (kullanıcı 2026-12-11): WhatsApp, SMS, Ara. Business
        // ayrı düğme değil; yalnız o kuruluysa WhatsApp düğmesi onu açıyor.
        actions.addView(
            action("WhatsApp", OverlayStyle.Tone.WHATSAPP, R.drawable.mz_ic_chat) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(wa))
                when {
                    whatsapp -> intent.setPackage(WHATSAPP)
                    business -> intent.setPackage(BUSINESS)
                }
                open(service, intent)
            },
        )
        actions.addView(
            action("SMS", OverlayStyle.Tone.NEUTRAL, R.drawable.mz_ic_sms) {
                open(service, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
            },
        )
        // Doğrudan arıyor (kullanıcı 2026-12-11); arama izni yoksa numara
        // yazılı arama ekranı açılıyor.
        actions.addView(
            action("Ara", OverlayStyle.Tone.NEUTRAL, R.drawable.mz_ic_phone) {
                open(service, ScreenNumbers.callIntent(service, number))
            },
        )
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

/** Telefon durumu: çalıyor, konuşuluyor, boşta. */
class AfterCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        CallButtons.onPhoneState(context, state)
        InCallBar.onPhoneState(context, state)
        // Numara yalnız arama kaydı izni olan uygulamaya, ayrı bir yayınla
        // geliyor; numarasız yayın da geldiği için boşsa eskisi korunuyor.
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        AfterCall.onState(context, state, number)
    }
}

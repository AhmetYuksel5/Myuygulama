package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Görüşme bitince üstte küçük kart: WhatsApp'tan yaz, SMS gönder.
 *
 * My Asistan'ın görüşme sonu kartından alındı, sade hâliyle: yalnız bu iki
 * iş. Kayıtlı olmayan bir numaraya WhatsApp'tan yazmak için numarayı
 * kaydetmek gerekmiyor. Kart ekranın üstünde, küçük; kendi kendine kapanıyor
 * (süre ayarlanabilir), dokununca sayaç duruyor. Numara arama kaydından
 * okunuyor; bunun için arama kaydı ve telefon durumu izni gerekiyor.
 */
object AfterCall {

    private const val PREFS = "merkez_arama_sonu"
    private const val KEY_ON = "acik"
    private const val KEY_SECONDS = "sure"
    private const val KEY_LAST_STATE = "son_durum"

    /** Seçilebilen süreler, saniye; 0 = kapanmasın. */
    val DURATIONS = listOf(3, 5, 10, 0)

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ON, true)
    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_ON, on).apply()
    fun seconds(context: Context) = prefs(context).getInt(KEY_SECONDS, 5)
    fun setSeconds(context: Context, value: Int) = prefs(context).edit().putInt(KEY_SECONDS, value).apply()

    fun hasPermissions(context: Context): Boolean =
        listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG).all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    /** Telefon durumu değişti; konuşma (OFFHOOK) bitip boşta kalınınca kart. */
    internal fun onState(context: Context, state: String) {
        val previous = prefs(context).getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        prefs(context).edit().putString(KEY_LAST_STATE, state).apply()
        if (state != TelephonyManager.EXTRA_STATE_IDLE || previous != TelephonyManager.EXTRA_STATE_OFFHOOK) return
        if (!isEnabled(context) || !hasPermissions(context)) return
        val app = context.applicationContext
        // Arama kaydına satırın yazılması biraz sürüyor.
        handler.postDelayed({
            val last = lastCall(app) ?: return@postDelayed
            show(app, last.first, last.second)
        }, 1_200L)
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
        val d = service.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val number = ScreenNumbers.normalize(rawNumber) ?: rawNumber.filter { it.isDigit() || it == '+' }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 18f * d
                setColor(CARD_BG)
                setStroke(dp(1f), 0x33FFFFFF)
            }
            elevation = 10f * d
            setPadding(dp(14f), dp(8f), dp(6f), dp(8f))
        }
        card.addView(
            TextView(service).apply {
                text = name.ifBlank { ScreenNumbers.pretty(number) }
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        fun chip(label: String, color: Int, onClick: () -> Unit) = TextView(service).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = dp(36f)
            setPadding(dp(12f), 0, dp(12f), 0)
            background = GradientDrawable().apply {
                cornerRadius = 18f * d
                setColor(color)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(6f) }
            isClickable = true
            setOnClickListener {
                close()
                onClick()
            }
        }
        val business = runCatching { service.packageManager.getLaunchIntentForPackage(BUSINESS) != null }
            .getOrDefault(false)
        val whatsapp = runCatching { service.packageManager.getLaunchIntentForPackage(WHATSAPP) != null }
            .getOrDefault(false)
        val wa = "https://wa.me/${ScreenNumbers.forWhatsApp(number)}"
        if (whatsapp || !business) {
            card.addView(chip("WhatsApp", WA_COLOR) { open(service, Intent(Intent.ACTION_VIEW, Uri.parse(wa)).setPackageIf(service, WHATSAPP)) })
        }
        if (business) {
            card.addView(chip("Business", WA_COLOR) { open(service, Intent(Intent.ACTION_VIEW, Uri.parse(wa)).setPackage(BUSINESS)) })
        }
        card.addView(chip("SMS", SMS_COLOR) { open(service, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))) })
        card.addView(
            TextView(service).apply {
                text = "✕"
                setTextColor(0xA6FFFFFF.toInt())
                textSize = 15f
                gravity = Gravity.CENTER
                minWidth = dp(34f)
                minHeight = dp(34f)
                isClickable = true
                setOnClickListener { close() }
            },
        )
        // Karta dokununca sayaç duruyor: kullanıcı okuyor ya da karar veriyor.
        var timerOn = true
        card.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) timerOn = false
            false
        }

        val width = minOf(service.resources.displayMetrics.widthPixels - dp(16f), dp(560f))
        val params = WindowManager.LayoutParams(
            width,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Kartın dışı alttaki uygulamaya geçiyor; ekranı kaplamıyor.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBar(service) + dp(6f)
        }
        runCatching {
            manager.addView(card, params)
            root = card
        }
        val seconds = seconds(context)
        if (seconds > 0) {
            handler.postDelayed({ if (timerOn && root === card) close() }, seconds * 1_000L)
        }
    }

    private fun Intent.setPackageIf(context: Context, pkg: String): Intent {
        if (runCatching { context.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)) setPackage(pkg)
        return this
    }

    private fun open(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun close() {
        val view = root ?: return
        root = null
        val service = QuickCursorService.current() ?: return
        runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun statusBar(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private const val WHATSAPP = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"
    private const val CARD_BG = 0xF724272E.toInt()
    private const val WA_COLOR = 0xFF128C7E.toInt()
    private const val SMS_COLOR = 0xFF3C4043.toInt()
}

/** Telefon durumu: çalıyor, konuşuluyor, boşta. */
class AfterCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        CallButtons.onPhoneState(context, state)
        AfterCall.onState(context, state)
    }
}

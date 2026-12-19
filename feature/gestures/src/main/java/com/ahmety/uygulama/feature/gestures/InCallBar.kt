package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import com.ahmety.uygulama.core.designsystem.MerkezTokens
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * Görüşme sürerken ekranda yüzen, iki yarısı bitişik buton: solda görüşmeyi
 * sonlandır, sağda konuşulan kişiyle WhatsApp (kullanıcı 2026-12-19: "konuşurken
 * yüzen bir buton çıksın, taşınabilir; biri görüşmeyi sonlandır, biri WhatsApp").
 * Görüşme ekranından çıkıp başka uygulamadayken telefon ekranına dönmeden
 * kapatabilmek ve numarayı kaydetmeden yazabilmek için.
 */
object InCallBar {
    private const val PREFS = "merkez_gorusme_butonu"
    private const val KEY_ON = "acik"
    private const val KEY_X = "x"
    private const val KEY_Y = "y"

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ON, true)
    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ON, on).apply()
        if (!on) handler.post { hide() }
    }

    /** Konuşma başlayınca (gelen açıldı ya da giden arandı) çıkıyor, bitince gidiyor. */
    internal fun onPhoneState(context: Context, state: String) {
        when (state) {
            TelephonyManager.EXTRA_STATE_OFFHOOK -> if (isEnabled(context)) handler.postDelayed({ show() }, 400L)
            else -> handler.post { hide() }
        }
    }

    private fun show() {
        if (root != null) return
        val service = QuickCursorService.current() ?: return
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        fun dp(v: Number) = OverlayStyle.dp(service, v)
        val height = dp(56)
        val half = dp(64)
        val radius = (height / 2).toFloat()

        fun side(color: Int, icon: Int, tip: String, left: Boolean) = ImageView(service).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(MerkezTokens.Fixed.ON_FILL)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = tip
            tooltipText = tip
            background = GradientDrawable().apply {
                setColor(color)
                // Dış köşeler yuvarlak, ortadaki ek düz: iki düğme tek hap gibi.
                cornerRadii = if (left) {
                    floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius)
                } else {
                    floatArrayOf(0f, 0f, radius, radius, radius, radius, 0f, 0f)
                }
            }
            isClickable = true
        }

        val end = side(MerkezTokens.Fixed.DANGER, R.drawable.mz_ic_call_end, "Görüşmeyi sonlandır", left = true)
        val whatsapp = side(MerkezTokens.Fixed.WHATSAPP, R.drawable.mz_ic_chat, "WhatsApp", left = false)
        val bar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            elevation = dp(OverlayStyle.Size.ELEVATION_HUD.toFloat()).toFloat()
            addView(end, LinearLayout.LayoutParams(half, height))
            addView(whatsapp, LinearLayout.LayoutParams(half, height))
        }

        val screen = service.resources.displayMetrics
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // İlk yer sağ kenarda, ekranın ortasının biraz üstü; sonra bırakıldığı yer.
            x = prefs(service).getInt(KEY_X, screen.widthPixels - half * 2 - dp(16))
            y = prefs(service).getInt(KEY_Y, (screen.heightPixels * 0.35f).toInt())
        }
        // İki yarıdan da tutulup taşınıyor; kıpırdamadan bırakılınca basılmış sayılıyor.
        val drag = OverlayStyle.dragHandler(manager, bar, lp)
        end.setOnTouchListener(drag)
        whatsapp.setOnTouchListener(drag)
        end.setOnClickListener { endCall(service) }
        whatsapp.setOnClickListener { openWhatsApp(service) }

        if (runCatching { manager.addView(bar, lp) }.isFailure) return
        root = bar
        params = lp
        OverlayStyle.animateIn(bar, OverlayStyle.Position.BOTTOM)
        QuickCursorService.raise()
    }

    private fun endCall(service: QuickCursorService) {
        GestureFeedback.tick(service)
        if (CallButtons.endCall(service)) return
        // İzin yok ve arama ekranı önde değil: önce arama ekranı öne alınıp oradaki
        // "Sonlandır"a basılıyor.
        @Suppress("MissingPermission")
        runCatching { service.getSystemService(TelecomManager::class.java)?.showInCallScreen(false) }
        handler.postDelayed({
            if (!CallButtons.endCall(service)) OverlayStyle.toast(service, "Görüşme kapatılamadı")
        }, 700L)
    }

    private fun openWhatsApp(service: QuickCursorService) {
        GestureFeedback.tick(service)
        // Numara telefonun durum haberinden; gelmediyse arama ekranında yazan numara.
        val number = AfterCall.liveNumber(service)
            ?: runCatching { ScreenNumbers.collect(service) }.getOrDefault(emptyList()).firstOrNull()
        if (number == null) {
            OverlayStyle.toast(service, "Numara bulunamadı")
            return
        }
        ScreenNumbers.whatsApp(service, number)
    }

    private fun hide() {
        val view = root ?: return
        // Bir sonraki görüşmede aynı yerde çıksın.
        params?.let { prefs(view.context).edit().putInt(KEY_X, it.x).putInt(KEY_Y, it.y).apply() }
        root = null
        params = null
        val service = QuickCursorService.current() ?: return
        runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }
    }
}

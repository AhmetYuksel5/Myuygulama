package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import com.ahmety.uygulama.core.designsystem.MerkezTokens
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import kotlin.math.abs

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
    private const val PRESSED = 0x40FFFFFF
    private const val ENDING_ALPHA = 0.45f
    private const val ENDING_MS = 5_000L

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null

    /** Bu görüşmede açıldığı yer; kıpırdatılmadıysa kaydedilmiyor. */
    private var shownX = 0
    private var shownY = 0

    /** Bu görüşmede ×'e bırakıldı; telefon durumu yeniden haber verse de geri gelmiyor. */
    private var dismissed = false
    private var target: ImageView? = null
    private var overTarget = false

    // Adlı iş: arama 0,4 saniyeden kısa sürerse iptal edilebilsin. Edilmeyince buton
    // arama bittikten sonra çıkıp ekranda kalıyordu.
    private val showRunnable = Runnable { show() }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ON, true)
    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ON, on).apply()
        if (!on) {
            handler.removeCallbacks(showRunnable)
            handler.post { hide() }
        }
    }

    /** Konuşma başlayınca (gelen açıldı ya da giden arandı) çıkıyor, bitince gidiyor. */
    internal fun onPhoneState(context: Context, state: String) {
        when (state) {
            TelephonyManager.EXTRA_STATE_OFFHOOK -> if (isEnabled(context) && !dismissed) {
                handler.removeCallbacks(showRunnable)
                handler.postDelayed(showRunnable, 400L)
            }
            else -> {
                if (state == TelephonyManager.EXTRA_STATE_IDLE) dismissed = false
                handler.removeCallbacks(showRunnable)
                handler.post { hide() }
            }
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
            fun half(fill: Int) = GradientDrawable().apply {
                setColor(fill)
                // Dış köşeler yuvarlak, ortadaki ek düz: iki düğme tek hap gibi.
                cornerRadii = if (left) {
                    floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius)
                } else {
                    floatArrayOf(0f, 0f, radius, radius, radius, radius, 0f, 0f)
                }
            }
            background = RippleDrawable(ColorStateList.valueOf(PRESSED), half(color), half(color))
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
            // Yan tutarken kaydedilen yer dik tutunca ekranın dışında kalabiliyor.
            x = keepInside(prefs(service).getInt(KEY_X, screen.widthPixels - half * 2 - dp(16)), 0, screen.widthPixels - half * 2)
            y = keepInside(
                prefs(service).getInt(KEY_Y, (screen.heightPixels * 0.35f).toInt()),
                OverlayStyle.statusBarHeight(service),
                screen.heightPixels - height,
            )
        }
        // İki yarıdan da tutulup taşınıyor; kıpırdamadan bırakılınca basılmış sayılıyor.
        val drag = OverlayStyle.dragHandler(manager, bar, lp)
        val slop = ViewConfiguration.get(service).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        // Sürükleme dokunuşu kendine alıyor, düğme basıldığını bilmiyordu; basılı görünümü biz veriyoruz.
        val touch = View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    v.isPressed = true
                }
                MotionEvent.ACTION_MOVE ->
                    if (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop) {
                        v.isPressed = false
                        showTarget(service, manager)
                        aim(service, e.rawX, e.rawY)
                    }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    val drop = overTarget && e.actionMasked == MotionEvent.ACTION_UP
                    hideTarget(manager)
                    if (drop) {
                        dismissed = true
                        // Yer kaydedilmiyor: sonraki görüşmede ×'in üstünde açılmasın.
                        params = null
                        hide()
                        return@OnTouchListener true
                    }
                }
            }
            drag.onTouch(v, e)
        }
        end.setOnTouchListener(touch)
        whatsapp.setOnTouchListener(touch)
        end.setOnClickListener { endCall(service, end) }
        whatsapp.setOnClickListener { openWhatsApp(service) }

        if (runCatching { manager.addView(bar, lp) }.isFailure) return
        root = bar
        params = lp
        shownX = lp.x
        shownY = lp.y
        OverlayStyle.animateIn(bar, OverlayStyle.Position.BOTTOM)
        QuickCursorService.raise()
    }

    /** Sürüklerken altta beliren sisli ×; üstüne bırakınca buton bu görüşme için kalkıyor (kullanıcı 2026-12-25). */
    private fun showTarget(service: QuickCursorService, manager: WindowManager) {
        if (target != null) return
        val size = OverlayStyle.dp(service, TARGET_DP)
        val view = ImageView(service).apply {
            setImageResource(R.drawable.mz_ic_close)
            imageTintList = ColorStateList.valueOf(MIST_INK)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Kaldır"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(MIST)
                setStroke(maxOf(1, OverlayStyle.dp(service, 1)), 0x33000000)
            }
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            val (w, h) = OverlayStyle.screenSize(service)
            gravity = Gravity.TOP or Gravity.START
            x = (w - size) / 2
            y = targetCenterY(h, service) - size / 2
        }
        if (runCatching { manager.addView(view, lp) }.isFailure) return
        target = view
        if (OverlayStyle.animationScale(service) > 0f) {
            view.alpha = 0f
            view.scaleX = SMALL
            view.scaleY = SMALL
            view.animate().alpha(1f).scaleX(SMALL).scaleY(SMALL).setDuration(140L).start()
        }
    }

    private fun targetCenterY(screenH: Int, context: Context) = screenH - OverlayStyle.dp(context, 120)

    /** Parmak ×'e yaklaşınca büyüyüp kırmızılaşıyor ve hafif titriyor: bırakırsa ne olacağı belli olsun. */
    private fun aim(service: QuickCursorService, x: Float, y: Float) {
        val view = target ?: return
        val (w, h) = OverlayStyle.screenSize(service)
        val near = nearTarget(x - w / 2f, y - targetCenterY(h, service), OverlayStyle.dp(service, REACH_DP).toFloat())
        if (near == overTarget) return
        overTarget = near
        (view.background as? GradientDrawable)?.setColor(if (near) MerkezTokens.Fixed.DANGER else MIST)
        view.imageTintList = ColorStateList.valueOf(if (near) MerkezTokens.Fixed.ON_FILL else MIST_INK)
        root?.alpha = if (near) ENDING_ALPHA else 1f
        val scale = if (near) 1f else SMALL
        view.animate().alpha(1f).scaleX(scale).scaleY(scale).setDuration(120L).start()
        if (near) GestureFeedback.tick(service)
    }

    private fun hideTarget(manager: WindowManager) {
        overTarget = false
        root?.alpha = 1f
        target?.let { runCatching { manager.removeView(it) } }
        target = null
    }

    private const val TARGET_DP = 76
    private const val REACH_DP = 76
    private const val SMALL = 0.84f
    private val MIST = 0xE6E1E5EA.toInt()
    private val MIST_INK = 0xFF1B1D21.toInt()

    private fun endCall(service: QuickCursorService, button: View) {
        GestureFeedback.tick(service)
        // Kapanma birkaç saniye sürebiliyor; basıldığı belli olsun. Görüşme hâlâ sürüyorsa
        // (bekleyen öbür kişi) düğme eski hâline dönüyor.
        button.alpha = ENDING_ALPHA
        handler.postDelayed({ button.alpha = 1f }, ENDING_MS)
        if (CallButtons.endCall(service)) return
        // İzin yok ve arama ekranı önde değil: önce arama ekranı öne alınıp oradaki
        // "Sonlandır"a basılıyor.
        @Suppress("MissingPermission")
        runCatching { service.getSystemService(TelecomManager::class.java)?.showInCallScreen(false) }
        handler.postDelayed({
            // Arada görüşme bittiyse buton da gitmiştir; başka bir şeye basılmasın.
            if (!button.isAttachedToWindow) return@postDelayed
            if (!CallButtons.endCall(service)) {
                button.alpha = 1f
                OverlayStyle.toast(service, "Görüşme kapatılamadı")
            }
        }, 700L)
    }

    private fun openWhatsApp(service: QuickCursorService) {
        GestureFeedback.tick(service)
        // Numara telefonun durum haberinden; gelmediyse arama ekranında yazan numara. Yalnız
        // telefon uygulamasına bakılıyor: açık bir sayfadaki numara başkasının olabilir.
        val number = AfterCall.liveNumber(service)
            ?: runCatching { ScreenNumbers.find(CallButtons.callScreenText(service)) }.getOrDefault(emptyList()).firstOrNull()
        if (number == null) {
            OverlayStyle.toast(service, "Numara bulunamadı")
            return
        }
        ScreenNumbers.whatsApp(service, number)
    }

    private fun hide() {
        val view = root ?: return
        // Bir sonraki görüşmede aynı yerde çıksın.
        params?.takeIf { it.x != shownX || it.y != shownY }
            ?.let { prefs(view.context).edit().putInt(KEY_X, it.x).putInt(KEY_Y, it.y).apply() }
        root = null
        params = null
        val service = QuickCursorService.current() ?: return
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        // Görüşme tam sürüklerken bittiyse × ekranda kalmasın.
        hideTarget(manager)
        runCatching { manager.removeView(view) }
    }
}

/** Kayıtlı yer ekranın içine alınır; ekran butondan darsa başta kalır. */
internal fun keepInside(value: Int, min: Int, max: Int): Int = value.coerceIn(min, maxOf(min, max))

/** Parmağın ×'in ortasına uzaklığı erişim alanında mı. */
internal fun nearTarget(dx: Float, dy: Float, reach: Float): Boolean = dx * dx + dy * dy <= reach * reach

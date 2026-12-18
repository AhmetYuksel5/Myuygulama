package com.ahmety.uygulama.feature.gestures

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * SMS ile gelen doğrulama kodunu ekranda büyük ve sade biçimde gösterir.
 *
 * Yukarıdaki SMS bildirimi [NotificationFilterService] tarafından susturulur;
 * yerine yalnızca kodu taşıyan bu küçük kart belirir. Kart dokunulunca kodu
 * panoya kopyalar ve kapanır; alttaki uygulamanın odağını ve klavyesini almaz.
 */
object OtpOverlay {

    private const val PREFS = "merkez_otp_karti"
    private const val KEY_ON = "acik"
    private const val TIMEOUT_MS = 25_000L
    private const val DEDUP_MS = 10_000L

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var dismissTask: Runnable? = null
    private var lastCode: String? = null
    private var lastShownAt: Long = 0L

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        if (!on) handler.post { hide() }
    }

    /** Bilinen SMS uygulamalarından biri mi; diğer uygulamaların bildirimleri yutulmasın. */
    internal fun isSmsPackage(pkg: String): Boolean =
        pkg in SMS_PACKAGES || pkg.endsWith(".mms") || pkg.endsWith(".messaging")

    /** Bildirim dinleyicisinden çağrılır; kodu ekranda büyük gösterir. */
    internal fun show(context: Context, code: String) {
        val now = System.currentTimeMillis()
        // Mesaj uygulaması aynı SMS için bildirimi milisaniyeler sonra güncelleyebiliyor.
        if (code == lastCode && now - lastShownAt < DEDUP_MS && root != null) return
        lastCode = code
        lastShownAt = now
        handler.post { showOnMain(context.applicationContext ?: context, code) }
    }

    private fun showOnMain(appContext: Context, code: String) {
        val service = QuickCursorService.current() ?: return
        hide()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val d = service.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val p = OverlayStyle.palette(service, hud = true)
        val radius = dp(OverlayStyle.Radius.CARD.toFloat()).toFloat()

        val card = FrameLayout(service).apply {
            background = OverlayStyle.rippleBackground(service, p, p.surface, radius, p.stroke)
            elevation = dp(OverlayStyle.Size.ELEVATION_HUD.toFloat()).toFloat()
            clipToOutline = true
            isClickable = true
        }

        val codeView = TextView(service).apply {
            text = formatCode(code)
            setTextColor(p.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
            gravity = Gravity.CENTER
            setPadding(dp(36f), dp(22f), dp(44f), dp(22f))
        }
        card.addView(
            codeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )

        val closeBtn = ImageView(service).apply {
            setImageResource(R.drawable.mz_ic_close)
            setColorFilter(p.muted)
            contentDescription = "Kapat"
            val pad = dp(8f)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { hide() }
        }
        card.addView(
            closeBtn,
            FrameLayout.LayoutParams(dp(34f), dp(34f), Gravity.TOP or Gravity.END).apply {
                setMargins(0, dp(4f), dp(4f), 0)
            },
        )

        card.setOnClickListener {
            runCatching {
                val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("OTP", code))
            }
            GestureFeedback.tick(service)
            codeView.text = "✓"
            handler.postDelayed({ hide() }, 450L)
        }

        // Yukarı sürükleyerek de hemen kapatılabilsin.
        var downY = 0f
        card.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.rawY - downY
                    if (dy < -dp(12f)) {
                        v.translationY = dy
                        v.alpha = (1f + dy / dp(120f)).coerceIn(0.2f, 1f)
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (v.translationY < -dp(48f)) {
                        hide()
                        true
                    } else if (v.translationY != 0f) {
                        v.animate().translationY(0f).alpha(1f).setDuration(150L).start()
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        val wrapper = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(12f))
            clipToPadding = false
            clipChildren = false
            addView(
                card,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = OverlayStyle.statusBarHeight(service) + dp(12f)
        }

        runCatching {
            manager.addView(wrapper, params)
            root = wrapper
            OverlayStyle.animateIn(wrapper, OverlayStyle.Position.TOP)
            GestureFeedback.tick(service)
            QuickCursorService.raise()
        }

        val task = Runnable { hide() }
        dismissTask = task
        handler.postDelayed(task, TIMEOUT_MS)
    }

    private fun hide() {
        dismissTask?.let { handler.removeCallbacks(it) }
        dismissTask = null
        val view = root ?: return
        root = null
        val service = QuickCursorService.current() ?: return
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        runCatching { manager.removeView(view) }
    }

    /** 6 haneli kodu "123 456" gibi okunaklı gruplar; diğer uzunlukları olduğu gibi bırakır. */
    private fun formatCode(code: String): String = when (code.length) {
        6 -> "${code.substring(0, 3)} ${code.substring(3)}"
        else -> code
    }

    private val SMS_PACKAGES = setOf(
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.hihonor.mms",
        "com.huawei.mms",
        "com.samsung.android.messaging",
        "com.miui.mms",
        "com.oneplus.mms",
    )
}

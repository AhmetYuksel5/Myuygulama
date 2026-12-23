package com.ahmety.uygulama.feature.gestures.wacevirmen

import com.ahmety.uygulama.feature.gestures.QuickCursorService
import com.ahmety.uygulama.feature.gestures.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class OverlayController(
    private val context: Context,
    private val onTranslateRequested: (String, Rect?) -> Unit,
    private val onInstructionSubmitted: (String) -> Unit,
    private val onDirectTranslateSubmitted: (String) -> Unit,
    private val onInsertReplyRequested: (String) -> Unit,
    private val onWriteReplyRequested: () -> Unit,
    /** Açık panel kapandı; bekleyen çeviri onu kendiliğinden geri açmasın. */
    private val onPanelClosed: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var floatBtnView: View? = null
    private var panel: Panel? = null

    private var latestForeignReply = ""
    private var pendingTranslateText = ""
    private var pendingTranslateBounds: Rect? = null

    private var savedPanelX: Int? = null
    private var savedPanelY: Int? = null

    /** Metin alanının en büyük boyu; tutamakla değişiyor. */
    private var savedCardsHeightPx: Int? = null

    private val autoHideFloatRunnable = Runnable { hideFloatTranslateButton() }

    /** Açık panelin parçaları. */
    private class Panel(
        val root: View,
        val params: WindowManager.LayoutParams,
        val palette: OverlayStyle.Palette,
        val minimize: ImageButton,
        val writeReply: TextView,
        val writeToBox: TextView,
        val applyInstruction: TextView,
        val translateOnly: TextView,
    ) {
        var minimized = false
        val body: View = root.findViewById(R.id.panelBody)
        val badge: TextView = root.findViewById(R.id.txtLangBadge)
        val scrollTranslation: MaxHeightScrollView = root.findViewById(R.id.scrollTranslation)
        val scrollReply: MaxHeightScrollView = root.findViewById(R.id.scrollReply)
        val translation: TextView = root.findViewById(R.id.txtTurkishTranslation)
        val reply: TextView = root.findViewById(R.id.txtForeignReply)
        val replyDivider: View = root.findViewById(R.id.replyDivider)
        val replyMeaning: TextView = root.findViewById(R.id.txtReplyTrMeaning)
        val status: TextView = root.findViewById(R.id.txtStatusLine)
        val draftArea: View = root.findViewById(R.id.draftArea)
        val input: EditText = root.findViewById(R.id.edtInstruction)
        val buttons get() = listOf(writeReply, writeToBox, applyInstruction, translateOnly)
    }

    private val screenWidth: Int
        get() = context.resources.displayMetrics.widthPixels

    private val screenHeight: Int
        get() = context.resources.displayMetrics.heightPixels

    private fun dp(value: Number): Int = OverlayStyle.dp(context, value)

    fun showFloatTranslateButton(
        messageText: String,
        targetBounds: Rect?,
        buttonLabel: String = "Çevir",
        autoHideMs: Long = 12_000L
    ) {
        pendingTranslateText = messageText
        pendingTranslateBounds = targetBounds
        hideFloatTranslateButton()

        val p = OverlayStyle.palette(context)
        val view = LayoutInflater.from(context).inflate(R.layout.wac_overlay_float_button, null)
        view.background = OverlayStyle.rippleBackground(context, p, p.accent, dp(p.corner(40)).toFloat())
        view.findViewById<ImageView>(R.id.imgFloatBtnIcon).imageTintList = ColorStateList.valueOf(p.onAccent)
        view.findViewById<TextView>(R.id.txtFloatBtnLabel).apply {
            style(this, OverlayStyle.TextRole.LABEL, p.onAccent)
            text = buttonLabel
        }
        view.setOnClickListener {
            hideFloatTranslateButton()
            if (pendingTranslateText.isNotBlank()) {
                onTranslateRequested(pendingTranslateText, pendingTranslateBounds)
            }
        }
        view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)

        val statusBar = OverlayStyle.statusBarHeight(context)
        val minY = dp(56)

        var yPos = if (targetBounds != null && targetBounds.width() > 0) {
            (targetBounds.top - statusBar - (view.measuredHeight / 2)).coerceAtLeast(minY)
        } else {
            minY + dp(18)
        }

        panel?.let { open ->
            val panelLoc = IntArray(2)
            open.root.getLocationOnScreen(panelLoc)
            val panelBottom = (panelLoc[1] - statusBar) + open.root.height
            if (panelBottom > 0 && yPos < panelBottom + dp(8)) {
                yPos = panelBottom + dp(8)
            }
        }

        val xPos = if (targetBounds != null && targetBounds.width() > 0) {
            targetBounds.left.coerceIn(dp(10), (screenWidth - view.measuredWidth - dp(10)).coerceAtLeast(dp(10)))
        } else {
            dp(16)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }

        runCatching {
            windowManager.addView(view, params)
            floatBtnView = view
            QuickCursorService.raise()
            mainHandler.removeCallbacks(autoHideFloatRunnable)
            if (autoHideMs > 0L) {
                mainHandler.postDelayed(autoHideFloatRunnable, autoHideMs)
            }
        }
    }

    fun hideFloatTranslateButton() {
        mainHandler.removeCallbacks(autoHideFloatRunnable)
        floatBtnView?.let { v -> runCatching { windowManager.removeView(v) } }
        floatBtnView = null
    }

    private fun openPanel(): Panel? {
        panel?.let { return it }
        val p = OverlayStyle.palette(context)
        val view = LayoutInflater.from(context).inflate(R.layout.wac_overlay_top_panel, null)
        val sideMarginPx = dp(8)
        val panelWidthPx = (screenWidth - sideMarginPx * 2).coerceAtLeast(dp(260))

        val params = WindowManager.LayoutParams(
            panelWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // Kayıtlı yer öbür tutuştan (yan/dik) kalmış olabilir; ekranın dışına düşmesin.
            x = (savedPanelX ?: sideMarginPx).coerceIn(0, (screenWidth - panelWidthPx).coerceAtLeast(0))
            y = (savedPanelY ?: dp(52)).coerceIn(0, (screenHeight - dp(160)).coerceAtLeast(0))
        }

        val built = build(view, params, p)
        bindListeners(built, panelWidthPx)
        applyCardsHeight(built)
        if (runCatching { windowManager.addView(view, params) }.isFailure) return null
        panel = built
        // Fare ve kenar şeritleri çevirmenin altında kalıyordu (kullanıcı 2026-12-18).
        QuickCursorService.raise()
        return built
    }

    fun closeTopPanel() {
        val open = panel ?: return
        setInputFocusable(false)
        runCatching { windowManager.removeView(open.root) }
        panel = null
        // Görünmeyen taslak sonra açılan başka bir sohbete yazılmasın.
        latestForeignReply = ""
        onPanelClosed()
    }

    fun hideAllOverlays() {
        hideFloatTranslateButton()
        closeTopPanel()
    }

    /** [newMessage]: başka bir mesaj çevriliyor; öncekinin çevirisi ve taslağı kalkıyor. */
    fun showLoading(statusMsg: String, newMessage: Boolean = false) {
        val open = openPanel() ?: return
        setMinimized(open, false)
        if (newMessage) {
            latestForeignReply = ""
            open.badge.visibility = View.GONE
            open.scrollTranslation.visibility = View.GONE
            open.input.setText("")
            showDraft(open, "", "")
        }
        setStatus(open, statusMsg, isError = false)
        setBusy(open, true)
    }

    fun showResult(
        outcome: TranslationOutcome,
        statusMsg: String? = null,
        clearInstructionInput: Boolean = false
    ) {
        val open = openPanel() ?: return
        latestForeignReply = outcome.replyInCustomerLanguage

        open.badge.text = "${outcome.detectedLang.uppercase(java.util.Locale.ROOT)} → TR"
        open.badge.visibility = View.VISIBLE
        open.translation.text = outcome.turkishTranslation
        open.scrollTranslation.visibility = if (outcome.turkishTranslation.isBlank()) View.GONE else View.VISIBLE
        showDraft(open, outcome.replyInCustomerLanguage, outcome.replyTurkishMeaning)

        open.scrollTranslation.scrollTo(0, 0)
        open.scrollReply.scrollTo(0, 0)

        if (clearInstructionInput) open.input.setText("")
        setBusy(open, false)
        setStatus(open, statusMsg.orEmpty(), isError = false)
    }

    fun updateStatus(message: String, isError: Boolean = true) {
        val open = openPanel() ?: return
        setBusy(open, false)
        setStatus(open, message, isError)
    }

    /** Cevap beklenirken düğmeler soluk ve kapalı: boşa basılmasın, basılamadığı da belli olsun. */
    private fun setBusy(open: Panel, busy: Boolean) = open.buttons.forEach {
        it.isEnabled = !busy
        it.alpha = if (busy) 0.45f else 1f
    }

    private fun setStatus(open: Panel, message: String, isError: Boolean) {
        open.status.setTextColor(if (isError) open.palette.danger else open.palette.muted)
        open.status.text = message
        open.status.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
    }

    /**
     * Önce yalnız çeviri gelir (kullanıcı 2026-12-18: "ilk etapta çevirisini görmek
     * isteyebilirsin"); cevap kutusu, düzeltme alanı ve düğmeleri "Cevap yaz"a basılıp
     * taslak gelene kadar gizli.
     */
    private fun showDraft(open: Panel, reply: String, meaning: String) {
        val hasDraft = reply.isNotBlank()
        open.reply.text = reply
        open.replyMeaning.text = meaning
        val meaningVisibility = if (meaning.isBlank()) View.GONE else View.VISIBLE
        open.replyMeaning.visibility = meaningVisibility
        open.replyDivider.visibility = meaningVisibility
        val draftVisibility = if (hasDraft) View.VISIBLE else View.GONE
        open.scrollReply.visibility = draftVisibility
        open.draftArea.visibility = draftVisibility
        open.writeToBox.visibility = draftVisibility
        open.writeReply.visibility = if (hasDraft) View.GONE else View.VISIBLE
    }

    private fun setMinimized(open: Panel, minimized: Boolean) {
        open.minimized = minimized
        open.body.visibility = if (minimized) View.GONE else View.VISIBLE
        open.minimize.setImageResource(if (minimized) R.drawable.wac_ic_chevron_down else R.drawable.wac_ic_chevron_up)
        val name = if (minimized) "Genişlet" else "Küçült"
        open.minimize.contentDescription = name
        open.minimize.tooltipText = name
    }

    // ---- Görünüm ----

    private fun box(fill: Int, radiusDp: Number, line: Int?): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (line != null) setStroke(dp(1).coerceAtLeast(1), line)
    }

    private fun style(view: TextView, role: OverlayStyle.TextRole, color: Int) {
        view.typeface = OverlayStyle.font(context, role.weight)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, role.sp)
        view.setTextColor(color)
        view.includeFontPadding = false
        view.setLineHeight(
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, role.sp * role.lineMultiplier, context.resources.displayMetrics,
            ).toInt(),
        )
    }

    /** İskeleti temanın renkleri, köşeleri ve yazı tipiyle giydirir, düğmeleri ekler. */
    private fun build(view: View, params: WindowManager.LayoutParams, p: OverlayStyle.Palette): Panel {
        view.background = box(p.surface, p.cardRadius, p.stroke)
        style(view.findViewById(R.id.txtTitle), OverlayStyle.TextRole.LABEL, p.onSurface)
        view.findViewById<TextView>(R.id.txtLangBadge).apply {
            style(this, OverlayStyle.TextRole.MICRO, p.onAccentContainer)
            background = box(p.accentContainer, p.corner(24), null)
        }

        view.findViewById<View>(R.id.scrollTranslation).background = box(p.surfaceInner, p.panelRadius, null)
        view.findViewById<View>(R.id.scrollReply).background = box(p.surfaceInner, p.panelRadius, p.accent)
        style(view.findViewById(R.id.txtTurkishTranslation), OverlayStyle.TextRole.BODY, p.onSurface)
        style(view.findViewById(R.id.txtForeignReply), OverlayStyle.TextRole.BODY, p.onSurface)
        style(view.findViewById(R.id.txtReplyTrMeaning), OverlayStyle.TextRole.CAPTION, p.muted)
        view.findViewById<View>(R.id.replyDivider).setBackgroundColor(p.stroke)
        style(view.findViewById(R.id.txtStatusLine), OverlayStyle.TextRole.CAPTION, p.muted)
        view.findViewById<View>(R.id.resizeGrip).background = box(p.hint, 2, null)

        view.findViewById<EditText>(R.id.edtInstruction).apply {
            style(this, OverlayStyle.TextRole.BODY, p.onSurface)
            setHintTextColor(p.hint)
            highlightColor = p.accentContainer
            // Uzun cümle alt satıra geçsin; klavyedeki "bitti" tuşu yine klavyeyi kapatıyor.
            setHorizontallyScrolling(false)
            maxLines = 3
            val radius = p.corner(OverlayStyle.Size.TOUCH)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), box(p.field, radius, p.accent))
                addState(intArrayOf(), box(p.field, radius, p.stroke))
            }
            textCursorDrawable = GradientDrawable().apply {
                setColor(p.accent)
                setSize(dp(2), 0)
            }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        val header = view.findViewById<LinearLayout>(R.id.headerDragArea)
        val touch = dp(OverlayStyle.Size.TOUCH)
        val minimize = OverlayStyle.iconButton(context, p, R.drawable.wac_ic_chevron_up, "Küçült", onClick = {})
        header.addView(minimize, LinearLayout.LayoutParams(touch, touch))
        header.addView(
            OverlayStyle.closeButton(context, p) { closeTopPanel() },
            // Simge 20, dokunma alanı 48: ✕ metin alanının sağ kenarıyla hizalı dursun.
            LinearLayout.LayoutParams(touch, touch).apply { marginEnd = -dp(8) },
        )

        fun button(label: String, tone: OverlayStyle.Tone) = OverlayStyle.button(context, p, label, tone) {}.apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val wide = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
        val writeReply = button("Cevap yaz", OverlayStyle.Tone.PRIMARY)
        val writeToBox = button("Kutuya yaz", OverlayStyle.Tone.PRIMARY).apply { visibility = View.GONE }
        view.findViewById<LinearLayout>(R.id.mainActionRow).apply {
            addView(writeReply, wide())
            addView(writeToBox, wide())
        }
        val half = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        val applyInstruction = button("Cevabı düzelt", OverlayStyle.Tone.NEUTRAL)
        val translateOnly = button("Bunu çevir", OverlayStyle.Tone.NEUTRAL)
        view.findViewById<LinearLayout>(R.id.draftActionRow).apply {
            addView(applyInstruction, half())
            addView(translateOnly, half().apply { marginStart = dp(8) })
        }
        return Panel(view, params, p, minimize, writeReply, writeToBox, applyInstruction, translateOnly)
    }

    /** Klavye açıkken metin alanı kısalıyor ki yazı kutusu ve düğmeler klavyenin üstünde kalsın. */
    private fun applyCardsHeight(open: Panel) {
        val wanted = savedCardsHeightPx ?: (screenHeight * 0.28f).toInt()
        val typing = (open.params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0
        val height = if (typing) wanted.coerceAtMost(dp(110)) else wanted
        open.scrollTranslation.maxHeightPx = height
        open.scrollReply.maxHeightPx = height
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindListeners(open: Panel, panelWidthPx: Int) {
        val view = open.root
        val params = open.params
        val headerDrag = view.findViewById<View>(R.id.headerDragArea)
        val resizeHandle = view.findViewById<View>(R.id.resizeHandle)
        val cardsContainer = view.findViewById<LinearLayout>(R.id.cardsContainer)
        val edt = open.input

        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                setInputFocusable(false)
                true
            } else {
                false
            }
        }

        // 2D dragging inside safe usable window bounds (never overlaps system navigation bar)
        var dragStartX = 0
        var dragStartY = 0
        var touchStartRawX = 0f
        var touchStartRawY = 0f
        headerDrag.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    setInputFocusable(false)
                    dragStartX = params.x
                    dragStartY = params.y
                    touchStartRawX = event.rawX
                    touchStartRawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartRawX).toInt()
                    val dy = (event.rawY - touchStartRawY).toInt()
                    val maxX = (screenWidth - panelWidthPx).coerceAtLeast(0)
                    val maxY = (screenHeight - view.height.coerceAtLeast(dp(80))).coerceAtLeast(0)
                    params.x = (dragStartX + dx).coerceIn(0, maxX)
                    params.y = (dragStartY + dy).coerceIn(0, maxY)
                    savedPanelX = params.x
                    savedPanelY = params.y
                    runCatching { windowManager.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }

        // Bottom vertical resize grip (drag UP to shrink, drag DOWN to expand)
        var resizeStartY = 0f
        var resizeStartHeight = 0
        var resizing = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        resizeHandle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    setInputFocusable(false)
                    resizeStartY = event.rawY
                    resizeStartHeight = cardsContainer.height
                    resizing = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - resizeStartY).toInt()
                    // Yalnız dokunmak ya da metin gelmeden çekmek alanı en küçük boya düşürüyor,
                    // sonraki uzun çeviriler de orada kalıyordu.
                    if (resizeStartHeight == 0 || (!resizing && kotlin.math.abs(dy) < slop)) return@setOnTouchListener true
                    resizing = true
                    val minH = dp(84)
                    val maxH = (screenHeight * 0.56f).toInt().coerceAtLeast(minH + 40)
                    savedCardsHeightPx = (resizeStartHeight + dy).coerceIn(minH, maxH)
                    applyCardsHeight(open)
                    true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }

        val scrollTouchListener = View.OnTouchListener { v, event ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        open.scrollTranslation.setOnTouchListener(scrollTouchListener)
        open.scrollReply.setOnTouchListener(scrollTouchListener)

        edt.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                setInputFocusable(true)
                mainHandler.postDelayed({
                    edt.requestFocus()
                    imm.showSoftInput(edt, InputMethodManager.SHOW_IMPLICIT)
                }, 40)
            }
            false
        }

        edt.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                setInputFocusable(false)
                true
            } else {
                false
            }
        }

        edt.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEND) {
                setInputFocusable(false)
                true
            } else {
                false
            }
        }

        fun submit(action: (String) -> Unit) {
            val txt = edt.text?.toString()?.trim().orEmpty()
            setInputFocusable(false)
            if (txt.isNotEmpty()) action(txt) else setStatus(open, "Kutu boş", isError = true)
        }
        open.applyInstruction.setOnClickListener { submit(onInstructionSubmitted) }
        open.translateOnly.setOnClickListener { submit(onDirectTranslateSubmitted) }

        open.minimize.setOnClickListener {
            setInputFocusable(false)
            setMinimized(open, !open.minimized)
        }

        open.writeReply.setOnClickListener { onWriteReplyRequested() }

        open.writeToBox.setOnClickListener {
            if (latestForeignReply.isNotBlank()) {
                setInputFocusable(false)
                onInsertReplyRequested(latestForeignReply)
            }
        }
    }

    private fun setInputFocusable(focusable: Boolean) {
        val open = panel ?: return
        val params = open.params
        val currentlyFocusable = (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0
        if (currentlyFocusable == focusable) return

        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        params.flags = if (focusable) {
            baseFlags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        } else {
            baseFlags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        applyCardsHeight(open)
        runCatching {
            windowManager.updateViewLayout(open.root, params)
            if (!focusable) {
                imm.hideSoftInputFromWindow(open.input.windowToken, 0)
                open.input.clearFocus()
            }
        }
    }
}

/** İçeriği kadar uzayan, [maxHeightPx]'i geçince içinde kayan alan. */
class MaxHeightScrollView(context: Context, attrs: AttributeSet?) : ScrollView(context, attrs) {
    var maxHeightPx: Int = Int.MAX_VALUE
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Yan yana iki alan eşit boya getirilirken kesin ölçü geliyor; ona karışılmıyor.
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val room = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.AT_MOST) MeasureSpec.getSize(heightMeasureSpec) else Int.MAX_VALUE
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(minOf(room, maxHeightPx, MAX_SIZE), MeasureSpec.AT_MOST))
    }

    private companion object {
        /** MeasureSpec'in taşıyabildiği en büyük ölçü. */
        const val MAX_SIZE = (1 shl 30) - 1
    }
}

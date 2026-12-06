package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.Locale
import kotlin.math.hypot

/**
 * Diğer uygulamaların üstünde açılan kompakt pano paneli.
 *
 * Tek sıra yazısız simge çubuğu (geçmiş, hazır metinler, ara, düzenle, kapat)
 * ve altında sıkı metin listesi. Başlangıçta odak almadan klavyenin hemen
 * üstüne yerleşir; böylece alttaki uygulama ve klavye titremeden açılır.
 * Arama ya da düzenleme açıldığında odak alır, kapanınca geri bırakır.
 * Tek dokunuş doğrudan yapıştırıp kapatır; ~1 saniye basılı tutunca sabitle,
 * düzenle, sil ve akıllı eylemler açılır.
 */
internal object ClipboardPanel {

    private enum class Tab { HISTORY, SNIPPETS }

    private const val LONG_PRESS_MS = 900L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var rootCard: View? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var actionPopup: View? = null

    val showing: Boolean get() = root != null

    /** Düzenlenen satır. */
    private var editingId: String? = null

    fun open(service: AccessibilityService): Boolean {
        if (showing) {
            close(service)
            return true
        }
        // Odak penceresi açmadan doğrudan oku: ek bir geçici pencere açmak
        // klavyeyi ve arka ekranı 1-2 kare titretiyordu.
        ClipboardWatcher.captureNow(service)
        show(service)
        return true
    }

    fun close(service: AccessibilityService, animated: Boolean = true) {
        dismissActionPopup()
        val view = root ?: return
        val card = rootCard
        root = null
        rootCard = null
        windowParams = null
        val remove = { runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }; Unit }
        if (!animated || card == null) remove() else OverlayStyle.animateOut(card, OverlayStyle.Position.BOTTOM, remove)
    }

    private fun dismissActionPopup() {
        val popup = actionPopup ?: return
        actionPopup = null
        runCatching { popup.context.getSystemService(WindowManager::class.java)?.removeView(popup) }
    }

    private fun show(service: AccessibilityService) {
        dismissActionPopup()
        editingId = null
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val p = OverlayStyle.palette(service)
        fun dp(v: Int) = OverlayStyle.dp(service, v)

        // Dışarıya dokununca ve Geri tuşuna basınca kapanan kapsayıcı.
        val frame = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    close(service)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    close(service)
                    return true
                }
                return super.onTouchEvent(event)
            }
        }

        // Kompakt kart: layoutTransition yok, ilk karede sıçrama yapmaz.
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(p.surface)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            elevation = dp(OverlayStyle.Size.ELEVATION_CARD).toFloat()
            setPadding(dp(10), dp(6), dp(10), dp(8))
        }

        var activeTab = Tab.HISTORY
        var searchOpen = false
        var query = ""
        var fillingSnippet: ClipboardSnippet? = null

        lateinit var historyBtn: ImageButton
        lateinit var snippetBtn: ImageButton
        lateinit var searchBtn: ImageButton
        val contentHost = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }

        val searchBox = EditText(service).apply {
            hint = "Ara…"
            setHintTextColor(p.hint)
            setTextColor(p.onSurface)
            textSize = 13.5f
            isSingleLine = true
            background = fieldBg(service, p)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            visibility = View.GONE
        }

        fun syncFocus() {
            val needFocus = searchOpen || editingId != null || fillingSnippet != null
            val lp = windowParams ?: return
            val hasNotFocusable = (lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0
            if (needFocus && hasNotFocusable) {
                lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                runCatching { manager.updateViewLayout(frame, lp) }
            } else if (!needFocus && !hasNotFocusable) {
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                runCatching { manager.updateViewLayout(frame, lp) }
            }
        }

        fun render() {
            contentHost.removeAllViews()
            styleToolbarIcon(historyBtn, p, selected = activeTab == Tab.HISTORY)
            styleToolbarIcon(snippetBtn, p, selected = activeTab == Tab.SNIPPETS)
            styleToolbarIcon(searchBtn, p, selected = searchOpen)
            syncFocus()

            val snippetToFill = fillingSnippet
            if (snippetToFill != null) {
                searchBox.visibility = View.GONE
                renderTemplateFill(service, p, contentHost, snippetToFill, onBack = {
                    fillingSnippet = null
                    render()
                })
                return
            }

            searchBox.visibility = if (searchOpen) View.VISIBLE else View.GONE
            val normQ = if (searchOpen) query.trim().lowercase(Locale.forLanguageTag("tr")) else ""

            if (activeTab == Tab.HISTORY) {
                val all = ClipboardStore.items(service)
                val filtered = if (normQ.isEmpty()) {
                    all
                } else {
                    all.filter { it.text.lowercase(Locale.forLanguageTag("tr")).contains(normQ) }
                }
                if (filtered.isEmpty()) {
                    contentHost.addView(
                        OverlayStyle.text(
                            service,
                            p,
                            OverlayStyle.TextRole.CAPTION,
                            if (all.isEmpty()) "Boş" else "Eşleşme yok",
                            color = p.muted,
                        ).apply { setPadding(dp(6), dp(10), dp(6), dp(10)) },
                    )
                } else {
                    filtered.take(40).forEachIndexed { idx, item ->
                        if (idx > 0) addDivider(service, p, contentHost)
                        contentHost.addView(buildHistoryRow(service, p, item, onRefresh = { render() }))
                    }
                }
            } else {
                val all = ClipboardStore.snippets(service)
                val filtered = if (normQ.isEmpty()) {
                    all
                } else {
                    all.filter {
                        it.title.lowercase(Locale.forLanguageTag("tr")).contains(normQ) ||
                            it.body.lowercase(Locale.forLanguageTag("tr")).contains(normQ)
                    }
                }
                if (filtered.isEmpty()) {
                    contentHost.addView(
                        OverlayStyle.text(
                            service,
                            p,
                            OverlayStyle.TextRole.CAPTION,
                            if (all.isEmpty()) "Boş" else "Eşleşme yok",
                            color = p.muted,
                        ).apply { setPadding(dp(6), dp(10), dp(6), dp(10)) },
                    )
                } else {
                    filtered.forEachIndexed { idx, snippet ->
                        if (idx > 0) addDivider(service, p, contentHost)
                        contentHost.addView(
                            buildSnippetRow(service, p, snippet, onFill = {
                                fillingSnippet = snippet
                                render()
                            }),
                        )
                    }
                }
            }
        }

        // En üstte tek sıra, tamamen metinsiz simge düğmeleri.
        val toolbar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        historyBtn = toolbarIcon(service, p, R.drawable.mz_ic_clock, "Geçmiş") {
            if (activeTab != Tab.HISTORY) {
                dismissActionPopup()
                activeTab = Tab.HISTORY
                fillingSnippet = null
                editingId = null
                render()
            }
        }
        snippetBtn = toolbarIcon(service, p, R.drawable.mz_ic_text, "Hazır metinler") {
            if (activeTab != Tab.SNIPPETS) {
                dismissActionPopup()
                activeTab = Tab.SNIPPETS
                fillingSnippet = null
                editingId = null
                render()
            }
        }
        searchBtn = toolbarIcon(service, p, R.drawable.mz_ic_search, "Ara") {
            searchOpen = !searchOpen
            if (!searchOpen) {
                query = ""
                searchBox.setText("")
            }
            render()
            if (searchOpen) {
                searchBox.post {
                    searchBox.requestFocus()
                    service.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        ?.showSoftInput(searchBox, 0)
                }
            }
        }
        val manageBtn = toolbarIcon(service, p, R.drawable.mz_ic_edit, "Pano ayarları") {
            close(service, animated = false)
            OverlayStyle.openApp(service, MerkezDeepLink.Route.CLIPBOARD)
        }
        val closeBtn = toolbarIcon(service, p, R.drawable.mz_ic_close, "Kapat") {
            close(service)
        }

        val gap = dp(4)
        toolbar.addView(historyBtn)
        toolbar.addView(snippetBtn, toolbarLp(dp(36), gap))
        toolbar.addView(searchBtn, toolbarLp(dp(36), gap))
        toolbar.addView(View(service), LinearLayout.LayoutParams(0, 1, 1f))
        toolbar.addView(manageBtn)
        toolbar.addView(closeBtn, toolbarLp(dp(36), gap))
        card.addView(toolbar)

        searchBox.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    render()
                }
            },
        )
        card.addView(
            searchBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(4)
            },
        )

        // Kompakt liste yüksekliği: ekranın en fazla %32'si.
        val maxScrollH = (service.resources.displayMetrics.heightPixels * 0.32f).toInt()
        val scroll = object : ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val capped = MeasureSpec.makeMeasureSpec(maxScrollH, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, capped)
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(contentHost)
        }
        card.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        val sidePad = dp(10)
        frame.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(sidePad, 0, sidePad, 0)
            },
        )

        // Klavye açıksa ilk kareden itibaren klavyenin hemen üstüne yerleş:
        // sonradan yukarı sıçrama ve ekran titremesi olmaz.
        val metrics = service.resources.displayMetrics
        val kbOffset = keyboardBottomOffset(service, metrics.heightPixels)
        val bottomY = if (kbOffset > 0) kbOffset + dp(6) else OverlayStyle.navBarHeight(service) + dp(10)

        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = bottomY
        }
        windowParams = params

        render()

        // Yumuşak giriş: eklenmeden önce saydam, ilk karede kibarca süzülür.
        card.alpha = 0f
        card.translationY = dp(10).toFloat()
        val added = runCatching { manager.addView(frame, params) }.isSuccess
        if (!added) {
            windowParams = null
            return
        }
        root = frame
        rootCard = card
        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(150L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /** Klavye açıksa ekranın altından klavyenin üst kenarına kadar olan piksel yüksekliği. */
    private fun keyboardBottomOffset(service: AccessibilityService, screenH: Int): Int {
        val ime = runCatching { service.windows }.getOrNull()
            ?.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?: return 0
        val rect = Rect()
        ime.getBoundsInScreen(rect)
        if (rect.height() <= 0 || rect.top <= 0) return 0
        return (screenH - rect.top).coerceAtLeast(0)
    }

    private fun toolbarLp(size: Int, startMargin: Int) =
        LinearLayout.LayoutParams(size, size).apply { marginStart = startMargin }

    private fun toolbarIcon(
        service: Context,
        p: OverlayStyle.Palette,
        @DrawableRes icon: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageButton {
        val size = OverlayStyle.dp(service, 36)
        val pad = OverlayStyle.dp(service, 8)
        return ImageButton(service).apply {
            setImageResource(icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            contentDescription = description
            layoutParams = LinearLayout.LayoutParams(size, size)
            setOnClickListener { onClick() }
            styleToolbarIcon(this, p, selected = false)
        }
    }

    private fun styleToolbarIcon(btn: ImageButton, p: OverlayStyle.Palette, selected: Boolean) {
        btn.imageTintList = ColorStateList.valueOf(if (selected) p.onAccentContainer else p.muted)
        btn.background = RippleDrawable(
            ColorStateList.valueOf(p.ripple),
            if (selected) GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(p.accentContainer) } else null,
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF000000.toInt()) },
        )
    }

    private fun buildHistoryRow(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        item: ClipboardItem,
        onRefresh: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val editing = editingId == item.id
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }

        if (editing) {
            val field = EditText(service).apply {
                setText(item.text)
                setSelection(item.text.length)
                setTextColor(p.onSurface)
                textSize = 13.5f
                maxLines = 5
                background = fieldBg(service, p)
                setPadding(dp(10), dp(7), dp(10), dp(7))
            }
            container.addView(field)
            val row = OverlayStyle.wrapRow(service, OverlayStyle.Space.XS)
            row.addView(
                OverlayStyle.button(service, p, "Kaydet", OverlayStyle.Tone.PRIMARY) {
                    ClipboardStore.updateText(service, item.id, field.text.toString())
                    editingId = null
                    onRefresh()
                },
            )
            row.addView(
                OverlayStyle.chip(service, p, "Vazgeç") {
                    editingId = null
                    onRefresh()
                },
            )
            container.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(4)
                },
            )
            field.post {
                field.requestFocus()
                service.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    ?.showSoftInput(field, 0)
            }
            return container
        }

        // Metin + sağ üst köşede ufacık zaman göstergesi.
        val bodyArea = FrameLayout(service).apply {
            background = OverlayStyle.ripple(p, dp(10).toFloat())
            setPadding(dp(8), dp(7), dp(8), dp(7))
        }

        val timeStr = buildString {
            if (item.pinned) append("★ ")
            append(relativeTime(item.timestamp))
        }
        val textView = TextView(service).apply {
            text = item.text
            setTextColor(p.onSurface)
            textSize = 13.5f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, dp(42), 0)
        }
        val timeView = TextView(service).apply {
            text = timeStr
            setTextColor(if (item.pinned) p.accent else p.muted)
            textSize = 9.5f
            alpha = if (item.pinned) 0.9f else 0.65f
            maxLines = 1
        }
        bodyArea.addView(
            textView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        bodyArea.addView(
            timeView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END),
        )

        // Tek tık: direkt yapıştır ve kapat.
        // ~1 saniye basılı tutunca hafif titreşim; bırakınca küçük açılır kutucuk.
        attachTapAndLongPress(
            view = bodyArea,
            onTap = {
                GestureFeedback.tick(service)
                pasteAndClose(service, item.text)
            },
            onLongReady = {
                GestureFeedback.vibrateOnce(service, 25L)
            },
            onLongRelease = {
                showActionPopup(service, p, bodyArea, item, onRefresh)
            },
        )

        container.addView(bodyArea)
        return container
    }

    /**
     * Satırın üzerinde/yanında açılan küçük eylem kutucuğu: Sabitle, Düzenle, Sil
     * ve varsa akıllı eylemler. Listeyi kaydırmaz; dışına dokununca kapanır.
     */
    private fun showActionPopup(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        anchor: View,
        item: ClipboardItem,
        onRefresh: () -> Unit,
    ) {
        dismissActionPopup()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        fun dp(v: Int) = OverlayStyle.dp(service, v)

        val menu = object : LinearLayout(service) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    dismissActionPopup()
                    return true
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(p.surface)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            elevation = dp(12).toFloat()
            setPadding(dp(6), dp(6), dp(6), dp(6))
            minimumWidth = dp(148)
        }

        fun addItem(@DrawableRes icon: Int, label: String, danger: Boolean = false, onClick: () -> Unit) {
            val row = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = OverlayStyle.ripple(p, dp(10).toFloat())
                setPadding(dp(10), dp(8), dp(14), dp(8))
                setOnClickListener {
                    dismissActionPopup()
                    onClick()
                }
            }
            val tint = if (danger) p.danger else p.onSurface
            row.addView(
                ImageView(service).apply {
                    setImageResource(icon)
                    imageTintList = ColorStateList.valueOf(tint)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) },
            )
            row.addView(
                TextView(service).apply {
                    text = label
                    setTextColor(tint)
                    textSize = 13.5f
                    maxLines = 1
                },
            )
            menu.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        addItem(R.drawable.mz_ic_pin, if (item.pinned) "Sabitlemeyi kaldır" else "Sabitle") {
            ClipboardStore.togglePin(service, item.id)
            onRefresh()
        }
        addItem(R.drawable.mz_ic_edit, "Düzenle") {
            editingId = item.id
            onRefresh()
        }
        addItem(R.drawable.mz_ic_trash, "Sil", danger = true) {
            ClipboardStore.deleteItem(service, item.id)
            onRefresh()
        }

        ClipboardStore.detectTags(item.text).forEach { tag ->
            when (tag) {
                is ClipboardTag.Phone -> {
                    addItem(R.drawable.mz_ic_phone, "Ara") {
                        close(service, animated = false)
                        launchIntent(service, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${tag.normalized}")))
                    }
                    addItem(R.drawable.mz_ic_chat, "WhatsApp") {
                        close(service, animated = false)
                        launchIntent(
                            service,
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${ScreenNumbers.forWhatsApp(tag.normalized)}")),
                        )
                    }
                }
                is ClipboardTag.Iban -> addItem(R.drawable.mz_ic_copy, "IBAN kopyala") {
                    copyOnly(service, tag.iban, "IBAN kopyalandı")
                }
                is ClipboardTag.Url -> addItem(R.drawable.mz_ic_text, "Bağlantıyı aç") {
                    close(service, animated = false)
                    launchIntent(service, Intent(Intent.ACTION_VIEW, Uri.parse(tag.url)))
                }
                is ClipboardTag.Address -> addItem(R.drawable.mz_ic_search, "Haritada aç") {
                    close(service, animated = false)
                    launchIntent(service, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(tag.query)}")))
                }
            }
        }

        menu.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val metrics = service.resources.displayMetrics
        val popupW = menu.measuredWidth
        val popupH = menu.measuredHeight
        val margin = dp(12)
        val x = (loc[0] + anchor.width - popupW).coerceIn(margin, (metrics.widthPixels - popupW - margin).coerceAtLeast(margin))
        val above = loc[1] - popupH - dp(4)
        val y = if (above > dp(24)) above else (loc[1] + anchor.height + dp(4)).coerceAtMost((metrics.heightPixels - popupH - margin).coerceAtLeast(margin))

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

        menu.alpha = 0f
        menu.scaleX = 0.92f
        menu.scaleY = 0.92f
        val added = runCatching { manager.addView(menu, lp) }.isSuccess
        if (!added) return
        actionPopup = menu
        menu.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(130L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /**
     * Özel ~1 saniyelik uzun basış dinleyicisi: kaydırma (scroll) sırasında
     * tetiklenmez; parmak hareket etmeden 900ms durunca [onLongReady] titreşim
     * verir, parmağı bırakınca [onLongRelease] açılır kutucuğu gösterir.
     */
    private fun attachTapAndLongPress(
        view: View,
        onTap: () -> Unit,
        onLongReady: () -> Unit,
        onLongRelease: () -> Unit,
    ) {
        val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        var downX = 0f
        var downY = 0f
        var moved = false
        var longReady = false
        val runnable = Runnable {
            longReady = true
            onLongReady()
        }
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    moved = false
                    longReady = false
                    v.isPressed = true
                    mainHandler.postDelayed(runnable, LONG_PRESS_MS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && hypot(ev.rawX - downX, ev.rawY - downY) > slop) {
                        moved = true
                        v.isPressed = false
                        mainHandler.removeCallbacks(runnable)
                    }
                    false
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(runnable)
                    v.isPressed = false
                    if (!moved) {
                        if (longReady) onLongRelease() else onTap()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(runnable)
                    v.isPressed = false
                    false
                }
                else -> false
            }
        }
    }

    private fun buildSnippetRow(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        snippet: ClipboardSnippet,
        onFill: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val placeholders = ClipboardStore.extractPlaceholders(snippet.body)
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = OverlayStyle.ripple(p, dp(10).toFloat())
            setPadding(dp(8), dp(7), dp(8), dp(7))
            setOnClickListener {
                GestureFeedback.tick(service)
                if (placeholders.isEmpty()) {
                    pasteAndClose(service, snippet.body)
                } else {
                    onFill()
                }
            }
        }
        row.addView(
            TextView(service).apply {
                text = snippet.title
                setTextColor(p.onSurface)
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        row.addView(
            TextView(service).apply {
                text = snippet.body
                setTextColor(p.muted)
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            },
        )
        return row
    }

    private fun renderTemplateFill(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        host: LinearLayout,
        snippet: ClipboardSnippet,
        onBack: () -> Unit,
    ) {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        host.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.TITLE, snippet.title).apply {
                setPadding(dp(4), dp(2), dp(4), dp(6))
            },
        )
        val placeholders = ClipboardStore.extractPlaceholders(snippet.body)
        val inputs = linkedMapOf<String, EditText>()
        placeholders.forEach { field ->
            val edit = EditText(service).apply {
                hint = field
                setHintTextColor(p.hint)
                setTextColor(p.onSurface)
                textSize = 13.5f
                isSingleLine = true
                background = fieldBg(service, p)
                setPadding(dp(12), dp(7), dp(12), dp(7))
            }
            inputs[field] = edit
            host.addView(
                edit,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(4)
                },
            )
        }
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        row.addView(
            OverlayStyle.button(service, p, "Geri", OverlayStyle.Tone.NEUTRAL) { onBack() },
        )
        row.addView(
            OverlayStyle.button(service, p, "Yapıştır", OverlayStyle.Tone.PRIMARY) {
                val values = inputs.mapValues { it.value.text?.toString().orEmpty().trim() }
                val filled = ClipboardStore.fillTemplate(snippet.body, values)
                pasteAndClose(service, filled)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(OverlayStyle.Space.XS) }
            },
        )
        host.addView(row)
    }

    /** Panoya koyar, paneli kapatır ve aktif kutuya yapıştırır. */
    private fun pasteAndClose(service: AccessibilityService, text: String) {
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ClipboardWatcher.suppressNext(text)
        cm?.setPrimaryClip(ClipData.newPlainText("MyUygulama", text))
        val wasFocusable = windowParams?.let { (it.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0 } ?: false
        close(service, animated = false)
        // Panel odak almadıysa kutu zaten odakta: kısa gecikmeyle anında yapıştır.
        mainHandler.postDelayed({
            val pasted = pasteIntoFocusedField(service, text)
            if (!pasted) {
                OverlayStyle.toast(service, "Kopyalandı")
            }
        }, if (wasFocusable) 200L else 60L)
    }

    /**
     * Önce sistemin yapıştırması; bazı uygulamalar (WhatsApp'ın bazı sürümleri)
     * bunu reddediyor, o zaman metin imlecin yerine doğrudan yazılıyor.
     */
    private fun pasteIntoFocusedField(service: AccessibilityService, text: String): Boolean {
        val focused = findFocusedEditable(service) ?: return false
        if (runCatching { focused.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)) return true
        // Boş kutuda "Mesaj" gibi ipucu yazısı metin sanılmasın.
        val current = if (android.os.Build.VERSION.SDK_INT >= 26 && focused.isShowingHintText) {
            ""
        } else {
            focused.text?.toString().orEmpty()
        }
        val start = focused.textSelectionStart.takeIf { it in 0..current.length } ?: current.length
        val end = focused.textSelectionEnd.takeIf { it in start..current.length } ?: start
        val merged = current.substring(0, start) + text + current.substring(end)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged)
        }
        val ok = runCatching { focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        if (ok) {
            val caret = android.os.Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start + text.length)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, start + text.length)
            }
            runCatching { focused.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, caret) }
        }
        return ok
    }

    private fun findFocusedEditable(service: AccessibilityService): AccessibilityNodeInfo? {
        runCatching { service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
            .getOrNull()
            ?.takeIf { it.isEditable && !it.isPassword }
            ?.let { return it }

        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
        for (r in roots) {
            val f = runCatching { r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            if (f != null && f.isEditable && !f.isPassword) return f
        }
        return null
    }

    private fun copyOnly(service: AccessibilityService, text: String, toast: String) {
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ClipboardWatcher.suppressNext(text)
        cm?.setPrimaryClip(ClipData.newPlainText("MyUygulama", text))
        OverlayStyle.toast(service, toast)
    }

    private fun launchIntent(service: AccessibilityService, intent: Intent) {
        runCatching {
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun addDivider(service: AccessibilityService, p: OverlayStyle.Palette, parent: LinearLayout) {
        parent.addView(
            View(service).apply {
                setBackgroundColor(p.stroke)
                alpha = 0.5f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, OverlayStyle.dp(service, 1))),
        )
    }

    private fun fieldBg(context: Context, p: OverlayStyle.Palette) =
        GradientDrawable().apply {
            cornerRadius = OverlayStyle.dp(context, 12).toFloat()
            setColor(p.field)
            setStroke(maxOf(1, OverlayStyle.dp(context, 1)), p.stroke)
        }

    private fun relativeTime(ts: Long): String {
        if (ts <= 0L) return ""
        val diffSec = ((System.currentTimeMillis() - ts) / 1_000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "şimdi"
            diffSec < 3_600L -> "${diffSec / 60L} dk"
            diffSec < 86_400L -> "${diffSec / 3_600L} sa"
            else -> "${diffSec / 86_400L} g"
        }
    }
}

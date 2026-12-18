package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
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
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.Locale
import kotlin.math.hypot

/**
 * Ekranın alt ~%35'ini (klavyenin bulunduğu alanı) kaplayan kompakt pano paneli.
 *
 * Üstte tek sıra küçük simge çubuğu: Geçmiş, Hazır ifadeler, Ekran görüntüleri,
 * Ara, (hazır ifadelerde) Ekle, Ayarlar ve Kapat. Altında son 10 görselin
 * yana kayan küçük şeridi (bkz. [loadImageStrip]).
 * Tek dokunuş doğrudan yapıştırıp kapatır; ~1 sn basılı tutup bırakınca küçük
 * açılır kutucukta Sabitle, Düzenle, Sil ve akıllı eylemler çıkar.
 * Pano butonuna tekrar basınca (dış dokunuşla kapanmanın hemen ardından) geri
 * açılmaz, tek dokunuşla kapanır.
 */
internal object ClipboardPanel {

    private enum class Tab { HISTORY, SNIPPETS, IMAGES }

    private const val LONG_PRESS_MS = 550L
    private const val REOPEN_GUARD_MS = 320L
    private const val PANEL_SIDE_PAD = 14
    private const val CARD_PAD_H = 10
    private const val STRIP_COUNT = 10
    // 3,5 resim: 4,5'te küçük kalıyordu (kullanıcı 2026-12-13: "3 artı sonuncusu yarım").
    private const val STRIP_VISIBLE = 3.5f
    private const val STRIP_GAP = 6
    private const val STRIP_THUMB_H = 72

    /** Şerit dolunca görünürlüğü o anki sekmeye göre yeniden ayarlansın. */
    private var onStripLoaded: (() -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var rootCard: View? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var actionPopup: View? = null
    private var lastClosedAt = 0L

    val showing: Boolean get() = root != null

    private var editingId: String? = null
    private var editingSnippetId: String? = null
    private var addingSnippet: Boolean = false

    fun open(service: AccessibilityService): Boolean {
        if (showing) {
            close(service)
            return true
        }
        // Dışarı dokunuş (Pano butonuna tekrar basma) paneli az önce kapattıysa
        // aynı dokunuşun ACTION_UP'ı paneli geri açmasın.
        if (SystemClock.uptimeMillis() - lastClosedAt < REOPEN_GUARD_MS) return true
        // Panel açılırken son kopya okunuyor: kopyalama düğmesi tanınmayan
        // uygulamaların (Claude gibi) kopyası da böylece listeye giriyor. Arkadaki
        // uygulama panoyu okuyamadığı için önce bir anlığına odak alınıyor; düz
        // captureNow burada hep boş dönüyordu (kullanıcı 2026-12-14).
        ClipboardWatcher.readWithFocus(service) { if (!showing) show(service) }
        return true
    }

    fun close(service: AccessibilityService, animated: Boolean = true) {
        dismissActionPopup()
        val view = root ?: return
        val card = rootCard
        root = null
        rootCard = null
        windowParams = null
        onStripLoaded = null
        lastClosedAt = SystemClock.uptimeMillis()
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
        editingSnippetId = null
        addingSnippet = false
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val p = OverlayStyle.palette(service)
        fun dp(v: Int) = OverlayStyle.dp(service, v)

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
                    // Yazı girilirken klavyeye dokunmak da "dışarı" sayılıyor;
                    // panel kapanıp yazılan gidiyordu (kullanıcı 2026-12-09).
                    if (hasWindowFocus()) return true
                    close(service)
                    return true
                }
                return super.onTouchEvent(event)
            }
        }

        // Tok, yarı saydam buzlu cam zemin: arkası çok gözükmesin, pencere gibi dursun.
        val frostedBg = android.graphics.Color.argb(
            238,
            android.graphics.Color.red(p.surface),
            android.graphics.Color.green(p.surface),
            android.graphics.Color.blue(p.surface),
        )
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(frostedBg)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            elevation = dp(OverlayStyle.Size.ELEVATION_CARD).toFloat()
            setPadding(dp(CARD_PAD_H), dp(5), dp(CARD_PAD_H), dp(6))
        }

        var activeTab = Tab.HISTORY
        var searchOpen = false
        var query = ""
        var fillingSnippet: ClipboardSnippet? = null

        lateinit var historyBtn: ImageButton
        lateinit var snippetBtn: ImageButton
        lateinit var imagesBtn: ImageButton
        lateinit var searchBtn: ImageButton
        lateinit var addSnippetBtn: ImageButton
        lateinit var clearBtn: ImageButton
        val contentHost = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        // Şerit yana kayar; resimler azken de en yenisi sağ kenara yaslansın
        // diye satır görünür alanı dolduruyor ve içeriği sağa topluyor.
        val imageStrip = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val stripScroller = HorizontalScrollView(service).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = true
            visibility = View.GONE
            addView(imageStrip, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        // Açılışta en sağda (en yenide) dursun. Şerit ilk kez görünür olunca
        // ya da resimler gelince genişlik değişiyor; o anki kaydırmayı sona
        // taşımak yalnız genişlik değiştiğinde yapılıyor ki kullanıcının
        // geriye kaydırdığı yer bozulmasın.
        imageStrip.addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) stripScroller.post { stripScroller.scrollTo(v.width, 0) }
        }

        val searchBox = EditText(service).apply {
            hint = "Ara…"
            setHintTextColor(p.hint)
            setTextColor(p.onSurface)
            textSize = 13f
            isSingleLine = true
            background = fieldBg(service, p)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            visibility = View.GONE
        }

        fun syncFocus() {
            val needFocus = searchOpen || editingId != null || editingSnippetId != null || addingSnippet || fillingSnippet != null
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

        fun syncStrip() {
            // Görsel sekmesinde aynı resimler zaten büyük; yazı girilirken de
            // yer daralıyor. Şerit boşsa (izin/görsel yok) hiç görünmez.
            val wanted = activeTab != Tab.IMAGES && fillingSnippet == null && !addingSnippet &&
                editingId == null && editingSnippetId == null
            stripScroller.visibility = if (wanted && imageStrip.childCount > 0) View.VISIBLE else View.GONE
        }

        fun render() {
            contentHost.removeAllViews()
            styleToolbarIcon(historyBtn, p, selected = activeTab == Tab.HISTORY)
            styleToolbarIcon(snippetBtn, p, selected = activeTab == Tab.SNIPPETS)
            styleToolbarIcon(imagesBtn, p, selected = activeTab == Tab.IMAGES)
            styleToolbarIcon(searchBtn, p, selected = searchOpen)
            addSnippetBtn.visibility = if (activeTab == Tab.SNIPPETS) View.VISIBLE else View.GONE
            styleToolbarIcon(addSnippetBtn, p, selected = addingSnippet)
            searchBtn.visibility = if (activeTab == Tab.IMAGES) View.GONE else View.VISIBLE
            // Silme yalnız geçmişte: hazır ifadeler ve ekran görüntüleri ayrı.
            clearBtn.visibility = if (activeTab == Tab.HISTORY) View.VISIBLE else View.GONE
            syncStrip()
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

            if (activeTab == Tab.IMAGES) {
                searchBox.visibility = View.GONE
                renderScreenshots(service, p, contentHost)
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
                        ).apply { setPadding(dp(6), dp(8), dp(6), dp(8)) },
                    )
                } else {
                    // Düzenlenen kopya tam genişlikte, ızgaranın üstünde.
                    filtered.firstOrNull { it.id == editingId }?.let { item ->
                        contentHost.addView(buildHistoryRow(service, p, item, onRefresh = { render() }))
                    }
                    contentHost.addView(
                        buildHistoryGrid(service, p, filtered.take(40).filter { it.id != editingId }, onRefresh = { render() }),
                    )
                }
            } else {
                if (addingSnippet) {
                    contentHost.addView(
                        buildSnippetEditor(service, p, existing = null, onDone = {
                            addingSnippet = false
                            render()
                        }),
                    )
                }
                val all = ClipboardStore.snippets(service)
                val filtered = if (normQ.isEmpty()) {
                    all
                } else {
                    all.filter {
                        it.title.lowercase(Locale.forLanguageTag("tr")).contains(normQ) ||
                            it.body.lowercase(Locale.forLanguageTag("tr")).contains(normQ)
                    }
                }
                if (filtered.isEmpty() && !addingSnippet) {
                    contentHost.addView(
                        OverlayStyle.text(
                            service,
                            p,
                            OverlayStyle.TextRole.CAPTION,
                            if (all.isEmpty()) "Boş" else "Eşleşme yok",
                            color = p.muted,
                        ).apply { setPadding(dp(6), dp(8), dp(6), dp(8)) },
                    )
                } else {
                    // Hazır ifadeler de kutulu (kullanıcı 2026-12-13); düzenlenen
                    // ifadenin formu tam genişlikte, ızgaranın üstünde.
                    filtered.firstOrNull { it.id == editingSnippetId }?.let { snippet ->
                        contentHost.addView(
                            buildSnippetRow(service, p, snippet, onFill = {}, onRefresh = { render() }),
                        )
                    }
                    val cards = filtered.filter { it.id != editingSnippetId }.map { snippet ->
                        buildSnippetCard(
                            service = service,
                            p = p,
                            snippet = snippet,
                            onFill = {
                                fillingSnippet = snippet
                                render()
                            },
                            onRefresh = { render() },
                        )
                    }
                    contentHost.addView(masonry(service, cards))
                }
            }
        }

        // En üstte tek sıra çok küçük simge düğmeleri (28dp).
        val toolbar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(2))
        }
        historyBtn = toolbarIcon(service, p, R.drawable.mz_ic_clock, "Geçmiş") {
            if (activeTab != Tab.HISTORY) {
                dismissActionPopup()
                activeTab = Tab.HISTORY
                fillingSnippet = null
                editingId = null
                editingSnippetId = null
                addingSnippet = false
                render()
            }
        }
        snippetBtn = toolbarIcon(service, p, R.drawable.mz_ic_pin, "Hazır ifadeler") {
            if (activeTab != Tab.SNIPPETS) {
                dismissActionPopup()
                activeTab = Tab.SNIPPETS
                fillingSnippet = null
                editingId = null
                editingSnippetId = null
                addingSnippet = false
                render()
            }
        }
        imagesBtn = toolbarIcon(service, p, R.drawable.mz_ic_image, "Ekran görüntüleri") {
            if (activeTab != Tab.IMAGES) {
                dismissActionPopup()
                activeTab = Tab.IMAGES
                fillingSnippet = null
                editingId = null
                editingSnippetId = null
                addingSnippet = false
                searchOpen = false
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
                OverlayStyle.showKeyboardWhenFocused(searchBox)
            }
        }
        addSnippetBtn = toolbarIcon(service, p, R.drawable.mz_ic_add, "Yeni ifade") {
            addingSnippet = !addingSnippet
            editingSnippetId = null
            render()
        }
        // Tümünü sil: yalnız çöp kutusu simgesi (kullanıcı 2026-12-16). Yanlışlıkla bütün geçmiş
        // gitmesin diye ilk basış simgeyi kırmızıya çeviriyor, 3 sn içinde ikinci basış siliyor.
        // Sabitlenenler kalıyor.
        var clearArmed = false
        val disarm = Runnable {
            clearArmed = false
            styleToolbarIcon(clearBtn, p, selected = false)
        }
        clearBtn = toolbarIcon(service, p, R.drawable.mz_ic_trash, "Tümünü sil") {
            if (!clearArmed) {
                clearArmed = true
                clearBtn.imageTintList = ColorStateList.valueOf(p.danger)
                clearBtn.postDelayed(disarm, 3_000L)
            } else {
                clearBtn.removeCallbacks(disarm)
                disarm.run()
                dismissActionPopup()
                ClipboardStore.clearUnpinned(service)
                render()
            }
        }
        val manageBtn = toolbarIcon(service, p, R.drawable.mz_ic_edit, "Pano ayarları") {
            close(service, animated = false)
            OverlayStyle.openApp(service, MerkezDeepLink.Route.CLIPBOARD)
        }
        val closeBtn = toolbarIcon(service, p, R.drawable.mz_ic_close, "Kapat") {
            close(service)
        }

        val btnSize = dp(28)
        val gap = dp(2)
        // Bütün düğmeler sağda: sağ elin başparmağına yakın (kullanıcı 2026-12-13).
        // Sekmeye göre gizlenip açılan Ekle ve Ara en solda: onlar kaybolunca
        // yalnız sol taraf kayıyor, sekme düğmeleri hep aynı yerde kalıyor
        // (kullanıcı 2026-12-13: "değişecek olanlar solda dursun").
        toolbar.addView(View(service), LinearLayout.LayoutParams(0, 1, 1f))
        toolbar.addView(addSnippetBtn, toolbarLp(btnSize, 0))
        toolbar.addView(searchBtn, toolbarLp(btnSize, gap))
        toolbar.addView(clearBtn, toolbarLp(btnSize, gap))
        toolbar.addView(historyBtn, toolbarLp(btnSize, dp(10)))
        toolbar.addView(snippetBtn, toolbarLp(btnSize, gap))
        toolbar.addView(imagesBtn, toolbarLp(btnSize, gap))
        toolbar.addView(manageBtn, toolbarLp(btnSize, dp(10)))
        toolbar.addView(closeBtn, toolbarLp(btnSize, gap))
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
                bottomMargin = dp(3)
            },
        )

        card.addView(
            stripScroller,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(4)
            },
        )
        // Tam render değil: o an yazılan bir düzenleme kutusu sıfırlanmasın.
        onStripLoaded = { syncStrip() }

        // Klavyenin birebir üstüne (katman gibi) oturacak yükseklik:
        // klavye açıksa klavyenin yüksekliği kadar, kapalıysa ekranın %35'i.
        val metrics = service.resources.displayMetrics
        val navBar = OverlayStyle.navBarHeight(service)
        val kbHeight = keyboardAreaHeight(service, metrics.heightPixels, navBar)
        val panelHeight = if (kbHeight > 0) kbHeight else (metrics.heightPixels * 0.35f).toInt()
        val scroll = ScrollView(service).apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(contentHost)
        }
        card.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        val sidePad = dp(PANEL_SIDE_PAD)
        frame.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, panelHeight).apply {
                setMargins(sidePad, 0, sidePad, 0)
            },
        )

        val bottomY = navBar + dp(10)
        // Arka plan bulanıklığı yok (kullanıcı 2026-12-09: "bulanıklaşmasının
        // hiçbir anlamı yok, kaldır"): bütün ekranı, gezinme düğmelerini de
        // bir süre sonra bulanıklaştırıyordu.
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
        loadImageStrip(service, p, imageStrip)

        card.alpha = 0f
        card.translationY = dp(8).toFloat()
        val added = runCatching { manager.addView(frame, params) }.isSuccess
        if (!added) {
            windowParams = null
            return
        }
        root = frame
        rootCard = card
        // Kenar şeritleri panelin üstüne: panel açıkken de kenar hareketleri çalışsın
        // (kullanıcı 2026-12-18: "pano aktifse kenar hareketleri kullanılmıyor").
        QuickCursorService.raise()
        // Panel klavyenin yerine oturuyor; hazır metin yazarken kendi klavyemiz
        // açılınca ikisi üst üste biniyordu, yazılan ve Kaydet görünmüyordu
        // (kullanıcı 2026-12-09). Yalnız panel odaktayken klavyenin üstüne çıkıyor.
        OverlayStyle.liftAboveKeyboard(frame, service, onlyWhenFocused = true)
        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(140L)
            .setInterpolator(DecelerateInterpolator())
            .start()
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
        val size = OverlayStyle.dp(service, 28)
        val pad = OverlayStyle.dp(service, 6)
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

    /**
     * Google Keep görünümü (kullanıcı 2026-12-13): iki sütun, yuvarlak köşeli
     * kutular. Her kutu metni kadar uzuyor; kutu sıradaki en kısa sütuna
     * konuyor, böylece kısa metinlerin yanında boşluk kalmıyor. Sıra yine
     * en yeniden eskiye, soldan sağa ve yukarıdan aşağı okunuyor.
     */
    private fun buildHistoryGrid(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        items: List<ClipboardItem>,
        onRefresh: () -> Unit,
    ): View = masonry(service, items.map { buildHistoryCard(service, p, it, onRefresh) })

    /** Kutuları iki sütuna dizer; her kutu o an daha kısa olan sütuna gider. */
    private fun masonry(service: AccessibilityService, cards: List<View>): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val gap = dp(6)
        val grid = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        grid.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        grid.addView(
            right,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = gap },
        )
        val column = ((panelContentWidth(service) - gap) / 2).coerceAtLeast(dp(80))
        var leftH = 0
        var rightH = 0
        cards.forEach { card ->
            card.measure(
                View.MeasureSpec.makeMeasureSpec(column, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = gap }
            if (leftH <= rightH) {
                left.addView(card, lp)
                leftH += card.measuredHeight + gap
            } else {
                right.addView(card, lp)
                rightH += card.measuredHeight + gap
            }
        }
        return grid
    }

    /** Kutunun yuvarlak köşeli zemini ve dokunuş dalgası. */
    private fun cardBackground(service: AccessibilityService, p: OverlayStyle.Palette): android.graphics.drawable.Drawable {
        val radius = OverlayStyle.dp(service, 14).toFloat()
        val shape = GradientDrawable().apply {
            cornerRadius = radius
            setColor(p.surfaceInner)
            setStroke(maxOf(1, OverlayStyle.dp(service, 1) / 2 + 1), (p.stroke and 0x00FFFFFF) or 0x55000000)
        }
        val mask = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFFFFFFFF.toInt())
        }
        return RippleDrawable(
            android.content.res.ColorStateList.valueOf((p.onSurface and 0x00FFFFFF) or 0x1F000000),
            shape,
            mask,
        )
    }

    /** Hazır ifade kutusu: başlık kalın, altında metnin ilk satırları. */
    private fun buildSnippetCard(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        snippet: ClipboardSnippet,
        onFill: () -> Unit,
        onRefresh: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val placeholders = ClipboardStore.extractPlaceholders(snippet.body)
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(service, p)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        card.addView(
            TextView(service).apply {
                text = snippet.title
                setTextColor(p.onSurface)
                textSize = 13.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                includeFontPadding = false
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        if (snippet.body.isNotBlank()) {
            card.addView(
                TextView(service).apply {
                    text = snippet.body
                    setTextColor(p.muted)
                    textSize = 12.5f
                    includeFontPadding = false
                    maxLines = 6
                    ellipsize = TextUtils.TruncateAt.END
                    setLineSpacing(dp(2).toFloat(), 1f)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(4)
                },
            )
        }
        attachTapAndLongPress(
            view = card,
            onTap = {
                GestureFeedback.tick(service)
                if (placeholders.isEmpty()) pasteAndClose(service, snippet.body) else onFill()
            },
            onLongPress = {
                GestureFeedback.vibrateOnce(service, 25L)
                showSnippetActionPopup(service, p, card, snippet, onRefresh)
            },
        )
        return card
    }

    /** Izgaradaki tek kutu: metin en çok 8 satır, sonu "…"; altta küçük zaman. */
    private fun buildHistoryCard(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        item: ClipboardItem,
        onRefresh: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        // Zaman ayrı satır kaplamasın (kullanıcı 2026-12-13): metnin son satırının
        // sağ altına biniyor. Metnin sonuna zamanla aynı genişlikte görünmez bir
        // kuyruk ekleniyor; son satırda yer yoksa kuyruk alt satıra iner ve zaman
        // yine hiçbir yazının üstüne binmez (WhatsApp balonlarındaki saat gibi).
        val time = buildString {
            if (item.pinned) append("★ ")
            append(relativeTime(item.timestamp))
        }
        val timeSize = 10.5f
        val card = FrameLayout(service).apply {
            background = cardBackground(service, p)
            setPadding(dp(10), dp(8), dp(10), dp(7))
        }
        val body = TextView(service).apply {
            text = android.text.SpannableStringBuilder(item.text).apply {
                append("\u00A0\u00A0\u00A0")
                val from = length
                append(time.replace(' ', '\u00A0'))
                setSpan(android.text.style.ForegroundColorSpan(0), from, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(android.text.style.AbsoluteSizeSpan(timeSize.toInt().coerceAtLeast(1), true), from, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            setTextColor(p.onSurface)
            textSize = 13.5f
            maxLines = 8
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        card.addView(body)
        val stamp = TextView(service).apply {
            text = time
            setTextColor(if (item.pinned) p.accent else p.muted)
            textSize = timeSize
            includeFontPadding = false
            alpha = if (item.pinned) 0.9f else 0.6f
            maxLines = 1
            setPadding(dp(4), 0, 0, 0)
        }
        card.addView(
            stamp,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END),
        )
        // Uzun metin kesilince kuyruk da kesiliyor; zaman son satırın ucuna
        // biniyor. Altındaki yazı görünmesin diye kartın rengiyle örtülüyor.
        body.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val layout = (v as TextView).layout ?: return@addOnLayoutChangeListener
            val cut = layout.lineCount > 0 && layout.getEllipsisCount(layout.lineCount - 1) > 0
            val bg = if (cut) p.surfaceInner else 0
            if ((stamp.background as? android.graphics.drawable.ColorDrawable)?.color != bg) {
                stamp.setBackgroundColor(bg)
                stamp.text = if (cut) "…  $time" else time
            }
        }
        attachTapAndLongPress(
            view = card,
            onTap = {
                GestureFeedback.tick(service)
                pasteAndClose(service, item.text)
            },
            onLongPress = {
                GestureFeedback.vibrateOnce(service, 25L)
                showHistoryActionPopup(service, p, card, item, onRefresh)
            },
        )
        return card
    }

    private fun buildHistoryRow(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        item: ClipboardItem,
        onRefresh: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val editing = editingId == item.id
        val container = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }

        if (editing) {
            val field = EditText(service).apply {
                setText(item.text)
                setSelection(item.text.length)
                setTextColor(p.onSurface)
                textSize = 13f
                maxLines = 4
                background = fieldBg(service, p)
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }
            container.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(3)
            })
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
                    topMargin = dp(3)
                    bottomMargin = dp(3)
                },
            )
            OverlayStyle.showKeyboardWhenFocused(field)
            return container
        }

        // Sıkı, kibar satır: çizgilerin altı ve üstü minimum boşluk.
        val bodyArea = FrameLayout(service).apply {
            background = OverlayStyle.ripple(p, dp(6).toFloat())
            setPadding(dp(6), dp(2), dp(6), dp(2))
        }

        val timeStr = buildString {
            if (item.pinned) append("★ ")
            append(relativeTime(item.timestamp))
        }
        val textView = TextView(service).apply {
            text = item.text
            setTextColor(p.onSurface)
            textSize = 16f
            maxLines = 2
            includeFontPadding = false
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, dp(46), 0)
        }
        val timeView = TextView(service).apply {
            text = timeStr
            setTextColor(if (item.pinned) p.accent else p.muted)
            textSize = 11f
            includeFontPadding = false
            alpha = if (item.pinned) 0.9f else 0.6f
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

        attachTapAndLongPress(
            view = bodyArea,
            onTap = {
                GestureFeedback.tick(service)
                pasteAndClose(service, item.text)
            },
            onLongPress = {
                GestureFeedback.vibrateOnce(service, 25L)
                showHistoryActionPopup(service, p, bodyArea, item, onRefresh)
            },
        )

        container.addView(bodyArea)
        return container
    }

    private fun buildSnippetRow(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        snippet: ClipboardSnippet,
        onFill: () -> Unit,
        onRefresh: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        if (editingSnippetId == snippet.id) {
            return buildSnippetEditor(service, p, existing = snippet, onDone = {
                editingSnippetId = null
                onRefresh()
            })
        }
        val placeholders = ClipboardStore.extractPlaceholders(snippet.body)
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = OverlayStyle.ripple(p, dp(6).toFloat())
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        row.addView(
            TextView(service).apply {
                text = snippet.title
                setTextColor(p.onSurface)
                textSize = 16f
                includeFontPadding = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        row.addView(
            TextView(service).apply {
                text = snippet.body
                setTextColor(p.muted)
                textSize = 13.5f
                includeFontPadding = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        attachTapAndLongPress(
            view = row,
            onTap = {
                GestureFeedback.tick(service)
                if (placeholders.isEmpty()) pasteAndClose(service, snippet.body) else onFill()
            },
            onLongPress = {
                GestureFeedback.vibrateOnce(service, 25L)
                showSnippetActionPopup(service, p, row, snippet, onRefresh)
            },
        )
        return row
    }

    /** Hazır ifade ekleme ve düzenleme formu: ayarlara gitmeden panel içinde. */
    private fun buildSnippetEditor(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        existing: ClipboardSnippet?,
        onDone: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val box = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val titleField = EditText(service).apply {
            hint = "Başlık"
            setText(existing?.title.orEmpty())
            setHintTextColor(p.hint)
            setTextColor(p.onSurface)
            textSize = 13f
            isSingleLine = true
            // Klavyenin "İleri" tuşu Metin kutusuna geçsin.
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
            background = fieldBg(service, p)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        val bodyField = EditText(service).apply {
            hint = "Metin"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(existing?.body.orEmpty())
            setHintTextColor(p.hint)
            setTextColor(p.onSurface)
            textSize = 13f
            maxLines = 4
            background = fieldBg(service, p)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        box.addView(titleField, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(4)
        })
        box.addView(bodyField, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(4)
        })
        val actions = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        actions.addView(OverlayStyle.chip(service, p, "Vazgeç") { onDone() })
        actions.addView(
            OverlayStyle.button(service, p, "Kaydet", OverlayStyle.Tone.PRIMARY) {
                val t = titleField.text?.toString().orEmpty().trim()
                val b = bodyField.text?.toString().orEmpty().trim()
                if (b.isNotEmpty()) {
                    ClipboardStore.saveSnippet(service, t.ifEmpty { b.take(24) }, b, existing?.id)
                    onDone()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(6) }
            },
        )
        box.addView(actions)
        OverlayStyle.showKeyboardWhenFocused(titleField)
        return box
    }

    /** Ekran görüntüleri sekmesi: cihazdaki son ekran görüntülerini 3 sütunlu ızgarada gösterir. */
    private fun renderScreenshots(service: AccessibilityService, p: OverlayStyle.Palette, host: LinearLayout) {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        if (!hasMediaPermission(service)) {
            val box = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(10), dp(6), dp(10))
            }
            box.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Fotoğraf izni gerekli", color = p.muted),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            box.addView(
                OverlayStyle.chip(service, p, "İzin ver") {
                    close(service, animated = false)
                    launchIntent(
                        service,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", service.packageName, null)),
                    )
                },
            )
            host.addView(box)
            return
        }

        val status = OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Yükleniyor…", color = p.muted).apply {
            setPadding(dp(6), dp(10), dp(6), dp(10))
        }
        host.addView(status)

        val gap = dp(4)
        val cols = 3
        val cellH = dp(86)
        // Hücrenin gerçek piksel genişliği: küçük resim tam bu boyda üretilsin,
        // ImageView onu büyütmek zorunda kalmasın (bulanıklığın sebebi buydu).
        val cellW = (panelContentWidth(service) - gap * (cols - 1)) / cols
        Thread {
            val shots = queryScreenshots(service, limit = 15)
            val thumbs = shots.mapNotNull { uri -> ClipboardThumbs.decodeCover(service, uri, cellW, cellH)?.let { uri to it } }
            mainHandler.post {
                if (!showing || host.parent == null) return@post
                host.removeAllViews()
                if (thumbs.isEmpty()) {
                    host.addView(
                        OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Ekran görüntüsü yok", color = p.muted)
                            .apply { setPadding(dp(6), dp(10), dp(6), dp(10)) },
                    )
                    return@post
                }
                thumbs.chunked(cols).forEachIndexed { rIdx, rowItems ->
                    val row = LinearLayout(service).apply {
                        orientation = LinearLayout.HORIZONTAL
                        if (rIdx > 0) setPadding(0, gap, 0, 0)
                    }
                    for (c in 0 until cols) {
                        val pair = rowItems.getOrNull(c)
                        val lp = LinearLayout.LayoutParams(0, cellH, 1f).apply {
                            if (c > 0) marginStart = gap
                        }
                        if (pair == null) {
                            row.addView(View(service), lp)
                        } else {
                            val (uri, bmp) = pair
                            val img = ImageView(service).apply {
                                setImageBitmap(bmp)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                background = GradientDrawable().apply {
                                    cornerRadius = dp(8).toFloat()
                                    setColor(p.field)
                                }
                                clipToOutline = true
                                setOnClickListener {
                                    GestureFeedback.tick(service)
                                    pasteImageAndClose(service, uri)
                                }
                            }
                            row.addView(img, lp)
                        }
                    }
                    host.addView(row)
                }
            }
        }.start()
    }

    /** Kartın içindeki kullanılabilir genişlik: ekran − iki yan boşluk − kart iç boşluğu. */
    private fun panelContentWidth(context: Context): Int =
        context.resources.displayMetrics.widthPixels - OverlayStyle.dp(context, PANEL_SIDE_PAD) * 2 -
            OverlayStyle.dp(context, CARD_PAD_H) * 2

    /**
     * Panelin en üstündeki görsel şeridi: son 10 görsel, eskiden yeniye soldan
     * sağa, en yenisi sağ kenarda (kullanıcı 2026-12-13: "ayrı bir yere
     * girmeyeyim … çok yer kaplamasın"; sonra: "4,5 fotoğraf gözüksün, en
     * yeni en sağa yaslansın, geri gitmek için sağa kaydıralım, toplam 10").
     * Hücre eni ~3,5 resim sığacak kadar: soldaki yarım resim kaydırılabildiğini
     * yazısız belli ediyor. En yeniyi yalnız köşesindeki küçük vurgu noktası
     * gösteriyor. İzin ya da görsel yoksa şerit hiç görünmez.
     */
    private fun loadImageStrip(service: AccessibilityService, p: OverlayStyle.Palette, strip: LinearLayout) {
        strip.removeAllViews()
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        // İzin yoksa şerit tamamen kaybolmasın: telefon sıfırlanınca izin
        // gidiyor ve kullanıcı şeridi hiç bulamıyordu (kullanıcı 2026-12-13).
        if (!hasMediaPermission(service)) {
            strip.addView(
                OverlayStyle.chip(service, p, "Görseller için izin ver", icon = R.drawable.mz_ic_image) {
                    close(service, animated = false)
                    launchIntent(
                        service,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", service.packageName, null)),
                    )
                },
            )
            strip.visibility = View.VISIBLE
            onStripLoaded?.invoke()
            return
        }
        val gap = dp(STRIP_GAP)
        val w = ClipboardThumbs.stripCellWidth(panelContentWidth(service), gap, STRIP_VISIBLE)
        val h = dp(STRIP_THUMB_H)
        Thread {
            // Sorgu en yeniden eskiye döner; şeritte en yeni sağda olsun diye ters çevriliyor.
            val thumbs = queryScreenshots(service, limit = STRIP_COUNT)
                .mapNotNull { uri -> ClipboardThumbs.decodeCover(service, uri, w, h)?.let { uri to it } }
                .reversed()
            mainHandler.post {
                if (!showing || strip.parent == null || thumbs.isEmpty()) return@post
                thumbs.forEachIndexed { idx, (uri, bmp) ->
                    val cell = FrameLayout(service)
                    cell.addView(
                        ImageView(service).apply {
                            setImageBitmap(bmp)
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            background = GradientDrawable().apply {
                                cornerRadius = dp(8).toFloat()
                                setColor(p.field)
                            }
                            clipToOutline = true
                            contentDescription = "Görsel ${idx + 1}"
                            setOnClickListener {
                                GestureFeedback.tick(service)
                                pasteImageAndClose(service, uri)
                            }
                        },
                        FrameLayout.LayoutParams(w, h),
                    )
                    if (idx == thumbs.lastIndex) {
                        // En yeni: köşede yüzey renginde halkalı minik vurgu noktası;
                        // resmin rengi ne olursa olsun seçiliyor ama bağırmıyor.
                        val dot = dp(6)
                        cell.addView(
                            View(service).apply {
                                background = GradientDrawable().apply {
                                    shape = GradientDrawable.OVAL
                                    setColor(p.accent)
                                    setStroke(maxOf(1, dp(1)), p.surface)
                                }
                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            },
                            FrameLayout.LayoutParams(dot, dot, Gravity.TOP or Gravity.END).apply {
                                topMargin = dp(4)
                                marginEnd = dp(4)
                            },
                        )
                    }
                    strip.addView(
                        cell,
                        LinearLayout.LayoutParams(w, h).apply { if (idx > 0) marginStart = gap },
                    )
                }
                // Satır görünür olmalı: önceden başta gizlenip hiç açılmıyordu,
                // resimler yüklendiği hâlde şerit görünmüyordu.
                strip.visibility = View.VISIBLE
                onStripLoaded?.invoke()
            }
        }.start()
    }

    private fun hasMediaPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) return true
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun queryScreenshots(context: Context, limit: Int): List<Uri> {
        val out = ArrayList<Uri>(limit)
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.DISPLAY_NAME)
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        runCatching {
            context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, null, null, sort)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val pathCol = c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                val nameCol = c.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val fallback = ArrayList<Uri>()
                while (c.moveToNext() && out.size < limit) {
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                    val path = if (pathCol >= 0) c.getString(pathCol).orEmpty() else ""
                    val name = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                    val isShot = path.contains("screenshot", true) || path.contains("ekran", true) ||
                        name.contains("screenshot", true)
                    if (isShot) out += uri else if (fallback.size < limit) fallback += uri
                }
                if (out.isEmpty()) out.addAll(fallback.take(limit))
            }
        }
        return out
    }

    private fun pasteImageAndClose(service: AccessibilityService, uri: Uri) {
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newUri(service.contentResolver, "MyUygulama", uri))
        close(service, animated = false)
        mainHandler.postDelayed({
            val focused = findFocusedEditable(service)
            val ok = focused != null && runCatching { focused.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)
            if (!ok) OverlayStyle.toast(service, "Görsel panoya kopyalandı")
        }, 80L)
    }

    private fun showHistoryActionPopup(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        anchor: View,
        item: ClipboardItem,
        onRefresh: () -> Unit,
    ) {
        val actions = buildList<PopupAction> {
            add(PopupAction(R.drawable.mz_ic_pin, if (item.pinned) "Sabitlemeyi kaldır" else "Sabitle") {
                ClipboardStore.togglePin(service, item.id)
                onRefresh()
            })
            add(PopupAction(R.drawable.mz_ic_edit, "Düzenle") {
                editingId = item.id
                onRefresh()
            })
            add(PopupAction(R.drawable.mz_ic_trash, "Sil", danger = true) {
                ClipboardStore.deleteItem(service, item.id)
                onRefresh()
            })
            ClipboardStore.detectTags(item.text).forEach { tag ->
                when (tag) {
                    is ClipboardTag.Phone -> {
                        add(PopupAction(R.drawable.mz_ic_phone, "Ara") {
                            close(service, animated = false)
                            launchIntent(service, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${tag.normalized}")))
                        })
                        add(PopupAction(R.drawable.mz_ic_chat, "WhatsApp") {
                            close(service, animated = false)
                            launchIntent(
                                service,
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${ScreenNumbers.forWhatsApp(tag.normalized)}")),
                            )
                        })
                    }
                    is ClipboardTag.Iban -> add(PopupAction(R.drawable.mz_ic_copy, "IBAN kopyala") {
                        copyOnly(service, tag.iban, "IBAN kopyalandı")
                    })
                    is ClipboardTag.Url -> add(PopupAction(R.drawable.mz_ic_text, "Bağlantıyı aç") {
                        close(service, animated = false)
                        launchIntent(service, Intent(Intent.ACTION_VIEW, Uri.parse(tag.url)))
                    })
                    is ClipboardTag.Address -> add(PopupAction(R.drawable.mz_ic_search, "Haritada aç") {
                        close(service, animated = false)
                        launchIntent(service, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(tag.query)}")))
                    })
                }
            }
        }
        showPopupMenu(service, p, anchor, actions)
    }

    private fun showSnippetActionPopup(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        anchor: View,
        snippet: ClipboardSnippet,
        onRefresh: () -> Unit,
    ) {
        val actions = listOf(
            PopupAction(R.drawable.mz_ic_edit, "Düzenle") {
                addingSnippet = false
                editingSnippetId = snippet.id
                onRefresh()
            },
            PopupAction(R.drawable.mz_ic_trash, "Sil", danger = true) {
                ClipboardStore.deleteSnippet(service, snippet.id)
                onRefresh()
            },
        )
        showPopupMenu(service, p, anchor, actions)
    }

    private data class PopupAction(
        @DrawableRes val icon: Int,
        val label: String,
        val danger: Boolean = false,
        val onClick: () -> Unit,
    )

    /** Klavye açıksa klavyenin gezinme çubuğu üstündeki yüksekliği. */
    private fun keyboardAreaHeight(service: AccessibilityService, screenH: Int, navBar: Int): Int {
        val ime = runCatching { service.windows }.getOrNull()
            ?.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?: return 0
        val rect = android.graphics.Rect()
        ime.getBoundsInScreen(rect)
        if (rect.height() <= 0 || rect.top <= 0) return 0
        return (screenH - rect.top - navBar).coerceIn((screenH * 0.28f).toInt(), (screenH * 0.44f).toInt())
    }

    private fun showPopupMenu(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        anchor: View,
        actions: List<PopupAction>,
    ) {
        dismissActionPopup()
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        fun dp(v: Int) = OverlayStyle.dp(service, v)

        // Metin seçince çıkan "Kopyala | Yapıştır" araç çubuğu gibi yatay kutucuk.
        val menu = object : LinearLayout(service) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    dismissActionPopup()
                    return true
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(p.surface)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            elevation = dp(12).toFloat()
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }

        actions.forEachIndexed { idx, act ->
            if (idx > 0) {
                menu.addView(
                    View(service).apply { setBackgroundColor(p.stroke) },
                    LinearLayout.LayoutParams(maxOf(1, dp(1)), dp(16)),
                )
            }
            val tint = if (act.danger) p.danger else p.onSurface
            val item = TextView(service).apply {
                text = act.label
                setTextColor(tint)
                textSize = 12.5f
                maxLines = 1
                background = OverlayStyle.ripple(p, dp(8).toFloat())
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setOnClickListener {
                    dismissActionPopup()
                    act.onClick()
                }
            }
            menu.addView(item)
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
        val margin = dp(10)
        val x = (loc[0] + (anchor.width - popupW) / 2).coerceIn(margin, (metrics.widthPixels - popupW - margin).coerceAtLeast(margin))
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
            .setDuration(120L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun attachTapAndLongPress(
        view: View,
        onTap: () -> Unit,
        onLongPress: () -> Unit,
    ) {
        val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        var downX = 0f
        var downY = 0f
        var moved = false
        var longFired = false
        val runnable = Runnable {
            longFired = true
            view.isPressed = false
            onLongPress()
        }
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    moved = false
                    longFired = false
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
                    if (!moved && !longFired) onTap()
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
                setPadding(dp(4), dp(2), dp(4), dp(4))
            },
        )
        val placeholders = ClipboardStore.extractPlaceholders(snippet.body)
        val inputs = linkedMapOf<String, EditText>()
        placeholders.forEach { field ->
            val edit = EditText(service).apply {
                hint = field
                setHintTextColor(p.hint)
                setTextColor(p.onSurface)
                textSize = 13f
                isSingleLine = true
                background = fieldBg(service, p)
                setPadding(dp(10), dp(5), dp(10), dp(5))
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
        row.addView(OverlayStyle.button(service, p, "Geri", OverlayStyle.Tone.NEUTRAL) { onBack() })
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

    private fun pasteAndClose(service: AccessibilityService, text: String) {
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ClipboardWatcher.suppressNext(text)
        cm?.setPrimaryClip(ClipData.newPlainText("MyUygulama", text))
        val wasFocusable = windowParams?.let { (it.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0 } ?: false
        close(service, animated = false)
        mainHandler.postDelayed({
            val pasted = pasteIntoFocusedField(service, text)
            if (!pasted) OverlayStyle.toast(service, "Kopyalandı")
        }, if (wasFocusable) 200L else 60L)
    }

    private fun pasteIntoFocusedField(service: AccessibilityService, text: String): Boolean {
        val focused = findFocusedEditable(service) ?: return false
        if (runCatching { focused.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)) return true
        val current = if (Build.VERSION.SDK_INT >= 26 && focused.isShowingHintText) {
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
                // Çok açık gri, silik (kullanıcı 2026-12-09: "çok siyah olmuş"):
                // tema çizgisi yerine yazı renginin %8'i.
                setBackgroundColor((p.onSurface and 0x00FFFFFF) or 0x14000000)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, OverlayStyle.dp(service, 1))),
        )
    }

    private fun fieldBg(context: Context, p: OverlayStyle.Palette) =
        GradientDrawable().apply {
            cornerRadius = OverlayStyle.dp(context, 10).toFloat()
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

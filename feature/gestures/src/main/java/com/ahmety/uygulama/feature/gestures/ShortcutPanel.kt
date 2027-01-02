package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Diğer uygulamaların üstünde açılan kısayol çubuğu.
 *
 * Dipteki tutamağa çift dokununca açılıyor; tek elle kullanıldığı için
 * ekranın dibinde bir alt pencere gibi duruyor. Dışına dokunmak, ✕ ya da
 * geri tuşu kapatıyor.
 *
 * Compose değil düz görünümlerle yazıldı: bu modülde Compose yok ve
 * erişilebilirlik katmanına Compose asmak uygulamanın kendi yaşam
 * döngüsünü gerektiriyor — servisin öyle bir döngüsü yok.
 */
internal class ShortcutPanel(private val service: AccessibilityService) {

    private var root: View? = null
    private var sheet: View? = null

    val showing: Boolean get() = root != null

    fun toggle() {
        if (showing) dismiss() else show()
    }

    fun show() {
        if (showing) return
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        // Etkileşimli kart: telefonun açık/koyu temasını izler (DESIGN §5).
        val p = OverlayStyle.palette(service)
        val items = ShortcutStore(service).items
        fun dp(v: Number) = OverlayStyle.dp(service, v)
        // Ekrandaki numaralar panel çizilmeden okunuyor (panelin yazıları
        // karışmasın); "Numaralar"a basmadan görünsünler (kullanıcı 2026-12-10).
        // Görüşme sürüyorsa konuşulan numara en üstte: rehberdeki kişide
        // görüşme ekranında yalnız ad yazıyor, numara ekrandan okunamıyor.
        val live = AfterCall.liveNumber(service)
        val numbers = (listOfNotNull(live) + readScreen())
            .distinct()
            .take(NUMBERS_IN_PANEL)

        val frame = object : FrameLayout(service) {
            // Simge menüsü açıkken başka yere dokunmak yalnız menüyü kapatıyor.
            override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
                val open = menu
                if (open != null && ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                    val r = android.graphics.Rect()
                    open.getHitRect(r)
                    if (!r.contains(ev.x.toInt(), ev.y.toInt())) {
                        closeMenu()
                        return true
                    }
                }
                return super.dispatchTouchEvent(ev)
            }

            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        // Pencere yalnız kart kadar; dışına dokunmak kapatıyor ama dokunuş
        // arkaya da geçiyor. Eskiden bütün ekranı karartan pencere kenar
        // hareketlerini ve gezinme tuşlarını yutuyordu (kullanıcı 2026-12-13).
        frame.setOnTouchListener { _, e ->
            if (e.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) dismiss()
            false
        }
        frame.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

        val card = OverlayStyle.card(service, p).apply {
            // Alt pencere: yalnız üst köşeler yuvarlak, alt kenar ekranın dibine oturuyor.
            val r = dp(p.cardRadius).toFloat()
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setColor(p.surface)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            setPadding(
                dp(OverlayStyle.Space.MD),
                dp(OverlayStyle.Space.XS),
                dp(OverlayStyle.Space.MD),
                dp(OverlayStyle.Space.MD),
            )
            // Kartın içine basmak paneli kapatmasın.
            isClickable = true
        }

        // Tutamak yok: sürüklenmiyordu, yalnız yer kaplıyordu (kullanıcı 2026-12-13).
        val header = OverlayStyle.header(service, p, "Kısayollar", onClose = { dismiss() })
        // + ✕'nin solunda: kısayol eklemek panelden tek dokunuş; taşımak
        // zaten panelin içinde, kalem gereksizdi (kullanıcı 2026-12-13).
        val edit = OverlayStyle.iconButton(service, p, R.drawable.mz_ic_add, "Kısayol ekle", onClick = {
            hide()
            OverlayStyle.openApp(service, MerkezDeepLink.Route.SHORTCUTS_ADD)
        })
        header.addView(
            edit,
            (header.childCount - 1).coerceAtLeast(0),
            LinearLayout.LayoutParams(dp(OverlayStyle.Size.TOUCH), dp(OverlayStyle.Size.TOUCH)),
        )
        card.addView(header)

        numbers.forEach { number ->
            val row = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY, ScreenNumbers.pretty(number), maxLines = 1).apply {
                    fontFeatureSettings = "tnum"
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            row.addView(
                OverlayStyle.chip(service, p, "Ara", icon = R.drawable.mz_ic_phone) {
                    hide()
                    ScreenNumbers.dial(service, number)
                }.apply { contentDescription = "${ScreenNumbers.pretty(number)} numarasını ara" },
            )
            row.addView(
                OverlayStyle.chip(service, p, "WhatsApp", icon = R.drawable.mz_ic_chat) {
                    hide()
                    ScreenNumbers.whatsApp(service, number)
                }.apply {
                    contentDescription = "${ScreenNumbers.pretty(number)} numarasına WhatsApp'tan yaz"
                    (layoutParams as? ViewGroup.MarginLayoutParams)?.marginStart = dp(OverlayStyle.Space.XS)
                },
            )
            card.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(OverlayStyle.Space.XXS)
                },
            )
        }
        if (numbers.isNotEmpty()) {
            card.addView(
                View(service).apply {
                    setBackgroundColor((p.onSurface and 0x00FFFFFF) or 0x14000000)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1))).apply {
                    topMargin = dp(OverlayStyle.Space.XS)
                    bottomMargin = dp(OverlayStyle.Space.XS)
                },
            )
        }

        addWidgets(card, p)

        if (items.isEmpty()) {
            card.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Kısayol yok", color = p.muted),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = dp(OverlayStyle.Space.XS)
                    bottomMargin = dp(OverlayStyle.Space.SM)
                },
            )
            card.addView(
                OverlayStyle.button(service, p, "Kısayol ekle", OverlayStyle.Tone.PRIMARY) {
                    hide()
                    OverlayStyle.openApp(service, MerkezDeepLink.Route.SHORTCUTS_ADD)
                },
            )
        } else {
            // Serbest yerleşim (kullanıcı 2026-12-13: "elle serbest
            // taşıyabilmeliyim, otomatik sıralama olmasın"): basılı tutup
            // sürükleyince istenen yere bırakılıyor, yer saklanıyor.
            val store = ShortcutStore(service)
            val icon = store.iconSizeDp
            val density = service.resources.displayMetrics.density
            val saved = store.positions()
            val free = FreeShortcutLayout(
                service,
                cellW = dp(icon + CELL_EXTRA_W),
                cellH = dp(icon + CELL_EXTRA_H),
                gap = dp(store.iconGapDp),
            )
            items.forEach { item ->
                val spot = saved[item.id]?.let {
                    FreePlacement.Spot((it.right * density).roundToInt(), (it.bottom * density).roundToInt())
                }
                val feature = if (item.kind == ShortcutKind.TOGGLE) Features.of(item.value) else null
                val cell = itemView(item, p, icon)
                free.addCell(
                    view = cell,
                    spot = spot,
                    onTap = tap@{
                        if (feature != null) {
                            flip(feature, cell, p)
                            return@tap
                        }
                        // Önce kapanıyor: açılan uygulama panelin altında kalmasın.
                        hide()
                        val ok = runShortcut(service, item)
                        GestureFeedback.vibrateOnce(service, if (ok) 15L else 8L)
                        // Kaldırılmış uygulamanın kısayolu sessizce hiçbir şey yapmıyordu.
                        if (!ok && item.kind == ShortcutKind.APP) OverlayStyle.toast(service, "${item.label} açılamadı.")
                    },
                    onLift = { GestureFeedback.vibrateOnce(service, 25L) },
                    onDrop = { all ->
                        all.forEachIndexed { i, px ->
                            val shortcut = items.getOrNull(i) ?: return@forEachIndexed
                            store.setPosition(shortcut, FreePlacement.Spot((px.right / density).roundToInt(), (px.bottom / density).roundToInt()))
                        }
                    },
                    onMenu = { cell -> showMenu(frame, cell, p, item) },
                    onMenuCancel = { closeMenu() },
                )
            }
            card.addView(
                free,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        frame.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.BOTTOM },
        )

        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Odaklanabilir: geri tuşu panele gelsin ve kapatsın. Dokunma
            // kalıcı değil: kartın dışı arkadaki uygulamaya, kenar
            // hareketlerine ve gezinme çubuğuna gidiyor; pencere gezinme
            // çubuğunun üstünde kalıyor, onu örtmüyor.
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        )
        // Kenar hareketlerinin şeritleri açıksa pencere onların eni kadar
        // içeride: ekranın kenarına kadar uzanınca şeritleri örtüyor, kenardan
        // kaydırma pencereye gidiyordu (kullanıcı 2026-12-13).
        val edges = GestureSettings(service)
        val screenW = service.resources.displayMetrics.widthPixels
        val strip = if (edges.enabled) dp(edges.widthDp + 2) else 0
        val leftInset = if (edges.enabled && edges.showLeft) strip else 0
        val rightInset = if (edges.enabled && edges.showRight) strip else 0
        params.width = (screenW - leftInset - rightInset).coerceAtLeast(screenW / 2)
        params.gravity = Gravity.BOTTOM or Gravity.START
        params.x = leftInset
        runCatching {
            manager.addView(frame, params)
            root = frame
            sheet = card
            OverlayStyle.animateIn(card, OverlayStyle.Position.BOTTOM)
            QuickCursorService.raise()
        }
    }

    private var menu: View? = null

    private fun closeMenu() {
        val open = menu ?: return
        menu = null
        (open.parent as? ViewGroup)?.removeView(open)
    }

    /**
     * Basılı tutup kıpırdatmadan bırakınca simgenin üstünde küçük menü:
     * kısayolu ayarlara girmeden kaldırmak (kullanıcı 2026-12-13).
     */
    private fun showMenu(frame: FrameLayout, cell: View, p: OverlayStyle.Palette, item: Shortcut) {
        closeMenu()
        fun dp(v: Number) = OverlayStyle.dp(service, v)
        val bubble = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(minOf(12, p.cardRadius)).toFloat()
                setColor(p.surface)
                setStroke(maxOf(1, dp(1)), p.stroke)
            }
            elevation = dp(8).toFloat()
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        bubble.addView(
            OverlayStyle.chip(service, p, "Kaldır", icon = R.drawable.mz_ic_trash) {
                closeMenu()
                val store = ShortcutStore(service)
                val index = store.items.indexOfFirst { it.id == item.id }
                if (index >= 0) store.removeAt(index)
                GestureFeedback.vibrateOnce(service, 15L)
                // Pencere yeni listeyle yeniden kuruluyor; kalanlar yerinde.
                hide()
                show()
            },
        )
        frame.addView(bubble, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        menu = bubble
        bubble.visibility = View.INVISIBLE
        // Simgenin üstüne, sığmazsa altına; yatayda simgeye ortalı ve pencerede.
        bubble.post {
            val cellPos = IntArray(2).also { cell.getLocationInWindow(it) }
            val w = bubble.width
            val h = bubble.height
            val x = (cellPos[0] + cell.width / 2 - w / 2).coerceIn(0, (frame.width - w).coerceAtLeast(0))
            val above = cellPos[1] - h - dp(4)
            val y = if (above >= 0) above else (cellPos[1] + cell.height + dp(4)).coerceAtMost((frame.height - h).coerceAtLeast(0))
            bubble.translationX = x.toFloat()
            bubble.translationY = y.toFloat()
            bubble.visibility = View.VISIBLE
        }
    }

    /**
     * Hemen kaldırır. Kısayol çalıştırılırken bu kullanılıyor: açılan
     * uygulama ya da ekran okuması panelin altında kalmasın.
     */
    fun hide() {
        menu = null
        releaseWidgets()
        val view = root ?: return
        root = null
        sheet = null
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        runCatching { manager?.removeView(view) }
    }

    /** Kullanıcı kapattığında: aşağı kayarak çekilir. Birden çok çağrı zararsız. */
    private fun dismiss() {
        menu = null
        releaseWidgets()
        val view = root ?: return
        val card = sheet
        root = null
        sheet = null
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val remove = { runCatching { manager?.removeView(view) }; Unit }
        if (card == null) remove() else OverlayStyle.animateOut(card, OverlayStyle.Position.BOTTOM, remove)
    }

    /**
     * Takvim barı ve widget'lar kısayolların üstünde, kaydırılabilir bir alanda; çoksa
     * panel ekranın yarısını geçmesin. Widget'lar panel açıkken canlı (host dinliyor).
     */
    private fun addWidgets(card: LinearLayout, p: OverlayStyle.Palette) {
        fun dp(v: Number) = OverlayStyle.dp(service, v)
        val entries = PanelWidgets.entries(service)
        val calendar = PanelWidgets.calendarOn(service)
        if (entries.isEmpty() && !calendar) return
        val screenH = service.resources.displayMetrics.heightPixels
        val box = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        val scroll = object : android.widget.ScrollView(service) {
            // Panel ekrana sığmayınca kart yalnız bu alanı küçültüyor (ağırlığı var): en alttaki,
            // başparmağa en yakın kısayollar ekranın dışında kalıyordu. O ölçüm kesin boyla geliyor.
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cap = (screenH * 0.45f).toInt()
                val mode = MeasureSpec.getMode(heightMeasureSpec)
                val spec = if (mode == MeasureSpec.UNSPECIFIED) {
                    MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST)
                } else {
                    MeasureSpec.makeMeasureSpec(minOf(cap, MeasureSpec.getSize(heightMeasureSpec)), mode)
                }
                super.onMeasure(widthMeasureSpec, spec)
            }
        }.apply { addView(box) }
        fun framed(v: View) = FrameLayout(service).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(p.bubbleRadius).toFloat()
                setColor(p.surfaceInner)
            }
            clipToOutline = true
            addView(v)
        }
        if (calendar) {
            val holder = FrameLayout(service)
            fun render() {
                holder.removeAllViews()
                PanelWidgets.calendar(service, holder)?.let { holder.addView(it) }
            }
            render()
            // Takvimin okları ayı değiştirince panelde de yeni ay görünsün.
            PanelWidgets.onCalendarChanged = { holder.post { render() } }
            box.addView(
                framed(holder),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(OverlayStyle.Space.XS)
                },
            )
        }
        if (entries.isNotEmpty()) {
            PanelWidgets.startListening(service)
            widgetsListening = true
            val widthDp = (service.resources.displayMetrics.widthPixels / service.resources.displayMetrics.density).roundToInt() - 40
            entries.forEach { entry ->
                val v = PanelWidgets.view(service, entry, widthDp)
                if (v == null) {
                    box.addView(goneWidget(p, entry, ::framed) { if (box.childCount == 0) scroll.visibility = View.GONE })
                    return@forEach
                }
                box.addView(
                    framed(v),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(entry.heightDp)).apply {
                        bottomMargin = dp(OverlayStyle.Space.XS)
                    },
                )
            }
        }
        if (box.childCount == 0) return
        card.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                bottomMargin = dp(OverlayStyle.Space.XS)
            },
        )
    }

    /** Uygulaması kaldırılmış widget: sessizce kaybolmasın, buradan da kaldırılabilsin. */
    private fun goneWidget(
        p: OverlayStyle.Palette,
        entry: PanelWidgets.Entry,
        framed: (View) -> FrameLayout,
        onRemoved: () -> Unit,
    ): View {
        fun dp(v: Number) = OverlayStyle.dp(service, v)
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(OverlayStyle.Space.SM), dp(OverlayStyle.Space.XXS), dp(OverlayStyle.Space.XS), dp(OverlayStyle.Space.XXS))
        }
        val card = framed(row)
        row.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY, "Widget açılamadı", color = p.muted, maxLines = 1),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            OverlayStyle.chip(service, p, "Kaldır", icon = R.drawable.mz_ic_trash) {
                PanelWidgets.remove(service, entry.id)
                (card.parent as? ViewGroup)?.removeView(card)
                onRemoved()
            },
        )
        card.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(OverlayStyle.Space.XS)
        }
        return card
    }

    // ---- Öndeki uygulama ----

    /** Panel açılırken öndeki uygulama; okunamadıysa null. */
    private var front = AtomicReference<String?>()

    /**
     * Ekrandaki numaralar ve öndeki uygulamanın adı. İkisi de o uygulamaya sorulup cevabı
     * beklenen çağrılar; uygulama donmuşsa saniyelerce dönmüyor, ana iş parçacığında
     * imleç ve kenarlar da donuyordu. Kısa süre bekleniyor, gecikirse panel numarasız açılıyor.
     *
     * Kendi pencerelerimizin cevabını ise bu iş parçacığı veriyor; o beklerken arka plandan
     * sormak süre dolana kadar kilitliyor, ana ekranda panel hep geç açılırdı. Kendi ekranımız
     * görünürken burada okunuyor; odak kendi kartımızdaysa öndeki uygulama sorulmuyor.
     */
    private fun readScreen(): List<String> {
        val found = AtomicReference<String?>()
        front = found
        val own = runCatching { WindowInspector.getGlobalWindowViews() }.getOrDefault(emptyList())
        val ownScreen = own.any {
            val type = (it.layoutParams as? WindowManager.LayoutParams)?.type ?: return@any false
            type <= WindowManager.LayoutParams.LAST_APPLICATION_WINDOW && it.windowVisibility == View.VISIBLE
        }
        val askFront = ownScreen || own.none { it.hasWindowFocus() }
        fun read(): List<String> {
            if (askFront) found.set(runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull())
            return ScreenNumbers.collect(service)
        }
        if (ownScreen) return runCatching { read() }.getOrDefault(emptyList())
        val task = FutureTask { read() }
        return runCatching {
            READER.execute(task)
            task.get(READ_WAIT_MS, TimeUnit.MILLISECONDS)
        }.getOrElse {
            task.cancel(false)
            emptyList()
        }
    }

    /**
     * Widget'a dokununca açılan uygulama panelin altında kalıyordu: kısayollarda panel önce
     * kapanıyor, widget'ın dokunuşu ise doğrudan sisteme gidiyor. Öne başka bir uygulama
     * gelince panel kapanıyor. Aynı uygulamanın kendi ekran değişiklikleri sayılmıyor.
     */
    fun onWindowChanged(pkg: String?, className: CharSequence?) {
        if (!showing || !widgetsListening || pkg.isNullOrEmpty()) return
        val opened = front.get() ?: return
        if (pkg == opened || !ClipboardWatcher.isAppWindow(service, pkg, className)) return
        hide()
    }

    private var widgetsListening = false

    private fun releaseWidgets() {
        PanelWidgets.onCalendarChanged = null
        if (widgetsListening) {
            widgetsListening = false
            PanelWidgets.stopListening(service)
        }
    }

    /**
     * Özelliği yerinde açıp kapatır; panel açık kalıyor ki sonuç görünsün ve art arda birkaçı
     * değiştirilebilsin. Telefonun onayı gerekiyorsa o özelliğin sayfası açılıyor.
     */
    private fun flip(feature: Features, cell: View, p: OverlayStyle.Palette) {
        val on = !feature.isOn(service)
        val page = feature.pageFor(service, on)
        if (page != null) {
            hide()
            OverlayStyle.openApp(service, page)
            return
        }
        feature.set(service, on)
        GestureFeedback.vibrateOnce(service, 15L)
        paintToggle(feature, cell, p, on)
        // Reklam engelleyicinin hizmeti bir an sonra kalkıyor ya da duruyor; gerçek hâli gösterilsin.
        cell.postDelayed({ if (cell.isAttachedToWindow) paintToggle(feature, cell, p, feature.isOn(service)) }, SETTLE_MS)
    }

    /** Açık: vurgu renginde dolu. Kapalı: içi boş, soluk. */
    private fun paintToggle(feature: Features, cell: View, p: OverlayStyle.Palette, on: Boolean) {
        val group = cell as? ViewGroup ?: return
        val icon = group.getChildAt(0) as? ImageView ?: return
        icon.imageTintList = ColorStateList.valueOf(if (on) p.onAccent else p.muted)
        icon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (on) p.accent else p.surfaceInner)
            if (!on) setStroke(maxOf(1, OverlayStyle.dp(service, 1)), p.stroke)
        }
        (group.getChildAt(1) as? android.widget.TextView)?.setTextColor(if (on) p.onSurface else p.muted)
        cell.contentDescription = "${feature.label}, ${if (on) "açık" else "kapalı"}"
    }

    /** Tek kısayol: yuvarlak bir simge ve altında adı. */
    private fun itemView(item: Shortcut, p: OverlayStyle.Palette, iconDp: Int): View {
        fun dp(v: Number) = OverlayStyle.dp(service, v)
        val cell = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            background = OverlayStyle.ripple(p, dp(p.bubbleRadius).toFloat())
            contentDescription = item.label
            setPadding(0, dp(8), 0, dp(4))
        }

        val size = dp(iconDp)
        val icon = if (item.kind == ShortcutKind.APP) AppIcons.get(service, item.value) else null
        if (icon != null) {
            cell.addView(
                ImageView(service).apply {
                    setImageDrawable(icon)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(size, size)
                },
            )
        } else {
            // Uygulama değilse ya da simgesi okunamadıysa: türünü gösteren
            // çizgi simge, renkli dairede. Eskiden baş harf vardı; "G" geri mi
            // güç mü, bakınca anlaşılmıyordu.
            val (fill, tint) = when (item.kind) {
                ShortcutKind.CALL -> OverlayStyle.Fixed.CALL to OverlayStyle.Fixed.ON_FILL
                ShortcutKind.WHATSAPP -> OverlayStyle.Fixed.WHATSAPP to OverlayStyle.Fixed.ON_FILL
                else -> p.accentContainer to p.onAccentContainer
            }
            cell.addView(
                ImageView(service).apply {
                    setImageResource(iconFor(item))
                    imageTintList = ColorStateList.valueOf(tint)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    // Çizgi simge dairenin boyuyla birlikte büyüsün.
                    val pad = (size - dp(OverlayStyle.Size.ICON_LARGE) * size / dp(48)) / 2
                    setPadding(pad, pad, pad, pad)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(fill)
                    }
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(size, size)
                },
            )
        }

        cell.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.MICRO, item.label, maxLines = 1).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                // Yayda komşu adlar yakın: ad hücreden biraz dar, birbirine değmesin.
                setPadding(dp(5), dp(6), dp(5), 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        if (item.kind == ShortcutKind.TOGGLE) {
            Features.of(item.value)?.let { paintToggle(it, cell, p, it.isOn(service)) }
        }
        return cell
    }

    /** Simgesi olmayan kısayolun çizgi simgesi; bir anlam, bir simge. */
    @DrawableRes
    private fun iconFor(item: Shortcut): Int = when (item.kind) {
        ShortcutKind.CALL -> R.drawable.mz_ic_phone
        ShortcutKind.WHATSAPP -> R.drawable.mz_ic_chat
        ShortcutKind.APP -> R.drawable.mz_ic_apps
        ShortcutKind.TOGGLE -> Features.of(item.value)?.icon ?: R.drawable.mz_ic_apps
        ShortcutKind.SYSTEM -> when (item.value) {
            "back" -> R.drawable.mz_ic_back
            "home" -> R.drawable.mz_ic_home
            "recents" -> R.drawable.mz_ic_recents
            "system_recents" -> R.drawable.mz_ic_recents
            "last_app" -> R.drawable.mz_ic_chevron_left
            "notifications" -> R.drawable.mz_ic_bell
            "quick_settings" -> R.drawable.mz_ic_tune
            "lock" -> R.drawable.mz_ic_lock
            "screenshot" -> R.drawable.mz_ic_screenshot
            "power" -> R.drawable.mz_ic_power
            "ask_screen" -> R.drawable.mz_ic_sparkle
            "screen_agent" -> R.drawable.mz_ic_agent
            "clipboard" -> R.drawable.mz_ic_copy
            else -> R.drawable.mz_ic_apps
        }
    }

    private companion object {
        /** Hücre simgeden bu kadar geniş/uzun: ad ve dokunma payı. */
        const val CELL_EXTRA_W = 24
        const val CELL_EXTRA_H = 34
        const val NUMBERS_IN_PANEL = 3
        const val READ_WAIT_MS = 400L
        const val SETTLE_MS = 900L

        /** Tek iş parçacığı: donmuş uygulama her açılışta yeni bir bekleyen üretmesin. */
        val READER: ExecutorService by lazy { Executors.newSingleThreadExecutor() }
    }
}

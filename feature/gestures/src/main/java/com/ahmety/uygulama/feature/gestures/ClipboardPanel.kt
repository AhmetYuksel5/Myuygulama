package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.Locale

/**
 * Diğer uygulamaların üstünde açılan hızlı pano paneli.
 *
 * Geçmiş (sabitlenenler üstte), hazır metinler (doldurulabilir `{Alan}`
 * boşluklarıyla), anlık arama ve akıllı eylem düğmelerini (Ara, WhatsApp,
 * Harita, Bağlantıyı aç, IBAN) tek kartta sunar. Bir öğeye dokunulduğunda
 * panel kapanır ve metin aktif yazı kutusuna doğrudan yapıştırılır.
 */
internal object ClipboardPanel {

    private enum class Tab { HISTORY, SNIPPETS }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var rootCard: View? = null

    val showing: Boolean get() = root != null
    private var opening = false

    fun open(service: AccessibilityService): Boolean {
        if (showing) {
            close(service)
            return true
        }
        if (opening) return true
        opening = true
        // Açılırken mevcut panoyu bir kez daha oku ki kaçan kopya kalmasın.
        // Arka planda okuma boş döndüğü için odak alarak okunuyor.
        ClipboardWatcher.readWithFocus(service) {
            opening = false
            if (!showing) show(service)
        }
        return true
    }

    fun close(service: AccessibilityService, animated: Boolean = true) {
        val view = root ?: return
        val card = rootCard
        root = null
        rootCard = null
        val remove = { runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }; Unit }
        if (!animated || card == null) remove() else OverlayStyle.animateOut(card, OverlayStyle.Position.BOTTOM, remove)
    }

    private fun show(service: AccessibilityService) {
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val p = OverlayStyle.palette(service)
        fun dp(v: Int) = OverlayStyle.dp(service, v)

        val frame = OverlayStyle.dismissibleWindow(service, { close(service) })
        val card = OverlayStyle.card(service, p)

        val header = OverlayStyle.header(
            service,
            p,
            "Pano",
            onClose = { close(service) },
            dragHandle = true,
        )
        val editBtn = OverlayStyle.iconButton(service, p, R.drawable.mz_ic_edit, "Düzenle", onClick = {
            close(service, animated = false)
            OverlayStyle.openApp(service, MerkezDeepLink.Route.CLIPBOARD)
        })
        header.addView(
            editBtn,
            (header.childCount - 1).coerceAtLeast(0),
            LinearLayout.LayoutParams(dp(OverlayStyle.Size.TOUCH), dp(OverlayStyle.Size.TOUCH)),
        )
        card.addView(header)

        var activeTab = Tab.HISTORY
        var query = ""
        var fillingSnippet: ClipboardSnippet? = null

        lateinit var historyChip: TextView
        lateinit var snippetChip: TextView
        val contentHost = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }

        val searchBox = EditText(service).apply {
            hint = "Ara…"
            setHintTextColor(p.hint)
            setTextColor(p.onSurface)
            textSize = 14f
            isSingleLine = true
            background = fieldBg(service, p)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }

        val tabsRow = OverlayStyle.wrapRow(service, OverlayStyle.Space.XS)

        fun render() {
            contentHost.removeAllViews()
            OverlayStyle.selectChip(historyChip, p, activeTab == Tab.HISTORY)
            OverlayStyle.selectChip(snippetChip, p, activeTab == Tab.SNIPPETS)

            val snippetToFill = fillingSnippet
            if (snippetToFill != null) {
                searchBox.visibility = View.GONE
                renderTemplateFill(service, p, contentHost, snippetToFill, onBack = {
                    fillingSnippet = null
                    searchBox.visibility = View.VISIBLE
                    render()
                })
                return
            }

            searchBox.visibility = View.VISIBLE
            val normQ = query.trim().lowercase(Locale.forLanguageTag("tr"))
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
                            if (all.isEmpty()) "Pano boş." else "Eşleşme yok.",
                            color = p.muted,
                        ).apply { setPadding(dp(4), dp(12), dp(4), dp(12)) },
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
                            if (all.isEmpty()) "Hazır metin yok." else "Eşleşme yok.",
                            color = p.muted,
                        ).apply { setPadding(dp(4), dp(12), dp(4), dp(12)) },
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

        historyChip = OverlayStyle.chip(service, p, "Geçmiş", selected = true) {
            activeTab = Tab.HISTORY
            fillingSnippet = null
            render()
        }
        snippetChip = OverlayStyle.chip(service, p, "Hazır metinler", selected = false) {
            activeTab = Tab.SNIPPETS
            fillingSnippet = null
            render()
        }
        tabsRow.addView(historyChip)
        tabsRow.addView(snippetChip)
        card.addView(
            tabsRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(OverlayStyle.Space.XS)
            },
        )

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
                topMargin = dp(OverlayStyle.Space.XS)
                bottomMargin = dp(OverlayStyle.Space.XS)
            },
        )

        val maxScrollH = (service.resources.displayMetrics.heightPixels * 0.44f).toInt()
        val scroll = object : ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val capped = MeasureSpec.makeMeasureSpec(maxScrollH, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, capped)
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            addView(contentHost)
        }
        card.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        render()

        frame.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        val params = OverlayStyle.layoutParams(service, OverlayStyle.Position.BOTTOM, focusable = true)
        val added = runCatching { manager.addView(frame, params) }.isSuccess
        if (!added) return
        root = frame
        rootCard = card
        OverlayStyle.liftAboveKeyboard(frame, service)
        OverlayStyle.animateIn(card, OverlayStyle.Position.BOTTOM)
    }

    private fun buildHistoryRow(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        item: ClipboardItem,
        onRefresh: () -> Unit,
    ): View {
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }

        val bodyArea = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = OverlayStyle.ripple(p, dp(OverlayStyle.Radius.PANEL).toFloat())
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener { pasteAndClose(service, item.text) }
        }
        bodyArea.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY, item.text, maxLines = 3),
        )

        val meta = buildString {
            if (item.pinned) append("Sabitli · ")
            if (item.expiresAt > 0L) append("5 dk · ")
            append(relativeTime(item.timestamp))
        }
        bodyArea.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.MICRO, meta, color = p.muted).apply {
                setPadding(0, dp(4), 0, 0)
            },
        )
        container.addView(bodyArea)

        val actions = OverlayStyle.wrapRow(service, OverlayStyle.Space.XXS)
        val tags = ClipboardStore.detectTags(item.text)
        tags.forEach { tag ->
            when (tag) {
                is ClipboardTag.Phone -> {
                    actions.addView(
                        OverlayStyle.chip(service, p, "Ara", icon = R.drawable.mz_ic_phone) {
                            close(service, animated = false)
                            launchIntent(service, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${tag.normalized}")))
                        },
                    )
                    actions.addView(
                        OverlayStyle.chip(service, p, "WhatsApp", icon = R.drawable.mz_ic_chat) {
                            close(service, animated = false)
                            launchIntent(
                                service,
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${ScreenNumbers.forWhatsApp(tag.normalized)}")),
                            )
                        },
                    )
                }

                is ClipboardTag.Iban -> {
                    actions.addView(
                        OverlayStyle.chip(service, p, "IBAN kopyala", icon = R.drawable.mz_ic_copy) {
                            copyOnly(service, tag.iban, "IBAN kopyalandı")
                        },
                    )
                }

                is ClipboardTag.Url -> {
                    actions.addView(
                        OverlayStyle.chip(service, p, "Aç") {
                            close(service, animated = false)
                            launchIntent(service, Intent(Intent.ACTION_VIEW, Uri.parse(tag.url)))
                        },
                    )
                }

                is ClipboardTag.Address -> {
                    actions.addView(
                        OverlayStyle.chip(service, p, "Harita") {
                            close(service, animated = false)
                            launchIntent(
                                service,
                                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(tag.query)}")),
                            )
                        },
                    )
                }
            }
        }

        actions.addView(
            OverlayStyle.chip(service, p, if (item.pinned) "Sabitli" else "Sabitle", selected = item.pinned) {
                ClipboardStore.togglePin(service, item.id)
                onRefresh()
            },
        )
        actions.addView(
            OverlayStyle.chip(service, p, "Sil") {
                ClipboardStore.deleteItem(service, item.id)
                onRefresh()
            },
        )

        container.addView(
            actions,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            },
        )
        return container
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
            background = OverlayStyle.ripple(p, dp(OverlayStyle.Radius.PANEL).toFloat())
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener {
                if (placeholders.isEmpty()) {
                    pasteAndClose(service, snippet.body)
                } else {
                    onFill()
                }
            }
        }
        row.addView(OverlayStyle.text(service, p, OverlayStyle.TextRole.TITLE, snippet.title, maxLines = 1))
        row.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, snippet.body, color = p.muted, maxLines = 2).apply {
                setPadding(0, dp(3), 0, 0)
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
                setPadding(dp(4), dp(4), dp(4), dp(8))
            },
        )
        val placeholders = ClipboardStore.extractPlaceholders(snippet.body)
        val inputs = linkedMapOf<String, EditText>()
        placeholders.forEach { field ->
            val edit = EditText(service).apply {
                hint = field
                setHintTextColor(p.hint)
                setTextColor(p.onSurface)
                textSize = 14f
                isSingleLine = true
                background = fieldBg(service, p)
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            inputs[field] = edit
            host.addView(
                edit,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(OverlayStyle.Space.XS)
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

    /** Panoya koyar, paneli kapatır ve odak alttaki uygulamaya dönünce aktif kutuya yapıştırır. */
    private fun pasteAndClose(service: AccessibilityService, text: String) {
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ClipboardWatcher.suppressNext(text)
        cm?.setPrimaryClip(ClipData.newPlainText("Merkez", text))
        close(service, animated = false)
        // Panel kapanıp odak alttaki uygulamaya döndükten hemen sonra yapıştır.
        mainHandler.postDelayed({
            val pasted = pasteIntoFocusedField(service)
            if (!pasted) {
                OverlayStyle.toast(service, "Panoya kopyalandı")
            }
        }, 200L)
    }

    private fun pasteIntoFocusedField(service: AccessibilityService): Boolean {
        val focused = findFocusedEditable(service) ?: return false
        return runCatching {
            focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }.getOrDefault(false)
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
        cm?.setPrimaryClip(ClipData.newPlainText("Merkez", text))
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
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, OverlayStyle.dp(service, 1))),
        )
    }

    private fun fieldBg(context: Context, p: OverlayStyle.Palette) =
        android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = OverlayStyle.dp(context, OverlayStyle.Radius.BUBBLE).toFloat()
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

package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.Locale

/**
 * WhatsApp'ta mesaja dokununca üstünde küçük çubuk: Kopyala, kendi
 * mesajındaysa Düzenle (kullanıcı 2026-12-13).
 *
 * WhatsApp'ta mesaja kısa dokunmak bir şey yapmıyor; kopyalamak ya da
 * düzenlemek için basılı tutup menüde aramak gerekiyor. Düzenle o yolu
 * kullanıcının yerine yürüyor: mesaja basılı tutar, araç çubuğunda ya da ⋮
 * menüsünde "Düzenle"yi bulup basar. WhatsApp düzenlemeye yalnız ilk 15
 * dakikada izin veriyor; daha eskide menüde Düzenle yok, çubuk bunu söylüyor.
 */
object WhatsAppMessageBar {

    private const val PREFS = "merkez_whatsapp_cubuk"
    private const val KEY_ON = "acik"
    private val PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    private const val SHOW_MS = 5_000L

    /** Çubuk açıldıktan sonra gelen pencere haberleri onu kapatmasın diye. */
    private const val SETTLE_MS = 800L
    private var shownAt = 0L
    /** WhatsApp'ın en son öne gelen ekranının sınıfı; ekran değişince çubuk kalkıyor. */
    private var lastScreen: String? = null

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private val hideRunnable = Runnable { hide() }

    // Kopyala ve Düzenle ayrı ayrı açılıp kapanıyor (kullanıcı 2026-12-18); eski tek anahtarın
    // değeri ikisinin başlangıcı. Çevir, WhatsApp çevirmeni açıkken çıkıyor.
    private const val KEY_COPY = "kopyala"
    private const val KEY_EDIT = "duzenle"

    private fun prefs(c: android.content.Context) =
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    fun copyEnabled(c: android.content.Context) = prefs(c).getBoolean(KEY_COPY, prefs(c).getBoolean(KEY_ON, true))

    fun setCopyEnabled(c: android.content.Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_COPY, on).apply()

    fun editEnabled(c: android.content.Context) = prefs(c).getBoolean(KEY_EDIT, prefs(c).getBoolean(KEY_ON, true))

    fun setEditEnabled(c: android.content.Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_EDIT, on).apply()

    private fun translatorOn(c: android.content.Context) =
        com.ahmety.uygulama.feature.gestures.wacevirmen.SettingsRepository(c).isAssistantActive()

    /** Çubukta en az bir düğme çıkacak mı. */
    fun isEnabled(c: android.content.Context) = copyEnabled(c) || editEnabled(c) || translatorOn(c)

    fun onEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // WhatsApp içinde başka bir ekran açılınca (PDF, resim, profil) çubuk hemen kalkıyor;
            // bekleme süresi beklenmiyor: PDF'e dokununca açılan ekranın üstünde "Kopyala" kalıyordu
            // (kullanıcı 2026-12-16).
            val cls = event.className?.toString().orEmpty()
            if (pkg in PACKAGES && cls.startsWith("com.whatsapp") && !cls.contains("Popup") && cls != lastScreen) {
                val changed = lastScreen != null
                lastScreen = cls
                if (changed && root != null) {
                    hide()
                    return
                }
            }
            // Yalnız başka bir uygulamaya geçilince kapanıyor. Önceden her
            // pencere haberinde kapanıyordu; çubuğun kendisi eklenince ve
            // WhatsApp dokunuşta kendi penceresini tazeleyince de haber
            // geliyor, çubuk görünür görünmez kayboluyordu (kullanıcı 2026-12-13).
            val settled = System.currentTimeMillis() - shownAt > SETTLE_MS
            if (root != null && settled && pkg !in PACKAGES && pkg != service.packageName) hide()
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED || pkg !in PACKAGES) return
        if (!isEnabled(service)) return
        val source = runCatching { event.source }.getOrNull() ?: return
        // Bildirim perdesindeki WhatsApp bildirimi de aynı paketin adıyla
        // geliyor. Orada çubuk yalnız IBAN ya da telefon numarası varsa çıkıyor
        // ve yalnız onu kopyalıyor (kullanıcı 2026-12-13: "durduk yere kopyala
        // çıkıyor").
        val window = runCatching { source.window }.getOrNull()
        if (window != null && window.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) {
            val all = buildString { collectText(source, this, 0) }
            val value = NotificationCopy.value(all) ?: return
            val bounds = Rect().also { source.getBoundsInScreen(it) }
            show(service, source, value, own = false, bounds = bounds)
            return
        }
        // Yazı kutusuna dokunmak mesaja dokunmak değil: kutunun üstündeki sohbet listesi bir
        // mesaj satırı sanılıyor, "Kopyala" bir an çıkıp gidiyordu (kullanıcı 2026-12-16).
        if (source.isEditable || source.viewIdResourceName?.endsWith(":id/entry") == true) return
        val message = messageRow(source) ?: return
        // Belge (PDF) balonu: dokunuş belgeyi açıyor, kopyalanacak yazı değil.
        if (find(message) { it.viewIdResourceName?.contains("document", ignoreCase = true) == true } != null) return
        val text = messageText(message) ?: return
        // Düzenle yalnız gerçekten düzenlenebilecek mesajda: WhatsApp ilk 15
        // dakikadan sonra izin vermiyor, çubuk boşuna "Düzenle yok" demesin
        // (kullanıcı 2026-12-13). Saat zaten balonda yazıyor, ayrı dinleyici yok.
        val mine = isOwn(message)
        val own = mine && editEnabled(service) && EditWindow.open(sentTime(message))
        val bounds = Rect().also { message.getBoundsInScreen(it) }
        // Çevir yalnız WhatsApp çevirmeni açıksa ve gelen mesajda (kullanıcı 2026-12-18:
        // "çevirmen aktifse aktif olan kişilerde gözüksün"). Basınca çevirmen o mesajda çalışıyor.
        val translate = if (!mine && translatorOn(service)) {
            { com.ahmety.uygulama.feature.gestures.wacevirmen.WaCevirmen.translate(text, bounds); Unit }
        } else {
            null
        }
        // Hiç düğme kalmıyorsa çubuk çıkmıyor.
        if (!copyEnabled(service) && !own && translate == null) return
        show(service, message, text, own, bounds, translate)
    }

    private fun collectText(node: AccessibilityNodeInfo, out: StringBuilder, depth: Int) {
        if (depth > 10 || out.length > 4000) return
        node.text?.let { out.append(it).append('\n') }
        for (i in 0 until node.childCount) {
            runCatching { node.getChild(i) }.getOrNull()?.let { collectText(it, out, depth + 1) }
        }
    }

    /** Dokunulan düğümden yukarı çıkıp mesaj satırını bulur. */
    private fun messageRow(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(6) {
            val current = n ?: return null
            val count = countMatches(current) { it.viewIdResourceName?.endsWith(":id/message_text") == true }
            // Birden çok mesaj içeren düğüm satır değil, sohbet listesinin kendisi: dokunuş
            // bir mesaja değil, listenin dışındaki bir yere (yazı kutusu, üst çubuk) yapılmış.
            if (count > 1) return null
            if (count == 1) return current
            n = current.parent
        }
        return null
    }

    private fun messageText(row: AccessibilityNodeInfo): String? =
        find(row) { it.viewIdResourceName?.endsWith(":id/message_text") == true }
            ?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Kendi mesajın mı: WhatsApp yalnız giden mesajda iletim işaretini
     * (tik) "status" kimliğiyle koyuyor.
     */
    private fun isOwn(row: AccessibilityNodeInfo): Boolean =
        find(row) { it.viewIdResourceName?.endsWith(":id/status") == true } != null

    /** Balondaki gönderim saati ("10:47"); WhatsApp onu "date" kimliğiyle koyuyor. */
    private fun sentTime(row: AccessibilityNodeInfo): String? =
        find(row) { it.viewIdResourceName?.endsWith(":id/date") == true }?.text?.toString()

    private fun countMatches(node: AccessibilityNodeInfo, depth: Int = 0, match: (AccessibilityNodeInfo) -> Boolean): Int {
        if (depth > 12) return 0
        var n = if (match(node)) 1 else 0
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            n += countMatches(child, depth + 1, match)
            if (n > 1) return n
        }
        return n
    }

    private fun find(node: AccessibilityNodeInfo, depth: Int = 0, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (depth > 12) return null
        if (match(node)) return node
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            find(child, depth + 1, match)?.let { return it }
        }
        return null
    }

    private fun show(
        service: AccessibilityService,
        message: AccessibilityNodeInfo,
        text: String,
        own: Boolean,
        bounds: Rect,
        translate: (() -> Unit)? = null,
    ) {
        hide()
        val wm = service.getSystemService(WindowManager::class.java) ?: return
        val bar = menuBar(service, own, onCopy = {
            hide()
            copy(service, text)
        }, onEdit = {
            hide()
            edit(service, message)
        }, onTranslate = translate?.let { t -> { hide(); t() } })
        bar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val screenW = service.resources.displayMetrics.widthPixels
        val gap = OverlayStyle.dp(service, OverlayStyle.Space.XXS)
        val top = OverlayStyle.statusBarHeight(service)
        // Mesajın bittiği yerde, altında (kullanıcı 2026-12-18: "en üstte gözükmesin");
        // altta yer yoksa üstünde. Yatayda sağa yaslı: sağ elin başparmağı oraya
        // uzanıyor (kullanıcı 2026-12-13).
        val screenH = service.resources.displayMetrics.heightPixels
        val below = bounds.bottom + gap
        val above = bounds.top - bar.measuredHeight - gap
        val y = (if (below + bar.measuredHeight < screenH - top * 3 || above <= top) below else above)
            .coerceIn(top, (screenH - bar.measuredHeight - top * 3).coerceAtLeast(top))
        val edge = OverlayStyle.dp(service, OverlayStyle.Space.XS)
        val x = (screenW - bar.measuredWidth - edge).coerceAtLeast(edge)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
        // Dışarıya dokununca kapanıyor (dokunuş alttaki WhatsApp'a yine gidiyor).
        bar.setOnTouchListener { _, e ->
            if (e.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) hide()
            false
        }
        if (runCatching { wm.addView(bar, params) }.isFailure) return
        root = bar
        shownAt = System.currentTimeMillis()
        // İmleç ve kenar şeritleri her yüzen pencerenin üstünde kalmalı (kullanıcı 2026-12-18).
        QuickCursorService.raise()
        handler.postDelayed(hideRunnable, SHOW_MS)
    }

    /**
     * WhatsApp'ın kendi açılır menüsüne benzeyen çubuk: düz yüzey, yumuşak
     * gölge, simge ve yanında yazı (kullanıcı 2026-12-13: çipli hâli "demode"
     * duruyordu). Renkler WhatsApp'ın açık / koyu temasına göre.
     */
    private fun menuBar(
        service: AccessibilityService,
        own: Boolean,
        onCopy: () -> Unit,
        onEdit: () -> Unit,
        onTranslate: (() -> Unit)? = null,
    ): LinearLayout {
        val night = (service.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val surface = if (night) 0xFF233138.toInt() else 0xFFFFFFFF.toInt()
        val textColor = if (night) 0xFFE9EDEF.toInt() else 0xFF111B21.toInt()
        val iconColor = if (night) 0xFFAEBAC1.toInt() else 0xFF54656F.toInt()
        val line = if (night) 0x1FFFFFFF else 0x14000000
        fun dp(v: Int) = OverlayStyle.dp(service, v)
        val bar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surface)
                cornerRadius = dp(12).toFloat()
            }
            elevation = dp(6).toFloat()
            clipToOutline = true
        }
        fun item(icon: Int, label: String, onClick: () -> Unit): View =
            LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                // Simge aynı boyda; çevresindeki boşluk daraldı (kullanıcı
                // 2026-12-13: "butonları küçültürsen sevinirim").
                setPadding(dp(10), dp(7), dp(12), dp(7))
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(line), null,
                    android.graphics.drawable.ColorDrawable(0xFFFFFFFF.toInt()),
                )
                isClickable = true
                contentDescription = label
                setOnClickListener { onClick() }
                addView(
                    android.widget.ImageView(service).apply {
                        setImageResource(icon)
                        imageTintList = android.content.res.ColorStateList.valueOf(iconColor)
                    },
                    LinearLayout.LayoutParams(dp(20), dp(20)),
                )
                addView(
                    android.widget.TextView(service).apply {
                        text = label
                        textSize = 14f
                        setTextColor(textColor)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = dp(6) },
                )
            }
        fun divider() {
            if (bar.childCount == 0) return
            bar.addView(
                View(service).apply { setBackgroundColor(line) },
                LinearLayout.LayoutParams(maxOf(1, dp(1) / 2 + 1), dp(20)),
            )
        }
        if (copyEnabled(service)) bar.addView(item(com.ahmety.uygulama.core.designsystem.R.drawable.mz_ic_copy, "Kopyala", onCopy))
        if (own) {
            divider()
            bar.addView(item(com.ahmety.uygulama.core.designsystem.R.drawable.mz_ic_edit, "Düzenle", onEdit))
        }
        if (onTranslate != null) {
            divider()
            bar.addView(item(com.ahmety.uygulama.core.designsystem.R.drawable.mz_ic_translate, "Çevir", onTranslate))
        }
        return bar
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        val view = root ?: return
        root = null
        runCatching { view.context.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun copy(service: AccessibilityService, text: String) {
        val cm = service.getSystemService(ClipboardManager::class.java) ?: return
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("WhatsApp", text)) }
        // Android 13+ kopyalandığını kendisi gösteriyor; eskisinde kısa yazı.
        if (android.os.Build.VERSION.SDK_INT < 33) OverlayStyle.toast(service, "Kopyalandı")
    }

    /**
     * Mesaja basılı tutar, sonra "Düzenle"yi arar: önce araç çubuğunda, yoksa
     * ⋮ menüsünü açıp orada. Ekran her adımda biraz geç güncellendiği için
     * birkaç kez bakılıyor.
     */
    private fun edit(service: AccessibilityService, message: AccessibilityNodeInfo) {
        val target = clickableUp(message, longClick = true) ?: message
        if (!target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            OverlayStyle.toast(service, "Mesaj seçilemedi.")
            return
        }
        var tries = 0
        var openedMenu = false
        fun step() {
            tries++
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
            val windows = runCatching { service.windows }.getOrNull().orEmpty().mapNotNull { runCatching { it.root }.getOrNull() }
            val all = (listOfNotNull(root) + windows).distinct()
            val editNode = all.firstNotNullOfOrNull { r -> find(r) { labelOf(it) in EDIT_WORDS } }
            if (editNode != null) {
                (clickableUp(editNode) ?: editNode).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            if (!openedMenu) {
                val more = all.firstNotNullOfOrNull { r -> find(r) { labelOf(it) in MORE_WORDS } }
                if (more != null) {
                    openedMenu = true
                    (clickableUp(more) ?: more).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            }
            if (tries < 8) {
                handler.postDelayed({ step() }, 250L)
            } else {
                OverlayStyle.toast(service, "Düzenle yok; WhatsApp yalnız ilk 15 dakikada izin veriyor.")
            }
        }
        handler.postDelayed({ step() }, 300L)
    }

    private fun labelOf(node: AccessibilityNodeInfo): String =
        (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase(Locale("tr")).orEmpty()

    private val EDIT_WORDS = setOf("düzenle", "edit")
    private val MORE_WORDS = setOf("diğer seçenekler", "daha fazla seçenek", "more options")

    private fun clickableUp(node: AccessibilityNodeInfo, longClick: Boolean = false): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(5) {
            val current = n ?: return null
            if (if (longClick) current.isLongClickable else current.isClickable) return current
            n = current.parent
        }
        return null
    }
}

/**
 * Bildirimde kopyalanmaya değer tek şey: önce IBAN (boşluksuz, banka
 * uygulamaları öyle bekliyor), yoksa telefon numarası. Ayrı nesne: çubuğun
 * kendisi Android'e bağlı, bu kısım bilgisayarda da sınanabilsin.
 */
internal object NotificationCopy {
    private val IBAN = Regex("""\b[A-Z]{2}\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,4})?\b""")

    fun value(text: String): String? {
        IBAN.find(text.uppercase(Locale.ROOT))?.let { match ->
            val iban = match.value.replace(" ", "")
            if (iban.length in 15..34) return iban
        }
        return ScreenNumbers.find(text).firstOrNull()
    }
}

/**
 * Giden mesaj hâlâ düzenlenebilir mi. Yalnız saat biliniyor, gün bilinmiyor:
 * dünün aynı saatindeki mesaj yanlışlıkla açık sayılabilir; nadir, ve o
 * durumda eski davranış (basınca "Düzenle yok" uyarısı) sürüyor.
 */
internal object EditWindow {
    private const val LIMIT_MIN = 15
    private val CLOCK = Regex("""(\d{1,2})[:.](\d{2})\s*([AaPp][Mm]|ÖÖ|ÖS|öö|ös)?""")

    /** Saat okunamazsa açık sayılıyor: emin olmadan düğmeyi saklamayalım. */
    fun open(time: String?, now: java.util.Calendar = java.util.Calendar.getInstance()): Boolean {
        val m = CLOCK.find(time ?: return true) ?: return true
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].toInt()
        val suffix = m.groupValues[3].lowercase(Locale.ROOT)
        if (suffix == "pm" || suffix == "ös") { if (hour < 12) hour += 12 }
        if (suffix == "am" || suffix == "öö") { if (hour == 12) hour = 0 }
        if (hour > 23 || minute > 59) return true
        val nowMin = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
        val ago = (nowMin - (hour * 60 + minute) + 1440) % 1440
        // Telefonla sunucu saati bir iki dakika kayabiliyor; "gelecekteki" saat yeni sayılıyor.
        return ago <= LIMIT_MIN || ago >= 1440 - 2
    }
}

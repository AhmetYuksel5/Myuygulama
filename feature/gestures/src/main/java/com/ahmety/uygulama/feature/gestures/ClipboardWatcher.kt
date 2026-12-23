package com.ahmety.uygulama.feature.gestures

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

/**
 * Arka planda kopyalanan metinleri yakalayıp [ClipboardStore]'a kaydeder.
 *
 * İki yolla çalışır:
 * 1. `READ_CLIPBOARD` izni verilmişse [ClipboardManager.OnPrimaryClipChangedListener]
 *    her kopyada anında tetiklenir (en sağlam yol).
 * 2. İzin yoksa bile erişilebilirlik servisi "Kopyala" / "Copy" düğmesine
 *    basıldığını gördüğünde kısa bir gecikmeyle panoyu okumayı dener.
 *
 * Banka, şifre yöneticisi, şifre kutusu ve Android 13+ hassas pano bayrağı
 * taşıyan kopyalar hiç kaydedilmez.
 */
internal object ClipboardWatcher {

    private val handler = Handler(Looper.getMainLooper())
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var appContext: Context? = null

    /** Hangi an hangi uygulama öndeydi; yalnız ana iş parçacığında. */
    private val sources = CopySources()

    @Volatile
    private var suppressUntilMs: Long = 0L

    @Volatile
    private var lastSuppressedText: String = ""

    /** Panonun kendi kopyalarının etiketi: süre sınırı dolduktan sonra okunsa da geçmişe girmesin. */
    const val OWN_LABEL = "MyUygulama Pano"

    private const val SYSTEM_UI = "com.android.systemui"
    private const val IME_CACHE_MS = 30_000L
    private var imePkg = ""
    private var imeReadAt = 0L

    private val COPY_LABELS = setOf(
        "kopyala", "copy", "tümünü kopyala", "copy all", "bağlantıyı kopyala", "copy link",
        "metni kopyala", "copy text", "panoya kopyala", "copy to clipboard",
    )
    /** "kopyala", "copy", "copy_button" gibi; "copyright" gibi kelimelere takılmasın diye sınırlı. */
    private val COPY_WORD = Regex("""(^|[^\p{L}])(kopyala|copy)([^\p{L}]|$)""")
    private const val COPY_LABEL_MAX = 40
    private val COPIED_WORDS = listOf("kopyalandı", "panoya", "copied", "clipboard")

    @Volatile
    private var lastGrabMs: Long = 0L
    private const val GRAB_GAP_MS = 600L

    @Volatile
    private var lastReadDoneMs: Long = 0L
    private const val AFTER_READ_QUIET_MS = 2_500L

    fun start(context: Context) {
        val ctx = context.applicationContext
        if (listener != null) return
        appContext = ctx
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val l = ClipboardManager.OnPrimaryClipChangedListener {
            captureNow(ctx)
        }
        listener = l
        runCatching { cm.addPrimaryClipChangedListener(l) }
    }

    fun stop(context: Context) {
        val l = listener ?: return
        listener = null
        val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { cm?.removePrimaryClipChangedListener(l) }
        handler.removeCallbacksAndMessages(null)
    }

    /** Bizim panelimiz yapıştırma için panoya yazdığında aynı öğeyi tekrar yakalamayalım. */
    fun suppressNext(text: String, windowMs: Long = 1_500L) {
        lastSuppressedText = text.trim()
        suppressUntilMs = System.currentTimeMillis() + windowMs
    }

    /** Erişilebilirlik olaylarından aktif uygulama, şifre alanı ve Kopyala tıklamalarını izler. */
    fun onAccessibilityEvent(context: Context, event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            pkg.isNotEmpty() && isAppWindow(context, pkg, event.className)
        ) {
            sources.note(System.currentTimeMillis(), pkg, password = false)
        }
        if ((event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) &&
            pkg != SYSTEM_UI && !isKeyboard(context, pkg)
        ) {
            val password = event.isPassword || (runCatching { event.source?.isPassword }.getOrDefault(false) == true)
            sources.notePassword(System.currentTimeMillis(), password)
        }
        // Kendi kartlarımızdaki "Kopyala" düğmesi kopya yakalatmasın: odak
        // alan görünmez pencere kartın odağını çalıp yazı kutusunu bir anlığına
        // takıyordu (kullanıcı 2026-12-07). Kendi kopyamız zaten pano
        // dinleyicisinden geliyor, çünkü o an odak bizde.
        if (pkg == context.packageName) return
        val tr = Locale.forLanguageTag("tr")
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val clicked = buildString {
                event.text?.forEach { append(it).append(' ') }
                event.contentDescription?.let { append(it) }
            }.trim().lowercase(tr)
            // Düğme adı kelimenin içinde de geçebilir: Claude "Mesajı kopyala",
            // kod kutuları "Kodu kopyala" diyor; yalnız başta arayınca bu kopyalar
            // kaçıyordu (kullanıcı 2026-12-14: Gboard'da var, bizde yok). Uzun
            // yazı bir düğme adı değil, mesaj balonunun kendisi: ona basmak kopya sayılmasın.
            val viewId = runCatching { event.source?.viewIdResourceName }.getOrNull().orEmpty().lowercase(tr)
            val copyButton = clicked.isNotEmpty() &&
                (COPY_LABELS.any { clicked == it || clicked.startsWith(it) } ||
                    (clicked.length <= COPY_LABEL_MAX && COPY_WORD.containsMatchIn(clicked)))
            if (copyButton || viewId.substringAfter('/').contains("copy")) {
                scheduleRead(context, 250L, clicked = true)
            }
        }
        // Birçok uygulama (WhatsApp, Chrome, Telegram) kopyalayınca
        // "Kopyalandı" bildirimi gösteriyor; düğmenin adı tanınmasa bile buradan
        // yakalanıyor.
        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED &&
            event.parcelableData !is android.app.Notification
        ) {
            val said = event.text?.joinToString(" ").orEmpty().lowercase(tr)
            // Bizim okumamızdan sonra Android "…panonuzdan yapıştırdı" diyor;
            // onu kopya sanmak sonsuz döngü olurdu.
            val ours = said.contains("yapıştır") || said.contains("paste")
            if (!ours && COPIED_WORDS.any { said.contains(it) }) scheduleRead(context, 100L)
        }
        // Android 13+ kopyalayınca sol altta kendi pano balonunu açıyor.
        if ((event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) &&
            pkg == SYSTEM_UI &&
            event.className?.toString()?.contains("clipboard", ignoreCase = true) == true
        ) {
            scheduleRead(context, 100L)
        }
    }

    /**
     * Android 10'dan beri arka plandaki uygulama panoyu okuyamıyor: okuma boş
     * dönüyor, değişiklik haberi de gelmiyor. Okuyabilen yalnız odaktaki
     * pencerenin sahibi. Bu yüzden kopya anında görünmez, 1 piksellik bir
     * pencere bir anlığına odak alıyor, panoyu okuyup kapanıyor.
     * FLAG_ALT_FOCUSABLE_IM: açık klavye kapanmasın, yazı kutusu yerinde kalsın.
     *
     * Okumadan sonraki sessiz süre yalnız "kopyalandı" yazıları için: kendi okumamızın
     * bildirimi döngü kurmasın. [clicked] gerçek bir düğme; o sırada da okunuyor, yoksa
     * arka arkaya iki kopyanın ikincisi kaçıyordu.
     */
    private fun scheduleRead(context: Context, delayMs: Long, clicked: Boolean = false) {
        val now = System.currentTimeMillis()
        if (now - lastGrabMs < GRAB_GAP_MS) return
        if (!clicked && now - lastReadDoneMs < AFTER_READ_QUIET_MS) return
        lastGrabMs = now
        handler.postDelayed({ readWithFocus(context) }, delayMs)
    }

    /**
     * Pencerenin sahibi bir uygulama mı. Sistemin pano balonu ve klavye kopyanın hemen
     * ardından geliyor; onlar "kaynak" sayılınca bankadan yapılan kopya süzgeçten
     * geçiyordu. Bizim de yalnız ekranlarımız sayılıyor, üstte çizdiğimiz kartlar değil.
     */
    internal fun isAppWindow(context: Context, pkg: String, className: CharSequence?): Boolean = when {
        pkg == SYSTEM_UI -> false
        pkg == context.packageName -> className?.endsWith("Activity") == true
        else -> !isKeyboard(context, pkg)
    }

    /** Seçili klavye uygulaması mı; ayar her olayda sorulmasın diye kısa süre tutuluyor. */
    internal fun isKeyboard(context: Context, pkg: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (imeReadAt == 0L || now - imeReadAt > IME_CACHE_MS) {
            imeReadAt = now
            imePkg = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            }.getOrNull().orEmpty().substringBefore('/')
        }
        return pkg.isNotEmpty() && pkg == imePkg
    }

    fun readWithFocus(context: Context, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        if (!ClipboardStore.isEnabled(app)) { then?.invoke(); return }
        val service = context as? android.accessibilityservice.AccessibilityService
            ?: QuickCursorService.current()
        val wm = service?.getSystemService(android.view.WindowManager::class.java)
        if (service == null || wm == null) {
            captureNow(app)
            then?.invoke()
            return
        }
        val view = android.view.View(service)
        var done = false
        fun finish() {
            if (done) return
            done = true
            captureNow(app)
            lastReadDoneMs = System.currentTimeMillis()
            runCatching { wm.removeView(view) }
            // Kayıt arka planda yazılıyor; panel ondan sonra açılsın ki yeni kopya listede olsun.
            if (then != null) writer.execute { handler.post { then() } }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            // Odak geldiği an pano okunabilir; biraz bekleyince sistem de
            // odağı kaydetmiş oluyor.
            if (focused) handler.postDelayed({ finish() }, 40L)
        }
        val params = android.view.WindowManager.LayoutParams(
            1, 1,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            x = 0; y = 0
            alpha = 0f
        }
        if (runCatching { wm.addView(view, params) }.isFailure) {
            captureNow(app)
            then?.invoke()
            return
        }
        // Odak gelmezse (kilit ekranı, tam ekran oyun) pencere asılı kalmasın.
        handler.postDelayed({ finish() }, 700L)
    }

    fun captureNow(context: Context) {
        if (!ClipboardStore.isEnabled(context)) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        if (clip.itemCount <= 0) return

        val sensitiveExtra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }

        val item = runCatching { clip.getItemAt(0) }.getOrNull() ?: return
        // Görsel kopyası metin geçmişine girmesin: coerceToText adresteki
        // dosyayı "metin" diye okuyup EXIF/JPEG baytlarını yazıya döküyordu
        // (kullanıcı 2026-12-13). Görseller panelin üstündeki şeritten geliyor.
        if (item.text.isNullOrEmpty() && item.htmlText.isNullOrEmpty() && item.uri != null &&
            !isTextUri(context, clip.description, item.uri)
        ) {
            return
        }
        val text = runCatching { item.coerceToText(context)?.toString() }
            .getOrNull().orEmpty().trim()
        if (text.isEmpty()) return

        val now = System.currentTimeMillis()
        // Kopyanın kendi anı. Bir kez işlenen kopya (kaydedilmeyen de) bir daha işlenmiyor:
        // panel her açılışta okuduğu için silinen kayıt geri geliyordu. Anı bildirmeyen
        // telefonda (0) eskisi gibi şimdiki an sayılıyor.
        val stamp = clip.description?.timestamp ?: 0L
        if (stamp > 0L) {
            if (stamp == ClipboardStore.lastClipAt(context)) return
            ClipboardStore.setLastClipAt(context, stamp)
        }
        val copiedAt = if (stamp > 0L) minOf(stamp, now) else now
        if (clip.description?.label?.toString() == OWN_LABEL) return
        if (copiedAt <= suppressUntilMs && text == lastSuppressedText) return

        val (source, password) = sources.at(copiedAt)
        // Geçmiş dosyası okunup yazılıyor; ana iş parçacığında yapılınca
        // kopyalama / kesme anında yazı kutusu takılıyordu.
        writer.execute {
            runCatching {
                ClipboardStore.addCopy(
                    context = context,
                    rawText = text,
                    sourcePkg = source,
                    isPasswordField = password,
                    isSensitiveExtra = sensitiveExtra,
                    nowMs = now,
                    copiedAtMs = copiedAt,
                )
            }
        }
    }

    /**
     * Yalnız adresi olan bir kopya ancak gerçekten yazıysa okunur. Hem
     * kopyanın beyan ettiği türe hem dosyanın kendi türüne bakılıyor: bazı
     * uygulamalar resmi "text/plain" diye de beyan ediyor.
     */
    private fun isTextUri(context: Context, desc: ClipDescription?, uri: android.net.Uri): Boolean {
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if (type.startsWith("image/") || type.startsWith("video/") || type.startsWith("audio/")) return false
        if (type.startsWith("text/")) return true
        // Türünü söylemeyen ya da "belge" diye veren kopya (Claude uzun yazıyı
        // böyle koyuyor) da yazı sayılıyor; resim baytı olup olmadığına
        // ClipboardStore.looksLikeBinaryJunk ayrıca bakıyor.
        return desc == null || (0 until desc.mimeTypeCount).none {
            val m = desc.getMimeType(it)
            m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/")
        }
    }

    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
}

/**
 * Kopyanın hangi uygulamada yapıldığı. Pano çoğu zaman kopyadan sonra, başka bir uygulamada
 * okunuyor; o an öndekine bakınca bankadan yapılan kopya tarayıcıdan gelmiş gibi
 * kaydediliyor, bankaya geçmeden önceki kopya da banka sanılıp atılıyordu.
 */
internal class CopySources {

    data class Source(val pkg: String, val password: Boolean)

    private val seen = ArrayDeque<Pair<Long, Source>>()

    fun note(atMs: Long, pkg: String, password: Boolean) {
        val next = Source(pkg, password)
        if (seen.lastOrNull()?.second == next) return
        seen.addLast(atMs to next)
        while (seen.size > LIMIT) seen.removeFirst()
    }

    /** Aynı uygulamada odak bir şifre kutusuna geldi ya da ondan çıktı. */
    fun notePassword(atMs: Long, password: Boolean) = note(atMs, seen.lastOrNull()?.second?.pkg.orEmpty(), password)

    /** [atMs] anında önde olan uygulama; bilinmiyorsa boş. */
    fun at(atMs: Long): Source = seen.lastOrNull { it.first <= atMs }?.second ?: Source("", false)

    private companion object {
        const val LIMIT = 80
    }
}

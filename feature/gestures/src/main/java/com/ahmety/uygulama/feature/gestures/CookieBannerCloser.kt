package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * Tarayıcıda çıkan çerez onay penceresinde "Reddet"e kendiliğinden basar
 * (kullanıcı 2026-12-20: "çerezler engellemedi halbuki açık"). DNS süzgeci
 * pencereyi ancak başka bir hizmetten geliyorsa durdurabiliyor; DW gibi siteler
 * pencereyi kendi sunucusundan getiriyor. Pencere ekrana gelince erişilebilirlik
 * onu da okuyabiliyor; reddetme düğmesi aranıp basılıyor.
 *
 * Yanlış bir "Reddet"e basmamak için üç şart birlikte aranıyor: yalnız
 * tarayıcılarda, düğmenin hemen yanında bir "Kabul" düğmesi duruyor ve ikisini
 * saran küçük kutunun içinde çerezden söz ediliyor. Sayfanın başka yerindeki
 * (alt bilgideki "Çerez politikası" gibi) söz sayılmıyor: izin onaylama
 * panelindeki, davetteki ya da ödemedeki "Reddet"e basmak geri alınamaz.
 * Emin olunmayan yerde hiçbir şey yapılmıyor. Kabul düğmesine hiç basılmıyor.
 */
internal object CookieBannerCloser {
    private val TR = Locale.forLanguageTag("tr")

    private val BROWSERS = listOf(
        "com.android.chrome", "com.chrome.", "org.chromium.", "com.sec.android.app.sbrowser",
        "org.mozilla.", "com.microsoft.emmx", "com.opera.", "com.brave.browser",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.kiwibrowser.browser",
        "com.huawei.browser", "com.hihonor.browser", "com.mi.globalbrowser", "com.yandex.browser",
    )

    /**
     * Onay penceresinin konusu. "Gizlilik", "kişisel veri", "KVKK" bilerek yok: onlar
     * başvuru ve sözleşme onaylarında da geçiyor, oradaki "Reddet" gerçek bir cevap.
     */
    private val COOKIE_WORDS = listOf("çerez", "cookie").map(::fold)

    /** Reddetme düğmeleri; düğmenin tüm yazısı bunlardan biriyle başlamalı. */
    private val REJECT = listOf(
        "tümünü reddet", "hepsini reddet", "reddediyorum", "reddet", "kabul etmiyorum",
        "yalnızca gerekli", "sadece gerekli", "yalnızca zorunlu", "sadece zorunlu", "zorunlu olanlar",
        "reject all", "reject", "decline all", "decline", "i decline", "refuse", "disagree",
        "only necessary", "necessary only", "only essential", "essential only", "use necessary",
        "alle ablehnen", "ablehnen", "nur notwendige", "tout refuser", "refuser",
    ).map(::fold)

    /** Yalnız çerez penceresinde görülen düğmeler; bunlarda çerez sözünün kısa bir başlıkta geçmesi yetiyor. */
    private val ONLY_NECESSARY = listOf(
        "yalnızca gerekli", "sadece gerekli", "yalnızca zorunlu", "sadece zorunlu", "zorunlu olanlar",
        "only necessary", "necessary only", "only essential", "essential only", "use necessary", "nur notwendige",
    ).map(::fold)

    private val ACCEPT = listOf(
        "kabul", "tümünü kabul", "hepsini kabul", "tüm çerezleri kabul", "çerezleri kabul", "onayla", "izin ver",
        "accept", "i accept", "agree", "i agree", "allow",
        "zustimmen", "akzeptieren", "alle akzeptieren", "accepter", "tout accepter",
    ).map(::fold)

    /** Yalnız bilgi veren çerez şeridinin düğmesi; onun yanındaki "Reddet" şeride ait değil. */
    private val DISMISS = listOf(
        "tamam", "anladım", "ok", "okay", "got it", "i understand", "understood", "verstanden",
    ).map(::fold).toSet()

    @Volatile
    private var enabledAt = 0L
    @Volatile
    private var enabled = false
    @Volatile
    private var lastClick = 0L
    @Volatile
    private var scanning = false
    // İlk kullanımda kuruluyor: düğme yazısı denetimleri Android'siz sınanabilsin.
    private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val worker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }
    private var pending: Runnable? = null

    // Yalnız ana iş parçacığında: bekleyen taramanın ilk isteği, boş dönen tarama sayısı ve
    // sıradaki tam taramanın en erken anı.
    private var firstPendingAt = 0L
    private var misses = 0
    private var nextScanAt = 0L
    private var late: Runnable? = null

    // Yalnız tarama iş parçacığında: son bakılan sayfa ve o sayfada basılan düğmeler.
    private var page: String? = null
    private val pressed = HashSet<String>()

    /** Ayar değişti: saklanan değer beklenmeden yeniden okunsun. */
    fun invalidate() {
        enabledAt = 0L
    }

    /** Ayar açık mı; servis sayfa değişikliği haberini buna göre istiyor. */
    fun wanted(context: android.content.Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        // Ayar on saniyede bir okunuyor; her olayda dosyaya bakmak gereksiz.
        if (enabledAt == 0L || now - enabledAt > 10_000L) {
            enabled = runCatching { AdBlockDns.current(context).cookies }.getOrDefault(false)
            enabledAt = now
        }
        return enabled
    }

    fun onEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (BROWSERS.none { pkg == it || pkg.startsWith(it) }) return
        if (!wanted(service)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastClick < 3_000L) return
        // Yeni pencere: seyrekleşme yeniden baştan.
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            misses = 0
            nextScanAt = 0L
        }
        // Sayfa yüklenirken saniyede onlarca haber geliyor: son haberden 0,6 sn sonra bir kez
        // taranıyor (sayfa durulunca); pencere de o an çıkmış oluyor. Hiç durulmayan sayfada
        // (akan haber, sayaç) bekleyen tarama iki saniyeden sonra artık ertelenmiyor.
        if (pending == null) firstPendingAt = now else if (now - firstPendingAt > MAX_WAIT_MS) return
        plan(service, pkg)
    }

    private fun plan(service: AccessibilityService, pkg: String) {
        pending?.let { handler.removeCallbacks(it) }
        val run = Runnable {
            pending = null
            start(service, pkg)
        }
        pending = run
        handler.postDelayed(run, QUIET_MS)
    }

    private enum class Outcome { NONE, EMPTY, TOO_SOON, PRESSED }

    /**
     * Sayfaya bakar. Tam tarama binlerce düğüm geziyor ve cevapları tarayıcının kendi arayüz
     * iş parçacığı veriyor; içeriği sürekli değişen ama penceresi olmayan sayfada bu bütün gün
     * sürüyordu. Boş dönen her taramadan sonra ara açılıyor; sayfanın başlığı değişince (yeni
     * sayfa) yine hemen bakılıyor.
     */
    private fun start(service: AccessibilityService, pkg: String) {
        if (!wanted(service)) return
        if (scanning) {
            firstPendingAt = SystemClock.elapsedRealtime()
            plan(service, pkg)
            return
        }
        scanning = true
        val due = SystemClock.elapsedRealtime() >= nextScanAt
        // Uzun sayfada ağaç binlerce düğüm; ana iş parçacığını tutmasın.
        worker.execute {
            var outcome = Outcome.NONE
            var newPage = false
            try {
                val root = runCatching { service.rootInActiveWindow }.getOrNull()
                if (root != null && root.packageName?.toString() == pkg) {
                    val now = pageOf(root)
                    if (now != page) {
                        page = now
                        pressed.clear()
                        newPage = true
                    }
                    outcome = if (!due && !newPage) Outcome.TOO_SOON else press(root)
                }
            } catch (_: RuntimeException) {
                // Sayfa tarama sırasında değişti ya da kapandı; bir sonraki haberde yeniden bakılır.
            } finally {
                handler.post { finish(service, pkg, outcome, newPage) }
            }
        }
    }

    private fun finish(service: AccessibilityService, pkg: String, outcome: Outcome, newPage: Boolean) {
        scanning = false
        val now = SystemClock.elapsedRealtime()
        if (newPage) {
            misses = 0
            nextScanAt = 0L
        }
        // Sayfaya tam bakıldıysa bekleyen geç tarama gereksiz.
        if (outcome == Outcome.EMPTY || outcome == Outcome.PRESSED) dropLate()
        when (outcome) {
            Outcome.PRESSED -> {
                lastClick = now
                misses = 0
                nextScanAt = 0L
            }
            Outcome.EMPTY -> {
                misses++
                nextScanAt = now + backoff(misses)
            }
            // Bu haberi pencerenin kendisi getirmiş olabilir ve sayfa bir daha kıpırdamayabilir.
            Outcome.TOO_SOON -> if (late == null) {
                val run = Runnable {
                    late = null
                    start(service, pkg)
                }
                late = run
                handler.postDelayed(run, (nextScanAt - now).coerceAtLeast(0L))
            }
            Outcome.NONE -> Unit
        }
    }

    private fun dropLate() {
        late?.let { handler.removeCallbacks(it) }
        late = null
    }

    /** Boş dönen [misses]. taramadan sonra beklenecek süre: 1, 2, 4, 8, 16, sonra 30 sn. */
    internal fun backoff(misses: Int): Long =
        (1_000L shl (misses - 1).coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)

    /**
     * Pencere ve sayfa başlığı. Başlıktaki rakamlar atılıyor: "(3) Gelen kutusu" ya da canlı
     * skor her değiştiğinde yeni sayfa sayılıp seyrekleşme bozulmasın.
     */
    private fun pageOf(root: AccessibilityNodeInfo): String {
        var level = listOf(root)
        var looked = 0
        while (level.isNotEmpty() && looked < 120) {
            val next = ArrayList<AccessibilityNodeInfo>()
            for (node in level) {
                looked++
                if (node.className?.toString() == "android.webkit.WebView") {
                    val title = (node.text ?: node.contentDescription)?.toString().orEmpty()
                    return "${root.windowId}|${title.filterNot { it.isDigit() }}"
                }
                for (i in 0 until node.childCount) runCatching { node.getChild(i) }.getOrNull()?.let { next += it }
            }
            level = next
        }
        return "${root.windowId}|"
    }

    /** Çerez penceresinin reddetme düğmesine basar; aynı sayfada aynı düğmeye bir daha basmaz. */
    private fun press(root: AccessibilityNodeInfo): Outcome {
        // Sayfa yenilenip aynı düğme geri gelirse ikinci basış yok; pencere ikinci adımda başka
        // bir düğme gösterirse (en çok bir kez) ona basılıyor.
        if (pressed.size >= 2) return Outcome.EMPTY
        val (label, target) = find(root) ?: return Outcome.EMPTY
        if (!runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return Outcome.EMPTY
        pressed += label
        return Outcome.PRESSED
    }

    /** Önce tarayıcının kendi yazı aramasıyla (hızlı), olmazsa ağacı gezerek. */
    private fun find(root: AccessibilityNodeInfo): Pair<String, AccessibilityNodeInfo>? {
        val quick = REJECT_STEMS.flatMap { w ->
            runCatching { root.findAccessibilityNodeInfosByText(w) }.getOrNull().orEmpty()
        }
        return choose(quick) ?: choose(scan(root))
    }

    private fun choose(nodes: List<AccessibilityNodeInfo>): Pair<String, AccessibilityNodeInfo>? = nodes.asSequence()
        .distinct()
        .map { labelOf(it) to it }
        .filter { (label, _) -> label.length in 2..40 && isReject(label) && label !in pressed }
        .take(MAX_CANDIDATES)
        .filter { (label, node) -> inCookieDialog(node, label) }
        .firstNotNullOfOrNull { (label, node) -> clickable(node)?.let { label to it } }

    private fun rawOf(node: AccessibilityNodeInfo): String = (node.text ?: node.contentDescription)?.toString().orEmpty()

    private fun labelOf(node: AccessibilityNodeInfo): String = buttonLabel(rawOf(node))

    /** Uzun paragraf düğme yazısı olamaz; binlerce düğümde boşuna sadeleştirilmesin. */
    private fun buttonLabel(raw: String): String = if (raw.length > 80) "" else normalize(raw)

    /** Aramada geçen kökler: düğme yazısının içinde geçmesi yetiyor, sonra tam kontrol. */
    private val REJECT_STEMS = listOf(
        "reddet", "reddediyorum", "gerekli", "zorunlu", "reject", "decline", "refuse",
        "necessary", "essential", "ablehnen", "notwendige", "refuser", "kabul etmiyorum",
    )

    /** Ağaçtaki reddetme düğmeleri. */
    private fun scan(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        var visited = 0
        val found = ArrayList<AccessibilityNodeInfo>()
        // Pencere çoğu zaman sayfanın sonunda: sınırlar uzun bir makaleyi de kaplasın.
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 200 || visited > 8000 || found.size >= MAX_CANDIDATES) return
            visited++
            val label = labelOf(node)
            if (label.length in 2..40 && isReject(label)) found += node
            for (i in 0 until node.childCount) walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        return found
    }

    private fun inCookieDialog(button: AccessibilityNodeInfo, label: String): Boolean = isCookieDialog(
        button,
        label,
        parentOf = { runCatching { it.parent }.getOrNull() },
        childrenOf = { node -> (0 until node.childCount).asSequence().mapNotNull { runCatching { node.getChild(it) }.getOrNull() } },
        rawOf = ::rawOf,
        clickableOf = { it.isClickable },
    )

    /**
     * Reddetme düğmesi bir çerez penceresinin içinde mi. Düğmeden yukarı çıkılıyor: en çok altı
     * adımda yanında bir kabul düğmesi, ondan sonra en çok dört adımda çerezden söz eden bir yazı
     * bulunmalı. Kutu büyüyüp sayfanın kendisi olursa vazgeçiliyor.
     *
     * Kısa sayfada (davet, onay listesi) yukarı çıkarken sayfanın kendi çerez şeridine de
     * varılıyor. İki işaret bunu ele veriyor: şeridin kendi "Tamam"ı ya da "Kabul et"i kendi
     * içinde, "Reddet" ise dışında; ya da aynı "Reddet"ten bir tane daha var.
     */
    internal fun <T : Any> isCookieDialog(
        button: T,
        label: String,
        parentOf: (T) -> T?,
        childrenOf: (T) -> Sequence<T>,
        rawOf: (T) -> String,
        clickableOf: (T) -> Boolean,
    ): Boolean {
        val anyMention = isOnlyNecessary(label)
        var budget = MAX_DIALOG_NODES
        var accept = false
        var cookies = mentionsCookies(label)
        // Düğmenin kendi yazısı çerezi anlatıyorsa başka şeride ait olamaz.
        val sure = anyMention || cookies
        var branchConfirm = false
        var branchNotice = false
        var twin = false
        fun read(node: T) {
            budget--
            val raw = rawOf(node)
            if (raw.isEmpty()) return
            val text = buttonLabel(raw)
            val clickable = clickableOf(node)
            val isAcceptButton = text.length in 2..40 && isAccept(text) && !isReject(text)
            if (isAcceptButton) accept = true
            if (clickable && (isAcceptButton || text in DISMISS)) branchConfirm = true
            if (text == label) twin = true
            if (mentionsCookies(raw)) {
                val notice = isNotice(raw, clickable)
                if (isAcceptButton || anyMention || notice) cookies = true
                if (notice || (!clickable && !isAcceptButton)) branchNotice = true
            }
        }
        fun look(node: T, depth: Int) {
            if (depth > 60 || budget < 0 || (sure && accept && cookies)) return
            read(node)
            for (child in childrenOf(node)) look(child, depth + 1)
        }
        var from = button
        var acceptLevel = 0
        for (level in 1..MAX_ACCEPT_LEVEL + MAX_NOTICE_LEVEL) {
            val up = parentOf(from) ?: return false
            read(up)
            for (child in childrenOf(up)) {
                if (accept && cookies) return true
                if (child == from) continue
                branchConfirm = false
                branchNotice = false
                twin = false
                look(child, 1)
                if (!sure && (twin || (branchConfirm && branchNotice))) return false
                if (budget < 0) return sure && accept && cookies
            }
            if (accept && cookies) return true
            if (accept && acceptLevel == 0) acceptLevel = level
            if (acceptLevel == 0 && level >= MAX_ACCEPT_LEVEL) return false
            if (acceptLevel > 0 && level - acceptLevel >= MAX_NOTICE_LEVEL) return false
            from = up
        }
        return false
    }

    private fun clickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        var hops = 0
        while (n != null && !n.isClickable && hops < 4) {
            n = n.parent
            hops++
        }
        return n?.takeIf { it.isClickable }
    }

    /** Düğme yazısı: küçük harf, simge ve noktalama yok ("Reddediyorum ✕" → "reddediyorum"). */
    internal fun normalize(raw: String): String =
        fold(raw).replace(Regex("[^\\p{L}\\p{N} ]+"), " ").replace(Regex("\\s+"), " ").trim()

    /**
     * Küçük harf ve noktasız ı yerine i: "I decline" ile "DECLINE" Türkçe kuralla "ı decline",
     * "declıne" oluyor, İngilizce düğme hiç tanınmıyordu. Listeler de aynı işlemden geçiyor.
     */
    private fun fold(text: String): String = text.lowercase(TR).replace('ı', 'i')

    internal fun isReject(label: String): Boolean = REJECT.any { label == it || label.startsWith("$it ") }

    internal fun isAccept(label: String): Boolean = ACCEPT.any { label.startsWith(it) }

    private fun isOnlyNecessary(label: String): Boolean = ONLY_NECESSARY.any { label.startsWith(it) }

    internal fun mentionsCookies(raw: String): Boolean = fold(raw).let { text -> COOKIE_WORDS.any { it in text } }

    /** Çerez bildirimi mi, yoksa "Çerez politikası" gibi kısa bir bağlantı ya da başlık mı. */
    internal fun isNotice(raw: String, clickable: Boolean): Boolean =
        raw.length >= if (clickable) 60 else 25

    private const val QUIET_MS = 600L
    private const val MAX_WAIT_MS = 2_000L
    private const val MAX_BACKOFF_MS = 30_000L
    private const val MAX_CANDIDATES = 12
    private const val MAX_DIALOG_NODES = 400
    private const val MAX_ACCEPT_LEVEL = 6
    private const val MAX_NOTICE_LEVEL = 4
}

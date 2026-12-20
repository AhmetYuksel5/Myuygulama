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
 * tarayıcılarda, sayfada çerez/kişisel veri sözü var ve aynı yerde bir
 * "Kabul" düğmesi de duruyor (onay pencereleri hep ikisini birlikte veriyor).
 * Kabul düğmesine hiçbir zaman basılmıyor.
 */
internal object CookieBannerCloser {
    private val TR = Locale.forLanguageTag("tr")

    private val BROWSERS = listOf(
        "com.android.chrome", "com.chrome.", "org.chromium.", "com.sec.android.app.sbrowser",
        "org.mozilla.", "com.microsoft.emmx", "com.opera.", "com.brave.browser",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.kiwibrowser.browser",
        "com.huawei.browser", "com.hihonor.browser", "com.mi.globalbrowser", "com.yandex.browser",
    )

    /** Onay penceresinin konusu: sayfada bunlardan biri geçmeli. */
    private val CONSENT_WORDS = listOf(
        "çerez", "cookie", "kişisel veri", "verileriniz", "veriniz", "gizlilik", "privacy",
        "consent", "iş ortağı", "partner", "datenschutz", "kvkk",
    )

    /** Reddetme düğmeleri; düğmenin tüm yazısı bunlardan biriyle başlamalı. */
    private val REJECT = listOf(
        "tümünü reddet", "hepsini reddet", "reddediyorum", "reddet", "kabul etmiyorum",
        "yalnızca gerekli", "sadece gerekli", "yalnızca zorunlu", "sadece zorunlu", "zorunlu olanlar",
        "reject all", "reject", "decline all", "decline", "i decline", "refuse", "disagree",
        "only necessary", "necessary only", "only essential", "essential only", "use necessary",
        "alle ablehnen", "ablehnen", "nur notwendige", "tout refuser", "refuser",
    )

    private val ACCEPT = listOf(
        "kabul", "onayla", "accept", "agree", "allow", "izin ver", "zustimmen", "akzeptieren", "accepter",
    )

    @Volatile
    private var enabledAt = 0L
    private var enabled = false
    private var lastScan = 0L
    private var lastClick = 0L

    fun onEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (BROWSERS.none { pkg == it || pkg.startsWith(it) }) return
        val now = SystemClock.elapsedRealtime()
        // Ayar on saniyede bir okunuyor; her olayda dosyaya bakmak gereksiz.
        if (now - enabledAt > 10_000L) {
            enabled = runCatching { AdBlockDns.current(service).cookies }.getOrDefault(false)
            enabledAt = now
        }
        if (!enabled) return
        // Sayfa yüklenirken saniyede onlarca haber geliyor; ağacı en çok 0,7 sn'de bir tara.
        if (now - lastScan < 700L || now - lastClick < 2_500L) return
        lastScan = now
        val root = runCatching { service.rootInActiveWindow }.getOrNull() ?: return
        if (root.packageName?.toString() != pkg) return
        val found = scan(root)
        if (found != null) {
            if (runCatching { found.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) lastClick = now
        }
    }

    /** Ağaçta onay penceresi varsa reddetme düğmesi (tıklanabilir hâli), yoksa null. */
    private fun scan(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var visited = 0
        var consent = false
        var accept = false
        var reject: AccessibilityNodeInfo? = null
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40 || visited > 2500) return
            visited++
            val raw = (node.text ?: node.contentDescription)?.toString().orEmpty()
            if (raw.isNotEmpty()) {
                val low = raw.lowercase(TR)
                if (!consent && CONSENT_WORDS.any { low.contains(it) }) consent = true
                val label = normalize(raw)
                if (label.length in 2..40) {
                    if (reject == null && isReject(label)) reject = clickable(node)
                    if (!accept && isAccept(label)) accept = true
                }
            }
            for (i in 0 until node.childCount) walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        return reject.takeIf { consent && accept }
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
        raw.lowercase(TR).replace(Regex("[^\\p{L}\\p{N} ]+"), " ").replace(Regex("\\s+"), " ").trim()

    internal fun isReject(label: String): Boolean = REJECT.any { label == it || label.startsWith("$it ") }

    internal fun isAccept(label: String): Boolean = ACCEPT.any { label.startsWith(it) }
}

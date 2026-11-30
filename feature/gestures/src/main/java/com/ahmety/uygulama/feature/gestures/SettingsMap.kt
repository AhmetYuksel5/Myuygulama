package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.io.File
import java.util.Locale

/**
 * Telefonun ayar haritası (kullanıcı 2026-11-30): ajan Honor'un Ayarlar'ında
 * "varsayılan başlatıcı" gibi şeyleri bulamıyordu; Ayarlar'ın araması da o
 * menüyü göstermiyor. Tarama Ayarlar'ın menülerini erişilebilirlik ile bir
 * kez gezer ve her satırı "Ayarlar › Uygulamalar › Varsayılan uygulamalar ›
 * Başlatıcı" biçiminde kaydeder. Yapay zekâ kullanılmaz, harcama yok.
 *
 * Güvenlik: yalnız alt sayfa açan satırlara dokunulur. Anahtarlı/işaretli
 * satırlar (dokununca ayar değişir), pencere içindeki seçenekler ve
 * "sıfırla, sil, kaldır…" gibi satırlar hiç açılmaz.
 */
object SettingsMap {
    private const val FILE = "ayar_haritasi.txt"
    private const val SEP = " › "
    private const val MAX_DEPTH = 3
    private const val MAX_PAGES = 400
    private const val MAX_ITEMS_PER_PAGE = 45
    private const val MAX_CLICKS_DEEP = 14
    private const val TIME_LIMIT_MS = 15 * 60_000L
    private val TR = Locale.forLanguageTag("tr")

    // Dokunulmayacak satırlar: bir şeyi değiştiren, silen ya da çıkış yapan işler.
    private val DANGER = listOf(
        "sıfırla", "sil", "kaldır", "fabrika", "oturumu kapat", "çıkış", "biçimlendir",
        "yeniden başlat", "kapat", "zorla durdur", "temizle", "devre dışı", "güncelle",
        "indir", "yükle", "geri yükle", "yedekle", "ayarlarda ara", "ara", "eşle", "bağlan",
        "unut", "reset", "delete", "remove", "uninstall", "sign out", "log out", "clear",
    )

    @Volatile private var running = false
    @Volatile private var stopRequested = false
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var overlayText: TextView? = null

    fun isRunning(): Boolean = running

    /** Kaydedilmiş harita, satır satır. Yoksa boş. */
    fun saved(context: Context): String =
        runCatching { File(context.filesDir, FILE).readText() }.getOrDefault("")

    fun lineCount(context: Context): Int = saved(context).lines().count { it.isNotBlank() }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    /**
     * Ajanın göreviyle ilgili satırlar. Bütün harita birkaç bin satır olabilir;
     * her adımda göndermek pahalı olurdu, o yüzden görevdeki kelimelere en çok
     * uyan satırlar seçiliyor.
     */
    fun relevant(context: Context, goal: String, limit: Int = 30): String {
        val lines = saved(context).lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return ""
        val stems = goal.lowercase(TR).split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 }
            .map { it.take(5) }
            .distinct()
        if (stems.isEmpty()) return ""
        return lines.map { line ->
            val low = line.lowercase(TR)
            line to stems.count { low.contains(it) }
        }.filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length })
            .take(limit)
            .joinToString("\n") { it.first }
    }

    /** Taramayı başlatır. Erişilebilirlik hizmeti kapalıysa ya da tarama sürüyorsa false. */
    fun start(context: Context): Boolean {
        val service = QuickCursorService.current() ?: return false
        if (running) return false
        running = true
        stopRequested = false
        Thread({
            val lines = mutableListOf<String>()
            var pages = 0
            try {
                pages = Crawler(service, lines).run()
            } catch (_: Throwable) {
                // Yarıda kalsa da toplanan satırlar işe yarar; aşağıda kaydediliyor.
            } finally {
                if (lines.isNotEmpty()) {
                    runCatching { File(service.filesDir, FILE).writeText(lines.distinct().joinToString("\n")) }
                }
                running = false
                handler.post {
                    hideOverlay(service)
                    // Bitince Ekran ajanı sayfasına dönülüyor; sonuç orada görünüyor.
                    runCatching { MerkezDeepLink.open(service, MerkezDeepLink.Route.AGENT) }
                }
            }
        }, "ayar-haritasi").start()
        handler.post { showOverlay(service) }
        return true
    }

    fun stop() {
        stopRequested = true
    }

    private fun progress(service: AccessibilityService, pages: Int, lines: Int) {
        handler.post { overlayText?.text = "Ayarlar taranıyor · $pages sayfa · $lines satır" }
    }

    // ---- Tarayıcı ----

    private class Item(val label: String, val safe: Boolean)

    private class Crawler(private val service: AccessibilityService, private val out: MutableList<String>) {
        private val started = System.currentTimeMillis()
        private var pages = 0
        private val settingsPkg: String = runCatching {
            service.packageManager.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName
        }.getOrNull() ?: "com.android.settings"
        private val screen = Rect().also {
            val dm = service.resources.displayMetrics
            it.set(0, 0, dm.widthPixels, dm.heightPixels)
        }

        fun run(): Int {
            service.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            if (!waitFor { root()?.packageName?.toString() == settingsPkg }) return 0
            Thread.sleep(800)
            visit(listOf("Ayarlar"), 0)
            return pages
        }

        private fun timeUp() = stopRequested || pages >= MAX_PAGES ||
            System.currentTimeMillis() - started > TIME_LIMIT_MS

        private fun visit(path: List<String>, depth: Int) {
            if (timeUp()) return
            pages++
            val items = collect()
            items.forEach { out += (path + it.label).joinToString(SEP) }
            progress(service, pages, out.size)
            if (depth >= MAX_DEPTH) return
            // Uygulama listesi gibi uzun sayfalarda inilmiyor: yüzlerce uygulama
            // sayfası haritaya bir şey katmıyor, taramayı saatlerce uzatıyordu.
            if (items.size >= MAX_ITEMS_PER_PAGE) return
            // Üst sayfanın bütün satır adları: geri dönünce liste başka bir
            // kaydırma konumunda olabiliyor, yalnız görünen ilk satırlarla
            // karşılaştırmak "yer kaybedildi" sanıp Ayarlar'dan çıkıyordu.
            val parent = items.map { it.label }.toSet()
            var clicks = 0
            for (item in items) {
                if (timeUp()) return
                if (!item.safe) continue
                if (depth >= 2 && clicks >= MAX_CLICKS_DEEP) return
                if (!scrollToAndClick(item.label)) continue
                clicks++
                Thread.sleep(900)
                val r = root()
                if (r?.packageName?.toString() != settingsPkg) {
                    // Ayarlar dışına çıkıldı (başka uygulama açıldı): geri dön, inme.
                    back(parent)
                    continue
                }
                if (isDialog(r)) {
                    // Pencere: içindeki seçenekleri yaprak olarak yaz, dokunma.
                    collectVisible(r).forEach { out += (path + item.label + it.label).joinToString(SEP) }
                    back(parent)
                    continue
                }
                if (onPage(parent)) continue // sayfa değişmedi, geri basılmaz
                visit(path + item.label, depth + 1)
                if (!back(parent)) return // yerimizi kaybettik; bu dalı bırak
            }
        }

        /** Geri basar ve üst sayfaya dönüldüğünü doğrular. */
        private fun back(parent: Set<String>): Boolean {
            repeat(2) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                Thread.sleep(700)
                if (root()?.packageName?.toString() == settingsPkg && onPage(parent)) return true
            }
            return false
        }

        /** Görünen satırların çoğu bu sayfanın satırlarındansa o sayfadayız. */
        private fun onPage(labels: Set<String>): Boolean {
            val r = root() ?: return false
            val visible = collectVisible(r).map { it.label }
            if (visible.isEmpty()) return labels.isEmpty()
            return visible.count { it in labels } * 2 > visible.size
        }

        private fun collect(): List<Item> {
            val list = scrollable() ?: return root()?.let { collectVisible(it) }.orEmpty()
            // En üste çık, sonra aşağı doğru topla.
            repeat(15) { if (!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return@repeat; Thread.sleep(250) }
            Thread.sleep(300)
            val seen = LinkedHashMap<String, Item>()
            repeat(30) {
                val r = root() ?: return seen.values.toList()
                val before = seen.size
                collectVisible(r).forEach { seen.putIfAbsent(it.label, it) }
                if (seen.size >= MAX_ITEMS_PER_PAGE) return seen.values.toList()
                val s = scrollable() ?: return seen.values.toList()
                if (!s.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return seen.values.toList()
                Thread.sleep(450)
                if (seen.size == before && it > 0) {
                    // Kaydırma bir şey getirmediyse liste bitti.
                    val again = root()?.let { r2 -> collectVisible(r2).count { i -> i.label !in seen } } ?: 0
                    if (again == 0) return seen.values.toList()
                }
            }
            return seen.values.toList()
        }

        private fun scrollToAndClick(label: String): Boolean {
            fun tryClick(): Boolean {
                val r = root() ?: return false
                val node = findItemNode(r, label) ?: return false
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            if (tryClick()) return true
            val list = scrollable() ?: return false
            repeat(15) { if (!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return@repeat; Thread.sleep(200) }
            Thread.sleep(250)
            repeat(30) {
                if (tryClick()) return true
                val s = scrollable() ?: return false
                if (!s.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return tryClick()
                Thread.sleep(350)
            }
            return false
        }

        private fun root(): AccessibilityNodeInfo? = runCatching { service.rootInActiveWindow }.getOrNull()

        private fun isDialog(r: AccessibilityNodeInfo): Boolean {
            val b = Rect()
            r.getBoundsInScreen(b)
            return b.height() < screen.height() * 0.8f
        }

        /** Sayfadaki en büyük kaydırılabilir liste. */
        private fun scrollable(): AccessibilityNodeInfo? {
            val r = root() ?: return null
            var best: AccessibilityNodeInfo? = null
            var bestArea = 0
            val b = Rect()
            walk(r) { n ->
                if (n.isScrollable) {
                    n.getBoundsInScreen(b)
                    val area = b.width() * b.height()
                    if (area > bestArea) { bestArea = area; best = n }
                }
                true
            }
            return best
        }

        private fun collectVisible(r: AccessibilityNodeInfo): List<Item> {
            val items = mutableListOf<Item>()
            walk(r) { n ->
                if (n.isClickable && n.isVisibleToUser && !n.isEditable) {
                    val label = firstText(n)
                    if (label != null && label.length in 2..60) {
                        val low = label.lowercase(TR)
                        val danger = DANGER.any { low == it || low.startsWith("$it ") || low.endsWith(" $it") || low.contains(" $it ") }
                        val checkable = hasCheckable(n)
                        items += Item(label, safe = !danger && !checkable)
                    }
                    false // satırın içine ayrıca inilmiyor
                } else {
                    true
                }
            }
            return items.distinctBy { it.label }
        }

        private fun findItemNode(r: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
            var found: AccessibilityNodeInfo? = null
            walk(r) { n ->
                if (found != null) return@walk false
                if (n.isClickable && n.isVisibleToUser && firstText(n) == label) {
                    found = n
                    false
                } else {
                    true
                }
            }
            return found
        }

        private fun hasCheckable(n: AccessibilityNodeInfo): Boolean {
            var yes = false
            walk(n) { c ->
                if (c.isCheckable) yes = true
                !yes
            }
            return yes
        }

        private fun firstText(n: AccessibilityNodeInfo): String? {
            var text: String? = null
            walk(n) { c ->
                if (text != null) return@walk false
                val t = c.text?.toString()?.trim()
                if (!t.isNullOrEmpty()) { text = t.replace('\n', ' '); false } else true
            }
            return text
        }

        /** Ağacı gezer; [visit] false dönerse o düğümün çocuklarına inilmez. */
        private fun walk(n: AccessibilityNodeInfo, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Boolean) {
            if (depth > 30) return
            if (!visit(n)) return
            for (i in 0 until n.childCount) {
                val c = runCatching { n.getChild(i) }.getOrNull() ?: continue
                walk(c, depth + 1, visit)
            }
        }

        private fun waitFor(cond: () -> Boolean): Boolean {
            repeat(25) {
                if (cond()) return true
                Thread.sleep(200)
            }
            return false
        }
    }

    // ---- Altta küçük durum hapı: ilerleme + Durdur ----

    private fun showOverlay(service: AccessibilityService) {
        hideOverlay(service)
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        val p = OverlayStyle.palette(service, hud = true)
        val height = OverlayStyle.dp(service, OverlayStyle.Size.BUTTON)
        val pill = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = height
            background = OverlayStyle.rippleBackground(service, p, p.surface, height / 2f, p.stroke)
            elevation = OverlayStyle.dp(service, OverlayStyle.Size.ELEVATION_HUD).toFloat()
            setPadding(OverlayStyle.dp(service, OverlayStyle.Space.MD), 0, 0, 0)
        }
        val text = OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Ayarlar taranıyor…", maxLines = 1)
        pill.addView(
            text,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = OverlayStyle.dp(service, OverlayStyle.Space.SM)
            },
        )
        pill.addView(
            OverlayStyle.button(service, p, "Durdur", OverlayStyle.Tone.DANGER, com.ahmety.uygulama.core.designsystem.R.drawable.mz_ic_stop) {
                stop()
                text.text = "Durduruluyor…"
            },
        )
        val frame = FrameLayout(service).apply {
            clipToPadding = false
            clipChildren = false
            val pad = OverlayStyle.dp(service, OverlayStyle.Size.WINDOW_PAD)
            setPadding(pad, pad, pad, pad)
            addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val params = OverlayStyle.layoutParams(service, OverlayStyle.Position.BOTTOM, focusable = false).apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        runCatching {
            manager.addView(frame, params)
            overlay = frame
            overlayText = text
        }
    }

    private fun hideOverlay(service: AccessibilityService) {
        val view = overlay ?: return
        overlay = null
        overlayText = null
        runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }
    }
}

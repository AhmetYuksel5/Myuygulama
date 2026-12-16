package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.lang.ref.WeakReference
import java.util.ArrayDeque
import java.util.Locale

/**
 * Wi-Fi ya da Shizuku olmadığında uygulamayı erişilebilirlik servisiyle
 * "Uygulama bilgileri → Zorla durdur → Tamam" adımlarından geçirip gerçekten
 * kapatır.
 *
 * Android 14+'ta `killBackgroundProcesses` başka uygulamaları kapatmıyor,
 * kablosuz hata ayıklama da Wi-Fi olmadan açılmıyor. Erişilebilirlik zaten
 * açık olduğu için çevrimdışıyken tek güvenilir yol bu.
 */
internal object AccessibilityCloser {

    private enum class Step { IDLE, WAIT_FORCE_STOP, WAIT_CONFIRM }

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val queue = ArrayDeque<String>()
    private var serviceRef: WeakReference<AccessibilityService>? = null
    private var activePkg: String? = null
    private var step: Step = Step.IDLE
    private var timeoutRunnable: Runnable? = null
    private var pollRunnable: Runnable? = null

    /** Kapatma işlemi sürüyorsa true; [AppHistory] bu sırada Ayarlar'ı listeye almaz. */
    @Volatile
    var isRunning: Boolean = false
        private set

    fun enqueue(service: AccessibilityService, pkg: String) {
        if (pkg.isBlank() || pkg == service.packageName) return
        handler.post {
            serviceRef = WeakReference(service)
            if (pkg != activePkg && pkg !in queue) {
                queue.addLast(pkg)
            }
            if (step == Step.IDLE) next()
        }
    }

    /** Erişilebilirlik olaylarında çağrılır; yalnız işlem sürerken çalışır. */
    fun onEvent(service: AccessibilityService) {
        if (!isRunning || step == Step.IDLE) return
        serviceRef = WeakReference(service)
        tick(service)
    }

    private fun next() {
        clearTimers()
        val service = serviceRef?.get()
        val pkg = queue.pollFirst()
        if (service == null || pkg == null) {
            activePkg = null
            step = Step.IDLE
            isRunning = false
            return
        }
        activePkg = pkg
        step = Step.WAIT_FORCE_STOP
        isRunning = true

        val opened = runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", pkg, null),
            ).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
            )
            service.startActivity(intent)
        }.isSuccess

        if (!opened) {
            next()
            return
        }

        // Olay kaçarsa diye kısa aralıklarla düğmeyi kontrol et.
        val poll = object : Runnable {
            override fun run() {
                if (!isRunning || step == Step.IDLE) return
                serviceRef?.get()?.let { tick(it) }
                if (isRunning && step != Step.IDLE) {
                    handler.postDelayed(this, POLL_MS)
                }
            }
        }
        pollRunnable = poll
        handler.postDelayed(poll, INITIAL_DELAY_MS)

        val timeout = Runnable { finishCurrent(dismissSettings = true) }
        timeoutRunnable = timeout
        handler.postDelayed(timeout, TIMEOUT_MS)
    }

    private fun tick(service: AccessibilityService) {
        val roots = candidateRoots(service)
        if (roots.isEmpty()) return

        when (step) {
            Step.WAIT_FORCE_STOP -> {
                for (root in roots) {
                    val btn = findForceStopButton(root)
                    if (btn != null) {
                        if (!btn.isEnabled) {
                            // Uygulama zaten durmuş; Ayarlar'ı kapatıp geç.
                            finishCurrent(dismissSettings = true)
                            return
                        }
                        if (clickNode(btn)) {
                            step = Step.WAIT_CONFIRM
                            // Onay penceresi hemen çıkmazsa diye kısa bir ek kontrol.
                            handler.postDelayed({ serviceRef?.get()?.let { if (step == Step.WAIT_CONFIRM) tick(it) } }, 180L)
                            return
                        }
                    }
                }
            }

            Step.WAIT_CONFIRM -> {
                for (root in roots) {
                    val ok = findConfirmButton(root)
                    if (ok != null && clickNode(ok)) {
                        finishCurrent(dismissSettings = true)
                        return
                    }
                }
            }

            Step.IDLE -> Unit
        }
    }

    private fun finishCurrent(dismissSettings: Boolean) {
        clearTimers()
        step = Step.IDLE
        activePkg = null
        val service = serviceRef?.get()
        val hasMore = queue.isNotEmpty()
        if (dismissSettings && service != null && !hasMore) {
            // Son uygulamalar paneli üstteyse geri tuşu panele değil arkadaki Ayarlar'a gitsin.
            handler.postDelayed({
                RecentAppsPanel.passBackThrough {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                }
                handler.postDelayed({
                    if (step == Step.IDLE && queue.isEmpty()) isRunning = false
                }, 250L)
            }, 140L)
        } else if (hasMore) {
            handler.postDelayed({ next() }, 120L)
        } else {
            isRunning = false
        }
    }

    private fun clearTimers() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        timeoutRunnable = null
        pollRunnable?.let { handler.removeCallbacks(it) }
        pollRunnable = null
    }

    /**
     * Önce Ayarlar / Güvenlik Merkezi pencerelerini toplar; son uygulamalar
     * paneli üstte dururken bile arkadaki Ayarlar penceresini okuyabilmek için
     * `service.windows` taranır.
     */
    private fun candidateRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val list = ArrayList<AccessibilityNodeInfo>()
        runCatching {
            service.windows.forEach { w ->
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@forEach
                val root = w.root ?: return@forEach
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg == service.packageName) return@forEach
                if (isSettingsPackage(pkg)) list.add(0, root) else list.add(root)
            }
        }
        runCatching {
            val active = service.rootInActiveWindow
            if (active != null && active.packageName?.toString() != service.packageName && active !in list) {
                list.add(active)
            }
        }
        return list
    }

    internal fun isSettingsPackage(pkg: String): Boolean {
        val low = pkg.lowercase(Locale.ROOT)
        return "settings" in low || "securitycenter" in low || "packageinstaller" in low
    }

    private fun findForceStopButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // Önce yaygın kaynak kimlikleri, sonra yerelleştirilmiş metinler.
        val found = findNode(root) { node ->
            val label = nodeLabel(node)
            if (label.isEmpty()) return@findNode false
            matchesForceStop(label)
        }
        return found?.let { clickableAncestor(it) ?: it }
    }

    private fun findConfirmButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // Diyalogdaki olumlu düğme: önce android:id/button1, sonra metin eşleşmesi.
        val byId = runCatching { root.findAccessibilityNodeInfosByViewId("android:id/button1") }
            .getOrNull()
            ?.firstOrNull { it.isEnabled && it.isVisibleToUser }
        if (byId != null) return byId

        val found = findNode(root) { node ->
            if (!node.isEnabled || !node.isVisibleToUser) return@findNode false
            val cls = node.className?.toString().orEmpty()
            val isButton = cls.endsWith("Button") || node.isClickable
            if (!isButton) return@findNode false
            val label = nodeLabel(node)
            matchesConfirm(label)
        }
        return found?.let { clickableAncestor(it) ?: it }
    }

    internal fun matchesForceStop(text: String): Boolean {
        val norm = normalize(text)
        return norm in FORCE_STOP_LABELS
    }

    internal fun matchesConfirm(text: String): Boolean {
        val norm = normalize(text)
        return norm in CONFIRM_LABELS
    }

    private fun normalize(text: String): String =
        text.trim().lowercase(Locale.forLanguageTag("tr")).replace(Regex("\\s+"), " ")

    private fun nodeLabel(node: AccessibilityNodeInfo): String =
        node.text?.toString()?.takeIf { it.isNotBlank() }
            ?: node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
            ?: ""

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < MAX_NODES) {
            val node = stack.removeFirst()
            visited++
            if (predicate(node)) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return null
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        repeat(4) {
            if (cur == null) return null
            if (cur!!.isClickable) return cur
            cur = cur!!.parent
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        return clickableAncestor(node)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private val FORCE_STOP_LABELS = setOf(
        "zorla durdur",
        "durdurmaya zorla",
        "durmaya zorla",
        "force stop",
    )

    private val CONFIRM_LABELS = setOf(
        "zorla durdur",
        "durdurmaya zorla",
        "durmaya zorla",
        "durdur",
        "tamam",
        "ok",
        "force stop",
        "stop",
    )

    private const val INITIAL_DELAY_MS = 220L
    private const val POLL_MS = 240L
    private const val TIMEOUT_MS = 3_500L
    private const val MAX_NODES = 250
}

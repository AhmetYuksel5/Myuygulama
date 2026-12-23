package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import java.util.Locale

/**
 * Xiaomi'de "otomatik başlatma" ve "son uygulamalarda kilitle" ayarlarını
 * kullanıcının yerine yapar (kullanıcı 2026-12-04). Xiaomi bu ikisini
 * uygulamaların doğrudan açmasına izin vermiyor; erişilebilirlik hizmeti
 * ilgili ekranları açıp düğmelere basıyor. Bunlar kapalıyken telefonun
 * temizleyicisi uygulamayı öldürüyor ve hizmet bir daha başlamıyordu.
 */
object MiuiSetup {
    private val TR = Locale.forLanguageTag("tr")
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var running = false

    /** false: hizmet çalışmıyor ya da iş zaten sürüyor. */
    fun start(context: Context): Boolean {
        val service = QuickCursorService.current() ?: return false
        if (running) return false
        running = true
        Thread({
            val notes = mutableListOf<String>()
            try {
                notes += autostart(service)
                notes += lockInRecents(service)
            } catch (_: Throwable) {
                notes += "Bir adım yarıda kaldı"
            } finally {
                running = false
                handler.post {
                    runCatching { MerkezDeepLink.open(service, MerkezDeepLink.Route.PERMISSIONS) }
                    Toast.makeText(service, notes.joinToString(" · "), Toast.LENGTH_LONG).show()
                }
            }
        }, "xiaomi-ayar").start()
        return true
    }

    private fun appLabel(service: AccessibilityService): String =
        runCatching { service.packageManager.getApplicationLabel(service.applicationInfo).toString() }
            .getOrDefault("MyUygulama")

    // ---- 1. Otomatik başlatma ----

    private fun autostart(service: AccessibilityService): String {
        val intent = Intent().setComponent(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { service.startActivity(intent) }.isFailure) return "Otomatik başlatma sayfası açılamadı"
        Thread.sleep(1800)
        val label = appLabel(service)
        repeat(20) {
            val root = service.rootInActiveWindow
            val row = root?.let { findRow(it, label) }
            if (row != null) {
                val switch = findCheckable(row)
                return when {
                    switch == null -> "Otomatik başlatma anahtarı bulunamadı"
                    switch.isChecked -> "Otomatik başlatma zaten açık"
                    else -> {
                        val clicked = switch.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                            row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        Thread.sleep(800)
                        // Bazı sürümlerde açarken onay penceresi çıkıyor.
                        confirmDialog(service)
                        if (clicked) "Otomatik başlatma açıldı" else "Otomatik başlatma açılamadı"
                    }
                }
            }
            val list = root?.let { scrollable(it) } ?: return "Listede uygulama bulunamadı"
            if (!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return "Listede uygulama bulunamadı"
            Thread.sleep(450)
        }
        return "Listede uygulama bulunamadı"
    }

    /** Adı [label] olan yazıyı ve onu anahtarla birlikte taşıyan satırı bulur. */
    private fun findRow(root: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        val text = root.findAccessibilityNodeInfosByText(label).firstOrNull {
            it.text?.toString()?.trim().equals(label, ignoreCase = true)
        } ?: return null
        var node: AccessibilityNodeInfo? = text
        repeat(5) {
            node = node?.parent ?: return null
            if (findCheckable(node!!) != null) return node
        }
        return null
    }

    private fun findCheckable(n: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 8) return null
        if (n.isCheckable) return n
        for (i in 0 until n.childCount) {
            val c = runCatching { n.getChild(i) }.getOrNull() ?: continue
            findCheckable(c, depth + 1)?.let { return it }
        }
        return null
    }

    private fun scrollable(n: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 20) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) {
            val c = runCatching { n.getChild(i) }.getOrNull() ?: continue
            scrollable(c, depth + 1)?.let { return it }
        }
        return null
    }

    private fun confirmDialog(service: AccessibilityService) {
        val root = service.rootInActiveWindow ?: return
        for (word in listOf("Tamam", "İzin ver", "Aç", "OK", "Allow")) {
            val node = root.findAccessibilityNodeInfosByText(word).firstOrNull {
                it.text?.toString()?.trim().equals(word, ignoreCase = true) && it.isClickable
            } ?: continue
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Thread.sleep(500)
            return
        }
    }

    // ---- 2. Son uygulamalarda kilitle ----

    private fun lockInRecents(service: AccessibilityService): String {
        // Kart son uygulamalarda olsun diye önce uygulamanın kendisi açılıyor.
        runCatching { MerkezDeepLink.open(service, MerkezDeepLink.Route.PERMISSIONS) }
        Thread.sleep(1500)
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        Thread.sleep(1500)
        val label = appLabel(service)
        val card = findCard(service, label) ?: return "Son uygulamalarda kart bulunamadı"
        val bounds = Rect().also { card.getBoundsInScreen(it) }

        // MIUI/HyperOS: karta basılı tutunca kilit simgesi çıkıyor.
        card.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) || longPress(service, bounds)
        Thread.sleep(900)
        val root = service.rootInActiveWindow
        val hit = root?.let { findLockButton(it) }
        if (hit != null) {
            val (lock, desc) = hit
            // "Kilidi aç" da "Kilidini aç" da olabiliyor; basılırsa kilit açılırdı.
            if (desc.contains("kilidi") || desc.contains("unlock")) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                return "Son uygulamalarda zaten kilitli"
            }
            clickNode(service, lock)
            Thread.sleep(600)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            return "Son uygulamalarda kilitlendi"
        }
        // Eski MIUI: kartı aşağı kaydırmak kilitliyor.
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        Thread.sleep(600)
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        Thread.sleep(1500)
        val again = findCard(service, label) ?: return "Kilit düğmesi bulunamadı; elle kilitle"
        val r = Rect().also { again.getBoundsInScreen(it) }
        swipe(service, r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY() + r.height() / 3f)
        Thread.sleep(800)
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        return "Kilit denendi; kartta kilit simgesi var mı bak"
    }

    private fun findCard(service: AccessibilityService, label: String): AccessibilityNodeInfo? {
        val roots = runCatching { service.windows }.getOrNull().orEmpty().mapNotNull { runCatching { it.root }.getOrNull() }
        for (root in roots) {
            val hit = root.findAccessibilityNodeInfosByText(label).firstOrNull() ?: continue
            var node: AccessibilityNodeInfo? = hit
            // Tıklanabilir kart: yazının kendisi ya da en yakın tıklanabilir üstü.
            while (node != null && !node.isClickable && !node.isLongClickable) node = node.parent
            return node ?: hit
        }
        return null
    }

    /**
     * Basılacak düğme ve onu tanıtan yazı. Yazı düğmenin içindeki ayrı bir satırda durabiliyor;
     * düğmenin kendisinden okununca boş çıkıyor, "Kilidi aç"a basılıp kilit açılıyordu.
     */
    private fun findLockButton(root: AccessibilityNodeInfo): Pair<AccessibilityNodeInfo, String>? {
        val words = listOf("kilitle", "kilit", "kilidi", "lock", "sabitle")
        var found: Pair<AccessibilityNodeInfo, String>? = null
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (found != null || depth > 25) return
            val label = (n.contentDescription ?: n.text)?.toString()?.lowercase(TR).orEmpty()
            if (label.isNotEmpty() && words.any { label.contains(it) } && (n.isClickable || n.parent?.isClickable == true)) {
                found = (if (n.isClickable) n else n.parent)?.let { it to label }
                return
            }
            for (i in 0 until n.childCount) {
                val c = runCatching { n.getChild(i) }.getOrNull() ?: continue
                walk(c, depth + 1)
            }
        }
        walk(root, 0)
        return found
    }

    private fun clickNode(service: AccessibilityService, node: AccessibilityNodeInfo) {
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        val r = Rect().also { node.getBoundsInScreen(it) }
        tap(service, r.exactCenterX(), r.exactCenterY())
    }

    private fun longPress(service: AccessibilityService, r: Rect): Boolean {
        val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        return gesture(service, GestureDescription.StrokeDescription(path, 0, 900))
    }

    private fun tap(service: AccessibilityService, x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        gesture(service, GestureDescription.StrokeDescription(path, 0, 60))
    }

    private fun swipe(service: AccessibilityService, x1: Float, y1: Float, x2: Float, y2: Float) {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        gesture(service, GestureDescription.StrokeDescription(path, 0, 350))
    }

    private fun gesture(service: AccessibilityService, stroke: GestureDescription.StrokeDescription): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        var ok = false
        handler.post {
            val started = service.dispatchGesture(
                GestureDescription.Builder().addStroke(stroke).build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription?) { ok = true; done.countDown() }
                    override fun onCancelled(g: GestureDescription?) { done.countDown() }
                },
                null,
            )
            if (!started) done.countDown()
        }
        done.await(3, java.util.concurrent.TimeUnit.SECONDS)
        return ok
    }
}

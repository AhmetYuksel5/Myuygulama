package com.ahmety.uygulama.feature.gestures.wacevirmen

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.Executors

/**
 * WhatsApp çevirmeni: müşterinin mesajına dokununca Türkçesi ve müşterinin
 * dilinde cevap taslağı. Arkadaşın açık kaynaklı projesinden (onurozer34/
 * wa-cevirmen-asistan) alındı; kendi erişilebilirlik servisi yerine bizim
 * servisimizin içinde çalışıyor ki kullanıcı ikinci bir servis açmasın.
 */
class WaCevirmen(private val service: AccessibilityService) {

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var coordinator: TranslationCoordinator
    private lateinit var overlay: OverlayController
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var keyguardManager: KeyguardManager

    // Tek iş parçacığı olunca zayıf ağda takılan bir çeviri sonrakileri de bekletiyordu.
    // Eskiyen cevap [requestId] ile eleniyor.
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeOriginalMessage: String = ""
    private var activeDetectedLang: String = "en"
    private var activeTurkishTranslation: String = ""
    private var activeForeignReply: String = ""
    private var activeReplyTurkish: String = ""

    /**
     * Son çeviri isteği. Yeni istekte ve panel kapanınca artıyor: geç gelen cevap kapatılmış
     * paneli başka bir sohbetin üstünde geri açmasın.
     */
    private var requestId = 0

    /** Kutuya en son yazılan taslak; yenisi onun yerine geçiyor, elle yazılmış metin korunuyor. */
    private var lastInserted = ""

    private var isWhatsAppForeground = false
    private var lastClipboardText = ""
    private var isMultiSelectTracking = false
    private val selectedIncomingBubbles = mutableListOf<WhatsAppNodeHelper.TappedMessage>()

    private val screenWidth: Int
        get() = service.resources.displayMetrics.widthPixels

    private val screenHeight: Int
        get() = service.resources.displayMetrics.heightPixels

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                isWhatsAppForeground = false
                overlay.hideAllOverlays()
            }
        }
    }

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!settingsRepo.isAssistantActive()) {
            overlay.hideAllOverlays()
            return@OnPrimaryClipChangedListener
        }
        if (!isWhatsAppForeground) return@OnPrimaryClipChangedListener
        val waRoot = findWhatsAppRoot() ?: return@OnPrimaryClipChangedListener
        if (!WhatsAppNodeHelper.isInChatScreen(waRoot, screenHeight, screenWidth)) return@OnPrimaryClipChangedListener

        val clipText = runCatching {
            clipboardManager.primaryClip?.getItemAt(0)?.coerceToText(service)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        if (clipText.length < 2 || clipText == lastClipboardText) return@OnPrimaryClipChangedListener
        if (clipText == activeForeignReply || clipText == activeTurkishTranslation) return@OnPrimaryClipChangedListener
        lastClipboardText = clipText

        val selectedCombined = if (selectedIncomingBubbles.isNotEmpty()) {
            WhatsAppNodeHelper.formatSelectedMessages(selectedIncomingBubbles)
        } else {
            WhatsAppNodeHelper.cleanWhatsAppCopiedText(clipText)
        }
        val finalMsg = selectedCombined.ifBlank { clipText }
        clearSelectionTracking()

        val settings = settingsRepo.load()
        if (settings.instantClickTranslate || selectedCombined.contains('\n')) {
            overlay.hideFloatTranslateButton()
            handleTranslate(finalMsg, null)
        } else {
            overlay.showFloatTranslateButton(finalMsg, null)
        }
    }

    fun start() {
        instance = this
        settingsRepo = SettingsRepository(service)
        coordinator = TranslationCoordinator()
        clipboardManager = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        keyguardManager = service.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        overlay = OverlayController(
            context = service,
            onTranslateRequested = { msg, bounds -> handleTranslate(msg, bounds) },
            onInstructionSubmitted = { inst -> handleInstruction(inst) },
            onDirectTranslateSubmitted = { customText -> handleDirectTranslateOnly(customText) },
            onInsertReplyRequested = { reply -> writeReplyToWhatsApp(reply) },
            onWriteReplyRequested = { handleWriteReply() },
            onPanelClosed = { requestId++ }
        )

        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                service.registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                service.registerReceiver(screenOffReceiver, filter)
            }
        }
        runCatching { clipboardManager.addPrimaryClipChangedListener(clipboardListener) }
    }

    fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val eventPkg = event.packageName?.toString().orEmpty()
        if (eventPkg == service.packageName || eventPkg.contains("inputmethod", ignoreCase = true)) {
            return
        }

        if (!settingsRepo.isAssistantActive()) {
            isWhatsAppForeground = false
            overlay.hideAllOverlays()
            return
        }

        val eventType = event.eventType
        // WhatsApp dışındaki uygulamaların kaydırma ve sayfa haberleri: her biri birkaç sistem
        // çağrısı ediyordu, video izlerken bile. WhatsApp'tan çıkış pencere haberinden anlaşılıyor.
        if (eventType in NOISY_EVENTS && eventPkg != "com.whatsapp" && eventPkg != "com.whatsapp.w4b") return

        // Avoid repeated cross-process Binder IPC traversals on noisy content-changed bursts when already active in chat
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            isWhatsAppForeground &&
            !isMultiSelectTracking
        ) {
            return
        }

        if (keyguardManager.isKeyguardLocked) {
            isWhatsAppForeground = false
            overlay.hideAllOverlays()
            return
        }

        val waRoot = findWhatsAppRoot()
        if (waRoot == null) {
            isWhatsAppForeground = false
            overlay.hideAllOverlays()
            return
        }

        isWhatsAppForeground = true

        val inChat = WhatsAppNodeHelper.isInChatScreen(waRoot, screenHeight, screenWidth)
        if (!inChat) {
            clearSelectionTracking()
            overlay.hideAllOverlays()
            return
        }

        val shouldCheckSelection = isMultiSelectTracking ||
            eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ||
            eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val selectionModeNow = if (shouldCheckSelection) {
            WhatsAppNodeHelper.isSelectionModeActive(waRoot, screenHeight)
        } else {
            false
        }
        if (!selectionModeNow && isMultiSelectTracking) {
            clearSelectionTracking()
            overlay.hideFloatTranslateButton()
        }

        // Sağ üstteki ayrı çevirmen simgesi kalktı (kullanıcı 2026-12-18): mesaja dokununca
        // çıkan çubukta "Çevir" var, ikinci bir giriş gereksiz.

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (!isMultiSelectTracking) {
                    overlay.hideFloatTranslateButton()
                }
            }
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val tapped = WhatsAppNodeHelper.extractTappedMessage(event.source, waRoot, screenHeight, screenWidth)
                if (tapped != null && !tapped.isOutgoing) {
                    isMultiSelectTracking = true
                    selectedIncomingBubbles.clear()
                    selectedIncomingBubbles.add(tapped)
                    syncSelectedAndShowMultiButton(waRoot, anchorBounds = tapped.bounds)
                }
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                val tapped = WhatsAppNodeHelper.extractTappedMessage(event.source, waRoot, screenHeight, screenWidth)
                if (tapped != null) {
                    if (selectionModeNow || isMultiSelectTracking) {
                        if (!tapped.isOutgoing) {
                            isMultiSelectTracking = true
                            toggleSelectionBubble(tapped)
                            syncSelectedAndShowMultiButton(waRoot, anchorBounds = tapped.bounds)
                        }
                    } else if (!tapped.isOutgoing && com.ahmety.uygulama.feature.gestures.WhatsAppMessageBar.isEnabled(service)) {
                        // Mesaja dokununca çıkan çubukta "Çevir" var; çeviri ona basınca başlıyor,
                        // dokunur dokunmaz değil (kullanıcı 2026-12-18). Çevirmen açıkken çubuk hep var.
                        Unit
                    } else if (!tapped.isOutgoing) {
                        val settings = settingsRepo.load()
                        if (settings.instantClickTranslate) {
                            overlay.hideFloatTranslateButton()
                            handleTranslate(tapped.text, tapped.bounds)
                        } else {
                            overlay.showFloatTranslateButton(tapped.text, tapped.bounds)
                        }
                    }
                } else if (selectionModeNow && isMultiSelectTracking) {
                    syncSelectedAndShowMultiButton(waRoot, anchorBounds = null)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (selectionModeNow && isMultiSelectTracking) {
                    val onScreen = WhatsAppNodeHelper.extractSelectedIncomingMessages(waRoot, screenHeight, screenWidth)
                    if (onScreen.isNotEmpty() && onScreen.size != selectedIncomingBubbles.size) {
                        selectedIncomingBubbles.clear()
                        selectedIncomingBubbles.addAll(onScreen)
                        showMultiTranslateButton(anchorBounds = onScreen.lastOrNull()?.bounds)
                    }
                }
            }
        }
    }

    private fun findWhatsAppRoot(): AccessibilityNodeInfo? {
        val activeRoot = service.rootInActiveWindow
        val activeRootPkg = activeRoot?.packageName?.toString().orEmpty()
        val isAllowedActiveRoot =
            activeRootPkg == "com.whatsapp" ||
                activeRootPkg == "com.whatsapp.w4b" ||
                activeRootPkg == service.packageName ||
                activeRootPkg.contains("inputmethod", ignoreCase = true)

        if (activeRootPkg.isNotEmpty() && !isAllowedActiveRoot) {
            return null
        }

        val activeWindows = service.windows.orEmpty()
        val appWindows = activeWindows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }

        if (appWindows.isNotEmpty()) {
            val waWin = appWindows.firstOrNull { win ->
                val pkg = win.root?.packageName?.toString()
                pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"
            } ?: return null

            val otherActive = appWindows.any { win ->
                val pkg = win.root?.packageName?.toString()
                pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b" && (win.isActive || win.isFocused)
            }
            if (otherActive) return null

            return waWin.root
        }

        return if (activeRootPkg == "com.whatsapp" || activeRootPkg == "com.whatsapp.w4b") activeRoot else null
    }

    private fun clearSelectionTracking() {
        isMultiSelectTracking = false
        selectedIncomingBubbles.clear()
    }

    private fun toggleSelectionBubble(tapped: WhatsAppNodeHelper.TappedMessage) {
        val existingIdx = selectedIncomingBubbles.indexOfFirst {
            it.text == tapped.text && kotlin.math.abs(it.bounds.top - tapped.bounds.top) < 30
        }
        if (existingIdx >= 0) {
            selectedIncomingBubbles.removeAt(existingIdx)
        } else {
            selectedIncomingBubbles.add(tapped)
        }
    }

    private fun syncSelectedAndShowMultiButton(waRoot: android.view.accessibility.AccessibilityNodeInfo, anchorBounds: android.graphics.Rect?) {
        val onScreenSelected = WhatsAppNodeHelper.extractSelectedIncomingMessages(waRoot, screenHeight, screenWidth)
        if (onScreenSelected.isNotEmpty()) {
            selectedIncomingBubbles.clear()
            selectedIncomingBubbles.addAll(onScreenSelected)
        }
        showMultiTranslateButton(anchorBounds ?: selectedIncomingBubbles.lastOrNull()?.bounds)
    }

    private fun showMultiTranslateButton(anchorBounds: android.graphics.Rect?) {
        val combined = WhatsAppNodeHelper.formatSelectedMessages(selectedIncomingBubbles)
        if (combined.isBlank()) {
            overlay.hideFloatTranslateButton()
            return
        }
        val count = selectedIncomingBubbles.size.coerceAtLeast(1)
        val label = if (count > 1) "Seçilenleri çevir ($count)" else "Seçileni çevir"
        overlay.showFloatTranslateButton(
            messageText = combined,
            targetBounds = anchorBounds,
            buttonLabel = label,
            autoHideMs = 0L
        )
    }

    private fun handleWriteReply() {
        val message = activeOriginalMessage
        if (message.isBlank()) {
            overlay.updateStatus("Önce bir mesajı çevir", isError = true)
            return
        }
        handleTranslate(message, null, withReply = true)
    }

    private fun handleTranslate(
        messageText: String,
        messageBounds: android.graphics.Rect? = null,
        withReply: Boolean = false
    ) {
        val focusedMessage = messageText.trim()
        val newMessage = focusedMessage != activeOriginalMessage

        clearSelectionTracking()
        activeOriginalMessage = focusedMessage
        if (newMessage) {
            // Önceki mesajın (belki başka bir müşterinin) taslağı bununkine karışmasın.
            activeTurkishTranslation = ""
            activeForeignReply = ""
            activeReplyTurkish = ""
        }
        val id = ++requestId
        overlay.showLoading(if (withReply) "Cevap hazırlanıyor…" else "Çevriliyor…", newMessage)

        readChat(id, contextLimit = 4) { customerName, contextTurns ->
            request(
                id = id,
                work = {
                    coordinator.translateAndReply(
                        settings = settingsRepo.load(),
                        messageText = focusedMessage,
                        customerName = customerName,
                        chatContext = contextTurns,
                        withReply = withReply
                    )
                }
            ) { outcome ->
                activeDetectedLang = outcome.detectedLang
                activeTurkishTranslation = outcome.turkishTranslation
                activeForeignReply = outcome.replyInCustomerLanguage
                activeReplyTurkish = outcome.replyTurkishMeaning
                overlay.showResult(outcome = outcome, statusMsg = null)
            }
        }
    }

    /**
     * Sohbeti okuyup [then]'i çağırır. Panel önce ekrana geliyor: uzun sohbeti okumak yüzlerce
     * sistem çağrısı ve dokunuş boşa gitmiş gibi duruyordu. Ana iş parçacığında kalıyor; arka
     * planda sıraya girseydi o arada açılan başka bir sohbeti okuyabilirdi.
     */
    private fun readChat(id: Int, contextLimit: Int, then: (String, List<ChatTurn>) -> Unit) {
        mainHandler.post {
            if (id != requestId) return@post
            val waRoot = findWhatsAppRoot()
            val customerName = WhatsAppNodeHelper.extractCustomerName(waRoot, screenHeight)
            val contextTurns =
                WhatsAppNodeHelper.scrapeVisibleChatContext(waRoot, screenHeight, screenWidth, limit = contextLimit)
            then(customerName, contextTurns)
        }
    }

    /** İsteği arka planda yapar; [id] eskidiyse (panel kapandı, yeni istek var) sonuç atılır. */
    private fun request(id: Int, work: () -> TranslationOutcome, onDone: (TranslationOutcome) -> Unit) {
        executor.execute {
            val result = runCatching(work)
            mainHandler.post {
                if (id != requestId || !isWhatsAppForeground) return@post
                result.fold(onDone) { overlay.updateStatus(translateError(it), isError = true) }
            }
        }
    }

    private fun handleInstruction(instruction: String) {
        val id = ++requestId
        overlay.showLoading("Cevap düzeltiliyor…")

        readChat(id, contextLimit = 6) { customerName, contextTurns ->
            request(
                id = id,
                work = {
                    coordinator.refineWithInstruction(
                        settings = settingsRepo.load(),
                        instruction = instruction,
                        messageText = activeOriginalMessage.ifBlank { instruction },
                        customerName = customerName,
                        chatContext = contextTurns,
                        targetLang = activeDetectedLang,
                        currentReplyForeign = activeForeignReply,
                        currentReplyTurkish = activeReplyTurkish
                    )
                }
            ) { outcome ->
                activeDetectedLang = outcome.detectedLang
                if (outcome.turkishTranslation.isNotBlank()) {
                    activeTurkishTranslation = outcome.turkishTranslation
                }
                activeForeignReply = outcome.replyInCustomerLanguage
                activeReplyTurkish = outcome.replyTurkishMeaning
                overlay.showResult(outcome = outcome, statusMsg = "Güncellendi", clearInstructionInput = true)
            }
        }
    }

    private fun handleDirectTranslateOnly(customText: String) {
        val targetLang = activeDetectedLang.ifBlank { "en" }
        val id = ++requestId
        overlay.showLoading("Çevriliyor…")

        request(
            id = id,
            work = {
                coordinator.translateOnlyCustomText(
                    settings = settingsRepo.load(),
                    textToTranslate = customText,
                    targetLang = targetLang
                )
            }
        ) { rawOutcome ->
            activeForeignReply = rawOutcome.replyInCustomerLanguage
            activeReplyTurkish = rawOutcome.replyTurkishMeaning.ifBlank { customText }
            overlay.showResult(
                outcome = rawOutcome.copy(
                    detectedLang = targetLang,
                    turkishTranslation = activeTurkishTranslation,
                    replyTurkishMeaning = activeReplyTurkish
                ),
                statusMsg = null,
                clearInstructionInput = true
            )
        }
    }

    private fun writeReplyToWhatsApp(replyText: String) {
        val ok = WhatsAppNodeHelper.insertReplyIntoWhatsAppInput(
            root = findWhatsAppRoot(),
            replyText = replyText,
            lastInserted = lastInserted,
            screenHeight = screenHeight,
            screenWidth = screenWidth
        )
        if (ok) {
            lastInserted = replyText
            overlay.updateStatus("Kutuya yazıldı", isError = false)
        } else {
            overlay.updateStatus("Mesaj kutusu bulunamadı", isError = true)
        }
    }

    fun onInterrupt() {
        isWhatsAppForeground = false
        overlay.hideAllOverlays()
    }

    fun stop() {
        if (instance === this) instance = null
        // Sıradaki okuma kapanmış havuza iş vermesin.
        requestId++
        isWhatsAppForeground = false
        runCatching { service.unregisterReceiver(screenOffReceiver) }
        runCatching { clipboardManager.removePrimaryClipChangedListener(clipboardListener) }
        overlay.hideAllOverlays()
        executor.shutdownNow()
    }

    companion object {
        /** Saniyede onlarca gelebilen haberler; yalnız WhatsApp'tan gelenleri gerekli. */
        private val NOISY_EVENTS = setOf(
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        )

        @Volatile
        private var instance: WaCevirmen? = null

        /** WhatsApp çubuğundaki "Çevir": o mesaj çevrilip cevap taslağı hazırlanıyor. */
        fun translate(text: String, bounds: android.graphics.Rect?) {
            val c = instance ?: return
            c.mainHandler.post {
                c.isWhatsAppForeground = true
                c.handleTranslate(text, bounds)
            }
        }

        /** Ayar ekranından kapatılınca açık balonlar hemen gitsin. */
        fun syncActiveState(active: Boolean) {
            if (!active) {
                instance?.let { c ->
                    c.isWhatsAppForeground = false
                    c.mainHandler.post { c.overlay.hideAllOverlays() }
                }
            }
        }
    }
}

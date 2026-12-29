package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/**
 * Klavyenin üstünde yüzen mikrofon: konuşulanı OpenAI ile yazıya çevirip
 * o an yazılan kutuya ekler.
 *
 * Gboard'un içine bir şey eklemenin yolu yok; başka bir klavyeye geçip
 * dönmek de her seferinde iki dokunuş. Bunun yerine klavye açıldığında
 * erişilebilirlik servisi onun üst kenarını buluyor ve düğmeyi oraya
 * koyuyor — Gboard yerinde kalıyor.
 *
 * Düğme sürüklenerek kaydırılabiliyor; yeri klavyenin sağ üst köşesine
 * göre saklanıyor. Uygulamaların kendi alt çubuğu (WhatsApp'ın gönder
 * düğmesi gibi) tam o köşede olabiliyor, sabit bir yer bir yerde
 * mutlaka bir şeyin üstüne düşerdi.
 */
class VoiceTyping internal constructor(private val service: AccessibilityService) {

    private val handler = Handler(Looper.getMainLooper())
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = service.resources.displayMetrics.density
    private val prefs = service.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private var button: MicButton? = null
    private var params: WindowManager.LayoutParams? = null
    private var clipButton: ClipButton? = null
    private var clipParams: WindowManager.LayoutParams? = null
    private val keyboard = Rect()

    private var recorder: LiveRecorder? = null
    private var startedAt = 0L

    /** Canlı önizlemenin bu kayıtta duyduğu son metin; son yazıya ipucu. */
    private var heard = ""
    private val bubble = PreviewBubble(service)

    private val refresh = Runnable { update() }

    /**
     * Klavye açılınca düğmeler hemen çizilmiyor: klavye kayarken önce en
     * altta görünüp sonra yukarı fırlıyorlardı (kullanıcı 2026-12-09: "çok
     * amatörce duruyor"). Klavyenin üst kenarı art arda iki yoklamada
     * kıpırdamayınca, yani yerine oturur oturmaz, 1 sn'de beliriyorlar
     * (sabit 2 sn bekleme geç kalıyordu). Klavye açık kaldıkça bir daha beklenmiyor.
     */
    private var appearReady = false
    private var appearPending = false
    private var lastTop = Int.MIN_VALUE
    private var stableCount = 0
    private var checks = 0
    private val appear = object : Runnable {
        override fun run() {
            if (!findKeyboard()) {
                resetAppear()
                return
            }
            if (keyboard.top == lastTop) stableCount++ else stableCount = 0
            lastTop = keyboard.top
            checks++
            // Hiç durulmayan klavyede (hareketli tema) düğmeler kaybolmasın: en geç ~1,5 sn.
            if (stableCount >= STABLE_CHECKS || checks >= MAX_CHECKS) {
                appearPending = false
                appearReady = true
                update()
            } else {
                handler.postDelayed(this, SETTLE_CHECK_MS)
            }
        }
    }

    /** Düğme ilk kez çizilecekse klavye yerine oturdu mu; oturmadıysa bekletir. */
    private fun mayAppear(): Boolean {
        // Kapanmanın hemen ardından kayan klavyenin son karelerinde düğme
        // yeniden kurulmasın; süre bitince bir kez daha bakılıyor.
        val scale = runCatching {
            android.provider.Settings.Global.getFloat(service.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        val wait = KeyboardButtonGate.waitMs(SystemClock.uptimeMillis(), closedAt, scale)
        if (wait > 0L) {
            handler.removeCallbacks(refresh)
            handler.postDelayed(refresh, wait)
            return false
        }
        if (appearReady) return true
        if (!appearPending) {
            appearPending = true
            lastTop = Int.MIN_VALUE
            stableCount = 0
            checks = 0
            handler.postDelayed(appear, SETTLE_CHECK_MS)
        }
        return false
    }

    private fun resetAppear() {
        appearReady = false
        appearPending = false
        handler.removeCallbacks(appear)
    }

    // Renk, boyut ya da görünürlük değişince düğmeler yeniden kuruluyor.
    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_COLOR || key == KEY_SIZE || key == KEY_ENABLED || key == KEY_CLIPBOARD_BUTTON) {
            if ((button?.state ?: MicButton.IDLE) == MicButton.IDLE) {
                hide()
                handler.post(refresh)
            }
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    /** Klavye ya da odak değişti; düğmenin yeri yeniden hesaplanıyor. */
    fun onEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            -> {
                // Gizlemek hemen, göstermek klavye durulunca.
                //
                // Klavye kayarak açılıp kapanıyor ve bu sırada penceresinin
                // yeri de değişiyor. Her haberde yerleştirmek mikrofonu önce
                // ekranın ortasında gösterip sonra yukarı kaydırıyordu;
                // kapanırken de ortada bırakıyordu. Şimdi klavye kayboldu ya
                // da aşağı inmeye başladıysa mikrofon o anda gidiyor; açılırken
                // ise klavye yerine oturana kadar hiç çizilmiyor.
                hideIfClosing()
                handler.removeCallbacks(refresh)
                handler.postDelayed(refresh, SETTLE_MS)
            }
        }
    }

    fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        handler.removeCallbacksAndMessages(null)
        cancelRecording()
        hide()
    }

    private fun enabled() = prefs.getBoolean(KEY_ENABLED, true)

    private fun clipboardButtonEnabled() = prefs.getBoolean(KEY_CLIPBOARD_BUTTON, false)

    private fun sizePx() = (buttonSizeDp(prefs) * density).toInt()

    /** Düğmelerin yerleştiği andaki klavye üst kenarı; düğme yoksa null. */
    private var placedTop: Int? = null

    /** Klavyenin son kapandığı an; ardından kısa süre düğme kurulmuyor. */
    private var closedAt = 0L

    private fun hideIfClosing() {
        if (button == null && clipButton == null) return
        val kb = findKeyboard()
        if (KeyboardButtonGate.closing(placedTop, if (kb) keyboard.top else null)) {
            closeButtons()
            return
        }
        if (button?.state == MicButton.IDLE && (!enabled() || !speakable())) hideMic()
        if (!clipboardButtonEnabled() || !clipAllowed()) hideClip()
    }

    /**
     * Klavye kapanıyor: düğmeler gidiyor ve klavye yeniden yerine oturana
     * kadar hiç kurulmuyor. Eskiden yalnız gizleniyordu; kayan klavye birkaç
     * kare daha "açık" göründüğü için sonraki yenileme düğmeyi daha aşağıda
     * yeniden kuruyordu, bu da kapanırken titreme gibi görünüyordu.
     */
    private fun closeButtons() {
        if (button?.state == MicButton.IDLE) hideMic()
        hideClip()
        resetAppear()
        closedAt = SystemClock.uptimeMillis()
        if (button == null) placedTop = null
    }

    private fun update() {
        val state = button?.state ?: MicButton.IDLE
        val kb = findKeyboard()
        // Yenileme de kapanmayı yakalasın: düğmeyi aşağı kaydırmak yerine kaldırır.
        if (KeyboardButtonGate.closing(placedTop, if (kb) keyboard.top else null)) {
            closeButtons()
            if (!kb) return
        }
        if (!kb) resetAppear()
        // Kayıt ya da çeviri sürerken mikrofon yerinde kalıyor: klavye bir an
        // kapanıp açılsa da iş yarıda kesilmesin.
        if (state == MicButton.IDLE) {
            if (enabled() && kb && speakable()) show() else hideMic()
        }
        if (clipboardButtonEnabled() && kb && clipAllowed()) showClip() else hideClip()
    }

    /** Pano düğmesi şifre kutusunda ve hassas uygulamalarda çıkmasın. */
    private fun clipAllowed(): Boolean {
        val node = runCatching { service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        if (node?.isPassword == true) return false
        val pkg = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull().orEmpty()
        if (pkg.isNotEmpty() && runCatching { ScreenAsk.isSensitive(pkg) }.getOrDefault(false)) return false
        return true
    }

    /**
     * Odaktaki kutuya konuşarak yazılır mı. Rakam, telefon, tarih ve şifre
     * kutularında mikrofonun işi yok; klavyenin sayı tuşlarının üstünde
     * yalnız yer kaplıyordu.
     */
    private fun speakable(): Boolean {
        val node = runCatching { service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        if (node != null) {
            if (node.isPassword) return false
            when (node.inputType and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_DATETIME,
                -> return false
            }
        }
        // Web sayfaları, banka ve doğrulama kodu kutuları türünü çoğu zaman
        // söylemiyor; klavye yine de yalnız rakam açıyor. O zaman klavyenin
        // kendisine bakılıyor: rakam tuşu var ama harf tuşu yoksa sayı klavyesi.
        //
        // Klavyenin bütün tuşlarını taramak pahalı ve her pencere değişiminde
        // (seçim kutucuğu açılıp kapanınca bile) yapılıyordu; yazı kutusu bir
        // an takılıyordu (kullanıcı 2026-12-07). Aynı kutu ve aynı klavye için
        // sonuç kısa süre hatırlanıyor.
        val key = "${node?.windowId}|${node?.hashCode()}|${keyboard.flattenToString()}"
        val now = android.os.SystemClock.uptimeMillis()
        if (key == numericKey && now - numericAt < NUMERIC_CACHE_MS) return !numericCached
        numericCached = numericKeyboard()
        numericKey = key
        numericAt = now
        return !numericCached
    }

    private var numericKey: String? = null
    private var numericAt = 0L
    private var numericCached = false

    private fun numericKeyboard(): Boolean {
        val ime = runCatching { service.windows }.getOrNull()
            ?.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?: return false
        val root = runCatching { ime.root }.getOrNull() ?: return false
        var digits = 0
        var letters = 0
        var visited = 0
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 25 || visited > 600 || letters > 0) return
            visited++
            val label = (n.text ?: n.contentDescription)?.toString()?.trim().orEmpty()
            if (label.length == 1) {
                val c = label[0]
                if (c.isDigit()) digits++ else if (c.isLetter()) letters++
            }
            for (i in 0 until n.childCount) walk(runCatching { n.getChild(i) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        return letters == 0 && digits >= 9
    }

    private fun findKeyboard(): Boolean {
        val windows = runCatching { service.windows }.getOrNull() ?: return false
        val ime = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?: return false
        ime.getBoundsInScreen(keyboard)
        return keyboard.height() > 0
    }

    private fun show() {
        val size = sizePx()
        val right = prefs.getFloat(KEY_RIGHT, DEFAULT_RIGHT_DP) * density
        val up = prefs.getFloat(KEY_UP, DEFAULT_UP_DP) * density
        val x = (keyboard.right - right - size).toInt().coerceAtLeast(0)
        val y = (keyboard.top - up - size).toInt().coerceAtLeast(0)

        val shown = button
        val lp = params
        if (shown != null && lp != null) {
            if (lp.x != x || lp.y != y || lp.width != size) {
                lp.x = x
                lp.y = y
                lp.width = size
                lp.height = size
                runCatching { windowManager.updateViewLayout(shown, lp) }
            }
            placedTop = keyboard.top
            return
        }
        if (!mayAppear()) return
        val view = MicButton(service, buttonColor(prefs))
        // TalkBack'te çift dokunuş tıklama olarak gelir; dokunma dinleyicisi
        // parmağı kendisi işlediği için bu yalnız erişilebilirlikten çalışır.
        view.setOnClickListener { tap() }
        view.onCancelAction = {
            if (button?.state == MicButton.RECORDING) {
                cancelRecording()
                toast("Kayıt iptal edildi")
            }
        }
        val newParams = overlayParams(size, x, y)
        view.setOnTouchListener(Touch(newParams))
        runCatching { windowManager.addView(view, newParams) }.onSuccess {
            button = view
            params = newParams
            QuickCursorService.raise()
            placedTop = keyboard.top
            // Yerleşmiş klavyenin üstünde yavaşça belirsin.
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(APPEAR_FADE_MS).start()
        }
    }

    /** Klavyenin üstünde mikrofondan bağımsız süzülen Pano düğmesi. */
    private fun showClip() {
        val size = sizePx()
        val defaultRight = DEFAULT_RIGHT_DP + buttonSizeDp(prefs) + 8f
        val right = prefs.getFloat(KEY_CLIP_RIGHT, defaultRight) * density
        val up = prefs.getFloat(KEY_CLIP_UP, DEFAULT_UP_DP) * density
        val x = (keyboard.right - right - size).toInt().coerceAtLeast(0)
        val y = (keyboard.top - up - size).toInt().coerceAtLeast(0)

        val shown = clipButton
        val lp = clipParams
        if (shown != null && lp != null) {
            if (lp.x != x || lp.y != y || lp.width != size) {
                lp.x = x
                lp.y = y
                lp.width = size
                lp.height = size
                runCatching { windowManager.updateViewLayout(shown, lp) }
            }
            placedTop = keyboard.top
            return
        }
        if (!mayAppear()) return
        val view = ClipButton(service, buttonColor(prefs))
        view.setOnClickListener { ClipboardPanel.open(service) }
        val newParams = overlayParams(size, x, y)
        view.setOnTouchListener(ClipTouch(newParams))
        runCatching { windowManager.addView(view, newParams) }.onSuccess {
            clipButton = view
            clipParams = newParams
            QuickCursorService.raise()
            placedTop = keyboard.top
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(APPEAR_FADE_MS).start()
        }
    }

    private fun overlayParams(size: Int, x: Int, y: Int) = WindowManager.LayoutParams(
        size,
        size,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
    }

    private fun hide() {
        hideMic()
        hideClip()
    }

    private fun hideMic() {
        bubble.hide()
        button?.let { fadeAway(it) }
        button = null
        params = null
        if (clipButton == null) placedTop = null
    }

    private fun hideClip() {
        clipButton?.let { fadeAway(it) }
        clipButton = null
        clipParams = null
        if (button == null) placedTop = null
    }

    /**
     * Düğme solarak gidiyor (kullanıcı 2026-12-13). Kısa tutuldu: Android
     * klavyenin kapandığını zaten kayma bittikten sonra bildiriyor, uzun bir
     * solma gecikmeyi daha da uzatırdı. Görünüm hemen bırakılıyor; yeniden
     * gösterilirken yeni bir düğme kuruluyor, solan eskisi kendini kaldırıyor.
     */
    private fun fadeAway(view: View) {
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .setDuration(DISAPPEAR_FADE_MS)
            .withEndAction { runCatching { windowManager.removeView(view) } }
            .start()
    }

    /**
     * Dokunuş: kaydı başlatır ya da bitirir. Sürükleme: düğmeyi taşır.
     * Uzun basma: boştayken Pano'yu açar, kayıt sürerken kaydı iptal eder.
     */
    private inner class Touch(private val lp: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var longFired = false
        private val longPress = Runnable {
            when (button?.state) {
                MicButton.RECORDING -> {
                    longFired = true
                    cancelRecording()
                    GestureFeedback.vibrateOnce(service, 30L)
                    toast("Kayıt iptal edildi")
                }
                // Boşta uzun basış artık Pano açmıyor (kullanıcı 2026-12-09);
                // Pano'nun kendi düğmesi ve kenar hareketi var.
            }
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    longFired = false
                    handler.postDelayed(longPress, LONG_MS)
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) > DRAG_DP * density &&
                        button?.state == MicButton.IDLE
                    ) {
                        dragging = true
                        handler.removeCallbacks(longPress)
                    }
                    if (dragging) {
                        lp.x = (startX + dx).toInt().coerceAtLeast(0)
                        lp.y = (startY + dy).toInt().coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(v, lp) }
                    }
                }

                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    if (dragging) {
                        rememberPlace(lp, KEY_RIGHT, KEY_UP)
                    } else if (!longFired) {
                        tap()
                    }
                }

                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
            }
            return true
        }
    }

    /** Bağımsız Pano düğmesi: dokununca Pano'yu açar, sürükleyince kendi yerini saklar. */
    private inner class ClipTouch(private val lp: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) > DRAG_DP * density) dragging = true
                    if (dragging) {
                        lp.x = (startX + dx).toInt().coerceAtLeast(0)
                        lp.y = (startY + dy).toInt().coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(v, lp) }
                    }
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        rememberPlace(lp, KEY_CLIP_RIGHT, KEY_CLIP_UP)
                    } else {
                        GestureFeedback.tick(service)
                        ClipboardPanel.open(service)
                    }
                }
            }
            return true
        }
    }

    private fun rememberPlace(lp: WindowManager.LayoutParams, rightKey: String, upKey: String) {
        val size = buttonSizeDp(prefs) * density
        prefs.edit()
            .putFloat(rightKey, ((keyboard.right - lp.x - size) / density).coerceAtLeast(0f))
            .putFloat(upKey, ((keyboard.top - lp.y - size) / density))
            .apply()
    }

    private fun tap() {
        when (button?.state) {
            MicButton.IDLE -> {
                GestureFeedback.tick(service)
                startRecording()
            }
            MicButton.RECORDING -> {
                GestureFeedback.tick(service)
                stopAndTranscribe()
            }
            else -> Unit // çeviri sürüyor
        }
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(service, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            // Yol tarifi yerine izin sayfası açılıyor (DESIGN §7.1).
            toast("Mikrofon izni yok.")
            OverlayStyle.openApp(service, MerkezDeepLink.Route.PERMISSIONS)
            return
        }
        if (apiKey().isBlank() && elevenKey().isBlank()) {
            toast("Sesli yazma anahtarı yok.")
            OverlayStyle.openApp(service, MerkezDeepLink.Route.AI_KEYS)
            return
        }
        // Arka plandaki bir uygulamanın mikrofonu açık tutabilmesi için
        // bildirimli bir ön plan hizmeti gerekiyor; Android aksi hâlde
        // hata vermeden sessizlik kaydediyor.
        VoiceRecordService.start(service)
        // Sesin gelip gelmediğine de bakılıyor: mikrofon sistemce
        // engellendiyse Android hata vermiyor, sessizlik kaydediyor.
        val rec = LiveRecorder(
            http = http,
            key = apiKey(),
            // Canlı önizleme OpenAI'den; o anahtar yoksa yalnız sonuç yazılıyor.
            preview = prefs.getBoolean(KEY_PREVIEW, true) && apiKey().isNotBlank(),
            onLevel = { level -> handler.post { button?.level = level } },
            onText = { text ->
                handler.post {
                    if (recorder != null) {
                        heard = text
                        bubble.show(text, anchor())
                    }
                }
            },
        )
        heard = ""
        if (!rec.start()) {
            VoiceRecordService.stop(service)
            toast("Mikrofon açılamadı. Başka bir uygulama kullanıyor olabilir.")
            return
        }
        recorder = rec
        active = java.lang.ref.WeakReference(this)
        startedAt = SystemClock.uptimeMillis()
        button?.state = MicButton.RECORDING
        if (prefs.getBoolean(KEY_PREVIEW, true) && apiKey().isNotBlank()) bubble.show("", anchor())
        handler.postDelayed(timeUp, MAX_RECORD_MS)
        GestureFeedback.vibrateOnce(service, 15L)
    }

    /** Unutulan ya da çok uzayan kayıt: sunucunun dosya sınırı aşılmadan bitirilip yazılıyor. */
    private val timeUp = Runnable { stopAndTranscribe() }

    /** Önizleme balonunun dayanacağı yer: mikrofonun sol üst köşesi ve boyu. */
    private fun anchor(): Rect {
        val lp = params ?: return Rect()
        val size = sizePx()
        return Rect(lp.x, lp.y, lp.x + size, lp.y + size)
    }

    private fun cancelRecording() {
        handler.removeCallbacks(timeUp)
        recorder?.cancel()
        recorder = null
        if (active?.get() === this) active = null
        VoiceRecordService.stop(service)
        bubble.hide()
        button?.state = MicButton.IDLE
    }

    private fun stopAndTranscribe() {
        val rec = recorder ?: return
        handler.removeCallbacks(timeUp)
        recorder = null
        if (active?.get() === this) active = null
        val duration = SystemClock.uptimeMillis() - startedAt
        val file = File(service.cacheDir, "sesli_yazma.wav")
        val saved = rec.stop(file)
        VoiceRecordService.stop(service)
        GestureFeedback.vibrateOnce(service, 15L)
        when {
            !saved || duration < MIN_MS -> {
                button?.state = MicButton.IDLE
                bubble.hide()
                toast("Kayıt çok kısa")
                return
            }
            rec.loudest < SILENCE -> {
                button?.state = MicButton.IDLE
                bubble.hide()
                toast("Ses gelmedi. Mikrofon engellenmiş olabilir.")
                return
            }
        }
        button?.state = MicButton.BUSY
        bubble.busy()
        val key = apiKey()
        val eleven = elevenKey()
        val preview = heard.trim()
        val hint = hint(preview)
        Thread {
            val result = runCatching { speechToText(file, eleven, key, hint) }
            file.delete()
            handler.post {
                button?.state = MicButton.IDLE
                bubble.hide()
                result
                    .onSuccess { text -> if (text.isNotBlank()) insert(SpokenText.tidy(text)) else toast("Konuşma anlaşılamadı") }
                    // Sunucunun İngilizce hata metni gösterilmiyor (DESIGN §7.6).
                    .onFailure {
                        if (preview.isEmpty()) {
                            toast("Ses yazıya çevrilemedi. Biraz sonra yeniden dene.")
                        } else {
                            // Söylenenler kaybolmasın: canlı önizlemenin duyduğu yazılıyor.
                            toast("Ses çevrilemedi, önizleme kullanıldı.")
                            insert(SpokenText.tidy(preview))
                        }
                    }
                handler.post(refresh)
            }
        }.start()
    }

    /**
     * Önce ElevenLabs, olmazsa OpenAI. Yedeğe düşmenin nedeni saklanıyor: ayar sayfasında
     * görünmezse sonuç kötüleşiyor ama sebebi anlaşılmıyor.
     */
    private fun speechToText(file: File, eleven: String, openAi: String, hint: String): String {
        if (eleven.isBlank()) return transcribe(file, openAi, hint)
        return runCatching { ElevenSpeech.transcribe(http, file, eleven) }
            .onSuccess { prefs.edit().remove(KEY_ENGINE_ERROR).apply() }
            .getOrElse { error ->
                val reason = (error as? ElevenSpeech.Failed)?.reason ?: "ElevenLabs'e ulaşılamadı"
                prefs.edit().putString(KEY_ENGINE_ERROR, reason).apply()
                if (openAi.isBlank()) throw error
                transcribe(file, openAi, hint)
            }
    }

    /**
     * Yeni model reddederse eski modelle bir kez daha dener: `gpt-transcribe`
     * telefonda denenmeden geliyor, eski model 26 Şubat 2027'ye kadar açık.
     *
     * Kopan bağlantı ve yoğun sunucu da bir kez daha deneniyor: kayıt sonradan
     * silindiği için söylenen kayboluyordu. Zaman aşımında yok, o zaten uzun bekledi.
     */
    private fun transcribe(file: File, key: String, hint: String): String =
        runCatching { transcribe(file, key, MODEL, hint) }.getOrElse { first ->
            when {
                first is ModelRejected -> transcribe(file, key, OLD_MODEL, hint)
                first is java.io.IOException && first !is java.net.SocketTimeoutException -> {
                    Thread.sleep(RETRY_MS)
                    transcribe(file, key, MODEL, hint)
                }
                else -> throw first
            }
        }

    /**
     * Yazıya çevirene yazım ipucu. "PNG" diye söylenen kısaltma önizlemede
     * doğru çıkıyor, bütün kaydı yazan modelde "Piyancı" oluyordu: o model
     * sesi Türkçe kelime sanıyor. Kısaltmaların harfle yazıldığı söyleniyor
     * ve canlı önizlemenin duyduğu metin de veriliyor; iki model birbirinin
     * yanlışını kapatıyor.
     */
    private fun hint(preview: String): String = buildString {
        append("Türkçe konuşma; arada İngilizce ve Arapça kelimeler olabilir. ")
        append("Kısaltmalar ve dosya biçimleri harfleriyle büyük yazılır: ")
        append("PNG, JPG, PDF, SVG, GIF, MP3, MP4, ZIP, APK, USB, API, URL, SMS, PIN, IBAN, KDV, SGK. ")
        append("Uygulama ve marka adları özgün yazımıyla yazılır. ")
        append("Saatler, tutarlar ve öbür sayılar rakamla yazılır: 14.30, 15.00, 2.500 lira.")
        if (preview.isNotBlank()) {
            append(" Aynı kaydın hızlı bir dökümü (yazımı yol gösterebilir, yanlış da olabilir): ")
            append(preview.take(HINT_CHARS))
        }
    }

    private class ModelRejected(message: String) : IllegalStateException(message)

    private fun transcribe(file: File, key: String, model: String, hint: String): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("prompt", hint)
            .addFormDataPart("file", file.name, file.asRequestBody("audio/wav".toMediaType()))
            .build()
        val request = Request.Builder()
            .url("https://api.openai.com/v1/audio/transcriptions")
            .header("Authorization", "Bearer $key")
            .post(body)
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                // Anahtar hata mesajına konmuyor; yalnız sunucunun açıklaması.
                val reason = runCatching {
                    JSONObject(text).getJSONObject("error").getString("message")
                }.getOrDefault("HTTP ${response.code}")
                if (response.code in setOf(400, 404, 422)) throw ModelRejected("OpenAI: $reason")
                if (response.code == 429 || response.code >= 500) throw java.io.IOException("OpenAI: $reason")
                throw IllegalStateException("OpenAI: $reason")
            }
            return JSONObject(text).optString("text")
        }
    }

    /**
     * Yazıyı imlecin olduğu yere ekler; seçili bir parça varsa onun yerine.
     *
     * Kutunun metni baştan kuruluyor, çünkü erişilebilirlikte "şuraya ekle"
     * diye bir komut yok. Bu olmazsa yapıştırmaya düşülüyor; o da olmazsa
     * yazı panoda kalıyor, kaybolmuyor.
     */
    private fun insert(spoken: String) {
        val node = findEditableFocus()
        if (node == null) {
            copy(spoken)
            toast("Yazı kutusu bulunamadı. Panoya kopyalandı.")
            return
        }
        // Boş kutunun soluk ipucu yazısı ("Mesaj") bazı uygulamalarda metin
        // olarak geliyor ve "ipucu gösteriliyor" işareti konmuyor. Önceden
        // yalnız işarete bakılıyordu; ipucu konuşulanın başına ekleniyordu.
        val raw = node.text?.toString().orEmpty()
        val hint = node.hintText?.toString().orEmpty()
        val current = if (node.isShowingHintText || (hint.isNotEmpty() && raw == hint) || looksLikeHint(node, raw)) "" else raw
        val pkg = node.packageName?.toString().orEmpty()
        // Tanı kaydı: kutunun bize ne söylediği (Sorun giderme › Sesli yazma).
        prefs.edit().putString(
            KEY_LAST_FIELD,
            "${java.text.SimpleDateFormat("d MMM HH:mm:ss", java.util.Locale.forLanguageTag("tr")).format(java.util.Date())} · " +
                "$pkg · ${node.className} · kimlik=${node.viewIdResourceName} · " +
                "metin=${fieldForLog(raw)} · ipucu=\"$hint\" · ipucuGösteriliyor=${node.isShowingHintText} · " +
                "açıklama=\"${node.contentDescription}\" · seçim=${node.textSelectionStart}..${node.textSelectionEnd} · " +
                "boş sayıldı=${current.isEmpty() && raw.isNotEmpty()}",
        ).apply()
        var start = node.textSelectionStart
        var end = node.textSelectionEnd
        if (start < 0 || start > current.length) start = current.length
        if (end < start || end > current.length) end = start
        val before = current.substring(0, start)
        val glue = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
        val piece = glue + spoken
        val next = before + piece + current.substring(end)

        // Chrome / WebAPK (Antigravity vb.) içindeki web editörlerinde
        // ACTION_SET_TEXT true dönse bile React/contenteditable metni almıyor;
        // doğrudan yapıştırma olayı (ACTION_PASTE) güvenilir çalışıyor.
        val isWebBrowser = pkg == "com.android.chrome" ||
            pkg.startsWith("com.chrome.") ||
            pkg.startsWith("org.chromium.")
        if (isWebBrowser) {
            ClipboardWatcher.suppressNext(piece)
            copy(piece)
            if (runCatching { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)) {
                return
            }
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, next)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            val caret = before.length + piece.length
            node.performAction(
                AccessibilityNodeInfo.ACTION_SET_SELECTION,
                Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, caret)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, caret)
                },
            )
            return
        }
        ClipboardWatcher.suppressNext(piece)
        copy(piece)
        if (!node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
            toast("Kutuya yazılamadı. Panoya kopyalandı.")
        }
    }

    /** Odaktaki düzenlenebilir kutuyu bulur; web pencerelerinde tüm uygulama pencerelerine de bakar. */
    private fun findEditableFocus(): AccessibilityNodeInfo? {
        runCatching { service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
            .getOrNull()
            ?.takeIf { it.isEditable }
            ?.let { return it }
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { runCatching { it.root }.getOrNull() }
        for (r in roots) {
            val f = runCatching { r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            if (f != null && f.isEditable) return f
        }
        return null
    }

    /**
     * WhatsApp boş kutuda "Mesaj" yazısını ne ipucu olarak işaretliyor ne de
     * hintText'te veriyor; kutunun metni gibi geliyor ve "Mesaj Deneme bir
     * iki" çıkıyordu (kullanıcı 2026-12-02). Bilinen ipucu sözlerinden biriyse
     * ya da kutunun açıklamasıyla aynıysa ve imleç en baştaysa boş sayılıyor.
     */
    private fun looksLikeHint(node: AccessibilityNodeInfo, raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty() || text.length > 40 || '\n' in text) return false
        val low = text.lowercase(java.util.Locale.forLanguageTag("tr"))
        // Görünmez karakterler (sıfır genişlikli boşluk, yön işaretleri) ve
        // üç nokta eşleşmeyi bozmasın diye yalnız harf ve boşluk bırakılıyor.
        val bare = low.filter { it.isLetter() || it == ' ' }.trim()
        if (low in HINT_WORDS || bare in HINT_WORDS) return true
        // "Ara" yazılmış bir kelime de olabiliyor; imleç yazının sonundaysa ipucu değil.
        if (low in SEARCH_WORDS || bare in SEARCH_WORDS) return node.textSelectionStart != raw.length
        val caretAtStart = node.textSelectionStart <= 0 && node.textSelectionEnd <= 0
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        return caretAtStart && description.isNotEmpty() && description == text
    }

    private fun copy(text: String) {
        val clipboard = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Sesli yazma", text))
    }

    private fun apiKey(): String =
        service.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
            .getString(AI_KEY, null).orEmpty().trim()

    private fun elevenKey(): String =
        service.getSharedPreferences(AI_PREFS, Context.MODE_PRIVATE)
            .getString(ELEVEN_KEY, null).orEmpty().trim()

    private fun toast(text: String) {
        OverlayStyle.toast(service, text)
    }

    companion object {
        /** Kaydı süren örnek; bildirimdeki "Bitir" ona ulaşsın diye. */
        @Volatile
        private var active: java.lang.ref.WeakReference<VoiceTyping>? = null

        /**
         * Süren kaydı mikrofona dokunulmuş gibi bitirir. Kayıt yoksa false:
         * hizmet artık gereksiz, kendini kapatsın.
         */
        internal fun finishActive(): Boolean {
            val typing = active?.get() ?: return false
            typing.handler.post {
                if (typing.button?.state == MicButton.RECORDING) typing.stopAndTranscribe()
            }
            return true
        }

        const val PREFS = "merkez_sesli_yazma"
        private const val KEY_LAST_FIELD = "son_kutu"

        /** Son yazılan kutunun tanı satırı; Sorun giderme'de gösteriliyor. */
        fun lastField(context: Context): String =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_FIELD, "").orEmpty()
        const val KEY_ENABLED = "enabled"
        const val KEY_PREVIEW = "preview"
        const val KEY_COLOR = "color"
        const val KEY_SIZE = "size_dp"
        const val KEY_CLIPBOARD_BUTTON = "clipboard_button"

        const val MIN_SIZE_DP = 30f
        const val MAX_SIZE_DP = 52f
        const val DEFAULT_SIZE_DP = 40f

        fun buttonSizeDp(prefs: android.content.SharedPreferences): Float =
            prefs.getFloat(KEY_SIZE, DEFAULT_SIZE_DP).coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

        /**
         * Düğme renkleri. İlki eski koyu gri; turuncu, sohbet uygulamalarının
         * gönder düğmesine uysun diye istendi.
         */
        val COLORS = listOf(
            0xFF2B2F36.toInt(),
            0xFFC96442.toInt(),
            0xFF2F6FD6.toInt(),
            0xFF2E9E6A.toInt(),
            0xFF7A5AC8.toInt(),
            0xFF111111.toInt(),
        )

        fun buttonColor(prefs: android.content.SharedPreferences): Int =
            prefs.getInt(KEY_COLOR, COLORS.first())
        private const val KEY_RIGHT = "right_dp"
        private const val KEY_UP = "up_dp"
        private const val KEY_CLIP_RIGHT = "clip_right_dp"
        private const val KEY_CLIP_UP = "clip_up_dp"

        // Anahtar, yapay zekâ ayarlarının durduğu dosyadan okunuyor; bu
        // modül o modüle bağlı değil, anahtarı ikinci bir yere yazmamak için.
        private const val AI_PREFS = "merkez_yapay_zeka"
        private const val AI_KEY = "openai_key"
        private const val ELEVEN_KEY = "elevenlabs_key"

        /** ElevenLabs'in son denemede neden çalışmadığı; çalışınca siliniyor. */
        const val KEY_ENGINE_ERROR = "engine_error"

        // Whisper'dan iyi: Türkçe noktalamayı ve karışık dilleri daha doğru
        // yazıyor. Önceki `gpt-4o-transcribe` 26 Şubat 2027'de kapanıyor;
        // yerine geçen bu, dakikası da daha ucuz.
        private const val MODEL = "gpt-transcribe"

        /** Önizlemeden ipucuna giden en fazla harf; uzun kayıtta istek şişmesin. */
        private const val HINT_CHARS = 600
        private const val OLD_MODEL = "gpt-4o-transcribe"

        private const val DEFAULT_RIGHT_DP = 8f
        private const val DEFAULT_UP_DP = 6f
        private const val DRAG_DP = 10f
        // Boş kutularda metin gibi gelen ipucu sözleri (WhatsApp, Telegram, SMS, arama kutuları).
        private val HINT_WORDS = setOf(
            "mesaj", "mesaj yazın", "mesaj yaz", "bir mesaj yazın", "mesaj yazın…", "metin mesajı",
            "message", "type a message", "text message",
        )
        private val SEARCH_WORDS = setOf("ara", "ara…", "search", "search…")

        /** Tanı satırına kutunun yazısı: ipucu olabilecek kısa söz aynen, kullanıcının yazdığı yalnız boyuyla. */
        internal fun fieldForLog(raw: String): String =
            if (raw.length <= 40 && '\n' !in raw) "\"$raw\"" else "<${raw.length} harf>"

        private const val NUMERIC_CACHE_MS = 4_000L
        private const val SETTLE_MS = 150L
        private const val SETTLE_CHECK_MS = 120L
        private const val STABLE_CHECKS = 2
        private const val MAX_CHECKS = 12
        private const val APPEAR_FADE_MS = 1_000L
        private const val DISAPPEAR_FADE_MS = 150L
        private const val LONG_MS = 600L
        private const val MIN_MS = 500L

        /** Sunucu 25 MB alıyor; bu ses biçiminde dokuz dakika. */
        private const val MAX_RECORD_MS = 8 * 60_000L
        private const val RETRY_MS = 1_500L

        /** Bunun altındaki en yüksek ses seviyesi "hiç ses yok" sayılıyor. */
        private const val SILENCE = 200

        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }
    }
}

/** Yuvarlak mikrofon düğmesi: boşta koyu, kayıtta kırmızı, çeviride dönen halka. */
internal class MicButton(context: Context, private val idle: Int) : View(context) {

    var state = IDLE
        set(value) {
            field = value
            level = 0f
            describe()
            invalidate()
        }

    /** Kayıt sürerken erişilebilirlikteki "İptal" eylemi; uzun basışın karşılığı. */
    var onCancelAction: (() -> Unit)? = null

    private var cancelActionId: Int? = null

    init {
        contentDescription = "Sesli yazma"
        isClickable = true
        isFocusable = true
        describe()
    }

    /** TalkBack durumu ve eylemleri söylesin: düğme yalnız çizimden ibaretti. */
    private fun describe() {
        ViewCompat.setStateDescription(
            this,
            when (state) {
                RECORDING -> "Dinliyor"
                BUSY -> "Yazıya çevriliyor"
                else -> "Hazır"
            },
        )
        ViewCompat.replaceAccessibilityAction(
            this,
            AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
            if (state == RECORDING) "Bitir" else "Başlat",
            null,
        )
        cancelActionId?.let { ViewCompat.removeAccessibilityAction(this, it) }
        cancelActionId = if (state == RECORDING) {
            ViewCompat.addAccessibilityAction(this, "İptal") { _, _ ->
                onCancelAction?.invoke()
                true
            }
        } else {
            null
        }
    }

    /** Kayıttaki ses seviyesi, 0–1; düğmenin etrafındaki halka büyüyor. */
    var level = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OverlayStyle.Fixed.ON_FILL
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2f * d
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = OverlayStyle.Fixed.ON_FILL }
    private val arc = RectF()

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        // Düğme boyutu ayardan küçültülüp büyütülebiliyor; çizim 48dp'ye göre
        // orantılı ölçekleniyor ki küçük düğmede simge taşmasın.
        val u = width / 48f
        val r = width / 2f - 2f * u
        ink.strokeWidth = 2f * u
        disc.color = when (state) {
            // Kayıt kırmızısı uygulamanın tek "durdur" rengi (DESIGN §5 Fixed.DANGER).
            RECORDING -> OverlayStyle.Fixed.DANGER
            else -> Color.argb(235, Color.red(idle), Color.green(idle), Color.blue(idle))
        }
        // Kayıtta sesle büyüyen dış halka: konuşmanın duyulduğu görülsün.
        if (state == RECORDING && level > 0f) {
            disc.alpha = 90
            canvas.drawCircle(cx, cy, r * (0.8f + 0.2f * level) + 2f * u * level, disc)
            disc.alpha = 255
        }
        canvas.drawCircle(cx, cy, r * 0.88f, disc)

        if (state == BUSY) {
            val now = SystemClock.uptimeMillis()
            val sweep = (now % 900L) / 900f * 360f
            arc.set(cx - r * 0.45f, cy - r * 0.45f, cx + r * 0.45f, cy + r * 0.45f)
            canvas.drawArc(arc, sweep, 270f, false, ink)
            postInvalidateOnAnimation()
            return
        }
        if (state == RECORDING) {
            // Durdurmak için kare: "bas, bitsin" diye okunuyor.
            val s = 5.5f * u
            arc.set(cx - s, cy - s, cx + s, cy + s)
            canvas.drawRoundRect(arc, 2f * u, 2f * u, solid)
            return
        }
        // Mikrofon: kapsül, altında kucaklayan yay ve sap.
        val w = 3.2f * u
        arc.set(cx - w, cy - 8f * u, cx + w, cy + 2f * u)
        canvas.drawRoundRect(arc, w, w, solid)
        arc.set(cx - 6f * u, cy - 5f * u, cx + 6f * u, cy + 5f * u)
        canvas.drawArc(arc, 0f, 180f, false, ink)
        canvas.drawLine(cx, cy + 5f * u, cx, cy + 8.5f * u, ink)
    }

    companion object {
        const val IDLE = 0
        const val RECORDING = 1
        const val BUSY = 2
    }
}

/**
 * Klavyenin üstünde mikrofondan bağımsız süzülen yuvarlak Pano düğmesi.
 * Aynı renk ve boyutta, ortasında ölçeklenen pano simgesiyle.
 */
internal class ClipButton(context: Context, private val idle: Int) : View(context) {

    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OverlayStyle.Fixed.ON_FILL
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val box = RectF()

    init {
        contentDescription = "Pano"
        isClickable = true
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val u = width / 48f
        val r = width / 2f - 2f * u
        disc.color = Color.argb(235, Color.red(idle), Color.green(idle), Color.blue(idle))
        canvas.drawCircle(cx, cy, r * 0.88f, disc)

        ink.strokeWidth = 1.9f * u
        // Pano gövdesi
        box.set(cx - 6.5f * u, cy - 6.5f * u, cx + 6.5f * u, cy + 8.5f * u)
        canvas.drawRoundRect(box, 2f * u, 2f * u, ink)
        // Üstteki klips
        box.set(cx - 3f * u, cy - 9f * u, cx + 3f * u, cy - 5f * u)
        canvas.drawRoundRect(box, 1.2f * u, 1.2f * u, ink)
        // İçeride iki kısa satır çizgisi
        canvas.drawLine(cx - 3.2f * u, cy - 0.5f * u, cx + 3.2f * u, cy - 0.5f * u, ink)
        canvas.drawLine(cx - 3.2f * u, cy + 3.5f * u, cx + 1.8f * u, cy + 3.5f * u, ink)
    }
}

/**
 * Konuşurken anlaşılan yazının göründüğü balon, mikrofonun hemen üstünde.
 *
 * Yalnız gösterim: dokunuş almıyor, arkadaki uygulamaya geçiyor. Uzun
 * konuşmada son birkaç satır görünüyor; baş tarafı zaten söylenmiş oluyor.
 */
internal class PreviewBubble(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = service.resources.displayMetrics.density
    private var view: android.widget.LinearLayout? = null
    private var scroll: android.widget.ScrollView? = null
    private var label: android.widget.TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var anchor = Rect()

    fun show(text: String, at: Rect) {
        anchor = at
        val shown = view ?: create() ?: return
        label?.text = text.ifBlank { "Dinliyor…" }
        label?.alpha = if (text.isBlank()) 0.7f else 1f
        place(shown)
        // Konuştukça metin film şeridi gibi yukarı kaysın; en son söylenen hep altta görünsün.
        scroll?.post {
            val s = scroll ?: return@post
            val l = label ?: return@post
            s.scrollTo(0, (l.height - s.height).coerceAtLeast(0))
        }
    }

    fun busy() {
        val shown = view ?: return
        val current = label?.text?.toString()?.takeIf { it != "Dinliyor…" }.orEmpty()
        label?.text = if (current.isBlank()) "Yazıya çevriliyor…" else current
        label?.alpha = 0.7f
        place(shown)
    }

    fun hide() {
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        scroll = null
        label = null
        params = null
    }

    private fun create(): android.widget.LinearLayout? {
        // HUD: her temada koyu, altındaki uygulamanın üstünde okunur kalsın.
        val p = OverlayStyle.palette(service, hud = true)
        val text = OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY, maxLines = Int.MAX_VALUE).apply {
            ellipsize = null
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val maxH = (MAX_TEXT_HEIGHT_DP * density).toInt()
        val scroller = object : android.widget.ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(text)
        }
        val box = android.widget.LinearLayout(service).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val padH = OverlayStyle.dp(service, OverlayStyle.Space.SM)
            val padV = OverlayStyle.dp(service, 10)
            setPadding(padH, padV, padH, padV)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = OverlayStyle.dp(service, p.bubbleRadius).toFloat()
                setColor(p.surface)
                setStroke(maxOf(1, OverlayStyle.dp(service, 1)), p.stroke)
            }
            addView(scroller)
        }
        val lp = WindowManager.LayoutParams(
            (WIDTH_DP * density).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        return runCatching {
            windowManager.addView(box, lp)
            view = box
            scroll = scroller
            QuickCursorService.raise()
            label = text
            box
        }.getOrNull()?.also { params = lp }
    }

    /** Balonun alt kenarı mikrofonun üstünde, sağ kenarı mikrofonla hizalı. */
    private fun place(shown: View) {
        val lp = params ?: return
        val width = lp.width
        shown.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val screen = service.resources.displayMetrics.widthPixels
        lp.x = (anchor.right - width).coerceIn(0, (screen - width).coerceAtLeast(0))
        lp.y = (anchor.top - shown.measuredHeight - (8 * density).toInt()).coerceAtLeast(0)
        runCatching { windowManager.updateViewLayout(shown, lp) }
    }

    private companion object {
        const val WIDTH_DP = 280f
        const val MAX_TEXT_HEIGHT_DP = 104f
    }
}

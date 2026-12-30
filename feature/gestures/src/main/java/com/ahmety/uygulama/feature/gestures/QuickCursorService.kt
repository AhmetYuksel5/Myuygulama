package com.ahmety.uygulama.feature.gestures

import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import android.os.Build
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.roundToInt

/**
 * Quick Cursor muadili: tek elle ulaşılamayan yerlere basmak için sanal imleç.
 *
 * Dipteki çubuğa parmağını basınca, imleç çubuğun biraz **üstünde** belirir
 * (böylece başparmağın altında kalmaz). Parmağını gezdirdikçe imleç
 * **trackpad gibi görece** hareket eder (küçük parmak hareketi, hassasiyet
 * kadar büyük imleç hareketi). Parmağını kaldırınca imlecin durduğu yere
 * gerçek bir dokunma gönderilir (`dispatchGesture`).
 *
 * Çubuğun eni, kalınlığı ve yeri ayarlanabilir; uzun basıp sürükleyerek
 * taşınır. Kullanılmadığında sönükleşir, dokununca geri gelir.
 *
 * Ekran yatayken çubuk hiç kurulmuyor: telefon yana çevrildiğinde yapılan
 * iş video izlemek oluyor ve tek elle uzağa uzanma derdi ortadan kalkıyor;
 * geriye görüntünün dibinde duran bir kutucuk kalıyordu. Dikey dönünce
 * kendiliğinden geri geliyor. Kilit ekranında da aynısı: kilitliyken
 * imleçle dokunulacak bir şey yok.
 */
class QuickCursorService : EdgeGestureService() {

    private var windowManager: WindowManager? = null
    private var handle: View? = null
    // Tür CursorView: imleç artık yalnız taşınan bir kutu değil, kuyruğunu
    // kendi çizen bir görünüm; View olarak tutulunca moveTo/reset görünmüyor.
    private var cursor: CursorView? = null
    private var handleParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var settings: QuickCursorSettings

    // Kilit ekranında çubuk görünmesin; durum değişince katman baştan kurulur.
    private val lock = LockWatcher(this) { handler.post { rebuild() } }

    // Kısayol çubuğu: tutamağa çift dokununca açılıyor. Gecikmeli, çünkü
    // alanlar servisin bağlamı bağlanmadan önce kuruluyor.
    private val shortcuts by lazy { ShortcutPanel(this) }
    private val voice by lazy { VoiceTyping(this) }

    /** Son hareketsiz dokunuşun anı; ikincisi yeterince hızlı gelirse çift. */
    private var lastHandleTap = 0L

    private var screenW = 0
    private var screenH = 0

    // Sürüş durumu
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var cursorX = 0f
    private var cursorY = 0f
    private var moving = false
    private var draggingHandle = false

    // Taşınan çubuğun yeri kesirli tutuluyor: pencere tam piksel istiyor ve her olayda kesri
    // atmak yavaş sürüklemede çubuğu parmaktan ayırıyordu.
    private var dragX = 0f
    private var dragY = 0f

    // İmlecin o an hangi üst köşe bölgesinde olduğu; 0 = hiçbiri.
    private var zone = CursorView.ZONE_NONE
    private var longPressFired = false

    /** Bu dokunuşta imleç çıkacak mı; kapalıyken yüzen buton yalnız taşıma ve çift dokunuşa bakıyor. */
    private var cursorOn = true
    // Perde bölgeye girer girmez açıldıysa bu dokunuşun geri kalanı yutulur;
    // yoksa bırakınca imlecin altına bir de dokunma giderdi.
    private var consumed = false
    private val longPress = Runnable {
        longPressFired = true
        draggingHandle = true
        handleParams?.let {
            dragX = it.x.toFloat()
            dragY = it.y.toFloat()
        }
        moving = false
        hideCursor()
        GestureFeedback.vibrateOnce(this@QuickCursorService, 25L)
    }

    // Kullanılmayınca topu sönükleştiren zamanlayıcı.
    private val fadeOut = Runnable { fadeHandle(idle = true) }

    /**
     * Konum değişikliğinde katmanı baştan kurmuyoruz — top gözle görülür
     * şekilde silinip yeniden çiziliyordu. Bunun yerine pencereyi yerinde
     * taşıyoruz. Böylece hem topu sürükleyip bıraktığımızda titreme olmuyor,
     * hem de ayar ekranından girilen değer anında uygulanıyor.
     */
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            // Konum ve saydamlık pencereyi yerinde değiştiriyor; birer birer
            // giden bir ayarda her adımda katmanı kurup yıkmak hem göz
            // kırpıyor hem gereksiz.
            "bottom_offset", "center_offset" -> handler.post { applyHandlePosition() }
            "opacity" -> handler.post { applyHandleOpacity() }
            // Kısayol listesi katmanı ilgilendirmiyor; panel açılırken
            // zaten yeniden okunuyor.
            // Kısayol yeri, simge boyutu ve aralığı da öyle: panelde simge
            // bırakılınca yer yazılıyor ve katman baştan kurulunca açık panel
            // kapanıyordu (kullanıcı 2026-12-14: "bir şey gözüküp gidiyor").
            ShortcutStore.KEY, ShortcutStore.KEY_SPOTS, ShortcutStore.KEY_ICON, ShortcutStore.KEY_GAP -> Unit
            else -> handler.post { rebuild() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Çökerse sebebi kalsın; bağlandığı da bekçiye bildiriliyor.
        AccessibilityGuard.recordCrashes(this)
        AccessibilityGuard.onServiceConnected(this)
        settings = QuickCursorSettings(this)
        settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        lock.start()
        rebuild()
        instance = java.lang.ref.WeakReference(this)
        // Alarmlar uygulama durdurulunca siliniyor; servis her bağlandığında yeniden kuruluyor.
        runCatching { AgentScheduler.rearmAll(this) }
    }

    /**
     * Dönüşte katman baştan kuruluyor: yatayda kaldırmak, dikeyde geri
     * getirmek ve ekran ölçülerini tazelemek aynı işin parçaları.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::settings.isInitialized) handler.post { rebuild() }
    }

    /**
     * Pencere değişimleri bir nabız olarak kullanılıyor.
     *
     * Çubuk, olmaması gereken bir anda kaybolduysa (bir yayın kaçtı, kilit
     * durumu yanlış okundu) ekranda bir şey değişir değişmez geri geliyor.
     * Kurulmaması gereken durumlarda [rebuild] zaten ilk satırlarda çıkıyor,
     * o yüzden bu kontrol ucuz.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Uygulama sırası üst sınıfta kaydediliyor; burada bir daha
        // kaydetmek her pencere değişiminde aynı işi iki kez yapıyordu.
        super.onAccessibilityEvent(event)
        voice.onEvent(event)
        // Paneldeki widget'tan açılan uygulama panelin altında kalmasın.
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            shortcuts.onWindowChanged(event.packageName?.toString(), event.className)
        }
        if (!::settings.isInitialized) return
        if (handle == null && settings.enabled && !SystemUi.covering) rebuild()
    }

    override fun onSystemUiChanged(covering: Boolean) {
        super.onSystemUiChanged(covering)
        if (!::settings.isInitialized) return
        if (covering) removeViews() else handler.post { rebuild() }
    }

    override fun onInterrupt() = Unit

    private fun raiseSelf() {
        // Önce şeritler, sonra imleç: imleç en üstte kalsın.
        raiseEdges()
        handler.post { if (::settings.isInitialized) rebuild(wake = false) }
    }

    override fun onDestroy() {
        instance = null
        // Bağlanma tamamlanmadan servis öldürülebilir; lateinit'e körlemesine
        // dokunmak süreci çökertir.
        if (::settings.isInitialized) {
            settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        }
        lock.stop()
        shortcuts.hide()
        voice.release()
        ScreenAgent.stop(this)
        handler.removeCallbacksAndMessages(null)
        removeViews()
        super.onDestroy()
    }

    /**
     * [wake] false: katman yalnız başka bir pencerenin üstüne alınıyor, çubuğun parlaklığı
     * değişmesin. Her klavye ve kart açılışında çubuk üç saniye parlıyordu.
     */
    private fun rebuild(wake: Boolean = true) {
        val before = handle?.alpha
        removeViews()
        if (!settings.enabled) return
        // Ekran görüntüsü önizlemesi açıkken imleç yok: önizlemeye dokunulabilsin.
        if (SystemUi.covering) return
        // Yatay ekranda imleç yok: bkz. sınıf açıklaması.
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) return
        // Kilit ekranında da yok: orada dokunacak bir şey yok.
        if (lock.locked) {
            shortcuts.hide()
            return
        }
        val manager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = manager

        val metrics = resources.displayMetrics
        screenW = metrics.widthPixels
        // Çubuk gezinme tuşlarının hizasına da inebilsin (kullanıcı 2026-12-14): pencere
        // sistem çubuklarına sığdırılmıyor, yükseklik de gezinme çubuğu dahil tam ekran.
        screenH = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.currentWindowMetrics.bounds.height()
        } else {
            metrics.heightPixels
        }
        val density = metrics.density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !settings.navLevelMigrated) {
            // Eski yükseklik gezinme çubuğunun üstünden ölçülüyordu; çubuk yerinden oynamasın.
            settings.bottomOffsetDp += (OverlayStyle.navBarHeight(this) / density).toInt()
            settings.navLevelMigrated = true
        }
        val barW = (settings.handleWidthDp * density).toInt()
        val barH = (settings.handleHeightDp * density).toInt()

        val handleView = HandleView(this, HandleStyles.ALL[settings.handleStyle])
        // Kurulurken dokunulmuş gibi görünsün; üç saniye sonra ayarın
        // kendi değerine iniyor.
        handleView.alpha = if (wake) wakeAlpha() else (before ?: restAlpha())
        handleView.setOnTouchListener { _, event -> onHandleTouch(event, density) }
        val hParams = WindowManager.LayoutParams(
            barW,
            barH,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Çubuk dipte ve yatayda ortalı; x merkeze göre kayma.
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
            // Ayarda çok büyük bir değer kalmışsa çubuk ekran dışında doğar
            // ve kullanıcı onu bir daha bulamaz; ekrana kırpıyoruz.
            x = (settings.centerOffsetDp * density).toInt()
                .coerceIn(-maxSideShift(barW), maxSideShift(barW))
            y = (settings.bottomOffsetDp * density).toInt()
                .coerceIn(0, (screenH - barH).coerceAtLeast(0))
        }

        // İmleç penceresi tam ekran: kuyruk halkanın dışına taşıyor ve
        // hareket pencereyi taşımak yerine yeniden çizmekten ibaret.
        val cursorView = CursorView(this, settings.izRengi, settings.marker)
        val cParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // İmleç penceresi hiçbir dokunmayı emmemeli: enjekte ettiğimiz
            // dokunma bu katmana takılırsa tıklama hiç gerçekleşmez.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // İmleç gezinme çubuğunun üstünde de dolaşıp dokunabiliyor; pencere orada bitince
            // görünmez oluyordu.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
        }
        cursorView.visibility = View.GONE

        runCatching {
            manager.addView(cursorView, cParams)
            manager.addView(handleView, hParams)
            handle = handleView
            cursor = cursorView
            handleParams = hParams
        }
        // Baştan da bir süre sonra sönükleşsin; dokununca geri gelir.
        if (handleView.alpha > restAlpha()) scheduleFade()
    }

    private fun onHandleTouch(event: MotionEvent, density: Float): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                wakeHandle()
                downX = event.rawX
                downY = event.rawY
                lastX = event.rawX
                lastY = event.rawY
                moving = false
                draggingHandle = false
                longPressFired = false
                consumed = false
                cursorOn = FeatureSwitch.CURSOR.isOn(this)
                handler.postDelayed(longPress, LONG_PRESS_MS)
                // Başlangıç yeri ayardan (kullanıcı 2026-12-09): seçilen yükseklik
                // ve yataydaki yer (sağ elle kullanan sağdan başlatabiliyor) ya da
                // (varsayılan) topun biraz ÜSTÜ, başparmağın altında kalmasın diye.
                if (settings.fixedStart) {
                    cursorX = screenW * settings.startXPercent / 100f
                    cursorY = screenH * settings.startHeightPercent / 100f
                } else {
                    cursorX = event.rawX.coerceIn(0f, screenW.toFloat())
                    cursorY = (event.rawY - SPAWN_ABOVE_DP * density).coerceIn(0f, screenH.toFloat())
                }
                showCursor()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastX
                val dy = event.rawY - lastY
                lastX = event.rawX
                lastY = event.rawY

                if (draggingHandle) {
                    moveHandle(dx, dy)
                    return true
                }
                if (consumed) return true

                // Eşik, kare-başına değil BASTIĞIN NOKTAYA göre ölçülmeli:
                // yavaş ve dikkatli hareket ettiğinde her karedeki delta küçük
                // kalıyordu, imleç hiç kıpırdamıyor ve top taşımaya geçiyordu.
                val movedFromDown = kotlin.math.hypot(
                    (event.rawX - downX).toDouble(),
                    (event.rawY - downY).toDouble(),
                )
                if (!moving && movedFromDown > SLOP_DP * density) {
                    moving = true
                    handler.removeCallbacks(longPress) // artık taşıma değil, imleç sürüşü
                    showCursor()
                }
                if (moving && cursorOn) {
                    val s = settings.sensitivity
                    cursorX = (cursorX + dx * s).coerceIn(0f, screenW.toFloat())
                    // Tepede ekranın biraz dışına taşabiliyor: perde ancak
                    // imleç kenara dayanıp biraz daha itilince açılıyor,
                    // tepeye değmek tek başına yetmiyor.
                    cursorY = (cursorY + dy * s)
                        .coerceIn(-OVERSHOOT_DP * density, screenH.toFloat())
                    updateCursor()
                    updateZone(density)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                if (draggingHandle) {
                    persistHandlePosition(density)
                    draggingHandle = false
                    scheduleFade()
                    return true
                }
                hideCursor()
                if (consumed) {
                    consumed = false
                    moving = false
                    scheduleFade()
                    return true
                }
                // Üst köşede bırakmak dokunmak değil: solda bildirimler,
                // sağda hızlı ayarlar açılıyor. Oraya kadar gidip oraya
                // basmak zaten istenen şey değil — perde zaten orayı
                // kapatıyor.
                val leaving = zone
                setZone(CursorView.ZONE_NONE)
                when {
                    leaving == CursorView.ZONE_LEFT -> shade(GLOBAL_ACTION_NOTIFICATIONS)
                    leaving == CursorView.ZONE_RIGHT -> shade(GLOBAL_ACTION_QUICK_SETTINGS)
                    moving -> if (cursorOn) tapAt(cursorX, cursorY)
                    else -> countTap(event.eventTime)
                }
                moving = false
                scheduleFade()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPress)
                hideCursor()
                setZone(CursorView.ZONE_NONE)
                moving = false
                draggingHandle = false
                scheduleFade()
                return true
            }
        }
        return true
    }

    /**
     * İmleç üst köşelerden birine girdi mi.
     *
     * Quick Cursor'da imleci bildirim çubuğuna götürmek perdeyi açıyordu;
     * burada ekranın üst şeridi ikiye bölündü: sol yarı bildirimler, sağ
     * yarı hızlı ayarlar. Tek elle en zor ulaşılan yer orası olduğu için
     * en çok işe yarayan kısayol da bu.
     */
    private fun updateZone(density: Float) {
        if (!settings.edgeActions) return
        val top = cursorY <= -OVERSHOOT_DP * density + 0.5f
        val next = when {
            !top -> CursorView.ZONE_NONE
            cursorX < screenW / 2f -> CursorView.ZONE_LEFT
            else -> CursorView.ZONE_RIGHT
        }
        if (next != zone) {
            setZone(next)
            // Bölgeye girerken kısa bir titreşim: parmağın altında
            // olmadığı için göz oraya bakmıyor olabilir.
            if (next != CursorView.ZONE_NONE) GestureFeedback.vibrateOnce(this, 18L)
            if (next != CursorView.ZONE_NONE && !settings.edgeOnRelease) {
                consumed = true
                hideCursor()
                setZone(CursorView.ZONE_NONE)
                shade(
                    if (next == CursorView.ZONE_LEFT) GLOBAL_ACTION_NOTIFICATIONS
                    else GLOBAL_ACTION_QUICK_SETTINGS,
                )
            }
        }
    }

    private fun setZone(next: Int) {
        zone = next
        cursor?.setZone(next)
    }

    /**
     * Perdeyi açar.
     *
     * Parmak daha yeni kalktı; dokunma enjekte ederken olduğu gibi burada
     * da kısa bir gecikme gerekiyor, yoksa açılan perde aynı karede gelen
     * olaylarla kapanabiliyor.
     */
    private fun shade(action: Int) {
        handler.postDelayed({
            val ok = runCatching { performGlobalAction(action) }.getOrDefault(false)
            GestureFeedback.vibrateOnce(this, if (ok) 15L else 8L)
        }, TAP_DELAY_MS)
    }

    /**
     * Hareketsiz dokunuşları sayar: ikincisi yeterince hızlı gelirse
     * kısayol çubuğu açılıyor.
     *
     * Tek dokunuşun bir karşılığı yok — parmağını basıp çekmek imleci
     * doğurup kapatmaktan ibaret — o yüzden birinciyi bekletmeye gerek
     * kalmıyor, çift dokunuş anında çalışıyor.
     */
    private fun countTap(now: Long) {
        if (now - lastHandleTap in 1..DOUBLE_TAP_MS) {
            lastHandleTap = 0L
            GestureFeedback.vibrateOnce(this, 20L)
            shortcuts.toggle()
        } else {
            lastHandleTap = now
        }
    }

    private fun showCursor() {
        if (!cursorOn) return
        cursor?.let { view ->
            view.reset(cursorX, cursorY)
            view.visibility = View.VISIBLE
        }
    }

    private fun hideCursor() {
        cursor?.visibility = View.GONE
    }

    private fun updateCursor() {
        // Ekranın dışına taşan kısım çizilmiyor; imleç kenarda bekliyor.
        cursor?.moveTo(cursorX, cursorY.coerceAtLeast(0f))
    }

    /** Dokununca topu tam görünür yap ve sönükleşme sayacını durdur. */
    private fun wakeHandle() {
        handler.removeCallbacks(fadeOut)
        fadeHandle(idle = false)
    }

    private fun scheduleFade() {
        handler.removeCallbacks(fadeOut)
        handler.postDelayed(fadeOut, FADE_DELAY_MS)
    }

    private fun fadeHandle(idle: Boolean) {
        val view = handle ?: return
        val target = if (idle) restAlpha() else wakeAlpha()
        val duration = if (idle) FADE_OUT_MS else FADE_IN_MS
        runCatching { view.animate().alpha(target).setDuration(duration).start() }
    }

    /**
     * Parmak değmezken çubuğun görünürlüğü: doğrudan ayardaki değer.
     *
     * Ayarın anlamı bu — çubuğa günün yüzde doksan dokuzunda böyle
     * bakılıyor.
     */
    private fun restAlpha(): Float = settings.opacityPercent / 100f

    /**
     * Dokunulduğu andaki görünürlük: ayarın biraz üstü, tuttuğun şey
     * görünsün diye. Ayar sıfırsa dokununca da görünmüyor; sıfırı seçen
     * çubuğu hiç görmek istemiyor demektir.
     */
    private fun wakeAlpha(): Float {
        val rest = restAlpha()
        return if (rest <= 0f) 0f else (rest + WAKE_BOOST).coerceAtMost(1f)
    }

    /** Saydamlık ayarını katmanı yeniden kurmadan uygular. */
    private fun applyHandleOpacity() {
        val view = handle ?: return
        runCatching { view.animate().cancel() }
        view.alpha = wakeAlpha()
        scheduleFade()
    }

    /** Ortalı çubuğun merkezden en çok ne kadar kayabileceği. */
    private fun maxSideShift(barWidth: Int): Int =
        ((screenW - barWidth) / 2).coerceAtLeast(0)

    /** Çubuğu hem dikeyde hem yatayda taşır. */
    private fun moveHandle(dx: Float, dy: Float) {
        val params = handleParams ?: return
        val view = handle ?: return
        // Ortalı olduğu için x sağa doğru artar, y yukarı doğru.
        val limit = maxSideShift(view.width).toFloat()
        dragX = (dragX + dx).coerceIn(-limit, limit)
        dragY = (dragY - dy).coerceIn(0f, (screenH - view.height).coerceAtLeast(0).toFloat())
        params.x = dragX.roundToInt()
        params.y = dragY.roundToInt()
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    /** Ayarlardaki konumu, katmanı yeniden kurmadan pencereye uygular. */
    private fun applyHandlePosition() {
        val params = handleParams ?: return
        val view = handle ?: return
        val density = resources.displayMetrics.density
        val limit = maxSideShift(view.width)
        params.x = (settings.centerOffsetDp * density).toInt().coerceIn(-limit, limit)
        params.y = (settings.bottomOffsetDp * density).toInt()
            .coerceIn(0, (screenH - view.height).coerceAtLeast(0))
        runCatching { windowManager?.updateViewLayout(view, params) }
        wakeHandle()
        scheduleFade()
    }

    private fun persistHandlePosition(density: Float) {
        val params = handleParams ?: return
        settings.bottomOffsetDp = (params.y / density).toInt()
        settings.centerOffsetDp = (params.x / density).toInt()
    }

    /**
     * İmlecin durduğu noktaya gerçek bir dokunma gönderir.
     *
     * Parmak daha yeni kalktığı için enjekte edilen dokunmayı aynı karede
     * göndermek girdi sisteminde düşürülüyordu; kısa bir gecikmeyle,
     * parmak tamamen bırakıldıktan sonra gönderiyoruz.
     */
    private fun tapAt(x: Float, y: Float) {
        val tx = x.coerceIn(0f, (screenW - 1).toFloat())
        val ty = y.coerceIn(0f, (screenH - 1).toFloat())
        handler.postDelayed({
            val path = Path().apply { moveTo(tx, ty) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val dispatched = runCatching {
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(description: GestureDescription?) {
                            GestureFeedback.vibrateOnce(this@QuickCursorService, 15L)
                        }
                    },
                    null,
                )
            }.getOrDefault(false)
            if (!dispatched) GestureFeedback.vibrateOnce(this@QuickCursorService, 8L)
        }, TAP_DELAY_MS)
    }

    private fun removeViews() {
        handle?.let { view -> runCatching { windowManager?.removeView(view) } }
        cursor?.let { view -> runCatching { windowManager?.removeView(view) } }
        handle = null
        cursor = null
    }

    companion object {
        private var instance: java.lang.ref.WeakReference<QuickCursorService>? = null

        /**
         * İmleci öteki katmanların üstüne alır. Aynı türdeki pencerelerde
         * sonra eklenen üstte kalıyor; sonradan açılan bir kart (ekrana sor)
         * imleci örtüyordu. Pencereler yeniden eklenince yine en üstteler.
         */
        internal fun raise() {
            instance?.get()?.raiseSelf()
        }

        /** Bağlı servis; zamanlanmış ajan görevi buna veriliyor. */
        internal fun current(): QuickCursorService? = instance?.get()

        /**
         * Hizmet bu süreçte gerçekten bağlı mı. Xiaomi'nin temizleyicisi
         * (OneKeyClean) süreci öldürünce Ayarlar'da anahtar açık kalıyor ama
         * sistem hizmeti yeniden bağlamıyor; yalnız ayara bakmak "her şey
         * yolunda" diyordu (kullanıcı 2026-12-04).
         */
        fun isRunning(): Boolean = instance?.get() != null

        /**
         * Başlatıcıda boş alana çift dokununca ekranı kilitler. Kilit yalnız
         * erişilebilirlik hizmetinin elinden yapılabiliyor (cihaz yöneticisi
         * istemeden); hizmet bağlı değilse ya da Android 9'dan eskiyse false.
         */
        /** Bildirimler, hızlı ayarlar, son uygulamalar gibi sistem işleri; servis kapalıysa false. */
        fun globalAction(action: Int): Boolean = instance?.get()?.performGlobalAction(action) == true

        fun lockScreen(): Boolean {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return false
            return instance?.get()?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
        }

        private const val LONG_PRESS_MS = 350L

        /** İki dokunuş arasındaki en uzun süre; sistemin varsayılanıyla aynı. */
        private const val DOUBLE_TAP_MS = 300L
        private const val SLOP_DP = 6f
        private const val TAP_DURATION_MS = 55L
        private const val TAP_DELAY_MS = 60L
        private const val SPAWN_ABOVE_DP = 130f

        /** Perdenin açılması için imlecin tepeden ne kadar dışarı itilmesi gerekiyor. */
        private const val OVERSHOOT_DP = 24f

        private const val FADE_DELAY_MS = 3_000L
        private const val FADE_OUT_MS = 450L
        private const val FADE_IN_MS = 140L

        /**
         * Dokunulduğunda ayarın üstüne eklenen görünürlük.
         *
         * Sabit bir "sönük" değer değil: eskiden öyleydi ve ayarın kendisini
         * anlamsızlaştırıyordu.
         */
        private const val WAKE_BOOST = 0.3f
    }
}

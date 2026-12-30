package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import com.ahmety.uygulama.core.designsystem.R as DsR

/**
 * "Bu ekrana sor": o an ekranda ne varsa yapay zekâya özetletmek,
 * açıklatmak, çevirtmek, cevap taslağı yazdırmak ya da içindeki randevuyu
 * takvime koymak.
 *
 * Ekrandaki yazı erişilebilirlik ağacından okunuyor; ucuz ve hızlı. Yazı
 * yok denecek kadar azsa (resim, Drive'daki PDF, video) ekranın görüntüsü
 * alınıp ona bakılıyor.
 *
 * Banka ve ödeme uygulamalarında hiç çalışmıyor: o ekranlardaki bilgi
 * yurt dışındaki bir sunucuya gitmemeli. Yazıdaki IBAN ve kart numaraları
 * da gönderilmeden önce siliniyor.
 */
internal object ScreenAsk {

    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var screen = ""
    private var image: String? = null
    private var answer: TextView? = null
    private var lastAnswer = ""

    /**
     * Kart açıkken sorulanlar ve cevapları. Her soru önceden tek başına
     * gidiyordu; "peki bunu nasıl yazayım" gibi bir devam sorusunda model
     * önceki cevabı bilmiyordu. Kart kapanınca sıfırlanıyor: yeni açılış
     * yeni ekran, yeni konu.
     */
    private val turns = mutableListOf<Pair<String, String>>()

    /**
     * Kart kapandığı an. Dışarıya yanlışlıkla dokununca kart kapanıp
     * konuşma gidiyordu (kullanıcı 2026-12-05); yarım saat içinde yeniden
     * açılınca son cevap ve önceki sorular yerinde duruyor.
     */
    private var closedAt = 0L

    /** Kartın açıldığı uygulama; Öğret konuşması ona göre saklanıyor. */
    private var currentPkg: String? = null

    /**
     * Süren Öğret sohbeti (kullanıcı 2026-12-19: "öğrete basıyorsun, birazdan devam etmek
     * için yine basıyorsun ama yeni sohbete geçiyor; 10 dakika içinde aynı konu devam
     * etmeli"). Kart kapanıp açılsa da son Öğret'ten 10 dakika geçmediyse ya da aynı
     * uygulamaya (makaleye) dönülmüşse Öğret aynı sohbete devam ediyor. Başlıktaki
     * "Yeni sohbet" bunu bırakıyor.
     */
    private class LearnSession(val pkg: String?, val turns: List<Pair<String, String>>, val at: Long)

    private var learnSession: LearnSession? = null

    /** Bu kartta Öğret sohbeti sürüyor: sonraki sorular da oturuma yazılıyor. */
    private var learnActive = false
    private var newChatButton: View? = null
    private const val LEARN_ANY_MS = 10 * 60 * 1000L
    private const val LEARN_SAME_APP_MS = 3 * 60 * 60 * 1000L

    private fun continuingLearn(): LearnSession? {
        val session = learnSession ?: return null
        val age = System.currentTimeMillis() - session.at
        val sameApp = session.pkg != null && session.pkg == currentPkg
        return session.takeIf { age < LEARN_ANY_MS || (sameApp && age < LEARN_SAME_APP_MS) }
    }

    /** Öğret sohbetini bırakır; kart boş konuşmayla devam ediyor. */
    private fun startNewChat() {
        learnSession = null
        learnActive = false
        turns.clear()
        lastAnswer = ""
        chatList?.removeAllViews()
        copyRow?.visibility = View.GONE
        detailChip?.visibility = View.GONE
        newChatButton?.visibility = View.GONE
        // Yoldaki cevap boş sohbete düşmesin; model değişince de eski soru yeniden sorulmasın.
        cancelRequest()
        endLoading()
        lastPrompt = null
        selectChip(-1)
        errorRow?.visibility = View.GONE
        openSection(Section.ANSWER)
    }

    /**
     * Ekran görüntüsü: kart hep üstte durduğu için görüntüye girmesin diye bir an gizleniyor,
     * görüntü alındıktan sonra geri geliyor (kullanıcı 2026-12-19). Telefonun kendi tuş
     * kombinasyonunu önceden bilmenin yolu yok; bu yalnız bizim hareket ve kısayolumuzdan.
     */
    fun takeScreenshot(service: AccessibilityService): Boolean {
        val shot = { runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }.getOrDefault(false) }
        if (listOfNotNull(root, bubble).none { it.visibility == View.VISIBLE }) return shot()
        val hide = hideCard()
        // Gizlenmenin ekrana yansıması bir kare sürüyor; sonra çekim, sonra geri.
        handler.postDelayed({
            shot()
            handler.postDelayed({ showCard(hide) }, 1_500L)
        }, 150L)
        return true
    }

    // ---- Görünürlük ve kilit ----

    /** Ekran görüntüsü için süren gizlemeler; hepsi bitmeden kart geri gelmiyor. */
    private val hides = HashSet<Any>()

    /** Telefon kilitli: katman kilit ekranının da üstünde çiziliyor, kart orada okunmasın. */
    private var locked = false
    private var lockWatcher: LockWatcher? = null

    private fun hideCard(): Any = Any().also {
        hides += it
        applyVisibility()
    }

    private fun showCard(hide: Any) {
        hides -= hide
        applyVisibility()
    }

    private fun applyVisibility() {
        val hidden = locked || hides.isNotEmpty()
        bubble?.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        root?.visibility = when {
            bubble != null -> View.GONE
            hidden -> View.INVISIBLE
            else -> View.VISIBLE
        }
    }

    private fun onLockChanged(service: AccessibilityService) {
        val watcher = lockWatcher ?: return
        // Ekran kapanınca kilit birkaç saniye gecikebiliyor; kart ekran kapalıyken de gizli
        // ki açılışta kilit ekranının üstünde bir an görünmesin.
        val screenOn = service.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        val now = watcher.locked || !screenOn
        if (now == locked) return
        locked = now
        if (now) root?.let { releaseFocus(it) }
        applyVisibility()
    }

    /** Kartı açan hizmet; kapanınca penceresi de gidiyor. */
    private var owner: AccessibilityService? = null

    /**
     * Hizmet kapanırken kartı bırakır. Sistem pencereyi kendisi kaldırıyor ama burada
     * açık sayılmaya devam ediyordu; "Ekrana sor" süreç yenilenene kadar açılmıyordu.
     */
    fun release(service: AccessibilityService) {
        if (owner !== service) return
        val views = listOfNotNull(root, bubble)
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        bubble = null
        clearParts()
        handler.removeCallbacksAndMessages(null)
        views.forEach { v -> runCatching { manager?.removeViewImmediate(v) } }
    }

    /** Kartın hizmeti hâlâ bağlı mı; bağlantısı kopan hizmet bilgisini veremiyor. */
    private fun ownerAlive(): Boolean = runCatching { owner?.serviceInfo != null }.getOrDefault(false)

    /** Açılış sürüyor: ekran okunurken yinelenen hareket ikinci kart açmasın. */
    private var openingAt = 0L

    fun open(service: AccessibilityService): Boolean {
        UpdatePing.kick(service)
        if (root != null && !ownerAlive()) owner?.let { release(it) }
        if (root != null) {
            // Hareket yapılabildiğine göre telefon kilitli değil; kilit yanlış okunduysa kart geri gelsin.
            locked = false
            // Açıkken hareket yinelenince kart kapanmıyor (yalnız ×); küçültülmüşse geri geliyor.
            if (bubble != null) restore(service) else applyVisibility()
            return true
        }
        if (!FeatureSwitch.ASK_SCREEN.isOn(service)) {
            OverlayStyle.toast(service, "Ekrana sor kapalı")
            return false
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (openingAt != 0L && now - openingAt < OPENING_MS) return true
        if (apiKey(service).isBlank() && claudeKey(service).isBlank()) {
            // Yol tarifi yerine kart: ne eksik, ve doğrudan oraya götüren düğme.
            showMissingKey(service)
            return false
        }
        if (sensitiveInFront(service)) {
            OverlayStyle.toast(service, "Banka ve ödeme uygulamalarında ekrana sor kapalı.")
            return false
        }
        openingAt = now
        val direct = extractSelectedText(service)
        // Seçim çoğu uygulamada (Chrome, sayfa yazıları) erişilebilirliğe
        // bildirilmiyor; o zaman seçim araç çubuğundaki "Kopyala"ya basıp
        // seçili metni panodan alıyoruz (kullanıcı 2026-12-11: "seçili metin
        // varsa çevir, açıkla yalnız ona").
        if (direct.isBlank() && copySelection(service) { copied -> begin(service, copied) }) return true
        begin(service, direct)
        return true
    }

    /** Seçili metin (boş olabilir) belli olduktan sonra kartı açar. */
    private fun begin(service: AccessibilityService, selection: String) {
        selectedText = mask(selection)
        selectionFresh = selectedText.isNotBlank()
        selectionAction = null
        currentPkg = foregroundPackage(service)
        screen = mask(screenText(service))
        image = null
        // Her açılışta taze ekran: eski konuşmalar geçmiş düğmesinde saklanıyor.
        lastAnswer = ""
        turns.clear()
        learnActive = false
        // En son seçilen model sonraki açılışta da geçerli (kullanıcı 2026-12-13).
        modelOverride = savedModel(service)
        lastPrompt = null
        // Seçili metin varsa yalnız o kısım gönderiliyor; ekran görüntüsü
        // eklenirse model ekranın geri kalanından da bahsedebiliyordu.
        if (selectedText.isNotBlank() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            show(service)
        } else {
            capture(service) { encoded ->
                image = encoded
                show(service)
            }
        }
    }

    /**
     * Ekranda metin seçim araç çubuğu açıksa "Kopyala"ya basar, panodaki
     * yazıyı [then]'e verir. Araç çubuğu yoksa false döner, hiçbir şey yapmaz.
     *
     * Araç çubuğunu "Kopyala" ile birlikte "Tümünü seç" ya da "Paylaş"
     * bulunan pencere olarak tanıyoruz: yalnız "Kopyala" yazan bir düğmeye
     * (ör. bir uygulamanın kendi menüsü) basılmasın. Seçim çubuğu küçük, ayrı bir
     * pencere: ekranı kaplayan pencerede "Paylaş" yetmiyor, çünkü cevabının altında
     * Kopyala ve Paylaş duran sohbet uygulamaları seçim çubuğu sanılıyordu.
     */
    private fun copySelection(service: AccessibilityService, then: (String) -> Unit): Boolean {
        val copy = selectionToolbarCopy(service) ?: return false
        val cm = service.getSystemService(android.content.ClipboardManager::class.java) ?: return false
        if (!copy.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
        // Pano yazısı arka plandaki uygulamaya kapalı; 1 piksellik odaklı
        // pencereyle okunuyor (Pano'nun yaptığı gibi).
        handler.postDelayed({
            readClipWithFocus(service, cm) { text -> then(text.orEmpty()) }
        }, 300L)
        return true
    }

    private fun selectionToolbarCopy(service: AccessibilityService): AccessibilityNodeInfo? {
        val copyWords = setOf("kopyala", "copy")
        val selectAll = setOf("tümünü seç", "select all")
        val share = setOf("paylaş", "share")
        val screenH = OverlayStyle.screenSize(service).second
        val deadline = android.os.SystemClock.uptimeMillis() + WALK_MS
        for (window in runCatching { service.windows }.getOrNull().orEmpty()) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == service.packageName) continue
            val bounds = android.graphics.Rect()
            window.getBoundsInScreen(bounds)
            val toolbarWords = if (bounds.height() > screenH / 3) selectAll else selectAll + share
            var copy: AccessibilityNodeInfo? = null
            var toolbar = false
            fun walk(node: AccessibilityNodeInfo?, depth: Int) {
                // Uzun sayfada her düğüm ayrı bir çağrı; süre dolunca eldekiyle yetiniliyor.
                if (node == null || depth > 25 || android.os.SystemClock.uptimeMillis() > deadline) return
                val label = (node.text ?: node.contentDescription)?.toString()?.trim()?.lowercase(Locale("tr"))
                if (label != null && node.isVisibleToUser) {
                    if (label in copyWords && copy == null) copy = clickable(node)
                    if (label in toolbarWords) toolbar = true
                }
                for (i in 0 until node.childCount) walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
            }
            walk(root, 0)
            if (copy != null && toolbar) return copy
        }
        return null
    }

    private fun clickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(4) {
            if (n?.isClickable == true) return n
            n = n?.parent
        }
        return null
    }

    private fun readClip(context: Context, cm: android.content.ClipboardManager): String? = runCatching {
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
    }.getOrNull()

    private fun readClipWithFocus(
        service: AccessibilityService,
        cm: android.content.ClipboardManager,
        then: (String?) -> Unit,
    ) {
        val wm = service.getSystemService(WindowManager::class.java)
        val view = View(service)
        var done = false
        fun finish() {
            if (done) return
            done = true
            val text = readClip(service, cm)
            runCatching { wm?.removeView(view) }
            then(text)
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            if (focused) clipHandler.postDelayed({ finish() }, 40L)
        }
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0f
        }
        if (wm == null || runCatching { wm.addView(view, params) }.isFailure) {
            finish()
            return
        }
        clipHandler.postDelayed({ finish() }, 700L)
    }

    /** Ayrı: kart kapanınca [handler] boşaltılıyor; odaklı pencere o sırada ortada kalmasın. */
    private val clipHandler = Handler(Looper.getMainLooper())

    /**
     * Ekrana sor açıkken geri. Kenar hareketinin geri eylemi buradan geçiyor;
     * sistemin geri tuşu ise kart odaktayken [onCardBack]'e geliyor. true: iş görüldü.
     */
    fun handleBack(service: AccessibilityService): Boolean {
        val view = root ?: return false
        // Küçültülmüşken geri arkadaki uygulamanın.
        if (bubble != null) return false
        // Kart geriyle kapanmıyor (yalnız ×): geri arkadaki uygulamanın.
        // Arkadaki uygulamada geri: kart odakta değilse geri zaten oraya gidiyor.
        if (!view.hasWindowFocus()) return false
        passBack(service, view)
        return true
    }

    private fun onCardBack(service: AccessibilityService) {
        val view = root ?: return
        // Geri arkadaki uygulamanın: kart yerinde kalıyor (yalnız × kapatıyor).
        passBack(service, view)
    }

    /** Odağı uygulamaya bırakıp geri tuşunu ona gönderir; kart açık kalır. */
    private fun passBack(service: AccessibilityService, view: View) {
        releaseFocus(view)
        backHandler.postDelayed({ service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }, 120L)
    }

    private val backHandler = Handler(Looper.getMainLooper())

    /** Kartın odağını bırakır: klavye kapanır, odak arkadaki uygulamaya döner. */
    private fun releaseFocus(view: View) {
        (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
        view.findFocus()?.clearFocus()
        val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        runCatching { (view.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.updateViewLayout(view, lp) }
    }

    /**
     * Kartın yazı kutusuyla iş bitince (klavye kapandı ya da başka yere dokunuldu) odak
     * uygulamaya dönüyor: kart odağı tuttukça arkadaki kutuya yazılamıyor, seçim çubuğu
     * çıkmıyordu.
     */
    private fun giveFocusBack() {
        val view = root ?: return
        val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
        if ((lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0) releaseFocus(view)
    }

    /** Kartın en çok boyu: elle ayarlanmışsa o, yoksa ekranın beşte ikisi. */
    private fun cardCap(service: AccessibilityService): Int {
        val screenH = service.resources.displayMetrics.heightPixels
        val saved = service.getSharedPreferences(SIZE_PREFS, Context.MODE_PRIVATE).getInt(KEY_CARD_CAP, 0)
        return if (saved > 0) saved.coerceIn(OverlayStyle.dp(service, 200), (screenH * 0.9f).toInt()) else (screenH * 0.4f).toInt()
    }

    /**
     * Alttaki çubuğu çekince kartın boyu değişiyor: aşağı çekince alt kenar aşağı iner,
     * yukarı itince kısalır. Kart alta yaslı (y alttan uzaklık), boy artarken y azalıyor.
     * Seçilen boy saklanıyor; sonraki açılışlarda da o.
     */
    private fun resizeHandler(
        service: AccessibilityService,
        manager: WindowManager,
        frame: View,
        params: WindowManager.LayoutParams,
    ): View.OnTouchListener {
        var startRawY = 0f
        var startCap = 0
        var startY = 0
        var moved = false
        val slop = android.view.ViewConfiguration.get(service).scaledTouchSlop
        return View.OnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    startRawY = e.rawY
                    startCap = cardView?.height?.takeIf { it > 0 } ?: cardCap(service)
                    startY = params.y
                    moved = false
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    // Cevap yokken uzayacak yer de yok: kart yerinden kayıyor, küçücük bir boy saklanıyordu.
                    if (answerPanel?.visibility != View.VISIBLE) return@OnTouchListener true
                    if (!moved) {
                        if (kotlin.math.abs(e.rawY - startRawY) < slop) return@OnTouchListener true
                        moved = true
                        startRawY = e.rawY
                        v.isActivated = true
                    }
                    val dy = (e.rawY - startRawY).toInt()
                    val screenH = service.resources.displayMetrics.heightPixels
                    val cap = (startCap + dy).coerceIn(OverlayStyle.dp(service, 200), (screenH * 0.9f).toInt())
                    service.getSharedPreferences(SIZE_PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_CARD_CAP, cap).apply()
                    if ((params.gravity and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) {
                        params.y = (startY - (cap - startCap)).coerceAtLeast(0)
                        runCatching { manager.updateViewLayout(frame, params) }
                    }
                    chatScroll?.requestLayout()
                    true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.isActivated = false
                    true
                }
                else -> true
            }
        }
    }

    /**
     * Ekranı yeniden okur. Eski seçim, ekran görüntüsü ve konuşma bırakılıyor: cevap şu anki
     * ekrana dair olsun. Ne yazı ne görüntü alınabildiyse eskisi kalıyor. [keepTurns]: kendi
     * yazdığı soru konuşmanın devamı. Önde banka varsa hiçbir şey okunmuyor, [again]
     * "Yeniden dene"ye bağlanıyor.
     */
    private fun rereadScreen(
        service: AccessibilityService,
        again: () -> Unit,
        keepLearn: Boolean = false,
        keepTurns: Boolean = false,
        hideMs: Long = 150L,
        then: () -> Unit,
    ) {
        if (blockedByBank(service, again)) return
        val token = requestId
        val fresh = mask(screenText(service))
        if (fresh.isNotBlank()) screen = fresh
        selectedText = ""
        if (!keepTurns) {
            turns.clear()
            if (!keepLearn) learnActive = false
        }
        // Öğret: süren sohbet geri geliyor; yeni anlatım öncekilerin devamı olsun, aynı
        // şeyler baştan anlatılmasın. Kart yeniden açıldıysa eski balonlar da görünüyor.
        if (keepLearn) {
            continuingLearn()?.let { session ->
                turns.addAll(session.turns)
                learnActive = true
                if ((chatList?.childCount ?: 0) == 0) {
                    session.turns.forEach { (question, reply) ->
                        addBubble(ScreenAskSettings.titleOf(question), mine = true)
                        addBubble(reply, mine = false)
                    }
                }
                newChatButton?.visibility = View.VISIBLE
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            then()
            return
        }
        // Ekran görüntüsü de yeniden: soru çoğu zaman resim (Kunduz'daki test sorusu gibi).
        // Önceden yalnız yazı tazeleniyor, görüntü siliniyordu; model soruyu hiç görmeyip
        // alakasız cevap veriyordu (kullanıcı 2026-12-18). Kart görüntüye girmesin diye bir an gizli.
        val hide = hideCard()
        handler.postDelayed({
            capture(service) { encoded ->
                showCard(hide)
                if (answer == null || token != requestId) return@capture
                // Görüntü alınırken bankaya geçilmiş olabilir: okunanlar gönderilmeden atılıyor.
                if (blockedByBank(service, again)) {
                    screen = ""
                    image = null
                    return@capture
                }
                // Yeni yazının yanında eski sayfanın görüntüsü (ya da tersi) gitmesin.
                if (encoded != null) screen = fresh
                if (encoded != null || fresh.isNotBlank()) image = encoded
                then()
            }
        }, hideMs)
    }

    /** Hazır düğme: önce bankaya bakılıyor, sonra ekran (varsa yalnız seçili yer) yeniden okunuyor. */
    private fun runAction(service: AccessibilityService, index: Int, action: ScreenAskSettings.Action) {
        if (answer == null) return
        selectChip(index)
        val again = { runAction(service, index, action) }
        if (blockedByBank(service, again)) return
        if (action.prompt == ScreenAskSettings.CALENDAR_MARKER) {
            addToCalendar(service)
            return
        }
        // Chrome'da seçim, kart açılırken "Kopyala"ya basılınca kapanıyor. Düğmeye basılınca seçim
        // yeniden bulunamıyor ve bütün sayfa çevriliyordu (kullanıcı 2026-12-20: "sadece vurgulu
        // alanın çevrilmesi"). Yeni bir seçim yoksa eldeki sürüyor; sayfa değiştiyse ya da aynı
        // düğmeye yine basıldıysa istenen bütün ekran.
        val kept = selectedText.takeIf {
            ScreenAskSettings.keepsSelection(
                selected = it.isNotBlank(),
                repeated = selectionAction == action,
                fresh = selectionFresh,
                samePage = { mask(screenText(service)) == screen },
            )
        }.orEmpty()
        cancelRequest()
        val token = requestId
        lastPrompt = null
        // Ekran okunurken de bekleme görünüyor ve düğmeler kapalı: ikinci dokunuş aynı
        // soruyu bir kez daha gönderiyordu.
        showLoading("Ekrana bakıyorum…")
        val run = {
            if (action.prompt == ScreenAskSettings.LEARN_MARKER) {
                ask(
                    service,
                    ScreenAskSettings.LEARN_TAG + ScreenAskSettings.learnPrompt(service) +
                        if (turns.isNotEmpty()) LEARN_CONTINUE else "",
                    label = action.label,
                    learn = true,
                )
            } else {
                ask(service, action.prompt, label = action.label)
            }
        }
        // Çevir, Öğret, Açıkla her basışta ekranı yeniden okuyor: kart açıkken arkada kaydırılan
        // yeni yazı çevrilsin, açılıştaki eski ekran değil (kullanıcı 2026-12-18). Görüntü
        // alınırken kart bir an gizleniyor, kendisi görüntüye girmesin (kullanıcı 2026-12-19).
        val keepLearn = action == ScreenAskSettings.Action.LEARN
        val fromScreen = { rereadScreen(service, again, keepLearn = keepLearn) { run() } }
        // Sayfada şu an seçili (vurgulu) yazı varsa yalnız o (kullanıcı 2026-12-20: "sadece
        // imleçle seçilmiş yeri çevirsin"). Önceden ekran yeniden okunurken seçim de
        // siliniyor, bütün sayfa çevriliyordu. Görüntü gönderilmiyor: model ekranın geri
        // kalanından söz etmesin.
        val withSelection = { text: String ->
            rereadScreen(service, again, keepLearn = keepLearn) {
                selectedText = mask(text)
                selectionAction = action
                image = null
                run()
            }
        }
        // Chrome seçimi erişilebilirliğe bildirmiyor: seçim çubuğundaki "Kopyala"ya
        // basılıp yazı panodan alınıyor. Çubuk, odak bizim kartta olunca gizleniyordu
        // (kullanıcı 2026-12-20: "imleçle seçili alanı çeviremedi"); önce odak bırakılıyor,
        // Chrome çubuğu yeniden gösterene kadar birkaç kez bakılıyor.
        root?.let { releaseFocus(it) }
        fun trySelection(attempt: Int) {
            if (token != requestId) return
            // Bütün sayfayı taramak pahalı; sonraki denemelerde yalnız çubuk bekleniyor.
            val direct = if (attempt == 0) extractSelectedText(service) else ""
            when {
                direct.isNotBlank() -> withSelection(direct)
                copySelection(service) { copied ->
                    when {
                        token != requestId -> Unit
                        copied.isNotBlank() -> withSelection(copied)
                        kept.isNotBlank() -> withSelection(kept)
                        else -> fromScreen()
                    }
                } -> Unit
                attempt < 2 -> handler.postDelayed({ trySelection(attempt + 1) }, 200L)
                kept.isNotBlank() -> withSelection(kept)
                else -> fromScreen()
            }
        }
        handler.postDelayed({ trySelection(0) }, 150L)
    }

    /**
     * Kutuya yazılan soru. Kart açıkken sayfa kaydırılmış ya da değişmiş olabiliyor; cevap
     * eski ekrana dair geliyordu. Ekran değiştiyse yeniden okunuyor, konuşma sürüyor.
     */
    private fun askTyped(service: AccessibilityService, question: String) {
        if (answer == null) return
        selectChip(-1)
        val again = { askTyped(service, question) }
        if (blockedByBank(service, again)) return
        // Kendi sorun internette de aranabiliyor; hazır düğmeler yalnız ekrana bakıyor.
        val send = { ask(service, question, search = true, label = question) }
        // Kart seçili bir yazıyla açıldıysa ilk soru onun hakkında; seçim bırakılmıyor.
        if (selectionFresh) {
            send()
            return
        }
        val fresh = mask(screenText(service))
        // Yazısız ekranın (resim, video) değişip değişmediği bilinmiyor; görüntüsü yeniden alınıyor.
        val same = if (fresh.isBlank()) Build.VERSION.SDK_INT < Build.VERSION_CODES.R else fresh == screen
        if (same) {
            send()
            return
        }
        cancelRequest()
        lastPrompt = null
        showLoading("Ekrana bakıyorum…")
        // Biraz uzun: kapanan klavye görüntüye girmesin.
        rereadScreen(service, again, keepTurns = true, hideMs = 350L) { send() }
    }

    private fun close(service: AccessibilityService) {
        // Kök pencerenin dışarı dokunuşu ve ✕ aynı anda gelebiliyor; ikinci çağrı boşa düşsün.
        val view = root ?: return
        val card = cardView
        closedAt = android.os.SystemClock.elapsedRealtime()
        bubble?.let { b ->
            bubble = null
            runCatching { (service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.removeView(b) }
        }
        clearParts()
        handler.removeCallbacksAndMessages(null)
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val remove = { runCatching { manager?.removeView(view) }; Unit }
        if (card != null) OverlayStyle.animateOut(card, OverlayStyle.Position.BOTTOM, remove) else remove()
    }

    // ---- Ekrandan okuma ----

    /**
     * Görünen uygulamalardan biri banka ya da ödeme uygulaması mı. Bölünmüş ekranda öteki
     * yarıda da olabilir; o yüzden yalnız öndekine bakılmıyor.
     */
    private fun sensitiveInFront(service: AccessibilityService): Boolean {
        if (foregroundPackage(service)?.let { isSensitive(it) } == true) return true
        return runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .any { w -> runCatching { w.root?.packageName?.toString() }.getOrNull()?.let { isSensitive(it) } == true }
    }

    /**
     * Kart ×'e kadar açık kalıyor, arkasında banka uygulaması açılmış olabilir: ekranı
     * okuyan ya da gönderen her iş önce buradan geçiyor. true: iş yapılmadı, kartta söylendi.
     */
    private fun blockedByBank(service: AccessibilityService, again: () -> Unit): Boolean {
        if (!sensitiveInFront(service)) return false
        cancelRequest()
        showError("Banka ve ödeme uygulamalarında kapalı.", again = again)
        openSection(Section.ANSWER)
        return true
    }

    private fun foregroundPackage(service: AccessibilityService): String? =
        runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()

    /**
     * Uygulama pencerelerindeki görünür yazılar, ekrandaki sırasıyla.
     *
     * Merkez'in kendi katmanları (imleç, şerit) uygulama penceresi değil,
     * onlar zaten atlanıyor. Şifre kutuları okunmuyor.
     */
    private fun screenText(service: AccessibilityService): String {
        val out = StringBuilder()
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val roots = windows.mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
            .ifEmpty { listOfNotNull(runCatching { service.rootInActiveWindow }.getOrNull()) }
        // Cevap vermeyen ya da çok uzun sayfada ana iş parçacığı (imleç, kenarlar) kilitlenmesin.
        val deadline = android.os.SystemClock.uptimeMillis() + READ_MS
        roots.forEach { collect(it, out, 0, deadline) }
        return out.toString().trim()
    }

    private fun collect(node: AccessibilityNodeInfo?, out: StringBuilder, depth: Int, deadline: Long) {
        if (node == null || out.length > MAX_CHARS || depth > MAX_DEPTH) return
        if (android.os.SystemClock.uptimeMillis() > deadline) return
        if (node.isVisibleToUser && !node.isPassword) {
            val text = node.text?.toString()?.trim().orEmpty()
                .ifEmpty { node.contentDescription?.toString()?.trim().orEmpty() }
            // Aynı yazı hem kapsayıcıda hem çocuğunda geçebiliyor.
            if (text.isNotEmpty() && !out.endsWith(text + "\n")) out.append(text).append('\n')
        }
        for (i in 0 until node.childCount) collect(node.getChild(i), out, depth + 1, deadline)
    }

    /**
     * Ekran görüntüsü, JPEG olarak base64.
     *
     * Yalnız yazının az olduğu ekranlarda; görüntü hem yazıdan pahalı hem
     * daha yavaş. Güvenli pencereler (banka, Netflix) görüntü vermiyor,
     * o zaman eldeki yazıyla devam ediliyor.
     */
    private fun capture(service: AccessibilityService, done: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            done(null)
            return
        }
        var finished = false
        fun finish(encoded: String?) {
            if (finished) return
            finished = true
            done(encoded)
        }
        fun shoot(retry: Boolean) {
            val callback = object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    val bitmap = runCatching {
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                    buffer.close()
                    Thread {
                        val encoded = bitmap?.let { encode(it) }
                        handler.post { finish(encoded) }
                    }.start()
                }

                override fun onFailure(errorCode: Int) {
                    // Android iki görüntü arasında süre istiyor; az önce biri alındıysa bir kez bekleniyor.
                    if (retry && errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                        handler.postDelayed({ shoot(retry = false) }, 400L)
                    } else {
                        finish(null)
                    }
                }
            }
            runCatching {
                service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, callback)
            }.onFailure { finish(null) }
        }
        shoot(retry = true)
        // Görüntü alınırken kart gizli: cevap hiç gelmezse gizli kalmasın.
        handler.postDelayed({ finish(null) }, CAPTURE_LIMIT_MS)
    }

    private fun encode(source: Bitmap): String {
        val long = maxOf(source.width, source.height)
        val scale = (MAX_IMAGE_SIDE.toFloat() / long).coerceAtMost(1f)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt(),
                (source.height * scale).toInt(),
                true,
            )
        } else {
            source
        }
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, bytes)
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    /** IBAN ve kart numarası sunucuya gitmesin. */
    internal fun mask(text: String): String = text
        .replace(IBAN, "[IBAN]")
        .replace(CARD, "[KART NO]")

    internal fun isSensitive(pkg: String): Boolean {
        val parts = pkg.lowercase(Locale.ROOT).split('.', '_')
        return parts.any { part -> part in SHORT_NAMES || LONG_NAMES.any { part.contains(it) } }
    }

    // ---- Kart ----

    // Kartın parçaları; cevap ve durum değiştikçe güncelleniyor.
    private var palette: OverlayStyle.Palette? = null
    private var cardView: View? = null
    /** Konuşma baloncukları (kullanıcı 2026-12-18: "WhatsApp konuşması gibi, kaydırmalı"). */
    private var chatList: LinearLayout? = null
    private var chatScroll: ScrollView? = null
    /** Küçültülünce kenarda duran yuvarlak düğme; dokununca kart geri geliyor. */
    private var bubble: View? = null
    private var answerText: TextView? = null
    private var answerPanel: View? = null
    private var loadingRow: View? = null
    private var loadingLabel: TextView? = null
    private var errorRow: View? = null
    private var errorLine: LinearLayout? = null
    private var errorSettings: View? = null
    private var copyRow: View? = null
    private var copyButton: ImageButton? = null
    private var copiedLine: View? = null
    private var detailChip: View? = null
    private val chipViews = mutableListOf<TextView>()
    private var retry: (() -> Unit)? = null

    /** Kartın gövdesinde aynı anda tek bölüm açık; üst üste açılınca cevaba yer kalmıyordu. */
    private enum class Section { ANSWER, HISTORY, SETTINGS, MEMORY }

    private var section = Section.ANSWER
    private var applySection: (() -> Unit)? = null

    /** Başka bölüm açıkken gelen cevap; cevaba dönünce başından gösteriliyor. */
    private var unseen: View? = null

    private fun openSection(next: Section) {
        // Not sayfasına girip çıkınca odaktaki kutu gizleniyor; Android klavyeyi kendisi
        // kapatmıyor, yazılanlar görünmeyen kutuya gidiyordu.
        if (section != next && (section == Section.MEMORY || next == Section.MEMORY)) giveFocusBack()
        section = next
        applySection?.invoke()
        if (next == Section.ANSWER) unseen?.let { scrollToTop(it) }
    }

    private fun scrollToTop(answer: View) {
        unseen = null
        chatScroll?.let { sc -> sc.post { sc.scrollTo(0, answer.top) } }
    }

    private fun hasAnswer(): Boolean =
        (chatList?.childCount ?: 0) > 0 ||
            loadingRow?.visibility == View.VISIBLE || errorRow?.visibility == View.VISIBLE

    /** Son isteğin numarası; geç gelen eski cevap yenisinin üstüne yazılmasın. */
    private var requestId = 0

    /**
     * Başlıktaki simgeyle seçilen model (kullanıcı 2026-12-12: "cevabı
     * beğenmezsem model değiştirip yeniden cevap alabileyim"). Seçim saklanıyor,
     * yeni açılış en son seçilenle başlıyor (kullanıcı 2026-12-13).
     */
    private var modelOverride: AskModel? = null

    /** Hafıza kutusu: kök pencere kurulunca dokunuşla odak alsın diye tutuluyor. */
    private var memoryField: android.widget.EditText? = null
    private var memoryKeyboardOff: (() -> Unit)? = null

    /** Son sorulan; model değişince aynı soru yeniden soruluyor. */
    private var lastPrompt: String? = null
    private var lastSearch = false
    private var lastLearn = false

    private enum class Provider { CLAUDE, OPENAI }

    private data class AskModel(val id: String, val label: String, val provider: Provider)

    private val CLAUDE_CHOICES = listOf(
        AskModel("claude-haiku-5-5", "Haiku", Provider.CLAUDE),
        AskModel("claude-sonnet-5-5", "Sonnet", Provider.CLAUDE),
        AskModel("claude-opus-5-5", "Opus", Provider.CLAUDE),
    )
    private val OPENAI_CHOICES = listOf(
        AskModel("gpt-6-luna", "GPT Luna", Provider.OPENAI),
        AskModel("gpt-6.1-terra", "GPT Terra", Provider.OPENAI),
    )

    /** Anahtarı girilmiş sağlayıcıların modelleri. */
    private fun modelChoices(context: Context): List<AskModel> =
        (if (claudeKey(context).isNotBlank()) CLAUDE_CHOICES else emptyList()) +
            (if (apiKey(context).isNotBlank()) OPENAI_CHOICES else emptyList())

    private const val SON_MODEL = "sor_son_model"

    /** Saklanan seçim; anahtarı silinmiş sağlayıcının modeli geri gelmesin. */
    private fun savedModel(context: Context): AskModel? {
        val id = context.getSharedPreferences("merkez_yapay_zeka", Context.MODE_PRIVATE)
            .getString(SON_MODEL, null) ?: return null
        return modelChoices(context).firstOrNull { it.id == id }
    }

    private fun saveModel(context: Context, model: AskModel) {
        context.getSharedPreferences("merkez_yapay_zeka", Context.MODE_PRIVATE)
            .edit().putString(SON_MODEL, model.id).apply()
    }

    /** Şu an cevap verecek model: seçilen, yoksa ayardaki (Claude varsa o). */
    private fun currentModel(context: Context): AskModel {
        modelOverride?.let { return it }
        if (claudeKey(context).isNotBlank()) {
            val id = askModel(context)
            return CLAUDE_CHOICES.firstOrNull { it.id == id } ?: AskModel(id, id, Provider.CLAUDE)
        }
        return OPENAI_CHOICES.first()
    }

    /** Pencereyi kurar: kök, kart, alt konum, klavye kaldırma, sürükleme, giriş hareketi. */
    private fun attach(
        service: AccessibilityService,
        p: OverlayStyle.Palette,
        frame: FrameLayout,
        card: LinearLayout,
        header: View,
        field: android.widget.EditText? = null,
        bottomHandle: View? = null,
    ): Boolean {
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        frame.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // Yazı girilen kart altta, başparmağın yanında; klavye açılınca onun üstüne çıkıyor.
        // Kutuya dokunulana kadar odak almıyor; bkz. OverlayStyle.focusOnTouch.
        val params = OverlayStyle.layoutParams(service, OverlayStyle.Position.BOTTOM, focusable = field == null).apply {
            // Altta ekranın %15'i kadar boşluk: soru kutusu en dipteyken sağ
            // elin başparmağı oraya zor iniyordu (kullanıcı 2026-12-13).
            y += (service.resources.displayMetrics.heightPixels * 0.15f).toInt()
        }
        val added = runCatching { manager.addView(frame, params) }.isSuccess
        if (!added) return false
        root = frame
        cardView = card
        palette = p
        owner = service
        locked = false
        hides.clear()
        lockWatcher = LockWatcher(service) { onLockChanged(service) }.also { it.start() }
        OverlayStyle.liftAboveKeyboard(
            frame, service, onKeyboardClosed = if (field != null) ({ giveFocusBack() }) else null,
        )
        field?.let { OverlayStyle.focusOnTouch(frame, it) }
        // Başlık aynı zamanda tutamak: kart altındaki yazıyı (çeviride aslını)
        // kapatabiliyor; başlıktan tutup her yöne, ekran dışına doğru da çekiliyor.
        header.setOnTouchListener(OverlayStyle.dragHandler(manager, frame, params))
        bottomHandle?.setOnTouchListener(resizeHandler(service, manager, frame, params))
        OverlayStyle.dragFromAnywhere(frame, manager, params, listOfNotNull(bottomHandle))
        // İmleç kartın altında kalmasın: kartı imleçle de kullanmak gerekiyor.
        QuickCursorService.raise()
        OverlayStyle.animateIn(card, OverlayStyle.Position.BOTTOM)
        return true
    }

    /**
     * Anahtar yokken: yol tarifli Toast yerine kart içinde ne eksik olduğunu
     * söyleyen satır ve doğrudan Anahtarlar sayfasını açan düğme.
     */
    private fun showMissingKey(service: AccessibilityService) {
        val p = OverlayStyle.palette(service)
        val frame = OverlayStyle.dismissibleWindow(service, { close(service) })
        val card = OverlayStyle.card(service, p)
        val header = OverlayStyle.header(service, p, "Ekrana sor", onClose = { close(service) }, dragHandle = true)
        card.addView(header)
        card.addView(
            OverlayStyle.statusLine(service, p, OverlayStyle.Status.WARNING, "Claude ya da OpenAI anahtarı eklenmemiş."),
            matchWidth(service, OverlayStyle.Space.XS),
        )
        val actions = OverlayStyle.wrapRow(service)
        actions.addView(
            OverlayStyle.button(service, p, "Anahtar ekle", OverlayStyle.Tone.TEXT) {
                close(service)
                OverlayStyle.openApp(service, MerkezDeepLink.Route.AI_KEYS)
            },
        )
        // Düğmenin kendi dolgusu düşülüyor: yazısı üstteki cümleyle aynı hizada başlasın.
        val indent = OverlayStyle.Size.ICON + OverlayStyle.Space.XS - OverlayStyle.Space.SM
        card.addView(
            actions,
            matchWidth(service, OverlayStyle.Space.XXS).apply { marginStart = OverlayStyle.dp(service, indent) },
        )
        if (!attach(service, p, frame, card, header)) clearParts()
    }

    private fun show(service: AccessibilityService) {
        openingAt = 0L
        // İki açılış üst üste geldiyse ikinci kart alttakini × ile kapatılamaz bırakıyordu.
        if (root != null) return
        if (screen.isBlank() && image == null) {
            OverlayStyle.toast(service, "Ekranda okunacak bir şey bulunamadı.")
            return
        }
        val metrics = service.resources.displayMetrics
        val p = OverlayStyle.palette(service)
        chipViews.clear()

        // Pencere yalnız kart kadar: dışarıya dokunuş altındaki uygulamaya
        // geçiyor, imlecin tutamacı da kart açıkken çalışıyor.
        // Dışarı dokunmak kartı kapatmıyor; arkada kaydırıp okumaya devam ediliyor.
        val frame = OverlayStyle.dismissibleWindow(service, { giveFocusBack() }, onBack = { onCardBack(service) })
        // Sıkı yerleşim (kullanıcı 2026-12-12: "kullanılabilir alan az, gereksiz
        // boşlukları sıkıştır ama sıkışık da görünmesin"). Pencere aynı boyda;
        // kenar, çip, kutu ve tutamak boşluklarından kazanılan yer cevaba gidiyor.
        val card = OverlayStyle.card(service, p).apply {
            setPadding(
                OverlayStyle.dp(service, OverlayStyle.Space.SM),
                OverlayStyle.dp(service, OverlayStyle.Space.XS),
                OverlayStyle.dp(service, OverlayStyle.Space.SM),
                0,
            )
        }

        appContext = service.applicationContext
        val historyPanel = OverlayStyle.panel(service, p).apply { visibility = View.GONE }
        val historyList = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        val historyScroll = object : ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxH = (metrics.heightPixels * 0.28f).toInt()
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            addView(historyList)
        }
        historyPanel.addView(historyScroll)

        fun rebuildHistory() {
            historyList.removeAllViews()
            val items = ScreenAskSettings.history(service)
            if (items.isEmpty()) {
                historyList.addView(
                    OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Geçmiş boş", color = p.muted),
                )
                return
            }
            items.take(20).forEachIndexed { idx, entry ->
                if (idx > 0) {
                    historyList.addView(
                        View(service).apply { setBackgroundColor(p.stroke); alpha = 0.5f },
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, OverlayStyle.dp(service, 1))),
                    )
                }
                val row = LinearLayout(service).apply {
                    orientation = LinearLayout.VERTICAL
                    background = OverlayStyle.ripple(p, OverlayStyle.dp(service, 8).toFloat())
                    val pad = OverlayStyle.dp(service, 6)
                    setPadding(pad, pad, pad, pad)
                    setOnClickListener { openHistoryEntry(entry) }
                }
                val top = LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(
                    OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL, entry.question, maxLines = 1),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
                top.addView(
                    OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, historyTime(entry.timestamp), color = p.muted),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = OverlayStyle.dp(service, OverlayStyle.Space.XS)
                    },
                )
                row.addView(top)
                row.addView(
                    OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, entry.answer, color = p.muted, maxLines = 2),
                )
                historyList.addView(row)
            }
        }

        // Hafıza: ayar panelinde yalnız başlık, + ve notlar. Yazma kutusu ayrı sayfada
        // (kullanıcı 2026-12-19: "aşağıda ikinci bir input alanı olmasın, kendini tekrar
        // ediyor gibi; + basınca yeni bir yer açılsın, notlar orada, en altta giriş").
        val memoryPanel = OverlayStyle.panel(service, p).apply { visibility = View.GONE }
        var openMemoryPage: () -> Unit = {}
        var closeMemoryPage: () -> Unit = {}
        val memoryHead = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        memoryHead.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.LABEL, "Hafıza notları"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        memoryHead.addView(
            OverlayStyle.compactIcon(
                OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_add, "Not ekle", { openMemoryPage() }),
            ),
        )
        memoryPanel.addView(memoryHead)
        fun notesScroll(list: LinearLayout, share: Float) = object : ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxH = (metrics.heightPixels * share).toInt()
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
            }
        }.apply { addView(list) }
        val memoryList = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        memoryPanel.addView(notesScroll(memoryList, 0.18f))

        // Hafıza sayfası: kartın içinde ayrı görünüm; solda geri oku ayarlara döndürüyor.
        val memoryPage = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val pageHead = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pageHead.addView(
            OverlayStyle.compactIcon(
                OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_back, "Geri", { closeMemoryPage() }),
            ),
        )
        pageHead.addView(
            OverlayStyle.text(service, p, OverlayStyle.TextRole.TITLE, "Hafıza"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        memoryPage.addView(pageHead)
        val pageList = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        val pageScroll = notesScroll(pageList, 0.26f)
        memoryPage.addView(pageScroll)

        fun rebuildMemory() {
            listOf(memoryList, pageList).forEach { it.removeAllViews() }
            val notes = ScreenAskSettings.memory(service)
            notes.forEachIndexed { idx, note ->
                listOf(memoryList, pageList).forEach { list ->
                    val row = LinearLayout(service).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    row.addView(
                        OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY, note),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                    )
                    row.addView(
                        OverlayStyle.compactIcon(
                            OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_trash, "Notu sil", {
                                ScreenAskSettings.removeMemory(service, idx)
                                rebuildMemory()
                            }),
                        ),
                    )
                    list.addView(row)
                }
            }
            if (notes.isEmpty()) {
                memoryList.addView(OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, "Not yok", color = p.muted))
            }
        }
        // Sayfada not eklendiyse geri dönünce son soru notla yeniden soruluyor: düzeltme görülsün.
        var noteAdded = false
        val memoryInput = OverlayStyle.inputRow(service, p, "Hafızaya not…", "Kaydet") { note ->
            ScreenAskSettings.addMemory(service, note)
            noteAdded = true
            rebuildMemory()
            memoryKeyboardOff?.invoke()
            pageScroll.post { pageScroll.fullScroll(View.FOCUS_DOWN) }
        }
        memoryKeyboardOff = {
            memoryInput.field.setText("")
            memoryInput.hideKeyboard()
        }
        memoryPage.addView(
            memoryInput.root,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = OverlayStyle.dp(service, OverlayStyle.Space.XXS)
            },
        )
        memoryField = memoryInput.field

        val trailingBox = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // Süren Öğret sohbeti varken görünüyor: yeni konuya temiz başlamak için.
        val newChat = OverlayStyle.compactIcon(
            OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_add, "Yeni sohbet", { startNewChat() }),
        ).apply { visibility = if (learnActive) View.VISIBLE else View.GONE }
        newChatButton = newChat
        val historyBtn = OverlayStyle.iconButton(
            service, p, DsR.drawable.mz_ic_clock, "Geçmiş",
            onClick = {
                if (section == Section.HISTORY) {
                    openSection(Section.ANSWER)
                } else {
                    rebuildHistory()
                    openSection(Section.HISTORY)
                }
            },
        )
        // Kopyala üstte küçük simge: cevabın altındaki koca satır yer
        // kaplıyordu (kullanıcı 2026-12-07). Cevap yokken gizli.
        val copy = OverlayStyle.compactIcon(
            OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_copy, "Kopyala", { copyAnswer(service) }),
        ).apply { visibility = View.GONE }
        // Model seçimi: başlıkta simge, basınca modeller satırı açılıyor.
        val modelRow = OverlayStyle.wrapRow(service).apply { visibility = View.GONE }
        fun rebuildModels() {
            modelRow.removeAllViews()
            val current = currentModel(service)
            modelChoices(service).forEach { choice ->
                modelRow.addView(
                    OverlayStyle.chip(service, p, choice.label, selected = choice.id == current.id) {
                        modelOverride = choice
                        saveModel(service, choice)
                        openSection(Section.ANSWER)
                        // Cevap varsa aynı soru seçilen modelle yeniden soruluyor.
                        if (lastPrompt != null) redo(service)
                    },
                )
            }
        }
        // Model ve hafıza tek dişlide (kullanıcı 2026-12-18): basınca ikisi birlikte açılıyor.
        val hasModels = modelChoices(service).size > 1
        val settingsBtn = OverlayStyle.iconButton(
            service, p, DsR.drawable.mz_ic_settings, "Model ve hafıza",
            onClick = {
                if (section == Section.SETTINGS) {
                    openSection(Section.ANSWER)
                } else {
                    if (hasModels) rebuildModels()
                    rebuildMemory()
                    openSection(Section.SETTINGS)
                }
            },
        )
        // Simgeler arası sık: düğme sayısı arttı, aralar fazla açılmıştı (kullanıcı 2026-12-18).
        fun tight(btn: android.widget.ImageButton): android.widget.ImageButton = OverlayStyle.compactIcon(btn).apply {
            val w = OverlayStyle.dp(service, 30)
            val pad = (w - OverlayStyle.dp(service, OverlayStyle.Size.COMPACT_ICON)) / 2
            setPadding(pad, paddingTop, pad, paddingBottom)
            layoutParams = ViewGroup.MarginLayoutParams(w, OverlayStyle.dp(service, OverlayStyle.Size.COMPACT_TOUCH))
        }
        trailingBox.addView(tight(newChat))
        trailingBox.addView(tight(copy))
        trailingBox.addView(tight(settingsBtn))
        trailingBox.addView(tight(historyBtn))
        // Ekran ajanı açıksa düğmesi her zaman burada (kullanıcı 2026-12-18); ayrı anahtar yok.
        if (ScreenAgent.isEnabled(service)) {
            trailingBox.addView(
                tight(
                    OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_agent, "Ekran ajanını aç", {
                        close(service)
                        // Kartın kapanış hareketinden sonra ajan penceresini açıyoruz.
                        handler.postDelayed({ ScreenAgent.open(service) }, 180L)
                    }),
                ),
            )
        }
        // Küçült en sonda: kapatın hemen solunda (kullanıcı 2026-12-18).
        trailingBox.addView(
            tight(OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_minimize, "Küçült", onClick = { minimize(service) })),
        )
        val header = OverlayStyle.header(
            service, p, "Ekrana sor", onClose = { close(service) }, trailing = trailingBox, compact = true,
        )
        card.addView(header)

        // Hazır eylemler: ayardan seçilenler gösteriliyor.
        val enabledActions = ScreenAskSettings.enabledActions(service)
        // Çipler sağda: sağ elin başparmağına yakın (kullanıcı 2026-12-13).
        val actions = OverlayStyle.wrapRow(service).apply {
            verticalSpacing = 0
            gravity = Gravity.END
        }
        enabledActions.forEachIndexed { index, action ->
            val isTranslate = action.label == "Çevir"
            val chip = OverlayStyle.chip(
                service, p, if (isTranslate) "" else action.label,
                icon = if (isTranslate) DsR.drawable.mz_ic_translate else null,
            ) { runAction(service, index, action) }
            tighten(service, chip)
            // Çevir yazısız, yalnız simge (kullanıcı 2026-12-13); ad ekran
            // okuyucu için duruyor.
            if (isTranslate) {
                chip.contentDescription = action.label
                chip.compoundDrawablePadding = 0
                val side = OverlayStyle.dp(service, OverlayStyle.Space.SM)
                chip.setPadding(side, chip.paddingTop, side, chip.paddingBottom)
            }
            chipViews += chip
            actions.addView(chip)
        }
        // Cevap kısa geliyor; ayrıntı istenirse bir dokunuş (kullanıcı 2026-12-07).
        val detail = OverlayStyle.chip(service, p, ScreenAskSettings.DETAIL_LABEL) {
            selectChip(-1)
            ask(service, ScreenAskSettings.DETAIL_PROMPT, search = true, label = ScreenAskSettings.DETAIL_LABEL)
        }.apply {
            visibility = View.GONE
            tighten(service, this)
        }
        actions.addView(detail)
        card.addView(actions, matchWidth(service, OverlayStyle.Space.XXS))
        card.addView(modelRow, matchWidth(service, OverlayStyle.Space.XXS))
        card.addView(historyPanel, matchWidth(service, OverlayStyle.Space.XXS))
        card.addView(memoryPanel, matchWidth(service, OverlayStyle.Space.XXS))
        card.addView(memoryPage, matchWidth(service, OverlayStyle.Space.XXS))

        // Cevap alanı: kendi zemini olan iç panel. Bir şey sorulana kadar
        // kapalı: boş bir kutu ve "dokun" yazısı yer kaplıyordu.
        val panel = OverlayStyle.panel(service, p).apply {
            visibility = View.GONE
            val side = OverlayStyle.dp(service, 10)
            val edge = OverlayStyle.dp(service, OverlayStyle.Space.XS)
            setPadding(side, edge, side, edge)
        }
        val content = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }

        val loading = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        loading.addView(OverlayStyle.loadingDots(service, p))
        val loadingText = OverlayStyle.text(service, p, OverlayStyle.TextRole.CAPTION, color = p.muted).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        loading.addView(
            loadingText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = OverlayStyle.dp(service, OverlayStyle.Space.XS)
            },
        )
        loading.addView(
            OverlayStyle.compactIcon(
                OverlayStyle.iconButton(service, p, DsR.drawable.mz_ic_stop, "Durdur", { stopRequest() }),
            ),
        )
        val chat = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        content.addView(chat)
        content.addView(loading)

        // Cevap her durumda aynı boyda: önceden boşken 14, dolunca 15'e zıplıyordu.
        // Bir tık küçük yazı, biraz açık satır arası (kullanıcı 2026-12-07).
        val answerView = OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY).apply {
            lineHeight = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, OverlayStyle.TextRole.BODY.sp * 1.5f, metrics,
            ).toInt()
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
            // Bu pencerelerde uzun basıp seçmek çalışmıyor; kopyalamak için ayrı düğme var.
        }
        content.addView(answerView)

        val error = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val errorStatus = OverlayStyle.statusLine(service, p, OverlayStyle.Status.ERROR, "Cevap alınamadı.")
        error.addView(errorStatus)
        val errorActions = OverlayStyle.wrapRow(service)
        errorActions.addView(
            OverlayStyle.button(service, p, "Yeniden dene", OverlayStyle.Tone.NEUTRAL) { retry?.invoke() },
        )
        // Anahtar geçersizse sorunu çözecek sayfa bir dokunuş ötede olsun.
        val openKeys = OverlayStyle.button(service, p, "Ayarları aç", OverlayStyle.Tone.TEXT) {
            close(service)
            OverlayStyle.openApp(service, MerkezDeepLink.Route.AI_KEYS)
        }.apply { visibility = View.GONE }
        errorActions.addView(openKeys)
        error.addView(errorActions, matchWidth(service, OverlayStyle.Space.XXS))
        content.addView(error)

        var inputFocused = false
        val scroll = object : ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                // Klavye açıkken ya da yazı kutusu odaktayken cevap alanı sabit
                // kısa yükseklikte kalır; böylece yazı kutusu klavyenin altında kalmaz.
                val up = inputFocused || root?.let { OverlayStyle.keyboardVisible(it, service) } == true
                // Bütün kart ekranın beşte ikisini geçmiyor, cevap ne kadar uzun olursa olsun
                // (kullanıcı 2026-12-19); alttaki çubukla elle büyütülmüşse o boy. Cevap alanı,
                // kartın geri kalanı (başlık, düğmeler, soru kutusu) çıkınca kalan yer.
                val c0 = cardView
                val chrome = if (c0 != null && c0.measuredHeight > 0) {
                    (c0.measuredHeight - measuredHeight).coerceAtLeast(0)
                } else {
                    OverlayStyle.dp(service, 200)
                }
                var maxAnswer = (cardCap(service) - chrome).coerceAtLeast(OverlayStyle.dp(service, 72))
                if (up) maxAnswer = minOf(maxAnswer, (metrics.heightPixels * 0.30f).toInt())
                // Klavye açıkken kart klavyenin üstüne sığacak kadar: kalan yer kaç pikselse
                // konuşma o kadar, gerisi kayıyor; yazı kutusu hep görünüyor.
                val r = root
                val c = cardView
                if (up && r != null && c != null && c.height > 0) {
                    OverlayStyle.roomAboveKeyboard(r, this, c)?.let { room ->
                        maxAnswer = room.coerceIn(OverlayStyle.dp(service, 56), maxAnswer)
                    }
                }
                // Elle boy verildiyse kart o boyda duruyor (çekince hemen uzasın); yoksa
                // cevap kadar, en çok sınıra kadar.
                val manual = !up && service.getSharedPreferences(SIZE_PREFS, Context.MODE_PRIVATE).getInt(KEY_CARD_CAP, 0) > 0
                super.onMeasure(
                    widthMeasureSpec,
                    MeasureSpec.makeMeasureSpec(maxAnswer, if (manual) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST),
                )
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            addView(content)
        }
        panel.addView(scroll)
        chatList = chat
        chatScroll = scroll

        card.addView(panel, matchWidth(service, OverlayStyle.Space.XXS))

        // Soru kutusu ve gönder düğmesi
        lateinit var input: OverlayStyle.InputRow
        input = OverlayStyle.inputRow(service, p, "Ekrana dair bir şey sor…", "Gönder") { question ->
            input.hideKeyboard()
            askTyped(service, question)
        }
        // Klavye açıkken cevap alanı kısalıyor: uzun bir cevap soru kutusunu
        // klavyenin altına itiyordu.
        input.field.setOnFocusChangeListener { _, hasFocus ->
            inputFocused = hasFocus
            scroll.requestLayout()
            handler.postDelayed({ scroll.requestLayout() }, 200L)
        }
        card.addView(input.root, matchWidth(service, OverlayStyle.Space.XS))

        // Hafıza sayfası açıkken kartın öteki parçaları gizli; geri ayarlara döndürüyor.
        applySection = {
            fun show(view: View, on: Boolean) {
                view.visibility = if (on) View.VISIBLE else View.GONE
            }
            show(actions, section != Section.MEMORY)
            show(input.root, section != Section.MEMORY)
            val answers = section == Section.ANSWER && hasAnswer()
            // Cevap alanının boyu kartın kalanına göre; bölüm değişince o ölçü bir tur eski kalıyor.
            if (answers && panel.visibility != View.VISIBLE) scroll.post { scroll.requestLayout() }
            show(panel, answers)
            show(historyPanel, section == Section.HISTORY)
            show(modelRow, section == Section.SETTINGS && hasModels)
            show(memoryPanel, section == Section.SETTINGS)
            show(memoryPage, section == Section.MEMORY)
        }
        openMemoryPage = {
            noteAdded = false
            rebuildMemory()
            openSection(Section.MEMORY)
        }
        closeMemoryPage = {
            memoryKeyboardOff?.invoke()
            rebuildMemory()
            openSection(Section.SETTINGS)
            if (noteAdded && lastPrompt != null) redo(service)
        }

        // Alttaki çubuk boyu değiştiriyor (kullanıcı 2026-12-19: "aşağı yukarı yaptığımda
        // uzatılabilsin"); kartın alt kenarı parmağı izliyor. Taşımak başlıktan.
        val grabber = FrameLayout(service).apply {
            contentDescription = "Kartın boyu"
            tooltipText = "Kartın boyu"
            addView(
                View(service).apply {
                    fun line(color: Int) = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = OverlayStyle.dp(service, 2).toFloat()
                        setColor(color)
                    }
                    background = android.graphics.drawable.StateListDrawable().apply {
                        addState(intArrayOf(android.R.attr.state_activated), line(p.accent))
                        addState(intArrayOf(), line(p.stroke))
                    }
                },
                FrameLayout.LayoutParams(OverlayStyle.dp(service, 36), OverlayStyle.dp(service, 4), Gravity.CENTER),
            )
        }
        card.addView(
            grabber,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, OverlayStyle.dp(service, 24)),
        )

        answerText = answerView
        answerPanel = panel
        loadingRow = loading
        loadingLabel = loadingText
        errorRow = error
        errorLine = errorStatus
        errorSettings = openKeys
        copyRow = copy
        copyButton = copy
        copiedLine = null
        detailChip = detail
        answer = answerView
        openSection(Section.ANSWER)

        memoryField?.let { OverlayStyle.focusOnTouch(frame, it) }
        if (!attach(service, p, frame, card, header, input.field, grabber)) {
            clearParts()
            return
        }
        // Yarım saat içinde yeniden açıldı: son cevap yerinde.
        if (lastAnswer.isNotBlank()) showAnswer(lastAnswer)
    }

    /** Geçmişten açılan soru konuşmaya katılıyor: "Detaylandır" hangi cevabı açacağını bilsin. */
    private fun openHistoryEntry(entry: ScreenAskSettings.HistoryEntry) {
        cancelRequest()
        lastPrompt = null
        errorRow?.visibility = View.GONE
        selectChip(-1)
        turns += entry.question to entry.answer
        while (turns.size > MAX_TURNS) turns.removeAt(0)
        addBubble(entry.question, mine = true)
        showAnswer(entry.answer)
        openSection(Section.ANSWER)
    }

    /** Geçmiş satırının zamanı: bugünse saat, değilse gün. */
    private fun historyTime(at: Long): String {
        if (at <= 0L) return ""
        val time = java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val today = time.toLocalDate() == java.time.LocalDate.now()
        return time.format(DateTimeFormatter.ofPattern(if (today) "HH:mm" else "d MMM", Locale.forLanguageTag("tr")))
    }

    /**
     * Çipler kartta biraz daha dar: yandaki boşluk 16'dan 12 dp'ye. Yükseklik
     * aynı kalıyor; hap dokunma alanının içine çizildiği için boyu kısaltmak
     * hapı ezerdi.
     */
    private fun tighten(context: Context, chip: TextView) {
        val side = OverlayStyle.dp(context, OverlayStyle.Space.SM)
        chip.setPadding(side, chip.paddingTop, side, chip.paddingBottom)
    }

    /** Tam genişlikte, üstünde [topDp] boşluk bırakan yerleşim. */
    private fun matchWidth(context: Context, topDp: Int) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = OverlayStyle.dp(context, topDp)
        }

    private var selected = -1

    /** Dokunulan eylem vurgulanıyor; -1 hiçbiri (kendi sorusu). */
    private fun selectChip(index: Int) {
        selected = index
        val p = palette ?: return
        chipViews.forEachIndexed { i, chip -> OverlayStyle.selectChip(chip, p, i == index) }
    }

    // ---- Durumlar ----

    private fun showLoading(label: String) {
        retry = null
        // Çalışan eylem parlak kalıyor; hangisinin beklendiği görünsün.
        chipViews.forEachIndexed { i, chip ->
            chip.isEnabled = false
            // Bekleyen eylem parlak, ötekiler her yerdeki soluklukta.
            chip.alpha = if (i == selected) 1f else 0.38f
        }
        errorRow?.visibility = View.GONE
        copyRow?.visibility = View.GONE
        detailChip?.visibility = View.GONE
        answerText?.visibility = View.GONE
        loadingLabel?.text = label
        // Noktalar görünür olunca kendiliğinden yanıp sönmeye başlıyor.
        loadingRow?.visibility = View.VISIBLE
        openSection(Section.ANSWER)
        chatScroll?.let { sc -> sc.post { sc.fullScroll(View.FOCUS_DOWN) } }
    }

    /** "Durdur": istek gerçekten kesiliyor, kart önceki cevabıyla kalıyor. */
    private fun stopRequest() {
        cancelRequest()
        endLoading()
        selectChip(-1)
        copyRow?.visibility = if (lastAnswer.isNotEmpty()) View.VISIBLE else View.GONE
        detailChip?.visibility = if (turns.isNotEmpty()) View.VISIBLE else View.GONE
        applySection?.invoke()
    }

    private fun endLoading() {
        chipViews.forEach { it.isEnabled = true; it.alpha = 1f }
        loadingRow?.visibility = View.GONE
    }

    private fun showAnswer(text: String) {
        endLoading()
        lastAnswer = text.trim()
        // Cevap konuşmaya balon olarak ekleniyor; eski tek cevap alanı kullanılmıyor.
        answerText?.visibility = View.GONE
        if (lastAnswer.isNotEmpty()) {
            addBubble(lastAnswer, mine = false)
            // Canlı bölge artık gizli duran eski alanda kaldı; ekran okuyucuya buradan söyleniyor.
            chatList?.announceForAccessibility(lastAnswer)
        }
        resetCopy()
        copyRow?.visibility = if (lastAnswer.isNotEmpty()) View.VISIBLE else View.GONE
        detailChip?.visibility = if (lastAnswer.isNotEmpty()) View.VISIBLE else View.GONE
        applySection?.invoke()
    }

    /**
     * Cevaptaki adresler dokunulabilir. Bu pencere bir servisin; servisten açılan ekran yeni
     * görevde açılmak zorunda, sistemin hazır bağlantısı bunu yapmadığı için kendi tıklaması var.
     */
    private fun linked(context: android.content.Context, raw: String): CharSequence {
        val parsed = AnswerLinks.parse(raw)
        if (parsed.links.isEmpty()) return raw
        val span = android.text.SpannableString(parsed.text)
        parsed.links.forEach { link ->
            span.setSpan(
                object : android.text.style.ClickableSpan() {
                    override fun onClick(widget: View) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link.url))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                },
                link.start, link.end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return span
    }

    /** Konuşmaya bir balon: soru sağda vurgu renginde, cevap solda kart renginde. */
    private fun addBubble(text: String, mine: Boolean) {
        val list = chatList ?: return
        val p = palette ?: return
        val ctx = list.context
        fun dp(v: Int) = OverlayStyle.dp(ctx, v)
        val view = OverlayStyle.text(ctx, p, OverlayStyle.TextRole.BODY).apply {
            this.text = if (mine) text else linked(ctx, text)
            if (!mine) movementMethod = android.text.method.LinkMovementMethod.getInstance()
            setTextColor(if (mine) p.onAccentContainer else p.onSurface)
            setPadding(
                dp(OverlayStyle.Space.SM), dp(OverlayStyle.Space.XS),
                dp(OverlayStyle.Space.SM), dp(OverlayStyle.Space.XS),
            )
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (mine) p.accentContainer else p.surface)
                cornerRadius = dp(p.bubbleRadius).toFloat()
            }
            tag = if (mine) TAG_QUESTION else TAG_ANSWER
            // Soru uzunsa kısaltılıyor; asıl yer cevabın.
            if (mine) {
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            topMargin = if (list.childCount == 0) 0 else dp(OverlayStyle.Space.XS)
            if (mine) marginStart = dp(40) else marginEnd = dp(24)
        }
        list.addView(view, lp)
        when {
            mine -> chatScroll?.let { sc -> sc.post { sc.fullScroll(View.FOCUS_DOWN) } }
            // Uzun cevap son satırından değil başından okunuyor.
            section == Section.ANSWER -> scrollToTop(view)
            else -> unseen = view
        }
    }

    /** Kartı kenarda küçük bir düğmeye indirir (kullanıcı 2026-12-18: "simge durumuna küçültme"). */
    private fun minimize(service: AccessibilityService) {
        val view = root ?: return
        if (bubble != null) return
        val p = palette ?: return
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val size = OverlayStyle.dp(service, 52)
        val icon = android.widget.ImageView(service).apply {
            setImageResource(DsR.drawable.mz_ic_sparkle)
            imageTintList = android.content.res.ColorStateList.valueOf(p.onAccent)
            val pad = OverlayStyle.dp(service, 14)
            setPadding(pad, pad, pad, pad)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(p.accent)
            }
            elevation = OverlayStyle.dp(service, 6).toFloat()
            contentDescription = "Ekrana sor'u aç"
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = OverlayStyle.dp(service, 8)
            y = (service.resources.displayMetrics.heightPixels * 0.45f).toInt()
        }
        icon.setOnClickListener { restore(service) }
        icon.setOnTouchListener(OverlayStyle.dragHandler(manager, icon, lp))
        if (runCatching { manager.addView(icon, lp) }.isFailure) return
        bubble = icon
        releaseFocus(view)
        QuickCursorService.raise()
        applyVisibility()
    }

    private fun restore(service: AccessibilityService) {
        val b = bubble ?: return
        bubble = null
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        runCatching { manager?.removeView(b) }
        applyVisibility()
        cardView?.let { OverlayStyle.animateIn(it, OverlayStyle.Position.BOTTOM) }
    }

    private fun showError(message: String, keyProblem: Boolean = false, again: () -> Unit) {
        endLoading()
        retry = again
        answerText?.visibility = View.GONE
        val p = palette
        val line = errorLine
        if (p != null && line != null) OverlayStyle.updateStatusLine(line, p, OverlayStyle.Status.ERROR, message)
        errorSettings?.visibility = if (keyProblem) View.VISIBLE else View.GONE
        errorRow?.visibility = View.VISIBLE
        applySection?.invoke()
        // Uzun konuşmada hata ve düğmesi görünen yerin altında kalıyordu.
        chatScroll?.let { sc -> sc.post { sc.fullScroll(View.FOCUS_DOWN) } }
    }

    /** Ham hata yerine ne olduğunu ve ne yapılacağını söyleyen Türkçe cümle. */
    private fun friendly(error: Throwable): String {
        val text = error.message.orEmpty()
        return when {
            error is java.net.SocketTimeoutException -> "Bağlantı yavaş, cevap gelmedi. Biraz sonra yeniden dene."
            error is java.net.UnknownHostException -> "İnternet bağlantısı yok. Bağlanınca yeniden dene."
            isKeyError(error) && text.startsWith("Claude") -> "Claude anahtarı geçersiz."
            isKeyError(error) -> "OpenAI anahtarı geçersiz."
            "Claude: reddetti" in text -> "Yapay zekâ bu isteği cevaplamadı."
            "429" in text || "quota" in text || "rate_limit" in text -> "Yapay zekâ şu an yoğun. Biraz sonra yeniden dene."
            else -> "Cevap alınamadı."
        }
    }

    private fun isKeyError(error: Throwable): Boolean {
        val text = error.message.orEmpty()
        return "401" in text || "API key" in text || "x-api-key" in text || "authentication_error" in text
    }

    private fun copyAnswer(service: Context) {
        if (lastAnswer.isBlank()) return
        val clipboard = service.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Ekrana sor", lastAnswer))
        val p = palette
        copyButton?.let { button ->
            button.setImageResource(DsR.drawable.mz_ic_check)
            if (p != null) button.imageTintList = ColorStateList.valueOf(p.success)
            button.contentDescription = "Kopyalandı"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                button.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            }
        }
        copiedLine?.visibility = View.VISIBLE
        handler.removeCallbacks(uncopy)
        handler.postDelayed(uncopy, 1_500L)
    }

    private fun resetCopy() {
        val p = palette
        copyButton?.let { button ->
            button.setImageResource(DsR.drawable.mz_ic_copy)
            if (p != null) button.imageTintList = ColorStateList.valueOf(p.muted)
            button.contentDescription = "Kopyala"
        }
        copiedLine?.visibility = View.INVISIBLE
    }

    private val uncopy = Runnable { resetCopy() }

    private fun clearParts() {
        // Kapanan kartın yoldaki cevabı, sonra başka ekranda açılan karta düşmesin.
        cancelRequest()
        lockWatcher?.stop()
        lockWatcher = null
        owner = null
        locked = false
        hides.clear()
        applySection = null
        section = Section.ANSWER
        unseen = null
        newChatButton = null
        memoryField = null
        memoryKeyboardOff = null
        // Kart kapalıyken son ekranın görüntüsü ve yazısı bellekte durmasın.
        image = null
        screen = ""
        selectedText = ""
        selectionFresh = false
        selectionAction = null
        chatList = null
        chatScroll = null
        root = null
        cardView = null
        answer = null
        answerText = null
        answerPanel = null
        loadingRow = null
        loadingLabel = null
        errorRow = null
        errorLine = null
        errorSettings = null
        copyRow = null
        copyButton = null
        copiedLine = null
        detailChip = null
        chipViews.clear()
        retry = null
    }


    // ---- Yapay zekâ ----

    /** Süren istek; durdurulunca, kart kapanınca ya da yenisi sorulunca bağlantısı kesiliyor. */
    private class Job {
        @Volatile
        private var cancelled = false

        @Volatile
        private var call: okhttp3.Call? = null

        fun execute(request: Request): okhttp3.Response {
            val next = http.newCall(request)
            call = next
            // Bir soru birkaç istek sürebiliyor; aradayken durdurulduysa sonraki hiç gitmesin.
            if (cancelled) throw java.io.IOException("durduruldu")
            return next.execute()
        }

        fun cancel() {
            cancelled = true
            call?.cancel()
        }
    }

    private var job: Job? = null

    /** Yoldaki isteği keser; numara arttığı için geç kalan cevabı da kimse almıyor. */
    private fun cancelRequest() {
        requestId++
        job?.cancel()
        job = null
    }

    /**
     * Son soruyu başka modelle yeniden sorar. Beğenilmeyen cevap konuşmadan
     * çıkarılıyor: yeni model ona bakıp aynısını tekrarlamasın.
     */
    private fun redo(service: AccessibilityService) {
        val prompt = lastPrompt ?: return
        if (blockedByBank(service) { redo(service) }) return
        if (turns.isNotEmpty() && turns.last().first == prompt) turns.removeAt(turns.size - 1)
        // Beğenilmeyen cevabın balonu da gidiyor; soru balonu yerinde kalıyor.
        chatList?.let { list -> if (list.childCount > 0 && list.getChildAt(list.childCount - 1).tag == TAG_ANSWER) list.removeViewAt(list.childCount - 1) }
        ask(service, prompt, lastSearch, learn = lastLearn)
    }

    private fun ask(
        service: AccessibilityService,
        prompt: String,
        search: Boolean = false,
        label: String? = null,
        learn: Boolean = false,
    ) {
        if (answer == null) return
        if (blockedByBank(service) { ask(service, prompt, search, label, learn) }) return
        // Sorulan şey sağda balon olarak; cevap gelince altına solda.
        if (label != null) addBubble(label, mine = true)
        cancelRequest()
        val id = requestId
        val work = Job().also { job = it }
        showLoading("Ekrana bakıyorum…")
        lastPrompt = prompt
        lastSearch = search
        lastLearn = learn
        selectionFresh = false
        val key = apiKey(service)
        val claude = claudeKey(service)
        val chosen = currentModel(service)
        Thread {
            val result = runCatching {
                if (chosen.provider == Provider.CLAUDE && claude.isNotBlank()) {
                    // Claude varsa o cevaplıyor (kullanıcı 2026-12-05: "bu model akıllı
                    // değil, Opus veya Sonnet olsun"). Serbest soruda web araması açık.
                    claudeAnswer(work, claude, chosen.id, prompt, search, json = false)
                } else if (modelOverride != null) {
                    // Elle seçilen OpenAI modeli: arama yolu sabit modelli, atlanıyor.
                    call(work, key, chosen.id, system(), userContent(prompt), json = false)
                } else {
                    // Arama yolu yeni arayüzden; o reddederse arama olmadan cevap.
                    val searched = if (search) runCatching { searchAnswer(work, key, prompt) }.getOrNull() else null
                    searched ?: complete(work, key, system(), userContent(prompt), json = false)
                }
            }
            handler.post {
                if (answer == null || id != requestId) return@post
                result.onSuccess {
                    val reply = it.trim()
                    turns += prompt to reply
                    ScreenAskSettings.addHistory(service, ScreenAskSettings.titleOf(prompt), reply)
                    // Uzayan konuşmada en eski turlar düşüyor; istek şişmesin.
                    while (turns.size > MAX_TURNS) turns.removeAt(0)
                    // Öğret'le başlayan sohbetin ardından sorulanlar da oturuma yazılıyor.
                    if (learn) learnActive = true
                    if (learnActive) {
                        learnSession = LearnSession(currentPkg, turns.toList(), System.currentTimeMillis())
                        newChatButton?.visibility = View.VISIBLE
                    }
                    showAnswer(it)
                }
                    .onFailure { showError(friendly(it), isKeyError(it)) { ask(service, prompt, search, learn = learn) } }
            }
        }.start()
    }

    /**
     * Ekrandaki randevuyu doğrudan Google takvimine yazar ve ne yazıldığını
     * kartta gösterir. Önce takvim uygulaması dolu açılıp kaydetmek
     * kullanıcıya bırakılıyordu; doğrudan eklenmesi istendi. Yanlış okunan
     * bir saat kartta hemen görülüyor.
     */
    private fun addToCalendar(service: AccessibilityService) {
        if (answer == null) return
        if (blockedByBank(service) { addToCalendar(service) }) return
        cancelRequest()
        val id = requestId
        val work = Job().also { job = it }
        showLoading("Kayıt hazırlanıyor…")
        val key = apiKey(service)
        val claude = claudeKey(service)
        val model = askModel(service)
        Thread {
            val result = runCatching {
                if (claude.isNotBlank()) {
                    JSONObject(jsonPart(claudeAnswer(work, claude, model, CALENDAR_RULES, search = false, json = true)))
                } else {
                    JSONObject(complete(work, key, system(), userContent(CALENDAR_RULES), json = true))
                }
            }
            handler.post {
                if (answer == null || id != requestId) return@post
                val again = { addToCalendar(service) }
                val event = result.getOrElse {
                    showError(friendly(it), isKeyError(it), again)
                    return@post
                }
                if (!event.optBoolean("found")) {
                    showError("Ekranda bir iş, keşif ya da randevu bulunamadı.", again = again)
                    return@post
                }
                val kind = event.optString("kind", "is")
                val allDay = kind == "is"
                val date = runCatching { java.time.LocalDate.parse(event.optString("date").trim()) }.getOrNull()
                if (date == null) {
                    showError("Tarih anlaşılamadı.", again = again)
                    return@post
                }
                val (start, end) = if (allDay) {
                    // Tam gün kayıt UTC gece yarısında: yerel saatle verilirse
                    // Google kaydı bir önceki güne kaydırıyor.
                    val utc = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
                    utc to utc + DAY_MILLIS
                } else {
                    val time = runCatching { java.time.LocalTime.parse(event.optString("start").trim()) }
                        .getOrDefault(java.time.LocalTime.of(10, 0))
                    val s = date.atTime(time).atZone(ZONE).toInstant().toEpochMilli()
                    val e = runCatching { java.time.LocalTime.parse(event.optString("end").trim()) }.getOrNull()
                        ?.let { date.atTime(it).atZone(ZONE).toInstant().toEpochMilli() }
                        ?.takeIf { it > s } ?: (s + 60 * 60 * 1000L)
                    s to e
                }
                val record = CalendarRecord(
                    title = event.optString("title").ifBlank { "Randevu" },
                    start = start,
                    end = end,
                    allDay = allDay,
                    location = event.optString("location"),
                    description = event.optString("description"),
                    // Keşif rengi: Google Takvim renk numarası 9.
                    color = if (kind == "kesif") "9" else null,
                )
                val missing = event.optJSONArray("missing")?.let { array ->
                    (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
                }.orEmpty()

                if (insertEvent(service, record)) {
                    val pattern = if (allDay) "d MMMM EEEE" else "d MMMM EEEE, HH:mm"
                    val day = date.atTime(java.time.LocalTime.MIDNIGHT).let {
                        if (allDay) it else LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(start), ZONE)
                    }.format(DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("tr")))
                    showAnswer(
                        buildString {
                            append("Yeşil temizlik takvimine eklendi:\n")
                            append(record.title).append(" · ").append(day)
                            if (record.description.isNotBlank()) append("\n\n").append(record.description)
                            if (missing.isNotEmpty()) {
                                append("\n\nEksik ya da şüpheli: ").append(missing.joinToString(", "))
                            }
                        },
                    )
                    // Kayıt konuşmanın parçası değil; "Son cevabını detaylandır" başka bir şeyi anlatırdı.
                    detailChip?.visibility = View.GONE
                    return@post
                }
                // İzin yoksa ya da iş takvimi telefonda bulunamadıysa kayıt
                // kişisel takvime girmesin: takvim uygulaması dolu açılıyor,
                // takvimi kullanıcı seçiyor.
                endLoading()
                val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, record.title)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                    .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, record.location)
                    .putExtra(CalendarContract.Events.DESCRIPTION, record.description)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                close(service)
                OverlayStyle.toast(service, "\"Yeşil temizlik\" takvimi bulunamadı; takvimi sen seç.")
                runCatching { service.startActivity(intent) }
                    .onFailure { OverlayStyle.toast(service, "Takvim uygulaması açılamadı.") }
            }
        }.start()
    }

    private class CalendarRecord(
        val title: String,
        val start: Long,
        val end: Long,
        val allDay: Boolean,
        val location: String,
        val description: String,
        val color: String?,
    )

    /** İş takvimine yazar; izin ya da takvim yoksa false. */
    private fun insertEvent(service: Context, record: CalendarRecord): Boolean = runCatching {
        if (ContextCompat.checkSelfPermission(service, Manifest.permission.WRITE_CALENDAR) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val calendar = businessCalendar(service) ?: return false
        fun values(withColor: Boolean) = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendar)
            put(CalendarContract.Events.TITLE, record.title)
            put(CalendarContract.Events.DTSTART, record.start)
            put(CalendarContract.Events.DTEND, record.end)
            if (record.allDay) {
                put(CalendarContract.Events.ALL_DAY, 1)
                put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            } else {
                put(CalendarContract.Events.EVENT_TIMEZONE, ZONE.id)
            }
            if (record.location.isNotBlank()) put(CalendarContract.Events.EVENT_LOCATION, record.location)
            if (record.description.isNotBlank()) put(CalendarContract.Events.DESCRIPTION, record.description)
            if (withColor && record.color != null) put(CalendarContract.Events.EVENT_COLOR_KEY, record.color)
        }
        val resolver = service.contentResolver
        // Renk anahtarı hesabın renk tablosunda yoksa kayıt reddediliyor;
        // o zaman renksiz yazılıyor, kayıt kaybolmuyor.
        val inserted = runCatching { resolver.insert(CalendarContract.Events.CONTENT_URI, values(true)) }.getOrNull()
            ?: resolver.insert(CalendarContract.Events.CONTENT_URI, values(false))
        inserted != null
    }.getOrDefault(false)

    /**
     * Firmanın "Yeşil temizlik" takvimi. İş kayıtları
     * kişisel takvime girmemeli; bu takvim yoksa null, kayıt yapılmıyor.
     */
    private fun businessCalendar(service: Context): Long? {
        val columns = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        )
        val where = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        service.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, columns, where, args, null)
            ?.use { c ->
                var byName: Long? = null
                while (c.moveToNext()) {
                    val owner = c.getString(2).orEmpty().lowercase(Locale.ROOT)
                    val account = c.getString(1).orEmpty().lowercase(Locale.ROOT)
                    val name = c.getString(3).orEmpty().lowercase(Locale.forLanguageTag("tr"))
                    // Takvimin kendi adı ya da sahibi olan hesabın adı.
                    if ("yeşil temizlik" in name || "yesiltemizlik" in owner || "yesiltemizlik" in account) {
                        byName = c.getLong(0)
                        break
                    }
                }
                return byName
            }
        return null
    }

    /**
     * İnternette arayarak cevap: OpenAI'nin yeni arayüzü ve web araması.
     * Ekranın yazısı ve varsa görüntüsü de gidiyor; soru ekrana dair olabilir.
     */
    private fun searchAnswer(work: Job, key: String, prompt: String): String {
        val text = intro(prompt)
        val content = JSONArray().put(JSONObject().put("type", "input_text").put("text", text))
        image?.let {
            content.put(
                JSONObject().put("type", "input_image").put("image_url", "data:image/jpeg;base64,$it"),
            )
        }
        val payload = JSONObject()
            .put("model", MODEL)
            .put("instructions", system())
            .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            .put("tools", JSONArray().put(JSONObject().put("type", "web_search")))
            .put("reasoning", JSONObject().put("effort", "low"))
        val request = Request.Builder()
            .url("https://api.openai.com/v1/responses")
            .header("Authorization", "Bearer $key")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        work.execute(request).use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val output = JSONObject(body).getJSONArray("output")
            val answer = StringBuilder()
            for (i in 0 until output.length()) {
                val item = output.getJSONObject(i)
                if (item.optString("type") != "message") continue
                val parts = item.optJSONArray("content") ?: continue
                for (j in 0 until parts.length()) {
                    val part = parts.getJSONObject(j)
                    if (part.optString("type") == "output_text") answer.append(part.optString("text"))
                }
            }
            check(answer.isNotBlank()) { "Boş cevap" }
            return answer.toString()
        }
    }

    private fun millis(text: String): Long? = runCatching {
        LocalDateTime.parse(text.trim().take(16), DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            .atZone(ZONE).toInstant().toEpochMilli()
    }.getOrNull()

    @Volatile
    private var appContext: Context? = null

    private fun system(): String {
        val now = LocalDateTime.now(ZONE)
        val day = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd EEEE HH:mm", Locale.forLanguageTag("tr")))
        val base = appContext?.let { ScreenAskSettings.instructions(it) } ?: ScreenAskSettings.DEFAULT_INSTRUCTIONS
        // Model ayrıntıya boğuyordu (kullanıcı 2026-12-07: "gereksiz cevaplar
        // veriyor"); önce kısa açıklama, ayrıntı Detaylandır'la.
        val notes = appContext?.let { ScreenAskSettings.memory(it) }.orEmpty()
        // Kullanıcının kalıcı notları en sonda ve en güçlü: önceki cevapları
        // beğenmeyince düzeltme olarak yazıyor (kullanıcı 2026-12-13).
        val memory = if (notes.isEmpty()) "" else
            " Kullanıcının kalıcı notları; her cevapta bunlara mutlaka uy, başka bir yönergeyle çelişirse notlar geçerli:\n" +
                notes.joinToString("\n") { "- $it" }
        return "$base $BRIEF Şu an: $day (Türkiye saati).$memory"
    }

    private var selectedText = ""

    /** Kart bu seçimle açıldı ve seçim daha sorulmadı. */
    private var selectionFresh = false

    /** Eldeki seçim için en son basılan hazır düğme. */
    private var selectionAction: ScreenAskSettings.Action? = null

    /** Ekranda kullanıcının seçtiği bir metin parçası varsa onu çıkarır. */
    private fun extractSelectedText(service: AccessibilityService): String {
        val deadline = android.os.SystemClock.uptimeMillis() + WALK_MS
        fun fromNode(node: AccessibilityNodeInfo?, depth: Int): String? {
            if (node == null || depth > 40 || android.os.SystemClock.uptimeMillis() > deadline) return null
            val text = node.text?.toString().orEmpty()
            val s = node.textSelectionStart
            val e = node.textSelectionEnd
            if (text.isNotEmpty() && s >= 0 && e > s && e <= text.length) {
                val part = text.substring(s, e).trim()
                if (part.isNotEmpty()) return part
            }
            for (i in 0 until node.childCount) {
                fromNode(runCatching { node.getChild(i) }.getOrNull(), depth + 1)?.let { return it }
            }
            return null
        }
        runCatching { service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()?.let { f ->
            fromNode(f, 0)?.let { return it }
        }
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
        for (r in roots) {
            fromNode(r, 0)?.let { return it }
        }
        return ""
    }

    /** İsteğin yazısı: önceki konuşma, yeni istek ve seçili metin (yoksa tüm ekran). */
    private fun intro(prompt: String): String = buildString {
        if (turns.isNotEmpty()) {
            append("Bu kartta daha önce konuşulanlar (yeni istek bunların devamı olabilir):\n")
            turns.forEach { (question, reply) ->
                append("Kullanıcı: ").append(question).append('\n')
                append("Sen: ").append(reply).append("\n\n")
            }
        }
        append("İstek: ").append(prompt).append("\n\n")
        if (selectedText.isNotBlank()) {
            append("Kullanıcı özellikle şu seçili metni soruyor; başka hiçbir bilgi eklemeden yalnız bu seçili kısım hakkında cevap ver:\n")
            append(selectedText)
        } else if (screen.isNotBlank()) {
            append("Ekrandaki yazı:\n").append(screen)
        }
    }

    private fun userContent(prompt: String): Any {
        val intro = intro(prompt)
        val picture = image ?: return intro
        return JSONArray()
            .put(JSONObject().put("type", "text").put("text", intro))
            .put(
                JSONObject().put("type", "image_url").put(
                    "image_url",
                    JSONObject().put("url", "data:image/jpeg;base64,$picture").put("detail", "high"),
                ),
            )
    }

    /** Yeni model reddederse eski modelle bir kez daha dener. */
    private fun complete(work: Job, key: String, system: String, user: Any, json: Boolean): String {
        val first = runCatching { call(work, key, MODEL, system, user, json) }
        return first.getOrElse { error ->
            if (error is Rejected) call(work, key, OLD_MODEL, system, user, json) else throw error
        }
    }

    private class Rejected(message: String) : IllegalStateException(message)

    private fun call(work: Job, key: String, model: String, system: String, user: Any, json: Boolean): String {
        val payload = JSONObject().apply {
            put("model", model)
            // Düşünen modelde düşünme kapalı: cevap birkaç saniyede gelsin.
            if (model.startsWith("gpt-6")) put("reasoning_effort", "none")
            if (json) put("response_format", JSONObject().put("type", "json_object"))
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user)),
            )
        }
        val request = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        work.execute(request).use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val reason = runCatching {
                    JSONObject(body).getJSONObject("error").getString("message")
                }.getOrDefault("HTTP ${response.code}")
                if (response.code in setOf(400, 404, 422)) throw Rejected("OpenAI: $reason")
                throw IllegalStateException("OpenAI: $reason")
            }
            return JSONObject(body).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content")
        }
    }

    private fun claudeKey(context: Context): String =
        context.getSharedPreferences("merkez_yapay_zeka", Context.MODE_PRIVATE)
            .getString("claude_key", null).orEmpty().trim()

    /** Anahtarlar ve modeller sayfasından seçilir; varsayılan Sonnet 5.5. */
    private fun askModel(context: Context): String =
        context.getSharedPreferences("merkez_yapay_zeka", Context.MODE_PRIVATE)
            .getString("ask_model", null)?.takeIf { it.isNotBlank() } ?: ASK_MODEL

    /** Cevabın içinden JSON nesnesi: model bazen başına bir cümle ya da ``` ekliyor. */
    private fun jsonPart(text: String): String {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        check(start >= 0 && end > start) { "Boş cevap" }
        return text.substring(start, end + 1)
    }

    /**
     * Claude ile cevap. Ekranın yazısı ve görüntüsü birlikte gidiyor.
     * [search] açıksa web araması aracı ekleniyor; arama uzun sürünce sunucu
     * turu 'pause_turn' ile bölüyor, o zaman aynı içerikle devam ediliyor.
     * Düşünme uyarlanır: basit soruda kısa, zor soruda uzun düşünüyor.
     */
    private fun claudeAnswer(
        work: Job,
        key: String,
        model: String,
        prompt: String,
        search: Boolean,
        json: Boolean,
    ): String {
        val content = JSONArray()
        image?.let {
            content.put(
                JSONObject().put("type", "image").put(
                    "source",
                    JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", it),
                ),
            )
        }
        val text = intro(prompt) + if (json) "\n\nYalnız JSON nesnesi yaz, başka hiçbir şey yazma." else ""
        content.put(JSONObject().put("type", "text").put("text", text))
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", content))
        val answer = StringBuilder()
        repeat(3) {
            val payload = JSONObject().apply {
                put("model", model)
                put("max_tokens", 16000)
                // Opus 5.5'te varsayılan 'medium'; ikisinde de açıkça veriliyor ki
                // cevap hem düşünülmüş hem birkaç saniyede gelsin.
                put("output_config", JSONObject().put("effort", "medium"))
                put("system", system())
                put("messages", messages)
                // Güvenlik süzgeci reddederse uygun modele kendiliğinden geçsin.
                put("fallbacks", "default")
                if (search) {
                    put(
                        "tools",
                        JSONArray().put(
                            JSONObject().put("type", "web_search_20260318").put("name", "web_search").put("max_uses", 3),
                        ),
                    )
                }
            }
            val request = Request.Builder()
                .url("https://api.anthropic.com/v1/messages")
                .header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
                .header("anthropic-beta", "server-side-fallback-2026-07-01")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            work.execute(request).use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val reason = runCatching {
                        val error = JSONObject(body).getJSONObject("error")
                        error.optString("type") + ": " + error.optString("message")
                    }.getOrDefault("HTTP ${response.code}")
                    throw IllegalStateException("Claude: HTTP ${response.code} $reason")
                }
                val reply = JSONObject(body)
                val stop = reply.optString("stop_reason")
                if (stop == "refusal") throw IllegalStateException("Claude: reddetti")
                val blocks = reply.optJSONArray("content") ?: JSONArray()
                for (i in 0 until blocks.length()) {
                    val block = blocks.getJSONObject(i)
                    if (block.optString("type") == "text") answer.append(block.optString("text"))
                }
                if (stop != "pause_turn") {
                    check(answer.isNotBlank()) { "Boş cevap" }
                    return answer.toString()
                }
                // Sunucu aramayı yarıda bıraktı: asistanın içeriğiyle aynen devam.
                messages.put(JSONObject().put("role", "assistant").put("content", blocks))
            }
        }
        check(answer.isNotBlank()) { "Boş cevap" }
        return answer.toString()
    }

    private fun apiKey(context: Context): String =
        context.getSharedPreferences("merkez_yapay_zeka", Context.MODE_PRIVATE)
            .getString("openai_key", null).orEmpty().trim()


    private const val CALENDAR = "takvim"

    /** Sonraki soruya eklenen en fazla soru-cevap sayısı. */
    private const val MAX_TURNS = 6
    private const val SIZE_PREFS = "merkez_ekrana_sor_boy"
    private const val KEY_CARD_CAP = "kart_boyu"

    /** Öğret aynı sayfada yeniden basılınca isteğe eklenen satır. */
    private const val LEARN_CONTINUE = "\n\nBu sayfada sana daha önce öğrettiklerin yukarıda. Onları tekrar etme; " +
        "ekrandaki yeni kısmı öncekilerin devamı olarak, önceki anlattıklarına bağlayarak öğret."

    /** Açılış en çok bu kadar sürüyor sayılıyor; sonra hareket yeniden deneyebiliyor. */
    private const val OPENING_MS = 3_000L

    /** Seçim ararken pencere ağacında gezme süresi; imleç ve kenarlar bu sırada duruyor. */
    private const val WALK_MS = 300L
    private const val READ_MS = 2_000L
    private const val CAPTURE_LIMIT_MS = 4_000L

    private const val BRIEF =
        "Cevabın kısa olsun: ekranda gördüğünü ya da sorulanı en çok 2-3 sade cümleyle açıkla; " +
            "istenmeyen ayrıntı, öneri, uyarı ya da ek bilgi ekleme. Çeviri ve düzeltme gibi isteklerde " +
            "metnin tamamını ver. Kullanıcı ayrıntı isterse o zaman ayrıntılı anlat."

    private const val TAG_QUESTION = "soru"
    private const val TAG_ANSWER = "cevap"

    private val ACTIONS = listOf(
        "Çevir" to "Ekrandaki yabancı dildeki yazıyı Türkçeye çevir. Yalnız çeviriyi yaz.",
        "Cevap yaz" to "Bu bir yazışmaysa son gelen mesaja kısa, kibar, doğal bir Türkçe cevap taslağı yaz. Yalnız cevabı yaz.",
        // "Takvime ekle" kaldırıldı (kullanıcı 2026-12-05); kod yerinde duruyor.
    )
    // "Ekran ajanı" burada değil: bir soru değil başka karta geçiş, kartta ayrı düğme.


    private const val DAY_MILLIS = 86_400_000L

    /**
     * Takvim kaydının biçimi: Yeşil Temizlik'in takvim yönergesinin kaydı
     * yazan kısmı. Kontrol listeleri, bilinen müşteriler ve panel adımları
     * burada yok; bu düğme yalnız ekrandakinden tek bir kayıt çıkarıyor.
     */
    private const val CALENDAR_RULES = """Ekrandaki iş, keşif ya da hatırlatmayı Yeşil Temizlik takvim biçiminde tek kayıt olarak çıkar. Yalnız JSON döndür:
{"found": true, "kind": "is|kesif|hatirlatma", "date": "YYYY-MM-DD", "start": "HH:MM", "end": "HH:MM", "title": "", "location": "", "description": "", "missing": []}
Hiçbir şey yoksa {"found": false}.

kind: temizlik işi "is" (tam gün, saat yazma), keşif "kesif", diğerleri "hatirlatma" (saatli).
title:
- İş: "[Semt/İlçe] [kişi sayısı]", ör. "Göktürk 2". Kişi sayısı yoksa tutardan tahmin: ~12.000 ₺ → 2, ~15.000 ₺ → 3, ~20.000 ₺ → 4.
- Keşif: "KEŞİF [Semt]".
description (paragraflar arasında boş satır):
1. Kişi: "Ad Telefon", ör. "Ayşe Hanım 0532 000 00 00". Telefon 0XXX XXX XX XX biçiminde; +90, parantez temizlenir.
2. Adres: firma varsa ilk satır "Firma adı - X"; sonra "[Mahalle] Mah. [Sokak] Sk. No: [..] [İlçe]" (cadde ise "Cad.", ikisi birden değil); sonra "[Site/Apt/Plaza] · Blok X · Kat X · Daire X" (yalnız olanlar).
3. İş: "İş türü · oda · m² · tutar ₺", ör. "Boş Daire Temizliği · 3+1 · 120 m² · 18000 ₺". Ev/daire işinde iş türü yoksa "Boş Daire Temizliği". Firma varsa tutara " (+KDV)" eklenir; daire işinde KDV yazılmaz.
4. "──────────" çizgisinin altına notlar (özel saat, müşterinin istekleri, harita linki).
Adres kuralları: "İstanbul" ve posta kodu yazılmaz; No'dan sonra virgül yok; "No: 9/7" ise "No: 9" ve bina satırında "Daire 7"; site/plaza adı bina satırına.
location: yalnız "[Mahalle] Mah. [Cadde/Sokak] No:[..] [İlçe]"; site, blok, kat, daire, firma yazılmaz.
Bilmediğini uydurma: mahalle, telefon, m², oda, tutar gibi eksik ya da emin olmadığın alanları boş bırak ve "missing" listesine kısa adıyla yaz."""

    private const val ASK_MODEL = "claude-sonnet-5-5"
    private const val KEEP_MS = 30 * 60_000L
    private const val MODEL = "gpt-6-luna"
    private const val OLD_MODEL = "gpt-4o-mini"
    private val ZONE: ZoneId = ZoneId.of("Europe/Istanbul")

    private const val MAX_CHARS = 12_000
    private const val MAX_DEPTH = 80
    private const val MAX_IMAGE_SIDE = 1600

    private val IBAN = Regex("TR\\d{2}(?:\\s?\\d{4}){5}\\s?\\d{2}", RegexOption.IGNORE_CASE)
    private val CARD = Regex("\\b(?:\\d[ -]?){15,18}\\d\\b")

    // Paket adında geçince "banka ya da ödeme" sayılanlar. Kısa olanlar
    // yalnız tam parça olarak: "ing" her "messaging"de geçerdi.
    private val LONG_NAMES = listOf(
        "bank", "banka", "ziraat", "enpara", "katilim", "finans", "garanti", "akbank",
        "isbank", "yapikredi", "vakif", "halkbank", "denizbank", "kuveyt", "albaraka",
        "papara", "paycell", "odeabank", "sekerbank", "fibabanka", "wallet",
        // İş Bankası'nın İşCep'i paket adında "isbank" taşımıyor (com.pozitron.iscep
        // olduğu tahmin ediliyor); cep/mobil şube adları da ekleniyor.
        "iscep", "pozitron", "cepsube", "mobilsube",
    )
    private val SHORT_NAMES = setOf("teb", "ing", "qnb", "ykb", "pay")

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}

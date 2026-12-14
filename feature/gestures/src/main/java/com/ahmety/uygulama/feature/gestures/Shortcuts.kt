package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import org.json.JSONArray
import org.json.JSONObject

/** Kısayolun ne yaptığı. */
enum class ShortcutKind { APP, CALL, WHATSAPP, SYSTEM }

/**
 * Çubuktaki tek bir kısayol.
 *
 * [value] türüne göre değişiyor: uygulamada paket adı, aramada ve
 * WhatsApp'ta telefon numarası, sistemde eylemin adı. Tek alanda
 * tutuluyor çünkü üçü de bir metin ve ayrı alanlar boş kalırdı.
 */
data class Shortcut(val kind: ShortcutKind, val value: String, val label: String) {
    /** Yer kaydının anahtarı: ad değişse de aynı kısayol aynı yerde kalsın. */
    val id: String get() = "${kind.name}:$value"
}

/**
 * Kısayolların kaydı.
 *
 * İmlecin ayarlarıyla aynı dosyada duruyor: ikisi de aynı servisin işi ve
 * servis zaten o dosyayı dinliyor, kısayol değişince listeyi tazelemek
 * için ayrı bir yol açmaya gerek kalmıyor.
 */
class ShortcutStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(QuickCursorSettings.PREFS_NAME, Context.MODE_PRIVATE)

    var items: List<Shortcut>
        get() = decode(prefs.getString(KEY, "").orEmpty())
        set(value) {
            prefs.edit().putString(KEY, encode(value)).apply()
        }

    fun add(item: Shortcut) {
        items = items + item
    }

    fun removeAt(index: Int) {
        val removed = items.getOrNull(index)
        items = items.filterIndexed { i, _ -> i != index }
        removed?.let { gone -> if (items.none { it.id == gone.id }) setPosition(gone, null) }
    }

    /**
     * Paneldeki simge boyutu (dp). Kullanıcı 2026-12-13: "boyutlar
     * özelleştirilebilir olmalı".
     */
    var iconSizeDp: Int
        get() = prefs.getInt(KEY_ICON, ICON_DEFAULT).coerceIn(ICON_MIN, ICON_MAX)
        set(value) {
            prefs.edit().putInt(KEY_ICON, value.coerceIn(ICON_MIN, ICON_MAX)).apply()
        }

    /**
     * Kendiliğinden dizilen simgeler arasındaki boşluk (dp; kullanıcı
     * 2026-12-13: "simge aralık boyutunu seçebilelim"). Elle taşınanlar
     * olduğu yerde kalıyor.
     */
    var iconGapDp: Int
        get() = prefs.getInt(KEY_GAP, GAP_DEFAULT).coerceIn(GAP_MIN, GAP_MAX)
        set(value) {
            prefs.edit().putInt(KEY_GAP, value.coerceIn(GAP_MIN, GAP_MAX)).apply()
        }

    /**
     * Elle taşınan kısayolların yerleri (kullanıcı 2026-12-13: "elle serbest
     * taşıyabilmeliyim, otomatik sıralama olmasın"). Yer, panelin sağ alt
     * köşesine uzaklık: sağ elin başparmağı oradan dönüyor ve ekran eni
     * değişse de simge köşeye göre aynı yerde kalıyor.
     */
    fun positions(): Map<String, FreePlacement.Spot> = runCatching {
        val json = JSONObject(prefs.getString(KEY_SPOTS, null) ?: return emptyMap())
        json.keys().asSequence().mapNotNull { key ->
            val pair = json.optJSONArray(key) ?: return@mapNotNull null
            if (pair.length() < 2) return@mapNotNull null
            key to FreePlacement.Spot(pair.optInt(0), pair.optInt(1))
        }.toMap()
    }.getOrDefault(emptyMap())

    fun setPosition(item: Shortcut, spot: FreePlacement.Spot?) {
        val json = runCatching { JSONObject(prefs.getString(KEY_SPOTS, null) ?: "{}") }.getOrDefault(JSONObject())
        if (spot == null) json.remove(item.id) else json.put(item.id, JSONArray().put(spot.right).put(spot.bottom))
        prefs.edit().putString(KEY_SPOTS, json.toString()).apply()
    }

    /** Bütün yerleri unutur; kısayollar yeniden sağ alttan dizilir. */
    fun clearPositions() {
        prefs.edit().remove(KEY_SPOTS).apply()
    }

    /** Sırayı değiştirir; çubukta soldan sağa bu sırayla diziliyorlar. */
    fun move(from: Int, to: Int) {
        val list = items.toMutableList()
        if (from !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(from))
        items = list
    }

    private fun encode(list: List<Shortcut>): String {
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject()
                    .put("k", item.kind.name)
                    .put("v", item.value)
                    .put("l", item.label),
            )
        }
        return array.toString()
    }

    private fun decode(raw: String): List<Shortcut> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val row = array.optJSONObject(i) ?: return@mapNotNull null
                val kind = runCatching { ShortcutKind.valueOf(row.optString("k")) }.getOrNull()
                    ?: return@mapNotNull null
                // Kaldırılmış sistem kısayolu (ör. Yazı görüntüsü) çubukta ölü düğme olarak kalmasın.
                if (kind == ShortcutKind.SYSTEM && row.optString("v") !in SYSTEM) return@mapNotNull null
                Shortcut(kind, row.optString("v"), row.optString("l"))
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val KEY = "shortcuts"
        const val KEY_ICON = "kisayol_simge"
        const val KEY_SPOTS = "kisayol_yerleri"
        const val ICON_MIN = 36
        const val ICON_MAX = 64
        const val ICON_DEFAULT = 48
        const val KEY_GAP = "kisayol_aralik"
        const val GAP_MIN = 0
        const val GAP_MAX = 24
        const val GAP_DEFAULT = 2

        /** Sistem kısayolları: saklanan ad → ekranda görünen ad. */
        val SYSTEM: Map<String, String> = linkedMapOf(
            "last_app" to "Önceki uygulama",
            "clipboard" to "Pano",
            "ask_screen" to "Ekrana sor",
            "screen_agent" to "Ekran ajanı",
            "numbers" to "Numaralar",
            "notifications" to "Bildirimler",
            "quick_settings" to "Hızlı ayarlar",
            "recents" to "Son uygulamalar",
            "home" to "Ana ekran",
            "back" to "Geri",
            "screenshot" to "Ekran görüntüsü",
            "lock" to "Kilitle",
            "power" to "Güç menüsü",
        )
    }
}

/**
 * Kısayolu çalıştırır.
 *
 * Uygulama ve WhatsApp yeni görevde açılıyor: çağıran bir servis, görevi
 * olmayan bir yerden etkinlik başlatmanın tek yolu bu.
 *
 * Arama tuş takımını numarayla açıyor, aramayı kendisi başlatmıyor:
 * doğrudan arama ayrı bir izin istiyor ve yanlışlıkla açılan bir panelin
 * telefon etmesi istenecek bir şey değil.
 */
internal fun runShortcut(service: AccessibilityService, item: Shortcut): Boolean {
    UpdatePing.kick(service)
    return runShortcutItem(service, item)
}

private fun runShortcutItem(service: AccessibilityService, item: Shortcut): Boolean = when (item.kind) {
    ShortcutKind.APP -> {
        val ok = launchPackage(service, item.value)
        // Kısayoldan açılan uygulama "önceki uygulama" listesine doğrudan
        // yazılıyor. Liste sistemin pencere haberlerinden kuruluyor; bazı
        // uygulamalar (bankalar) pencerelerini olağan dışı açtığı için o
        // haber gerçek bir ekran sayılmıyor, uygulama listeye hiç girmiyordu.
        // Açan biziz, açıldığını biliyoruz.
        if (ok) AppHistory.promote(service, item.value)
        ok
    }

    ShortcutKind.CALL -> start(
        service,
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:${item.value}")),
    )

    ShortcutKind.WHATSAPP -> start(
        service,
        // wa.me WhatsApp'ın kendi adresi; numara başındaki artı ve
        // boşluklar olmadan isteniyor.
        Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://wa.me/${item.value.filter { it.isDigit() }}"),
        ),
    )

    // Önceki uygulama bir sistem eylemi değil, bizim tuttuğumuz sıradan
    // geliyor; o yüzden ötekilerden ayrı duruyor.
    ShortcutKind.SYSTEM -> if (item.value == "last_app") {
        switchToLastApp(service)
    } else if (item.value == "recents") {
        openRecents(service)
    } else if (item.value == "clipboard") {
        // Kısayol paneli kapandıktan sonra açılsın ki odak alttaki uygulamadan alınabilsin.
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ ClipboardPanel.open(service) }, 220L)
        true
    } else if (item.value == "numbers") {
        // Panel kapandıktan sonra okunuyor; panelin kendi yazıları karışmasın.
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ ScreenNumbers.open(service) }, 250L)
        true
    } else if (item.value == "ask_screen") {
        // Panel az önce kapandı; hemen okunursa ekranda hâlâ panelin
        // kendisi görünüyor sayılabiliyor.
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ ScreenAsk.open(service) }, 250L)
        true
    } else if (item.value == "screen_agent") {
        // Panel kapandıktan sonra açılıyor ki ajan kendi kısayol panelimizi okumasın.
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ ScreenAgent.open(service) }, 250L)
        true
    } else {
        val action = when (item.value) {
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "screenshot" -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            "lock" -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            "power" -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
            else -> null
        }
        action != null && runCatching { service.performGlobalAction(action) }.getOrDefault(false)
    }
}

/**
 * Bir önceki uygulamaya geçer.
 *
 * Açılış niyeti uygulamanın kendi simgesine dokunmakla aynı: varsa duran
 * görevi öne getiriyor, kaldığın yerden devam ediyorsun.
 */
internal fun switchToLastApp(service: AccessibilityService): Boolean {
    val target = AppCarousel.nextTarget(service)
    if (target == null) {
        // Sessizce hiçbir şey olmaması, bozuk sanılıyordu. Liste ancak
        // uygulamalar arasında gezindikçe doluyor; bunu söylemek yetiyor.
        OverlayStyle.toast(service, "Geçilecek önceki uygulama yok.")
        return false
    }
    // Hemen bir önceki uygulamaya dönülüyorsa sistemin kendi hızlı geçişi
    // kullanılıyor: son uygulamalar iki kez. Sistem görevi bırakıldığı
    // hâliyle öne getiriyor — Drive'ın PDF okuyucusu gibi uygulamanın
    // içinde ayrı açılan pencereler de dahil. Paket adıyla açmak o
    // pencereyi değil uygulamanın ana ekranını getiriyordu.
    val previous = AppHistory.snapshot(service, 2).getOrNull(1)
    // Ana ekrandayken de sistemin geçişi: sistem kapatılan uygulamayı bilir, biz bilemiyoruz.
    // Paket adıyla açınca son uygulamalardan atılmış WhatsApp yeniden açılıyordu (kullanıcı 2026-12-14).
    val ok = if ((target == previous || AppHistory.isAtHome()) && QuickCursorSettings(service).systemQuickSwitch) {
        quickSwitch(service, target)
    } else {
        launchPackage(service, target)
    }
    if (ok) AppHistory.promote(service, target)
    // Geçiş anında yapılıyor, şerit arkasından geliyor: hangi uygulamaya
    // geçildiğini ve öncekileri gösteriyor, istenirse başka birine
    // dokunulabiliyor. Beklemeden geçmek ilkesi bozulmasın diye şerit
    // seçimi beklemiyor.
    if (ok) AppCarousel.show(service)
    return ok
}

/**
 * Uygulamayı ana ekrandaki simgesine dokunulmuş gibi açar.
 *
 * Paket yöneticisinin verdiği açılış niyetinde paket adı da yazılı ve bu,
 * niyeti uygulamanın açık görevini başlatan niyetten farklı kılıyor.
 * Android ikisini aynı saymayınca görevi öne getirmek yerine giriş ekranını
 * görevin üstüne yeniden açıyordu: WhatsApp'ta sohbetten ana listeye
 * düşülmesi bundandı. Simgenin gönderdiği niyetle birebir aynı olunca
 * görev olduğu gibi öne geliyor.
 */
internal fun launchPackage(
    service: AccessibilityService,
    name: String,
    options: android.os.Bundle? = null,
): Boolean {
    val component = service.packageManager.getLaunchIntentForPackage(name)?.component
        ?: return false
    // Önce başlatıcıların yolu: sistem açık görevi öne getiriyor, ikinci görev açılmıyor
    // (kullanıcı 2026-12-14: son uygulamalarda aynı uygulama iki kez).
    val la = service.getSystemService(android.content.pm.LauncherApps::class.java)
    if (la != null && runCatching {
            la.startMainActivity(component, android.os.Process.myUserHandle(), null, options)
        }.isSuccess
    ) return true
    val intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    return runCatching { service.startActivity(intent, options) }.isSuccess
}

/** Son uygulamalar tuşuna hızlıca iki kez basmak: sistemin önceki uygulamaya geçişi. */
private fun quickSwitch(service: AccessibilityService, target: String): Boolean {
    val opened = runCatching {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
    }.getOrDefault(false)
    if (!opened) return false
    val main = Handler(Looper.getMainLooper())
    // Ekran açılmadan ikinci basış gelirse sistem onu ilkinin parçası
    // sayıp kapatıyor; kısa bir bekleme gerekiyor.
    main.postDelayed({
        runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) }
    }, QUICK_SWITCH_DELAY_MS)
    // Bazı telefonlarda (Honor/MagicOS) ikinci basış işlemiyor: son
    // uygulamalar ekranı açık kalıp "havada" duruyordu (kullanıcı
    // 2026-12-14). Biraz sonra hâlâ hedefte değilsek uygulama doğrudan açılıyor.
    main.postDelayed({
        val front = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        // Okunamıyorsa (ekranını gizleyen banka uygulaması) son uygulamalar
        // ekranı değildir; boşuna yeniden açılmıyor. Yalnız son uygulamalar ekranı
        // havada kaldıysa hedef açılıyor: sistem başka bir uygulamaya geçtiyse doğrusu o.
        // Önceden her farklı uygulamada hedef zorla açılıyor, kapatılan WhatsApp'a
        // gitmekte ısrar ediliyordu (kullanıcı 2026-12-14).
        if (front != null && front != target) {
            if (AppHistory.isRecentsHost(service, front)) {
                launchPackage(service, target)
            } else {
                // Listeye sistemin geçtiği uygulama yazılıyor, bir sonraki geçiş doğru yere gitsin.
                AppHistory.promote(service, front)
                // Hedef artık kapalı sayılır; liste onu öne çıkarmasın.
                AppHistory.forget(service, target)
            }
        }
    }, QUICK_SWITCH_DELAY_MS + QUICK_SWITCH_CHECK_MS)
    return true
}

private const val QUICK_SWITCH_DELAY_MS = 280L
private const val QUICK_SWITCH_CHECK_MS = 650L

private fun start(service: AccessibilityService, intent: Intent): Boolean {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { service.startActivity(intent) }.isSuccess
}

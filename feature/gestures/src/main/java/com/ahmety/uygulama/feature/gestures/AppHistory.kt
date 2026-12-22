package com.ahmety.uygulama.feature.gestures

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Process
import android.view.inputmethod.InputMethodManager

/**
 * Hangi uygulamanın ne zaman önde olduğunun kaydı.
 *
 * "Önceki uygulamaya geç" için var. Sistemin son uygulamalar listesi
 * dışarıdan okunamıyor; o listeyi ekrana açıp ikinci kartına dokunmaya
 * çalışmak ise tahminden ibaret — kartın yeri, sayısı, animasyonun bitip
 * bitmediği bilinmiyor. Rastgele uygulama açılması, bazen hiç açılmaması
 * bundan.
 *
 * Burada tahmin yok: erişilebilirlik servisi zaten her pencere değişiminde
 * hangi uygulamanın öne geldiğini söylüyor, sırayı ondan tutuyoruz.
 *
 * Sıra diske de yazılıyor. İlk sürümde yalnız bellekteydi: yeni sürüm
 * kurulunca ya da telefon servisi yeniden başlatınca liste sıfırlanıyor
 * ve iki uygulama arasında gidip gelmeden geçiş hiçbir şey yapmıyordu.
 */
/** Önceki uygulama hedefini seçer: ana ekranda ilk kayıt, değilse öndekinden farklı en yeni. */
internal fun pickPreviousApp(recent: List<String>, frontApp: String?, atHome: Boolean): String? {
    if (recent.isEmpty()) return null
    if (atHome) return recent.firstOrNull()
    if (frontApp != null) return recent.firstOrNull { it != frontApp }
    return recent.getOrNull(1)
}

internal object AppHistory {

    private val recent = ArrayList<String>()
    private var loaded = false

    // Paket yöneticisine giden sorular; her pencere değişiminde yeniden
    // sormamak için cevapları saklanıyor.
    private val launchable = HashMap<String, Boolean>()
    private val activities = HashMap<String, Boolean>()


    /**
     * Öne gelen pencere.
     *
     * [className] kendi uygulamamızı ayırt etmek için: Merkez'in ana ekranı
     * gerçek bir uygulama ve listede yeri var, ama imleç, kısayol kartı ve
     * seçim penceresi de Merkez'in pencereleri. İlk sürüm Merkez'i toptan
     * dışarıda bırakıyordu; kısayolu Merkez'de ekleyip başka uygulamaya
     * geçince listede tek uygulama kalıyor, "önceki" bulunamıyordu.
     */
    @Synchronized
    fun record(context: Context, packageName: String?, className: String?, title: String = "") {
        load(context)
        homeSeen = false
        val name = accept(context, packageName, className, title)
            ?.takeUnless { HiddenApps.contains(context, it) }
        if (name == null) {
            // Ana ekrana dönmek Google'daki kalışı bitirir; saat işlemeye devam edince bir
            // anlık Google, ana ekranda geçen süreyle gerçek kullanım sayılıyordu.
            if (homeSeen) leaveGoogleForHome(context)
            return
        }
        // Google bir an görünüp gidince sayılmıyor (kullanıcı 2026-12-18: "önceki uygulamaya
        // basınca Google'a gidiyor"): ana ekranın arama çubuğu, Asistan, kilit açılışı gibi
        // anlarda Google'ın gerçek ekranı bir saniyeliğine öne geliyor. Ancak kullanıcı orada
        // en az birkaç saniye kaldıysa, bir sonraki uygulamadan önce listeye giriyor.
        if (name == GOOGLE_APP) {
            if (googleSince == 0L) googleSince = System.currentTimeMillis()
            return
        }
        commitGoogle(context)
        pushFront(context, name)
    }

    /** Google'ın öne geldiği an; 0 ise önde değil. */
    private var googleSince = 0L

    private fun commitGoogle(context: Context) {
        val since = googleSince
        googleSince = 0L
        if (since > 0L && System.currentTimeMillis() - since >= GOOGLE_MIN_MS) pushFront(context, GOOGLE_APP)
    }

    /** Google'dan ana ekrana dönüldü: yeterince kalındıysa listeye girer, "ana ekrandayız" bozulmaz. */
    private fun leaveGoogleForHome(context: Context) {
        commitGoogle(context)
        atHome = true
    }

    /** Son [accept] çağrısı bir ana ekran penceresi gördü mü. [atHome] Google açıkken de doğru kalabiliyor. */
    private var homeSeen = false

    private fun markHome() {
        atHome = true
        homeSeen = true
    }

    /** Pencere listeye girecekse girecek paketin adı, girmeyecekse null. */
    private fun accept(context: Context, packageName: String?, className: String?, title: String): String? {
        val raw = packageName?.takeIf { it.isNotBlank() } ?: return null
        val window = className?.takeIf { it.isNotBlank() } ?: return null
        // Chrome'dan ana ekrana eklenen uygulama (Yeşil Temizlik gibi) ayrı
        // bir paket olarak kuruluyor ama penceresi Chrome'un. Liste ona
        // "Chrome" yazıyordu; burada kurulu web uygulamasının kendisi
        // bulunup o yazılıyor, geçiş de onu açıyor.
        if (".webapps." in window) {
            return webApkFor(context, title)?.also { lastWebApk = it }
        }
        // Chrome'un tarayıcı penceresi dışındaki pencereleri (web uygulaması
        // açıkken araya giren iç ekranlar, özel sekmeler) sayılmıyor: ilk
        // sürüm web uygulamasını doğru yazıyor, hemen ardından gelen bu
        // haberler listenin başına yine "Chrome" koyuyordu.
        //
        // Pencere adına değil pakete bakılıyor: web uygulamasının içinden
        // "android.widget..." gibi adsız pencereler de geliyor. Adı
        // bulunamayan pencereler sayılmaya başlayınca bunlar Chrome olarak
        // yazılıp Yeşil Temizlik'i listeden itiyordu.
        if ((window.startsWith("org.chromium.") || isChrome(raw)) &&
            !window.endsWith("ChromeTabbedActivity")
        ) return null
        val name = raw
        // Yalnız gerçek bir ekran öne geldiğinde sayılıyor.
        //
        // Pencere değişimi klavyede, açılır menüde, diyalogda da geliyor.
        // İlk sürüm "açılabilir mi" diye bakıyordu ve Gboard'un ayarlar
        // simgesi olduğu için klavye bu testi geçiyordu: yazı yazılan her
        // uygulamadan sonra listeye Gboard giriyor, geçiş onun ayarlarını
        // açıyordu. Pencerenin sınıfı o paketin bir etkinliği mi diye
        // sormak bunların hepsini bir seferde eliyor.
        if (!isActivity(context, name, window)) return null
        if (isSystemTool(name)) return null
        if (name in keyboards(context)) return null
        // MyUygulama'nın kendisi de bir ana ekran uygulaması (başlatıcısı var); aşağıdaki
        // ana ekran elemesi onu da eliyordu ve geçiş MyUygulama'ya hiç dönmüyordu
        // (kullanıcı 2026-12-19). Uygulamanın ekranı sayılıyor, başlatıcısı ana ekran.
        if (name == context.packageName) {
            if (window.endsWith(".MainActivity")) return name
            if (window.endsWith("LauncherActivity")) markHome()
            return null
        }
        // Ana ekran uygulaması (Smart Launcher vb.) sayılmıyor: sayılınca
        // geçiş, bulunduğun uygulamayla ana ekran arasında gidip geliyordu.
        if (name in launchers(context) || window.endsWith(FALLBACK_HOME)) {
            markHome()
            return null
        }
        // Merkez'in kendi pencerelerinden yalnız ana ekran sayılıyor; seçim
        // penceresi başka bir uygulamanın üstünde açılıyor, ona geçilmez.
        if (name == context.packageName && !window.endsWith(".MainActivity")) return null
        if (!isLaunchable(context, name)) return null
        return name
    }

    /**
     * Sistemin kullanım kaydından gelen öne geçişleri listeye işler.
     *
     * Erişilebilirlik haberi her uygulamadan gelmiyor: Android 14'ten beri
     * bankalar (Enpara) ekranlarını erişilebilirlik servislerinden
     * gizleyebiliyor, o uygulama hiç açılmamış gibi görünüyordu. Haber
     * kaçınca listenin başında artık önde olmayan bir uygulama kalıyor,
     * geçiş de bazen şu an açık olan uygulamayı yeniden açıp hiçbir şey
     * yapmamış gibi duruyordu.
     *
     * Kullanım kaydı ise her öne gelişi saati saatine tutuyor ve bankalar
     * onu gizleyemiyor. "Kullanım erişimi" izni verildiyse son kayıttan bu
     * yana olanlar sırasıyla yeniden oynatılıyor; sonuçta listenin başı
     * gerçekten öndeki uygulama oluyor. İzin yoksa erişilebilirlik
     * haberleri tek başına çalışmaya devam ediyor.
     */
    private fun syncUsage(context: Context) {
        val now = System.currentTimeMillis()
        // Bir geçiş bu listeyi art arda birkaç kez soruyor (hedef, şerit,
        // başa alma); her biri sisteme gidip kaydı okuyunca dokunuş ile
        // geçiş arasında takılma hissediliyordu. Yarım saniye içinde
        // kayıtta işe yarar bir değişiklik olmuyor.
        if (now - lastSync < SYNC_GAP_MS) return
        lastSync = now
        if (!hasUsageAccess(context)) return
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return
        val from = usageSince.takeIf { it > 0L } ?: (now - FIRST_LOOK_MS)
        val events = runCatching { manager.queryEvents(from, now) }.getOrNull() ?: return
        val event = UsageEvents.Event()
        var last = 0L
        var changed = false
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            last = event.timeStamp
            // Google'ı kullanım kaydı değil yalnız erişilebilirlik haberi yazıyor: kayıtta
            // ekranda hiç görünmeyen bir anlık öne gelişler de var ve hangisinin gerçek
            // olduğu buradan ayırt edilemiyor. Google ekranını erişilebilirlikten gizlemiyor.
            if (event.packageName == GOOGLE_APP) continue
            val name = accept(context, event.packageName, event.className, "")
                ?.takeUnless { HiddenApps.contains(context, it) } ?: continue
            atHome = false
            if (recent.firstOrNull() == name) continue
            recent.remove(name)
            recent.add(0, name)
            changed = true
        }
        // Sınır "şimdi" değil son görülen kaydın hemen sonrası: kayıt
        // birkaç milisaniye geç yazılabiliyor, "şimdi"den başlasak
        // tam o anda öne gelen uygulama kaybolurdu.
        if (last > 0L) usageSince = last + 1
        else if (usageSince == 0L) usageSince = from
        if (changed) {
            while (recent.size > MAX) recent.removeAt(recent.size - 1)
            save(context)
        }
    }

    private var usageSince = 0L
    private var lastSync = 0L

    /**
     * Şu an ana ekranda mıyız.
     *
     * Ana ekran listeye girmiyor (girince geçiş uygulamayla ana ekran
     * arasında gidip geliyordu). Ama o zaman ana ekrandayken listenin başı
     * az önce çıkılan uygulama kalıyor ve "önceki" ondan da öncekine
     * götürüyordu; yanlışlıkla ana ekrana düşüp geri dönmek istenen
     * uygulamaya değil. Ana ekrandayken önceki, listenin başı.
     */
    private var atHome = false

    /** Ana ekranda mıyız (son öne gelen pencere ana ekran uygulamasıydı). */
    fun isAtHome(): Boolean = atHome

    /** Geçilecek uygulama: ana ekrandaysak az önce çıkılan, değilsek öndekinden farklı en yeni. */
    @Synchronized
    fun previous(context: Context, frontPkg: String? = null): String? {
        load(context)
        syncUsage(context)
        // Kullanıcı şu an Google'daysa ve yeterince kaldıysa o da sıraya giriyor.
        if (googleSince > 0L && frontPkg != GOOGLE_APP) commitGoogle(context)
        // Google öndeyken önceki, Google dışındaki en yeni: ana ekrandan açılınca "ana
        // ekrandayız" doğru kalıyor ve listenin başı Google'ın kendisi olabiliyor.
        if (frontPkg == GOOGLE_APP) return recent.firstOrNull { it != GOOGLE_APP }
        val onHome = atHome || (frontPkg != null && frontPkg != context.packageName && frontPkg in launchers(context))
        val frontApp = if (onHome || frontPkg == null) null else appFor(context, frontPkg)?.takeIf { it in recent }
        return pickPreviousApp(recent, frontApp, onHome)
    }

    /**
     * Son uygulamalar paneli için liste: en son kullanılandan başlayarak.
     * Şu an içinde olunan uygulama yok; ana ekrandaysak liste başından.
     */
    @Synchronized
    fun others(context: Context, count: Int): List<String> {
        load(context)
        syncUsage(context)
        return recent.drop(if (atHome) 0 else 1).take(count)
    }

    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun pushFront(context: Context, name: String) {
        atHome = false
        if (recent.firstOrNull() == name) return
        recent.remove(name)
        recent.add(0, name)
        while (recent.size > MAX) recent.removeAt(recent.size - 1)
        save(context)
    }

    /**
     * Chrome penceresinin hangi kurulu web uygulamasına ait olduğu.
     *
     * Kurulu web uygulamaları "org.chromium.webapk." ile başlayan paketler.
     * Tek tane varsa o; birden fazlaysa pencere başlığı uygulamanın adıyla
     * eşleşen. Bulunamazsa kayıt yapılmıyor — yanlış uygulamayı yazmaktan iyi.
     */
    // Bütün kurulu uygulamaları çekmek ağır; web uygulaması açıkken her
    // pencere değişiminde yeniden çekmek takılmaya yol açıyordu. Yeni web
    // uygulaması nadiren kuruluyor, servis yeniden başlayınca liste tazeleniyor.
    private var webApks: List<android.content.pm.ApplicationInfo>? = null
    private var lastWebApk: String? = null

    private fun isChrome(name: String) =
        name == "com.android.chrome" || name.startsWith("com.chrome.") || name.startsWith("org.chromium.chrome")

    private fun webApkFor(context: Context, title: String): String? = runCatching {
        val packages = context.packageManager
        val apps = webApks ?: packages.getInstalledApplications(0)
            .filter { it.packageName.startsWith("org.chromium.webapk.") }
            .filter { isLaunchable(context, it.packageName) }
            .also { webApks = it }
        if (apps.size == 1) return@runCatching apps.first().packageName
        val wanted = title.trim().lowercase()
        // Kullanım kaydında pencere başlığı yok; birden fazla web uygulaması
        // kuruluysa en son başlığından tanınan web uygulaması alınıyor.
        // Önceden burada kayıt düşüyordu.
        if (wanted.isEmpty()) return@runCatching lastWebApk?.takeIf { last -> apps.any { it.packageName == last } }
        apps.firstOrNull {
            val label = packages.getApplicationLabel(it).toString().trim().lowercase()
            label.isNotEmpty() && (wanted.contains(label) || label.contains(wanted))
        }?.packageName
    }.getOrNull()

    /**
     * Geçilecek uygulama; yoksa null.
     *
     * Her zaman bir önceki: iki uygulama arasında gidip geliniyor.
     *
     * İlk sürüm kısa sürede tekrarlanan geçişte listede bir adım daha
     * geriye gidiyordu (alt-tab'ı basılı tutmak gibi). Pratikte hızlı
     * basınca üçüncü uygulamaya düşülüyor, geri dönmek için beklemek
     * gerekiyordu; istenen bu değildi.
     *
     * Geçilen uygulama burada hemen listenin başına alınıyor. Sistemin
     * "öne geldi" haberini beklemek, hemen ardından basılan ikinci geçişin
     * eski sırayı görmesi demekti.
     */
    @Synchronized
    fun switchTarget(context: Context): String? {
        load(context)
        syncUsage(context)
        val target = recent.getOrNull(1) ?: return null
        recent.remove(target)
        recent.add(0, target)
        save(context)
        return target
    }

    /** Son [count] uygulama, en yenisi başta. */
    @Synchronized
    fun snapshot(context: Context, count: Int): List<String> {
        load(context)
        syncUsage(context)
        return recent.take(count)
    }

    /**
     * Uygulamayı listeden çıkarır.
     *
     * Bir uygulamanın son uygulamalardan kaydırılıp kapatıldığını Android
     * başka uygulamalara söylemiyor; kapatılanı kendiliğinden bilmenin yolu
     * yok. Şeritte uzun basınca buraya geliniyor.
     */
    @Synchronized
    fun forget(context: Context, name: String) {
        load(context)
        syncUsage(context)
        if (recent.remove(name)) save(context)
    }

    /**
     * Öndeki pencerenin paketinden listedeki uygulama. Chrome'dan kurulan
     * web uygulamasının penceresi Chrome'a ait görünüyor; listenin başı o
     * web uygulamasıysa Chrome değil o sayılıyor.
     */
    @Synchronized
    fun appFor(context: Context, pkg: String?): String? {
        load(context)
        syncUsage(context)
        val first = recent.firstOrNull()
        if (pkg != null && pkg.startsWith("org.chromium.webapk.")) return pkg
        return if (pkg != null && isChrome(pkg) && first != null && first.startsWith("org.chromium.webapk.")) first else pkg
    }

    /** Uygulama şu an listede mi; kapatılan uygulama yeniden açılınca listeye dönüyor. */
    @Synchronized
    fun isListed(context: Context, name: String): Boolean {
        load(context)
        syncUsage(context)
        return name in recent
    }

    /**
     * Önde olduğu bilindiği hâlde listeye girmeyen uygulama mı: henüz sayılmamış Google
     * ya da kullanıcının gizlediği bir uygulama. Panel bunun yerine listenin başını "açık" saymasın.
     */
    fun isUnlistedFront(context: Context, front: String?): Boolean =
        front != null && (front == GOOGLE_APP || HiddenApps.contains(context, front))

    /** Listeyi boşaltır; [keep] (panelde açık görünen uygulama) listedeyse kalıyor. */
    @Synchronized
    fun clearOthers(context: Context, keep: String?) {
        load(context)
        val kept = keep?.takeIf { it in recent }
        recent.clear()
        kept?.let { recent.add(it) }
        save(context)
    }

    /** Seçilen uygulamayı listenin başına alır; şeritten seçilince. */
    @Synchronized
    fun promote(context: Context, name: String) {
        load(context)
        // Önce kayıt işleniyor: sonradan işlenseydi geçişten önceki eski
        // öne gelişler, az önce başa alınan uygulamanın önüne geçerdi.
        syncUsage(context)
        atHome = false
        recent.remove(name)
        recent.add(0, name)
        save(context)
    }

    /**
     * Pencere o uygulamanın tam ekran bir ekranı mı.
     *
     * Etkinlik olması yetmiyor: widget'tan açılan "hızlı ekle" kutuları
     * (Microsoft To Do gibi) de birer etkinlik. Onlar uygulamayı açmıyor,
     * ama listeye girip geçişte uygulamayı boş yere getiriyorlardı. Onları
     * ayıran şey ekranın üstünde yüzmeleri ya da arkayı göstermeleri.
     *
     * Önceki sürüm "son uygulamalarda görünmesin" diyen her ekranı da
     * eliyordu. Banka uygulamaları (Ziraat Katılım) güvenlik için tam
     * bunu istiyor; banka hiç sayılmıyordu. Artık o işaret tek başına
     * yetmiyor, yanında saydam/yüzen pencere de olmalı.
     *
     * Sınıfı paket yöneticisinde bulunamayan pencere de sayılıyor: bazı
     * uygulamalar ekran adını gizliyor ya da pencere bir iç görünüm adıyla
     * geliyor. Klavye ve ana ekran zaten ayrıca eleniyor.
     */
    private fun isActivity(context: Context, name: String, window: String): Boolean =
        activities.getOrPut("$name/$window") {
            // Google uygulaması ana ekranın arama çubuğunda, Discover akışında ve Asistan'da
            // adı paket yöneticisinde olmayan saydam pencereler açıyor; her biri "Google açıldı"
            // sayılınca önceki uygulama hep Google'a gidiyordu (kullanıcı 2026-12-16, Honor).
            // Google yalnız gerçek, saydam olmayan bir ekranıyla sayılıyor.
            val google = name == GOOGLE_APP
            val info = runCatching {
                context.packageManager.getActivityInfo(ComponentName(name, window), 0)
            }.getOrNull() ?: return@getOrPut !google
            val overlay = windowFlag(context, name, info, android.R.attr.windowIsFloating)
            if (overlay) return@getOrPut false
            val translucent = windowFlag(context, name, info, android.R.attr.windowIsTranslucent)
            if (google && translucent) return@getOrPut false
            val excluded = info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0
            // Banka uygulamaları tam ekran ama FLAG_EXCLUDE_FROM_RECENTS taşıyor;
            // yalnız saydam pencereyle birlikteyse (ekran görüntüsü, açılır kutu vb.) ele.
            !(excluded && translucent)
        }

    /**
     * Ekran görüntüsü, ekran kaydı, el feneri gibi sistem araçları. Bazıları
     * kendini son uygulamalardan gizlemiyor ve açılabilir görünüyor; adından
     * tanınıyor. Ayarlar gibi gerçek sistem uygulamaları etkilenmiyor.
     */
    private fun isSystemTool(name: String): Boolean =
        name == "com.android.systemui" || SYSTEM_TOOL_WORDS.any { it in name.lowercase() }

    private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

    private val SYSTEM_TOOL_WORDS = listOf(
        "screenshot", "scrollshot", "longshot", "screenrecord", "screencapture",
        "screenrecorder", "flashlight", "torch",
    )

    private fun windowFlag(context: Context, name: String, info: ActivityInfo, attr: Int): Boolean = runCatching {
        val theme = info.themeResource.takeIf { it != 0 } ?: info.applicationInfo.theme
        if (theme == 0) return@runCatching false
        val other = context.createPackageContext(name, 0)
        val attrs = other.theme.apply { applyStyle(theme, true) }
            .obtainStyledAttributes(intArrayOf(attr))
        try {
            attrs.getBoolean(0, false)
        } finally {
            attrs.recycle()
        }
    }.getOrDefault(false)

    /**
     * Telefondaki klavyeler.
     *
     * Etkinlik testi klavye penceresini zaten eliyor; bu ikinci kat, eski
     * sürümün diske yazdığı listeden Gboard'u temizlemek için de lazım.
     */
    private fun keyboards(context: Context): Set<String> {
        keyboardCache?.let { return it }
        val found = runCatching {
            val manager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            manager.inputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        keyboardCache = found
        return found
    }

    // Klavye listesi süreç boyunca bir kez soruluyor; her pencere
    // değişiminde sisteme gitmeye değmez, yeni klavye nadiren kurulur.
    private var keyboardCache: Set<String>? = null

    private fun launchers(context: Context): Set<String> {
        launcherCache?.let { return it }
        val found = runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.queryIntentActivities(home, 0)
                // Ayarlar'ın içinde açılış sırasında duran boş bir "ana ekran" var; onun yüzünden
                // Ayarlar'ın tamamı ana ekran sayılıp listeye hiç girmiyordu.
                .filterNot { it.activityInfo?.name?.endsWith(FALLBACK_HOME) == true }
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        }.getOrDefault(emptySet())
        launcherCache = found
        return found
    }

    private var launcherCache: Set<String>? = null

    private fun isLaunchable(context: Context, name: String): Boolean =
        launchable.getOrPut(name) {
            runCatching {
                context.packageManager.getLaunchIntentForPackage(name) != null
            }.getOrDefault(false)
        }

    // Ayrı dosya: imlecin ayar dosyasına yazılsaydı, servis o dosyayı
    // dinlediği için her uygulama geçişinde katmanını baştan kurardı.
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val skip = keyboards(context) + (launchers(context) - context.packageName)
        // Bir kez: eski sürümün anlık Google kayıtları listeden çıkıyor; yoksa düzeltmeden
        // sonra da bir süre listede kalıp geçişi Google'a götürürdü.
        val purgeGoogle = !prefs(context).getBoolean(KEY_GOOGLE_PURGED, false)
        prefs(context).getString(KEY, "").orEmpty()
            .split('\n')
            .filter { it.isNotBlank() && it !in skip && !isSystemTool(it) }
            .filterNot { purgeGoogle && it == GOOGLE_APP }
            .forEach { if (it !in recent) recent.add(it) }
        if (purgeGoogle) {
            prefs(context).edit().putBoolean(KEY_GOOGLE_PURGED, true).apply()
            save(context)
        }
    }

    private fun save(context: Context) {
        prefs(context).edit().putString(KEY, recent.joinToString("\n")).apply()
    }

    private const val MAX = 12

    // Servis yeniden başlayınca kullanım kaydına ne kadar geriye bakılacağı.
    // Altı saat ilk geçişte binlerce kaydı taramak demekti; liste zaten
    // diskte duruyor, yalnız aradaki boşluğu doldurmak yetiyor.
    private const val FIRST_LOOK_MS = 30L * 60 * 1000
    private const val SYNC_GAP_MS = 500L


    private const val PREFS = "merkez_app_history"
    private const val KEY = "recent"
    private const val KEY_GOOGLE_PURGED = "google_temizlendi_v2"
    private const val GOOGLE_MIN_MS = 3_000L
    private const val FALLBACK_HOME = "FallbackHome"
}

/** Ekran görüntüsü önizlemesi şu an açık mı; açıkken Merkez'in katmanları çekiliyor. */
internal object SystemUi {
    @Volatile
    var covering = false
}

/**
 * Son uygulamalarda ve önceki uygulama geçişinde hiç gösterilmeyecek
 * uygulamalar. Bazı paketler (BeyinDostu gibi) kendi başına açılan bir
 * uygulama değil ama ekranda pencere açtığı için listeye giriyordu;
 * kullanıcı bunları buradan seçiyor.
 */
object HiddenApps {
    private const val PREFS = "merkez_app_history"
    private const val KEY = "hidden"

    @Volatile
    private var cache: Set<String>? = null

    fun all(context: Context): Set<String> = cache ?: context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getStringSet(KEY, emptySet()).orEmpty().toSet()
        .also { cache = it }

    fun contains(context: Context, pkg: String) = pkg in all(context)

    /** Gizlenen uygulama listeden de hemen çıkıyor. */
    fun set(context: Context, packages: Set<String>) {
        cache = packages.toSet()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY, packages.toSet()).apply()
        packages.forEach { AppHistory.forget(context, it) }
    }
}

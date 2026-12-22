package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.view.Display

/**
 * Uygulamaların son ekranının küçük görüntüsü; son uygulamalar panelinde
 * simgenin yanında içerik de görünsün diye.
 *
 * Android başka uygulamaların görev resmini dışarı vermiyor. Bu yüzden bir
 * uygulama öne geldikten kısa süre sonra ekranın görüntüsü alınıp küçültülerek
 * saklanıyor: bellekte ve uygulamanın kendi önbelleğinde. Uygulama listeden
 * çıkınca, liste temizlenince ya da panel kapatılınca siliniyor.
 * Banka gibi görüntü vermeyen uygulamalarda simge gösteriliyor.
 */
object AppThumbnails {

    private val handler = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(MAX_ITEMS) {}
    private var lastShot = 0L
    private var pending: Runnable? = null

    /** Tam ekran görüntüyü kopyalayıp küçültmek ana iş parçacığında o anki hareketi takıltıyordu. */
    private val worker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }

    /**
     * Uygulamanın son görüntüsü. Bellekte yoksa diskten: önceden yalnız
     * bellekte tutuluyordu; her güncellemede ve yeniden başlatmada siliniyor,
     * kartlar simgeyle kalıyordu. Diskteki yer Merkez'in kendi önbelleği,
     * başka uygulamalar okuyamıyor.
     */
    fun get(context: android.content.Context, pkg: String): Bitmap? = cache.get(pkg)
        ?: runCatching {
            val file = fileFor(context, pkg)
            if (!file.exists()) null else android.graphics.BitmapFactory.decodeFile(file.path)
        }.getOrNull()
            // Eski sürümün küçük (360 px) görüntüsü büyütülünce tırtıklı; uygulama
            // bir dahaki açılışta yeniden çekilene dek simge gösteriliyor.
            ?.takeIf { it.width >= RecentAppsPanel.cardWidthPx(context) * 9 / 10 }
            ?.also { cache.put(pkg, it) }

    fun forget(context: android.content.Context, pkg: String) {
        cache.remove(pkg)
        runCatching { fileFor(context, pkg).delete() }
    }

    /** Bütün görüntüleri siler; [keep] listede kalan (açık) uygulamanınki, o kalıyor. */
    fun clear(context: android.content.Context, keep: String? = null) {
        val kept = keep?.let { cache.get(it) }
        cache.evictAll()
        if (keep != null && kept != null) cache.put(keep, kept)
        runCatching {
            folder(context).listFiles()?.filter { it.name != "$keep.jpg" }?.forEach { it.delete() }
        }
    }

    private fun folder(context: android.content.Context) = java.io.File(context.cacheDir, "son_uygulamalar")

    private fun fileFor(context: android.content.Context, pkg: String) =
        java.io.File(folder(context).apply { mkdirs() }, "$pkg.jpg")

    private fun save(context: android.content.Context, pkg: String, bitmap: Bitmap) {
        Thread {
            runCatching {
                fileFor(context, pkg).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            }
        }.start()
    }

    /**
     * Bir pencere değişiminden sonra çağrılıyor. Ekranın yerleşmesi
     * bekleniyor; art arda gelen değişimlerde yalnız sonuncusu çekiliyor.
     */
    fun schedule(service: AccessibilityService) {
        pending?.let { handler.removeCallbacks(it) }
        val run = Runnable { capture(service) }
        pending = run
        handler.postDelayed(run, SETTLE_MS)
    }

    /**
     * Ekranı şimdi çeker. [onDone] çekilen görüntüyle çağrılıyor; çekilemezse
     * (sınır, güvenli pencere, eski sürüm) elde ne varsa onunla.
     */
    fun capture(service: AccessibilityService, retried: Boolean = false, onDone: ((Bitmap?) -> Unit)? = null) {
        val top = AppHistory.snapshot(service, 1).firstOrNull()
        val rawPkg = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        // WebAPK (Yeşil Temizlik vb.) pencerelerinde rootInActiveWindow bazen
        // Chrome'u ya da null dönebiliyor; listenin başı WebAPK ise onu koru.
        val pkg = AppHistory.appFor(service, rawPkg)
            ?: top?.takeIf { it.startsWith("org.chromium.webapk.") }
        val fallback: () -> Unit = { onDone?.invoke(pkg?.let { get(service, it) }) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return note(service, "Android 11 altı: çekilemez").let { fallback() }
        if (pkg == null) return note(service, "Atlandı: öndeki uygulama bilinmiyor ($rawPkg)").let { fallback() }
        // Kendi overlay panellerimiz açıkken onların görüntüsünü çekmeyelim.
        if (RecentAppsPanel.showing || ClipboardPanel.showing) return fallback()
        // Sistem erişilebilirlik görüntüsünü saniyede bir ile sınırlıyor.
        val now = SystemClock.uptimeMillis()
        if (now - lastShot < MIN_GAP_MS) return fallback()
        if (top != pkg) return note(service, "Atlandı: sıra başı $top, öndeki $pkg").let { fallback() }
        lastShot = now
        runCatching {
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                worker,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        val small = runCatching {
                            val full = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching null
                            // Kartın gerçek genişliği: daha küçük saklanıp büyütülünce
                            // yazılar tırtıklı görünüyordu (kullanıcı 2026-12-06).
                            val width = RecentAppsPanel.cardWidthPx(service).coerceIn(THUMB_MIN_WIDTH, full.width)
                            val height = full.height * width / full.width
                            Bitmap.createScaledBitmap(full, width, height, true).also {
                                if (it !== full) full.recycle()
                            }
                        }.getOrNull()
                        buffer.close()
                        // Gerisi ana iş parçacığında: [onDone] paneli kuruyor.
                        handler.post {
                            if (small != null) {
                                cache.put(pkg, small)
                                save(service, pkg, small)
                                note(service, "Çekildi: $pkg")
                            } else {
                                note(service, "Çekildi ama görüntü işlenemedi: $pkg")
                            }
                            onDone?.invoke(small ?: get(service, pkg))
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        handler.post {
                            note(service, "Telefon reddetti: $pkg, ${errorName(errorCode)}")
                            // "Çok sık" ret: bazı telefonlar (Samsung) sınırı daha
                            // sıkı uyguluyor; bir kez biraz sonra yeniden deneniyor.
                            if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT && !retried && onDone == null) {
                                handler.postDelayed({ capture(service, retried = true) }, RETRY_MS)
                            }
                            fallback()
                        }
                    }
                },
            )
        }.onFailure {
            note(service, "Çekim hatası: ${it.javaClass.simpleName}")
            fallback()
        }
    }

    private fun errorName(code: Int): String = when (code) {
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR -> "iç hata (1)"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "yetki yok (2)"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "çok sık (3)"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> "ekran geçersiz (4)"
        5 -> "pencere geçersiz (5)"
        6 -> "güvenli pencere, uygulama izin vermiyor (6)"
        else -> "kod $code"
    }

    /**
     * Son görüntü denemelerinin kısa kaydı; Sorun giderme'de gösteriliyor.
     * Bazı telefonlarda (arkadaşın Samsung'u, kullanıcı 2026-12-10) kartlarda
     * hiç görüntü çıkmıyordu; sebebi tahmin değil bu kayıttan okunsun.
     */
    private fun note(context: android.content.Context, line: String) {
        val prefs = context.getSharedPreferences(LOG_PREFS, android.content.Context.MODE_PRIVATE)
        val time = java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.forLanguageTag("tr")).format(java.util.Date())
        val lines = (listOf("$time  $line") + prefs.getString(LOG_KEY, "").orEmpty().lines().filter { it.isNotBlank() }).take(LOG_LINES)
        prefs.edit().putString(LOG_KEY, lines.joinToString("\n")).apply()
    }

    /** Sorun giderme için: son denemeler, en yenisi üstte. */
    fun log(context: android.content.Context): String =
        context.getSharedPreferences(LOG_PREFS, android.content.Context.MODE_PRIVATE).getString(LOG_KEY, "").orEmpty()

    private const val MAX_ITEMS = 12
    private const val RETRY_MS = 1_500L
    private const val LOG_PREFS = "merkez_kucuk_resim"
    private const val LOG_KEY = "kayit"
    private const val LOG_LINES = 12
    private const val THUMB_MIN_WIDTH = 360
    private const val SETTLE_MS = 900L
    private const val MIN_GAP_MS = 1_200L
}

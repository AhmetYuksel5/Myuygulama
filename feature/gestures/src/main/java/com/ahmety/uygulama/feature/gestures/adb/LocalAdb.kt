package com.ahmety.uygulama.feature.gestures.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.ahmety.uygulama.feature.gestures.AccessibilityGuard
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.android.AdbMdns
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Telefonun kendi "Kablosuz hata ayıklama"sına bağlanan ADB istemcisi.
 *
 * Shizuku'nun yaptığı işin uygulama içindeki karşılığı (kullanıcı 2026-12-11:
 * "Shizuku yüklemeye gerek kalmadan"). Bir kez eşleşince bilgisayardan ADB ile
 * verilen komutları uygulama kendisi çalıştırabiliyor; son uygulamalarda
 * kapatılan uygulama `am force-stop` ile gerçekten kapanıyor.
 *
 * Kablosuz hata ayıklama telefon yeniden başlayınca kapanıyor. İlk bağlantıda
 * uygulama kendine WRITE_SECURE_SETTINGS izni veriyor; sonra gerektiğinde
 * ayarı kendisi açıyor, yeniden eşleşmek gerekmiyor (anahtar aynı kaldıkça
 * telefon bu uygulamayı tanıyor).
 *
 * Bütün çağrılar ağ işi yapıyor; ana iş parçacığından çağrılmamalı.
 */
object LocalAdb {

    private const val TAG = "YerelAdb"
    private const val PREFS = "merkez_yerel_adb"
    private const val KEY_PAIRED = "eslesti"
    private const val KEY_PORT = "kapi"
    private const val IDLE_CLOSE_MS = 20_000L
    private const val DISCOVER_TIMEOUT_MS = 15_000L
    private const val FAILURE_MEMORY_MS = 2 * 60_000L

    /** Komutlar sırayla; aynı bağlantıdan iki akış aynı anda açılmasın. */
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var manager: Manager? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Bir kez eşleşildi mi. Bağlantının o an açık olduğunu söylemez. */
    fun isPaired(context: Context): Boolean = prefs(context).getBoolean(KEY_PAIRED, false)

    /** Kablosuz eşleşme Android 11'de geldi; daha eskisinde bu yol yok. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    private fun manager(context: Context): Manager =
        manager ?: synchronized(this) {
            manager ?: Manager(context.applicationContext).also { manager = it }
        }

    /**
     * Eşleştirme penceresindeki altı haneli kodla eşleşir. Pencere açıkken
     * çağrılmalı: eşleştirme kapısı yalnız o sırada ilan ediliyor.
     */
    fun pair(context: Context, code: String): Result<Unit> = runCatching {
        check(supported) { "Bu Android sürümünde kablosuz eşleşme yok." }
        val port = discover(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING)
            ?: error("Eşleştirme penceresi bulunamadı. Kodu gösteren pencere açık kalmalı.")
        val ok = manager(context).pair(port, code.trim())
        check(ok) { "Eşleşme olmadı; kod yanlış olabilir." }
        prefs(context).edit().putBoolean(KEY_PAIRED, true).apply()
        // Bağlanıp kalıcı izni hemen alıyoruz: kablosuz hata ayıklama şu an
        // açık, telefon yeniden başlayınca kapanacak.
        if (connect(context)) grantSecureSettings(context)
        scheduleIdleClose(context.applicationContext)
    }

    /** Wi-Fi bağlı mı; Android kablosuz hata ayıklamayı Wi-Fi olmadan açmıyor. */
    fun hasWifi(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    /** Bağlantı açık değilse açar. Kablosuz hata ayıklama kapalıysa ve izin varsa önce onu açar. */
    @Synchronized
    fun connect(context: Context): Boolean {
        if (!supported || !isPaired(context)) return false
        if (!hasWifi(context)) {
            lastError = "Wi-Fi bağlı değil."
            return false
        }
        val adb = manager(context)
        if (adb.isConnected) return true
        enableWirelessDebugging(context)
        // 1) Son bağlanılan kapı. Kablosuz hata ayıklama yeniden başlamadıkça
        //    değişmiyor; duyuru beklemeden saniyeden kısa sürede bağlanıyor.
        val cached = prefs(context).getInt(KEY_PORT, 0)
        if (cached > 0 && tryPort(context, adb, cached)) return true
        // 2) mDNS duyurusu. Kitaplığın kendi araması duyuruyu yalnız telefonun
        //    Wi-Fi adresinden gelirse kabul ediyor; kapıyı kendimiz bulup
        //    telefonun kendisine (127.0.0.1) bağlanıyoruz. Sistem özelliğindeki
        //    kapıyı okumak uygulamalara kapalı (SELinux).
        discover(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT)?.let { if (tryPort(context, adb, it)) return true }
        // 3) Duyuru yalnız hata ayıklama açıldığı anda kesin geliyor (sanal
        //    telefonda sonra hiç gelmedi). İzin varsa kapatıp açıp yeniden bakıyoruz.
        if (hasSecureSettings(context)) {
            val resolver = context.contentResolver
            runCatching {
                Settings.Global.putInt(resolver, "adb_wifi_enabled", 0)
                Thread.sleep(1_500)
                Settings.Global.putInt(resolver, "adb_wifi_enabled", 1)
            }
            discover(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT)?.let { if (tryPort(context, adb, it)) return true }
        }
        if (lastError.isBlank()) lastError = "Kablosuz hata ayıklama kapalı ya da Wi-Fi yok."
        failedAt = SystemClock.elapsedRealtime()
        failedNetwork = networkId(context)
        return false
    }

    // Bağlantı baştan sona denenip kurulamadıysa ne zaman ve hangi ağda.
    @Volatile
    private var failedAt = 0L
    @Volatile
    private var failedNetwork = 0L

    private fun networkId(context: Context): Long = runCatching {
        context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork?.networkHandle
    }.getOrNull() ?: 0L

    /**
     * Az önce aynı ağda denenip olmadı mı. Olmayan bir bağlantıyı aramak yarım dakika sürüyor ve
     * kablosuz hata ayıklamayı kapatıp açıyor; "Tümünü temizle"de bu her uygulama için baştan
     * yapılıyor, sıra dakikalarca bitmiyordu.
     */
    private fun recentlyFailed(context: Context): Boolean =
        failedAt > 0L && networkId(context) == failedNetwork &&
            SystemClock.elapsedRealtime() - failedAt < FAILURE_MEMORY_MS

    private fun tryPort(context: Context, adb: Manager, port: Int): Boolean {
        val ok = runCatching { adb.connect(port) }
            .onFailure { lastError = it.message ?: it.javaClass.simpleName; Log.w(TAG, "kapı $port olmadı", it) }
            .getOrDefault(false)
        if (ok) {
            lastError = ""
            failedAt = 0L
            prefs(context).edit().putInt(KEY_PORT, port).apply()
        }
        return ok
    }

    /** Son bağlantı hatası; bildirimde gösteriliyor. */
    @Volatile
    var lastError: String = ""
        private set

    /** Eşleşmiş durumda bağlantıyı dener ve kalıcı izni yeniden ister. */
    fun check(context: Context): Boolean {
        val ok = connect(context)
        if (ok) grantSecureSettings(context)
        scheduleIdleClose(context.applicationContext)
        return ok
    }

    /** Kabuk komutu; çıktısını döner, bağlanılamazsa null. */
    fun shell(context: Context, command: String): String? {
        if (!connect(context)) return null
        return runCatching {
            manager(context).openStream("shell:$command").use { stream ->
                // Komut bitince karşı taraf akışı kapatıyor; kitaplık bunu
                // okuma sırasında "Stream closed" hatası olarak bildiriyor. Akış
                // kapandıysa bu hata değil, çıktının sonu.
                val out = java.io.ByteArrayOutputStream()
                val input = stream.openInputStream()
                val buffer = ByteArray(4096)
                try {
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                } catch (e: java.io.IOException) {
                    if (!stream.isClosed) throw e
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.onFailure {
            Log.w(TAG, "komut çalışmadı: $command", it)
            // Kopmuş bağlantı bir sonraki çağrıda yeniden kurulsun.
            runCatching { manager(context).disconnect() }
        }.getOrNull()
    }

    /**
     * Uygulamayı tamamen kapatır. Sonuç arka planda geliyor: kapatılamazsa
     * (eşleşme yok, Wi-Fi yok) [onFallback] çağrılıyor ki eski yol denensin.
     *
     * [stillClosed]: bağlanmak saniyeler, bazen yarım dakika sürüyor; kullanıcı bu arada
     * uygulamayı yeniden açtıysa kapatılmıyor, önündeki ekran ve yazdığı gitmesin.
     */
    fun forceStop(context: Context, pkg: String, stillClosed: () -> Boolean = { true }, onFallback: () -> Unit) {
        val app = context.applicationContext
        executor.execute {
            if (recentlyFailed(app)) {
                if (stillClosed()) onFallback()
                return@execute
            }
            if (!connect(app)) {
                if (stillClosed()) onFallback()
                scheduleIdleClose(app)
                return@execute
            }
            // force-stop uygulamayı durduruyor ama telefonun kendi son
            // uygulamalar listesindeki kartı silmiyor (kullanıcı 2026-12-11:
            // "Gmail kapanmış gözüküyor ama telefonun kendi listesinde duruyor").
            // Kart bir "görev"; numarası dumpsys'ten okunup `am stack remove`
            // ile siliniyor. Komut Android 13-16 kaynağında var.
            val recents = shell(app, "dumpsys activity recents")
            if (!stillClosed()) {
                scheduleIdleClose(app)
                return@execute
            }
            val removes = taskIdsOf(recents.orEmpty(), pkg).joinToString("") { "am stack remove $it; " }
            val done = shell(app, "${removes}am force-stop $pkg") != null
            if (!done) onFallback()
            scheduleIdleClose(app)
        }
    }

    /**
     * Paketin son uygulamalar görevleri. dumpsys çıktısında her görev
     * "* Recent #0: Task{… #12 type=standard …}" satırıyla başlıyor; altındaki
     * intent / origActivity / mActivityComponent / realActivity satırlarından
     * biri paketi söylüyor.
     */
    internal fun taskIdsOf(dump: String, pkg: String): List<Int> {
        val ids = mutableListOf<Int>()
        var current: Int? = null
        var standard = false
        dump.lineSequence().forEach { line ->
            val head = TASK_HEAD.find(line)
            if (head != null) {
                current = head.groupValues[1].toIntOrNull()
                standard = head.groupValues[2] == "standard"
                return@forEach
            }
            val id = current ?: return@forEach
            if (!standard) return@forEach
            val owner = COMPONENT.find(line)?.groupValues?.get(1)
            if (owner == pkg) {
                ids += id
                current = null
            }
        }
        return ids.distinct()
    }

    private val TASK_HEAD = Regex("""Recent #\d+: Task\{\S+ #(\d+) type=(\w+)""")
    private val COMPONENT = Regex("""(?:cmp=|origActivity=|mActivityComponent=|realActivity=\{?)([\w.]+)/""")

    /**
     * Bağlantı iş bitince kapanıyor. Açık ADB bağlantısı ve açık kablosuz hata
     * ayıklama için telefon kalıcı bildirim gösteriyor ("bağlandı", "bağlantı
     * koptu"; kullanıcı 2026-12-11). Bir süre komut gelmezse bağlantı kesiliyor
     * ve izin varsa kablosuz hata ayıklama kapatılıyor; sonraki kapatmada
     * yeniden açılıp bağlanılıyor (birkaç saniye).
     */
    private val idle = Executors.newSingleThreadScheduledExecutor()

    @Volatile
    private var idleTask: java.util.concurrent.ScheduledFuture<*>? = null

    private fun scheduleIdleClose(context: Context) {
        idleTask?.cancel(false)
        idleTask = idle.schedule({ executor.execute { close(context) } }, IDLE_CLOSE_MS, TimeUnit.MILLISECONDS)
    }

    private fun close(context: Context) {
        runCatching { manager?.disconnect() }
        if (!hasSecureSettings(context)) return
        // Sorun giderme'de "açık kalsın" denmişse kablosuz hata ayıklama kullanıcının; kapatılmaz.
        if (AccessibilityGuard.keepWirelessAdb(context)) return
        runCatching { Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", 0) }
    }

    /** Kendi son uygulamalar paneli kapatılınca: bağlantı ve kablosuz hata ayıklama hemen kapanıyor. */
    fun shutdown(context: Context) {
        // Hiç eşleşilmediyse açık olan kablosuz hata ayıklamayı bu uygulama açmamıştır.
        if (!isPaired(context)) return
        idleTask?.cancel(false)
        val app = context.applicationContext
        executor.execute { close(app) }
    }

    /**
     * Uygulamanın kendine kalıcı ayar izni vermesi. Bununla hem kablosuz hata
     * ayıklamayı kendisi açabiliyor hem de kapanan erişilebilirlik servisini
     * geri açabiliyor (o özellik bu izni zaten bekliyordu). MIUI'de "USB hata
     * ayıklama (Güvenlik ayarları)" kapalıysa reddediliyor; force-stop yine çalışır.
     */
    private fun grantSecureSettings(context: Context) {
        if (hasSecureSettings(context)) return
        val out = shell(context, "pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        Log.i(TAG, "izin: ${out?.take(200)}")
    }

    private fun hasSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    private fun enableWirelessDebugging(context: Context) {
        if (!hasSecureSettings(context)) return
        val resolver = context.contentResolver
        runCatching {
            if (Settings.Global.getInt(resolver, "adb_wifi_enabled", 0) != 1) {
                Settings.Global.putInt(resolver, "adb_wifi_enabled", 1)
            }
        }
    }

    /** mDNS ile ilan edilen kapıyı bekler. */
    private fun discover(context: Context, type: String): Int? {
        val latch = CountDownLatch(1)
        var found: Int? = null
        val mdns = AdbMdns(context.applicationContext, type) { _, port ->
            if (port > 0 && found == null) {
                found = port
                latch.countDown()
            }
        }
        mdns.start()
        try {
            latch.await(DISCOVER_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } finally {
            mdns.stop()
        }
        return found
    }

    /**
     * Bağlantı yöneticisi. Anahtar ve sertifika uygulamanın kendi klasöründe;
     * telefon eşleşmeyi bu anahtarla tanıyor, silinirse yeniden eşleşmek gerekir.
     */
    private class Manager(context: Context) : AbsAdbConnectionManager() {

        private val privateKey: PrivateKey
        private val certificate: Certificate

        init {
            api = Build.VERSION.SDK_INT
            val dir = File(context.filesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "anahtar.pk8")
            val certFile = File(dir, "sertifika.der")
            val loaded = runCatching {
                val key = KeyFactory.getInstance("RSA")
                    .generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(certFile.inputStream())
                key to cert
            }.getOrNull()
            if (loaded != null) {
                privateKey = loaded.first
                certificate = loaded.second
            } else {
                val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                val now = System.currentTimeMillis()
                val name = X500Name("CN=MyUygulama")
                val holder = JcaX509v3CertificateBuilder(
                    name,
                    BigInteger.valueOf(now),
                    Date(now - TimeUnit.DAYS.toMillis(1)),
                    Date(now + TimeUnit.DAYS.toMillis(365L * 30)),
                    name,
                    pair.public,
                ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
                privateKey = pair.private
                certificate = JcaX509CertificateConverter().getCertificate(holder)
                keyFile.writeBytes(privateKey.encoded)
                certFile.writeBytes(certificate.encoded)
            }
        }

        override fun getPrivateKey(): PrivateKey = privateKey
        override fun getCertificate(): Certificate = certificate
        override fun getDeviceName(): String = "MyUygulama"
    }
}

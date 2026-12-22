package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reklam engelleyici: telefonun DNS sorgularını AdGuard'ın reklam engelleyen
 * sunucusuna götüren aç/kapat (kullanıcı 2026-12-18: "aç kapat bizim
 * uygulamadan yapılsın; ADB'yi karıştırmadan, herkes kurabilsin").
 *
 * Özel DNS ayarını değiştirmek özel izin (ADB) istiyor. Onun yerine yalnız
 * DNS'i taşıyan yerel bir VPN: telefon bir kez "bağlantı isteği" sorar, başka
 * izin gerekmez. Tünele yalnız sahte DNS adresine giden trafik giriyor; öbür
 * her şey olduğu gibi internete gidiyor, hız ve pil etkilenmiyor.
 */
class AdBlockDns : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    // Dört iş parçacığı azdı: zayıf çekimde dört cevap kaybolunca hepsi beklemeye geçiyor,
    // telefonda hiçbir ad çözülmüyordu.
    private val pool = ThreadPoolExecutor(24, 24, 30L, TimeUnit.SECONDS, LinkedBlockingQueue())
        .apply { allowCoreThreadTimeOut(true) }

    /** AdGuard susup ağın kendi DNS'i cevap verdikçe artıyor. */
    private val misses = AtomicInteger()

    /** Dışarıdaki DNS'e izin vermeyen ağ ve oraya kadar onun kendi DNS'inin önce sorulacağı an. */
    @Volatile
    private var ownDnsNetwork = 0L

    @Volatile
    private var ownDnsUntil = 0L

    @Volatile
    private var networkDns: NetworkDns? = null

    private class NetworkDns(val network: Long, val servers: List<InetAddress>, val readAt: Long)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }
        // Özel DNS'e adres yazılıyken VPN DNS'i kullanılmıyor, açmak yalnız uyarı doğuruyor.
        if (privateDnsHost(this) != null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (tun == null) start()
        return START_STICKY
    }

    private fun start() {
        val iface = runCatching {
            Builder()
                .setSession("Reklam engelleyici")
                .addAddress(TUN_ADDRESS, 32)
                .addDnsServer(FAKE_DNS)
                // Yalnız sahte DNS adresi tünelden geçiyor.
                .addRoute(FAKE_DNS, 32)
                // Söylenmezse Android VPN'li Wi-Fi'ı ücretli bağlantı sayıyor: yedekler ve
                // "yalnız Wi-Fi" güncellemeleri engelleyici açık kaldıkça bekliyordu.
                .setMetered(false)
                // Yalnız IPv4 verilince Android IPv6'yı bütünüyle kapatıyor.
                .allowFamily(android.system.OsConstants.AF_INET6)
                .setBlocking(true)
                .establish()
        }.getOrNull()
        if (iface == null) {
            stopSelf()
            return
        }
        tun = iface
        reload(this)
        running = true
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ON, true).apply()
        reader = Thread({ loop(iface) }, "reklam-dns").apply { start() }
    }

    private fun loop(iface: ParcelFileDescriptor) {
        val input = FileInputStream(iface.fileDescriptor)
        val output = FileOutputStream(iface.fileDescriptor)
        val buf = ByteArray(32767)
        while (!Thread.currentThread().isInterrupted) {
            // Tünel kapanınca okuma hata veriyor: döngü bitiyor.
            val n = runCatching { input.read(buf) }.getOrDefault(-2)
            if (n == -2) break
            if (n <= 0) continue
            val query = DnsPacket.parseQuery(buf, n) ?: continue
            // Kapanırken havuz iş almıyor; o an okunan sorgu uygulamayı düşürmesin.
            runCatching { pool.execute { answer(query, output) } }
        }
    }

    private fun answer(q: DnsPacket.Query, output: FileOutputStream) {
        val cfg = config
        val name = DnsPacket.queryName(q.payload)
        // Elle engellenen ve çerez penceresi adresleri sunucuya hiç gitmiyor: cevap
        // "böyle bir ad yok". İzin verilen adres süzgeçsiz sunucuya gidiyor; bozulan
        // bir site için kullanıcı yalnız onu açabilsin diye.
        if (name != null && !matches(name, cfg.allow) &&
            (matches(name, cfg.block) || (cfg.cookies && matches(name, COOKIE_DOMAINS)) || (cfg.social && matches(name, SOCIAL_DOMAINS)))
        ) {
            val nx = DnsPacket.nxdomain(q.payload) ?: return
            noteBlocked(name)
            synchronized(output) { runCatching { output.write(DnsPacket.buildReply(q, nx)) } }
            return
        }
        val upstream = if (name != null && matches(name, cfg.allow)) UPSTREAM_OPEN else UPSTREAM
        val reply = resolve(name, upstream, q.payload) ?: return
        // AdGuard engellediği adrese 0.0.0.0 dönüyor; sayaç ve son engellenenler buradan.
        if (name != null && DnsPacket.isNullAnswer(reply)) noteBlocked(name)
        val packet = DnsPacket.buildReply(q, reply)
        synchronized(output) { runCatching { output.write(packet) } }
    }

    /**
     * Önce AdGuard. Cevap gelmezse bağlı ağın kendi DNS'i: bazı iş yeri, otel ve okul ağları
     * dışarıdaki DNS'e izin vermiyor, orada internet bütünüyle kesiliyordu. Böyle bir ağda
     * bir süre doğrudan ağın DNS'i önce soruluyor ki her ad saniyelerce beklemesin.
     */
    private fun resolve(name: String?, upstream: String, query: ByteArray): ByteArray? {
        val local = name != null && isLocalName(name)
        if (local || android.os.SystemClock.elapsedRealtime() < ownDnsUntil) {
            networkDns()?.takeIf { local || it.network == ownDnsNetwork }
                ?.let { askAny(it.servers, query) }
                ?.let { return it }
        }
        ask(InetAddress.getByName(upstream), query, tries = 2)?.let {
            misses.set(0)
            return it
        }
        val own = networkDns() ?: return null
        val reply = askAny(own.servers, query) ?: return null
        // Yalnız AdGuard susup ağın DNS'i konuşunca sayılıyor: çekim yokken ikisi de susar,
        // o durumda reklam süzgeci boşuna devreden çıkmasın.
        if (misses.incrementAndGet() >= 3) {
            misses.set(0)
            ownDnsNetwork = own.network
            ownDnsUntil = android.os.SystemClock.elapsedRealtime() + OWN_DNS_MS
        }
        return reply
    }

    private fun askAny(servers: List<InetAddress>, query: ByteArray): ByteArray? =
        servers.take(2).firstNotNullOfOrNull { ask(it, query, tries = 1) }

    private fun ask(server: InetAddress, query: ByteArray, tries: Int): ByteArray? = runCatching {
        DatagramSocket().use { socket ->
            // Sorgu tünele geri dönmesin: soket VPN'in dışından gidiyor.
            protect(socket)
            socket.soTimeout = 2_000
            val resp = ByteArray(4096)
            repeat(tries) {
                socket.send(DatagramPacket(query, query.size, server, 53))
                val packet = DatagramPacket(resp, resp.size)
                val got = try {
                    socket.receive(packet)
                    true
                } catch (_: SocketTimeoutException) {
                    false
                }
                if (got) return@use resp.copyOf(packet.length)
            }
            null
        }
    }.getOrNull()

    /** VPN'in altındaki ağ ve onun DNS sunucuları; birkaç saniye hatırlanıyor. */
    private fun networkDns(): NetworkDns? {
        val now = android.os.SystemClock.elapsedRealtime()
        networkDns?.let { if (now - it.readAt < 5_000L) return it }
        val found = runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            @Suppress("DEPRECATION")
            cm.allNetworks.mapNotNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@mapNotNull null
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                ) return@mapNotNull null
                val servers = cm.getLinkProperties(net)?.dnsServers.orEmpty()
                    .sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
                if (servers.isEmpty()) return@mapNotNull null
                // Wi-Fi ile mobil hat aynı anda bağlı kalabiliyor; trafik çalışan Wi-Fi'dan gidiyor.
                val rank = (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 2 else 0) +
                    (if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) 0 else 1)
                rank to NetworkDns(net.networkHandle, servers, now)
            }.maxByOrNull { it.first }?.second
        }.getOrNull()
        networkDns = found
        return found
    }

    private fun noteBlocked(name: String) {
        synchronized(recent) {
            recent.remove(name)
            recent.addFirst(name)
            while (recent.size > RECENT_MAX) recent.removeLast()
        }
        val today = day()
        if (countDay != today) {
            countDay = today
            blockedToday = 0
        }
        blockedToday++
        // Her engelde diske yazmak yerine en çok on saniyede bir.
        val now = System.currentTimeMillis()
        if (now - lastFlush > 10_000L) {
            lastFlush = now
            flush(this)
        }
    }

    private fun shutdown() {
        flush(this)
        running = false
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ON, false).apply()
        reader?.interrupt()
        reader = null
        runCatching { tun?.close() }
        tun = null
    }

    override fun onRevoke() {
        // Başka bir VPN açıldı ya da kullanıcı sistemden kapattı.
        shutdown()
        super.onRevoke()
    }

    override fun onDestroy() {
        shutdown()
        pool.shutdownNow()
        super.onDestroy()
    }

    class Config(
        val cookies: Boolean = false,
        val social: Boolean = false,
        val allow: List<String> = emptyList(),
        val block: List<String> = emptyList(),
    )

    companion object {
        /** AdGuard DNS: yalnız reklam ve izleyici engelli (kullanıcı 2026-12-19: "aileyi karıştırma"). */
        private const val UPSTREAM = "94.140.14.14"

        /** AdGuard'ın süzgeçsiz sunucusu: izin verilen adresler buradan çözülüyor. */
        private const val UPSTREAM_OPEN = "94.140.14.140"

        /** Ağın kendi DNS'i önce sorulurken geçen süre; sonra AdGuard yeniden deneniyor. */
        private const val OWN_DNS_MS = 10 * 60_000L
        private const val KEY_COOKIES = "cerez"
        private const val KEY_SOCIAL = "sosyal"
        private const val KEY_ALLOW = "izinli"
        private const val KEY_BLOCK = "engelli"
        private const val KEY_DAY = "gun"
        private const val KEY_COUNT = "sayac"
        private const val RECENT_MAX = 40

        /**
         * Çerez onay pencerelerini getiren hizmetler. Pencere sitenin kendi
         * sayfasında çiziliyor ama betiği bu adreslerden geliyor; betik gelmeyince
         * pencere de çıkmıyor. Nadiren site pencere gelmeden açılmıyor: o site
         * izin verilenlere eklenince düzeliyor.
         */
        val COOKIE_DOMAINS = listOf(
            "cookielaw.org", "onetrust.com", "onetrust.io", "cookiebot.com", "cookiebot.eu",
            "consensu.org", "usercentrics.eu", "privacy-mgmt.com", "didomi.io", "trustarc.com",
            "cookieyes.com", "cookiepro.com", "consentmanager.net", "cookie-script.com", "osano.com",
            "cookiefirst.com", "termly.io", "iubenda.com", "civiccomputing.com", "cookiehub.net",
            "cookieinformation.com", "quantcast.mgr.consensu.org", "cmp.inmobi.com", "axeptio.eu",
        )

        /**
         * Sitelere gömülü sosyal medya düğmeleri ve paylaşım çubukları (kullanıcı 2026-12-20:
         * "sosyal medya butonları da engellensin"). Sitelerin "Facebook ile giriş" düğmesi de
         * bunlardan geldiği için o çalışmaz; uygulamaların kendileri etkilenmiyor. Facebook'un
         * static.xx.fbcdn.net adresi burada yok: facebook.com'un kendi sayfası da ondan yükleniyor.
         */
        val SOCIAL_DOMAINS = listOf(
            "connect.facebook.net", "platform.twitter.com", "platform.x.com", "syndication.twitter.com",
            "platform.linkedin.com", "assets.pinterest.com", "widgets.pinterest.com", "platform.instagram.com",
            "addthis.com", "addtoany.com", "sharethis.com", "shareaholic.com", "sumo.com", "po.st",
            "widgets.getsitecontrol.com",
        )

        @Volatile
        internal var config = Config()
            private set

        private val recent = ArrayDeque<String>()

        @Volatile
        private var blockedToday = -1

        @Volatile
        private var countDay = ""

        @Volatile
        private var lastFlush = 0L

        private fun day(): String =
            java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

        /** Ayar değişince çalışan tünel yeniden kurulmadan yeni listeyi kullanıyor. */
        fun reload(context: Context) {
            val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            config = Config(
                cookies = sp.getBoolean(KEY_COOKIES, false),
                social = sp.getBoolean(KEY_SOCIAL, false),
                allow = parseList(sp.getString(KEY_ALLOW, null)),
                block = parseList(sp.getString(KEY_BLOCK, null)),
            )
            if (blockedToday < 0 || countDay != day()) {
                countDay = day()
                blockedToday = if (sp.getString(KEY_DAY, null) == countDay) sp.getInt(KEY_COUNT, 0) else 0
            }
        }

        private fun flush(context: Context) {
            if (blockedToday < 0) return
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_DAY, countDay)
                .putInt(KEY_COUNT, blockedToday)
                .apply()
        }

        fun setCookies(context: Context, on: Boolean) {
            edit(context) { putBoolean(KEY_COOKIES, on) }
            // Servis sayfa değişikliklerini dinlemeye başlasın ya da bıraksın.
            android.os.Handler(android.os.Looper.getMainLooper()).post { QuickCursorService.current()?.applyWaEvents() }
        }

        fun setSocial(context: Context, on: Boolean) = edit(context) { putBoolean(KEY_SOCIAL, on) }

        fun setAllow(context: Context, list: List<String>) = edit(context) { putString(KEY_ALLOW, list.joinToString("\n")) }

        fun setBlock(context: Context, list: List<String>) = edit(context) { putString(KEY_BLOCK, list.joinToString("\n")) }

        private fun edit(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
            reload(context)
        }

        fun current(context: Context): Config {
            reload(context)
            return config
        }

        /** Bugün engellenen adres sayısı; hizmet kapalıyken de son kaydedilen. */
        fun blockedToday(context: Context): Int {
            if (blockedToday < 0 || countDay != day()) reload(context)
            return blockedToday.coerceAtLeast(0)
        }

        /** En son engellenenler, en yenisi önce; yalnız bu açılışta görülenler. */
        fun recentBlocked(): List<String> = synchronized(recent) { recent.toList() }

        /**
         * Kullanıcının yazdığı adres: "https://www.ornek.com/yol" → "ornek.com".
         * Geçersizse null; böylece listeye boşluk ya da yarım adres girmiyor.
         */
        fun normalize(raw: String): String? {
            var d = raw.trim().replace('İ', 'i').lowercase()
            d = d.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
            d = d.removePrefix("www.").trim('.')
            if (d.isEmpty() || '.' !in d || d.any { !(it.isLetterOrDigit() || it == '-' || it == '.') }) return null
            // DNS sorgusunda Türkçe harfli ad "xn--…" olarak geliyor; öyle saklanmazsa hiç eşleşmiyor.
            return runCatching { java.net.IDN.toASCII(d) }.getOrNull()
        }

        /** Yalnız ev ya da iş yeri ağının bildiği ad ("yazici", "nas.lan"); AdGuard bunları bilemez. */
        internal fun isLocalName(name: String): Boolean {
            val n = name.trimEnd('.')
            return n.isNotEmpty() && ('.' !in n || matches(n, LOCAL_SUFFIXES))
        }

        private val LOCAL_SUFFIXES = listOf("lan", "local", "home", "internal", "intranet", "corp", "home.arpa")

        private fun parseList(raw: String?): List<String> =
            raw.orEmpty().lines().mapNotNull { normalize(it) }.distinct()

        /** Ad listedekiyle aynı ya da onun alt adresi mi ("ads.ornek.com" → "ornek.com"). */
        internal fun matches(name: String, list: List<String>): Boolean {
            val n = name.lowercase().trimEnd('.')
            return list.any { n == it || n.endsWith(".$it") }
        }
        private const val TUN_ADDRESS = "10.111.222.1"
        private const val FAKE_DNS = "10.111.222.2"
        private const val ACTION_STOP = "com.ahmety.uygulama.REKLAM_DNS_DURDUR"
        private const val PREFS = "merkez_reklam_dns"
        private const val KEY_ON = "acik"

        @Volatile
        var running = false
            private set

        fun isOn(context: Context): Boolean = running

        /**
         * Telefonun Özel DNS'ine bir adres yazılıysa ("Özel DNS sağlayıcı ana makine adı")
         * Android DNS'i o adrese şifreli gönderiyor, VPN'in DNS'ini kullanmıyor; ikisi birlikte
         * olunca Android "Gizli DNS sunucusuna erişilemiyor" uyarısı veriyordu (kullanıcı
         * 2026-12-18). O durumda VPN açılmıyor; yazılı adres dönüyor.
         */
        fun privateDnsHost(context: Context): String? = runCatching {
            val r = context.contentResolver
            if (android.provider.Settings.Global.getString(r, "private_dns_mode") == "hostname") {
                android.provider.Settings.Global.getString(r, "private_dns_specifier")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        }.getOrNull()

        /** Özel DNS'e zaten AdGuard yazılı mı: o zaman reklamlar VPN'siz de engelleniyor. */
        fun privateDnsIsAdGuard(context: Context): Boolean =
            privateDnsHost(context)?.contains("adguard", ignoreCase = true) == true

        /** Telefonun bir kerelik onayı gerekiyorsa onu soran ekran; null ise doğrudan başlatılabilir. */
        fun consentIntent(context: Context): Intent? = VpnService.prepare(context)

        /**
         * Açılışta: kapanmadan önce açıksa ve telefonun bağlantı onayı duruyorsa yeniden başlat.
         * Onay geri alındıysa (başka VPN, elle iptal) sormadan açılamaz; kapalı kalıyor.
         */
        fun resumeAfterBoot(context: Context) {
            val wasOn = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)
            if (!wasOn || privateDnsHost(context) != null) return
            if (VpnService.prepare(context) != null) return
            runCatching { start(context) }
        }

        fun start(context: Context) {
            context.startService(Intent(context, AdBlockDns::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, AdBlockDns::class.java).setAction(ACTION_STOP))
        }
    }
}

/**
 * Tünelden gelen IPv4/UDP DNS sorgusunu ayırma ve cevabı paket hâline
 * getirme. Saf hesap: Android'siz sınanıyor.
 */
internal object DnsPacket {
    /** Sorudaki ad ("ads.ornek.com"); okunamazsa null. */
    fun queryName(dns: ByteArray): String? {
        if (dns.size < 13) return null
        val sb = StringBuilder()
        var i = 12
        while (i < dns.size) {
            val len = dns[i].toInt() and 0xFF
            if (len == 0) return sb.toString().lowercase()
            if (len and 0xC0 != 0 || i + 1 + len > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (k in 1..len) sb.append((dns[i + k].toInt() and 0xFF).toChar())
            i += 1 + len
        }
        return null
    }

    /** İlk sorunun bittiği yer (ad + tür + sınıf). */
    private fun questionEnd(dns: ByteArray): Int? {
        var i = 12
        while (i < dns.size) {
            val len = dns[i].toInt() and 0xFF
            if (len == 0) return (i + 5).takeIf { it <= dns.size }
            if (len and 0xC0 != 0) return null
            i += 1 + len
        }
        return null
    }

    /** Sorguya "böyle bir ad yok" cevabı: başlık ve soru aynen, cevap yok. */
    fun nxdomain(query: ByteArray): ByteArray? {
        val end = questionEnd(query) ?: return null
        val r = query.copyOf(end)
        // QR=1, işlem kodu ve RD sorgudan; RA=1, RCODE=3.
        r[2] = ((query[2].toInt() and 0x79) or 0x80).toByte()
        r[3] = 0x83.toByte()
        r[4] = 0; r[5] = 1
        for (k in 6..11) r[k] = 0
        return r
    }

    /** Cevapta 0.0.0.0 ya da :: var mı: AdGuard engellediği adı böyle cevaplıyor. */
    fun isNullAnswer(dns: ByteArray): Boolean {
        if (dns.size < 12) return false
        val qd = u16(dns, 4)
        val an = u16(dns, 6)
        if (an == 0) return false
        var i = 12
        repeat(qd) {
            i = skipName(dns, i) ?: return false
            i += 4
        }
        repeat(an) {
            i = skipName(dns, i) ?: return false
            if (i + 10 > dns.size) return false
            val type = u16(dns, i)
            val rdLen = u16(dns, i + 8)
            val start = i + 10
            if (start + rdLen > dns.size) return false
            if ((type == 1 && rdLen == 4) || (type == 28 && rdLen == 16)) {
                return (start until start + rdLen).all { dns[it].toInt() == 0 }
            }
            i = start + rdLen
        }
        return false
    }

    private fun skipName(b: ByteArray, from: Int): Int? {
        var i = from
        while (i < b.size) {
            val len = b[i].toInt() and 0xFF
            if (len == 0) return i + 1
            if (len and 0xC0 == 0xC0) return i + 2
            i += 1 + len
        }
        return null
    }

    class Query(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray,
    )

    fun parseQuery(b: ByteArray, len: Int): Query? {
        if (len < 28) return null
        if ((b[0].toInt() shr 4) != 4) return null
        val ihl = (b[0].toInt() and 0x0F) * 4
        if (b[9].toInt() != 17 || len < ihl + 8) return null
        val dstPort = u16(b, ihl + 2)
        if (dstPort != 53) return null
        val udpLen = u16(b, ihl + 4)
        val payloadLen = minOf(udpLen - 8, len - ihl - 8)
        if (payloadLen <= 0) return null
        return Query(
            srcIp = b.copyOfRange(12, 16),
            dstIp = b.copyOfRange(16, 20),
            srcPort = u16(b, ihl),
            dstPort = dstPort,
            payload = b.copyOfRange(ihl + 8, ihl + 8 + payloadLen),
        )
    }

    /** Cevap: kaynak ve hedef yer değiştiriyor; UDP sağlaması IPv4'te boş bırakılabiliyor. */
    fun buildReply(q: Query, dns: ByteArray): ByteArray {
        val total = 20 + 8 + dns.size
        val p = ByteArray(total)
        p[0] = 0x45
        put16(p, 2, total)
        p[6] = 0x40 // bölünmesin
        p[8] = 64
        p[9] = 17
        q.dstIp.copyInto(p, 12)
        q.srcIp.copyInto(p, 16)
        put16(p, 10, checksum(p, 0, 20))
        put16(p, 20, q.dstPort)
        put16(p, 22, q.srcPort)
        put16(p, 24, 8 + dns.size)
        dns.copyInto(p, 28)
        return p
    }

    internal fun checksum(b: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        while (i < off + len) {
            sum += ((b[i].toInt() and 0xFF) shl 8) or (if (i + 1 < off + len) b[i + 1].toInt() and 0xFF else 0)
            i += 2
        }
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun put16(b: ByteArray, i: Int, v: Int) {
        b[i] = (v shr 8).toByte()
        b[i + 1] = v.toByte()
    }
}

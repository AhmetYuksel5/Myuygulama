package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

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
    private val pool = Executors.newFixedThreadPool(4)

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
                .setBlocking(true)
                .establish()
        }.getOrNull()
        if (iface == null) {
            stopSelf()
            return
        }
        tun = iface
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
            pool.execute { answer(query, output) }
        }
    }

    private fun answer(q: DnsPacket.Query, output: FileOutputStream) {
        val reply = runCatching {
            DatagramSocket().use { socket ->
                // Sorgu tünele geri dönmesin: soket VPN'in dışından gidiyor.
                protect(socket)
                socket.soTimeout = 5_000
                val server = InetAddress.getByName(UPSTREAM)
                socket.send(DatagramPacket(q.payload, q.payload.size, server, 53))
                val resp = ByteArray(4096)
                val packet = DatagramPacket(resp, resp.size)
                socket.receive(packet)
                resp.copyOf(packet.length)
            }
        }.getOrNull() ?: return
        val packet = DnsPacket.buildReply(q, reply)
        synchronized(output) { runCatching { output.write(packet) } }
    }

    private fun shutdown() {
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

    companion object {
        /** AdGuard DNS (reklam ve izleyici engelli). */
        const val UPSTREAM = "94.140.14.14"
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

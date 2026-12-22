package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketTest {
    private fun query(dstPort: Int = 53, proto: Int = 17): ByteArray {
        val dns = byteArrayOf(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0)
        val p = ByteArray(28 + dns.size)
        p[0] = 0x45
        p[2] = 0; p[3] = p.size.toByte()
        p[9] = proto.toByte()
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(p, 12)
        byteArrayOf(10, 111, 222.toByte(), 2).copyInto(p, 16)
        p[20] = (40000 shr 8).toByte(); p[21] = 40000.toByte()
        p[22] = (dstPort shr 8).toByte(); p[23] = dstPort.toByte()
        p[25] = (8 + dns.size).toByte()
        dns.copyInto(p, 28)
        return p
    }

    @Test fun sorguAyriliyor() {
        val q = DnsPacket.parseQuery(query(), query().size)!!
        assertEquals(40000, q.srcPort)
        assertEquals(53, q.dstPort)
        assertEquals(12, q.payload.size)
    }

    @Test fun dnsDisiAtlaniyor() {
        assertNull(DnsPacket.parseQuery(query(dstPort = 443), 40))
        assertNull(DnsPacket.parseQuery(query(proto = 6), 40))
    }

    // Cevapta kaynak ve hedef yer değiştiriyor, IP başlığının sağlaması geçerli.
    @Test fun cevapPaketi() {
        val q = DnsPacket.parseQuery(query(), query().size)!!
        val r = DnsPacket.buildReply(q, byteArrayOf(1, 2, 3))
        assertArrayEquals(q.dstIp, r.copyOfRange(12, 16))
        assertArrayEquals(q.srcIp, r.copyOfRange(16, 20))
        assertEquals(53, ((r[20].toInt() and 0xFF) shl 8) or (r[21].toInt() and 0xFF))
        assertEquals(40000, ((r[22].toInt() and 0xFF) shl 8) or (r[23].toInt() and 0xFF))
        assertEquals(0, DnsPacket.checksum(r, 0, 20))
        assertEquals(31, r.size)
    }

    private fun dnsQuery(name: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 1))
        name.split('.').forEach { out.write(it.length); out.write(it.toByteArray()) }
        out.write(byteArrayOf(0, 0, 1, 0, 1))
        // EDNS eki: cevapta atılmalı.
        out.write(byteArrayOf(0, 0, 41, 16, 0, 0, 0, 0, 0, 0, 0))
        return out.toByteArray()
    }

    @Test fun sorudakiAd() {
        assertEquals("ads.ornek.com", DnsPacket.queryName(dnsQuery("ads.Ornek.com")))
    }

    @Test fun yokCevabi() {
        val q = dnsQuery("a.b.com")
        val r = DnsPacket.nxdomain(q)!!
        assertEquals(0x12, r[0].toInt()); assertEquals(0x34, r[1].toInt())
        assertEquals(0x81, r[2].toInt() and 0xFF)
        assertEquals(3, r[3].toInt() and 0x0F)
        assertEquals(0, r[11].toInt()) // ek sayısı sıfır
        assertEquals("a.b.com", DnsPacket.queryName(r))
        assertEquals(12 + 9 + 4, r.size)
    }

    private fun answer(q: ByteArray, ip: ByteArray): ByteArray {
        val end = 12 + 9 + 4
        val out = java.io.ByteArrayOutputStream()
        out.write(q, 0, end)
        out.write(byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, ip.size.toByte()))
        out.write(ip)
        val r = out.toByteArray()
        r[2] = 0x81.toByte(); r[3] = 0x80.toByte(); r[7] = 1; r[11] = 0
        return r
    }

    @Test fun engelCevabiTaniniyor() {
        val q = dnsQuery("a.b.com")
        assertEquals(true, DnsPacket.isNullAnswer(answer(q, byteArrayOf(0, 0, 0, 0))))
        assertEquals(false, DnsPacket.isNullAnswer(answer(q, byteArrayOf(1, 2, 3, 4))))
    }

    @Test fun adresSadelesiyor() {
        assertEquals("ornek.com", AdBlockDns.normalize(" https://www.Ornek.com/yol?x=1 "))
        assertNull(AdBlockDns.normalize("ornek"))
        assertNull(AdBlockDns.normalize("ör nek.com"))
    }

    // Türkçe harfli adres sorguda "xn--…" olarak geliyor; listede de öyle durmalı.
    @Test fun turkceHarfliAdresEslesiyor() {
        val d = AdBlockDns.normalize("Örnek.com")!!
        assertEquals("xn--rnek-4qa.com", d)
        assertEquals(true, AdBlockDns.matches("ads.xn--rnek-4qa.com", listOf(d)))
        assertEquals(d, AdBlockDns.normalize(d))
        assertEquals("istanbul.com", AdBlockDns.normalize("İSTANBUL.com"))
    }

    @Test fun yerelAdAgaSoruluyor() {
        assertEquals(true, AdBlockDns.isLocalName("yazici"))
        assertEquals(true, AdBlockDns.isLocalName("nas.lan"))
        assertEquals(false, AdBlockDns.isLocalName("ornek.com"))
        assertEquals(false, AdBlockDns.isLocalName("ornekhome.com"))
    }

    // Bu adres engellenirse facebook.com'un kendisi açılmıyor.
    @Test fun facebookKendiSayfasiEngellenmiyor() {
        assertEquals(false, AdBlockDns.matches("static.xx.fbcdn.net", AdBlockDns.SOCIAL_DOMAINS))
        assertEquals(true, AdBlockDns.matches("connect.facebook.net", AdBlockDns.SOCIAL_DOMAINS))
    }

    @Test fun altAdresEslesiyor() {
        assertEquals(true, AdBlockDns.matches("cdn.cookielaw.org", listOf("cookielaw.org")))
        assertEquals(false, AdBlockDns.matches("notcookielaw.org", listOf("cookielaw.org")))
    }
}

class CookieBannerTest {
    @Test fun reddetDugmesiTaniniyor() {
        val dw = CookieBannerCloser.normalize("Reddediyorum ✕")
        org.junit.Assert.assertTrue(CookieBannerCloser.isReject(dw))
        org.junit.Assert.assertTrue(CookieBannerCloser.isReject(CookieBannerCloser.normalize("Tümünü reddet")))
        org.junit.Assert.assertTrue(CookieBannerCloser.isAccept(CookieBannerCloser.normalize("Kabul ediyorum ✓")))
        org.junit.Assert.assertFalse(CookieBannerCloser.isReject(CookieBannerCloser.normalize("Reddit'te paylaş")))
    }
}

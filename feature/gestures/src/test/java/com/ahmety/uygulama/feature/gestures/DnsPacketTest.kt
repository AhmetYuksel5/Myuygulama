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
}

package com.ahmety.uygulama.feature.gestures

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallRowsTest {
    private val ali = "05001112233"
    private val veli = "05004445566"

    private fun row(number: String, date: Long, type: Int = CallLog.Calls.INCOMING_TYPE) = CallRow(number, "", date, type)

    @Test
    fun `satir henuz yazilmadiysa onceki kisi secilmez`() {
        assertNull(CallRows.ended(listOf(row(ali, 100)), since = 100, live = null, last = true))
    }

    @Test
    fun `gorusme surerken arayan degil konusulan kisi`() {
        val rows = listOf(row(veli, 300, CallLog.Calls.MISSED_TYPE), row("+90 500 111 22 33", 200), row(veli, 100))
        assertEquals(200L, CallRows.ended(rows, 100, ali, last = false)?.date)
        // Canlı numara ikinci arayanda kalmış olsa da cevapsız satır seçilmiyor.
        assertNull(CallRows.ended(rows, 100, veli, last = false))
        assertEquals(200L, CallRows.ended(rows, 100, veli, last = true)?.date)
    }

    @Test
    fun `gizli numara kart acmaz`() {
        assertNull(CallRows.ended(listOf(row("", 200)), 100, null, last = true))
    }

    @Test
    fun `sifir sifirla yazilan ve kisa numara`() {
        assertEquals("+491701234567", CallRows.clean("00491701234567"))
        assertEquals(ali, CallRows.clean("0090 500 111 22 33"))
        assertNull(CallRows.clean("4440555"))
    }

    @Test
    fun gorusmeSonuDugmeleriTekSatiraSigiyor() {
        val texts = listOf(60f, 40f, 140f)
        org.junit.Assert.assertEquals(CallRows.Look.FULL, CallRows.fit(texts, icon = 48, pad = 32, room = 600))
        org.junit.Assert.assertEquals(CallRows.Look.TEXT, CallRows.fit(texts, icon = 48, pad = 32, room = 400))
        org.junit.Assert.assertEquals(CallRows.Look.ICON, CallRows.fit(texts, icon = 48, pad = 32, room = 300))
    }

    @Test
    fun birakmaHedefi() {
        org.junit.Assert.assertTrue(nearTarget(30f, 40f, 50f))
        org.junit.Assert.assertFalse(nearTarget(40f, 40f, 50f))
    }
}

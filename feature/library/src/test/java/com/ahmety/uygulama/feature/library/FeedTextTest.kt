package com.ahmety.uygulama.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Keşfet satırının künyesi: yazının yaşı ve okuma süresi. */
class FeedTextTest {

    private val zone = ZoneId.of("Europe/Istanbul")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun yasTakvimGunuyle() {
        val now = at("2026-12-20T08:00")
        assertEquals("bugün", FeedText.ageLabel(at("2026-12-20T00:10"), now, zone))
        assertEquals("dün", FeedText.ageLabel(at("2026-12-19T22:00"), now, zone))
        assertEquals("2 gün önce", FeedText.ageLabel(at("2026-12-18T23:00"), now, zone))
        assertEquals("1 hafta önce", FeedText.ageLabel(at("2026-12-12T09:00"), now, zone))
        assertEquals("1 ay önce", FeedText.ageLabel(at("2026-11-15T09:00"), now, zone))
        // Saati ileride olan akış eksi gün göstermesin.
        assertEquals("bugün", FeedText.ageLabel(at("2026-12-21T09:00"), now, zone))
    }

    @Test
    fun okumaSuresiTekHesap() {
        assertEquals(1, FeedText.readingMinutes(0))
        assertEquals(1, FeedText.readingMinutes(230))
        assertEquals(2, FeedText.readingMinutes(231))
    }
}

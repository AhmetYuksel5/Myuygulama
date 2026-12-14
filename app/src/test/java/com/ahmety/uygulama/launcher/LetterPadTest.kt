package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterPadTest {
    private val apps = listOf("Zoom", "instagram", "Çiçek", "Claude", "ışık", "İyzico", "4G", "9Gag", "Chrome")

    @Test
    fun harfeGoreSuzme() {
        assertEquals(listOf("instagram", "İyzico"), AppIndex.startingWith(apps, "İ") { it })
        assertEquals(listOf("ışık"), AppIndex.startingWith(apps, "I") { it })
        assertEquals(listOf("Chrome", "Claude"), AppIndex.startingWith(apps, "C") { it })
        assertEquals(listOf("4G", "9Gag"), AppIndex.startingWith(apps, "#") { it })
        assertEquals(emptyList<String>(), AppIndex.startingWith(apps, "Q") { it })
    }

    @Test
    fun rakamlarOnce() {
        assertEquals("#", AppIndex.sections(apps) { it }.first().first)
    }

    @Test
    fun cekmeceEsigi() {
        assertFalse(DrawerPull.reached(39f, 40f))
        assertTrue(DrawerPull.reached(40f, 40f))
    }
}

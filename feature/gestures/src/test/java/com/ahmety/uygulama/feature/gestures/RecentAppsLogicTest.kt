package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentAppsLogicTest {

    @Test
    fun buildAppList_neverDuplicatesCurrentAtHead() {
        val list = buildAppList(
            current = "com.whatsapp",
            snapshot = listOf("com.whatsapp", "com.android.chrome", "com.spotify.music"),
            count = 10,
        )
        assertEquals(listOf("com.whatsapp", "com.android.chrome", "com.spotify.music"), list)
    }

    @Test
    fun buildAppList_neverDuplicatesCurrentLaterInSnapshot() {
        val list = buildAppList(
            current = "com.whatsapp",
            snapshot = listOf("com.android.chrome", "com.whatsapp", "com.spotify.music"),
            count = 10,
        )
        assertEquals(listOf("com.whatsapp", "com.android.chrome", "com.spotify.music"), list)
    }

    @Test
    fun buildAppList_keepsHeadWhenCurrentIsNull() {
        val list = buildAppList(
            current = null,
            snapshot = listOf("com.android.chrome", "com.spotify.music"),
            count = 10,
        )
        assertEquals(listOf("com.android.chrome", "com.spotify.music"), list)
    }

    @Test
    fun buildAppList_respectsCountLimit() {
        val list = buildAppList(
            current = "a",
            snapshot = listOf("a", "b", "c", "d"),
            count = 3,
        )
        assertEquals(listOf("a", "b", "c"), list)
    }

    @Test
    fun accessibilityCloser_matchesTurkishAndEnglishLabels() {
        assertTrue(AccessibilityCloser.matchesForceStop("Zorla durdur"))
        assertTrue(AccessibilityCloser.matchesForceStop("ZORLA DURDUR"))
        assertTrue(AccessibilityCloser.matchesForceStop("Durdurmaya zorla"))
        assertTrue(AccessibilityCloser.matchesForceStop("Force stop"))
        assertFalse(AccessibilityCloser.matchesForceStop("Kaldır"))

        assertTrue(AccessibilityCloser.matchesConfirm("Tamam"))
        assertTrue(AccessibilityCloser.matchesConfirm("Zorla durdur"))
        assertTrue(AccessibilityCloser.matchesConfirm("OK"))
        assertFalse(AccessibilityCloser.matchesConfirm("İptal"))
    }

    @Test
    fun accessibilityCloser_identifiesSettingsPackages() {
        assertTrue(AccessibilityCloser.isSettingsPackage("com.android.settings"))
        assertTrue(AccessibilityCloser.isSettingsPackage("com.miui.securitycenter"))
        assertTrue(AccessibilityCloser.isSettingsPackage("com.hihonor.settings"))
        assertFalse(AccessibilityCloser.isSettingsPackage("com.whatsapp"))
    }
}

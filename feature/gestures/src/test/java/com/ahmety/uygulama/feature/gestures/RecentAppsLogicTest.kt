package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun pickPreviousApp_neverReturnsCurrentForegroundApp() {
        val recent = listOf("com.a", "com.b", "com.c")
        assertEquals("com.b", pickPreviousApp(recent, frontApp = "com.a", atHome = false))
        // Sıra gecikmeli olsa bile öndeki uygulamayı değil gerçek öncekini seçer.
        assertEquals("com.a", pickPreviousApp(recent, frontApp = "com.b", atHome = false))
    }

    @Test
    fun pickPreviousApp_returnsFirstWhenAtHome() {
        val recent = listOf("com.a", "com.b")
        assertEquals("com.a", pickPreviousApp(recent, frontApp = null, atHome = true))
    }

    @Test
    fun pickPreviousApp_returnsSecondWhenFrontUnknownAndNotHome() {
        val recent = listOf("com.bank", "com.whatsapp")
        assertEquals("com.whatsapp", pickPreviousApp(recent, frontApp = null, atHome = false))
        assertNull(pickPreviousApp(listOf("com.bank"), frontApp = null, atHome = false))
    }
}

package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class IconRenameTest {
    @Test
    fun bosAdAsilAdaDoner() {
        assertEquals("Saat", HomeItem("a").shownLabel("Saat"))
        assertEquals("Saat", HomeItem("a", name = "  ").shownLabel("Saat"))
        assertEquals("Alarm", HomeItem("a", name = " Alarm ").shownLabel("Saat"))
    }

    @Test
    fun yeniAdKaydaGeciyorVeSiliniyor() {
        val items = listOf(HomeItem("a"), HomeItem("b"))
        val named = HomeFolders.rename(items, "a", " Alarm ")
        assertEquals("Alarm", named[0].name)
        assertEquals("", named[1].name)
        assertEquals("", HomeFolders.rename(named, "a", "")[0].name)
    }
}

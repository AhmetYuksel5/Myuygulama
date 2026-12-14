package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedShortcutTest {
    // Kısayol kimliğinde de "/" olabilir; ayırıcı paketten sonraki ilk bölü.
    @Test fun kimlikGidipGeliyor() {
        val id = PinnedShortcuts.itemId("com.whatsapp", "grup/123@g.us")
        assertEquals("com.whatsapp" to "grup/123@g.us", PinnedShortcuts.parse(id))
        assertNull(PinnedShortcuts.parse("com.whatsapp"))
        assertNull(PinnedShortcuts.parse("kisayol:com.whatsapp/"))
    }

    // Uygulama sayılmamalı: kurulu-uygulama süzgeci onu düşürmesin, kaldır menüsü çıkmasın.
    @Test fun uygulamaDegilGorunurKalir() {
        val item = HomeItem(PinnedShortcuts.itemId("com.whatsapp", "g1"), name = "Aile")
        assertTrue(item.isShortcut)
        assertFalse(item.isApp)
        assertEquals(1, HomeFolders.visible(listOf(item), setOf("com.whatsapp")).size)
        val back = HomeCodec.decode(HomeCodec.encode(listOf(item)))
        assertEquals(item.pkg, back.single().pkg)
        assertEquals("Aile", back.single().name)
    }
}

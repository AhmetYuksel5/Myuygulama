package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderGestureTest {

    private val folder = HomeItem(
        pkg = HomeFolders.PREFIX + "1",
        children = listOf(HomeItem("com.a"), HomeItem("com.b")),
    )

    @Test
    fun klasorunTekDokunusuAtanmazOburleriAtanir() {
        assertEquals(IconAction.None, folder.actionFor(IconGesture.TAP))
        assertFalse(folder.hasDoubleTap)
        val withDouble = folder.copy(actions = mapOf(IconGesture.DOUBLE to IconAction.App("com.whatsapp")))
        assertTrue(withDouble.hasDoubleTap)
        assertEquals(IconAction.App("com.whatsapp"), withDouble.actionFor(IconGesture.DOUBLE))
        // Kayıttan geri okununca hareket korunuyor.
        val back = HomeCodec.decode(HomeCodec.encode(listOf(withDouble))).single()
        assertEquals(IconAction.App("com.whatsapp"), back.actionFor(IconGesture.DOUBLE))
    }
}

package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherV12Test {
    @Test fun turkishFolding() {
        listOf("İSTANBUL", "ıstanbul", "Istanbul", "istanbul").forEach {
            assertEquals(3, LauncherSearch.score("İstanbul Kart", it))
        }
        assertEquals(3, LauncherSearch.score("ŞIK Çiçek", "sik"))
        assertEquals(2, LauncherSearch.score("Google Haritalar", "harİ"))
        assertEquals(0, LauncherSearch.score("Gmail", "   "))
        assertEquals(listOf("Ağ", "Bağ"), LauncherSearch.rank(listOf("Bağ", "Ağ"), "ag") { it }.sortedBy { it })
    }

    @Test fun swipeEdges() {
        val t = 100f
        assertNull(SwipeClassifier.classify(99f, 0f, t))
        assertEquals(IconGesture.RIGHT, SwipeClassifier.classify(100f, 0f, t))
        assertEquals(IconGesture.LEFT, SwipeClassifier.classify(-130f, 100f, t))
        assertNull(SwipeClassifier.classify(-129f, 100f, t))
        assertEquals(IconGesture.UP, SwipeClassifier.classify(10f, -200f, t))
        assertEquals(IconGesture.DOWN, SwipeClassifier.classify(-10f, 200f, t))
    }

    @Test fun codecEscapes() {
        val item = HomeItem("p", null, mapOf(IconGesture.UP to IconAction.Web("a\tb%0A\nc"), IconGesture.LEFT to IconAction.WhatsApp("%25")))
        assertEquals(listOf(item), HomeCodec.decode(HomeCodec.encode(listOf(item))))
        assertTrue(HomeCodec.decode("\n\n").isEmpty())
    }
}

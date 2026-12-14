package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutPickTest {
    @Test
    fun rankSirasiIlkBesAdsizlarAtilir() {
        val all = (7 downTo 0).map { ShortcutRef("s$it", if (it == 2) " " else "K$it", it) }
        assertEquals(listOf("s0", "s1", "s3", "s4", "s5"), LauncherShortcutModel.pick(all).map { it.id })
    }
}

package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetMoveTest {
    @Test
    fun asagiTasinirEkrandanCikmaz() {
        val f = WidgetSizing.Frame(right = 0, bottom = 600, w = 360, h = 60)
        // Aşağı 200 dp: alta uzaklık azalıyor.
        assertEquals(400, WidgetSizing.moveBy(f, 0, 200, 360, 700).bottom)
        // Çok aşağı: en alta yapışıyor, boy değişmiyor.
        val down = WidgetSizing.moveBy(f, 0, 5000, 360, 700)
        assertEquals(0, down.bottom)
        assertEquals(60, down.h)
        // Yukarı taşma yok.
        assertEquals(640, WidgetSizing.moveBy(f, 0, -5000, 360, 700).bottom)
    }
}

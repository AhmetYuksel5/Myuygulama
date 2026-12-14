package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetHandleGrabTest {
    // Alan 400×800; widget sol üstü (100, 500), boy 200×100.
    private val frame = WidgetSizing.Frame(100, 200, 200, 100)
    private val free = WidgetSizing.Limits(40, 40)

    @Test
    fun cornerAndEdgeFound() {
        assertEquals(WidgetSizing.Handle.BOTTOM_RIGHT, WidgetSizing.nearestHandle(frame, free, 400, 800, 305f, 602f))
        assertEquals(WidgetSizing.Handle.LEFT, WidgetSizing.nearestHandle(frame, free, 400, 800, 95f, 550f))
    }

    @Test
    fun farTouchIsNull() {
        assertNull(WidgetSizing.nearestHandle(frame, free, 400, 800, 200f, 550f))
    }

    @Test
    fun closedAxisSkipped() {
        val lim = WidgetSizing.Limits(40, 40, horizontal = false, vertical = true)
        assertEquals(WidgetSizing.Handle.TOP, WidgetSizing.nearestHandle(frame, lim, 400, 800, 110f, 500f, radius = 100))
    }
}

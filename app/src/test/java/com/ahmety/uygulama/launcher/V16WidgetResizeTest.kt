package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V16 doğrulayıcı: boyutlandırma ve karışık yerleşim uç durumları. */
class V16WidgetResizeTest {
    private val free = WidgetSizing.Limits(40, 40)

    @Test
    fun v16CornerHandleOnlyVerticalAxisAllowed() {
        val lim = WidgetSizing.Limits(40, 40, horizontal = false, vertical = true)
        val f = WidgetSizing.resize(WidgetSizing.Frame(20, 100, 200, 100), WidgetSizing.Handle.TOP_LEFT, -50, -40, lim, 400, 800)
        assertEquals(200, f.w); assertEquals(20, f.right); assertEquals(140, f.h); assertEquals(100, f.bottom)
    }

    @Test
    fun v16LeftHandleStopsAtScreenLeft() {
        val f = WidgetSizing.resize(WidgetSizing.Frame(100, 0, 200, 100), WidgetSizing.Handle.LEFT, -500, 0, free, 400, 800)
        assertEquals(300, f.w); assertEquals(100, f.right)
    }

    @Test
    fun v16RightHandleStopsAtScreenRight() {
        val f = WidgetSizing.resize(WidgetSizing.Frame(100, 0, 200, 100), WidgetSizing.Handle.RIGHT, 500, 0, free, 400, 800)
        assertEquals(300, f.w); assertEquals(0, f.right)
    }

    @Test
    fun v16BottomHandleMovesBottomEdgeDown() {
        val f = WidgetSizing.resize(WidgetSizing.Frame(0, 200, 100, 100), WidgetSizing.Handle.BOTTOM, 0, 60, free, 400, 800)
        assertEquals(160, f.h); assertEquals(140, f.bottom)
    }

    @Test
    fun v16MaxSmallerThanRoomWins() {
        val lim = WidgetSizing.limits(110, 40, 0, 0, 250, 0, true, true)
        assertEquals(110, lim.minW)
        val f = WidgetSizing.resize(WidgetSizing.Frame(0, 0, 120, 100), WidgetSizing.Handle.LEFT, -300, 0, lim, 400, 800)
        assertEquals(250, f.w)
        val g = WidgetSizing.resize(WidgetSizing.Frame(0, 0, 120, 100), WidgetSizing.Handle.LEFT, 300, 0, lim, 400, 800)
        assertEquals(110, g.w)
    }

    @Test
    fun v16SnapIs4dp() {
        val f = WidgetSizing.resize(WidgetSizing.Frame(100, 0, 120, 100), WidgetSizing.Handle.RIGHT, 7, 0, free, 400, 800)
        assertEquals(128, f.w)
    }

    @Test
    fun v16MixedPlacementNoOverlapAndWidgetFitsLater() {
        val boxes = List(5) { MixedLayout.Box(80, 100, null) } + MixedLayout.Box(250, 120, null) + List(3) { MixedLayout.Box(80, 100, null) }
        val p = MixedLayout.place(360, 700, 80, 100, 8, boxes)
        assertTrue(p.fits.all { it })
        for (i in boxes.indices) for (j in boxes.indices) if (i < j) {
            val a = p.spots[i]; val b = p.spots[j]; val A = boxes[i]; val B = boxes[j]
            val ov = a.right < b.right + B.w && b.right < a.right + A.w && a.bottom < b.bottom + B.h && b.bottom < a.bottom + A.h
            assertFalse("$i/$j overlap", ov)
            assertTrue(a.right + A.w <= 360 && a.bottom + A.h <= 700)
        }
    }

    @Test
    fun v16SavedWidgetKeptAndIconsFlowAround() {
        val boxes = listOf(MixedLayout.Box(360, 200, FreePlacement.Spot(0, 0))) + List(4) { MixedLayout.Box(80, 100, null) }
        val p = MixedLayout.place(360, 700, 80, 100, 8, boxes)
        assertEquals(FreePlacement.Spot(0, 0), p.spots[0])
        p.spots.drop(1).forEach { assertTrue(it.bottom >= 208) }
    }

    @Test
    fun v16BadgeChoice() {
        val base = HomeItem("a.b")
        assertEquals(DoubleTapBadge.None, DoubleTapBadge.of(base))
        assertEquals(16, DoubleTapBadge.sizeDp(40))
        assertEquals(14, DoubleTapBadge.sizeDp(20))
    }
}

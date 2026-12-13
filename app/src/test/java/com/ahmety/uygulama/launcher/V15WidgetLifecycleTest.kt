package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// V15: kayıt/geri yükleme ve boyutlandırmanın sınır davranışı.
class V15WidgetLifecycleTest {

    @Test
    fun codecRoundTripKeepsNullSpotAndProvider() {
        val list = listOf(
            HomeWidget(7, null, 120, 80, "com.a/.W"),
            HomeWidget(9, FreePlacement.Spot(12, 300), 200, 100, "com.b/com.b.Wid"),
        )
        assertEquals(list, WidgetCodec.decode(WidgetCodec.encode(list)))
    }

    @Test
    fun codecDropsBrokenAndDuplicateLines() {
        val raw = "x\t1\t2\t3\t4\tp\n5\t\t\t0\t10\tp\n6\t1\t2\t30\t40\tq\n6\t9\t9\t50\t60\tq"
        val out = WidgetCodec.decode(raw)
        assertEquals(1, out.size)
        assertEquals(HomeWidget(6, FreePlacement.Spot(1, 2), 30, 40, "q"), out[0])
    }

    @Test
    fun leftHandleKeepsRightEdgeAndStopsAtScreenEdge() {
        val lim = WidgetSizing.Limits(40, 40)
        val start = WidgetSizing.Frame(right = 20, bottom = 100, w = 100, h = 100)
        val f = WidgetSizing.resize(start, WidgetSizing.Handle.LEFT, dx = -10_000, dy = 0, limits = lim, areaW = 360, areaH = 640)
        assertEquals(20, f.right)
        assertEquals(340, f.w)
        assertEquals(100, f.h)
    }

    @Test
    fun lockedAxisDoesNotChange() {
        val lim = WidgetSizing.Limits(40, 40, horizontal = true, vertical = false)
        val start = WidgetSizing.Frame(0, 0, 100, 100)
        val f = WidgetSizing.resize(start, WidgetSizing.Handle.BOTTOM_RIGHT, 50, 50, lim, 360, 640)
        assertEquals(100, f.h)
        assertEquals(0, f.bottom)
    }

    @Test
    fun mixedPlacementDoesNotOverlap() {
        val boxes = listOf(
            MixedLayout.Box(200, 120, null),
            MixedLayout.Box(64, 80, null),
            MixedLayout.Box(64, 80, null),
            MixedLayout.Box(64, 80, null),
        )
        val p = MixedLayout.place(360, 640, 64, 80, 8, boxes)
        assertTrue(p.fits.all { it })
        for (i in boxes.indices) for (j in boxes.indices) if (i < j) {
            val a = p.spots[i]; val b = p.spots[j]
            val overlap = a.right < b.right + boxes[j].w && b.right < a.right + boxes[i].w &&
                a.bottom < b.bottom + boxes[j].h && b.bottom < a.bottom + boxes[i].h
            assertFalse("$i/$j", overlap)
        }
    }
}

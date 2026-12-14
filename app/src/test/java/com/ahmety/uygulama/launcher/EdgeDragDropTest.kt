package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.Assert.assertEquals
import org.junit.Test

class EdgeDragDropTest {

    @Test fun yeniSayfadaParmaginAltinaKonuyor() {
        val s = LauncherState(pages = 3, items = listOf(HomeItem("a", spot = Spot(5, 5)), HomeItem("b")))
        val out = HomePages.moveItemTo(s, "a", 2, Spot(40, 120))
        assertEquals(2, out.items[0].page)
        assertEquals(Spot(40, 120), out.items[0].spot)
        // Öbür simgeye dokunulmuyor.
        assertEquals(s.items[1], out.items[1])
    }

    @Test fun olmayanSayfaSinirlaniyor() {
        val s = LauncherState(pages = 2, items = listOf(HomeItem("a")))
        assertEquals(1, HomePages.moveItemTo(s, "a", 9, Spot(0, 0)).items[0].page)
    }

    @Test fun widgetYeniSayfadaParmaginAltinaKonuyor() {
        val s = LauncherState(
            pages = 3,
            widgets = listOf(HomeWidget(7, Spot(5, 5), 200, 100), HomeWidget(8, Spot(0, 0), 100, 100)),
        )
        val out = HomePages.moveWidgetTo(s, 7, 2, Spot(30, 90))
        assertEquals(2, out.widgets[0].page)
        assertEquals(Spot(30, 90), out.widgets[0].spot)
        // Boyu korunuyor, öbür widget'a dokunulmuyor.
        assertEquals(200, out.widgets[0].widthDp)
        assertEquals(s.widgets[1], out.widgets[1])
        assertEquals(2, HomePages.moveWidgetTo(s, 7, 9, Spot(0, 0)).widgets[0].page)
    }
}

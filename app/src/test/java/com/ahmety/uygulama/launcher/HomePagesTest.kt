package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomePagesTest {

    private fun w(id: Int, page: Int) = HomeWidget(id, Spot(0, 0), 100, 100, page = page)

    @Test fun eskiKayitIlkSayfada() {
        val items = HomeCodec.decode(HomeCodec.encode(listOf(HomeItem("a"), HomeItem("b", page = 2))))
        assertEquals(listOf(0, 2), items.map { it.page })
        // Sütunu olmayan eski widget satırı silinmiyor, ilk sayfaya düşüyor.
        assertEquals(0, WidgetCodec.decode("7\t1\t2\t100\t80\tx").single().page)
        assertEquals(3, WidgetCodec.decode("7\t1\t2\t100\t80\tx\tbozuk\n8\t\t\t10\t10\t\t3").last().page)
    }

    @Test fun sayfaSayisiOgelereGoreDuzeliyor() {
        val s = HomePages.normalize(LauncherState(items = listOf(HomeItem("a", page = 3)), pages = 1))
        assertEquals(4, s.pages)
    }

    @Test fun sayfaEkleSinirda() {
        assertEquals(2, HomePages.addPage(LauncherState()).pages)
        assertEquals(HomePages.MAX, HomePages.addPage(LauncherState(pages = HomePages.MAX)).pages)
    }

    @Test fun bosSayfaKalkinciSonrakilerKayar() {
        val s = LauncherState(pages = 3, items = listOf(HomeItem("a"), HomeItem("b", page = 2)), widgets = listOf(w(1, 2)))
        val r = HomePages.removePage(s, 1)
        assertEquals(2, r.pages)
        assertEquals(listOf(0, 1), r.items.map { it.page })
        assertEquals(1, r.widgets.single().page)
        // Dolu sayfa kalkmıyor.
        assertEquals(s, HomePages.removePage(s, 2))
    }

    @Test fun ogeSayfayaTasinir() {
        val s = LauncherState(pages = 2, items = listOf(HomeItem("a", spot = Spot(1, 1))), widgets = listOf(w(5, 0)))
        val r = HomePages.moveItem(s, "a", 1)
        assertEquals(1, r.items.single().page)
        assertNull(r.items.single().spot)
        assertEquals(1, HomePages.moveWidget(s, 5, 9).widgets.single().page)
        assertEquals(listOf("a"), HomePages.itemsOn(r.items, 1).map { it.pkg })
    }
}

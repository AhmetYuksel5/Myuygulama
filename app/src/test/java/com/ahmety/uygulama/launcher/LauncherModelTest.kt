package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherModelTest {

    @Test
    fun kayitGidipGeliyor() {
        val items = listOf(
            HomeItem(
                "com.whatsapp",
                Spot(12, 40),
                mapOf(
                    IconGesture.DOUBLE to IconAction.Call("+90 532 111 22 33"),
                    IconGesture.UP to IconAction.Web("https://ör.nek/a?b=c\td%"),
                    IconGesture.LEFT to IconAction.App("com.android.chrome"),
                ),
            ),
            HomeItem("com.android.chrome"),
            HomeItem("x.y", null, mapOf(IconGesture.RIGHT to IconAction.WhatsApp("05321112233"))),
        )
        assertEquals(items, HomeCodec.decode(HomeCodec.encode(items)))
    }

    @Test
    fun bozukKayitDusuyor() {
        assertEquals(emptyList<HomeItem>(), HomeCodec.decode(null))
        assertEquals(emptyList<HomeItem>(), HomeCodec.decode(""))
        val r = HomeCodec.decode("a\t\t\tq=app:z\tt=nope:1\tu=call:\n\t1\t2\na\t5\t6")
        assertEquals(listOf(HomeItem("a")), r)
    }

    @Test
    fun dokunmaVarsayilaniKendiUygulamasi() {
        val item = HomeItem("p")
        assertEquals(IconAction.App("p"), item.actionFor(IconGesture.TAP))
        assertEquals(IconAction.None, item.actionFor(IconGesture.DOUBLE))
        assertFalse(item.hasDoubleTap)
        assertTrue(item.copy(actions = mapOf(IconGesture.DOUBLE to IconAction.App("q"))).hasDoubleTap)
    }

    @Test
    fun kaydirmaYonu() {
        val t = 40f
        assertNull(SwipeClassifier.classify(10f, 30f, t))
        assertEquals(IconGesture.UP, SwipeClassifier.classify(5f, -60f, t))
        assertEquals(IconGesture.DOWN, SwipeClassifier.classify(-20f, 60f, t))
        assertEquals(IconGesture.LEFT, SwipeClassifier.classify(-80f, 10f, t))
        assertEquals(IconGesture.RIGHT, SwipeClassifier.classify(80f, -30f, t))
        // Köşegen: hiçbiri.
        assertNull(SwipeClassifier.classify(60f, 55f, t))
    }

    @Test
    fun ciftDokunma() {
        assertEquals(IconGesture.TAP, SwipeClassifier.tapResult(hasDoubleTap = false, secondTapArrived = true))
        assertEquals(IconGesture.TAP, SwipeClassifier.tapResult(hasDoubleTap = true, secondTapArrived = false))
        assertEquals(IconGesture.DOUBLE, SwipeClassifier.tapResult(hasDoubleTap = true, secondTapArrived = true))
    }

    @Test
    fun turkceAramaHarfFarkiGormuyor() {
        assertEquals("instagram", LauncherSearch.fold("INSTAGRAM"))
        assertEquals("istanbul", LauncherSearch.fold("İstanbul"))
        assertTrue(LauncherSearch.score("Işık Market", "isik") > 0)
        assertTrue(LauncherSearch.score("ışık", "IŞIK") > 0)
        assertTrue(LauncherSearch.score("Çevir", "cev") > 0)
        assertTrue(LauncherSearch.score("Google Haritalar", "harita") > 0)
        assertEquals(0, LauncherSearch.score("Kamera", "xyz"))
        assertEquals(0, LauncherSearch.score("Kamera", "  "))
    }

    @Test
    fun aramaSiralamasiBastanEslesmeyiOneAliyor() {
        val r = LauncherSearch.rank(listOf("Takvim", "Google Takvim", "Mektup"), "tak") { it }
        assertEquals(listOf("Takvim", "Google Takvim"), r)
        assertEquals("05321112233", LauncherSearch.digits("0532 111-22 33"))
    }

    @Test
    fun yerlesimEkranaSigiyorVeBirbirineBinmiyor() {
        val icon = 52
        val cw = HomeLayout.cellWidth(icon)
        val ch = HomeLayout.cellHeight(icon, labels = true)
        val spots = HomeLayout.place(360, 700, icon, 8, true, listOf(Spot(0, 2000), null, null))
        assertEquals(700 - ch, spots[0].bottom)
        assertEquals(Spot(0, 0), spots[1])
        assertEquals(Spot(cw + 8, 0), spots[2])
        assertEquals(ch, HomeLayout.cellHeight(icon, true))
        assertEquals(icon + 2 * HomeLayout.CELL_PAD, HomeLayout.cellHeight(icon, false))
    }

    @Test
    fun birakilanYerEkranIcindeKaliyor() {
        assertEquals(Spot(0, 0), HomeLayout.dropSpot(360, 700, 64, 90, 400, 900))
        assertEquals(Spot(296, 610), HomeLayout.dropSpot(360, 700, 64, 90, -20, -5))
        assertEquals(Spot(196, 410), HomeLayout.dropSpot(360, 700, 64, 90, 100, 200))
    }
}

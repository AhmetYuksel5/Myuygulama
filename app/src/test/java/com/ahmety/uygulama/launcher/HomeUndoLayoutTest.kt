package com.ahmety.uygulama.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Kaldırmayı geri alma, sayfa noktalarının payı ve kalkış/iptal ayrımı. */
class HomeUndoLayoutTest {

    @Before
    @After
    fun temizle() {
        LauncherStore.setItems(emptyList())
        LauncherStore.customIcons.value.keys.forEach { LauncherStore.setCustomIcon(it, null) }
    }

    private fun change(pressed: Boolean, consumed: Boolean) = PointerInputChange(
        id = PointerId(0),
        uptimeMillis = 20,
        position = Offset(5f, 1f),
        pressed = pressed,
        previousUptimeMillis = 10,
        previousPosition = Offset(1f, 1f),
        previousPressed = true,
        isInitiallyConsumed = consumed,
    )

    @Test
    fun tuketilmisKalkisIptalSayiliyor() {
        assertNull(releaseOf(change(pressed = true, consumed = false)))
        assertNull(releaseOf(change(pressed = true, consumed = true)))
        assertEquals(UP, releaseOf(change(pressed = false, consumed = false)))
        assertEquals(CANCELLED, releaseOf(change(pressed = false, consumed = true)))
    }

    @Test
    fun simgeAynenGeriGeliyorOburleriKaymiyor() {
        LauncherStore.setItems(listOf(HomeItem("a"), HomeItem("b", name = "Ad"), HomeItem("c")))
        val pins = mapOf("a" to Spot(0, 0), "b" to Spot(72, 0), "c" to Spot(144, 0))
        val removed = LauncherStore.remove("b", pins)!!
        assertEquals(listOf(Spot(0, 0), Spot(144, 0)), LauncherStore.state.value.items.map { it.spot })
        LauncherStore.restore(removed)
        assertEquals(
            listOf(HomeItem("a", Spot(0, 0)), HomeItem("b", Spot(72, 0), name = "Ad"), HomeItem("c", Spot(144, 0))),
            LauncherStore.state.value.items,
        )
        // Arada yeniden eklendiyse ikinci kopya çıkmıyor.
        LauncherStore.restore(removed)
        assertEquals(3, LauncherStore.state.value.items.size)
        assertNull(LauncherStore.remove("yok"))
    }

    @Test
    fun klasordekiSirasinaKlasorIcindekilerleDonuyor() {
        val folder = HomeItem("klasor:1", Spot(10, 20), children = listOf(HomeItem("a"), HomeItem("b"), HomeItem("c")))
        LauncherStore.setItems(listOf(folder, HomeItem("d")))
        val child = LauncherStore.remove("b")!!
        LauncherStore.restore(child)
        assertEquals(folder, LauncherStore.state.value.items.first())

        LauncherStore.setCustomIcon("klasor:1", CustomIcon.Image("resim"))
        val whole = LauncherStore.remove("klasor:1")!!
        assertNull(LauncherStore.customIcons.value["klasor:1"])
        // Yeni klasör aynı numarayı alıyor; içindekilerden biri de ayrıca eklenmiş.
        LauncherStore.edit { HomeFolders.create(it, 0, null) }
        assertTrue(LauncherStore.add("a"))
        assertFalse(LauncherStore.add("a"))
        LauncherStore.restore(whole)
        val back = LauncherStore.state.value.items.first()
        assertNotEquals("klasor:1", back.pkg)
        assertEquals(listOf("b", "c"), back.children.map { it.pkg })
        assertEquals(CustomIcon.Image("resim"), LauncherStore.customIcons.value[back.pkg])
        assertNull(LauncherStore.customIcons.value["klasor:1"])
    }

    @Test
    fun klasoruKalkanOgeAnaSayfayaIniyor() {
        LauncherStore.setItems(listOf(HomeItem("klasor:1", children = listOf(HomeItem("a")))))
        val child = LauncherStore.remove("a")!!
        LauncherStore.remove("klasor:1")
        LauncherStore.restore(child)
        assertEquals(listOf(HomeItem("a")), LauncherStore.state.value.items)
    }

    @Test
    fun noktaPayiYalnizAltSirayiKaldiriyor() {
        fun box(s: Spot?, floor: Int) = MixedLayout.Box(64, 94, s, floor)
        val saved = listOf(Spot(0, 0), Spot(0, 102), Spot(0, 640 - 94), null, null)
        val none = MixedLayout.place(360, 640, 64, 94, 8, saved.map { box(it, 0) })
        val some = MixedLayout.place(360, 640, 64, 94, 8, saved.map { box(it, 16) })
        assertEquals(saved.take(3), none.spots.take(3))
        assertEquals(listOf(Spot(0, 16), Spot(0, 102), Spot(0, 546)), some.spots.take(3))
        assertEquals(listOf(Spot(72, 16), Spot(144, 16)), some.spots.drop(3))
        assertTrue(some.fits.all { it })
    }

    @Test
    fun buyukYazidaUstSiraYerindeKaliyor() {
        assertEquals(HomeLayout.LABEL_DP, HomeLayout.labelDp(13f))
        assertEquals(HomeLayout.LABEL_DP, HomeLayout.labelDp(11f))
        assertEquals(38, HomeLayout.labelDp(16.9f))
        val h = HomeLayout.cellHeight(52, true, 38)
        val top = Spot(0, 640 - 94)
        val placed = MixedLayout.place(360, 640, 64, h, 8, listOf(MixedLayout.Box(64, h, top, slack = 8)))
        assertEquals(Spot(0, 640 - h), placed.spots.single())
        assertTrue(placed.fits.single())
        // Boy yazıdan değil ekrandan taşıyorsa eskisi gibi geçici yer.
        val far = MixedLayout.place(360, 640, 64, h, 8, listOf(MixedLayout.Box(64, h, Spot(0, 600), slack = 8)))
        assertFalse(far.fits.single())
    }
}

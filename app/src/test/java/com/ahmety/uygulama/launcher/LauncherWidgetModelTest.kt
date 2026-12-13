package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import com.ahmety.uygulama.launcher.WidgetSizing.Frame
import com.ahmety.uygulama.launcher.WidgetSizing.Handle
import com.ahmety.uygulama.launcher.WidgetSizing.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherWidgetModelTest {

    // --- Rozet ---

    @Test
    fun rozetCiftDokunmaHedefiniGosteriyor() {
        assertEquals(DoubleTapBadge.None, DoubleTapBadge.of(HomeItem("a")))
        val app = HomeItem("a", actions = mapOf(IconGesture.DOUBLE to IconAction.App("b")))
        assertEquals(DoubleTapBadge.App("b"), DoubleTapBadge.of(app))
        assertEquals(
            DoubleTapBadge.Call,
            DoubleTapBadge.of(HomeItem("a", actions = mapOf(IconGesture.DOUBLE to IconAction.Call("1")))),
        )
        assertEquals(
            DoubleTapBadge.WhatsApp,
            DoubleTapBadge.of(HomeItem("a", actions = mapOf(IconGesture.DOUBLE to IconAction.WhatsApp("1")))),
        )
        assertEquals(
            DoubleTapBadge.Web,
            DoubleTapBadge.of(HomeItem("a", actions = mapOf(IconGesture.DOUBLE to IconAction.Web("x.y")))),
        )
    }

    @Test
    fun rozetKendiUygulamasindaVeBaskaHareketteYok() {
        val self = HomeItem("a", actions = mapOf(IconGesture.DOUBLE to IconAction.App("a")))
        assertEquals(DoubleTapBadge.None, DoubleTapBadge.of(self))
        val swipe = HomeItem("a", actions = mapOf(IconGesture.UP to IconAction.App("b")))
        assertEquals(DoubleTapBadge.None, DoubleTapBadge.of(swipe))
        val tap = HomeItem("a", actions = mapOf(IconGesture.TAP to IconAction.App("b")))
        assertEquals(DoubleTapBadge.None, DoubleTapBadge.of(tap))
    }

    @Test
    fun rozetBoyuSimgeyleBuyuyor() {
        assertEquals(21, DoubleTapBadge.sizeDp(52))
        assertEquals(29, DoubleTapBadge.sizeDp(72))
        assertEquals(14, DoubleTapBadge.sizeDp(20))
        assertTrue(DoubleTapBadge.sizeDp(36) < DoubleTapBadge.sizeDp(72))
    }

    // --- Kayıt ---

    @Test
    fun widgetKaydiGidipGeliyor() {
        val list = listOf(
            HomeWidget(12, Spot(8, 120), 250, 110, "com.todo/.ListWidget"),
            HomeWidget(13, null, 180, 180, ""),
        )
        assertEquals(list, WidgetCodec.decode(WidgetCodec.encode(list)))
        assertEquals("com.todo", list[0].providerPackage)
    }

    @Test
    fun bozukWidgetKaydiDusuyor() {
        assertEquals(emptyList<HomeWidget>(), WidgetCodec.decode(null))
        assertEquals(emptyList<HomeWidget>(), WidgetCodec.decode(""))
        // Kimliksiz, boyutsuz, sıfır boylu satırlar düşüyor; aynı kimlik bir kez.
        val r = WidgetCodec.decode("x\t1\t2\t3\t4\n5\t\t\t0\t40\n6\t1\t\t100\t50\n6\t9\t9\t60\t60\n7\t1\t2")
        assertEquals(listOf(HomeWidget(6, null, 100, 50, "")), r)
    }

    // --- Boyutlandırma ---

    private val free = Limits(minW = 60, minH = 40)

    @Test
    fun sinirlarSaglayicidanGeliyor() {
        val l = WidgetSizing.limits(250, 110, 0, 40, 0, 300, horizontal = true, vertical = false)
        assertEquals(250, l.minW)
        assertEquals(40, l.minH)
        assertEquals(Int.MAX_VALUE, l.maxW)
        assertEquals(300, l.maxH)
        assertFalse(l.vertical)
        // Hiç değer yoksa en küçük boy taban; max min'den küçük olamaz.
        val z = WidgetSizing.limits(0, 0, 0, 0, 20, 0, horizontal = true, vertical = true)
        assertEquals(WidgetSizing.FLOOR, z.minW)
        assertEquals(WidgetSizing.FLOOR, z.maxW)
    }

    @Test
    fun sagTutamakSolKenariSabitTutuyor() {
        // Alan 400x800; widget sağdan 100, alttan 200, 200x100 → sol 100, üst 500.
        val start = Frame(100, 200, 200, 100)
        val f = WidgetSizing.resize(start, Handle.RIGHT, 37, 0, free, 400, 800)
        assertEquals(236, f.w) // 237 → 4'e yaslandı
        assertEquals(400 - 100 - 236, f.right) // sol kenar 100'de kaldı
        assertEquals(start.bottom, f.bottom)
        assertEquals(start.h, f.h)
    }

    @Test
    fun solVeUstTutamakSagAltKenariSabitTutuyor() {
        val start = Frame(100, 200, 200, 100)
        val f = WidgetSizing.resize(start, Handle.TOP_LEFT, -20, -30, free, 400, 800)
        assertEquals(220, f.w)
        assertEquals(132, f.h) // 130 → 132
        assertEquals(100, f.right)
        assertEquals(200, f.bottom)
    }

    @Test
    fun altTutamakUstKenariSabitTutuyor() {
        val start = Frame(0, 200, 200, 100)
        val f = WidgetSizing.resize(start, Handle.BOTTOM, 0, 52, free, 400, 800)
        assertEquals(152, f.h)
        // Üst kenar 800-200-100 = 500'de; alt kenar 500+152 → alttan 148.
        assertEquals(148, f.bottom)
    }

    @Test
    fun enKucukVeEnBuyukBoyAsilmiyor() {
        val start = Frame(0, 0, 200, 100)
        val lim = Limits(minW = 120, minH = 80, maxW = 240, maxH = 160)
        assertEquals(120, WidgetSizing.resize(start, Handle.LEFT, 500, 0, lim, 400, 800).w)
        assertEquals(240, WidgetSizing.resize(start, Handle.LEFT, -500, 0, lim, 400, 800).w)
        assertEquals(80, WidgetSizing.resize(start, Handle.TOP, 0, 300, lim, 400, 800).h)
        assertEquals(160, WidgetSizing.resize(start, Handle.TOP, 0, -300, lim, 400, 800).h)
    }

    @Test
    fun ekranDisinaTasmiyor() {
        // Sağ kenara 10 dp kalmış widget sağa en çok 10 dp büyüyebilir.
        val start = Frame(10, 0, 200, 100)
        val f = WidgetSizing.resize(start, Handle.RIGHT, 300, 0, free, 400, 800, snap = 1)
        assertEquals(210, f.w)
        assertEquals(0, f.right)
        // Alt kenar ekranın altını geçmiyor.
        val g = WidgetSizing.resize(Frame(0, 6, 200, 100), Handle.BOTTOM, 0, 90, free, 400, 800, snap = 1)
        assertEquals(106, g.h)
        assertEquals(0, g.bottom)
    }

    @Test
    fun kapaliEksenDegismiyor() {
        val start = Frame(100, 40, 200, 100)
        val onlyH = Limits(minW = 60, minH = 40, vertical = false)
        val f = WidgetSizing.resize(start, Handle.BOTTOM_RIGHT, 40, 60, onlyH, 400, 800)
        assertEquals(240, f.w)
        assertEquals(60, f.right)
        assertEquals(100, f.h)
        assertEquals(40, f.bottom)
        val none = Limits(minW = 60, minH = 40, horizontal = false, vertical = false)
        assertEquals(start, WidgetSizing.resize(start, Handle.TOP_LEFT, -40, -60, none, 400, 800))
    }

    @Test
    fun yaslamaVeKenarDurumlari() {
        assertEquals(100, WidgetSizing.clamp(101, 40, 500, 4))
        assertEquals(104, WidgetSizing.clamp(102, 40, 500, 4))
        assertEquals(103, WidgetSizing.clamp(103, 40, 500, 1))
        // Yaslama sınırın altına düşürmüyor.
        assertEquals(41, WidgetSizing.clamp(40, 41, 500, 4))
        // Sınır ters verilirse en küçük kazanır.
        assertEquals(60, WidgetSizing.clamp(10, 60, 30, 4))
    }

    @Test
    fun ilkBoyEkranaSigiyor() {
        assertEquals(250 to 110, WidgetSizing.initial(250, 110, 400, 800))
        assertEquals(400 to 40, WidgetSizing.initial(900, 0, 400, 800))
        assertEquals(400 to 300, WidgetSizing.fit(500, 300, 400, 800))
    }

    // --- Ortak yerleşim ---

    private fun overlap(a: Spot, aw: Int, ah: Int, b: Spot, bw: Int, bh: Int) =
        a.right < b.right + bw && b.right < a.right + aw && a.bottom < b.bottom + bh && b.bottom < a.bottom + ah

    @Test
    fun yalnizSimgelerEskiIzgaradaDiziliyor() {
        val boxes = List(5) { MixedLayout.Box(64, 94, null) }
        val r = MixedLayout.place(300, 600, 64, 94, 8, boxes)
        val old = HomeLayout.place(300, 600, 52, 8, true, List(5) { null })
        assertEquals(old.spots, r.spots)
        assertTrue(r.fits.all { it })
    }

    @Test
    fun karisikBoylarBinismiyor() {
        val boxes = listOf(
            MixedLayout.Box(64, 94, null),
            MixedLayout.Box(64, 94, Spot(0, 0)),
            MixedLayout.Box(250, 110, null),
            MixedLayout.Box(64, 94, null),
            MixedLayout.Box(140, 140, null),
            MixedLayout.Box(64, 94, null),
        )
        val r = MixedLayout.place(360, 800, 64, 94, 8, boxes)
        assertEquals(Spot(0, 0), r.spots[1])
        for (i in boxes.indices) {
            val b = boxes[i]
            val s = r.spots[i]
            assertTrue("ekranda $i", s.right >= 0 && s.right + b.w <= 360 && s.bottom >= 0 && s.bottom + b.h <= 800)
            for (j in boxes.indices) {
                if (i == j) continue
                assertFalse("$i ile $j", overlap(s, b.w, b.h, r.spots[j], boxes[j].w, boxes[j].h))
            }
        }
        assertTrue(r.fits.all { it })
    }

    @Test
    fun widgetSimgelerinYaninaOturuyor() {
        // Sağ altta tek simge; 200 dp'lik widget aynı satırda solunda yer bulmalı.
        val boxes = listOf(MixedLayout.Box(64, 94, Spot(0, 0)), MixedLayout.Box(200, 90, null))
        val r = MixedLayout.place(360, 800, 64, 94, 8, boxes)
        assertEquals(0, r.spots[1].bottom)
        assertEquals(72, r.spots[1].right)
    }

    @Test
    fun sigmayanKayitliYerGeciciVeSabitlenmez() {
        // Yatay ekranda yükseklik az: alttan 500'deki widget sığmıyor.
        val boxes = listOf(MixedLayout.Box(200, 100, Spot(0, 500)), MixedLayout.Box(64, 94, null))
        val r = MixedLayout.place(700, 300, 64, 94, 8, boxes)
        assertFalse(r.fits[0])
        assertTrue(r.fits[1])
        assertTrue(r.spots[0].bottom + 100 <= 300)
        assertFalse(overlap(r.spots[0], 200, 100, r.spots[1], 64, 94))
    }

    @Test
    fun yanaTasanKayitliYerIceriAliniyor() {
        val r = MixedLayout.place(300, 800, 64, 94, 8, listOf(MixedLayout.Box(250, 100, Spot(200, 10))))
        assertEquals(Spot(50, 10), r.spots[0])
        assertTrue(r.fits[0])
    }

    @Test
    fun hicYerYoksaUsteYaslaniyor() {
        val boxes = listOf(MixedLayout.Box(300, 300, Spot(0, 0)), MixedLayout.Box(300, 300, null))
        val r = MixedLayout.place(300, 300, 64, 94, 8, boxes)
        assertFalse(r.fits[1])
        assertEquals(0, r.spots[1].bottom)
        assertTrue(MixedLayout.place(300, 300, 64, 94, 8, emptyList()).spots.isEmpty())
    }
}

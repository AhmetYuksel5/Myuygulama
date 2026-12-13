package com.ahmety.uygulama.feature.gestures

import com.ahmety.uygulama.feature.gestures.FreePlacement.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FreePlacementTest {
    private val w = 72
    private val h = 82
    private val gap = 2

    @Test
    fun yeriOlmayanlarSagAlttanDiziliyor() {
        val r = FreePlacement.place(328, w, h, gap, listOf(null, null, null, null, null))
        // 328 enine 4 hücre sığıyor; ilk dördü alt sırada sağdan sola, beşincisi üstte en sağda.
        assertEquals(Spot(0, 0), r.spots[0])
        assertEquals(Spot(74, 0), r.spots[1])
        assertEquals(Spot(222, 0), r.spots[3])
        assertEquals(Spot(0, 84), r.spots[4])
        assertEquals(84 + h, r.height)
    }

    @Test
    fun kayitliYerKorunuyorVeYenisiOnaBinmiyor() {
        val r = FreePlacement.place(328, w, h, gap, listOf(Spot(0, 0), null))
        assertEquals(Spot(0, 0), r.spots[0])
        assertEquals(Spot(74, 0), r.spots[1])
    }

    @Test
    fun ekranDaralincaYerSigdiriliyor() {
        val r = FreePlacement.place(200, w, h, gap, listOf(Spot(300, 10)))
        assertEquals(Spot(128, 10), r.spots[0])
        assertEquals(10 + h, r.height)
    }

    @Test
    fun kendiliğindenOturanlarHicBirbirineBinmiyor() {
        val saved = listOf(Spot(30, 40), null, Spot(100, 0), null, null, null, null, Spot(0, 200), null)
        val r = FreePlacement.place(328, w, h, gap, saved)
        val auto = saved.indices.filter { saved[it] == null }
        for (i in r.spots.indices) for (j in auto) {
            if (i == j) continue
            val a = r.spots[i]
            val b = r.spots[j]
            assertFalse("$i/$j", a.right < b.right + w && b.right < a.right + w && a.bottom < b.bottom + h && b.bottom < a.bottom + h)
        }
    }
}

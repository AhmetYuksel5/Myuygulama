package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbArcTest {
    // Tipik telefon: kartın iç eni ~328 dp; dp = px kabul. Değerler ShortcutPanel'deki gibi.
    private fun place(n: Int, width: Int = 328) = ThumbArc.place(n, width, 72, 80, 120, 84, 80)

    private data class Box(val l: Double, val t: Double, val r: Double, val b: Double) {
        fun hits(o: Box) = l < o.r && o.l < r && t < o.b && o.t < b
    }

    /** Hücrenin görünen parçaları: üstte 48'lik simge, altında ~60 enli ad. */
    private fun parts(x: Int, y: Int): List<Box> {
        val top = y - 40 + 8.0
        return listOf(Box(x - 24.0, top, x + 24.0, top + 48), Box(x - 30.0, top + 54, x + 30.0, top + 66))
    }

    @Test
    fun simgeVeAdlarBirbirineBinmiyorVeKutudaKaliyor() {
        for (n in 1..16) {
            for (w in listOf(300, 328, 380)) {
                val p = place(n, w)
                assertEquals(n, p.centers.size)
                p.centers.forEach { (x, y) ->
                    assertTrue("n=$n w=$w x=$x", x - 36 >= -1 && x + 36 <= w + 1)
                    assertTrue("n=$n w=$w y=$y", y - 40 >= -1 && y + 40 <= p.height + 1)
                }
                for (i in p.centers.indices) for (j in i + 1 until p.centers.size) {
                    val a = parts(p.centers[i].first, p.centers[i].second)
                    val b = parts(p.centers[j].first, p.centers[j].second)
                    assertFalse("n=$n w=$w $i/$j", a.any { x -> b.any { y -> x.hits(y) } })
                }
            }
        }
    }

    @Test
    fun onBirKisayolUcYaydaKalir() {
        assertTrue(place(11).height <= 380)
    }

    @Test
    fun ilkHucreKoseyeEnYakinYayda() {
        val p = place(11)
        val px = 328 - 36.0
        val py = p.height - 40.0
        val d = p.centers.map { (x, y) -> Math.hypot(px - x, py - y) }
        assertTrue(d.first() < d.last())
    }
}

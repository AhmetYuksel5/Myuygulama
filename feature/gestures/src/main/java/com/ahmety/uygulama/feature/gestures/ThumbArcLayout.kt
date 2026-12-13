package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hücreleri sağ alt köşe çevresindeki iç içe çeyrek yaylara dizer: sağ elle
 * tutulan telefonda başparmak o köşeden döner, ızgaranın sol üstü ona uzak
 * kalıyordu (kullanıcı 2026-12-13). Hesap [ThumbArc]'ta, bilgisayarda sınanıyor.
 */
internal class ThumbArcLayout(
    context: Context,
    private val cellW: Int,
    private val cellH: Int,
    private val firstRadius: Int,
    private val ring: Int,
    private val minStep: Int,
) : ViewGroup(context) {

    private var placement: ThumbArc.Placement? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val cellSpecW = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val cellSpecH = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cellSpecW, cellSpecH)
        val result = ThumbArc.place(childCount, width, cellW, cellH, firstRadius, ring, minStep)
        placement = result
        setMeasuredDimension(width, result.height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val centers = placement?.centers ?: return
        for (i in 0 until childCount) {
            val child: View = getChildAt(i)
            val (cx, cy) = centers.getOrNull(i) ?: continue
            val left = cx - cellW / 2
            val top = cy - cellH / 2
            child.layout(left, top, left + cellW, top + cellH)
        }
    }
}

internal object ThumbArc {

    /** Hücre merkezleri (sırayla) ve kutunun toplam yüksekliği. */
    data class Placement(val centers: List<Pair<Int, Int>>, val height: Int)

    /**
     * İlk yay köşeye en yakın olanı; dolunca bir dıştakine geçiliyor. Her
     * yayda hücreler soldan (alt) sağa (üst) diziliyor; son yaydaki az sayıda
     * hücre yayın tamamına yayılıyor, bir uca yığılmıyor. Ekranın soluna
     * taşacak kısım yayın kullanılan aralığından çıkarılıyor.
     */
    fun place(count: Int, width: Int, cellW: Int, cellH: Int, firstRadius: Int, ring: Int, minStep: Int): Placement {
        if (count <= 0 || width <= 0) return Placement(emptyList(), 0)
        // Dönme noktası: en sağdaki ve en alttaki hücre tam görünsün diye yarım hücre içeride.
        val px = width - cellW / 2.0
        // Yaylar ve her birinde kaç hücre: açı 0 = tam yukarı, 90° = tam sola.
        val rings = mutableListOf<Triple<Double, Double, Int>>() // yarıçap, açı sınırı, sayı
        var left = count
        var radius = firstRadius.toDouble()
        var guard = 0
        while (left > 0 && guard++ < 20) {
            val reach = px - cellW / 2.0
            val maxAngle = if (reach >= radius) Math.PI / 2 else asin(reach / radius)
            val capacity = (floor(radius * maxAngle / minStep).toInt() + 1).coerceAtLeast(1)
            val n = min(capacity, left)
            rings += Triple(radius, maxAngle, n)
            left -= n
            radius += ring
        }
        val outer = rings.last().first
        val py = outer + cellH / 2.0
        val centers = mutableListOf<Pair<Int, Int>>()
        rings.forEach { (r, maxAngle, n) ->
            for (i in 0 until n) {
                // Sol uçtan (maxAngle) yukarıya (0) doğru eşit aralık.
                val angle = if (n == 1) maxAngle / 2 else maxAngle * (1 - i.toDouble() / (n - 1))
                val x = px - r * sin(angle)
                val y = py - r * cos(angle)
                centers += x.roundToInt() to y.roundToInt()
            }
        }
        return Placement(centers, (py + cellH / 2.0).roundToInt())
    }
}

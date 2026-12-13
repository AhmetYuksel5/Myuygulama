package com.ahmety.uygulama.feature.gestures

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Kısayolların serbest dizildiği alan (kullanıcı 2026-12-13: "elle serbest
 * taşıyabilmeliyim, otomatik sıralama olmasın"). Simgeye basılı tutup
 * sürükleyince istenen yere bırakılıyor. Yerler sağ alt köşeye göre tutuluyor;
 * alan yalnız en üstteki simge kadar yükseliyor.
 */
@SuppressLint("ViewConstructor")
internal class FreeShortcutLayout(
    context: Context,
    private val cellW: Int,
    private val cellH: Int,
    private val gap: Int,
) : ViewGroup(context) {

    /** Her hücrenin kayıtlı yeri (px); null = sağ alttan kendiliğinden. */
    private val spots = mutableListOf<FreePlacement.Spot?>()
    private var placed: List<FreePlacement.Spot> = emptyList()
    private var dragging: View? = null

    /** Sürüklerken başlangıç yüksekliği ve parmak üstten taşınca eklenen pay. */
    private var dragBase = 0
    private var dragExtra = 0

    /**
     * Hücre ekler. [onDrop] bırakınca bütün hücrelerin o anki yerleriyle
     * çağrılıyor: ilk taşımada öbürleri de oldukları yere sabitleniyor, yoksa
     * boşalan yere kendiliğinden kayıp "otomatik sıralama" sürerdi.
     */
    fun addCell(
        view: View,
        spot: FreePlacement.Spot?,
        onTap: () -> Unit,
        onLift: () -> Unit,
        onDrop: (List<FreePlacement.Spot>) -> Unit,
        onMenu: (View) -> Unit = {},
        onMenuCancel: () -> Unit = {},
    ) {
        addView(view)
        spots += spot
        // Erişilebilirlik hizmeti dokunmayı tıklama olarak yapıyor.
        view.setOnClickListener { onTap() }
        attachDrag(view, onTap, onLift, onDrop, onMenu, onMenuCancel)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val w = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(w, h)
        val result = FreePlacement.place(width, cellW, cellH, gap, spots)
        placed = result.spots
        // Sürüklerken alan büyümüyor (kullanıcı 2026-12-13: "iki katına çıkıp
        // küçülmesine gerek yok"); simge alanın içinde taşınıyor.
        // Yalnız parmak üst kenarı geçerse, geçtiği kadar uzuyor.
        setMeasuredDimension(width, if (dragging != null) max(result.height, dragBase + dragExtra) else result.height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t
        for (i in 0 until childCount) {
            val spot = placed.getOrNull(i) ?: continue
            val left = width - spot.right - cellW
            val top = height - spot.bottom - cellH
            getChildAt(i).layout(left, top, left + cellW, top + cellH)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(
        view: View,
        onTap: () -> Unit,
        onLift: () -> Unit,
        onDrop: (List<FreePlacement.Spot>) -> Unit,
        onMenu: (View) -> Unit,
        onMenuCancel: () -> Unit,
    ) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        val longMs = ViewConfiguration.getLongPressTimeout().toLong()
        var downX = 0f
        var downY = 0f
        var lifted = false
        var moved = false
        // Kalktıktan sonra parmak gerçekten taşıdı mı: basılı tutup
        // kıpırdatmadan bırakmak menüyü açıyor (kullanıcı 2026-12-13:
        // "ayarlara girmeden silebileyim").
        var dragged = false
        // Basılı tutunca menü hemen açılıyor (telefonların ana ekranı gibi);
        // parmak kayarsa menü kapanıp taşımaya geçiliyor.
        val lift = Runnable {
            lifted = true
            beginDrag(view)
            onLift()
            onMenu(view)
        }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    lifted = false
                    moved = false
                    dragged = false
                    v.isPressed = true
                    v.postDelayed(lift, longMs)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (lifted) {
                        if (!dragged && hypot(dx, dy) > slop) {
                            dragged = true
                            onMenuCancel()
                        }
                        if (dragged) follow(v, dx, dy)
                    } else if (!moved && hypot(dx, dy) > slop) {
                        // Basılı tutmadan kayan parmak taşımıyor da dokunmuyor da.
                        moved = true
                        v.removeCallbacks(lift)
                        v.isPressed = false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.removeCallbacks(lift)
                    v.isPressed = false
                    if (lifted && !dragged) {
                        // Menü açık kalıyor; simge yerine dönüyor.
                        cancelDrag(v)
                    } else if (lifted) {
                        endDrag(v, onDrop)
                    } else if (!moved) {
                        v.playSoundEffect(SoundEffectConstants.CLICK)
                        onTap()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(lift)
                    v.isPressed = false
                    if (lifted && dragged) endDrag(v, onDrop) else if (lifted) cancelDrag(v)
                }
            }
            true
        }
    }

    private fun beginDrag(view: View) {
        dragging = view
        dragBase = height
        dragExtra = 0
        parent?.requestDisallowInterceptTouchEvent(true)
        view.isPressed = false
        view.translationZ = cellH / 6f
        view.scaleX = 1.08f
        view.scaleY = 1.08f
        view.alpha = 0.9f
    }

    private fun follow(view: View, dx: Float, dy: Float) {
        val left = (view.left + dx).coerceIn(0f, (width - cellW).toFloat().coerceAtLeast(0f))
        val wanted = view.top + dy
        if (wanted < 0f) {
            val limit = (resources.displayMetrics.heightPixels / 2 - dragBase).coerceAtLeast(0)
            val extra = (dragExtra - wanted.toInt()).coerceAtMost(limit)
            if (extra > dragExtra) {
                dragExtra = extra
                requestLayout()
            }
        }
        val top = wanted.coerceIn(0f, (height - cellH).toFloat().coerceAtLeast(0f))
        view.translationX = left - view.left
        view.translationY = top - view.top
    }

    /** Taşımadan bırakıldı: görünüş eski hâline, yer değişmiyor. */
    private fun cancelDrag(view: View) {
        view.translationX = 0f
        view.translationY = 0f
        view.translationZ = 0f
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
        dragging = null
        requestLayout()
    }

    private fun endDrag(view: View, onDrop: (List<FreePlacement.Spot>) -> Unit) {
        val index = indexOfChild(view)
        val left = (view.left + view.translationX).roundToInt()
        val top = (view.top + view.translationY).roundToInt()
        val mine = FreePlacement.Spot(
            right = (width - left - cellW).coerceAtLeast(0),
            bottom = (height - top - cellH).coerceAtLeast(0),
        )
        view.translationX = 0f
        view.translationY = 0f
        view.translationZ = 0f
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
        dragging = null
        val all = placed.mapIndexed { i, spot -> if (i == index) mine else spot }
        all.forEachIndexed { i, spot -> spots[i] = spot }
        requestLayout()
        onDrop(all)
    }
}

/** Serbest yerleşimin hesabı; Android'e bağlı değil, bilgisayarda sınanıyor. */
object FreePlacement {

    /** Hücrenin sağ ve alt kenarlarının alanın sağ ve alt kenarına uzaklığı. */
    data class Spot(val right: Int, val bottom: Int)

    data class Result(val spots: List<Spot>, val height: Int)

    /**
     * Kayıtlı yerler olduğu gibi (yalnız ekrana sığdırılarak) kalıyor. Yeri
     * olmayanlar sağ alttan başlayan sıkı ızgarada, kayıtlı simgelerin
     * üstüne binmeyen ilk boş hücreye oturuyor: yeni eklenen kısayol
     * başparmağın yakınında görünsün.
     */
    fun place(width: Int, cellW: Int, cellH: Int, gap: Int, saved: List<Spot?>): Result {
        if (saved.isEmpty() || width <= 0) return Result(emptyList(), 0)
        val maxRight = (width - cellW).coerceAtLeast(0)
        val out = arrayOfNulls<Spot>(saved.size)
        val taken = mutableListOf<Spot>()
        saved.forEachIndexed { i, spot ->
            if (spot != null) {
                val fit = Spot(spot.right.coerceIn(0, maxRight), spot.bottom.coerceAtLeast(0))
                out[i] = fit
                taken += fit
            }
        }
        val columns = ((width + gap) / (cellW + gap)).coerceAtLeast(1)
        var slot = 0
        saved.indices.filter { out[it] == null }.forEach { i ->
            while (true) {
                val candidate = Spot(
                    right = (slot % columns) * (cellW + gap),
                    bottom = (slot / columns) * (cellH + gap),
                )
                slot++
                if (taken.none { overlaps(it, candidate, cellW, cellH) }) {
                    out[i] = candidate
                    taken += candidate
                    break
                }
            }
        }
        val spots = out.map { it!! }
        val height = spots.maxOf { it.bottom + cellH }
        return Result(spots, height)
    }

    private fun overlaps(a: Spot, b: Spot, w: Int, h: Int): Boolean =
        a.right < b.right + w && b.right < a.right + w && a.bottom < b.bottom + h && b.bottom < a.bottom + h
}

package com.ahmety.uygulama.feature.gestures.overlay

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import kotlin.math.max

/**
 * Çocuklarını soldan sağa dizer, satır dolunca alt satıra geçer.
 *
 * Neden var: overlay'lerdeki çip ve düğme sıraları HorizontalScrollView
 * içindeydi; sağda kalan eylem görünmüyordu ve kaydırılabildiği de belli
 * değildi. Sarmak her eylemi ekranda tutuyor. Platformda View tabanlı bir
 * FlowLayout yok, Compose'un FlowRow'u da View overlay'lerinde kullanılamıyor.
 *
 * Aralıklar piksel cinsindendir; [OverlayStyle.wrapRow] dp'den çevirir.
 * Sağdan sola dillerde sıra kendiliğinden ters döner.
 */
class WrapLayout(context: Context) : ViewGroup(context) {

    /** Aynı satırdaki iki çocuk arası, piksel. */
    var horizontalSpacing: Int = 0
        set(value) {
            field = value
            requestLayout()
        }

    /** İki satır arası, piksel. */
    var verticalSpacing: Int = 0
        set(value) {
            field = value
            requestLayout()
        }

    /**
     * Satırın yatay hizası: [Gravity.START], [Gravity.CENTER_HORIZONTAL] ya da
     * [Gravity.END]. Varsayılan başta; düğme sıralarında birincil eylemi sağa
     * almak için END verilir.
     */
    var gravity: Int = Gravity.START
        set(value) {
            field = value
            requestLayout()
        }

    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams = MarginLayoutParams(context, attrs)

    override fun generateLayoutParams(p: LayoutParams): LayoutParams =
        if (p is MarginLayoutParams) MarginLayoutParams(p) else MarginLayoutParams(p)

    override fun checkLayoutParams(p: LayoutParams?): Boolean = p is MarginLayoutParams

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val available = if (widthMode == MeasureSpec.UNSPECIFIED) {
            Int.MAX_VALUE
        } else {
            widthSize - paddingLeft - paddingRight
        }

        var lineWidth = 0
        var lineHeight = 0
        var widest = 0
        var total = 0
        var lines = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0)
            val lp = child.layoutParams as MarginLayoutParams
            val w = child.measuredWidth + lp.leftMargin + lp.rightMargin
            val h = child.measuredHeight + lp.topMargin + lp.bottomMargin
            if (lineWidth > 0 && lineWidth + horizontalSpacing + w > available) {
                widest = max(widest, lineWidth)
                total += lineHeight
                lines++
                lineWidth = 0
                lineHeight = 0
            }
            lineWidth += if (lineWidth > 0) horizontalSpacing + w else w
            lineHeight = max(lineHeight, h)
        }
        if (lineWidth > 0) {
            widest = max(widest, lineWidth)
            total += lineHeight
            lines++
        }
        if (lines > 1) total += (lines - 1) * verticalSpacing

        val wantedWidth = widest + paddingLeft + paddingRight
        val width = when (widthMode) {
            MeasureSpec.EXACTLY -> widthSize
            MeasureSpec.AT_MOST -> minOf(wantedWidth, widthSize)
            else -> wantedWidth
        }
        val wantedHeight = total + paddingTop + paddingBottom
        setMeasuredDimension(
            max(width, suggestedMinimumWidth),
            resolveSize(max(wantedHeight, suggestedMinimumHeight), heightMeasureSpec),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val available = r - l - paddingLeft - paddingRight
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val line = ArrayList<View>()
        var lineWidth = 0
        var lineHeight = 0
        var top = paddingTop

        fun place() {
            if (line.isEmpty()) return
            val slack = (available - lineWidth).coerceAtLeast(0)
            val horizontal = Gravity.getAbsoluteGravity(gravity, layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK
            // Sağdan sola dizilişte "baş" sağ kenar; hizayı mutlak yöne çevirip
            // sırayı ters yürütüyoruz ki ilk çocuk yine okuma yönünün başında olsun.
            val offset = when (horizontal) {
                Gravity.CENTER_HORIZONTAL -> slack / 2
                Gravity.RIGHT -> slack
                else -> 0
            }
            var x = paddingLeft + offset
            val ordered = if (rtl) line.asReversed() else line
            for (child in ordered) {
                val lp = child.layoutParams as MarginLayoutParams
                val h = child.measuredHeight + lp.topMargin + lp.bottomMargin
                // Satırdaki farklı boydaki öğeler ortada hizalanır: simgeli düğme
                // ile çip yan yana gelince göz tek bir çizgi görsün.
                val y = top + (lineHeight - h) / 2 + lp.topMargin
                val left = x + lp.leftMargin
                child.layout(left, y, left + child.measuredWidth, y + child.measuredHeight)
                x += child.measuredWidth + lp.leftMargin + lp.rightMargin + horizontalSpacing
            }
            top += lineHeight + verticalSpacing
            line.clear()
            lineWidth = 0
            lineHeight = 0
        }

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val lp = child.layoutParams as MarginLayoutParams
            val w = child.measuredWidth + lp.leftMargin + lp.rightMargin
            val h = child.measuredHeight + lp.topMargin + lp.bottomMargin
            if (line.isNotEmpty() && lineWidth + horizontalSpacing + w > available) place()
            lineWidth += if (line.isNotEmpty()) horizontalSpacing + w else w
            lineHeight = max(lineHeight, h)
            line += child
        }
        place()
    }
}

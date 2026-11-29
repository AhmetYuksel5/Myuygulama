package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/**
 * Boş durum çizimleri.
 *
 * Hepsi Canvas'a çiziliyor: pakete resim koymak hem yer kaplıyor hem de
 * temayla birlikte değişmiyor. Renk uygulamanın kendi paletinden geldiği
 * için koyu temada da doğru duruyor.
 *
 * Boş ekranlar tek satır gri yazıydı — oysa bunlar uygulamanın en çok
 * görülen anları: desteyi bitirdiğin an, henüz hiçbir şey kaydetmediğin an.
 */
object MerkezGlyphs {

    /** Üst üste duran üç kart — boş deste. */
    @Composable
    fun CardStack(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(96.dp)) {
            val w = size.width * 0.60f
            val h = size.height * 0.66f
            listOf(2, 1, 0).forEach { index ->
                rotate(degrees = -index * 8f, pivot = center) {
                    drawRoundRect(
                        color = color.copy(alpha = 0.20f + 0.24f * (2 - index)),
                        topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(10.dp.toPx()),
                    )
                }
            }
        }
    }

    /** Yan yana üç kitap sırtı ve altında raf — boş kitaplık. */
    @Composable
    fun Shelf(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(96.dp)) {
            val width = size.width * 0.17f
            val gap = size.width * 0.07f
            val heights = listOf(0.62f, 0.78f, 0.52f)
            var x = (size.width - (width * 3 + gap * 2)) / 2f
            heights.forEachIndexed { index, factor ->
                val h = size.height * factor
                drawRoundRect(
                    color = color.copy(alpha = 0.30f + index * 0.20f),
                    topLeft = Offset(x, size.height * 0.86f - h),
                    size = Size(width, h),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
                x += width + gap
            }
            drawRoundRect(
                color = color.copy(alpha = 0.55f),
                topLeft = Offset(size.width * 0.12f, size.height * 0.86f),
                size = Size(size.width * 0.76f, 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }

    /** Kaydırılmış birkaç sayfa — boş Pocket. */
    @Composable
    fun Pages(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(96.dp)) {
            val w = size.width * 0.52f
            val h = size.height * 0.64f
            listOf(2, 1, 0).forEach { index ->
                val shift = index * size.width * 0.07f
                drawRoundRect(
                    color = color.copy(alpha = 0.20f + 0.26f * (2 - index)),
                    topLeft = Offset(
                        (size.width - w) / 2f + shift,
                        (size.height - h) / 2f + shift,
                    ),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
            }
        }
    }

    /** İki büyük tırnak ve altında satırlar — boş Alıntılar. */
    @Composable
    fun Quote(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(GLYPH)) {
            val r = size.minDimension * 0.09f
            // Tırnak: dolu daire ve ondan aşağı kıvrılan kuyruk.
            listOf(0.34f, 0.58f).forEach { fx ->
                val c = Offset(size.width * fx, size.height * 0.36f)
                drawCircle(color.copy(alpha = 0.75f), radius = r, center = c)
                drawLine(
                    color = color.copy(alpha = 0.75f),
                    start = Offset(c.x + r * 0.7f, c.y + r * 0.3f),
                    end = Offset(c.x - r * 0.2f, c.y + r * 2.4f),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            listOf(0.66f to 0.70f, 0.78f to 0.50f).forEach { (fy, fw) ->
                drawLine(
                    color = color.copy(alpha = 0.30f),
                    start = Offset(size.width * 0.20f, size.height * fy),
                    end = Offset(size.width * (0.20f + fw * 0.85f), size.height * fy),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }

    /** Daire içinde tik — deste bitti. */
    @Composable
    fun Done(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(GLYPH)) {
            drawCircle(color.copy(alpha = 0.16f), radius = size.minDimension * 0.40f)
            val path = Path().apply {
                moveTo(size.width * 0.32f, size.height * 0.52f)
                lineTo(size.width * 0.45f, size.height * 0.65f)
                lineTo(size.width * 0.69f, size.height * 0.38f)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }

    /** Boş büyüteç — arama ya da süzgeç sonuç vermedi. */
    @Composable
    fun NoResults(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(GLYPH)) {
            val c = Offset(size.width * 0.44f, size.height * 0.44f)
            val r = size.minDimension * 0.22f
            drawCircle(color.copy(alpha = 0.12f), radius = r, center = c)
            drawCircle(color.copy(alpha = 0.70f), radius = r, center = c, style = Stroke(5.dp.toPx()))
            drawLine(
                color = color.copy(alpha = 0.70f),
                start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
                end = Offset(size.width * 0.80f, size.height * 0.80f),
                strokeWidth = 6.dp.toPx(),
                cap = StrokeCap.Round,
            )
            // İçte kısa bir çizgi: "hiçbir şey" okunsun, arama simgesiyle karışmasın.
            drawLine(
                color = color.copy(alpha = 0.45f),
                start = Offset(c.x - r * 0.45f, c.y),
                end = Offset(c.x + r * 0.45f, c.y),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }

    /** Ağzı açık boş tepsi — henüz kurulmamış liste. */
    @Composable
    fun Inbox(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(GLYPH)) {
            val left = size.width * 0.18f
            val right = size.width * 0.82f
            val top = size.height * 0.30f
            val bottom = size.height * 0.74f
            drawRoundRect(
                color = color.copy(alpha = 0.14f),
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = CornerRadius(10.dp.toPx()),
            )
            val tray = Path().apply {
                moveTo(left, size.height * 0.55f)
                lineTo(size.width * 0.38f, size.height * 0.55f)
                lineTo(size.width * 0.43f, size.height * 0.62f)
                lineTo(size.width * 0.57f, size.height * 0.62f)
                lineTo(size.width * 0.62f, size.height * 0.55f)
                lineTo(right, size.height * 0.55f)
            }
            drawPath(
                path = tray,
                color = color.copy(alpha = 0.70f),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }

    /**
     * Üçgen içinde ünlem — hata, internet yok. Renk primary: boş durum bir
     * alarm değil, kırmızı paniğe sokuyordu.
     */
    @Composable
    fun Alert(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(GLYPH)) {
            val triangle = Path().apply {
                moveTo(size.width * 0.50f, size.height * 0.18f)
                lineTo(size.width * 0.84f, size.height * 0.78f)
                lineTo(size.width * 0.16f, size.height * 0.78f)
                close()
            }
            drawPath(triangle, color.copy(alpha = 0.14f))
            drawPath(
                path = triangle,
                color = color.copy(alpha = 0.70f),
                style = Stroke(width = 4.dp.toPx(), join = StrokeJoin.Round),
            )
            drawLine(
                color = color,
                start = Offset(size.width * 0.5f, size.height * 0.40f),
                end = Offset(size.width * 0.5f, size.height * 0.56f),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color, radius = 3.dp.toPx(), center = Offset(size.width * 0.5f, size.height * 0.67f))
        }
    }

    /** Yan yana dolup boşalan günler — boş alışkanlık listesi. */
    @Composable
    fun Habit(modifier: Modifier = Modifier) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(modifier = modifier.size(GLYPH)) {
            val cell = size.width * 0.16f
            val gap = size.width * 0.05f
            val startX = (size.width - (cell * 4 + gap * 3)) / 2f
            val filled = listOf(true, true, false, true, true, true, false, false)
            filled.forEachIndexed { index, on ->
                val col = index % 4
                val row = index / 4
                drawRoundRect(
                    color = color.copy(alpha = if (on) 0.70f else 0.16f),
                    topLeft = Offset(
                        startX + col * (cell + gap),
                        size.height * 0.30f + row * (cell + gap),
                    ),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
        }
    }
}

/** Bütün boş durum çizimleri aynı boyda: ekrandan ekrana zıplamasın. */
private val GLYPH = 96.dp

package com.ahmety.uygulama.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import kotlin.math.abs
import kotlin.math.roundToInt

/** Hassas taşıma penceresinin açıldığı yer (dp); Android'e bağlı değil, bilgisayarda sınanıyor. */
object NudgePlace {
    const val W = 208
    const val H = 232
    private const val GAP = 8

    /** Pencerenin ortası ekranın bu oranında: sağ elin başparmağı buraya uzanmadan yetişiyor. */
    private const val CENTER = 0.62f

    /**
     * Sağda, ortanın biraz altında (kullanıcı 2026-12-23: "çok yukarıda çıkıyor, sağ ele uygun
     * bir yerde çıksın"). Taşınan simge altında kalacaksa en az oynayarak üstüne ya da altına
     * kayıyor. Sonuç sol ve üst boşluk.
     */
    fun start(areaW: Int, areaH: Int, left: Int, top: Int, w: Int, h: Int): Pair<Int, Int> {
        val x = (areaW - W - GAP).coerceAtLeast(0)
        val max = (areaH - H).coerceAtLeast(0)
        val wanted = (areaH * CENTER - H / 2f).roundToInt().coerceIn(0, max)
        val clear = left + w + GAP <= x || top + h + GAP <= wanted || top >= wanted + H + GAP
        if (clear) return x to wanted
        val free = listOf(top - GAP - H, top + h + GAP).filter { it in 0..max }
        return x to (free.minByOrNull { abs(it - wanted) } ?: wanted)
    }
}

/**
 * Hassas taşırken arkada kareli defter çizgileri (kullanıcı 2026-12-23): 8 dp'lik ince kareler,
 * her dördüncüsü belirgin, ekranın tam ortası renkli. Ortadan başlıyor ki iki yan eşit bölünsün.
 */
@Composable
internal fun NudgeGrid() {
    Canvas(Modifier.fillMaxSize()) {
        // Açık duvar kâğıdında da beyaz çizgi görünsün.
        drawRect(Color.Black.copy(alpha = 0.3f))
        val step = 8.dp.toPx()
        val thin = 0.5.dp.toPx()
        val thick = 1.dp.toPx()
        fun lines(length: Float, draw: (at: Float, color: Color, width: Float) -> Unit) {
            val count = (length / 2 / step).toInt()
            for (i in -count..count) {
                val major = i % 4 == 0
                val color = when {
                    i == 0 -> Vurgu.copy(alpha = 0.9f)
                    major -> Color.White.copy(alpha = 0.38f)
                    else -> Color.White.copy(alpha = 0.16f)
                }
                draw(length / 2 + i * step, color, if (major) thick else thin)
            }
        }
        lines(size.width) { x, color, w -> drawLine(color, Offset(x, 0f), Offset(x, size.height), w) }
        lines(size.height) { y, color, w -> drawLine(color, Offset(0f, y), Offset(size.width, y), w) }
    }
}

/**
 * Hassas taşıma tuşları: her basış 1 dp, basılı tutunca hızlanarak sürüyor.
 * Parmakla taşımada simge parmağın altında kalıyor, son milimetre tutmuyordu.
 * Pencere her yerinden sürükleniyor; [start] ilk yeri, dp.
 */
@Composable
internal fun NudgePad(
    start: Pair<Int, Int>,
    areaW: Int,
    areaH: Int,
    onMove: (dx: Int, dy: Int) -> Unit,
    onDone: () -> Unit,
) {
    BackHandler { onDone() }
    val move by rememberUpdatedState(onMove)

    @Composable
    fun Key(icon: ImageVector, label: String, dx: Int, dy: Int) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f))
                // Basılı tutmayı kendisi dinlediği için ekran okuyucuya düğme olduğu ayrıca söyleniyor.
                .semantics {
                    role = Role.Button
                    contentDescription = label
                    onClick {
                        move(dx, dy)
                        true
                    }
                }
                .pointerInput(dx, dy) {
                    awaitEachGesture {
                        awaitFirstDown()
                        // Basar basmaz değil, bırakınca ya da basılı tutunca kayıyor: parmak tuşun
                        // üstünden pencereyi sürüklemeye başladıysa simge yerinden oynamasın.
                        var wait = 250L
                        var repeated = false
                        while (true) {
                            // Son geçişte bakılıyor: pencere sürüklenmeye başladıysa hareketi o tüketmiş oluyor.
                            val tapped = withTimeoutOrNull(wait) {
                                var result: Boolean? = null
                                while (result == null) {
                                    val e = awaitPointerEvent(PointerEventPass.Final)
                                    result = when {
                                        e.changes.any { it.isConsumed } -> false
                                        e.changes.none { it.pressed } -> true
                                        else -> null
                                    }
                                }
                                result
                            }
                            if (tapped != null) {
                                if (tapped && !repeated) move(dx, dy)
                                break
                            }
                            move(dx, dy)
                            // Tekrar gittikçe hızlanıyor.
                            wait = if (repeated) (wait * 0.7f).toLong().coerceAtLeast(40L) else 200L
                            repeated = true
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }

    val density = LocalDensity.current
    var at by remember(start) { mutableStateOf(with(density) { Offset(start.first.dp.toPx(), start.second.dp.toPx()) }) }
    val limit by rememberUpdatedState(
        with(density) {
            Offset((areaW - NudgePlace.W).coerceAtLeast(0).dp.toPx(), (areaH - NudgePlace.H).coerceAtLeast(0).dp.toPx())
        },
    )
    Column(
        Modifier
            .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xE626282D))
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    val to = at + amount
                    at = Offset(to.x.coerceIn(0f, limit.x), to.y.coerceIn(0f, limit.y))
                }
            }
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(width = 120.dp, height = 28.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.5f)))
        }
        Key(MerkezIcons.ArrowUp, "Yukarı", 0, -1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Key(MerkezIcons.ArrowLeft, "Sola", -1, 0)
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { onDone() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(MerkezIcons.Check, "Tamam", tint = Color.Black, modifier = Modifier.size(28.dp))
            }
            Key(MerkezIcons.ArrowRight, "Sağa", 1, 0)
        }
        Key(MerkezIcons.ArrowDown, "Aşağı", 0, 1)
    }
}

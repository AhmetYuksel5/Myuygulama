package com.ahmety.uygulama.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Simgenin bütün hareketleri tek algılayıcıda: dokun, çift dokun, dört yöne
 * kaydır, basılı tutup taşı. Ayrı ayrı algılayıcılar birbirinin olayını
 * çalıyordu (eski başlatıcıda yatay kaydırma sayfaya gidiyordu).
 *
 * Basılı tutup bırakınca [onDrop] moved = false ile çağrılıyor: menü açılır.
 */
fun Modifier.homeIconGestures(
    key: Any,
    hasDoubleTap: Boolean,
    onGesture: (IconGesture) -> Unit,
    onLift: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: (moved: Boolean) -> Unit,
): Modifier = pointerInput(key, hasDoubleTap) {
    val slop = viewConfiguration.touchSlop
    val swipe = SWIPE_DP.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        var total = Offset.Zero
        val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull UP
                // Önce kalkışa bak: tüketilmiş kalkışı changedToUp() kalkış saymıyor.
                val up = change.changedToUp()
                change.consume()
                if (up) return@withTimeoutOrNull UP
                total = change.position - down.position
                if (total.getDistance() > slop) return@withTimeoutOrNull MOVE
            }
            @Suppress("UNREACHABLE_CODE")
            UP
        }
        when (settled) {
            null -> {
                onLift()
                var travelled = 0f
                var dropped = false
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUp()) {
                            change.consume()
                            break
                        }
                        val delta = change.positionChange()
                        travelled += delta.getDistance()
                        change.consume()
                        onDrag(delta)
                    }
                    dropped = true
                    onDrop(travelled > slop)
                } finally {
                    // İptal (döndürme, sistem hareketi) simgeyi havada bırakmasın.
                    if (!dropped) onDrop(travelled > slop)
                }
            }
            MOVE -> {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val up = change.changedToUp()
                    change.consume()
                    total = change.position - down.position
                    if (up) break
                }
                SwipeClassifier.classify(total.x, total.y, swipe)?.let(onGesture)
            }
            else -> {
                if (!hasDoubleTap) {
                    onGesture(IconGesture.TAP)
                } else {
                    val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                        awaitFirstDown(requireUnconsumed = false)
                    }
                    if (second != null) consumeUntilUp(second.id)
                    onGesture(SwipeClassifier.tapResult(true, second != null))
                }
            }
        }
    }
}

/**
 * Boş alan: aşağı çekince arama, yukarı itince çekmece, basılı tutunca menü.
 * Parmak kıpırdayınca uzun basma sayılmıyor; yavaş bir çekiş de çekiş.
 */
fun Modifier.emptyAreaGestures(
    onPullDown: () -> Unit,
    onSwipeUp: () -> Unit,
    onLongPress: (Offset) -> Unit,
): Modifier = pointerInput(Unit) {
    val slop = viewConfiguration.touchSlop
    val swipe = SWIPE_DP.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull UP
                if (change.changedToUp()) return@withTimeoutOrNull UP
                if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull MOVE
            }
            @Suppress("UNREACHABLE_CODE")
            UP
        }
        when (settled) {
            null -> {
                onLongPress(down.position)
                consumeUntilUp(down.id)
            }
            MOVE -> {
                var total = Offset.Zero
                var lifted = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        lifted = true
                        break
                    }
                    total = change.position - down.position
                    val up = change.changedToUp()
                    change.consume()
                    if (up) {
                        lifted = true
                        break
                    }
                    // Eşik geçilince parmağı kaldırmayı beklemeden aç: çekiş hissi.
                    if (abs(total.y) > swipe && abs(total.y) > abs(total.x) * 1.3f) break
                }
                when (SwipeClassifier.classify(total.x, total.y, swipe)) {
                    IconGesture.DOWN -> onPullDown()
                    IconGesture.UP -> onSwipeUp()
                    else -> Unit
                }
                if (!lifted) consumeUntilUp(down.id)
            }
            else -> Unit
        }
    }
}

private suspend fun AwaitPointerEventScope.consumeUntilUp(id: PointerId) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        val up = change.changedToUp()
        change.consume()
        if (up) return
    }
}

private const val UP = 1
private const val MOVE = 2
private const val SWIPE_DP = 40

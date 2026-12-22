package com.ahmety.uygulama.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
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
    onCancel: (() -> Unit)? = null,
    ownsLeft: Boolean = true,
    ownsRight: Boolean = true,
): Modifier = pointerInput(key, hasDoubleTap, ownsLeft, ownsRight) {
    val slop = viewConfiguration.touchSlop
    val swipe = SWIPE_DP.dp.toPx()
    // Simgenin o yöne işi yoksa yana kaydırma sayfanındır (sayfa geçişi, çekmece).
    // Kullanıcı 2026-12-14: "basılı kalıyor sanki üzerinde bir şey varmış gibi".
    fun owned(d: Offset) = kotlin.math.abs(d.x) <= kotlin.math.abs(d.y) || (if (d.x < 0f) ownsLeft else ownsRight)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // Simgenin üstündeki "−" düğmesi basışı almış: dokunuş simgenin değil.
        if (down.isConsumed) return@awaitEachGesture
        down.consume()
        var total = Offset.Zero
        val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull UP
                // Önce kalkışa bak: tüketince kalkış mı iptal mi olduğu ayırt edilemiyor.
                val end = releaseOf(change)
                total = change.position - down.position
                // Sahipsiz yana kayış tüketilmiyor: sayfanın kaydırma algılayıcısı eşiği
                // kendisi görsün, tüketilmiş olay onu iptal ediyordu.
                if (end != null || owned(total)) change.consume()
                if (end != null) return@withTimeoutOrNull end
                if (total.getDistance() > slop) return@withTimeoutOrNull MOVE
            }
            @Suppress("UNREACHABLE_CODE")
            UP
        }
        // Sayfa kayarken parmak durdu: basılı tutma değil, sayfa elde kalsın.
        if (settled == null && HomeMotion.moving) return@awaitEachGesture
        when (settled) {
            null -> {
                onLift()
                // Kalkmadan önceki beklemede parmak birkaç piksel oynamış olabilir; o yol
                // sayılmazsa simge parmağın gerisinde kalıyor, bırakınca simge boyunun
                // %10-20'si kadar "kayıyor"du (kullanıcı 2026-12-14: mıknatıslanma).
                if (total != Offset.Zero) onDrag(total)
                // Kat edilen yol değil net uzaklık: basılı tutan parmak hep biraz
                // titriyor, yolun toplamı eşiği geçip menüyü hiç açtırmıyordu
                // (kullanıcı 2026-12-14: "silme yok"). Simge parmağı izlediği için
                // yerel konum sabit kalıyor; uzaklık adımların toplamından.
                var net = total
                val moveSlop = slop * MOVE_SLOP_FACTOR
                var dropped = false
                var cancelled = false
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        val end = releaseOf(change)
                        if (end != null) {
                            change.consume()
                            cancelled = end == CANCELLED
                            break
                        }
                        val delta = change.positionChange()
                        net += delta
                        change.consume()
                        onDrag(delta)
                    }
                    if (!cancelled) {
                        dropped = true
                        onDrop(net.getDistance() > moveSlop)
                    }
                } finally {
                    // İptal (döndürme, sistem hareketi) simgeyi havada bırakmasın; bırakma
                    // sayılmasın diye ayrı haber veriliyor (Kaldır alanında simge gitmesin).
                    if (!dropped) onCancel?.invoke() ?: onDrop(net.getDistance() > moveSlop)
                }
            }
            MOVE -> {
                if (!owned(total)) return@awaitEachGesture
                var end: Int? = null
                while (end == null) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    end = releaseOf(change)
                    change.consume()
                    total = change.position - down.position
                }
                if (end != CANCELLED) SwipeClassifier.classify(total.x, total.y, swipe)?.let(onGesture)
            }
            CANCELLED -> Unit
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
 * Boş alan: aşağı çekince arama, yukarı itince çekmece, basılı tutunca menü,
 * çift dokununca [onDoubleTap]. Parmak kıpırdayınca uzun basma sayılmıyor;
 * yavaş bir çekiş de çekiş. Boş alanda tek dokunuşun işi olmadığı için
 * ikinci dokunuşu beklemek hiçbir şeyi geciktirmiyor.
 */
fun Modifier.emptyAreaGestures(
    onPullDown: () -> Unit,
    onSwipeUp: () -> Unit,
    onLongPress: (Offset) -> Unit,
    onDoubleTap: () -> Unit = {},
): Modifier = pointerInput(Unit) {
    val slop = viewConfiguration.touchSlop
    val swipe = SWIPE_DP.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull UP
                releaseOf(change)?.let { return@withTimeoutOrNull it }
                if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull MOVE
            }
            @Suppress("UNREACHABLE_CODE")
            UP
        }
        if (settled == null && HomeMotion.moving) return@awaitEachGesture
        when (settled) {
            null -> {
                onLongPress(down.position)
                consumeUntilUp(down.id)
            }
            MOVE -> {
                var total = Offset.Zero
                var lifted = false
                var horizontal = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        lifted = true
                        break
                    }
                    val end = releaseOf(change)
                    if (end == CANCELLED) {
                        // Dokunuşu başkası (sayfa, sistem) aldı: buraya kadarki yol bizim çekişimiz sayılmasın.
                        total = Offset.Zero
                        lifted = true
                        break
                    }
                    total = change.position - down.position
                    val up = end == UP
                    // Yatay kayış sayfa değiştirsin diye çevreleyen sayfalayıcıya bırakılıyor.
                    if (abs(total.x) > abs(total.y)) {
                        horizontal = true
                        break
                    }
                    // Yalnız açıkça dikey çekiş tüketiliyor: çapraz başlayan kayışı yutmak sayfanın
                    // kaydırma algılayıcısını iptal ediyor, sayfa bir an "tutuluyordu"
                    // (kullanıcı 2026-12-14: "tutulma olmasın").
                    if (abs(total.y) > abs(total.x) * 1.5f) change.consume()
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
                if (!lifted && !horizontal) consumeUntilUp(down.id)
            }
            CANCELLED -> Unit
            else -> {
                val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                    awaitFirstDown(requireUnconsumed = false)
                }
                // İkinci dokunuş uzaktaysa ya da kayarak sürerse çift dokunuş değil.
                if (second != null && (second.position - down.position).getDistance() < DOUBLE_TAP_DP.dp.toPx()) {
                    var still = true
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == second.id } ?: break
                        if ((change.position - second.position).getDistance() > slop) still = false
                        val end = releaseOf(change) ?: continue
                        if (end == CANCELLED) still = false
                        break
                    }
                    if (still) onDoubleTap()
                }
            }
        }
    }
}

/**
 * Widget'ın üstünde basılı tutup taşıma / menü. Widget'a giden dokunuşa
 * karışmamak için olaylar yalnız izleniyor (Initial geçişinde, tüketmeden):
 * dokunma, kaydırma, kutucuk işaretleme olduğu gibi widget'a ulaşıyor. Eski
 * denemede kutucuk işaretlenmiyordu; atadaki algılayıcı olayı tüketince
 * sistemin görünümü iptal alıyordu. Burada parmak kıpırdarsa ya da süre
 * dolmadan kalkarsa algılayıcı hiçbir şey yapmadan çekiliyor; yalnız
 * kıpırdamadan uzun basılınca olayları üstleniyor (widget o anda iptal alır,
 * yarım kalan dokunuşu tıklama saymaz).
 */
fun Modifier.widgetHoldGestures(
    key: Any,
    onLift: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: (moved: Boolean) -> Unit,
    onCancel: (() -> Unit)? = null,
): Modifier = pointerInput(key) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var before = Offset.Zero
        val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                // İkinci parmak (yakınlaştırma vb.) widget'ın işi.
                if (event.changes.size > 1) return@withTimeoutOrNull true
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                if (!change.pressed) return@withTimeoutOrNull true
                before = change.position - down.position
                if (before.getDistance() > slop) return@withTimeoutOrNull true
            }
            @Suppress("UNREACHABLE_CODE")
            true
        }
        if (released != null || HomeMotion.moving) return@awaitEachGesture
        onLift()
        // Kalkıştan önceki küçük oynama da yola katılıyor; yoksa bırakınca kayıyordu.
        if (before != Offset.Zero) onDrag(before)
        // Simgedeki gibi net uzaklık: basılı tutan parmağın titremesi taşıma sayılmasın.
        var net = before
        val moveSlop = slop * MOVE_SLOP_FACTOR
        var dropped = false
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                val up = change.changedToUpIgnoreConsumed()
                val delta = change.position - change.previousPosition
                change.consume()
                if (up) break
                net += delta
                onDrag(delta)
            }
            dropped = true
            onDrop(net.getDistance() > moveSlop)
        } finally {
            if (!dropped) onCancel?.invoke() ?: onDrop(net.getDistance() > moveSlop)
        }
    }
}

private suspend fun AwaitPointerEventScope.consumeUntilUp(id: PointerId) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        change.consume()
        if (!change.pressed) return
    }
}

/**
 * Parmak hâlâ basılıysa null, kalktıysa [UP], kalkışı başkası tükettiyse
 * [CANCELLED]. Çekmece/sayfa çekişi dokunuşu üstlenince ve sistem dokunuşu
 * iptal edince kalkış tüketilmiş geliyor; yalnız changedToUp() aranınca o
 * kalkış hiç görülmüyor, parmak kalktıktan sonra menü açılıp simge havada
 * kalıyordu. Tüketmeden önce sorulmalı.
 */
internal fun releaseOf(change: PointerInputChange): Int? = when {
    change.pressed -> null
    change.changedToUp() -> UP
    else -> CANCELLED
}

internal const val UP = 1
private const val MOVE = 2
internal const val CANCELLED = 3
private const val SWIPE_DP = 40

/** Kalkan simge bu kadar (dokunma eşiğinin katı) uzaklaşmadıkça taşınmış sayılmıyor. */
private const val MOVE_SLOP_FACTOR = 2f
private const val DOUBLE_TAP_DP = 48

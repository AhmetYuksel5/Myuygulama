package com.ahmety.uygulama.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Okurken kaydırınca beliren sayfa göstergesi ve kaydırma tutamağı.
 *
 * Çubuklar gizliyken kaçıncı sayfada olunduğu hiç görünmüyordu (kullanıcı
 * 2026-12-09). Kaydırırken altta küçük bir hapta "Sayfa 12 / 340", sağ
 * kenarda tutulup sürüklenebilen bir tutamak beliriyor; kaydırma durunca
 * 2 sn sonra ikisi de sönüyor. Tutamak ip gibi ince değil ama kaba da değil:
 * görünen 6 dp, dokunma alanı 28 dp.
 *
 * @param pageLabel o anki konum yazısı ("Sayfa 12 / 340").
 * @param showLabel alt çubuk açıkken hap gösterilmiyor; konum zaten orada.
 */
@Composable
fun ReaderScrollIndicator(
    listState: LazyListState,
    pageLabel: String,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
) {
    var visible by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val scrolling = listState.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) {
            visible = true
        } else {
            delay(HIDE_AFTER_MS)
            visible = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(if (visible) 150 else 500),
        label = "okuma-gostergesi",
    )
    if (alpha == 0f) return

    val fraction by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val firstIndex = listState.firstVisibleItemIndex
            val first = info.visibleItemsInfo.firstOrNull { it.index == firstIndex }
            // Alt boşluğa (çubuğun arkasına) giren satır daha okunmadı.
            val bottom = info.viewportEndOffset - info.afterContentPadding
            val last = info.visibleItemsInfo.lastOrNull { it.offset < bottom }
            if (first == null || last == null) {
                0f
            } else {
                scrollFraction(
                    first = firstIndex,
                    hiddenAbove = listState.firstVisibleItemScrollOffset.toFloat() / first.size.coerceAtLeast(1),
                    last = last.index,
                    hiddenBelow = (last.offset + last.size - bottom).toFloat() / last.size.coerceAtLeast(1),
                    total = info.totalItemsCount,
                )
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    Box(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        if (showLabel) {
            Surface(
                shape = CircleShape,
                color = colors.inverseSurface.copy(alpha = 0.82f),
                contentColor = colors.inverseOnSurface,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding + MerkezSpacing.md),
            ) {
                Text(
                    text = pageLabel,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = MerkezSpacing.sm, vertical = MerkezSpacing.xxs),
                )
            }
        }

        BoxWithConstraints(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(top = topPadding + MerkezSpacing.sm, bottom = bottomPadding + MerkezSpacing.sm)
                .width(THUMB_TOUCH),
        ) {
            val trackPx = with(density) { (maxHeight - THUMB_HEIGHT).toPx() }.coerceAtLeast(1f)
            // Algılayıcı bir kez kuruluyor; çubuklar açılınca kısalan yolu da bilsin.
            val trackNow by rememberUpdatedState(trackPx)
            var dragFraction by remember { mutableFloatStateOf(0f) }
            val shown = if (dragging) dragFraction else fraction
            Box(
                Modifier
                    .offset { IntOffset(0, (trackPx * shown).roundToInt()) }
                    .size(width = THUMB_TOUCH, height = THUMB_HEIGHT)
                    .pointerInput(listState) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragFraction = fraction
                                dragging = true
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, dy ->
                            change.consume()
                            dragFraction = (dragFraction + dy / trackNow).coerceIn(0f, 1f)
                            val info = listState.layoutInfo
                            if (info.totalItemsCount > 0) {
                                val target = scrollTarget(
                                    dragFraction,
                                    visible = info.visibleItemsInfo.size,
                                    total = info.totalItemsCount,
                                )
                                scope.launch { listState.scrollToItem(target) }
                            }
                        }
                    },
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = MerkezSpacing.xxs)
                        .width(THUMB_WIDTH)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(THUMB_WIDTH / 2))
                        .background(colors.onSurface.copy(alpha = if (dragging) 0.6f else 0.38f)),
                )
            }
        }
    }
}

/**
 * Tutamağın yeri (0..1): yukarıda kalanın, görünmeyen her şeye oranı.
 *
 * Yalnız ilk görünen satıra bakılıyordu; son satır ekrandayken bile ilk satır
 * sona varmadığı için tutamak kitabın sonunda yolun ortasında kalıyordu.
 */
fun scrollFraction(first: Int, hiddenAbove: Float, last: Int, hiddenBelow: Float, total: Int): Float {
    val before = first + hiddenAbove.coerceIn(0f, 1f)
    val after = (total - 1 - last).coerceAtLeast(0) + hiddenBelow.coerceIn(0f, 1f)
    return if (before + after <= 0f) 0f else before / (before + after)
}

/** Tutamak [fraction]'a çekilince en üste gelecek satır; [scrollFraction]'ın tersi. */
fun scrollTarget(fraction: Float, visible: Int, total: Int): Int {
    if (fraction >= 1f) return (total - 1).coerceAtLeast(0)
    return (fraction * (total - visible + 1).coerceAtLeast(1)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0))
}

private const val HIDE_AFTER_MS = 2_000L
private val THUMB_WIDTH = 6.dp
private val THUMB_HEIGHT = 48.dp
private val THUMB_TOUCH = 28.dp

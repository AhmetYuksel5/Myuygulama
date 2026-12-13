package com.ahmety.uygulama.launcher

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import kotlin.math.roundToInt

/**
 * Ana sayfadaki widget kutusu. Basılı tutup bırakınca menü (Boyutlandır,
 * Kaldır), basılı tutup sürükleyince taşıma; öbür bütün dokunuşlar widget'ın.
 * [reportW]/[reportH] sağlayıcıya bildirilen kayıtlı boy: boyutlandırırken
 * çerçeve anında değişiyor ama sağlayıcıya yalnız parmak kalkınca gidiyor.
 */
@Composable
internal fun HomeWidgetBox(
    widget: HomeWidget,
    info: AppWidgetProviderInfo?,
    frame: WidgetSizing.Frame,
    reportW: Int,
    reportH: Int,
    areaW: Int,
    areaH: Int,
    onDropAt: (leftPx: Float, topPx: Float) -> Unit,
    onResize: () -> Unit,
    onRemove: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var lifted by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var menu by remember { mutableStateOf(false) }
    val left = areaW - frame.right - frame.w
    val top = areaH - frame.bottom - frame.h
    // Algılayıcı yalnız widget değişince yeniden kuruluyor; yer sonradan değişirse güncel değer okunsun.
    val leftNow by rememberUpdatedState(left)
    val topNow by rememberUpdatedState(top)
    val dropAt by rememberUpdatedState(onDropAt)
    Box(
        Modifier
            .offset { IntOffset(left.dp.roundToPx() + drag.x.roundToInt(), top.dp.roundToPx() + drag.y.roundToInt()) }
            .size(frame.w.dp, frame.h.dp)
            .graphicsLayer {
                val s = if (lifted) 1.04f else 1f
                scaleX = s
                scaleY = s
                alpha = if (lifted) 0.85f else 1f
            }
            .widgetHoldGestures(
                key = widget.id,
                onLift = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    lifted = true
                    drag = Offset.Zero
                },
                onDrag = { drag += it },
                onDrop = { moved ->
                    if (moved) {
                        with(density) { dropAt(leftNow.dp.toPx() + drag.x, topNow.dp.toPx() + drag.y) }
                    } else {
                        menu = true
                    }
                    lifted = false
                    drag = Offset.Zero
                },
            ),
    ) {
        if (info != null) {
            HostedWidget(widget, info, frame.w, frame.h, reportW, reportH)
        } else {
            // Sağlayıcı şu an yanıt vermiyor (güncelleniyor olabilir): yer korunuyor.
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.15f)),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (info != null && (info.resizeMode and (AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL)) != 0) {
                DropdownMenuItem(
                    text = { Text("Boyutlandır") },
                    leadingIcon = { Icon(MerkezIcons.Crop, null) },
                    onClick = {
                        menu = false
                        onResize()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Kaldır") },
                leadingIcon = { Icon(MerkezIcons.Trash, null) },
                onClick = {
                    menu = false
                    onRemove()
                },
            )
        }
    }
}

/**
 * Boyutlandırma çerçevesi: kenar ve köşelerde tutamak, parmak 1 dp
 * hassasiyetinde izleniyor, 4 dp'ye yaslanıyor. Sağlayıcı yalnız bir
 * eksende boyutlandırmaya izin veriyorsa öbür eksenin tutamakları yok.
 * Sağlayıcıya yeni boy parmak kalkınca bildiriliyor (çizim sürerken
 * sürekli bildirim sağlayıcıyı boğardı); görünüm ise anında büyüyor.
 */
@Composable
internal fun ResizeFrame(
    frame: WidgetSizing.Frame,
    limits: WidgetSizing.Limits,
    areaW: Int,
    areaH: Int,
    onChange: (WidgetSizing.Frame) -> Unit,
    onCommit: (WidgetSizing.Frame) -> Unit,
) {
    val handlePad = HANDLE_DP / 2
    val left = areaW - frame.right - frame.w
    val top = areaH - frame.bottom - frame.h
    val current by rememberUpdatedState(frame)
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val color = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .offset { IntOffset((left - handlePad).dp.roundToPx(), (top - handlePad).dp.roundToPx()) }
            .size((frame.w + HANDLE_DP).dp, (frame.h + HANDLE_DP).dp),
    ) {
        Box(
            Modifier
                .padding(handlePad.dp)
                .fillMaxSize()
                .border(2.dp, color, RoundedCornerShape(8.dp)),
        )
        WidgetSizing.Handle.entries.forEach { handle ->
            val horizontal = handle.left || handle.right
            val vertical = handle.top || handle.bottom
            val usable = (!horizontal || limits.horizontal) && (!vertical || limits.vertical)
            if (!usable) return@forEach
            val align = when (handle) {
                WidgetSizing.Handle.LEFT -> Alignment.CenterStart
                WidgetSizing.Handle.TOP -> Alignment.TopCenter
                WidgetSizing.Handle.RIGHT -> Alignment.CenterEnd
                WidgetSizing.Handle.BOTTOM -> Alignment.BottomCenter
                WidgetSizing.Handle.TOP_LEFT -> Alignment.TopStart
                WidgetSizing.Handle.TOP_RIGHT -> Alignment.TopEnd
                WidgetSizing.Handle.BOTTOM_LEFT -> Alignment.BottomStart
                WidgetSizing.Handle.BOTTOM_RIGHT -> Alignment.BottomEnd
            }
            Box(
                Modifier
                    .align(align)
                    .size(HANDLE_DP.dp)
                    .pointerInput(handle, limits, areaW, areaH) {
                        var start = current
                        var total = Offset.Zero
                        detectDragGestures(
                            onDragStart = {
                                start = current
                                total = Offset.Zero
                            },
                            onDragEnd = { commit(current) },
                            onDragCancel = { commit(current) },
                        ) { change0, amount ->
                            change0.consume()
                            total += amount
                            change(
                                WidgetSizing.resize(
                                    start,
                                    handle,
                                    total.x.toDp().value.roundToInt(),
                                    total.y.toDp().value.roundToInt(),
                                    limits,
                                    areaW,
                                    areaH,
                                ),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(14.dp)
                        .shadow(2.dp, CircleShape)
                        .background(Color.White, CircleShape)
                        .border(2.dp, color, CircleShape),
                )
            }
        }
    }
}

private const val HANDLE_DP = 36

/**
 * Çift dokunuş hedefinin rozeti: simgenin sol alt köşesine biraz taşarak
 * oturuyor (Smart Launcher gibi). Uygulamaysa o uygulamanın simgesi,
 * değilse işin küçük işareti.
 */
@Composable
internal fun BadgeView(badge: DoubleTapBadge, iconDp: Int, modifier: Modifier = Modifier) {
    val size = DoubleTapBadge.sizeDp(iconDp)
    val shift = size / 5
    val base = modifier
        .offset(x = (-shift).dp, y = shift.dp)
        .size(size.dp)
        .shadow(3.dp, CircleShape)
    when (badge) {
        DoubleTapBadge.None -> Unit
        is DoubleTapBadge.App -> {
            val icon = LauncherPlatform.rememberIcon(badge.pkg)
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = base.clip(CircleShape))
            } else {
                Box(base.background(Color.White, CircleShape))
            }
        }
        else -> {
            val glyph = when (badge) {
                DoubleTapBadge.Call -> MerkezIcons.Phone
                DoubleTapBadge.WhatsApp -> MerkezIcons.Chat
                else -> MerkezIcons.OpenExternal
            }
            Box(
                base
                    .background(Color.White, CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    glyph,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size((size * 0.62f).dp),
                )
            }
        }
    }
}

package com.ahmety.uygulama.launcher

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezTonalButton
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
    /** Taşıma başlayınca true, bırakınca false: ana ekran Kaldır alanını gösteriyor. */
    onMoving: (Boolean) -> Unit = {},
    /** Basılı tutunca kalkış: ana ekran sayfa dönerse widget'ın gölgesini üstte çiziyor. */
    onLift: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var lifted by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    val left = areaW - frame.right - frame.w
    val top = areaH - frame.bottom - frame.h
    // Algılayıcı yalnız widget değişince yeniden kuruluyor; yer sonradan değişirse güncel değer okunsun.
    val leftNow by rememberUpdatedState(left)
    val topNow by rememberUpdatedState(top)
    val dropAt by rememberUpdatedState(onDropAt)
    // Kaldırış da güncel yer/boyutla hesaplansın; yoksa ilk çizimdeki köşe kullanılır, başka sayfaya bırakınca kayar.
    val liftNow by rememberUpdatedState(onLift)
    // Algılayıcı yalnız widget değişince yeniden kuruluyor; boyutlandırmayı açan çağrı
    // ilk çizimdeki yeri ve boyu tutuyordu. Büyütülmüş widget ikinci boyutlandırmada eski
    // boyuna ve yerine dönüyordu (kullanıcı 2026-12-14).
    val resizeNow by rememberUpdatedState(onResize)
    val removeNow by rememberUpdatedState(onRemove)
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
                    liftNow()
                },
                onDrag = {
                    drag += it
                    onMoving(true)
                },
                onDrop = { moved ->
                    // Kaldır alanı taşıma sürerken ölçülüyor; bırakma yeri ondan önce okunmalı.
                    if (moved) {
                        with(density) { dropAt(leftNow.dp.toPx() + drag.x, topNow.dp.toPx() + drag.y) }
                    } else {
                        // Basılı tutup bırakmak doğrudan çerçeveyi açıyor; Kaldır da orada.
                        if (info != null) resizeNow() else removeNow()
                    }
                    onMoving(false)
                    lifted = false
                    drag = Offset.Zero
                },
                // İptal edilen taşıma yerinde kalıyor; çerçeve de açılmıyor.
                onCancel = {
                    onMoving(false)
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
                    .clip(RoundedCornerShape(LauncherStore.state.collectAsState().value.widgetCornerDp.dp))
                    .background(Color.White.copy(alpha = 0.15f)),
            )
        }
    }
}

/**
 * Boyutlandırma çerçevesi. Tutamak başına ayrı algılayıcı yerine tam
 * ekran tek katman: tutamaklar çerçeveyle birlikte yer değiştirdiği için
 * kendi algılayıcıları sürükleme sırasında yeniden kurulup hareketi
 * kaybediyordu. Sabit katmanda kayma hep aynı başlangıca göre ölçülüyor.
 * Sağlayıcıya yeni boy parmak kalkınca bildiriliyor; görünüm anında büyüyor.
 */
@Composable
internal fun ResizeFrame(
    frame: WidgetSizing.Frame,
    limits: WidgetSizing.Limits,
    areaW: Int,
    areaH: Int,
    onChange: (WidgetSizing.Frame) -> Unit,
    onCommit: (WidgetSizing.Frame) -> Unit,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onConfigure: (() -> Unit)?,
) {
    val left = areaW - frame.right - frame.w
    val top = areaH - frame.bottom - frame.h
    val current by rememberUpdatedState(frame)
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val dismiss by rememberUpdatedState(onDismiss)
    val color = MaterialTheme.colorScheme.primary
    val corner = LauncherStore.state.collectAsState().value.widgetCornerDp
    val handles = WidgetSizing.Handle.entries.filter { handle ->
        val horizontal = handle.left || handle.right
        val vertical = handle.top || handle.bottom
        (!horizontal || limits.horizontal) && (!vertical || limits.vertical)
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(limits, areaW, areaH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Düğmeler çerçevenin içine düşebiliyor: dokunuş düğmenindir, taşıma onu iptal etmesin.
                    if (down.isConsumed) return@awaitEachGesture
                    val start = current
                    val reach = HANDLE_REACH_DP.dp.toPx()
                    val handle = handles
                        .map { it to (down.position - handleCenter(start, it, areaW, areaH).let { c -> Offset(c.first.dp.toPx(), c.second.dp.toPx()) }).getDistance() }
                        .filter { it.second <= reach }
                        .minByOrNull { it.second }
                        ?.first
                    val inside = Rect(
                        Offset(((areaW - start.right - start.w).dp).toPx(), ((areaH - start.bottom - start.h).dp).toPx()),
                        Size(start.w.dp.toPx(), start.h.dp.toPx()),
                    ).contains(down.position)
                    if (handle == null && inside) {
                        // Widget'ın gövdesinden tutup sürükleyince taşınıyor (kullanıcı
                        // 2026-12-14: yalnız yana boyutlanan widget aşağı indirilemiyordu).
                        down.consume()
                        val slop = viewConfiguration.touchSlop
                        var moved = false
                        var last = start
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            c.consume()
                            val total = c.position - down.position
                            if (!moved && total.getDistance() > slop) moved = true
                            if (moved) {
                                last = WidgetSizing.moveBy(start, total.x.toDp().value.roundToInt(), total.y.toDp().value.roundToInt(), areaW, areaH)
                                change(last)
                            }
                        }
                        if (moved) commit(last)
                        return@awaitEachGesture
                    }
                    if (handle == null) {
                        // Düğmeler dokunuşu kendileri tüketiyor; tüketilmemiş dokunuş dışarıya demek.
                        val up = waitForUpOrCancellation()
                        if (up != null && !up.isConsumed) dismiss()
                        return@awaitEachGesture
                    }
                    down.consume()
                    var last = start
                    while (true) {
                        val event = awaitPointerEvent()
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        c.consume()
                        val total = c.position - down.position
                        last = WidgetSizing.resize(
                            start,
                            handle,
                            total.x.toDp().value.roundToInt(),
                            total.y.toDp().value.roundToInt(),
                            limits,
                            areaW,
                            areaH,
                        )
                        change(last)
                    }
                    commit(last)
                }
            },
    ) {
        Box(
            Modifier
                .offset { IntOffset(left.dp.roundToPx(), top.dp.roundToPx()) }
                .size(frame.w.dp, frame.h.dp)
                // Çerçeve widget'ın köşesine otursun; farklı yarıçap köşede boşluk bırakıyordu.
                .border(2.dp, color, RoundedCornerShape(corner.dp)),
        )
        handles.forEach { handle ->
            val (cx, cy) = handleCenter(frame, handle, areaW, areaH)
            Box(
                Modifier
                    .offset { IntOffset((cx - 7).dp.roundToPx(), (cy - 7).dp.roundToPx()) }
                    .size(14.dp)
                    .shadow(2.dp, CircleShape)
                    .background(Color.White, CircleShape)
                    .border(2.dp, color, CircleShape),
            )
        }
        Row(
            Modifier.layout { measurable, constraints ->
                val row = measurable.measure(constraints)
                val (x, y) = FrameButtons.place(left, top, frame.h, row.width.toDp().value.roundToInt(), areaW, areaH)
                layout(row.width, row.height) { row.place(x.dp.roundToPx(), y.dp.roundToPx()) }
            },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MerkezTonalButton(onClick = onRemove, modifier = Modifier.height(FrameButtons.HEIGHT.dp)) { Text("Kaldır") }
            if (onConfigure != null) {
                MerkezTonalButton(onClick = onConfigure, modifier = Modifier.height(FrameButtons.HEIGHT.dp)) { Text("Ayarla") }
            }
        }
    }
}

/** Tutamağın merkezi, alanın sol üstüne göre dp. */
private fun handleCenter(f: WidgetSizing.Frame, h: WidgetSizing.Handle, areaW: Int, areaH: Int): Pair<Int, Int> {
    val left = areaW - f.right - f.w
    val top = areaH - f.bottom - f.h
    val x = when {
        h.left -> left
        h.right -> left + f.w
        else -> left + f.w / 2
    }
    val y = when {
        h.top -> top
        h.bottom -> top + f.h
        else -> top + f.h / 2
    }
    return x to y
}

private const val HANDLE_REACH_DP = 28

/**
 * Boyutlandırma çerçevesinin Kaldır / Ayarla sırası (dp). Sağ kenardaki dar widget'ta "Ayarla",
 * sayfa boyundaki widget'ta bütün sıra ekranın dışında kalıyordu; widget'ı kaldırmanın tek yolu bu sıra.
 */
internal object FrameButtons {
    const val HEIGHT = 36
    // Tutamağın erişiminden uzak dursun.
    const val GAP = 32

    /** Üstte yer varsa üste, yoksa alta, o da yoksa çerçevenin içine; yatayda ekranın içinde. */
    fun place(left: Int, top: Int, frameH: Int, rowW: Int, areaW: Int, areaH: Int): Pair<Int, Int> {
        val y = when {
            top >= GAP + HEIGHT + 4 -> top - GAP - HEIGHT
            top + frameH + GAP + HEIGHT <= areaH -> top + frameH + GAP
            else -> top + GAP
        }
        return left.coerceAtMost(areaW - rowW).coerceAtLeast(0) to y
    }
}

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

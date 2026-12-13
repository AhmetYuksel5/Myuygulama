@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.layout.height
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// ---------------------------------------------------------------------------
// Ortak tipler
// ---------------------------------------------------------------------------

/** Görünür ⓘ düğmesinin açtığı açıklama. Uzun açıklamanın tek yolu bu. */
data class InfoSpec(
    val title: String,
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/** Simge dairesinin tonu; Diğer sayfasında grubu bir bakışta ayırt ettirir. */
enum class IconTone { Neutral, Primary, Daily, Phone, Success, Warning, Error }

/** Durum her zaman simge + kelime + renk; bu tip üçünü birlikte seçer. */
enum class StatusTone { Ok, Warning, Error, Neutral }

/** Saydamlık: devre dışı denetim M3'teki gibi %38. */
internal fun Modifier.alphaDisabled(): Modifier = alpha(0.38f)

@Composable
internal fun StatusTone.color(): Color = when (this) {
    StatusTone.Ok -> MaterialTheme.merkezColors.success
    StatusTone.Warning -> MaterialTheme.merkezColors.warning
    StatusTone.Error -> MaterialTheme.colorScheme.error
    StatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun StatusTone.containerColors(): Pair<Color, Color> {
    val m = MaterialTheme.merkezColors
    val c = MaterialTheme.colorScheme
    return when (this) {
        StatusTone.Ok -> m.successContainer to m.onSuccessContainer
        StatusTone.Warning -> m.warningContainer to m.onWarningContainer
        StatusTone.Error -> c.errorContainer to c.onErrorContainer
        StatusTone.Neutral -> c.surfaceContainerHighest to c.onSurfaceVariant
    }
}

internal fun StatusTone.icon(): ImageVector = when (this) {
    StatusTone.Ok -> MerkezIcons.CheckCircle
    StatusTone.Warning -> MerkezIcons.Warning
    StatusTone.Error -> MerkezIcons.Warning
    StatusTone.Neutral -> MerkezIcons.Info
}

/** Satır içindeki küçük ton işareti: ✓ / ! / × — renkten bağımsız okunur. */
private fun StatusTone.lineIcon(): ImageVector = when (this) {
    StatusTone.Ok -> MerkezIcons.Check
    StatusTone.Warning -> MerkezIcons.Warning
    StatusTone.Error -> MerkezIcons.Close
    StatusTone.Neutral -> MerkezIcons.Info
}

/** Grup kartının zemini: koyu temada bir ton açık, yoksa sayfadan ayrılmıyor. */
@Composable
private fun groupColor(): Color {
    val c = MaterialTheme.colorScheme
    return if (c.background.luminance() < 0.5f) c.surfaceContainer else c.surfaceContainerLow
}

// ---------------------------------------------------------------------------
// Grup ve başlık
// ---------------------------------------------------------------------------

/**
 * Bölüm başlığı: satırdan renkle ve boşlukla ayrılır, büyüklükle değil.
 * Cümle düzeninde yazılır ('Görünüm', 'GÖRÜNÜM' değil).
 */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    info: InfoSpec? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val trailing = info != null || action != null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = MerkezSpacing.md,
                top = if (trailing) MerkezSpacing.xs else MerkezSpacing.lg,
                bottom = if (trailing) 0.dp else MerkezSpacing.xs,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (info != null) InfoButton(info)
        action?.invoke()
    }
}

/**
 * Satırın grup içindeki rolü. Ayırıcı çizgiyi çizen düzen bunu okur:
 * bağımlı satırın üstüne çizgi konmaz (ana anahtarına yapışık dursun) ve
 * simgeli satırlarda çizgi yazının hizasından başlar.
 */
private data class SettingsRowData(val dependent: Boolean, val hasIcon: Boolean) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@SettingsRowData
}

/**
 * Özel bir çocuğu (kit satırı olmayan bir Row/Column) grup düzenine
 * tanıtmak için. Kit satırları bunu kendileri ekliyor.
 */
fun Modifier.settingsRow(dependent: Boolean = false, hasIcon: Boolean = false): Modifier =
    this.then(SettingsRowData(dependent, hasIcon))

/**
 * Grubun çocuklarını alt alta dizen ve aralarına çizgi çeken düzen.
 *
 * Çizgi ayrı bir bileşen değil, çiziliyor: çocuklar koşullu olduğundan
 * ("ana anahtar açıksa şu iki satır") araya elle Divider koymak ya boş
 * satırların arasında çift çizgi ya da hiç çizgi bırakıyordu. Burada
 * yalnız görünen (yüksekliği sıfırdan büyük) ardışık iki çocuk arasına
 * çizgi düşüyor.
 */
@Composable
private fun SettingsColumn(dividerInset: Dp, content: @Composable () -> Unit) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    // Ölçüm sırasında hesaplanan çizgi konumları; çizim aynı karede
    // bunları okuyor. Durum nesnesi ki konum değişince yeniden çizilsin.
    val lines = remember { mutableStateListOf<Pair<Float, Float>>() }
    // Karşılaştırma düz kopyayla: ölçüm içinde durum okunursa her yazış
    // ölçümü yeniden tetiklerdi.
    val lastLines = remember { ArrayList<Pair<Float, Float>>() }
    Layout(
        content = content,
        modifier = Modifier.drawWithContent {
            drawContent()
            val stroke = 1.dp.toPx()
            lines.forEach { (y, startX) ->
                drawLine(lineColor, Offset(startX, y), Offset(size.width, y), strokeWidth = stroke)
            }
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val data = measurables.map { it.parentData as? SettingsRowData }
        val autoInset = when {
            dividerInset != Dp.Unspecified -> dividerInset
            data.firstOrNull()?.hasIcon == true -> MerkezSpacing.md + RowIconSize + RowGap
            else -> MerkezSpacing.md
        }.roundToPx().toFloat()
        val newLines = ArrayList<Pair<Float, Float>>()
        var y = 0
        var seenVisible = false
        val ys = IntArray(placeables.size)
        placeables.forEachIndexed { i, p ->
            if (p.height > 0) {
                if (seenVisible && data[i]?.dependent != true) newLines += y.toFloat() to autoInset
                seenVisible = true
            }
            ys[i] = y
            y += p.height
        }
        if (newLines != lastLines) {
            lastLines.clear()
            lastLines.addAll(newLines)
            lines.clear()
            lines.addAll(newLines)
        }
        layout(constraints.maxWidth, y.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            placeables.forEachIndexed { i, p -> p.place(0, ys[i]) }
        }
    }
}

/**
 * Ayar grubu: adlı bir kart, içinde satırlar, aralarında ince çizgi.
 * Kart dışında başıboş denetim kalmasın diye her ayar bir grupta durur.
 *
 * @param dividerInset verilmezse ilk satırda simge varsa 72, yoksa 16.
 */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    footer: String? = null,
    info: InfoSpec? = null,
    dividerInset: Dp = Dp.Unspecified,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            SectionHeader(title, info = info)
        } else {
            Spacer(Modifier.heightIn(min = MerkezSpacing.sm))
        }
        val designStyle = LocalDesignStyle.current
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = groupColor(),
            border = if (designStyle.borderWidth > 0.dp) {
                BorderStroke(designStyle.borderWidth, MaterialTheme.colorScheme.outlineVariant)
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsColumn(dividerInset, content)
        }
        if (footer != null) InfoFooter(footer)
    }
}

/** LazyColumn içinde tek öğe olarak grup; anahtar kaydırma konumunu korur. */
fun LazyListScope.settingsGroup(
    key: Any,
    title: String? = null,
    footer: String? = null,
    info: InfoSpec? = null,
    content: @Composable () -> Unit,
) {
    item(key = key) { SettingsGroup(title = title, footer = footer, info = info, content = content) }
}

/** Grubun altındaki dipnot. */
@Composable
fun InfoFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
    )
}

// ---------------------------------------------------------------------------
// Satır iskeleti
// ---------------------------------------------------------------------------

private val RowGap = MerkezSpacing.md

// Ayar satırları sıkı: kullanıcı satırları gereksiz yüksek buldu. Simge
// dairesi küçüldü, en az yükseklik 48/60dp; dokunma alanı yine 48dp üstü.
private val RowIconSize = 32.dp
private val RowMinOneLine = 48.dp
private val RowMinTwoLine = 60.dp
private val RowPadV = 6.dp

/** Satırın başındaki simge: tonluysa daire içinde, değilse düz. */
@Composable
private fun RowIcon(icon: ImageVector, tone: IconTone?, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    if (tone != null) {
        IconCircle(icon, tone = tone, size = RowIconSize)
    } else {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(MerkezSizes.icon))
    }
}

/**
 * Bütün ayar satırlarının ortak anatomisi: simge, başlık + özet, tek sağ
 * öğe. Satırın tamamı dokunma alanı; tıklama ve rol çağırandan gelir.
 */
@Composable
private fun SettingsRowScaffold(
    title: String,
    modifier: Modifier,
    interaction: Modifier,
    summary: String?,
    icon: ImageVector?,
    iconTone: IconTone?,
    enabled: Boolean,
    dependent: Boolean,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    badge: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .settingsRow(dependent = dependent, hasIcon = icon != null)
            .fillMaxWidth()
            .heightIn(min = if (summary != null) RowMinTwoLine else RowMinOneLine)
            .then(interaction)
            .padding(
                start = MerkezSpacing.md + if (dependent) MerkezSpacing.md else 0.dp,
                end = MerkezSpacing.md,
                top = RowPadV,
                bottom = RowPadV,
            )
            .let { if (enabled) it else it.alphaDisabled() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RowGap),
    ) {
        if (icon != null) RowIcon(icon, iconTone, iconTint)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) {
                    Spacer(Modifier.width(MerkezSpacing.xs))
                    badge()
                }
            }
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun RowBadge(text: String, tone: StatusTone?) {
    val (bg, fg) = if (tone == StatusTone.Warning) {
        MaterialTheme.merkezColors.warningContainer to MaterialTheme.merkezColors.onWarningContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(bg)
            .padding(horizontal = MerkezSpacing.xs, vertical = 2.dp),
    )
}

/** Değer metni satır genişliğinin en çok %40'ını alır; başlık hep okunur kalsın. */
private fun Modifier.valueWidth(): Modifier = layout { measurable, constraints ->
    val max = if (constraints.hasBoundedWidth) (constraints.maxWidth * 0.4f).toInt() else constraints.maxWidth
    val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = max))
    layout(p.width, p.height) { p.place(0, 0) }
}

@Composable
private fun RowValue(value: String, status: StatusTone?) {
    Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        color = status?.color() ?: MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
        modifier = Modifier.valueWidth(),
    )
}

// ---------------------------------------------------------------------------
// Satırlar
// ---------------------------------------------------------------------------

/**
 * Başka bir sayfaya (ya da sistem ayarına, [external]) giden satır.
 * [value] güncel durumu söyler ('Sürüm 0.297', '3 eksik'); [status]
 * verilirse değer o tonda renklenir.
 */
@Composable
fun SettingsNavRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    iconTone: IconTone? = null,
    value: String? = null,
    status: StatusTone? = null,
    badge: String? = null,
    enabled: Boolean = true,
    external: Boolean = false,
    dependent: Boolean = false,
) {
    SettingsRowScaffold(
        title = title,
        modifier = modifier,
        interaction = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        summary = summary,
        icon = icon,
        iconTone = iconTone,
        enabled = enabled,
        dependent = dependent,
        badge = badge?.let { { RowBadge(it, status) } },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
                if (value != null) RowValue(value, status)
                Icon(
                    if (external) MerkezIcons.OpenExternal else MerkezIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(MerkezSizes.iconSmall),
                )
            }
        },
    )
}

/** Tek seferlik bir iş başlatan satır ('Önbelleği temizle'). Sağ öğe yok. */
@Composable
fun SettingsActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else null
    SettingsRowScaffold(
        title = title,
        modifier = modifier,
        interaction = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        summary = summary,
        icon = icon,
        iconTone = null,
        enabled = enabled,
        dependent = false,
        titleColor = tint ?: MaterialTheme.colorScheme.onSurface,
        iconTint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Aç/kapa satırı. Satırın tamamı anahtar: küçük Switch'i hedeflemek
 * gerekmesin, TalkBack de satırı tek bir anahtar olarak okusun.
 */
@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    iconTone: IconTone? = null,
    badge: String? = null,
    info: InfoSpec? = null,
    enabled: Boolean = true,
    dependent: Boolean = false,
) {
    SettingsRowScaffold(
        title = title,
        modifier = modifier,
        interaction = Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
        summary = summary,
        icon = icon,
        iconTone = iconTone,
        enabled = enabled,
        dependent = dependent,
        badge = badge?.let { { RowBadge(it, null) } },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (info != null) InfoButton(info)
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    thumbContent = if (checked) {
                        { Icon(MerkezIcons.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
            }
        },
    )
}

/**
 * Basılı tutunca hızlanarak tekrarlayan düğme (−/+).
 *
 * Hazır IconButton tıklamayı kendisi yutuyor ve basılı tutma hiç
 * görünmüyordu; dokunuşu burada kendi jest tanıyıcımız karşılıyor. Adım
 * aralığı ve hızlanma Kenar hareketleri ekranındaki eski sayaçtan.
 */
@Composable
private fun RepeatButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    tonal: Boolean,
    onStep: () -> Unit,
    onRelease: () -> Unit,
    size: Dp = MerkezSizes.touch,
) {
    val step by rememberUpdatedState(onStep)
    val release by rememberUpdatedState(onRelease)
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val tick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        step()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
                if (!enabled) disabled()
                onClick {
                    step()
                    release()
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        val press = PressInteraction.Press(offset)
                        interaction.emit(press)
                        tick()
                        val released = withTimeoutOrNull(HOLD_START_MS) { tryAwaitRelease() }
                        if (released == null) {
                            coroutineScope {
                                val repeat = launch {
                                    var period = HOLD_PERIOD_MS
                                    while (isActive) {
                                        delay(period)
                                        tick()
                                        // Tuttukça hızlanıyor: uzak bir değere
                                        // gitmek dakikalar sürmesin.
                                        period = (period - 6).coerceAtLeast(HOLD_FASTEST_MS)
                                    }
                                }
                                tryAwaitRelease()
                                repeat.cancel()
                            }
                        }
                        interaction.emit(PressInteraction.Release(press))
                        release()
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(MerkezSizes.iconCircle)
                .clip(CircleShape)
                .let { if (tonal) it.background(if (enabled) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.12f)) else it }
                .indication(interaction, ripple()),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = when {
                    !enabled -> colors.onSurface.copy(alpha = 0.38f)
                    tonal -> colors.onSecondaryContainer
                    else -> colors.onSurfaceVariant
                },
                modifier = Modifier.size(MerkezSizes.iconSmall),
            )
        }
    }
}

/** Basılı tutmanın tekrara dönmesi için geçmesi gereken süre. */
private const val HOLD_START_MS = 380L

/** Sıkı kaydırıcı satırının yüksekliği; − / + düğmeleri de bu boyda. */
private val COMPACT_SLIDER_ROW = 36.dp

/** Tekrarın başlangıç ve en hızlı aralığı. */
private const val HOLD_PERIOD_MS = 110L
private const val HOLD_FASTEST_MS = 30L

/** Kaydırıcı değerini adıma yuvarlar ve simetrik aralıkta ortaya yapıştırır. */
private fun snapValue(raw: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float {
    var v = raw.coerceIn(range.start, range.endInclusive)
    if (step > 0f) {
        v = range.start + ((v - range.start) / step).roundToInt() * step
        v = v.coerceIn(range.start, range.endInclusive)
    }
    val span = range.endInclusive - range.start
    // "Ortada" tam sıfırı bulmak parmakla zor; ±%2 içinde sıfıra çekiyoruz.
    if (range.start < 0f && abs(range.start + range.endInclusive) < span * 0.001f && abs(v) <= span * 0.02f) v = 0f
    return v
}

/**
 * Sürekli aralık: başlık + değer, özet, [−] kaydırıcı [+], uç etiketleri.
 *
 * İnce ayar ± ile: parmakla kaydırıcıda tek adım tutturmak zordu, eski
 * ekranlarda bu yüzden yalnız sayaç vardı. Değer [onValueChange] içinde
 * adıma yuvarlanır (canlı önizleme), saklama [onValueChangeFinished]'da
 * yapılmalı; böylece sürüklerken her karede diske yazılmıyor.
 *
 * @param step 0 ise kaydırıcı serbest, ± aralığın yirmide biri kadar oynatır.
 */
@Composable
fun SettingsSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: (Float) -> String,
    startLabel: String,
    endLabel: String,
    modifier: Modifier = Modifier,
    step: Float = 0f,
    summary: String? = null,
    info: InfoSpec? = null,
    enabled: Boolean = true,
    dependent: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
    preview: (@Composable () -> Unit)? = null,
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val buttonStep = if (step > 0f) step else (valueRange.endInclusive - valueRange.start) / 20f
    val label = valueLabel(value)
    Column(
        modifier = modifier
            .settingsRow(dependent = dependent)
            .fillMaxWidth()
            .padding(
                start = MerkezSpacing.md + if (dependent) MerkezSpacing.md else 0.dp,
                end = MerkezSpacing.md,
                // Sıkı satır (kullanıcı 2026-12-13: "gereksiz şekilde aşırı büyük").
                top = MerkezSpacing.xs,
                bottom = 2.dp,
            )
            .let { if (enabled) it else it.alphaDisabled() },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (info != null) InfoButton(info)
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 72.dp),
            )
        }
        if (summary != null) {
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (preview != null) {
            Box(Modifier.fillMaxWidth().padding(top = MerkezSpacing.xs)) { preview() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(COMPACT_SLIDER_ROW)) {
            // Uç adları ("Dar", "Geniş") altta ayrı satır olarak yer kaplıyordu
            // (kullanıcı 2026-12-10); − / + düğmelerinin adı oldular, anlam
            // sağ üstteki değer yazısından okunuyor.
            RepeatButton(
                icon = MerkezIcons.Minus,
                contentDescription = startLabel,
                enabled = enabled && current > valueRange.start,
                tonal = false,
                size = COMPACT_SLIDER_ROW,
                onStep = { change(snapValue(current - buttonStep, valueRange, step)) },
                onRelease = { finished?.invoke() },
            )
            // İnce iz ve küçük tutamak: hazır kaydırıcının kalın izi ve uzun
            // tutamağı her satırı iki katı yüksek gösteriyordu.
            val sliderInteraction = remember { MutableInteractionSource() }
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = { change(snapValue(it, valueRange, step)) },
                valueRange = valueRange,
                steps = 0,
                enabled = enabled,
                onValueChangeFinished = { finished?.invoke() },
                interactionSource = sliderInteraction,
                thumb = {
                    SliderDefaults.Thumb(
                        interactionSource = sliderInteraction,
                        enabled = enabled,
                        thumbSize = DpSize(4.dp, 20.dp),
                    )
                },
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        enabled = enabled,
                        thumbTrackGapSize = 3.dp,
                        modifier = Modifier.height(6.dp),
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { stateDescription = label },
            )
            RepeatButton(
                icon = MerkezIcons.Add,
                contentDescription = endLabel,
                enabled = enabled && current < valueRange.endInclusive,
                tonal = false,
                size = COMPACT_SLIDER_ROW,
                onStep = { change(snapValue(current + buttonStep, valueRange, step)) },
                onRelease = { finished?.invoke() },
            )
        }
    }
}

/**
 * Küçük tamsayı sayacı. Değer kutusu sabit genişlikte: değer 9'dan 10'a
 * geçince düğmeler kaymasın, basılı tutan parmağın altından kaçmasın.
 */
@Composable
fun MerkezStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    step: Int = 1,
    valueLabel: (Int) -> String = { it.toString() },
    enabled: Boolean = true,
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val label = valueLabel(value)
    Row(
        modifier = modifier.semantics(mergeDescendants = false) {
            stateDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(
                current = value.toFloat(),
                range = range.first.toFloat()..range.last.toFloat(),
                steps = ((range.last - range.first) / step.coerceAtLeast(1) - 1).coerceAtLeast(0),
            )
            if (enabled) {
                setProgress { target ->
                    val snapped = (range.first + ((target - range.first) / step).roundToInt() * step).coerceIn(range)
                    if (snapped != current) change(snapped)
                    true
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RepeatButton(
            icon = MerkezIcons.Minus,
            contentDescription = "Azalt",
            enabled = enabled && current > range.first,
            tonal = true,
            onStep = { if (current > range.first) change((current - step).coerceIn(range)) },
            onRelease = {},
        )
        Text(
            label,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = 72.dp)
                .let { if (enabled) it else it.alphaDisabled() },
        )
        RepeatButton(
            icon = MerkezIcons.Add,
            contentDescription = "Artır",
            enabled = enabled && current < range.last,
            tonal = true,
            onStep = { if (current < range.last) change((current + step).coerceIn(range)) },
            onRelease = {},
        )
    }
}

@Composable
fun SettingsStepperRow(
    title: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    valueLabel: (Int) -> String,
    modifier: Modifier = Modifier,
    step: Int = 1,
    summary: String? = null,
    enabled: Boolean = true,
    dependent: Boolean = false,
) {
    SettingsRowScaffold(
        title = title,
        modifier = modifier,
        interaction = Modifier,
        summary = summary,
        icon = null,
        iconTone = null,
        enabled = true,
        dependent = dependent,
        titleColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        trailing = { MerkezStepper(value, onValueChange, range, step = step, valueLabel = valueLabel, enabled = enabled) },
    )
}

/**
 * 2–5 kısa seçenekten biri. Seçili olan çivit zeminde ve onay işaretli:
 * renk tek başına seçimi anlatmasın.
 */
@Composable
fun <T> MerkezSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector?)? = null,
    count: ((T) -> Int?)? = null,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            val own = icon?.invoke(option)
            SegmentedButton(
                selected = isSelected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                enabled = enabled,
                colors = segmentedColors(),
                icon = {
                    SegmentedButtonDefaults.Icon(
                        active = isSelected,
                        activeContent = { Icon(MerkezIcons.Check, null, Modifier.size(SegmentedButtonDefaults.IconSize)) },
                        inactiveContent = own?.let { { Icon(it, null, Modifier.size(SegmentedButtonDefaults.IconSize)) } },
                    )
                },
                label = { SegmentLabel(label(option), count?.invoke(option)) },
            )
        }
    }
}

@Composable
private fun segmentedColors() = SegmentedButtonDefaults.colors(
    activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
)

@Composable
private fun SegmentLabel(text: String, count: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) {
            Text(
                " $count",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Başlık üstte, seçenekler tam genişlikte altta: dar ekranda etiket kırpılmasın. */
@Composable
private fun StackedRow(
    title: String,
    summary: String?,
    modifier: Modifier,
    enabled: Boolean,
    dependent: Boolean,
    control: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .settingsRow(dependent = dependent)
            .fillMaxWidth()
            .padding(
                start = MerkezSpacing.md + if (dependent) MerkezSpacing.md else 0.dp,
                end = MerkezSpacing.md,
                top = MerkezSpacing.xs,
                bottom = MerkezSpacing.xs,
            )
            .let { if (enabled) it else it.alphaDisabled() },
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (summary != null) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        control()
    }
}

@Composable
fun <T> SettingsSegmentedRow(
    title: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    dependent: Boolean = false,
) {
    StackedRow(title, summary, modifier, enabled, dependent) {
        MerkezSegmented(options, selected, onSelect, label, enabled = enabled)
    }
}

/**
 * Az seçenekten birkaçı. [minSelected]'e inildiğinde kalan seçenekler
 * kaldırılamaz ve özet nedenini söyler; sessizce yok sayılan dokunuş
 * "bozuk" sanılıyordu.
 */
@Composable
fun <T> SettingsMultiChoiceRow(
    title: String,
    options: List<T>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    minSelected: Int = 0,
    summary: String? = null,
    enabled: Boolean = true,
) {
    val atMinimum = minSelected > 0 && selected.size <= minSelected
    StackedRow(
        title = title,
        summary = if (atMinimum) "En az biri seçili kalmalı" else summary,
        modifier = modifier,
        enabled = enabled,
        dependent = false,
    ) {
        MultiChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                val isSelected = option in selected
                SegmentedButton(
                    checked = isSelected,
                    onCheckedChange = { if (!(isSelected && atMinimum)) onToggle(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    enabled = enabled,
                    colors = segmentedColors(),
                    label = { SegmentLabel(label(option), null) },
                )
            }
        }
    }
}

/** Seçim alt penceresinin bir seçeneği. [group] aynı olanlar başlık altında toplanır. */
data class Choice<T>(
    val value: T,
    val label: String,
    val summary: String? = null,
    val icon: ImageVector? = null,
    val group: String? = null,
    val enabled: Boolean = true,
)

/**
 * Uzun ya da simgeli seçenek listesi: satırda güncel değer, dokununca alt
 * pencere. Segment satıra sığmayacak kadar seçenek olunca kullanılır.
 */
@Composable
fun <T> SettingsChoiceRow(
    title: String,
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    sheetTitle: String = title,
    valueOverride: String? = null,
    enabled: Boolean = true,
    dependent: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsNavRow(
        title = title,
        onClick = { open = true },
        modifier = modifier,
        summary = summary,
        icon = icon,
        value = valueOverride ?: choices.firstOrNull { it.value == selected }?.label,
        enabled = enabled,
        dependent = dependent,
    )
    if (open) {
        MerkezChoiceSheet(
            title = sheetTitle,
            choices = choices,
            selected = selected,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/**
 * Tek seçimli alt pencere. Açılınca seçili satıra kayar: uzun listede
 * (uygulamalar, eylemler) seçili olanı aramak gerekmesin.
 */
@Composable
fun <T> MerkezChoiceSheet(
    title: String,
    choices: List<Choice<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    searchable: Boolean = choices.size > 12,
) {
    var query by rememberSaveable { mutableStateOf("") }
    MerkezSheet(onDismiss = onDismiss, modifier = modifier, title = title, edgeToEdge = true, scrollable = false) {
        val close = rememberCloseSheet()
        if (searchable) {
            MerkezSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Ara",
                modifier = Modifier.padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
            )
        }
        val needle = query.trim().lowercase(MerkezFormat.TR)
        val visible = if (needle.isEmpty()) choices else choices.filter { it.label.lowercase(MerkezFormat.TR).contains(needle) }
        // Grup başlıkları listeye ayrı öğe olarak giriyor; ilk kaydırma
        // konumu bu yüzden düz liste üzerinden hesaplanıyor.
        val entries = remember(visible) {
            buildList<Any> {
                var lastGroup: String? = null
                visible.forEach { c ->
                    if (c.group != null && c.group != lastGroup) add(c.group)
                    lastGroup = c.group
                    add(c)
                }
            }
        }
        val initial = remember { entries.indexOfFirst { it is Choice<*> && it.value == selected }.coerceAtLeast(0) }
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initial - 2).coerceAtLeast(0))
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            items(entries) { entry ->
                if (entry is String) {
                    SectionHeader(entry, Modifier.padding(start = MerkezSpacing.xxs))
                } else {
                    @Suppress("UNCHECKED_CAST")
                    val choice = entry as Choice<T>
                    val isSelected = choice.value == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (choice.summary != null) MerkezSizes.rowTwoLine else MerkezSizes.rowOneLine)
                            .selectable(
                                selected = isSelected,
                                enabled = choice.enabled,
                                role = Role.RadioButton,
                                onClick = { close { onSelect(choice.value) } },
                            )
                            .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs)
                            .let { if (choice.enabled) it else it.alphaDisabled() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
                    ) {
                        if (choice.icon != null) {
                            Icon(choice.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(MerkezSizes.icon))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                            if (choice.summary != null) {
                                Text(
                                    choice.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        RadioButton(selected = isSelected, onClick = null, enabled = choice.enabled)
                    }
                }
            }
            if (entries.isEmpty()) item { InlineEmpty("Sonuç yok") }
        }
    }
}

// ---------------------------------------------------------------------------
// Düğmeler ve bilgi
// ---------------------------------------------------------------------------

enum class ActionEmphasis { Primary, Tonal, Outlined, Text, Destructive }

data class RowAction(
    val label: String,
    val onClick: () -> Unit,
    val emphasis: ActionEmphasis = ActionEmphasis.Tonal,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val busy: Boolean = false,
)

/**
 * Düğme sırası. Sarar, yatay kaymaz: kayan sırada son düğme ekran dışında
 * kalıyor ve hiç fark edilmiyordu.
 */
@Composable
fun SettingsButtonRow(actions: List<RowAction>, modifier: Modifier = Modifier, alignEnd: Boolean = false) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            MerkezSpacing.xs,
            if (alignEnd) Alignment.End else Alignment.Start,
        ),
    ) {
        actions.forEach { ActionButton(it) }
    }
}

@Composable
private fun ActionButton(action: RowAction) {
    val inner: @Composable () -> Unit = {
        when {
            action.busy -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(MerkezSizes.progressInline),
                    strokeWidth = 2.dp,
                    color = LocalContentColor.current,
                )
                Spacer(Modifier.width(MerkezSpacing.xs))
            }
            action.icon != null -> {
                Icon(action.icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(MerkezSpacing.xs))
            }
        }
        Text(action.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val enabled = action.enabled && !action.busy
    when (action.emphasis) {
        ActionEmphasis.Primary -> Button(action.onClick, enabled = enabled) { inner() }
        ActionEmphasis.Tonal -> FilledTonalButton(action.onClick, enabled = enabled) { inner() }
        ActionEmphasis.Outlined -> OutlinedButton(action.onClick, enabled = enabled) { inner() }
        ActionEmphasis.Text -> TextButton(action.onClick, enabled = enabled) { inner() }
        ActionEmphasis.Destructive -> TextButton(
            action.onClick,
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { inner() }
    }
}

/**
 * Görünür ⓘ. Açıklama eskiden yalnız uzun basınca çıkıyordu ve neredeyse
 * hiç bulunmuyordu.
 */
@Composable
fun InfoButton(spec: InfoSpec, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier) {
        Icon(
            MerkezIcons.Info,
            contentDescription = "Bilgi: ${spec.title}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(MerkezSizes.iconSmall),
        )
    }
    if (open) InfoSheet(spec, onDismiss = { open = false })
}

@Composable
fun InfoSheet(spec: InfoSpec, onDismiss: () -> Unit) {
    MerkezSheet(onDismiss = onDismiss, title = spec.title) {
        val close = rememberCloseSheet()
        Text(spec.text, style = MaterialTheme.typography.bodyLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs, Alignment.End),
        ) {
            TextButton(onClick = { close {} }) { Text("Kapat") }
            if (spec.actionLabel != null && spec.onAction != null) {
                FilledTonalButton(onClick = { close(spec.onAction) }) { Text(spec.actionLabel) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Durum
// ---------------------------------------------------------------------------

data class StatusLineSpec(
    val text: String,
    val tone: StatusTone,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

@Composable
private fun StatusLineContent(
    text: String,
    tone: StatusTone,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.touch),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        Icon(tone.lineIcon(), contentDescription = null, tint = tone.color(), modifier = Modifier.size(MerkezSizes.progressInline))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = textColor, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * Durum kartı: dikkat isteyen tek bir şey ve onun eylemi. Hata tonunda
 * eylem dolu düğmedir — sayfanın tek birincil eylemi o olmalı.
 */
@Composable
fun StatusCard(
    title: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    summary: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    lines: List<StatusLineSpec> = emptyList(),
    info: InfoSpec? = null,
) {
    val c = MaterialTheme.colorScheme
    val m = MaterialTheme.merkezColors
    val (bg, fg) = when (tone) {
        StatusTone.Warning -> m.warningContainer to m.onWarningContainer
        StatusTone.Error -> c.errorContainer to c.onErrorContainer
        else -> groupColor() to c.onSurface
    }
    val iconTint = when (tone) {
        StatusTone.Warning -> m.onWarningContainer
        StatusTone.Error -> c.onErrorContainer
        else -> tone.color()
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = bg,
        contentColor = fg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = MerkezSpacing.md, end = MerkezSpacing.xs, top = MerkezSpacing.sm, bottom = MerkezSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                Icon(tone.icon(), contentDescription = null, tint = iconTint, modifier = Modifier.size(MerkezSizes.icon))
                Column(Modifier.weight(1f).padding(vertical = MerkezSpacing.xxs)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = fg)
                    if (summary != null) {
                        Text(summary, style = MaterialTheme.typography.bodyMedium, color = fg.copy(alpha = 0.85f))
                    }
                }
                if (info != null) InfoButton(info)
            }
            lines.forEach { line ->
                StatusLineContent(line.text, line.tone, line.actionLabel, line.onAction, Modifier, textColor = fg)
            }
            if ((actionLabel != null && onAction != null) || (secondaryLabel != null && onSecondary != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs, Alignment.End),
                ) {
                    if (secondaryLabel != null && onSecondary != null) {
                        TextButton(onClick = onSecondary, colors = ButtonDefaults.textButtonColors(contentColor = fg)) {
                            Text(secondaryLabel)
                        }
                    }
                    if (actionLabel != null && onAction != null) {
                        when (tone) {
                            StatusTone.Error -> Button(onClick = onAction) { Text(actionLabel) }
                            StatusTone.Warning -> FilledTonalButton(onClick = onAction) { Text(actionLabel) }
                            else -> TextButton(onClick = onAction) { Text(actionLabel) }
                        }
                    }
                }
            }
        }
    }
}

/** Durum kartının tek satırlık hâli; grup içinde satır olarak da durur. */
@Composable
fun StatusLine(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    StatusLineContent(
        text = text,
        tone = tone,
        actionLabel = actionLabel,
        onAction = onAction,
        modifier = modifier
            .settingsRow()
            .padding(start = MerkezSpacing.md, end = MerkezSpacing.xs),
    )
}

/**
 * Bir sistem hizmetinin (erişilebilirlik, bildirim erişimi) durumu.
 * Açıkken sakin tek satır, kapalıyken sonucunu söyleyen hata kartı.
 *
 * @param restrictedHint Android 13+'te yandan yüklenen uygulamada hizmet
 *  anahtarı soluk geliyor; nedenini bilmeyen kullanıcı orada takılıyordu.
 */
@Composable
fun ServiceBanner(
    name: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    consequence: String = "Bu sayfadaki ayarlar çalışmaz",
    restrictedHint: Boolean = false,
) {
    if (enabled) {
        StatusLine("$name açık", StatusTone.Ok, modifier)
    } else {
        StatusCard(
            title = "$name kapalı",
            tone = StatusTone.Error,
            modifier = modifier,
            summary = consequence,
            actionLabel = "Aç",
            onAction = onOpen,
            lines = if (restrictedHint) {
                listOf(StatusLineSpec("Soluk görünüyorsa: Uygulama bilgisi › ⋮ › Kısıtlı ayarlara izin ver", StatusTone.Neutral))
            } else {
                emptyList()
            },
        )
    }
}

/**
 * Kapalı gelen grup ('Gelişmiş'). Ara sıra gereken ayarlar günlük
 * ayarların arasında kalabalık etmesin diye.
 */
@Composable
fun ExpandableSettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val reduced = rememberReducedMotion()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (reduced) 0 else 200),
        label = "chevron",
    )
    Column(modifier.fillMaxWidth().padding(top = MerkezSpacing.sm)) {
        Surface(shape = MaterialTheme.shapes.medium, color = groupColor(), modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (summary != null) MerkezSizes.rowTwoLine else MerkezSizes.rowOneLine)
                        .clickable(role = Role.Button, onClickLabel = if (expanded) "Daralt" else "Genişlet") { expanded = !expanded }
                        .semantics { stateDescription = if (expanded) "Açık" else "Kapalı" }
                        .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RowGap),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        if (summary != null) {
                            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(
                        MerkezIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(MerkezSizes.iconSmall)
                            .rotate(rotation),
                    )
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = if (reduced) EnterTransition.None else expandVertically(tween(200)) + fadeIn(tween(200)),
                    exit = if (reduced) ExitTransition.None else shrinkVertically(tween(200)) + fadeOut(tween(120)),
                ) {
                    Column {
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsColumn(Dp.Unspecified, content)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Anahtar kartı
// ---------------------------------------------------------------------------

data class CredentialField(
    val key: String,
    val label: String,
    val secret: Boolean = true,
    val optional: Boolean = false,
    val placeholder: String? = null,
    val keyboardType: KeyboardType = KeyboardType.Password,
    val supporting: String? = null,
    val initial: String = "",
)

sealed interface CheckState {
    data object Idle : CheckState
    data object Running : CheckState
    data class Ok(val message: String) : CheckState
    data class Failed(val message: String, val detail: String? = null) : CheckState
}

/**
 * API anahtarı / hesap kartı. Kayıtlıyken kapalı durur ve yalnız 'Bağlı'
 * der; anahtarı her açılışta göstermek hem kalabalık hem omuz üstünden
 * okunabilir.
 *
 * 'Bağlantıyı dene' yazılan değerleri dener; alanlar boşsa boş eşlem
 * gider ve çağıran kayıtlı değerleri dener. Böylece kaydetmeden önce
 * yanlış anahtar yakalanabiliyor.
 */
@Composable
fun CredentialCard(
    title: String,
    purpose: String,
    savedHint: String?,
    fields: List<CredentialField>,
    onSave: (Map<String, String>) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    account: String? = null,
    onCheck: ((Map<String, String>) -> Unit)? = null,
    checkState: CheckState = CheckState.Idle,
    help: InfoSpec? = null,
    removeConfirmText: String = "Kayıtlı bilgiler bu telefondan silinir.",
    extra: (@Composable () -> Unit)? = null,
) {
    val snackbar = rememberMerkezSnackbar()
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var showDetail by rememberSaveable { mutableStateOf(false) }
    val values = remember(fields) { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.key, it.initial) } } }
    var baseline by remember(fields) { mutableStateOf(fields.associate { it.key to it.initial }) }
    val open = savedHint == null || editing

    val requiredFilled = fields.filterNot { it.optional }.all { values[it.key].orEmpty().isNotBlank() }
    val changed = fields.any { values[it.key].orEmpty() != baseline[it.key].orEmpty() }
    val typed = values.filterValues { it.isNotBlank() }.mapValues { it.value.trim() }

    Surface(shape = MaterialTheme.shapes.medium, color = groupColor(), modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = MerkezSpacing.md, end = MerkezSpacing.md, top = MerkezSpacing.sm, bottom = MerkezSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(purpose, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (account != null) {
                        Text(account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (help != null) InfoButton(help)
            }
            if (savedHint != null) {
                StatusLineContent(
                    text = "Bağlı · $savedHint",
                    tone = StatusTone.Ok,
                    actionLabel = if (open) null else "Değiştir",
                    onAction = { editing = true },
                    modifier = Modifier,
                )
            } else {
                StatusLineContent("Kurulmadı", StatusTone.Neutral, null, null, Modifier)
            }
            if (open) {
                fields.forEachIndexed { index, field ->
                    val last = index == fields.lastIndex
                    MerkezTextField(
                        value = values[field.key].orEmpty(),
                        onValueChange = { values[field.key] = it },
                        label = if (field.optional) "${field.label} (isteğe bağlı)" else field.label,
                        placeholder = field.placeholder,
                        supporting = field.supporting,
                        secret = field.secret,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = field.keyboardType,
                            imeAction = if (last) ImeAction.Done else ImeAction.Next,
                        ),
                    )
                }
            }
            extra?.invoke()
            when (checkState) {
                CheckState.Idle -> Unit
                CheckState.Running -> InlineProgress("Deneniyor…")
                is CheckState.Ok -> StatusLineContent(checkState.message, StatusTone.Ok, null, null, Modifier)
                is CheckState.Failed -> {
                    StatusLineContent(
                        text = checkState.message,
                        tone = StatusTone.Error,
                        actionLabel = if (checkState.detail != null) (if (showDetail) "Gizle" else "Ayrıntı") else null,
                        onAction = { showDetail = !showDetail },
                        modifier = Modifier,
                    )
                    if (showDetail && checkState.detail != null) CopyableText(checkState.detail, label = "Ayrıntı")
                }
            }
            val actions = buildList {
                if (open) {
                    add(
                        RowAction(
                            label = "Kaydet",
                            onClick = {
                                onSave(typed)
                                baseline = values.toMap()
                                editing = false
                                snackbar.show("Kaydedildi")
                            },
                            emphasis = ActionEmphasis.Primary,
                            enabled = requiredFilled && changed,
                        ),
                    )
                }
                if (onCheck != null) {
                    add(
                        RowAction(
                            label = "Bağlantıyı dene",
                            onClick = { onCheck(typed) },
                            emphasis = ActionEmphasis.Tonal,
                            busy = checkState == CheckState.Running,
                        ),
                    )
                }
                if (open && savedHint != null) {
                    add(RowAction("Vazgeç", onClick = {
                        fields.forEach { values[it.key] = baseline[it.key].orEmpty() }
                        editing = false
                    }, emphasis = ActionEmphasis.Text))
                }
                if (savedHint != null) {
                    add(RowAction("Kaldır", onClick = { confirmRemove = true }, emphasis = ActionEmphasis.Destructive))
                }
            }
            if (actions.isNotEmpty()) SettingsButtonRow(actions)
        }
    }
    if (confirmRemove) {
        MerkezConfirmDialog(
            title = "$title kaldırılsın mı?",
            text = removeConfirmText,
            confirmLabel = "Kaldır",
            destructive = true,
            onConfirm = {
                confirmRemove = false
                editing = false
                onRemove()
            },
            onDismiss = { confirmRemove = false },
        )
    }
}

// ---------------------------------------------------------------------------
// Küçük parçalar
// ---------------------------------------------------------------------------

/** Tonlu simge dairesi; ikon dairenin yarısı boyunda. */
@Composable
fun IconCircle(icon: ImageVector, modifier: Modifier = Modifier, tone: IconTone = IconTone.Neutral, size: Dp = MerkezSizes.iconCircle) {
    val c = MaterialTheme.colorScheme
    val m = MaterialTheme.merkezColors
    val (bg, fg) = when (tone) {
        IconTone.Neutral -> c.surfaceContainerHighest to c.onSurfaceVariant
        IconTone.Primary -> c.primaryContainer to c.onPrimaryContainer
        IconTone.Daily -> c.secondaryContainer to c.onSecondaryContainer
        IconTone.Phone -> c.tertiaryContainer to c.onTertiaryContainer
        IconTone.Success -> m.successContainer to m.onSuccessContainer
        IconTone.Warning -> m.warningContainer to m.onWarningContainer
        IconTone.Error -> c.errorContainer to c.onErrorContainer
    }
    val style = LocalDesignStyle.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(style.iconShape)
            .background(bg)
            .then(
                if (style.iconBorderWidth > 0.dp) {
                    Modifier.border(style.iconBorderWidth, c.outline, style.iconShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(size / 2))
    }
}

data class Swatch(val color: Color, val name: String, val caption: String? = null)

/**
 * Renk seçimi. Her diskte ince bir halka var: açık sarı kâğıt zeminde
 * kayboluyordu. Seçili disk halka + onay işaretiyle ayrılır, renk tek
 * işaret olmasın.
 */
@Composable
fun ColorSwatchRow(
    swatches: List<Swatch>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showCaptions: Boolean = false,
    swatchSize: Dp = MerkezSizes.swatch,
    /** Renklerin sonunda aynı sırada duran bir denetim (işaret kutusunda "Kaldır"). */
    trailing: (@Composable () -> Unit)? = null,
) {
    val outline = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    val ring = MaterialTheme.colorScheme.onSurface
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        swatches.forEachIndexed { index, swatch ->
            val selected = index == selectedIndex
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(min = MerkezSizes.touch)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(index) })
                    .semantics(mergeDescendants = true) { contentDescription = swatch.name },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(maxOf(MerkezSizes.touch, swatchSize + 8.dp)),
                ) {
                    if (selected) {
                        Box(
                            Modifier
                                .size(swatchSize + 8.dp)
                                .border(BorderStroke(2.dp, ring), CircleShape),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(swatchSize)
                            .clip(CircleShape)
                            .background(swatch.color)
                            .border(BorderStroke(1.dp, outline), CircleShape),
                    ) {
                        if (selected) {
                            Icon(
                                MerkezIcons.Check,
                                contentDescription = null,
                                tint = if (swatch.color.luminance() > 0.5f) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                if (showCaptions) {
                    Text(
                        swatch.caption ?: swatch.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

/**
 * Önizlemeli seçenek döşemesi (okuma teması, kart görünümü). Seçili
 * döşeme kalın çerçeve ve köşede onay rozetiyle ayrılır.
 */
@Composable
fun ChoiceTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable BoxScope.() -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
        modifier = modifier
            .widthIn(min = 72.dp)
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(MerkezSpacing.xxs),
    ) {
        Box(Modifier.size(72.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(MaterialTheme.shapes.small)
                    .border(
                        if (selected) BorderStroke(2.dp, c.primary) else BorderStroke(1.dp, c.outlineVariant),
                        MaterialTheme.shapes.small,
                    ),
                content = preview,
            )
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(MerkezSpacing.xxs)
                        .size(MerkezSizes.iconSmall)
                        .clip(CircleShape)
                        .background(c.primary),
                ) {
                    Icon(MerkezIcons.Check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.widthIn(max = 80.dp),
        )
    }
}

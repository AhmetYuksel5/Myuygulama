package com.ahmety.uygulama.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Düğmeler
// ---------------------------------------------------------------------------
//
// Material'ın düğmeleri köşeyi temadan değil kendi sabitinden okuyor ve her
// akımda tam hap çiziyor. Ekranlar bu dördünü kullanır; köşe akıma uyar.
// Parametreler Material'ınkiyle aynı sırada ki çağıran yer değişmesin.

/** Sayfanın birincil eylemi. */
@Composable
fun MerkezButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = LocalDesignStyle.current.buttonShape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = Button(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = shape,
    colors = colors,
    contentPadding = contentPadding,
    content = content,
)

/** İkincil ama görünür eylem: vurgu renginin açık tonunda. */
@Composable
fun MerkezTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = LocalDesignStyle.current.buttonShape,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = FilledTonalButton(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = shape,
    colors = colors,
    contentPadding = contentPadding,
    content = content,
)

/** Yan yana duran ikinci seçenek; çerçevesi yazı alanlarınınkiyle aynı çizgi. */
@Composable
fun MerkezOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = LocalDesignStyle.current.buttonShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    border: BorderStroke? = BorderStroke(
        1.dp,
        MaterialTheme.colorScheme.outline.let { if (enabled) it else it.copy(alpha = 0.4f) },
    ),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = OutlinedButton(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = shape,
    colors = colors,
    border = border,
    contentPadding = contentPadding,
    content = content,
)

/** Çerçevesiz eylem: pencerelerin altı, satır içi "Ayrıntı". */
@Composable
fun MerkezTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = LocalDesignStyle.current.buttonShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) = TextButton(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = shape,
    colors = colors,
    contentPadding = contentPadding,
    content = content,
)

/**
 * İnce ilerleme çubuğu. Hazır çubuğun ucundaki nokta ve ortasındaki kesik, yarım
 * kalmış bir şey gibi okunuyordu; burada yalnız dolan kısım ve açık renkli kalan var.
 */
@Composable
fun MerkezProgressBar(progress: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier
            .height(MerkezSpacing.xxs)
            .clip(CircleShape),
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

// ---------------------------------------------------------------------------
// Bölmeli seçici
// ---------------------------------------------------------------------------

/** Oluğun kenarıyla bölme arasındaki boşluk. */
private val SegmentInset = 3.dp
/**
 * Yeri dar olan kısa adlar (alt çubuk, yan yana düğmeler, bölmeler) için: telefonun yazısı
 * büyütülünce ad kesiliyordu ("Kelimel", "Çalıştı"). Büyüme burada [max] ile sınırlı;
 * sayfanın geri kalanı seçilen boyda.
 */
@Composable
fun CappedFontScale(max: Float = 1f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= max) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides Density(density.density, max), content = content)
    }
}

/**
 * Sığmayan tek satırlık yazıyı biraz küçültür. Geniş harfli temalarda (Brütalizm, Art Deco)
 * kısa adlar bile üç noktayla bitiyordu; sığan yazının boyu değişmiyor.
 */
internal fun shrinkToFit(style: TextStyle): TextAutoSize =
    TextAutoSize.StepBased(minFontSize = style.fontSize * 0.72f, maxFontSize = style.fontSize, stepSize = 0.5.sp)

private val SegmentGap = 2.dp

/** Bölmenin yazısının iki yanındaki boşluk. */
private val SegmentPadding = 12.dp

/**
 * 2–5 kısa seçenekten biri.
 *
 * Tek biçim: açık renkli oluk, seçili bölme vurgu renginde. Uygulamada iki ayrı
 * seçici vardı; Material'ın kalın çerçeveli olanı seçili bölmeyi gri gösterdiği
 * için hangisinin seçili olduğu okunmuyordu. Zemin ile yazının koyuluğu birlikte
 * değiştiğinden seçim yalnız renge bağlı değil.
 *
 * @param dot bölmenin başına renk noktası koyar (kalem renkleri); null ise nokta yok.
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
    dot: (@Composable (T) -> Color?)? = null,
    enabled: Boolean = true,
) {
    SegmentTrack(modifier.fillMaxWidth().selectableGroup()) {
        options.forEach { option ->
            val isSelected = option == selected
            Segment(
                label = label(option),
                selected = isSelected,
                icon = icon?.invoke(option),
                count = count?.invoke(option),
                dot = dot?.invoke(option),
                modifier = Modifier.selectable(
                    selected = isSelected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = { onSelect(option) },
                ),
            )
        }
    }
}

/** [MerkezSegmented]'in içeriği kadar yer tutan hâli: başlıkla aynı satırda durur. */
@Composable
internal fun <T> CompactSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SegmentTrack(modifier.selectableGroup()) {
        options.forEach { option ->
            val isSelected = option == selected
            Segment(
                label = label(option),
                selected = isSelected,
                modifier = Modifier.selectable(
                    selected = isSelected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = { onSelect(option) },
                ),
            )
        }
    }
}

/** Birden çoğu seçilebilen hâli. Seçili olanlar onay işaretli: "biri" değil "bunlar". */
@Composable
internal fun <T> MultiSegmented(
    options: List<T>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SegmentTrack(modifier.fillMaxWidth()) {
        options.forEach { option ->
            val isSelected = option in selected
            Segment(
                label = label(option),
                selected = isSelected,
                icon = if (isSelected) MerkezIcons.Check else null,
                modifier = Modifier.toggleable(
                    value = isSelected,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onToggle(option) },
                ),
            )
        }
    }
}

/**
 * Oluk ve bölmelerin dizilişi.
 *
 * Genişlik belliyse bölmeler eşit; bir etiket kendi payına sığmıyorsa payı komşudan
 * alıyor (eşit bölünce "Vurgulananlar" üç noktayla bitiyor, yanındaki "Tümü" boş
 * duruyordu). Genişlik serbestse herkes yazısı kadar yer tutuyor.
 *
 * Yükseklik yazı boyuyla büyüyor: sabit 40 dp büyük yazıda harflerin altını kesiyordu.
 */
@Composable
private fun SegmentTrack(modifier: Modifier, content: @Composable () -> Unit) =
    CappedFontScale(1.15f) { SegmentTrackLayout(modifier, content) }

@Composable
private fun SegmentTrackLayout(modifier: Modifier, content: @Composable () -> Unit) {
    val shape = LocalDesignStyle.current.buttonShape
    Layout(
        content = content,
        modifier = modifier
            .clip(shape)
            // Karttan bir ton koyu: daha koyusu yazıların arkasında ağır bir gri şerit oluyordu.
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .padding(SegmentInset),
    ) { measurables, constraints ->
        val height = maxOf(34.dp.roundToPx(), (20.sp.toPx() + 14.dp.toPx()).toInt())
        val gap = SegmentGap.roundToPx()
        val gaps = gap * (measurables.size - 1).coerceAtLeast(0)
        val natural = measurables.map { it.maxIntrinsicWidth(height) }
        val total = natural.sum()
        val room = if (constraints.hasBoundedWidth) (constraints.maxWidth - gaps).coerceAtLeast(0) else Int.MAX_VALUE
        val widths: List<Int> = when {
            measurables.isEmpty() -> emptyList()
            !constraints.hasFixedWidth && total <= room -> natural
            natural.all { it <= room / measurables.size } -> share(room, List(measurables.size) { 1 })
            total <= room -> share(room - total, List(measurables.size) { 1 }).mapIndexed { i, extra -> natural[i] + extra }
            else -> share(room, natural)
        }
        val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i], height)) }
        val width = if (constraints.hasFixedWidth) constraints.maxWidth else widths.sum() + gaps
        layout(width, height) {
            var x = 0
            placeables.forEach {
                it.placeRelative(x, 0)
                x += it.width + gap
            }
        }
    }
}

/** [total] pikseli ağırlıklara göre böler; yuvarlama artığı son parçaya kalır. */
internal fun share(total: Int, weights: List<Int>): List<Int> {
    val sum = weights.sum().coerceAtLeast(1)
    var used = 0
    return weights.mapIndexed { i, w ->
        val part = if (i == weights.lastIndex) total - used else (total.toLong() * w / sum).toInt()
        used += part
        part.coerceAtLeast(0)
    }
}

@Composable
private fun Segment(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    icon: ImageVector? = null,
    count: Int? = null,
    dot: Color? = null,
) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.primary else colors.primary.copy(alpha = 0f), tween(140), label = "bolme")
    val text by animateColorAsState(if (selected) colors.onPrimary else colors.onSurfaceVariant, tween(140), label = "bolmeYazi")
    Row(
        modifier = Modifier
            .clip(LocalDesignStyle.current.buttonShape)
            .background(fill)
            .then(modifier)
            .padding(horizontal = SegmentPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            // Seçili bölmenin zemini kalem renginin kendisi olabiliyor; ince halka noktayı ayırıyor.
            Box(
                Modifier
                    .size(12.dp)
                    .background(if (selected) colors.onPrimary else Color.Transparent, CircleShape)
                    .padding(1.5.dp)
                    .background(dot, CircleShape),
            )
        }
        if (icon != null) Icon(icon, contentDescription = null, tint = text, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = shrinkToFit(MaterialTheme.typography.labelLarge),
            modifier = Modifier.weight(1f, fill = false),
        )
        if (count != null) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                color = text.copy(alpha = 0.75f),
                maxLines = 1,
            )
        }
    }
}

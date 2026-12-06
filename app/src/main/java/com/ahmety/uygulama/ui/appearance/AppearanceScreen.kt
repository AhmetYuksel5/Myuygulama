package com.ahmety.uygulama.ui.appearance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.AccentPreset
import com.ahmety.uygulama.core.designsystem.ColorSwatchRow
import com.ahmety.uygulama.core.designsystem.ColorWeight
import com.ahmety.uygulama.core.designsystem.DesignMovement
import com.ahmety.uygulama.core.designsystem.IconCircle
import com.ahmety.uygulama.core.designsystem.IconTone
import com.ahmety.uygulama.core.designsystem.LocalDesignStyle
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSegmented
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.SurfaceTone
import com.ahmety.uygulama.core.designsystem.Swatch
import com.ahmety.uygulama.core.designsystem.ThemeStore
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow

/**
 * Görünüm ayarları: açık/koyu/ara zemin tonları, 10 tasarım akımı, vurgu
 * rengi ve renk ağırlığı. Her dokunuş bütün uygulamayı anında dönüştürür.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val config by ThemeStore.config.collectAsState()
    val colors = MaterialTheme.colorScheme
    val style = LocalDesignStyle.current

    MerkezScreen(title = "Görünüm", onBack = onBack, modifier = modifier) {
        // Canlı önizleme: seçilen akımın şekil, kenarlık, simge ve renk karakteri.
        item(key = "preview") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainer,
                border = if (style.borderWidth > 0.dp) BorderStroke(style.borderWidth, colors.outline) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(MerkezSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
                ) {
                    IconCircle(MerkezIcons.Sparkle, tone = IconTone.Primary, size = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(config.movement.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${config.tone.label} · ${config.weight.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = colors.primary,
                        contentColor = colors.onPrimary,
                    ) {
                        Text(
                            "Örnek",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        settingsGroup(key = "tone", title = "Mod ve zemin") {
            FlowRow(
                modifier = Modifier
                    .settingsRow()
                    .fillMaxWidth()
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                SurfaceTone.entries.forEach { tone ->
                    FilterChip(
                        selected = config.tone == tone,
                        onClick = { ThemeStore.update(context) { it.copy(tone = tone) } },
                        label = { Text(tone.label) },
                    )
                }
            }
        }

        item(key = "movements_header") {
            SectionHeader("Tasarım akımı")
        }
        item(key = "movements_grid") {
            val pairs = DesignMovement.entries.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
                pairs.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                    ) {
                        row.forEach { mv ->
                            MovementCard(
                                movement = mv,
                                selected = config.movement == mv,
                                onClick = { ThemeStore.update(context) { it.copy(movement = mv) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        settingsGroup(key = "accent", title = "Vurgu rengi") {
            Column(
                modifier = Modifier
                    .settingsRow()
                    .fillMaxWidth()
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
            ) {
                val accents = AccentPreset.entries
                ColorSwatchRow(
                    swatches = accents.map { preset ->
                        Swatch(
                            color = preset.color ?: config.movement.defaultAccent,
                            name = preset.label,
                        )
                    },
                    selectedIndex = accents.indexOf(config.accent),
                    onSelect = { i ->
                        ThemeStore.update(context) { it.copy(accent = accents[i]) }
                    },
                )
            }
        }

        settingsGroup(key = "weight", title = "Renk ağırlığı") {
            Box(
                modifier = Modifier
                    .settingsRow()
                    .fillMaxWidth()
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
            ) {
                MerkezSegmented(
                    options = ColorWeight.entries,
                    selected = config.weight,
                    onSelect = { w -> ThemeStore.update(context) { it.copy(weight = w) } },
                    label = { it.label },
                )
            }
        }
    }
}

@Composable
private fun MovementCard(
    movement: DesignMovement,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.primaryContainer else colors.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Dot(movement.defaultAccent)
                    Dot(movement.secondaryAccent)
                    Dot(movement.tertiaryAccent)
                }
                if (selected) {
                    Icon(
                        MerkezIcons.Check,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = movement.label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color),
    )
}

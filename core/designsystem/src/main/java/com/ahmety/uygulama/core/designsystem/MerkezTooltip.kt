package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Basılı tutunca adını söyleyen düğme (kullanıcı 2026-12-18: "basılı tutunca
 * butonun ne olduğu gösterilsin; çerçeveli basit bir yazı"). Simgeli düğmelerin
 * çoğunda yazı yok; ne işe yaradığı bir bakışta anlaşılmıyordu.
 */
@Composable
fun MerkezIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tip: String? = null,
    content: @Composable () -> Unit,
) {
    if (tip.isNullOrBlank()) {
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
        return
    }
    MerkezTip(tip) {
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
    }
}

/** Herhangi bir öğeye basılı tutunca çıkan çerçeveli yazı. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MerkezTip(text: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { TipBubble(text) },
        state = rememberTooltipState(),
        content = content,
    )
}

/** Dolgusuz değil, zeminle aynı renkte ince çerçeveli kutu: göze batmadan okunuyor. */
@Composable
private fun TipBubble(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 2.dp,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

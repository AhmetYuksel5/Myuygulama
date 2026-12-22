package com.ahmety.uygulama.launcher

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.designsystem.CappedFontScale
import com.ahmety.uygulama.core.designsystem.MerkezIcons

/**
 * Kaydırma hareketleri artı biçiminde (kullanıcı 2026-12-14, sayfa
 * yöneticisi görüntüsü): ortada ana sayfa, her kart kaydırınca gelen şeyin
 * durduğu yanda. Sağa kaydırınca gelen şey solda durduğu için sağa
 * kaydırmanın kartı solda; yukarı kaydırmanınki altta. Boş yön "+".
 */
@Composable
internal fun HomeGestureCross(context: Context, actions: Map<HomeGesture, HomeAction>) {
    val of = { g: HomeGesture -> actions[g] ?: HomeGestureStore.DEFAULTS.getValue(g) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GestureCard(of(HomeGesture.DOWN), HomeGesture.DOWN) { HomeGestureStore.set(context, HomeGesture.DOWN, it) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GestureCard(of(HomeGesture.RIGHT), HomeGesture.RIGHT) { HomeGestureStore.set(context, HomeGesture.RIGHT, it) }
            HomeCard()
            GestureCard(of(HomeGesture.LEFT), HomeGesture.LEFT) { HomeGestureStore.set(context, HomeGesture.LEFT, it) }
        }
        GestureCard(of(HomeGesture.UP), HomeGesture.UP) { HomeGestureStore.set(context, HomeGesture.UP, it) }
    }
}

private val CardW = 96.dp
private val CardH = 112.dp

@Composable
private fun HomeCard() {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(CardW, CardH),
    ) {
        CardFace(MerkezIcons.Home, "Ana sayfa", MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun GestureCard(action: HomeAction, gesture: HomeGesture, onPick: (HomeAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        val empty = action == HomeAction.NONE
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (empty) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .size(CardW, CardH)
                .then(
                    if (empty) {
                        Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), MaterialTheme.shapes.medium)
                    } else {
                        Modifier
                    },
                )
                .clickable(role = Role.Button) { open = true }
                // "Sağa kaydırınca: Uygulama çekmecesi"; yön yalnız kartın yerinden anlaşılıyordu.
                .semantics { contentDescription = gesture.label + (if (gesture == HomeGesture.DOUBLE) "unca: " else "ınca: ") + action.label },
        ) {
            if (empty) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(MerkezIcons.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
            } else {
                CardFace(action.icon(), action.label, MaterialTheme.colorScheme.onSurface)
            }
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.TopEnd) {
                Icon(gesture.arrow(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            HomeAction.entries.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.label) },
                    leadingIcon = { Icon(a.icon(), null) },
                    trailingIcon = if (a == action) ({ Icon(MerkezIcons.Check, null) }) else null,
                    onClick = {
                        open = false
                        onPick(a)
                    },
                )
            }
        }
    }
}

@Composable
private fun CardFace(icon: ImageVector, label: String, tint: androidx.compose.ui.graphics.Color) {
    Column(
        Modifier.fillMaxSize().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.weight(1f))
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.size(8.dp))
        // Kartın boyu sabit; büyük yazıda "çekmecesi" sığmayıp kesiliyordu.
        CappedFontScale { Text(label, color = tint, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, maxLines = 2) }
        Spacer(Modifier.weight(1f))
    }
}

/** Parmağın gittiği yön. */
private fun HomeGesture.arrow(): ImageVector = when (this) {
    HomeGesture.UP -> MerkezIcons.ArrowUp
    HomeGesture.DOWN -> MerkezIcons.ArrowDown
    HomeGesture.LEFT -> MerkezIcons.ArrowLeft
    HomeGesture.RIGHT -> MerkezIcons.ArrowRight
    HomeGesture.DOUBLE -> MerkezIcons.Gestures
}

private fun HomeAction.icon(): ImageVector = when (this) {
    HomeAction.DRAWER -> MerkezIcons.Apps
    HomeAction.PAGES -> MerkezIcons.ArrowRight
    HomeAction.SEARCH -> MerkezIcons.Search
    HomeAction.NOTIFICATIONS -> MerkezIcons.Bell
    HomeAction.QUICK_SETTINGS -> MerkezIcons.Settings
    HomeAction.RECENTS -> MerkezIcons.Recents
    HomeAction.LOCK -> MerkezIcons.Lock
    HomeAction.NONE -> MerkezIcons.Minus
}

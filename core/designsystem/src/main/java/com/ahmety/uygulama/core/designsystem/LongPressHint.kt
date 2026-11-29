package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics

/**
 * Uzun basınca açıklama gösteren eski yardım yolu.
 *
 * Yeni kodda kullanma; görünür özet ya da InfoButton kullan. Açıklamanın
 * tek yolu uzun basış olunca neredeyse kimse bulamıyordu. Eski ekranlar
 * yeni kite geçene kadar duruyor.
 *
 * [onClick] yoksa öğe tıklanabilir sayılmıyor: eskiden boş bir tıklama
 * tanımlanıyordu ve TalkBack her satırı "düğme" diye okuyordu. Uzun basış
 * yalnız jest olarak dinleniyor, ekran okuyucuya da 'Bilgi' eylemi olarak
 * sunuluyor.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.longPressHint(
    title: String,
    hint: String?,
    onClick: (() -> Unit)? = null,
): Modifier {
    if (hint.isNullOrBlank()) {
        return if (onClick != null) this.combinedClickable(onClick = onClick) else this
    }
    var open by remember(title, hint) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    if (open) {
        InfoSheet(InfoSpec(title = title, text = hint), onDismiss = { open = false })
    }
    return if (onClick != null) {
        this.combinedClickable(
            onClick = onClick,
            onLongClickLabel = "Bilgi",
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                open = true
            },
        )
    } else {
        this
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Bilgi") {
                        open = true
                        true
                    },
                )
            }
            .pointerInput(title, hint) {
                detectTapGestures(
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        open = true
                    },
                )
            }
    }
}

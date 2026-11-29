package com.ahmety.uygulama.ui.gestures

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ahmety.uygulama.core.designsystem.InlineEmpty
import com.ahmety.uygulama.core.designsystem.MerkezScreen

/**
 * Yer tutucu: rota sözleşmesi paralel çalışan paketler için önden kuruldu,
 * böylece gezinti ve sayfa paketleri birbirini beklemeden derlenebiliyor.
 * Sayfanın asıl içeriğini sahibi olan paket yazacak.
 */
@Composable
fun VoiceTypingScreen(
    onBack: () -> Unit,
    onOpenAiKeys: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MerkezScreen(title = "Sesli yazma", onBack = onBack, modifier = modifier) {
        item { InlineEmpty("Bu sayfa hazırlanıyor.") }
    }
}

package com.ahmety.uygulama.ui.gestures

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.longPressHint
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Geçici; araç paketleri kit bileşenlerine (SettingsSwitchRow,
 * SettingsStepperRow, ServiceBanner) geçince silinecek.
 *
 * Kenar hareketleri, Tek elle imleç, Aramalar ve Bildirim süzgeci aynı anda
 * elden geçirilirken her biri bu eski denetimlere bağlıydı; tanımlar tek
 * ekranın içinde durursa o ekranı yeniden yazan paket ötekileri kırardı.
 * Bu yüzden olduğu gibi buraya taşındılar.
 */

@Composable
internal fun ServiceCard(
    enabled: Boolean,
    explanation: String,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .longPressHint(title = "Servis", hint = explanation),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (enabled) "Servis açık" else "Servis kapalı",
                style = MaterialTheme.typography.titleMedium,
            )
            Button(onClick = onOpen) {
                Text(if (enabled) "Ayarlar" else "Aç")
            }
        }
    }
}

@Composable
internal fun Toggle(
    label: String,
    checked: Boolean,
    hint: String? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressHint(title = label, hint = hint),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun Stepper(
    label: String,
    value: Int,
    range: IntRange,
    step: Int = 1,
    suffix: String,
    hint: String? = null,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressHint(title = label, hint = hint),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        StepButton("−", enabled = value > range.first) {
            onChange((value - step).coerceIn(range))
        }
        Text("$value $suffix", style = MaterialTheme.typography.bodyLarge)
        StepButton("+", enabled = value < range.last) {
            onChange((value + step).coerceIn(range))
        }
    }
}

/**
 * Artırma/azaltma düğmesi: dokunuşta bir adım, basılı tutunca hızlanarak
 * devam.
 *
 * Saydamlık birer birer gidiyor; uçtan uca yüz dokunuş demek olurdu.
 * Basılı tutmak o yüzden var, adım aralığını büyütmek yerine.
 *
 * Dokunuşu kendi jest tanıyıcısı karşılıyor: hazır düğmenin tıklaması
 * dokunuşu yutuyor ve basılı tutma hiç görünmüyordu.
 */
@Composable
private fun StepButton(sign: String, enabled: Boolean, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    val color = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        step()
                        // Basılı tutuldu mu: bırakılmasını bekliyoruz, süre
                        // dolarsa tutuluyor demektir.
                        val released = withTimeoutOrNull(HOLD_START_MS) { tryAwaitRelease() }
                        if (released == null) {
                            coroutineScope {
                                val repeat = launch {
                                    var period = HOLD_PERIOD_MS
                                    while (isActive) {
                                        delay(period)
                                        step()
                                        // Tuttukça hızlanıyor: uzak bir
                                        // değere gitmek dakika sürmesin.
                                        period = (period - 6).coerceAtLeast(HOLD_FASTEST_MS)
                                    }
                                }
                                tryAwaitRelease()
                                repeat.cancel()
                            }
                        }
                    },
                )
            },
    ) {
        Text(text = sign, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

/** Basılı tutmanın tekrara dönmesi için geçmesi gereken süre. */
private const val HOLD_START_MS = 380L

/** Tekrarın başlangıç ve en hızlı aralığı. */
private const val HOLD_PERIOD_MS = 110L
private const val HOLD_FASTEST_MS = 30L

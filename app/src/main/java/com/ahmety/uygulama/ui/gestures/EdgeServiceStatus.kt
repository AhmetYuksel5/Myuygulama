package com.ahmety.uygulama.ui.gestures

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.ServiceBanner
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.ui.permissions.isEdgeServiceStuck
import com.ahmety.uygulama.ui.permissions.isEdgeServiceWorking
import kotlinx.coroutines.delay

/** Kenar ve imleç hizmetinin o anki durumu. */
internal enum class EdgeServiceState {
    WORKING,

    /** Ayarda açık ama bağlı değil (telefonun temizleyicisi kapatmış). */
    STUCK,
    OFF,
}

private fun Context.edgeServiceState(): EdgeServiceState = when {
    isEdgeServiceWorking() -> EdgeServiceState.WORKING
    isEdgeServiceStuck() -> EdgeServiceState.STUCK
    else -> EdgeServiceState.OFF
}

/**
 * Hizmetin durumu; sayfa öne geldikçe yeniden okunur. Hizmet az önce
 * açıldıysa bağlanması bir an sürüyor: "takıldı" demeden önce bir saniye
 * beklenip bir kez daha bakılıyor.
 */
@Composable
internal fun rememberEdgeServiceState(): State<EdgeServiceState> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(context.edgeServiceState()) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val now = context.edgeServiceState()
            if (now != EdgeServiceState.STUCK) state.value = now
            delay(1_000)
            state.value = context.edgeServiceState()
        }
    }
    return state
}

internal fun Context.openAccessibilitySettings() {
    runCatching {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Sayfanın başındaki hizmet kartı. */
@Composable
internal fun EdgeServiceStatus(state: EdgeServiceState, onOpen: () -> Unit, restrictedHint: Boolean = false) {
    when (state) {
        // Açıkken de sistem sayfasına giden yol kalsın (eski kartta 'Ayarlar' vardı).
        EdgeServiceState.WORKING -> ToolServiceStatus(name = EDGE_NAME, enabled = true, onOpen = onOpen)
        EdgeServiceState.OFF -> ServiceBanner(name = EDGE_NAME, enabled = false, onOpen = onOpen, restrictedHint = restrictedHint)
        EdgeServiceState.STUCK -> StatusCard(
            title = "$EDGE_NAME takıldı",
            tone = StatusTone.Error,
            actionLabel = "Aç",
            onAction = onOpen,
            info = InfoSpec(
                title = "$EDGE_NAME takıldı",
                text = "Hizmet ayarlarda açık görünüyor ama çalışmıyor. Anahtarı kapatıp yeniden aç.",
            ),
        )
    }
}

/**
 * Hizmete bağlı özelliklerin sayfalarında tek satır. Hizmet çalışmıyorken
 * oradaki anahtarlar açık durup hiçbir şey yapmıyordu, neden belli değildi.
 */
@Composable
internal fun EdgeServiceLine(state: EdgeServiceState) {
    if (state == EdgeServiceState.WORKING) return
    val context = LocalContext.current
    StatusLine(
        text = if (state == EdgeServiceState.STUCK) "$EDGE_NAME takıldı" else "$EDGE_NAME kapalı",
        tone = StatusTone.Warning,
        actionLabel = "Aç",
        onAction = { context.openAccessibilitySettings() },
    )
}

/** Boş listenin tek soluk satırı; altında ekleme satırı durduğu için büyük boş durum gereksiz. */
@Composable
internal fun EmptyLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .settingsRow()
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
    )
}

private const val EDGE_NAME = "Kenar ve imleç"

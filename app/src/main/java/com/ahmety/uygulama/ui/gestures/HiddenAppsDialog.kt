package com.ahmety.uygulama.ui.gestures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.ahmety.uygulama.core.designsystem.AppPickerSheet
import com.ahmety.uygulama.core.designsystem.PickerApp

/**
 * Son uygulamalar panelinde ve önceki uygulama geçişinde gösterilmeyecek
 * uygulamaları seçme alt penceresi.
 *
 * Eskiden kendi AlertDialog'u ve kendi listesi vardı; işaretlenen satır
 * sıralama yüzünden parmağın altından kayıyordu. Ortak seçici sırayı
 * açılışta bir kez kurduğu için bu sorun kalmadı. Kaydetme işi çağırana
 * bırakıldı: ayar hem diske hem sayfadaki sayıya yansımalı.
 */
@Composable
internal fun HiddenAppsSheet(
    initial: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // Paket sorgusu yüzlerce uygulamada yavaş; yalnız pencere açılınca yüklenir.
    val apps by produceState<List<PickerApp>?>(initialValue = null) {
        value = loadPickerApps(context)
    }
    AppPickerSheet(
        title = "Panelde gösterilmeyecekler",
        apps = apps,
        onDismiss = onDismiss,
        selected = initial,
        onConfirm = onSave,
    )
}

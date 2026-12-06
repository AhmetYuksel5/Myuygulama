package com.ahmety.uygulama.ui.gestures

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.feature.gestures.GestureSettings
import com.ahmety.uygulama.feature.gestures.HiddenApps
import com.ahmety.uygulama.feature.gestures.QuickCursorSettings
import com.ahmety.uygulama.feature.gestures.ShizukuCloser

/**
 * Uygulama geçişi: son uygulamalar paneli ve önceki uygulamaya dönüş.
 *
 * Bu ayarlar eskiden Kenar hareketleri ile Tek elle imleç arasında
 * bölünmüştü; "kaç uygulama arasında" iki sayfada iki ayrı adla duruyordu
 * ve kullanıcı ikisinin aynı ayar olduğunu bilemiyordu. Artık tek yerde,
 * tek adla. Saklanan anahtarlar aynı ([GestureSettings.ownRecents],
 * [QuickCursorSettings.carouselCount], [QuickCursorSettings.systemQuickSwitch],
 * [HiddenApps]); hizmetler onları eskisi gibi okur.
 */
@Composable
fun AppSwitchScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val gestureSettings = remember { GestureSettings(context) }
    val cursorSettings = remember { QuickCursorSettings(context) }

    var ownRecents by remember { mutableStateOf(gestureSettings.ownRecents) }
    var hidden by remember { mutableStateOf(HiddenApps.all(context)) }
    var carousel by remember { mutableIntStateOf(cursorSettings.carouselCount) }
    var quickSwitch by remember { mutableStateOf(cursorSettings.systemQuickSwitch) }
    var pickingHidden by rememberSaveable { mutableStateOf(false) }
    var shizukuStatus by remember { mutableStateOf(ShizukuCloser.status()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                shizukuStatus = ShizukuCloser.status()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val stopObserving = ShizukuCloser.observe { shizukuStatus = it }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopObserving()
        }
    }

    MerkezScreen(title = "Uygulama geçişi", onBack = onBack, modifier = modifier) {
        settingsGroup(key = "recents", title = "Son uygulamalar") {
            SettingsSwitchRow(
                title = "Kendi son uygulamalar panelini kullan",
                checked = ownRecents,
                onCheckedChange = {
                    ownRecents = it
                    gestureSettings.ownRecents = it
                },
                summary = "Son uygulamalar hareketi My Uygulama'nın panelini açar",
                info = InfoSpec(
                    title = "Son uygulamalar paneli",
                    text = "Açıkken son kullandığın 10 uygulama telefonun kendi ekranı yerine " +
                        "My Uygulama'nın panelinde görünür. Panelde bir uygulamaya uzun basınca " +
                        "listeden çıkar. Bazı telefonlarda sistemin ekranı sırayı karıştırdığı için var.",
                ),
            )
            SettingsNavRow(
                title = "Panelde gösterilmeyecekler",
                onClick = { pickingHidden = true },
                summary = "Önceki uygulama geçişinde de atlanır",
                value = if (hidden.isEmpty()) "Yok" else MerkezFormat.count(hidden.size, "uygulama"),
                // Panel kapalıyken de açık kalıyor: aynı liste önceki uygulama
                // geçişinde de atlanıyor, devre dışı bırakmak o ayarı erişilmez yapardı.
            )
            SettingsNavRow(
                title = "Uygulamaları tamamen kapat (Shizuku)",
                onClick = {
                    when (ShizukuCloser.status()) {
                        ShizukuCloser.Status.NEED_PERMISSION -> {
                            ShizukuCloser.requestPermission {
                                shizukuStatus = ShizukuCloser.status()
                            }
                        }

                        ShizukuCloser.Status.UNAVAILABLE -> {
                            runCatching {
                                context.packageManager
                                    .getLaunchIntentForPackage("moe.shizuku.privileged.api")
                                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    ?.let { context.startActivity(it) }
                            }
                            shizukuStatus = ShizukuCloser.status()
                        }

                        ShizukuCloser.Status.READY -> {
                            shizukuStatus = ShizukuCloser.status()
                        }
                    }
                },
                summary = when (shizukuStatus) {
                    ShizukuCloser.Status.READY -> "Yana kaydırılan uygulamalar arka planda tamamen kapatılır"
                    ShizukuCloser.Status.NEED_PERMISSION -> "Shizuku açık; dokunup kapatma yetkisini ver"
                    ShizukuCloser.Status.UNAVAILABLE -> "Shizuku çalıştığında uygulamalar tamamen kapatılır"
                },
                value = when (shizukuStatus) {
                    ShizukuCloser.Status.READY -> "Etkin"
                    ShizukuCloser.Status.NEED_PERMISSION -> "İzin ver"
                    ShizukuCloser.Status.UNAVAILABLE -> "Kapalı"
                },
            )
        }
        settingsGroup(key = "previous", title = "Önceki uygulama") {
            SettingsSegmentedRow(
                title = "Kaç uygulama arasında geçilsin",
                options = listOf(2, 3, 4),
                selected = carousel,
                onSelect = {
                    carousel = it
                    cursorSettings.carouselCount = it
                },
                label = { it.toString() },
                summary = "Şeritte simgeye uzun basınca listeden çıkar",
            )
            SettingsSwitchRow(
                title = "Sistemin hızlı geçişini kullan",
                checked = quickSwitch,
                onCheckedChange = {
                    quickSwitch = it
                    cursorSettings.systemQuickSwitch = it
                },
                summary = "Ekran kararırsa kapat",
                badge = "Deneysel",
                info = InfoSpec(
                    title = "Sistemin hızlı geçişi",
                    text = "Açıkken önceki uygulama, telefonun kendi hızlı geçişiyle açılır; " +
                        "uygulama içi pencereler bıraktığın yerden gelir. Bazı telefonlarda " +
                        "arada siyah bir ekranda kalınabiliyor; öyle olursa kapalı tut.",
                ),
            )
        }
    }

    if (pickingHidden) {
        HiddenAppsSheet(
            initial = hidden,
            onSave = {
                // Gizlenen uygulama geçmişten de hemen silinir (HiddenApps.set).
                HiddenApps.set(context, it)
                hidden = it
            },
            onDismiss = { pickingHidden = false },
        )
    }
}

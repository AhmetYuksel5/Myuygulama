package com.ahmety.uygulama.ui.gestures

import kotlin.math.roundToInt
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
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
import com.ahmety.uygulama.feature.gestures.adb.AdbPairing
import com.ahmety.uygulama.feature.gestures.adb.LocalAdb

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
    // Ayarlar'daki "Son uygulamalar" satırı yalnız bu bölümü açıyor
    // (kullanıcı 2026-12-10: "diğerleri gibi gözüksün, aç kapa yapılabilsin").
    recentsOnly: Boolean = false,
) {
    val context = LocalContext.current
    val gestureSettings = remember { GestureSettings(context) }
    val cursorSettings = remember { QuickCursorSettings(context) }

    var ownRecents by remember { mutableStateOf(gestureSettings.ownRecents) }
    var hidden by remember { mutableStateOf(HiddenApps.all(context)) }
    var carousel by remember { mutableIntStateOf(cursorSettings.carouselCount) }
    var carouselMs by remember { mutableIntStateOf(cursorSettings.carouselVisibleMs) }
    var carouselFade by remember { mutableStateOf(cursorSettings.carouselFade) }
    var quickSwitch by remember { mutableStateOf(cursorSettings.systemQuickSwitch) }
    var pickingHidden by rememberSaveable { mutableStateOf(false) }
    var shizukuStatus by remember { mutableStateOf(ShizukuCloser.status()) }
    // Eşleşme bildirimden yapılıyor; sayfaya dönünce yeniden okunuyor.
    var adbPaired by remember { mutableStateOf(LocalAdb.isPaired(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                shizukuStatus = ShizukuCloser.status()
                adbPaired = LocalAdb.isPaired(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val stopObserving = ShizukuCloser.observe { shizukuStatus = it }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopObserving()
        }
    }

    MerkezScreen(title = if (recentsOnly) "Son uygulamalar" else "Uygulama geçişi", onBack = onBack, modifier = modifier) {
        settingsGroup(key = "recents", title = "Son uygulamalar") {
            SettingsSwitchRow(
                title = "Kendi son uygulamalar panelini kullan",
                checked = ownRecents,
                onCheckedChange = {
                    ownRecents = it
                    gestureSettings.ownRecents = it
                    // Telefonun kendi ekranı kullanılacaksa kapatma bağlantısına
                    // gerek yok; açık kalırsa telefon "bağlandı / koptu" bildirimi
                    // gösteriyor (kullanıcı 2026-12-11).
                    if (!it) LocalAdb.shutdown(context)
                },
                info = InfoSpec(
                    title = "Son uygulamalar paneli",
                    text = "Açıkken son kullandığın 10 uygulama telefonun kendi ekranı yerine " +
                        "MyUygulama'nın panelinde görünür. Panelde bir uygulamaya uzun basınca " +
                        "listeden çıkar. Bazı telefonlarda sistemin ekranı sırayı karıştırdığı için var.",
                ),
            )
            SettingsNavRow(
                title = "Panelde gösterilmeyecekler",
                onClick = { pickingHidden = true },
                value = if (hidden.isEmpty()) "Yok" else MerkezFormat.count(hidden.size, "uygulama"),
                // Panel kapalıyken de açık kalıyor: aynı liste önceki uygulama
                // geçişinde de atlanıyor, devre dışı bırakmak o ayarı erişilmez yapardı.
            )
            // Shizuku kuruluysa o, değilse uygulamanın kendi kablosuz ADB
            // bağlantısı (kullanıcı 2026-12-11: "Shizuku'ya gerek kalmadan").
            SettingsNavRow(
                title = "Uygulamaları tamamen kapat",
                onClick = {
                    when {
                        shizukuStatus == ShizukuCloser.Status.NEED_PERMISSION ->
                            ShizukuCloser.requestPermission { shizukuStatus = ShizukuCloser.status() }
                        shizukuStatus == ShizukuCloser.Status.READY -> Unit
                        adbPaired -> AdbPairing.check(context)
                        else -> AdbPairing.start(context)
                    }
                },
                value = when {
                    shizukuStatus == ShizukuCloser.Status.READY -> "Etkin (Shizuku)"
                    adbPaired -> "Etkin"
                    shizukuStatus == ShizukuCloser.Status.NEED_PERMISSION -> "İzin ver"
                    else -> "Eşleştir"
                },
                enabled = ownRecents,
                dependent = true,
            )
        }
        if (!recentsOnly) settingsGroup(key = "previous", title = "Önceki uygulama") {
            SettingsSegmentedRow(
                title = "Kaç uygulama arasında geçilsin",
                options = listOf(2, 3, 4),
                selected = carousel,
                onSelect = {
                    carousel = it
                    cursorSettings.carouselCount = it
                },
                label = { it.toString() },
            )
            // Geçişten sonra ortada çıkan şeridin süresi ve kayboluşu (kullanıcı 2026-12-13).
            SettingsSliderRow(
                title = "Şeridin süresi",
                value = carouselMs.toFloat(),
                onValueChange = { carouselMs = it.roundToInt() },
                onValueChangeFinished = { cursorSettings.carouselVisibleMs = carouselMs },
                valueRange = QuickCursorSettings.CAROUSEL_MS_MIN.toFloat()..QuickCursorSettings.CAROUSEL_MS_MAX.toFloat(),
                step = 100f,
                valueLabel = { "${it.roundToInt()} ms" },
                startLabel = "Kısa",
                endLabel = "Uzun",
            )
            SettingsSwitchRow(
                title = "Yavaşça kaybolsun",
                checked = carouselFade,
                onCheckedChange = {
                    carouselFade = it
                    cursorSettings.carouselFade = it
                },
            )
            SettingsSwitchRow(
                title = "Sistemin hızlı geçişini kullan",
                checked = quickSwitch,
                onCheckedChange = {
                    quickSwitch = it
                    cursorSettings.systemQuickSwitch = it
                },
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

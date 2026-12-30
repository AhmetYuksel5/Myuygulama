package com.ahmety.uygulama.ui.gestures

import android.Manifest
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.ui.permissions.hasPermission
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
import com.ahmety.uygulama.feature.gestures.FeatureSwitch
import com.ahmety.uygulama.feature.gestures.GestureSettings
import com.ahmety.uygulama.feature.gestures.HiddenApps
import com.ahmety.uygulama.feature.gestures.QuickCursorSettings
import com.ahmety.uygulama.feature.gestures.ShizukuCloser
import com.ahmety.uygulama.feature.gestures.adb.AdbPairing
import com.ahmety.uygulama.feature.gestures.adb.LocalAdb

/**
 * Önceki uygulama sayfası; [recentsOnly] ile Son uygulamalar sayfası. İkisi
 * Araçlar'da ayrı satır: her biri yalnız kendi ayarlarını gösterir.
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
    val snackbar = rememberMerkezSnackbar()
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

    // Eşleşme kodu ve bağlantı sonucu yalnız bildirimde; izin yokken satır
    // Ayarlar'ı açıyor ama kodu yazacak yer çıkmıyordu.
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val next = afterPermission
        afterPermission = null
        if (granted) {
            next?.invoke()
        } else {
            snackbar.show(
                "Bildirim izni kapalı",
                actionLabel = "Ayarlar",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            )
        }
    }

    fun withNotifications(action: () -> Unit) {
        val missing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        if (missing) {
            afterPermission = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    MerkezScreen(title = if (recentsOnly) "Son uygulamalar" else "Önceki uygulama", onBack = onBack, modifier = modifier) {
        if (recentsOnly) settingsGroup(key = "recents") {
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
            when {
                shizukuStatus == ShizukuCloser.Status.READY ->
                    ReadyRow(value = "Etkin (Shizuku)", enabled = ownRecents)
                // İzin bekleyen Shizuku ile eşleşmiş telefon birlikteyse değer
                // "Etkin" derken dokunuş Shizuku izni soruyordu.
                adbPaired ->
                    ReadyRow(value = "Etkin", enabled = ownRecents, onClick = { withNotifications { AdbPairing.check(context) } })
                shizukuStatus == ShizukuCloser.Status.NEED_PERMISSION -> SettingsNavRow(
                    title = CLOSE_TITLE,
                    onClick = { ShizukuCloser.requestPermission { shizukuStatus = ShizukuCloser.status() } },
                    value = "İzin ver",
                    enabled = ownRecents,
                    dependent = true,
                )
                // Kablosuz eşleşme Android 11'de geldi; eski telefonda satır
                // hiçbir yere varmayan bir akış başlatıyordu.
                LocalAdb.supported -> SettingsNavRow(
                    title = CLOSE_TITLE,
                    onClick = { withNotifications { AdbPairing.start(context) } },
                    value = "Eşleştir",
                    enabled = ownRecents,
                    dependent = true,
                )
            }
        }
        if (!recentsOnly) settingsGroup(key = "previous") {
            FeatureSwitchRow("Önceki uygulama", FeatureSwitch.LAST_APP)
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
                valueLabel = { MerkezFormat.seconds(it.roundToInt()) },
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
                info = InfoSpec(
                    title = "Sistemin hızlı geçişi",
                    text = "Deneysel. Açıkken önceki uygulama, telefonun kendi hızlı geçişiyle açılır; " +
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

private const val CLOSE_TITLE = "Uygulamaları tamamen kapat"

/** Kurulumu bitmiş durum: gidilecek bir yer olmadığı için ok yok, yalnız değer. */
@Composable
private fun ReadyRow(value: String, enabled: Boolean, onClick: (() -> Unit)? = null) {
    MerkezListRow(
        headline = CLOSE_TITLE,
        headlineStyle = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .settingsRow(dependent = true)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        onClick = onClick.takeIf { enabled },
        contentPadding = PaddingValues(
            start = MerkezSpacing.md + MerkezSpacing.md,
            end = MerkezSpacing.md,
            top = MerkezSpacing.xs,
            bottom = MerkezSpacing.xs,
        ),
        trailing = {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

/** Kitin kapalı satır soluğuyla aynı. */
private const val DISABLED_ALPHA = 0.38f

/** Özelliğin kendi sayfasındaki ana anahtarı; Araçlar'dakiyle aynı ayar. */
@Composable
internal fun FeatureSwitchRow(title: String, feature: FeatureSwitch) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(feature.isOn(context)) }
    SettingsSwitchRow(
        title = title,
        checked = on,
        onCheckedChange = {
            on = it
            feature.set(context, it)
        },
    )
}

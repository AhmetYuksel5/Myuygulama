package com.ahmety.uygulama.launcher

import android.content.ComponentName
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.IconTone
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreenColumn
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar

/**
 * Başlatıcının ayarları; hem uygulamanın Ayarlar'ında hem başlatıcının
 * kendi menüsünde aynı içerik. Kayıt ortak akışta olduğu için başlatıcı
 * açıkken değişiklik anında görünüyor.
 */
@Composable
fun LauncherSettingsContent(showOpen: Boolean = false) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { LauncherStore.load(context) }
    val state by LauncherStore.state.collectAsStateWithLifecycle()
    val snackbar = rememberMerkezSnackbar()
    val closeSheet = rememberCloseSheet()
    var showHidden by remember { mutableStateOf(false) }
    // Son gizli uygulama geri gelince liste boş kalmasın diye pencere kendiliğinden kapanıyor.
    if (showHidden && state.hidden.isEmpty()) showHidden = false
    if (showHidden) HiddenAppsDialog(state.hidden, onDismiss = { showHidden = false })
    LaunchedEffect(Unit) { HomeGestureStore.load(context) }
    val homeActions by HomeGestureStore.actions.collectAsStateWithLifecycle()
    Column(Modifier.padding(horizontal = MerkezSpacing.gutter)) {
        // Ana ekrandaki kaydırma ve çift dokunuşun işi (kullanıcı 2026-12-14: "ne olacağı
        // kullanıcının tercihine bırakılsın").
        // Başlatıcı açık/kapalı: kapalıyken telefonda başlatıcının simgesi yok.
        var iconOn by remember { mutableStateOf(LauncherIcon.isOn(context)) }
        SettingsGroup {
            SettingsSwitchRow(
                title = "Başlatıcı",
                checked = iconOn,
                onCheckedChange = {
                    LauncherIcon.set(context, it)
                    iconOn = it
                },
            )
        }
        SettingsGroup(title = "Hareketler") {
            HomeGestureCross(context, homeActions)
            com.ahmety.uygulama.core.designsystem.SettingsChoiceRow(
                title = HomeGesture.DOUBLE.label,
                choices = HomeAction.entries.map { com.ahmety.uygulama.core.designsystem.Choice(it, it.label) },
                selected = homeActions[HomeGesture.DOUBLE] ?: HomeGestureStore.DEFAULTS.getValue(HomeGesture.DOUBLE),
                onSelect = { HomeGestureStore.set(context, HomeGesture.DOUBLE, it) },
            )
        }
        SettingsGroup {
            SettingsSliderRow(
                title = "Simge boyutu",
                value = state.iconDp.toFloat(),
                onValueChange = { LauncherStore.setIcon(it.toInt()) },
                valueRange = LauncherStore.ICON_RANGE.first.toFloat()..LauncherStore.ICON_RANGE.last.toFloat(),
                valueLabel = { "${it.toInt()}" },
                startLabel = "Küçük",
                endLabel = "Büyük",
                step = 4f,
            )
            SettingsSliderRow(
                title = "Simge aralığı",
                value = state.gapDp.toFloat(),
                onValueChange = { LauncherStore.setGap(it.toInt()) },
                valueRange = LauncherStore.GAP_RANGE.first.toFloat()..LauncherStore.GAP_RANGE.last.toFloat(),
                valueLabel = { "${it.toInt()}" },
                startLabel = "Sık",
                endLabel = "Geniş",
                step = 2f,
            )
            SettingsSliderRow(
                title = "Widget köşeleri",
                value = state.widgetCornerDp.toFloat(),
                onValueChange = { LauncherStore.setWidgetCorner(Math.round(it)) },
                valueRange = LauncherStore.WIDGET_CORNER_RANGE.first.toFloat()..LauncherStore.WIDGET_CORNER_RANGE.last.toFloat(),
                valueLabel = { "${Math.round(it)}" },
                startLabel = "Keskin",
                endLabel = "Yuvarlak",
                step = 4f,
            )
            SettingsSwitchRow(
                title = "Simge adları",
                checked = state.labels,
                onCheckedChange = LauncherStore::setLabels,
            )
            val shortcutsOn by LauncherStore.shortcutsInMenu.collectAsStateWithLifecycle()
            // Tek anahtar: basılı tutunca da yukarı kaydırınca da (kullanıcı 2026-12-20: "varsayılan
            // kapalı gelsin, isteyen toplu açsın").
            SettingsSwitchRow(
                title = "Uygulama kısayolları",
                checked = shortcutsOn,
                onCheckedChange = LauncherStore::setShortcutsInMenu,
                info = com.ahmety.uygulama.core.designsystem.InfoSpec(
                    title = "Uygulama kısayolları",
                    text = "Simgeye basılı tutunca ya da yukarı kaydırınca uygulamanın kendi kısayolları " +
                        "menünün başında çıkar: Chrome'da Yeni sekme, WhatsApp'ta son sohbetler, Gmail'de yeni ileti gibi.",
                ),
            )
            val customOn by LauncherStore.customIconsOn.collectAsStateWithLifecycle()
            SettingsSwitchRow(
                title = "Özel simgeler",
                checked = customOn,
                onCheckedChange = LauncherStore::setCustomIconsOn,
            )
        }
        SettingsGroup {
            if (showOpen) {
                SettingsNavRow(
                    title = "Başlatıcıyı aç",
                    icon = MerkezIcons.Apps,
                    iconTone = IconTone.Primary,
                    onClick = {
                        val intent = Intent(Intent.ACTION_MAIN)
                            .setComponent(ComponentName(context, LauncherActivity::class.java))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                    },
                )
            }
            // Sistem ayarından dönünce yenileniyor.
            var isHome by remember { mutableStateOf(isDefaultHome(context)) }
            LifecycleResumeEffect(Unit) {
                isHome = isDefaultHome(context)
                onPauseOrDispose { }
            }
            SettingsNavRow(
                title = "Varsayılan ana ekran",
                icon = MerkezIcons.Home,
                value = if (isHome) "Açık" else "Kapalı",
                external = true,
                onClick = { openHomeSettings(context) },
            )
            if (LauncherPlatform.canPin(context)) {
                SettingsActionRow(
                    title = "Ana ekrana kısayol ekle",
                    icon = MerkezIcons.Pin,
                    onClick = {
                        if (!LauncherPlatform.pinShortcut(context)) {
                            Toast.makeText(context, "Kısayol eklenemedi", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            SettingsNavRow(
                title = "Gizli uygulamalar",
                icon = MerkezIcons.EyeOff,
                value = state.hidden.size.toString(),
                enabled = state.hidden.isNotEmpty(),
                onClick = { showHidden = true },
            )
            SettingsActionRow(
                title = "Yerleri sıfırla",
                icon = MerkezIcons.Refresh,
                enabled = state.items.any { it.spot != null } || state.widgets.any { it.spot != null },
                onClick = {
                    val before = LauncherStore.resetPlaces()
                    // Başlatıcının kendi penceresindeyken "Geri al" pencerenin arkasında kalıyordu.
                    closeSheet { snackbar.showUndo("Yerler sıfırlandı", onUndo = { LauncherStore.restorePlaces(before) }) }
                },
            )
        }
    }
}

/** Uygulamanın Ayarlar › Başlatıcı sayfası. */
@Composable
fun LauncherSettingsScreen(onBack: () -> Unit) {
    MerkezScreenColumn(title = "Başlatıcı", onBack = onBack, gutter = false) {
        LauncherSettingsContent(showOpen = true)
    }
}

/** Gizli uygulamalar: gözle işaretli düğme uygulamayı çekmeceye ve aramaya geri getiriyor. */
@Composable
internal fun HiddenAppsDialog(hidden: Set<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<LauncherApp>?>(null) }
    LaunchedEffect(Unit) { apps = LauncherPlatform.apps(context) }
    MerkezSheet(onDismiss = onDismiss, title = "Gizli uygulamalar", edgeToEdge = true) {
        val all = apps
        if (all == null) {
            Box(Modifier.fillMaxWidth().padding(MerkezSpacing.xl), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            // Liste zaten Türkçe sırada; kaldırılmış paketler tanınsın diye paket adıyla sonda.
            val shown = all.filter { it.pkg in hidden }
            val gone = (hidden - shown.mapTo(HashSet()) { it.pkg }).sorted().map { LauncherApp(it, it) }
            (shown + gone).forEach { app ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MerkezSizes.rowOneLine)
                        .padding(start = MerkezSpacing.gutter, end = MerkezSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
                ) {
                    AppIcon(app.pkg, MerkezSizes.swatch.value.toInt())
                    Text(app.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    MerkezIconButton(onClick = { LauncherStore.setHidden(app.pkg, false) }, tip = "Göster") {
                        Icon(MerkezIcons.Eye, "${app.label}, göster", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

package com.ahmety.uygulama.launcher

import android.content.ComponentName
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.IconTone
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreenColumn
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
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
    Column(Modifier.padding(horizontal = MerkezSpacing.gutter)) {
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
            SettingsSwitchRow(
                title = "Simge adları",
                checked = state.labels,
                onCheckedChange = LauncherStore::setLabels,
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
            if (LauncherPlatform.canPin(context)) {
                SettingsActionRow(
                    title = "Ana ekrana kısayol ekle",
                    icon = MerkezIcons.Home,
                    onClick = {
                        if (!LauncherPlatform.pinShortcut(context)) {
                            Toast.makeText(context, "Kısayol eklenemedi", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            SettingsActionRow(
                title = "Yerleri sıfırla",
                icon = MerkezIcons.Refresh,
                enabled = state.items.any { it.spot != null } || state.widgets.any { it.spot != null },
                onClick = {
                    val before = LauncherStore.resetPlaces()
                    snackbar.showUndo("Yerler sıfırlandı", onUndo = { LauncherStore.restorePlaces(before) })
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

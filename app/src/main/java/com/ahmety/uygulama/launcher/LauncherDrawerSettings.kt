package com.ahmety.uygulama.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow

/**
 * Çekmecenin kendi ayarları; çekmecede boş yere basılı tutunca açılıyor.
 * Ana sayfa ayarlarından ayrı (kullanıcı 2026-12-14: "diğer ana sayfa
 * ayarlarından farklı olsun"): çekmecedeyken ana sayfanın ayar kalabalığı görünmesin.
 */
@Composable
internal fun DrawerSettingsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CategoryStore.load(context) }
    val state by LauncherStore.state.collectAsState()
    val railOn by CategoryStore.railOn.collectAsState()
    val manual by CategoryStore.manual.collectAsState()
    var showHidden by remember { mutableStateOf(false) }
    if (showHidden && state.hidden.isEmpty()) showHidden = false
    if (showHidden) HiddenAppsDialog(state.hidden, onDismiss = { showHidden = false })
    MerkezSheet(onDismiss = onDismiss, title = "Çekmece", edgeToEdge = true) {
        Column(Modifier.padding(horizontal = MerkezSpacing.gutter)) {
            SettingsGroup(title = "Izgara") {
                SettingsSliderRow(
                    title = "Simge boyutu",
                    value = state.drawerIconDp.toFloat(),
                    onValueChange = { LauncherStore.setDrawerIcon(it.toInt()) },
                    valueRange = LauncherStore.DRAWER_ICON_RANGE.first.toFloat()..LauncherStore.DRAWER_ICON_RANGE.last.toFloat(),
                    valueLabel = { "${it.toInt()}" },
                    startLabel = "Küçük",
                    endLabel = "Büyük",
                    step = 4f,
                )
                SettingsSliderRow(
                    title = "Sütun sayısı",
                    value = state.drawerColumns.toFloat(),
                    onValueChange = { LauncherStore.setDrawerColumns(Math.round(it)) },
                    valueRange = LauncherStore.DRAWER_COLUMN_RANGE.first.toFloat()..LauncherStore.DRAWER_COLUMN_RANGE.last.toFloat(),
                    valueLabel = { "${Math.round(it)}" },
                    startLabel = "${LauncherStore.DRAWER_COLUMN_RANGE.first}",
                    endLabel = "${LauncherStore.DRAWER_COLUMN_RANGE.last}",
                    step = 1f,
                )
            }
            SettingsGroup(title = "Kategoriler") {
                SettingsSwitchRow(
                    title = "Kategori şeridi",
                    checked = railOn,
                    onCheckedChange = CategoryStore::setRail,
                )
                SettingsActionRow(
                    title = "Elle verilen kategorileri sıfırla",
                    icon = MerkezIcons.Refresh,
                    enabled = manual.isNotEmpty(),
                    onClick = CategoryStore::resetManual,
                )
            }
            SettingsGroup {
                SettingsNavRow(
                    title = "Gizli uygulamalar",
                    icon = MerkezIcons.Apps,
                    value = state.hidden.size.toString(),
                    enabled = state.hidden.isNotEmpty(),
                    onClick = { showHidden = true },
                )
            }
        }
    }
}

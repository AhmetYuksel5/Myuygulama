package com.ahmety.uygulama.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ahmety.uygulama.core.designsystem.MerkezActionSheet
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.SheetAction
import com.ahmety.uygulama.core.designsystem.SheetSection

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
    val customs by CategoryStore.customs.collectAsState()
    val hiddenCats by CategoryStore.hidden.collectAsState()
    val customOf by CategoryStore.customOf.collectAsState()
    // Kalıcı değil: telefon çevrilince bu pencere kapanıyor, saklansaydı bir sonraki açılışta
    // ad penceresi durup dururken (hem de arkada) çıkardı.
    var adding by remember { mutableStateOf(false) }
    var acting by remember { mutableStateOf<CustomCategory?>(null) }
    var renaming by remember { mutableStateOf<CustomCategory?>(null) }
    var removing by remember { mutableStateOf<CustomCategory?>(null) }
    var resetting by remember { mutableStateOf(false) }
    if (adding) {
        CategoryNameDialog(
            onDone = { CategoryStore.addCustom(it); adding = false },
            onDismiss = { adding = false },
        )
    }
    acting?.let { c ->
        MerkezActionSheet(
            onDismiss = { acting = null },
            title = c.name,
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction("Adını değiştir", MerkezIcons.Edit, onClick = { renaming = c }),
                        SheetAction("Kaldır", MerkezIcons.Trash, onClick = { removing = c }, destructive = true),
                    ),
                ),
            ),
        )
    }
    renaming?.let { c ->
        // Yazılan ad saklanıyor; bir kategoride yarım kalan yazı öbürünün kutusunda çıkmasın.
        key(c.id) {
            CategoryNameDialog(
                onDone = { CategoryStore.renameCustom(c.id, it); renaming = null },
                onDismiss = { renaming = null },
                title = "Adını değiştir",
                confirmLabel = "Kaydet",
                initial = c.name,
            )
        }
    }
    removing?.let { c -> RemoveCategoryDialog(c, onDismiss = { removing = null }) }
    if (resetting) {
        MerkezConfirmDialog(
            title = "Elle verilen kategoriler sıfırlansın mı?",
            confirmLabel = "Sıfırla",
            destructive = true,
            onDismiss = { resetting = false },
            onConfirm = {
                CategoryStore.resetManual()
                resetting = false
            },
        )
    }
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
                // Hazır kategoriler şeritten kaldırılıp geri konabiliyor; elle açılanlar aşağıda
                // kendi kümesinde (kullanıcı 2026-12-15: "kategori ekle çıkar").
                AppCategory.entries.filter { it != AppCategory.ALL }.forEach { cat ->
                    SettingsSwitchRow(
                        title = cat.title,
                        checked = cat !in hiddenCats,
                        onCheckedChange = { on -> CategoryStore.setHidden(cat, !on) },
                    )
                }
                SettingsActionRow(
                    title = "Elle verilen kategorileri sıfırla",
                    icon = MerkezIcons.Refresh,
                    enabled = manual.isNotEmpty() || customOf.isNotEmpty(),
                    onClick = { resetting = true },
                )
            }
            SettingsGroup(title = "Kategorilerim") {
                customs.forEach { c ->
                    SettingsNavRow(
                        title = c.name,
                        icon = MerkezIcons.Bookmark,
                        onClick = { acting = c },
                    )
                }
                SettingsActionRow(
                    title = "Kategori ekle",
                    icon = MerkezIcons.Add,
                    onClick = { adding = true },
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

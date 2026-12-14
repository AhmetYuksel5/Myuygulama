package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Elle verilen kategoriler ve son seçili kategori. Başlatıcının ana kaydından ayrı dosyada:
 * kategori kaydı ana ekran düzeniyle ilgisiz, ayrı tutmak birinin bozulması ötekini silmesin diye.
 */
object CategoryStore {
    private const val PREFS = "baslatici_kategori"
    private const val K_MANUAL = "elle"
    private const val K_SELECTED = "secili"
    private const val K_RAIL = "serit"

    private var prefs: SharedPreferences? = null
    private val _manual = MutableStateFlow<Map<String, AppCategory>>(emptyMap())
    val manual: StateFlow<Map<String, AppCategory>> = _manual
    private val _selected = MutableStateFlow(AppCategory.ALL)
    val selected: StateFlow<AppCategory> = _selected
    // Çekmecenin altındaki kategori şeridi; çekmece menüsünden kapatılabiliyor.
    private val _railOn = MutableStateFlow(true)
    val railOn: StateFlow<Boolean> = _railOn

    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _manual.value = AppCategories.decode(p.getString(K_MANUAL, null))
        _selected.value = AppCategory.entries.firstOrNull { it.name == p.getString(K_SELECTED, null) } ?: AppCategory.ALL
        _railOn.value = p.getBoolean(K_RAIL, true)
        prefs = p
    }

    fun select(category: AppCategory) {
        _selected.value = category
        prefs?.edit()?.putString(K_SELECTED, category.name)?.apply()
    }

    fun setRail(on: Boolean) {
        _railOn.value = on
        // Şerit kapanınca seçili kategoride takılı kalınmasın, bütün uygulamalar görünsün.
        if (!on) select(AppCategory.ALL)
        prefs?.edit()?.putBoolean(K_RAIL, on)?.apply()
    }

    /** Elle verilen kategoriler unutuluyor; uygulamalar kendi türlerine döner. */
    fun resetManual() {
        _manual.value = emptyMap()
        prefs?.edit()?.remove(K_MANUAL)?.apply()
    }

    fun assign(pkg: String, category: AppCategory) {
        _manual.value = _manual.value + (pkg to category)
        prefs?.edit()?.putString(K_MANUAL, AppCategories.encode(_manual.value))?.apply()
    }
}

internal fun AppCategory.icon(): ImageVector = when (this) {
    AppCategory.ALL -> MerkezIcons.Apps
    AppCategory.COMMUNICATION -> MerkezIcons.Phone
    AppCategory.SOCIAL -> MerkezIcons.Chat
    AppCategory.MEDIA -> MerkezIcons.Image
    AppCategory.TOOLS -> MerkezIcons.Wrench
    AppCategory.FINANCE -> MerkezIcons.Bank
    AppCategory.GAME -> MerkezIcons.Flame
    AppCategory.SYSTEM -> MerkezIcons.Settings
    AppCategory.OTHER -> MerkezIcons.Folder
}

/** Her uygulamanın kategorisi. Paket bilgisi okumak yüzlerce uygulamada ana iş parçacığını tıkamasın diye arka planda. */
@Composable
internal fun rememberAppCategories(apps: List<LauncherApp>?): Map<String, AppCategory> {
    val context = LocalContext.current
    CategoryStore.load(context)
    val manual by CategoryStore.manual.collectAsState()
    val traits by produceState(emptyMap<String, AppTraits>(), apps) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            apps.orEmpty().associate { app ->
                val info = runCatching { pm.getApplicationInfo(app.pkg, 0) }.getOrNull()
                app.pkg to AppTraits(
                    osCategory = if (info != null && Build.VERSION.SDK_INT >= 26) info.category else -1,
                    system = info != null && info.flags and ApplicationInfo.FLAG_SYSTEM != 0 &&
                        info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
                )
            }
        }
    }
    return apps.orEmpty().associate { it.pkg to AppCategories.categorize(it.pkg, traits[it.pkg] ?: AppTraits(), manual) }
}

/** Çekmecenin altındaki şerit: yalnız simge; seçilenin altında kısa çizgi. */
@Composable
internal fun CategoryRail(categories: List<AppCategory>, selected: AppCategory, onSelect: (AppCategory) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        categories.forEach { cat ->
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { onSelect(cat) }.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(cat.icon(), contentDescription = cat.title, tint = if (cat == selected) Vurgu else SolukYazi, modifier = Modifier.size(24.dp))
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier.width(16.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
                        .background(if (cat == selected) Vurgu else androidx.compose.ui.graphics.Color.Transparent),
                )
            }
        }
    }
}

/** Kategori seçme penceresi; Tümü bir kategori değil, listede yok. */
@Composable
internal fun CategoryPickerDialog(current: AppCategory?, onPick: (AppCategory) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kategori") },
        text = {
            Column {
                AppCategory.entries.filter { it != AppCategory.ALL }.forEach { cat ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(cat) }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(cat.icon(), contentDescription = null, tint = if (cat == current) Vurgu else SolukYazi, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(cat.title, fontSize = 16.sp, color = if (cat == current) Vurgu else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

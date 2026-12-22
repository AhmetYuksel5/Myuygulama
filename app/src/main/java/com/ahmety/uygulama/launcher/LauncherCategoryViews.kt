package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.designsystem.MerkezAlertDialog
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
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
    private const val K_CUSTOM = "ozel"
    private const val K_CUSTOM_OF = "ozel_atama"
    private const val K_HIDDEN = "gizli"
    private const val K_SELECTED_CUSTOM = "secili_ozel"

    private var prefs: SharedPreferences? = null
    private val _manual = MutableStateFlow<Map<String, AppCategory>>(emptyMap())
    val manual: StateFlow<Map<String, AppCategory>> = _manual
    private val _selected = MutableStateFlow(AppCategory.ALL)
    val selected: StateFlow<AppCategory> = _selected
    // Çekmecenin altındaki kategori şeridi; çekmece menüsünden kapatılabiliyor.
    private val _railOn = MutableStateFlow(true)
    val railOn: StateFlow<Boolean> = _railOn
    private val _customs = MutableStateFlow<List<CustomCategory>>(emptyList())
    val customs: StateFlow<List<CustomCategory>> = _customs
    // Paket → elle açılan kategorinin kimliği.
    private val _customOf = MutableStateFlow<Map<String, String>>(emptyMap())
    val customOf: StateFlow<Map<String, String>> = _customOf
    // Şeritten kaldırılan hazır kategoriler; uygulamaları Tümü'de kalıyor.
    private val _hidden = MutableStateFlow<Set<AppCategory>>(emptySet())
    val hidden: StateFlow<Set<AppCategory>> = _hidden
    // Seçili elle açılmış kategori; null ise [selected] geçerli.
    private val _selectedCustom = MutableStateFlow<String?>(null)
    val selectedCustom: StateFlow<String?> = _selectedCustom

    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _manual.value = AppCategories.decode(p.getString(K_MANUAL, null))
        _selected.value = AppCategory.entries.firstOrNull { it.name == p.getString(K_SELECTED, null) } ?: AppCategory.ALL
        _railOn.value = p.getBoolean(K_RAIL, true)
        _customs.value = CustomCategories.decode(p.getString(K_CUSTOM, null))
        _customOf.value = CustomCategories.decodeMap(p.getString(K_CUSTOM_OF, null))
        _hidden.value = p.getString(K_HIDDEN, null).orEmpty().split(',')
            .mapNotNull { n -> AppCategory.entries.firstOrNull { it.name == n && it != AppCategory.ALL } }.toSet()
        _selectedCustom.value = p.getString(K_SELECTED_CUSTOM, null)?.takeIf { id -> _customs.value.any { it.id == id } }
        prefs = p
    }

    fun select(category: AppCategory) {
        _selected.value = category
        _selectedCustom.value = null
        prefs?.edit()?.putString(K_SELECTED, category.name)?.remove(K_SELECTED_CUSTOM)?.apply()
    }

    fun selectCustom(id: String) {
        _selectedCustom.value = id
        prefs?.edit()?.putString(K_SELECTED_CUSTOM, id)?.apply()
    }

    /** Yeni kategori; kimliğini döndürüyor (yeni kategoriye hemen uygulama atanabilsin). */
    fun addCustom(name: String): String? {
        val clean = CustomCategories.cleanName(name)
        if (clean.isEmpty()) return null
        val id = CustomCategories.newId(_customs.value)
        _customs.value = _customs.value + CustomCategory(id, clean)
        prefs?.edit()?.putString(K_CUSTOM, CustomCategories.encode(_customs.value))?.apply()
        return id
    }

    /** Kategori gidiyor; uygulamaları kendi hazır kategorilerine dönüyor. */
    fun removeCustom(id: String) {
        _customs.value = _customs.value.filterNot { it.id == id }
        _customOf.value = _customOf.value.filterValues { it != id }
        if (_selectedCustom.value == id) _selectedCustom.value = null
        prefs?.edit()
            ?.putString(K_CUSTOM, CustomCategories.encode(_customs.value))
            ?.putString(K_CUSTOM_OF, CustomCategories.encodeMap(_customOf.value))
            ?.apply()
    }

    fun assignCustom(pkg: String, id: String) {
        _customOf.value = _customOf.value + (pkg to id)
        prefs?.edit()?.putString(K_CUSTOM_OF, CustomCategories.encodeMap(_customOf.value))?.apply()
    }

    fun setHidden(category: AppCategory, hide: Boolean) {
        if (category == AppCategory.ALL) return
        _hidden.value = if (hide) _hidden.value + category else _hidden.value - category
        if (hide && _selected.value == category && _selectedCustom.value == null) select(AppCategory.ALL)
        prefs?.edit()?.putString(K_HIDDEN, _hidden.value.joinToString(",") { it.name })?.apply()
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
        _customOf.value = emptyMap()
        prefs?.edit()?.remove(K_MANUAL)?.remove(K_CUSTOM_OF)?.apply()
    }

    fun assign(pkg: String, category: AppCategory) {
        _manual.value = _manual.value + (pkg to category)
        // Hazır kategoriye alınan uygulama elle açılan kategoriden çıkıyor.
        _customOf.value = _customOf.value - pkg
        prefs?.edit()
            ?.putString(K_MANUAL, AppCategories.encode(_manual.value))
            ?.putString(K_CUSTOM_OF, CustomCategories.encodeMap(_customOf.value))
            ?.apply()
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

/** Şeritteki bir kategori: hazır olanın simgesi var, elle açılanın baş harfi çiziliyor. */
internal data class RailEntry(val key: String, val title: String, val icon: ImageVector?)

internal fun railEntry(key: String, customs: List<CustomCategory>): RailEntry? =
    if (key.startsWith(CustomCategories.KEY_PREFIX)) {
        customs.firstOrNull { CustomCategories.KEY_PREFIX + it.id == key }?.let { RailEntry(key, it.name, null) }
    } else {
        AppCategory.entries.firstOrNull { it.name == key }?.let { RailEntry(key, it.title, it.icon()) }
    }

/** Çekmecenin altındaki şerit: yalnız simge; seçilenin altında kısa çizgi. */
@Composable
internal fun CategoryRail(entries: List<RailEntry>, selected: String, onSelect: (RailEntry) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            // Şeridi yana kaydırmak çekmeceyi kapatmasın: dokunuş şeridin, çekmece karışmıyor.
            .pointerInput(scroll) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (scroll.maxValue > 0) HorizontalSwipeOwner.strip = true
                }
            }
            .horizontalScroll(scroll)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        entries.forEach { e ->
            val on = e.key == selected
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { onSelect(e) }.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (e.icon != null) {
                    Icon(e.icon, contentDescription = e.title, tint = if (on) Vurgu else SolukYazi, modifier = Modifier.size(24.dp))
                } else {
                    Box(
                        Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if (on) Vurgu else SolukYazi),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            e.title.take(1).uppercase(),
                            fontSize = 13.sp,
                            color = androidx.compose.ui.graphics.Color.Black,
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier.width(16.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
                        .background(if (on) Vurgu else androidx.compose.ui.graphics.Color.Transparent),
                )
            }
        }
    }
}

/** Kategori adı sorulan küçük pencere. */
@Composable
internal fun CategoryNameDialog(onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeni kategori") },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                singleLine = true,
                placeholder = { Text("Ad") },
            )
        },
        confirmButton = {
            MerkezTextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("Ekle") }
        },
        dismissButton = { MerkezTextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

/** Kategori seçme penceresi; Tümü bir kategori değil, listede yok. */
@Composable
internal fun CategoryPickerDialog(
    current: AppCategory?,
    onPick: (AppCategory) -> Unit,
    onDismiss: () -> Unit,
    customs: List<CustomCategory> = emptyList(),
    currentCustom: String? = null,
    onPickCustom: (String) -> Unit = {},
    onNew: () -> Unit = {},
) {
    // Pencere açık zeminli: başlatıcının koyu zemin renkleri (soluk beyaz, açık turuncu)
    // burada okunmuyordu (kullanıcı 2026-12-18: "simgeler beyaz olmamalı").
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val plain = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kategori") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                customs.forEach { c ->
                    val on = c.id == currentCustom
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPickCustom(c.id) }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MerkezIcons.Bookmark, contentDescription = null, tint = if (on) accent else plain, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(c.name, fontSize = 16.sp, color = if (on) accent else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onNew() }.padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(MerkezIcons.Add, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(14.dp))
                    Text("Yeni kategori", fontSize = 16.sp, color = accent)
                }
                AppCategory.entries.filter { it != AppCategory.ALL }.forEach { cat ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(cat) }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(cat.icon(), contentDescription = null, tint = if (cat == current && currentCustom == null) accent else plain, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(cat.title, fontSize = 16.sp, color = if (cat == current && currentCustom == null) accent else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                }
            }
        },
        confirmButton = { MerkezTextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

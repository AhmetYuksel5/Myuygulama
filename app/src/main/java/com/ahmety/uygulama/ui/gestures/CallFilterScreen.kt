package com.ahmety.uygulama.ui.gestures

import android.app.role.RoleManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezAlertDialog
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSnackbar
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.CallFilterStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Arama engelleyici: listedeki başlangıçlarla gelen aramalar telefon çalmadan reddediliyor.
 * 24 Kasım'da hizmet kapanmalarından şüphelenilip kaldırılmıştı, kullanıcı geri istedi (2026-12-30).
 */
@Composable
fun CallFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val store = remember { CallFilterStore(context) }
    val (on, toggle) = rememberCallFilterToggle(snackbar)
    var prefixes by remember { mutableStateOf(store.prefixes()) }
    var recent by remember { mutableStateOf(store.recent()) }
    var count by remember { mutableIntStateOf(store.blockedCount) }
    var adding by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        recent = store.recent()
        count = store.blockedCount
        onPauseOrDispose { }
    }

    fun save(next: List<String>) {
        store.savePrefixes(next)
        prefixes = store.prefixes()
    }

    fun remove(prefix: String) {
        val index = prefixes.indexOf(prefix)
        if (index < 0) return
        save(prefixes - prefix)
        snackbar.showUndo(
            message = "Başlangıç silindi",
            onUndo = {
                val now = store.prefixes()
                if (prefix !in now) save(now.toMutableList().apply { add(index.coerceAtMost(size), prefix) })
            },
        )
    }

    MerkezScreen(title = "Arama engelleyici", onBack = onBack) {
        settingsGroup(key = "ana") {
            SettingsSwitchRow(
                title = "Arama engelleyici",
                icon = MerkezIcons.PhoneOff,
                checked = on,
                onCheckedChange = toggle,
                info = InfoSpec(
                    title = "Arama engelleyici",
                    text = "Listedeki başlangıçlarla gelen aramalar telefon çalmadan reddedilir. Rehberinde kayıtlı " +
                        "kişiler engellenmez. Engellenen arama, telefonun arama kaydında da görünür. Numaralar " +
                        "telefondan çıkmaz.",
                ),
            )
            if (count > 0) StatusLine(text = "Toplam $count arama engellendi", tone = StatusTone.Ok)
        }

        settingsGroup(
            key = "baslangic",
            title = "Engellenen başlangıçlar",
            info = InfoSpec(
                title = "Başlangıçlar",
                text = "0212 9 yazarsan 0212 9 ile başlayan bütün numaralar engellenir. Bilmediğin rakam yerine " +
                    "x yazabilirsin: 0212 xxx 00.",
            ),
        ) {
            prefixes.forEach { prefix -> PrefixRow(CallFilterStore.pretty(prefix), onRemove = { remove(prefix) }) }
            SettingsActionRow(title = "Başlangıç ekle", icon = MerkezIcons.Add, onClick = { adding = true })
        }

        if (recent.isNotEmpty()) {
            settingsGroup(key = "son", title = "Son engellenenler") {
                recent.forEach { call ->
                    MerkezListRow(
                        headline = CallFilterStore.prettyNumber(call.number),
                        headlineStyle = MaterialTheme.typography.bodyLarge,
                        headlineMaxLines = 1,
                        modifier = Modifier.settingsRow(),
                        contentPadding = PaddingValues(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                        trailing = {
                            Text(
                                remember(call.at) { TIME.format(Date(call.at)) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }
        }
    }

    if (adding) {
        var text by remember { mutableStateOf("") }
        val prefix = CallFilterStore.normalizePrefix(text)
        MerkezAlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Engellenecek başlangıç") },
            text = {
                MerkezTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "Numaranın başı",
                    placeholder = "0850",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            },
            confirmButton = {
                MerkezTextButton(
                    // "05" gibi kısa bir başlangıç bütün cep telefonlarını engellerdi.
                    enabled = CallFilterStore.digitCount(prefix) >= 4,
                    onClick = {
                        save(prefixes + prefix)
                        adding = false
                    },
                ) { Text("Ekle") }
            },
            dismissButton = { MerkezTextButton(onClick = { adding = false }) { Text("Vazgeç") } },
        )
    }
}

/** Arama engelleyicinin anahtarı; açılırken Android'in onayı isteniyor. Araçlar da bunu kullanıyor. */
@Composable
internal fun rememberCallFilterToggle(snackbar: MerkezSnackbar): Pair<Boolean, (Boolean) -> Unit> {
    val context = LocalContext.current
    val store = remember { CallFilterStore(context) }
    var on by remember { mutableStateOf(store.blocking) }
    LifecycleResumeEffect(Unit) {
        on = store.blocking
        onPauseOrDispose { }
    }
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        on = store.blocking
    }
    return on to { next ->
        store.isOn = next
        if (next && !CallFilterStore.isEnabled(context)) {
            val roles = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            val asked = roles?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true &&
                runCatching { askRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) }.isSuccess
            if (!asked) snackbar.show("Bu telefon arama engellemeye izin vermiyor")
        }
        on = store.blocking
    }
}

private val TIME = SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("tr"))

@Composable
private fun PrefixRow(name: String, onRemove: () -> Unit) {
    MerkezListRow(
        headline = name,
        headlineStyle = MaterialTheme.typography.bodyLarge,
        headlineMaxLines = 1,
        modifier = Modifier.settingsRow(),
        contentPadding = PaddingValues(start = MerkezSpacing.md, end = MerkezSpacing.xxs),
        trailing = {
            MerkezIconButton(onClick = onRemove, tip = "Başlangıcı sil") {
                Icon(
                    MerkezIcons.Trash,
                    contentDescription = "$name başlangıcını sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(MerkezSizes.iconSmall),
                )
            }
        },
    )
}

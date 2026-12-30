package com.ahmety.uygulama.ui.more

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.ahmety.uygulama.feature.gestures.AdBlockDns
import kotlinx.coroutines.delay

/** Hangi listeye adres ekleniyor ya da listeden ne çıkarılıyor. */
private enum class AdList { ALLOW, BLOCK }

/**
 * Reklam engelleyicinin sayfası (kullanıcı 2026-12-18: "basınca içeri girsin,
 * biraz detay versin"). Aç/kapat, engel düzeyi, çerez pencereleri, izin verilen
 * ve elle engellenen siteler, bugünkü sayaç ve son engellenenler.
 */
@Composable
fun AdBlockScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val main = rememberAdBlockToggle(snackbar)
    var config by remember { mutableStateOf(AdBlockDns.current(context)) }
    var count by remember { mutableIntStateOf(AdBlockDns.blockedToday(context)) }
    var recent by remember { mutableStateOf(AdBlockDns.recentBlocked()) }
    var adding by remember { mutableStateOf<AdList?>(null) }
    var allowing by remember { mutableStateOf<String?>(null) }

    // Sayaç ve son engellenenler sayfa açıkken canlı.
    LaunchedEffect(Unit) {
        while (true) {
            count = AdBlockDns.blockedToday(context)
            recent = AdBlockDns.recentBlocked()
            delay(1_500L)
        }
    }

    fun save(list: AdList, items: List<String>) {
        when (list) {
            AdList.ALLOW -> AdBlockDns.setAllow(context, items)
            AdList.BLOCK -> AdBlockDns.setBlock(context, items)
        }
        config = AdBlockDns.current(context)
    }

    fun remove(list: AdList, domain: String) {
        val before = if (list == AdList.ALLOW) config.allow else config.block
        val index = before.indexOf(domain)
        if (index < 0) return
        save(list, before - domain)
        snackbar.showUndo(
            message = "Site silindi",
            onUndo = {
                val now = AdBlockDns.current(context).let { if (list == AdList.ALLOW) it.allow else it.block }
                if (domain !in now) save(list, now.toMutableList().apply { add(index.coerceAtMost(size), domain) })
            },
        )
    }

    MerkezScreen(title = "Reklam engelleyici", onBack = onBack) {
        settingsGroup(key = "ana") {
            SettingsSwitchRow(
                title = "Reklam engelleyici",
                icon = MerkezIcons.Shield,
                checked = main.checked,
                onCheckedChange = main.toggle,
            )
            if (main.on) {
                StatusLine(text = "Bugün ${count} engellendi", tone = StatusTone.Ok)
            } else if (main.checked) {
                StatusLine(text = "Özel DNS'te AdGuard açık", tone = StatusTone.Ok)
            }
        }

        settingsGroup(key = "duzey") {
            SettingsSwitchRow(
                title = "Çerez pencereleri",
                checked = config.cookies,
                onCheckedChange = {
                    AdBlockDns.setCookies(context, it)
                    config = AdBlockDns.current(context)
                },
                info = InfoSpec(
                    title = "Çerez pencereleri",
                    text = "Sitelerdeki \"çerezleri kabul et\" pencerelerini getiren hizmetler engellenir; " +
                        "pencere yine de çıkarsa tarayıcıda \"Reddet\"e kendiliğinden basılır (kenar ve imleç " +
                        "hizmeti açık olmalı). Bir site bu yüzden açılmazsa onu izin verilen sitelere ekle.",
                ),
            )
            SettingsSwitchRow(
                title = "Sosyal medya düğmeleri",
                checked = config.social,
                onCheckedChange = {
                    AdBlockDns.setSocial(context, it)
                    config = AdBlockDns.current(context)
                },
                info = InfoSpec(
                    title = "Sosyal medya düğmeleri",
                    text = "Sitelere gömülü beğen, paylaş, takip et düğmeleri ve paylaşım çubukları engellenir. " +
                        "Sitelerdeki \"Facebook ile giriş\" de bunlardan geldiği için çalışmaz.",
                ),
            )
        }

        settingsGroup(
            key = "izinli",
            title = "İzin verilen siteler",
            info = InfoSpec(
                title = "İzin verilen siteler",
                text = "Bu sitelerde hiçbir şey engellenmez. Reklam engeli yüzünden düzgün açılmayan bir site için.",
            ),
        ) {
            config.allow.forEach { d ->
                DomainRow(domain = d, onRemove = { remove(AdList.ALLOW, d) })
            }
            SettingsActionRow(title = "Site ekle", icon = MerkezIcons.Add, onClick = { adding = AdList.ALLOW })
        }

        settingsGroup(key = "engelli", title = "Engellenen siteler") {
            config.block.forEach { d ->
                DomainRow(domain = d, onRemove = { remove(AdList.BLOCK, d) })
            }
            SettingsActionRow(title = "Site ekle", icon = MerkezIcons.Add, onClick = { adding = AdList.BLOCK })
        }

        if (recent.isNotEmpty()) {
            settingsGroup(key = "son", title = "Son engellenenler") {
                recent.take(15).forEach { d ->
                    SettingsActionRow(title = d, onClick = { allowing = d })
                }
            }
        }
    }

    adding?.let { list ->
        var text by remember(list) { mutableStateOf("") }
        val domain = AdBlockDns.normalize(text)
        MerkezAlertDialog(
            onDismissRequest = { adding = null },
            title = { Text(if (list == AdList.ALLOW) "İzin verilecek site" else "Engellenecek site") },
            text = {
                MerkezTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "Site adresi",
                    placeholder = "ornek.com",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            },
            confirmButton = {
                MerkezTextButton(
                    enabled = domain != null,
                    onClick = {
                        val current = if (list == AdList.ALLOW) config.allow else config.block
                        if (domain != null) save(list, (current + domain).distinct())
                        adding = null
                    },
                ) { Text("Ekle") }
            },
            dismissButton = { MerkezTextButton(onClick = { adding = null }) { Text("Vazgeç") } },
        )
    }

    // Son engellenenlerden birine dokununca: bozulan bir şey varsa tek dokunuşla izin.
    allowing?.let { d ->
        val root = AdBlockDns.normalize(d) ?: d
        MerkezAlertDialog(
            onDismissRequest = { allowing = null },
            title = { Text(root) },
            confirmButton = {
                MerkezTextButton(onClick = {
                    save(AdList.ALLOW, (config.allow + root).distinct())
                    allowing = null
                }) { Text("İzin ver") }
            },
            dismissButton = { MerkezTextButton(onClick = { allowing = null }) { Text("Vazgeç") } },
        )
    }
}

/** Elle eklenen site; çöp kutusu hemen siler, yanlışlık snackbar'dan geri alınır. */
@Composable
private fun DomainRow(domain: String, onRemove: () -> Unit) {
    // Türkçe harfli adres "xn--…" diye saklanıyor; okunan hâli gösteriliyor.
    val name = remember(domain) { runCatching { java.net.IDN.toUnicode(domain) }.getOrDefault(domain) }
    MerkezListRow(
        headline = name,
        headlineStyle = MaterialTheme.typography.bodyLarge,
        headlineMaxLines = 1,
        modifier = Modifier.settingsRow(),
        contentPadding = PaddingValues(start = MerkezSpacing.md, end = MerkezSpacing.xxs),
        trailing = {
            MerkezIconButton(onClick = onRemove, tip = "Siteyi sil") {
                Icon(
                    MerkezIcons.Trash,
                    contentDescription = "$name sitesini sil",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(MerkezSizes.iconSmall),
                )
            }
        },
    )
}

/** Reklam engelleyicinin ana anahtarı; kendi sayfası ve Araçlar aynısını kullanıyor. */
internal class AdBlockToggle(val on: Boolean, val checked: Boolean, val toggle: (Boolean) -> Unit)

@Composable
internal fun rememberAdBlockToggle(snackbar: MerkezSnackbar): AdBlockToggle {
    val context = LocalContext.current
    var on by remember { mutableStateOf(AdBlockDns.isOn(context)) }
    var viaPrivateDns by remember { mutableStateOf(AdBlockDns.privateDnsIsAdGuard(context)) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            AdBlockDns.start(context)
            on = true
        }
    }
    val openNetwork = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Unit
    }

    // Sistemden kapatılan VPN ya da Özel DNS ayarı dönüşte doğru görünsün.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    on = AdBlockDns.isOn(context)
                    viaPrivateDns = AdBlockDns.privateDnsIsAdGuard(context)
                }, 1_000L)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun toggle(want: Boolean) {
        val host = AdBlockDns.privateDnsHost(context)
        when {
            // Kendi engelleyicimiz çalışıyorsa önce o kapanır; Özel DNS de
            // açıksa eskiden yalnız uyarı çıkıyor, engelleyici kapanmıyordu.
            !want && on -> {
                AdBlockDns.stop(context)
                on = false
                if (host != null && AdBlockDns.privateDnsIsAdGuard(context)) {
                    snackbar.show("Kapatmak için Özel DNS'i Otomatik yap", actionLabel = "Ayarlar", onAction = openNetwork)
                }
            }
            host != null && AdBlockDns.privateDnsIsAdGuard(context) ->
                snackbar.show(
                    if (want) "Özel DNS'te AdGuard zaten açık" else "Kapatmak için Özel DNS'i Otomatik yap",
                    actionLabel = "Ayarlar",
                    onAction = openNetwork,
                )
            host != null && want ->
                snackbar.show("Önce telefonun Özel DNS'ini Otomatik yap", actionLabel = "Ayarlar", onAction = openNetwork)
            !want -> {
                AdBlockDns.stop(context)
                on = false
            }
            else -> {
                val intent = AdBlockDns.consentIntent(context)
                if (intent == null) {
                    AdBlockDns.start(context)
                    on = true
                } else {
                    runCatching { consent.launch(intent) }
                }
            }
        }
    }
    return AdBlockToggle(on = on, checked = on || viaPrivateDns, toggle = ::toggle)
}

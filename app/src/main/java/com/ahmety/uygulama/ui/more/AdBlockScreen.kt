package com.ahmety.uygulama.ui.more

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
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
    var on by remember { mutableStateOf(AdBlockDns.isOn(context)) }
    var viaPrivateDns by remember { mutableStateOf(AdBlockDns.privateDnsIsAdGuard(context)) }
    var config by remember { mutableStateOf(AdBlockDns.current(context)) }
    var count by remember { mutableIntStateOf(AdBlockDns.blockedToday(context)) }
    var recent by remember { mutableStateOf(AdBlockDns.recentBlocked()) }
    var adding by remember { mutableStateOf<AdList?>(null) }
    var removing by remember { mutableStateOf<Pair<AdList, String>?>(null) }
    var allowing by remember { mutableStateOf<String?>(null) }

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
    // Sayaç ve son engellenenler sayfa açıkken canlı.
    LaunchedEffect(Unit) {
        while (true) {
            count = AdBlockDns.blockedToday(context)
            recent = AdBlockDns.recentBlocked()
            delay(1_500L)
        }
    }

    fun toggle(want: Boolean) {
        val host = AdBlockDns.privateDnsHost(context)
        when {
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

    fun save(list: AdList, items: List<String>) {
        when (list) {
            AdList.ALLOW -> AdBlockDns.setAllow(context, items)
            AdList.BLOCK -> AdBlockDns.setBlock(context, items)
        }
        config = AdBlockDns.current(context)
    }

    MerkezScreen(title = "Reklam engelleyici", onBack = onBack) {
        settingsGroup(key = "ana") {
            SettingsSwitchRow(
                title = "Reklam engelleyici",
                icon = MerkezIcons.Shield,
                checked = on || viaPrivateDns,
                onCheckedChange = ::toggle,
            )
            if (on) {
                StatusLine(text = "Bugün ${count} engellendi", tone = StatusTone.Ok)
            } else if (viaPrivateDns) {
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
                SettingsActionRow(title = d, icon = MerkezIcons.Check, onClick = { removing = AdList.ALLOW to d })
            }
            SettingsActionRow(title = "Site ekle", icon = MerkezIcons.Add, onClick = { adding = AdList.ALLOW })
        }

        settingsGroup(key = "engelli", title = "Engellenen siteler") {
            config.block.forEach { d ->
                SettingsActionRow(title = d, icon = MerkezIcons.Close, onClick = { removing = AdList.BLOCK to d })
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
        AlertDialog(
            onDismissRequest = { adding = null },
            title = { Text(if (list == AdList.ALLOW) "İzin verilecek site" else "Engellenecek site") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("ornek.com") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = domain != null,
                    onClick = {
                        val current = if (list == AdList.ALLOW) config.allow else config.block
                        if (domain != null) save(list, (current + domain).distinct())
                        adding = null
                    },
                ) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text("Vazgeç") } },
        )
    }

    removing?.let { (list, d) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(d) },
            confirmButton = {
                TextButton(onClick = {
                    val current = if (list == AdList.ALLOW) config.allow else config.block
                    save(list, current - d)
                    removing = null
                }) { Text("Listeden çıkar") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Vazgeç") } },
        )
    }

    // Son engellenenlerden birine dokununca: bozulan bir şey varsa tek dokunuşla izin.
    allowing?.let { d ->
        val root = AdBlockDns.normalize(d) ?: d
        AlertDialog(
            onDismissRequest = { allowing = null },
            title = { Text(root) },
            confirmButton = {
                TextButton(onClick = {
                    save(AdList.ALLOW, (config.allow + root).distinct())
                    allowing = null
                }) { Text("İzin ver") }
            },
            dismissButton = { TextButton(onClick = { allowing = null }) { Text("Vazgeç") } },
        )
    }
}

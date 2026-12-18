package com.ahmety.uygulama.ui.more

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.IconTone
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink.Route
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLineSpec
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.feature.gestures.QuickCursorService
import com.ahmety.uygulama.takvim.TakvimBildirimi
import com.ahmety.uygulama.ui.permissions.hasPermission
import com.ahmety.uygulama.ui.permissions.isAccessibilityServiceOn
import com.ahmety.uygulama.ui.permissions.isEdgeServiceStuck
import com.ahmety.uygulama.ui.permissions.isEdgeServiceWorking
import com.ahmety.uygulama.ui.permissions.permissionSpecs
import com.ahmety.uygulama.ui.update.UpdateUiState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

/**
 * Ayarlar sekmesinin dikkat isteyen durumları.
 *
 * Alt çubuktaki nokta rozeti ile bu sayfanın durum kartı aynı hesabı
 * kullanıyor; ikisi ayrı hesaplasaydı rozet yanarken kart "her şey yolunda"
 * diyebilirdi.
 */
data class MoreAttention(
    val missingPermissions: Int,
    val serviceOff: Boolean,
    /** Ayarda açık ama hizmet çalışmıyor (Xiaomi temizleyicisi kapattı). */
    val serviceStuck: Boolean = false,
) {
    /** Güncelleme bilgisi görünüm modelinden geldiği için burada değil, çağıranda katılıyor. */
    fun needsAttention(updateAvailable: Boolean): Boolean =
        updateAvailable || missingPermissions > 0 || serviceOff
}

/** İzinler ve hizmet sistemden okunuyor; sayfaya her dönüşte tazelemek için ucuz bir okuma. */
fun readMoreAttention(context: Context): MoreAttention = MoreAttention(
    missingPermissions = permissionSpecs().count { !it.isGranted(context) },
    serviceOff = !context.isEdgeServiceWorking(),
    serviceStuck = context.isEdgeServiceStuck(),
)

/**
 * Ayarlar sayfası: araçlar, ayarlar ve sorun giderme.
 *
 * Eskiden gruplanmamış bir listeydi ve güncelleme sağ üstte etiketsiz bir
 * simgeydi. Şimdi önce yalnız dikkat isteyen şeyleri söyleyen bir durum
 * kartı, sonra sık kullanılandan seyrek kullanılana adlı gruplar geliyor.
 */
@Composable
fun MoreScreen(
    updateState: UpdateUiState,
    onOpenUpdate: () -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    // Reklam engelleyici: VPN çalışıyor mu; sistemden kapatılırsa dönüşte tazeleniyor.
    var reklamAcik by remember { mutableStateOf(com.ahmety.uygulama.feature.gestures.AdBlockDns.isOn(context)) }
    var reklamOzelDns by remember { mutableStateOf(com.ahmety.uygulama.feature.gestures.AdBlockDns.privateDnsIsAdGuard(context)) }
    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            com.ahmety.uygulama.feature.gestures.AdBlockDns.start(context)
            reklamAcik = true
        }
    }

    var attention by remember { mutableStateOf(readMoreAttention(context)) }
    var takvimAcik by remember { mutableStateOf(TakvimBildirimi.acikMi(context)) }

    // İzin ve hizmet sistem ayarlarında değişiyor; kullanıcı oradan
    // döndüğünde kart eski durumu göstermesin.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                attention = readMoreAttention(context)
                takvimAcik = TakvimBildirimi.acikMi(context)
                // VPN az önce başlatıldıysa hizmetin ayağa kalkması bir an sürüyor; anahtar boşuna kapanmasın.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    reklamAcik = com.ahmety.uygulama.feature.gestures.AdBlockDns.isOn(context)
                    reklamOzelDns = com.ahmety.uygulama.feature.gestures.AdBlockDns.privateDnsIsAdGuard(context)
                }, 1_000L)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    // Android 13+'ta izin yokken takvim bildirimi hiç görünmüyordu ama
    // anahtar açık duruyordu. Önce izin isteniyor; reddedilirse anahtar
    // kapalı kalıyor ve nedeni söyleniyor.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            takvimAcik = true
            TakvimBildirimi.ayarla(context, true)
        } else {
            takvimAcik = false
            snackbar.show("Bildirim izni kapalı", actionLabel = "Ayarlar", onAction = ::openAppNotificationSettings)
        }
        attention = readMoreAttention(context)
    }

    fun setTakvim(on: Boolean) {
        val needsPermission = on &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        if (needsPermission) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        takvimAcik = on
        TakvimBildirimi.ayarla(context, on)
    }

    fun openAccessibilitySettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    val available = updateState.available
    val version = updateState.currentVersion

    // Başlık yok (kullanıcı "Diğer" yazısını istemedi); sürüm ve güncelleme
    // ayrı bir satır kaplamasın diye sağ üstte küçük bir çip.
    MerkezScreen(
        title = "",
        modifier = modifier,
        actions = { VersionChip(version = version, hasUpdate = available != null, checking = updateState.checking, onClick = onOpenUpdate) },
    ) {
        item(key = "durum") {
            val lines = buildList {
                // Hizmet de izin listesinde sayılıyor; kapalıysa aşağıda kendi
                // satırı var, burada ikinci kez sayılırsa tek sorun iki konu görünür.
                val otherMissing = attention.missingPermissions - (if (attention.serviceOff) 1 else 0)
                if (otherMissing > 0) {
                    add(
                        StatusLineSpec(
                            "$otherMissing izin eksik",
                            StatusTone.Warning,
                            "Gör",
                        ) { onNavigate(Route.PERMISSIONS) },
                    )
                }
                if (attention.serviceOff) {
                    val text = if (attention.serviceStuck) {
                        "Kenar ve imleç takıldı: kapatıp yeniden aç"
                    } else {
                        "Kenar ve imleç hizmeti kapalı"
                    }
                    add(StatusLineSpec(text, StatusTone.Error, "Aç", ::openAccessibilitySettings))
                }
            }
            // Sorun yoksa kart hiç görünmüyor; "her şey yolunda" yalnız yer kaplıyordu.
            when {
                lines.isEmpty() -> Unit
                // Tek konu varsa başlık o konunun kendisi, eylemi kartın düğmesi.
                lines.size == 1 -> {
                    val only = lines.first()
                    StatusCard(
                        title = only.text,
                        tone = StatusTone.Warning,
                        actionLabel = only.actionLabel,
                        onAction = only.onAction,
                    )
                }
                else -> StatusCard(
                    title = "${lines.size} konu dikkat istiyor",
                    tone = StatusTone.Warning,
                    lines = lines,
                )
            }
        }

        if (attention.missingPermissions > 0) {
            settingsGroup(key = "izinler_ust") {
                SettingsNavRow(
                    title = "İzinler",
                    icon = MerkezIcons.Shield,
                    iconTone = IconTone.Warning,
                    value = "${attention.missingPermissions} eksik",
                    status = StatusTone.Warning,
                    onClick = { onNavigate(Route.PERMISSIONS) },
                )
            }
        }

        settingsGroup(key = "ana") {
            SettingsNavRow(
                title = "Arama kartı",
                icon = MerkezIcons.CallCard,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CALLS) },
            )
            SettingsNavRow(
                title = "Bildirim engelleyici",
                icon = MerkezIcons.Bell,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.FILTER) },
            )
            SettingsNavRow(
                title = "Kenar hareketleri",
                icon = MerkezIcons.EdgeSwipe,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.GESTURES) },
            )
            SettingsNavRow(
                title = "Fare imleci",
                icon = MerkezIcons.Cursor,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CURSOR) },
            )
            SettingsNavRow(
                title = "Yüzen buton",
                icon = MerkezIcons.FloatingButton,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.SHORTCUTS) },
            )
            SettingsNavRow(
                title = "Sesli yazma",
                icon = MerkezIcons.Mic,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.VOICE) },
            )
            SettingsNavRow(
                title = "Pano",
                icon = MerkezIcons.Clipboard,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CLIPBOARD) },
            )
            SettingsNavRow(
                title = "WhatsApp özellikleri",
                icon = MerkezIcons.Translate,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.WA_CEVIRMEN) },
            )
            SettingsNavRow(
                title = "Son uygulamalar",
                icon = MerkezIcons.Cards,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.RECENTS) },
            )
            SettingsNavRow(
                title = "Önceki uygulama",
                icon = MerkezIcons.Swap,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.APP_SWITCH) },
            )
            SettingsNavRow(
                title = "Başlatıcı",
                icon = MerkezIcons.Apps,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.LAUNCHER) },
            )
            SettingsNavRow(
                title = "Ekrana sor",
                icon = MerkezIcons.Question,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.SCREEN_ASK) },
            )
            SettingsNavRow(
                title = "Ekran ajanı",
                icon = MerkezIcons.Agent,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.AGENT) },
            )
            SettingsSwitchRow(
                title = "Reklam engelleyici",
                icon = MerkezIcons.Shield,
                iconTone = IconTone.Primary,
                checked = reklamAcik || reklamOzelDns,
                onCheckedChange = { on ->
                    val dns = com.ahmety.uygulama.feature.gestures.AdBlockDns
                    val ozel = dns.privateDnsHost(context)
                    val ayarAc = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        Unit
                    }
                    when {
                        // Telefonun Özel DNS'ine adres yazılıyken VPN çalışmıyor, Android uyarı veriyor.
                        // Uygulama o ayarı değiştiremiyor; kullanıcı "Otomatik"e alınca anahtar çalışıyor.
                        ozel != null && dns.privateDnsIsAdGuard(context) ->
                            snackbar.show(
                                if (on) "Özel DNS'te AdGuard zaten açık" else "Kapatmak için Özel DNS'i Otomatik yap",
                                actionLabel = "Ayarlar",
                                onAction = ayarAc,
                            )
                        ozel != null && on ->
                            snackbar.show("Önce telefonun Özel DNS'ini Otomatik yap", actionLabel = "Ayarlar", onAction = ayarAc)
                        !on -> {
                            dns.stop(context)
                            reklamAcik = false
                        }
                        else -> {
                            // Telefon ilk seferde bağlantı isteğine izin soruyor; sonra doğrudan açılıyor.
                            val consent = dns.consentIntent(context)
                            if (consent == null) {
                                dns.start(context)
                                reklamAcik = true
                            } else {
                                runCatching { vpnConsent.launch(consent) }
                            }
                        }
                    }
                },
            )
            SettingsSwitchRow(
                title = "Takvim barı",
                icon = MerkezIcons.Calendar,
                iconTone = IconTone.Primary,
                checked = takvimAcik,
                onCheckedChange = ::setTakvim,
            )
        }

        settingsGroup(key = "ikincil") {
            SettingsNavRow(
                title = "Görünüm",
                icon = MerkezIcons.Eye,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.APPEARANCE) },
            )
            SettingsNavRow(
                title = "Anahtarlar",
                icon = MerkezIcons.Key,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.AI_KEYS) },
            )
            if (attention.missingPermissions == 0) {
                SettingsNavRow(
                    title = "İzinler",
                    icon = MerkezIcons.Shield,
                    iconTone = IconTone.Neutral,
                    onClick = { onNavigate(Route.PERMISSIONS) },
                )
            }
            SettingsNavRow(
                title = "Eşitleme",
                icon = MerkezIcons.Sync,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.SYNC) },
            )
        }

        settingsGroup(key = "gelismis", title = "Diğer") {
            SettingsNavRow(
                title = "Sorun giderme",
                icon = MerkezIcons.Wrench,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.TROUBLESHOOT) },
            )
        }
    }
}

/**
 * Sağ üstteki sürüm çipi: simge ve küçük sürüm numarası. Yeni sürüm varsa
 * vurgu renginde "Yeni" yazıyor; dokununca güncelleme penceresi açılıyor.
 */
@Composable
private fun VersionChip(version: String, hasUpdate: Boolean, checking: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (hasUpdate) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (hasUpdate) colors.onPrimaryContainer else colors.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                if (checking) MerkezIcons.Refresh else MerkezIcons.Download,
                contentDescription = "Güncelleme",
                modifier = Modifier.size(16.dp),
            )
            val label = when {
                hasUpdate -> "Yeni"
                version.isNotBlank() -> version
                else -> null
            }
            if (label != null) Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

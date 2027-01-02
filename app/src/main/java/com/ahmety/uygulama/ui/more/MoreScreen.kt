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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.feature.gestures.Features
import com.ahmety.uygulama.core.designsystem.IconTone
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink.Route
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsNavSwitchRow
import com.ahmety.uygulama.ui.gestures.rememberCallFilterToggle
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLineSpec
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.takvim.TakvimBildirimi
import com.ahmety.uygulama.ui.permissions.hasPermission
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
    val reklam = rememberAdBlockToggle(snackbar)
    val (aramaEngel, setAramaEngel) = rememberCallFilterToggle(snackbar)

    // Anahtarlar özelliklerin kendi ayarından okunuyor: sayfasında değiştirilip dönülünce tazelenir.
    var tick by remember { mutableIntStateOf(0) }
    val states = remember(tick) { Features.entries.associateWith { it.isOn(context) } }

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
                tick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun isOn(feature: Features): Boolean = states.getValue(feature)

    fun set(feature: Features, on: Boolean) {
        feature.set(context, on)
        tick++
        attention = readMoreAttention(context)
        // Bildirim erişimi verilmeden engelleyici çalışmıyor; anahtar boşuna geri dönmesin, sayfası açılsın.
        if (on && !feature.isOn(context)) onNavigate(Route.FILTER)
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

    // Hizmet de izin listesinde sayılıyor ve kendi satırı var; başka eksik yoksa aynı
    // konu iki satır olmasın. Yazan sayı hep toplam: İzinler sayfasındakiyle aynı.
    val missing = attention.missingPermissions
    val otherMissing = missing - (if (attention.serviceOff) 1 else 0)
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
                if (otherMissing > 0) {
                    add(
                        StatusLineSpec(
                            "$missing izin eksik",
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

        settingsGroup(key = "hareketler", title = "Hareketler") {
            SettingsNavSwitchRow(
                title = "Kenar hareketleri",
                checked = isOn(Features.EDGES),
                onCheckedChange = { set(Features.EDGES, it) },
                icon = MerkezIcons.EdgeSwipe,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.GESTURES) },
            )
            SettingsNavSwitchRow(
                title = "Fare imleci",
                checked = isOn(Features.CURSOR),
                onCheckedChange = { set(Features.CURSOR, it) },
                icon = MerkezIcons.Cursor,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CURSOR) },
            )
            SettingsNavSwitchRow(
                title = "Yüzen buton",
                checked = isOn(Features.BUTTON),
                onCheckedChange = { set(Features.BUTTON, it) },
                icon = MerkezIcons.FloatingButton,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.SHORTCUTS) },
            )
            SettingsNavSwitchRow(
                title = "Önceki uygulama",
                checked = isOn(Features.LAST_APP),
                onCheckedChange = { set(Features.LAST_APP, it) },
                icon = MerkezIcons.Swap,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.APP_SWITCH) },
            )
            SettingsNavSwitchRow(
                title = "Son uygulamalar",
                checked = isOn(Features.RECENTS),
                onCheckedChange = { set(Features.RECENTS, it) },
                icon = MerkezIcons.Cards,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.RECENTS) },
            )
        }

        settingsGroup(key = "yapay_zeka", title = "Yapay zekâ") {
            SettingsNavSwitchRow(
                title = "Ekran ajanı",
                checked = isOn(Features.AGENT),
                onCheckedChange = { set(Features.AGENT, it) },
                icon = MerkezIcons.Agent,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.AGENT) },
            )
            SettingsNavSwitchRow(
                title = "Ekrana sor",
                checked = isOn(Features.ASK),
                onCheckedChange = { set(Features.ASK, it) },
                icon = MerkezIcons.Question,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.SCREEN_ASK) },
            )
            SettingsNavRow(
                title = "Doğa",
                icon = MerkezIcons.Leaf,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.NATURE) },
            )
            SettingsNavSwitchRow(
                title = "Sesli yazma",
                checked = isOn(Features.VOICE),
                onCheckedChange = { set(Features.VOICE, it) },
                icon = MerkezIcons.Mic,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.VOICE) },
            )
            SettingsNavSwitchRow(
                title = "WhatsApp özellikleri",
                checked = isOn(Features.WHATSAPP),
                onCheckedChange = { set(Features.WHATSAPP, it) },
                icon = MerkezIcons.Translate,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.WA_CEVIRMEN) },
            )
            SettingsNavRow(
                title = "Anahtarlar",
                icon = MerkezIcons.Key,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.AI_KEYS) },
            )
        }

        settingsGroup(key = "telefon", title = "Telefon") {
            SettingsNavSwitchRow(
                title = "Arama kartları",
                checked = isOn(Features.CALLS),
                onCheckedChange = { set(Features.CALLS, it) },
                icon = MerkezIcons.CallCard,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CALLS) },
            )
            SettingsNavSwitchRow(
                title = "Arama engelleyici",
                icon = MerkezIcons.PhoneOff,
                iconTone = IconTone.Primary,
                checked = aramaEngel,
                onCheckedChange = setAramaEngel,
                onClick = { onNavigate(Route.CALL_FILTER) },
            )
            SettingsNavSwitchRow(
                title = "Bildirim engelleyici",
                checked = isOn(Features.NOTIFICATIONS),
                onCheckedChange = { set(Features.NOTIFICATIONS, it) },
                icon = MerkezIcons.Bell,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.FILTER) },
            )
            // Aç/kapat ve ayrıntılar kendi sayfasında (kullanıcı 2026-12-18: "basınca içeri girsin").
            SettingsNavSwitchRow(
                title = "Reklam engelleyici",
                icon = MerkezIcons.Shield,
                iconTone = IconTone.Primary,
                checked = reklam.checked,
                onCheckedChange = reklam.toggle,
                onClick = { onNavigate(Route.ADBLOCK) },
            )
            SettingsNavSwitchRow(
                title = "Pano",
                checked = isOn(Features.CLIPBOARD),
                onCheckedChange = { set(Features.CLIPBOARD, it) },
                icon = MerkezIcons.Clipboard,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CLIPBOARD) },
            )
            // Yüzen butonun panelindeki takvim barından ayrı: bu, bildirimdeki takvim.
            SettingsSwitchRow(
                title = "Takvim bildirimi",
                icon = MerkezIcons.Calendar,
                iconTone = IconTone.Primary,
                checked = takvimAcik,
                onCheckedChange = ::setTakvim,
            )
        }

        settingsGroup(key = "uygulama", title = "Uygulama") {
            SettingsNavRow(
                title = "Görünüm",
                icon = MerkezIcons.Eye,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.APPEARANCE) },
            )
            SettingsNavSwitchRow(
                title = "Başlatıcı",
                checked = isOn(Features.LAUNCHER),
                onCheckedChange = { set(Features.LAUNCHER, it) },
                icon = MerkezIcons.Apps,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.LAUNCHER) },
            )
            SettingsNavRow(
                title = "Eşitleme",
                icon = MerkezIcons.Sync,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.SYNC) },
            )
            SettingsNavRow(
                title = "İzinler",
                icon = MerkezIcons.Shield,
                iconTone = if (missing > 0) IconTone.Warning else IconTone.Neutral,
                value = if (missing > 0) "$missing eksik" else null,
                status = if (missing > 0) StatusTone.Warning else null,
                onClick = { onNavigate(Route.PERMISSIONS) },
            )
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

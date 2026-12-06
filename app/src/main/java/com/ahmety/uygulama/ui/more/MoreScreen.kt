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

/**
 * Diğer sekmesinin dikkat isteyen durumları.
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
 * Diğer sayfası: araçlar, ayarlar ve sorun giderme.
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

    MerkezScreen(title = "Diğer", modifier = modifier) {
        item(key = "durum") {
            val lines = buildList {
                if (available != null) {
                    add(StatusLineSpec("Yeni sürüm var: ${available.versionName}", StatusTone.Neutral, "Güncelle", onOpenUpdate))
                }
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
            when {
                lines.isEmpty() -> StatusCard(
                    title = "Her şey yolunda",
                    tone = StatusTone.Ok,
                    summary = if (version.isNotBlank()) "Sürüm $version" else null,
                )
                // Tek konu varsa başlık o konunun kendisi, eylemi kartın düğmesi.
                lines.size == 1 -> {
                    val only = lines.first()
                    StatusCard(
                        title = only.text,
                        tone = if (only.tone == StatusTone.Neutral) StatusTone.Neutral else StatusTone.Warning,
                        actionLabel = only.actionLabel,
                        onAction = only.onAction,
                    )
                }
                else -> StatusCard(
                    title = "${lines.size} konu dikkat istiyor",
                    tone = if (lines.any { it.tone != StatusTone.Neutral }) StatusTone.Warning else StatusTone.Neutral,
                    lines = lines,
                )
            }
        }

        settingsGroup(key = "gunluk", title = "Günlük") {
            SettingsNavRow(
                title = "Alışkanlıklar",
                summary = "Günlük işaretle, seriyi koru",
                icon = MerkezIcons.Flame,
                iconTone = IconTone.Daily,
                onClick = { onNavigate(Route.HABITS) },
            )
            SettingsSwitchRow(
                title = "Takvim bildirimi",
                summary = "Bildirim çubuğunda ay takvimi",
                icon = MerkezIcons.Calendar,
                iconTone = IconTone.Daily,
                checked = takvimAcik,
                onCheckedChange = ::setTakvim,
            )
        }

        settingsGroup(key = "telefon", title = "Telefon") {
            SettingsNavRow(
                title = "Aramalar",
                summary = "Görüşme sonu kartı, Cevapla ve Reddet",
                icon = MerkezIcons.Phone,
                iconTone = IconTone.Phone,
                onClick = { onNavigate(Route.CALLS) },
            )
            SettingsNavRow(
                title = "Bildirim süzgeci",
                summary = "İstemediğin bildirimleri gizle",
                icon = MerkezIcons.Bell,
                iconTone = IconTone.Phone,
                onClick = { onNavigate(Route.FILTER) },
            )
        }

        settingsGroup(
            key = "kenar",
            title = "Kenar ve imleç",
            // Hizmet kapalıyken bu araçların hiçbiri çalışmıyor; sayfalarına
            // girip neden çalışmadığını aramak gerekmesin.
            footer = if (attention.serviceOff) "Hizmet kapalı; bu araçlar çalışmaz. Durum kartından aç." else null,
        ) {
            SettingsNavRow(
                title = "Kenar hareketleri",
                summary = "Ekran kenarından kaydırma kısayolları",
                icon = MerkezIcons.EdgeSwipe,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.GESTURES) },
            )
            SettingsNavRow(
                title = "Tek elle imleç",
                summary = "Dipteki tutamaktan ekranı yönet",
                icon = MerkezIcons.Cursor,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CURSOR) },
            )
            SettingsNavRow(
                title = "Kısayol çubuğu",
                summary = "Tutamağa iki kez dokununca açılır",
                icon = MerkezIcons.Apps,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.SHORTCUTS) },
            )
            SettingsNavRow(
                title = "Uygulama geçişi",
                summary = "Son uygulamalar paneli, önceki uygulama",
                icon = MerkezIcons.Swap,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.APP_SWITCH) },
            )
            SettingsNavRow(
                title = "Sesli yazma",
                summary = "Klavyenin üstünde mikrofon",
                icon = MerkezIcons.Mic,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.VOICE) },
            )
            SettingsNavRow(
                title = "Pano",
                summary = "Geçmiş, sabitlenenler ve hazır metinler",
                icon = MerkezIcons.Copy,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.CLIPBOARD) },
            )
        }

        settingsGroup(key = "yapay_zeka", title = "Yapay zekâ") {
            SettingsNavRow(
                title = "Anahtarlar ve modeller",
                summary = "Sözlük, ekrana sor, sesli yazma",
                icon = MerkezIcons.Key,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.AI_KEYS) },
            )
            SettingsNavRow(
                title = "Ekran ajanı",
                summary = "Görevler, bankalar, harcama",
                icon = MerkezIcons.Agent,
                iconTone = IconTone.Primary,
                onClick = { onNavigate(Route.AGENT) },
            )
        }

        settingsGroup(key = "uygulama", title = "Uygulama") {
            SettingsNavRow(
                title = "İzinler",
                summary = "Hangi izin ne işe yarıyor",
                icon = MerkezIcons.Shield,
                iconTone = IconTone.Neutral,
                value = if (attention.missingPermissions > 0) "${attention.missingPermissions} eksik" else "Tamam",
                status = if (attention.missingPermissions > 0) StatusTone.Warning else null,
                onClick = { onNavigate(Route.PERMISSIONS) },
            )
            SettingsNavRow(
                title = "Eşitleme",
                summary = "Telefonlar arasında kitap ve kelime",
                icon = MerkezIcons.Sync,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.SYNC) },
            )
            SettingsNavRow(
                title = "Güncelleme",
                // İnternet yokken de "güncel" demiş olmamak için yalnız
                // denetim sonucu kesinse söylüyoruz; açılış denetimi ağ
                // hatasını yeni sürüm yokmuş gibi döndürüyor.
                summary = when {
                    available != null -> "Yeni sürüm hazır"
                    updateState.checking -> "Denetleniyor…"
                    else -> "Yeni sürümü denetle"
                },
                icon = MerkezIcons.Download,
                iconTone = IconTone.Neutral,
                value = if (version.isNotBlank()) "Sürüm $version" else null,
                badge = if (available != null) "Yeni" else null,
                onClick = onOpenUpdate,
            )
        }

        settingsGroup(key = "gelismis", title = "Gelişmiş") {
            SettingsNavRow(
                title = "Sorun giderme",
                summary = "Çökme kaydı, kapanma geçmişi, ADB",
                icon = MerkezIcons.Wrench,
                iconTone = IconTone.Neutral,
                onClick = { onNavigate(Route.TROUBLESHOOT) },
            )
        }
    }
}

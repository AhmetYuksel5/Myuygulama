package com.ahmety.uygulama.ui.permissions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.InfoButton
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTonalButton
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.merkezColors
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.AccessibilityGuard

/**
 * İzinleri tek tek isteyen sayfa. Satırda yalnız ad ve düğme var, gerekçe
 * ⓘ'de; izinler onları isteyen özelliğe göre gruplu ve eksik olan grubun
 * en üstünde.
 */
@Composable
fun PermissionsScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar()

    // Özel izinler Ayarlar ekranında verildiği için, uygulamaya dönüldüğünde
    // durumları yeniden hesaplamamız gerekiyor.
    var refreshKey by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshKey++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        refreshKey++
        // Kalıcı rette Android pencere açmadan "hayır" diyor ve düğme hiçbir şey
        // yapmıyormuş gibi duruyordu; izin artık yalnız ayarlardan verilebiliyor.
        val activity = context.findActivity()
        val closed = result.any { (permission, granted) ->
            !granted && activity?.shouldShowRequestPermissionRationale(permission) == false
        }
        if (closed) {
            snackbar.show("İzin kapalı", actionLabel = "Ayarlar", onAction = { context.openAppDetails() })
        }
    }

    val specs = remember { permissionSpecs(includeDeveloper = true) }
    val statuses = remember(refreshKey) { specs.associate { it.id to it.isGranted(context) } }
    // Bilgisayardan verilen izin sayıya girmez: telefondan verilemeyen bir
    // şey için "eksik" demek kartı hiç sönmeyen bir uyarıya çevirirdi.
    val missingCount = specs.count { it.group != PermissionGroups.DEVELOPER && statuses[it.id] != true }

    // Gruplar sabit sırada; grup içinde eksikler önce. Sıra yalnız sayfaya
    // dönüşte (ON_RESUME) değişir, parmağın altında kaymaz.
    val grouped = remember(statuses) {
        PermissionGroups.ORDER.mapNotNull { group ->
            val items = specs.filter { it.group == group }
                .sortedWith(compareBy({ statuses[it.id] == true }, { it.sort }))
            if (items.isEmpty()) null else group to items
        }
    }

    var guarded by remember { mutableStateOf(AccessibilityGuard.isGuarded(context)) }
    val canRestore = remember(refreshKey) { AccessibilityGuard.canRestore(context) }
    val restoredCount = remember(refreshKey) { AccessibilityGuard.restoredCount(context) }

    fun request(spec: PermissionSpec) {
        when (spec.kind) {
            PermissionKind.RUNTIME -> runtimeLauncher.launch(spec.manifestPermissions.toTypedArray())
            PermissionKind.SPECIAL -> context.openSettings(spec)
        }
    }

    MerkezScreen(title = "İzinler", onBack = onBack, modifier = modifier) {
        item(key = "durum") {
            if (missingCount == 0) {
                StatusCard(title = "Bütün izinler verildi", tone = StatusTone.Ok)
            } else {
                StatusCard(
                    title = "$missingCount izin eksik",
                    tone = StatusTone.Warning,
                )
            }
        }

        grouped.forEach { (group, items) ->
            settingsGroup(key = group, title = group) {
                items.forEach { spec ->
                    val granted = statuses[spec.id] == true
                    PermissionRow(
                        spec = spec,
                        granted = granted,
                        icon = iconFor(spec.id),
                        onRequest = { request(spec) },
                        onOpenTroubleshoot = {
                            MerkezDeepLink.open(context, MerkezDeepLink.Route.TROUBLESHOOT)
                        },
                    )
                    // Xiaomi bu iki ayarı uygulamanın açmasına izin vermiyor;
                    // erişilebilirlik hizmeti ekranları açıp düğmelere basıyor.
                    if (spec.id == "miui_autostart") {
                        com.ahmety.uygulama.core.designsystem.SettingsButtonRow(
                            actions = listOf(
                                com.ahmety.uygulama.core.designsystem.RowAction(
                                    label = "Xiaomi ayarlarını yap",
                                    onClick = {
                                        if (!com.ahmety.uygulama.feature.gestures.MiuiSetup.start(context)) {
                                            snackbar.show("Önce Kenar ve imleç hizmetini aç")
                                        }
                                    },
                                ),
                            ),
                            modifier = Modifier
                                .settingsRow()
                                .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
                        )
                    }
                    // Bekçi ayarı hizmetin hemen altında: hizmet kapanırsa ne
                    // olacağı, hizmetin kendisiyle aynı yerde okunsun.
                    if (spec.id == "quick_cursor") {
                        SettingsSwitchRow(
                            title = "Kapanırsa uyar ve yeniden açmayı dene",
                            checked = guarded,
                            onCheckedChange = {
                                guarded = it
                                AccessibilityGuard.setGuarded(context, it)
                            },
                            summary = if (canRestore) {
                                "${MerkezFormat.count(restoredCount, "kez")} yeniden açıldı"
                            } else {
                                null
                            },
                            info = InfoSpec(
                                title = "Kapanırsa ne olur?",
                                text = if (canRestore) {
                                    "Geri açma izni verilmiş: hizmet kapanırsa kendiliğinden yeniden açılır. " +
                                        "Hizmeti bilerek kapatmak istersen önce bu anahtarı kapat."
                                } else {
                                    "Hizmet kapanırsa bir bildirim çıkar; dokununca ayar açılır. Kendiliğinden " +
                                        "yeniden açılması için bilgisayardan bir kez izin vermek gerekir. " +
                                        "Komut Araçlar › Sorun giderme'de."
                                },
                            ),
                            dependent = true,
                        )
                    }
                }
            }
        }
    }
}

/** Her izne kendi simgesi: aynı simge iki yerde iki anlama gelmesin. */
private fun iconFor(id: String): ImageVector = when (id) {
    "notifications" -> MerkezIcons.Bell
    "battery" -> MerkezIcons.Settings
    "auto_revoke" -> MerkezIcons.Lock
    "quick_cursor" -> MerkezIcons.EdgeSwipe
    "usage_access" -> MerkezIcons.Recents
    "microphone" -> MerkezIcons.Mic
    "calls" -> MerkezIcons.Phone
    "answer_calls" -> MerkezIcons.CallEnd
    "notification_access" -> MerkezIcons.Filter
    "calendar" -> MerkezIcons.Calendar
    "exact_alarm" -> MerkezIcons.Clock
    "all_files" -> MerkezIcons.Folder
    "install_packages" -> MerkezIcons.Download
    "write_secure_settings" -> MerkezIcons.Wrench
    else -> MerkezIcons.Shield
}

/**
 * Özel iznin sistem sayfasını açar. Bazı üreticiler o ayar ekranını
 * kaldırıyor ya da başka uygulamaların açmasını yasaklıyor; o durumda
 * uygulama ayarlarına düşüyoruz.
 */
private fun Context.openSettings(spec: PermissionSpec) {
    val intent = spec.settingsIntent?.invoke(this) ?: return
    try {
        startActivity(intent)
    } catch (_: Exception) {
        openAppDetails()
    }
}

private fun Context.openAppDetails() {
    runCatching {
        startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null),
            ),
        )
    }
}

/**
 * Bilgi düğmesinin dokunma alanı 48 dp kalıyor, satırda yalnız simgesi kadar yer
 * tutuyor: 360 dp'lik telefonda başlık onun yüzünden ikinci satıra kayıyordu.
 */
private fun Modifier.iconSlot(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val side = (MerkezSizes.iconSmall + MerkezSpacing.xs).roundToPx()
    layout(side, side) { p.place((side - p.width) / 2, (side - p.height) / 2) }
}

/**
 * İzin satırı. Kitin satırları sağda tek denetim (anahtar, ok) taşıyor;
 * burada ise eksikken düğme, verilmişken durum gerekiyor. Anatomi kitle
 * aynı tutuldu ve [settingsRow] ile grubun çizgi düzenine tanıtıldı.
 */
@Composable
private fun PermissionRow(
    spec: PermissionSpec,
    granted: Boolean,
    icon: ImageVector,
    onRequest: () -> Unit,
    onOpenTroubleshoot: () -> Unit,
) {
    val context = LocalContext.current
    val grantable = spec.kind == PermissionKind.RUNTIME || spec.settingsIntent != null
    // Verilmiş özel izin de dokununca sistem sayfasını açar: geri almak ya da
    // kontrol etmek isteyen oraya buradan gitsin. Verilmiş çalışma zamanı
    // izninin açılacak sayfası yok; satır o zaman yalnız durum gösterir.
    val onClick: (() -> Unit)? = when {
        !grantable -> onOpenTroubleshoot
        !granted -> onRequest
        spec.kind == PermissionKind.SPECIAL -> { { context.openSettings(spec) } }
        else -> null
    }
    val state = when {
        granted -> "Verildi"
        else -> "Verilmedi"
    }
    Row(
        modifier = Modifier
            .settingsRow(hasIcon = true)
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .semantics { stateDescription = state }
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(end = MerkezSpacing.md)
                .size(MerkezSizes.icon),
        )
        Text(
            text = spec.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        InfoButton(InfoSpec(spec.title, spec.rationale), Modifier.iconSlot())
        when {
            granted -> GrantedBadge()
            grantable -> MerkezTonalButton(
                onClick = onRequest,
                contentPadding = PaddingValues(horizontal = MerkezSpacing.sm),
            ) {
                Text(
                    if (spec.kind == PermissionKind.RUNTIME) "İzin ver" else "Aç",
                    maxLines = 1,
                )
            }
            // Telefondan verilemeyen izin: düğme yerine durum ve yolun
            // devam ettiğini gösteren ok.
            else -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
            ) {
                Text(
                    "Verilmedi",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Icon(
                    MerkezIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(MerkezSizes.progressInline),
                )
            }
        }
    }
}

/** Verilmiş durum: renk tek işaret olmasın diye simge ve söz birlikte. */
@Composable
private fun GrantedBadge() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
    ) {
        Icon(
            MerkezIcons.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.merkezColors.success,
            modifier = Modifier.size(MerkezSizes.progressInline),
        )
        Text(
            "Verildi",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

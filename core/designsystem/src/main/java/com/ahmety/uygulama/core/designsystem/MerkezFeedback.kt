@file:OptIn(ExperimentalMaterial3Api::class)

package com.ahmety.uygulama.core.designsystem

import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Ekranların kısa geri bildirim kanalı.
 *
 * Compose ekranlarında Toast kullanılmıyor: Toast geri alma düğmesi
 * taşıyamıyor ve alt çubuğun üstüne değil ekranın ortasına düşüyor. Bütün
 * ekranlar tek bir SnackbarHost'a (dış Scaffold) bu arayüzle yazıyor.
 */
interface MerkezSnackbar {
    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null, long: Boolean = false)

    /**
     * 'Geri al' eylemli bildirim.
     *
     * [onExpire] bildirim eylemsiz kapanınca çağrılır. Silme kalıbı için:
     * öğe hemen gizlenir, [onUndo] geri getirir, [onExpire] kesin siler.
     * Arka arkaya ikinci bir bildirim gelirse ilki kapanmış sayılır.
     */
    fun showUndo(message: String, onUndo: () -> Unit, onExpire: (() -> Unit)? = null)
}

/** Dış Scaffold'un sağladığı bildirim kanalı; sağlanmamışsa null. */
val LocalMerkezSnackbar: ProvidableCompositionLocal<MerkezSnackbar?> = staticCompositionLocalOf { null }

/**
 * Ekrandan bildirim kanalını alır.
 *
 * Kanal sağlanmamışsa (önizleme, tek başına açılan bir etkinlik) Toast
 * yedeği döner: mesaj yine görünür, yalnız eylem düğmesi olmaz. Geri alma
 * sunulamadığı için [MerkezSnackbar.showUndo] yedekte hemen kesinleşir.
 */
@Composable
fun rememberMerkezSnackbar(): MerkezSnackbar {
    LocalMerkezSnackbar.current?.let { return it }
    val context = LocalContext.current.applicationContext
    return remember(context) {
        object : MerkezSnackbar {
            override fun show(message: String, actionLabel: String?, onAction: (() -> Unit)?, long: Boolean) {
                Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            }

            override fun showUndo(message: String, onUndo: () -> Unit, onExpire: (() -> Unit)?) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                onExpire?.invoke()
            }
        }
    }
}

/**
 * Bir SnackbarHostState'i [MerkezSnackbar]'a çevirir; dış Scaffold bunu
 * [LocalMerkezSnackbar] ile sağlar.
 *
 * Yeni mesaj eskisini kapatır: kuyruk birikirse kullanıcı çoktan geçtiği
 * bir işin bildirimini saniyeler sonra görüyordu.
 */
@Composable
fun rememberHostSnackbar(host: SnackbarHostState): MerkezSnackbar {
    val scope = rememberCoroutineScope()
    return remember(host, scope) {
        object : MerkezSnackbar {
            override fun show(message: String, actionLabel: String?, onAction: (() -> Unit)?, long: Boolean) {
                host.currentSnackbarData?.dismiss()
                scope.launch {
                    val result = host.showSnackbar(
                        message = message,
                        actionLabel = actionLabel,
                        withDismissAction = false,
                        duration = when {
                            long || actionLabel != null -> SnackbarDuration.Long
                            else -> SnackbarDuration.Short
                        },
                    )
                    if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
                }
            }

            override fun showUndo(message: String, onUndo: () -> Unit, onExpire: (() -> Unit)?) {
                host.currentSnackbarData?.dismiss()
                scope.launch {
                    // Long ≈ 10 sn: silinen şeyi fark edip geri almaya yetecek
                    // kadar uzun, ekranı kapatacak kadar değil.
                    var undone = false
                    try {
                        undone = host.showSnackbar(
                            message = message,
                            actionLabel = "Geri al",
                            duration = SnackbarDuration.Long,
                        ) == SnackbarResult.ActionPerformed
                    } finally {
                        // Bekleme iptal edilse de (ekran döndü, uygulamadan
                        // çıkıldı) silme kesinleşmeli: yoksa silinen görev ya da
                        // yazı sessizce geri geliyordu. Geri alma yalnız düğmeyle.
                        if (undone) onUndo() else onExpire?.invoke()
                    }
                }
            }
        }
    }
}

/** Uygulamanın tek bildirim yüzeyi: koyu zemin, küçük köşe, çivit eylem. */
@Composable
fun MerkezSnackbarHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState = host, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = MaterialTheme.shapes.small,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
            actionContentColor = MaterialTheme.colorScheme.inversePrimary,
        )
    }
}

/**
 * Alt pencere içinden pencereyi kaydırarak kapatıp ardından bir iş
 * çalıştırmak için. Dokununca anında kaybolan pencere, kapanma hareketini
 * yarıda kesip sıçrıyor gibi görünüyordu.
 */
private val LocalSheetClose = staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

/**
 * [MerkezSheet] içinde: `close { iş() }` pencereyi aşağı kaydırıp kapatır,
 * sonra işi çalıştırır. Pencere dışında çağrılırsa iş hemen çalışır.
 */
@Composable
fun rememberCloseSheet(): (after: () -> Unit) -> Unit =
    LocalSheetClose.current ?: remember { { after: () -> Unit -> after() } }

/**
 * Uygulamanın bütün alt pencereleri.
 *
 * Klavye boşluğunu ayrıca eklemiyoruz: alt pencerenin varsayılan iç
 * boşluğu (safeDrawing) klavyeyi zaten içeriyor, ikinci kez eklenince alan
 * klavyenin bir boy üstünde asılı kalıyordu.
 *
 * @param lightScrim okuyucunun Görünüm penceresi için: sayfa perdenin
 *  arkasında görünmeli ki yapılan değişiklik canlı izlenebilsin.
 * @param edgeToEdge true ise içerik kenara kadar uzanır (satır listeleri
 *  dalgayı tam genişlikte göstersin diye); false ise 20 kenar boşluğu alır.
 * @param scrollable içerik kendi kendine kayar. İçine LazyColumn konacaksa
 *  false verilmeli, yoksa iç içe sonsuz yükseklik hatası çıkar.
 */
@Composable
fun MerkezSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    skipPartiallyExpanded: Boolean = true,
    lightScrim: Boolean = false,
    edgeToEdge: Boolean = false,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val close: (() -> Unit) -> Unit = remember(state, scope) {
        // Kapanma hareketi sürerken gelen ikinci dokunuş işi bir kez daha yapıyordu
        // (aynı alışkanlık iki kez ekleniyordu).
        var closing = false
        { after ->
            if (!closing) {
                closing = true
                scope.launch { state.hide() }.invokeOnCompletion {
                    closing = false
                    dismiss()
                    after()
                }
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = state,
        // Açıkta sayfa rengi: içindeki gruplar kart olarak ayrılsın (kart rengiyle aynıyken
        // çerçevesiz akımlarda hepsi tek yüzeyde eriyordu). Koyuda pencere bir ton açık
        // kalıyor, yoksa arkadaki sayfadan ayrılmıyor; gruplar orada bir ton daha açılıyor.
        containerColor = if (isDarkScheme()) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.background,
        scrimColor = if (lightScrim) Color.Black.copy(alpha = 0.1f) else BottomSheetDefaults.ScrimColor,
    ) {
        CompositionLocalProvider(LocalSheetClose provides close, LocalOnSheet provides true) {
            Column(Modifier.fillMaxWidth()) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(horizontal = MerkezSpacing.gutter),
                    )
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = MerkezSpacing.gutter)
                            .padding(top = MerkezSpacing.xxs),
                    )
                }
                if (title != null || subtitle != null) Spacer(Modifier.height(MerkezSpacing.sm))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { if (scrollable) it.verticalScroll(rememberScrollState()) else it }
                        .let { if (edgeToEdge) it else it.padding(horizontal = MerkezSpacing.gutter) }
                        .padding(bottom = MerkezSpacing.lg),
                    verticalArrangement = if (edgeToEdge) Arrangement.Top else Arrangement.spacedBy(MerkezSpacing.sm),
                    content = content,
                )
            }
        }
    }
}

/**
 * Uygulamanın ortadaki penceresi. Hazır pencere, Canlı renk ağırlığında vurgu rengiyle
 * boyanmış bir zeminde açılıyordu; kart zeminiyle aynı olunca pencere uygulamanın
 * parçası gibi duruyor.
 */
@Composable
fun MerkezAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) = AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = confirmButton,
    modifier = modifier,
    dismissButton = dismissButton,
    icon = icon,
    title = title,
    text = text,
    shape = MaterialTheme.shapes.extraLarge,
    containerColor = if (isDarkScheme()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
)

/**
 * Onay penceresi. Başlık bir soru olmalı ('124 kelime silinsin mi?').
 *
 * Onaylayınca yalnız [onConfirm] çağrılır; pencereyi kapatmak çağıranın
 * işi. Böylece onay sonrası başka bir pencere açmak isteyen ekran kendi
 * sırasını kurabiliyor.
 */
@Composable
fun MerkezConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    destructive: Boolean = false,
    dismissLabel: String = "Vazgeç",
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        icon = if (destructive) {
            { Icon(MerkezIcons.Warning, contentDescription = null, tint = colors.error) }
        } else {
            null
        },
        title = { Text(title) },
        text = if (text != null || content != null) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                    if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium)
                    content?.invoke(this)
                }
            }
        } else {
            null
        },
        confirmButton = {
            MerkezTextButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = colors.error) else ButtonDefaults.textButtonColors(),
            ) { Text(confirmLabel) }
        },
        dismissButton = { MerkezTextButton(onClick = onDismiss) { Text(dismissLabel) } },
    )
}

/** Kısa bilgi penceresi: tek düğme, yalnız kapatır. */
@Composable
fun MerkezInfoDialog(title: String, text: String, onDismiss: () -> Unit, closeLabel: String = "Kapat") {
    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { MerkezTextButton(onClick = onDismiss) { Text(closeLabel) } },
    )
}

data class SheetAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val supporting: String? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
)

data class SheetSection(val title: String? = null, val actions: List<SheetAction>)

/**
 * Beş ve üstü eylem ya da yıkıcı bir eylem içeren menü.
 *
 * Yıkıcı eylemler hangi bölümde verilirse verilsin en sona, ayrı bir
 * bölüme alınır: parmağın alışkanlıkla dokunduğu yere 'Sil' düşmesin.
 */
@Composable
fun MerkezActionSheet(
    onDismiss: () -> Unit,
    sections: List<SheetSection>,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
) {
    val ordered = remember(sections) {
        val safe = sections
            .map { it.copy(actions = it.actions.filterNot(SheetAction::destructive)) }
            .filter { it.actions.isNotEmpty() }
        val danger = sections.flatMap { s -> s.actions.filter(SheetAction::destructive) }
        if (danger.isEmpty()) safe else safe + SheetSection(actions = danger)
    }
    MerkezSheet(onDismiss = onDismiss, modifier = modifier, title = title, subtitle = subtitle, edgeToEdge = true) {
        val close = rememberCloseSheet()
        ordered.forEachIndexed { index, section ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = MerkezSpacing.xs),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            if (section.title != null) SectionHeader(section.title, Modifier.padding(start = MerkezSpacing.xxs))
            section.actions.forEach { action ->
                val tint = when {
                    action.destructive -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (action.supporting != null) MerkezSizes.rowTwoLine else MerkezSizes.rowOneLine)
                        .clickable(enabled = action.enabled, role = Role.Button) { close(action.onClick) }
                        .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs)
                        .let { if (action.enabled) it else it.alphaDisabled() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
                ) {
                    Icon(
                        action.icon,
                        contentDescription = null,
                        tint = if (action.destructive) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(MerkezSizes.icon),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(action.label, style = MaterialTheme.typography.bodyLarge, color = tint)
                        if (action.supporting != null) {
                            Text(
                                action.supporting,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Akışın altta yapışık ana eylemi: başparmak bölgesinde, kaydırmadan
 * bağımsız. [MerkezScreen]'in bottomBar yuvasına konur.
 */
@Composable
fun MerkezBottomActionBar(
    primaryLabel: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabled: Boolean = true,
    busy: Boolean = false,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    status: (@Composable () -> Unit)? = null,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier.padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                status?.invoke()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                ) {
                    if (secondaryLabel != null && onSecondary != null) {
                        MerkezOutlinedButton(onClick = onSecondary, modifier = Modifier.height(MerkezSizes.touch)) {
                            Text(secondaryLabel)
                        }
                    }
                    MerkezButton(
                        onClick = onPrimary,
                        enabled = primaryEnabled && !busy,
                        modifier = Modifier
                            .weight(1f)
                            .height(MerkezSizes.rowOneLine),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(MerkezSizes.iconSmall),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(MerkezSpacing.xs))
                        }
                        Text(primaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/**
 * Sistemde animasyonlar kapalı mı (Geliştirici seçenekleri ya da
 * erişilebilirlik). Kapalıysa kit hareketsiz geçer; baş dönmesi yaşayan
 * biri için kayan çubuklar rahatsız edici.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

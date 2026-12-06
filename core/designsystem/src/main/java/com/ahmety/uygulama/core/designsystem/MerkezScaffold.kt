package com.ahmety.uygulama.core.designsystem

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Varsayılan "FAB yok" değeri. Lambda karşılaştırması ile FAB verilip
 * verilmediği anlaşılıyor; verildiyse liste sonuna FAB'ın altında kalmasın
 * diye daha çok boşluk bırakılıyor.
 */
private val NoFab: @Composable () -> Unit = {}
private val NoBar: @Composable () -> Unit = {}

/** FAB'ın altında son satır görünür kalsın diye kaydırma sonu boşluğu. */
private val FabClearance = 96.dp

/**
 * Okuyucular dışındaki her ekranın çerçevesi.
 *
 * Eskiden başlık kaydırılan sütunun içindeydi ve iç Scaffold durum çubuğu
 * boşluğunu ikinci kez ekliyordu; alt sayfalarda başlığın üstünde boş bir
 * şerit kalıyordu. Burada pencere boşluğunu yalnız dış Scaffold veriyor,
 * başlık kaydırmanın dışında duruyor ve içerik altından geçince renkleniyor.
 */
@Composable
fun MerkezScreen(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = NoFab,
    bottomBar: @Composable () -> Unit = NoBar,
    listState: LazyListState = rememberLazyListState(),
    gutter: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            MerkezTopBar(
                title = title,
                onBack = onBack,
                actions = actions,
                subtitle = subtitle,
                onTitleClick = onTitleClick,
                elevated = listState.canScrollBackward,
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        val side = if (gutter) MerkezSpacing.gutter else 0.dp
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .consumeWindowInsets(inner)
                .imePadding(),
            contentPadding = PaddingValues(
                start = side,
                end = side,
                top = MerkezSpacing.xs,
                bottom = if (floatingActionButton !== NoFab) FabClearance else MerkezSpacing.xl,
            ),
            content = content,
        )
    }
}

/**
 * [MerkezScreen]'in sütunlu ikizi: tembel liste gerektirmeyen, kısa ve
 * karışık içerikli sayfalar için. [scrollable] = false ise sütun kaymaz
 * (içine kendi kaydırmalı alanını koyan sayfalar).
 */
@Composable
fun MerkezScreenColumn(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = NoFab,
    bottomBar: @Composable () -> Unit = NoBar,
    scrollable: Boolean = true,
    gutter: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Scaffold(
        modifier = modifier,
        topBar = {
            MerkezTopBar(
                title = title,
                onBack = onBack,
                actions = actions,
                subtitle = subtitle,
                onTitleClick = onTitleClick,
                elevated = scrollable && scroll.canScrollBackward,
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        val side = if (gutter) MerkezSpacing.gutter else 0.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .consumeWindowInsets(inner)
                .imePadding()
                .let { if (scrollable) it.verticalScroll(scroll) else it }
                .padding(
                    start = side,
                    end = side,
                    top = MerkezSpacing.xs,
                    bottom = if (floatingActionButton !== NoFab) FabClearance else MerkezSpacing.xl,
                ),
            content = content,
        )
    }
}

/**
 * Ekranların ortak başlığı.
 *
 * TopAppBar değil, düz bir satır: TopAppBar kendi durum çubuğu boşluğunu
 * ekliyor ve dış Scaffold da eklediği için boşluk ikileniyordu. Geri oku
 * 20'lik glifle sayfa kenarı çizgisine hizalı; alt sayfa başlığı
 * (headlineSmall) sekme kökü başlığından (headlineMedium) bir boy küçük ki
 * nerede olduğun ilk bakışta anlaşılsın.
 *
 * @param onTitleClick başlığı bir seçiciye çevirir (örneğin deste seçimi):
 *  başlık ve aşağı ok tek bir dokunma alanı olur.
 * @param elevated içerik başlığın altından geçiyor; zemin bir ton koyulaşır
 *  ve alt çizgi görünür.
 */
@Composable
fun MerkezTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    subtitle: String? = null,
    onTitleClick: (() -> Unit)? = null,
    elevated: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (elevated) colors.surfaceContainer else colors.background,
        animationSpec = tween(150),
        label = "topBarBg",
    )
    val line by animateColorAsState(
        targetValue = if (elevated) colors.outlineVariant else colors.outlineVariant.copy(alpha = 0f),
        animationSpec = tween(150),
        label = "topBarLine",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bg)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            .height(if (subtitle != null) MerkezSizes.rowTwoLine else MerkezSizes.topBar)
            .padding(start = if (onBack != null) MerkezSpacing.xs else MerkezSpacing.gutter, end = MerkezSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(MerkezIcons.Back, contentDescription = "Geri", modifier = Modifier.size(MerkezSizes.iconSmall))
            }
            Spacer(Modifier.width(MerkezSpacing.xxs))
        }
        val titleStyle = if (onBack != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium
        Column(
            modifier = Modifier
                .weight(1f)
                .let {
                    if (onTitleClick != null) {
                        it.clickable(role = Role.Button, onClickLabel = "değiştir", onClick = onTitleClick)
                    } else {
                        it
                    }
                },
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = titleStyle,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .semantics { heading() },
                )
                if (onTitleClick != null) {
                    Spacer(Modifier.width(MerkezSpacing.xxs))
                    Icon(
                        MerkezIcons.ChevronDown,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(MerkezSizes.iconSmall),
                    )
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * Bir listenin boş hâli.
 *
 * Bunlar uygulamanın en çok görülen anları: destesini bitirdiğin an, henüz
 * hiçbir şey kaydetmediğin an. Bir çizim, iki satır, tek dolu düğme; ikinci
 * yol varsa (örneğin altyazı aramak) yanında çerçeveli ikinci düğme.
 */
@Composable
fun MerkezEmptyState(
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    glyph: @Composable (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.xl, vertical = MerkezSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
    ) {
        if (glyph != null) {
            Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                glyph()
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        // Açıklama isteğe bağlı: genel kural gereği yeni ekranlarda konmuyor.
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction, modifier = Modifier.padding(top = MerkezSpacing.xs)) {
                Text(actionLabel)
            }
        }
        if (secondaryLabel != null && onSecondary != null) {
            OutlinedButton(onClick = onSecondary) { Text(secondaryLabel) }
        }
    }
}

/** Sayfa yüklenirken: ortada tek gösterge, isteğe bağlı bir satır. */
@Composable
fun LoadingState(modifier: Modifier = Modifier, text: String? = null) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = MerkezSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(MerkezSizes.progressScreen))
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Satır içi ilerleme. 24'lük yer her zaman ayrılıyor: gösterge gelip
 * gidince altındaki düğmeler zıplamasın.
 */
@Composable
fun InlineProgress(text: String, modifier: Modifier = Modifier, progress: Float? = null) {
    Row(
        modifier = modifier.heightIn(min = MerkezSizes.icon),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        if (progress == null) {
            CircularProgressIndicator(modifier = Modifier.size(MerkezSizes.progressInline), strokeWidth = 2.dp)
        } else {
            CircularProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.size(MerkezSizes.progressInline),
                strokeWidth = 2.dp,
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (progress != null) {
            Text(
                MerkezFormat.percent((progress.coerceIn(0f, 1f) * 100).toInt()),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Hata: ne olduğu insan diliyle, ham ayrıntı yalnız 'Ayrıntı' açılınca.
 * Ham istisna metni ilk bakışta görünürse kullanıcı ne yapacağını değil
 * yalnız korkuyu okuyordu.
 *
 * @param inline kart içi satır hâli (sayfa ortası yerine).
 */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    inline: Boolean = false,
) {
    var showDetail by rememberSaveable { mutableStateOf(false) }
    val error = MaterialTheme.colorScheme.error
    if (inline) {
        Column(modifier.fillMaxWidth().padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
                Icon(MerkezIcons.Warning, contentDescription = null, tint = error, modifier = Modifier.size(MerkezSizes.iconSmall))
                Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (detail != null) {
                    TextButton(onClick = { showDetail = !showDetail }) { Text(if (showDetail) "Gizle" else "Ayrıntı") }
                }
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) { Text(actionLabel) }
                }
            }
            if (showDetail && detail != null) CopyableText(detail, label = "Ayrıntı")
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = MerkezSpacing.xl, vertical = MerkezSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
        ) {
            Icon(MerkezIcons.Warning, contentDescription = null, tint = error, modifier = Modifier.size(MerkezSizes.progressScreen))
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                Button(onClick = onAction) { Text(actionLabel) }
            }
            if (detail != null) {
                TextButton(onClick = { showDetail = !showDetail }) { Text(if (showDetail) "Ayrıntıyı gizle" else "Ayrıntı") }
                if (showDetail) CopyableText(detail, label = "Ayrıntı")
            }
        }
    }
}

/** Kart ya da grup içindeki kısa boş durum: tek satır ve isteğe bağlı eylem. */
@Composable
fun InlineEmpty(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * Kopyalanabilir kayıt (çökme raporu, adb komutu, ajan günlüğü).
 *
 * Eş aralıklı yazı: komutlarda boşluk ve tırnak tek tek sayılıyor. Uzunsa
 * [maxLines] satırda kesilir, 'Tümünü göster' açar; kopyalama her zaman
 * metnin tamamını alır.
 *
 * 'Kopyalandı' bildirimi yalnız Android 12 ve altında: 13 ve üstünde sistem
 * kendi kopyalama balonunu gösteriyor, ikisi üst üste biniyordu.
 */
@Composable
fun CopyableText(text: String, modifier: Modifier = Modifier, label: String = "Kayıt", maxLines: Int = 12) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var overflows by remember(text) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
                .padding(MerkezSpacing.sm),
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = if (expanded) Int.MAX_VALUE else maxLines,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
            TextButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbar.show("Kopyalandı")
                },
                contentPadding = PaddingValues(horizontal = MerkezSpacing.xs),
            ) {
                Icon(MerkezIcons.Copy, contentDescription = null, modifier = Modifier.size(MerkezSizes.iconSmall))
                Spacer(Modifier.width(MerkezSpacing.xs))
                Text("Kopyala")
            }
            if (overflows || expanded) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Kısalt" else "Tümünü göster")
                }
            }
        }
    }
}

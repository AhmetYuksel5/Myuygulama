package com.ahmety.uygulama.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat

/** Gece ve Mürekkep koyu temalar; çubuklar ve pencereler buna göre kurulur. */
private val ReaderTheme.isDark: Boolean
    get() = this == ReaderTheme.NIGHT || this == ReaderTheme.INK

/**
 * Okuma temasından türetilmiş renk şeması.
 *
 * Okuyucunun çubukları ve pencereleri uygulamanın temasıyla açılınca
 * gece sayfasının üstünde bembeyaz bir şerit beliriyordu. Burada her şey
 * sayfanın renginden türüyor: kapsayıcılar sayfanın bir iki ton koyusu
 * (açık temada) ya da açığı (koyu temada). Vurgu rengi uygulamanınki: eskiden
 * okuyucuda sabit bir çivit vardı ve her temada başka bir uygulamaya geçilmiş
 * gibi duruyordu.
 *
 * @param base temanın aydınlığı tutuyorsa rollerin geri kalanı buradan
 *  alınır; tutmuyorsa (açık uygulama + Gece sayfası) aynı görünümün öbür
 *  aydınlığı kuruluyor.
 */
fun readerColorScheme(theme: ReaderTheme, base: ColorScheme): ColorScheme {
    val dark = theme.isDark
    val baseIsDark = base.background.luminanceApprox() < 0.5f
    val b = if (dark == baseIsDark) {
        base
    } else {
        val tone = if (dark) SurfaceTone.DARK else SurfaceTone.LIGHT
        buildColorScheme(ThemeStore.config.value.copy(tone = tone), systemDark = dark)
    }
    val page = theme.background
    val text = theme.text
    // Sayfa beyaz değil krem: orada da okunur kalsın.
    val accent = if (dark) b.primary else readableAccent(b.primary, page)
    // Açık sayfada kapsayıcılar sayfanın koyusu, koyu sayfada açığı.
    val shade: (Float) -> Color = if (dark) {
        { f -> Color.White.copy(alpha = f).compositeOver(page) }
    } else {
        { f -> Color.Black.copy(alpha = f).compositeOver(page) }
    }
    val levels = if (dark) listOf(0.02f, 0.04f, 0.07f, 0.10f, 0.13f) else listOf(0.0f, 0.03f, 0.05f, 0.07f, 0.09f)
    return b.copy(
        primary = accent,
        background = page,
        onBackground = text,
        surface = page,
        onSurface = text,
        surfaceVariant = shade(levels[3]),
        onSurfaceVariant = lerp(text, page, 0.25f),
        surfaceContainerLowest = page,
        surfaceContainerLow = shade(levels[1]),
        surfaceContainer = shade(levels[2]),
        surfaceContainerHigh = shade(levels[3]),
        surfaceContainerHighest = shade(levels[4]),
        surfaceBright = shade(levels[1]),
        surfaceDim = page,
        outlineVariant = lerp(text, page, 0.8f),
        outline = lerp(text, page, 0.55f),
        error = Color(if (dark) MerkezTokens.Dark.error else MerkezTokens.Light.error),
        onError = Color(if (dark) MerkezTokens.Dark.onError else MerkezTokens.Light.onError),
    )
}

/** Compose'un luminance'ı ile aynı amaç; burada yalnız açık/koyu ayrımı gerekiyor. */
private fun Color.luminanceApprox(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Okuyucuyu okuma temasına giydirir.
 *
 * Durum çubuğunun arkası sayfa rengiyle doldurulur ve simgeleri temaya
 * göre açık/koyu yapılır; çıkışta eski hâline döner, yoksa okuyucudan
 * dönülen sayfada simgeler görünmez kalıyordu. Alt gezinti çubuğu
 * boşluğunu içerik kendisi alır ([ReaderBottomBar] bunu yapıyor): sayfa
 * metni çubuğun arkasına kadar uzanabilsin diye.
 */
@Composable
fun ReaderThemeProvider(theme: ReaderTheme, content: @Composable () -> Unit) {
    val scheme = readerColorScheme(theme, MaterialTheme.colorScheme)
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(theme, view) {
            val window = view.context.findActivity()?.window
            val controller = window?.let { WindowInsetsControllerCompat(it, view) }
            val oldStatus = controller?.isAppearanceLightStatusBars
            val oldNav = controller?.isAppearanceLightNavigationBars
            controller?.isAppearanceLightStatusBars = !theme.isDark
            controller?.isAppearanceLightNavigationBars = !theme.isDark
            onDispose {
                if (controller != null) {
                    oldStatus?.let { controller.isAppearanceLightStatusBars = it }
                    oldNav?.let { controller.isAppearanceLightNavigationBars = it }
                }
            }
        }
    }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        Column(
            Modifier
                .fillMaxSize()
                .background(scheme.background),
        ) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(scheme.background),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

/**
 * Okuyucunun üst ve alt çubuğu, sayfanın üstünde birlikte açılıp kapanır.
 * Çubuklar sayfanın üstüne biner, metni itmez: açılıp kapanırken satırlar
 * yer değiştirirse okunan yer kaybolurdu.
 */
@Composable
fun ReaderChrome(
    visible: Boolean,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    Box(modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = if (reduced) EnterTransition.None else slideInVertically(tween(200)) { -it } + fadeIn(tween(200)),
            exit = if (reduced) ExitTransition.None else slideOutVertically(tween(200)) { -it } + fadeOut(tween(200)),
        ) { top() }
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = if (reduced) EnterTransition.None else slideInVertically(tween(200)) { it } + fadeIn(tween(200)),
            exit = if (reduced) ExitTransition.None else slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
        ) { bottom() }
    }
}

/** Okuyucunun üst çubuğu: geri, başlık, en çok iki eylem. */
@Composable
fun ReaderTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(
        // Dolu zemin: saydamken sayfanın yazısı başlığın arkasından görünüyordu.
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MerkezSizes.rowOneLine)
                .padding(start = MerkezSpacing.xxs, end = MerkezSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MerkezIconButton(onClick = onBack, tip = "Geri") {
                Icon(MerkezIcons.Back, contentDescription = "Geri", modifier = Modifier.size(MerkezSizes.iconSmall))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
    }
}

/**
 * Okuyucunun alt çubuğu: ince ilerleme çizgisi, konum, eylemler.
 * Gezinti çubuğu boşluğunu kendisi alır; zemini o boşluğun arkasına da
 * uzanır ki altta sayfadan kopuk bir şerit kalmasın.
 */
@Composable
fun ReaderBottomBar(
    progress: Float,
    positionText: String,
    modifier: Modifier = Modifier,
    onPositionClick: (() -> Unit)? = null,
    startActions: @Composable RowScope.() -> Unit = {},
    endActions: @Composable RowScope.() -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MerkezSizes.readerBar)
                    .padding(horizontal = MerkezSpacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                startActions()
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        positionText,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        // Büyük yazıda sayfa numarası üç noktaya dönmesin.
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .let { if (onPositionClick != null) it.clickable(role = Role.Button, onClick = onPositionClick) else it }
                            .padding(horizontal = MerkezSpacing.sm, vertical = MerkezSpacing.sm),
                    )
                }
                endActions()
            }
        }
    }
}

/**
 * Okuyucu çubuğunun etiketli düğmesi. Etiket hep görünür: okuyucu
 * simgeleri (Görünüm, İçindekiler) tek başına tanınmıyordu.
 *
 * @param checked null değilse aç/kapa düğmesi; açıkken simge vurgu renginde bir hapın
 *  içinde.
 */
@Composable
fun ReaderBarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
) {
    val c = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            // En az bu kadar: büyük yazıda "İçindekiler" sabit kutuda kesiliyordu.
            .widthIn(min = 64.dp)
            .heightIn(min = MerkezSizes.rowOneLine)
            .clip(MaterialTheme.shapes.small)
            .let {
                if (checked != null) {
                    it
                        .toggleable(value = checked, role = Role.Switch) { onClick() }
                        .semantics { stateDescription = if (checked) "Açık" else "Kapalı" }
                } else {
                    it.clickable(role = Role.Button, onClick = onClick)
                }
            }
            .padding(start = 2.dp, end = 2.dp, top = MerkezSpacing.xxs),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = MerkezSizes.touch, height = 28.dp)
                .clip(CircleShape)
                .let { if (checked == true) it.background(c.secondaryContainer) else it },
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (checked == true) c.onSecondaryContainer else c.onSurface,
                modifier = Modifier.size(MerkezSizes.icon),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

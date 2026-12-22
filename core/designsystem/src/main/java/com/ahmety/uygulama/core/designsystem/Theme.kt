package com.ahmety.uygulama.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.model.HighlightColor

/**
 * Uygulamanın görsel kimliği: "mürekkep ve kâğıt".
 *
 * Gündüz zemini ılık bir kâğıt (`#FBF9F5`), gece zemini serin bir mürekkep
 * (`#101216`). Önceki açık zemin lavanta tonundaydı — Material şablonunun
 * dokunulmamış hâlinin en belirgin işareti oydu.
 *
 * Ana renk çivit mor kalıyor ama daha derin ve doygun. Zorunlu bir seçim:
 * mavi "bilmediğim kelime", kırmızı "ifade", sarı ve yeşil de işaretleme
 * renkleri — mor, hiçbir anlamla çakışmayan tek renk.
 *
 * Android 12+ cihazlarda duvar kâğıdı rengi devralınabiliyor ama varsayılan
 * kendi paletimiz; "köhne" görünümün bir sebebi de her cihazda farklı,
 * çoğunda soluk çıkan dinamik renklerdi.
 */
public val MerkezLightColors: ColorScheme = lightColorScheme(
    primary = Color(MerkezTokens.Light.primary),
    onPrimary = Color(MerkezTokens.Light.onPrimary),
    primaryContainer = Color(MerkezTokens.Light.primaryContainer),
    onPrimaryContainer = Color(MerkezTokens.Light.onPrimaryContainer),
    secondary = Color(MerkezTokens.Light.secondary),
    onSecondary = Color(MerkezTokens.Light.onSecondary),
    secondaryContainer = Color(MerkezTokens.Light.secondaryContainer),
    onSecondaryContainer = Color(MerkezTokens.Light.onSecondaryContainer),
    tertiary = Color(MerkezTokens.Light.tertiary),
    onTertiary = Color(MerkezTokens.Light.onTertiary),
    tertiaryContainer = Color(MerkezTokens.Light.tertiaryContainer),
    onTertiaryContainer = Color(MerkezTokens.Light.onTertiaryContainer),
    background = Color(MerkezTokens.Light.background),
    onBackground = Color(MerkezTokens.Light.onBackground),
    surface = Color(MerkezTokens.Light.surface),
    onSurface = Color(MerkezTokens.Light.onSurface),
    surfaceVariant = Color(MerkezTokens.Light.surfaceVariant),
    onSurfaceVariant = Color(MerkezTokens.Light.onSurfaceVariant),
    surfaceContainerLowest = Color(MerkezTokens.Light.surfaceContainerLowest),
    surfaceContainerLow = Color(MerkezTokens.Light.surfaceContainerLow),
    surfaceContainer = Color(MerkezTokens.Light.surfaceContainer),
    surfaceContainerHigh = Color(MerkezTokens.Light.surfaceContainerHigh),
    surfaceContainerHighest = Color(MerkezTokens.Light.surfaceContainerHighest),
    surfaceDim = Color(MerkezTokens.Light.surfaceDim),
    surfaceBright = Color(MerkezTokens.Light.surfaceBright),
    outline = Color(MerkezTokens.Light.outline),
    outlineVariant = Color(MerkezTokens.Light.outlineVariant),
    error = Color(MerkezTokens.Light.error),
    onError = Color(MerkezTokens.Light.onError),
    errorContainer = Color(MerkezTokens.Light.errorContainer),
    onErrorContainer = Color(MerkezTokens.Light.onErrorContainer),
    inversePrimary = Color(MerkezTokens.Light.inversePrimary),
    inverseSurface = Color(MerkezTokens.Light.inverseSurface),
    inverseOnSurface = Color(MerkezTokens.Light.inverseOnSurface),
    // Material'ın yükseklikle birlikte yüzeye kattığı mor tonu kapatıyoruz:
    // her yükselen yüzeyi sessizce moraltıyor ve "şablon Material" görüntüsünün
    // ana sebebi bu. Derinlik surfaceContainer katmanlarından geliyor.
    surfaceTint = Color.Transparent,
)

/** Koyu şema; Glance widget'ı da bunu okuduğu için public. */
public val MerkezDarkColors: ColorScheme = darkColorScheme(
    primary = Color(MerkezTokens.Dark.primary),
    onPrimary = Color(MerkezTokens.Dark.onPrimary),
    primaryContainer = Color(MerkezTokens.Dark.primaryContainer),
    onPrimaryContainer = Color(MerkezTokens.Dark.onPrimaryContainer),
    secondary = Color(MerkezTokens.Dark.secondary),
    onSecondary = Color(MerkezTokens.Dark.onSecondary),
    secondaryContainer = Color(MerkezTokens.Dark.secondaryContainer),
    onSecondaryContainer = Color(MerkezTokens.Dark.onSecondaryContainer),
    tertiary = Color(MerkezTokens.Dark.tertiary),
    onTertiary = Color(MerkezTokens.Dark.onTertiary),
    tertiaryContainer = Color(MerkezTokens.Dark.tertiaryContainer),
    onTertiaryContainer = Color(MerkezTokens.Dark.onTertiaryContainer),
    background = Color(MerkezTokens.Dark.background),
    onBackground = Color(MerkezTokens.Dark.onBackground),
    surface = Color(MerkezTokens.Dark.surface),
    onSurface = Color(MerkezTokens.Dark.onSurface),
    surfaceVariant = Color(MerkezTokens.Dark.surfaceVariant),
    onSurfaceVariant = Color(MerkezTokens.Dark.onSurfaceVariant),
    surfaceContainerLowest = Color(MerkezTokens.Dark.surfaceContainerLowest),
    surfaceContainerLow = Color(MerkezTokens.Dark.surfaceContainerLow),
    surfaceContainer = Color(MerkezTokens.Dark.surfaceContainer),
    surfaceContainerHigh = Color(MerkezTokens.Dark.surfaceContainerHigh),
    surfaceContainerHighest = Color(MerkezTokens.Dark.surfaceContainerHighest),
    surfaceDim = Color(MerkezTokens.Dark.surfaceDim),
    surfaceBright = Color(MerkezTokens.Dark.surfaceBright),
    outline = Color(MerkezTokens.Dark.outline),
    outlineVariant = Color(MerkezTokens.Dark.outlineVariant),
    error = Color(MerkezTokens.Dark.error),
    onError = Color(MerkezTokens.Dark.onError),
    errorContainer = Color(MerkezTokens.Dark.errorContainer),
    onErrorContainer = Color(MerkezTokens.Dark.onErrorContainer),
    inversePrimary = Color(MerkezTokens.Dark.inversePrimary),
    inverseSurface = Color(MerkezTokens.Dark.inverseSurface),
    inverseOnSurface = Color(MerkezTokens.Dark.inverseOnSurface),
    surfaceTint = Color.Transparent,
)

/**
 * Arayüz yazı tipi: Manrope.
 *
 * Yarı yuvarlak geometrik bir grotesk — başlık boyunda karakteri var, sistem
 * yazı tipinin görünmezliği yok. Dosyalar Türkçe harfler (Ğ İ ı Ş Ç Ö Ü),
 * tırnaklar ve ₺ için budandı: üç kalınlık ~147 KB.
 */
private val Manrope = FontFamily(
    Font(R.font.manrope_400, FontWeight.Normal),
    Font(R.font.manrope_600, FontWeight.SemiBold),
    Font(R.font.manrope_800, FontWeight.ExtraBold),
)

/**
 * Okuma yazı tipi: Literata.
 *
 * Google'ın Play Books için yaptırdığı ekran serifi; x-yüksekliği geniş,
 * 16-20 punto arasında sağlam duruyor. Kitap ve makale gövdesi, kelime
 * kartının yüzü bununla diziliyor — bir okuma uygulamasının kitaba
 * benzemesi en çok buradan geliyor.
 */
private val Literata = FontFamily(
    Font(R.font.literata_400, FontWeight.Normal),
    Font(R.font.literata_600, FontWeight.SemiBold),
)

/** Ham yazı ailesi; yeni kodda stil için [MerkezReadingType] kullanılır. */
val MerkezSerif: FontFamily = Literata

/**
 * Okunan metnin yazı stilleri; tamamı Literata.
 *
 * Neden ayrı bir nesne: eskiden `bodyLarge` Literata'ydı ve Material onu
 * varsayılan metin, liste başlığı ve giriş alanı olarak da kullandığı için
 * ayar satırları serif, bölüm başlıkları sans çıkıyordu. Artık arayüz
 * baştan sona Manrope; serif yalnız okuma yüzeylerinin burayı adıyla
 * çağırdığı yerde görünüyor. Başka bir yerde Literata kullanılmaz.
 *
 * İtalik dosyası yok; sahte italik çirkin durduğu için alıntılar renk ve
 * sol çizgiyle ayrılıyor.
 */
object MerkezReadingType {

    /**
     * Kitap, film ve makale paragrafı. Satır yüksekliği punto ile birlikte
     * büyüsün diye çarpanla: 1,6 oranı ekranda kitap sayfasına en yakın
     * duran aralık.
     */
    fun body(fontSize: TextUnit = 17.sp): TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.Normal,
        fontSize = fontSize,
        lineHeight = fontSize * 1.6f,
    )

    /** Paragraf içinde vurgulanan satır; 600, çünkü Bold dosyası yok. */
    fun bodyStrong(fontSize: TextUnit = 17.sp): TextStyle =
        body(fontSize).copy(fontWeight = FontWeight.SemiBold)

    /** Makale başlığı. */
    val title: TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp,
    )

    /** Seçim kutusunda ve TextAction'da seçilen sözcük. */
    val headword: TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    )

    /**
     * Kelime kartının yüzü. Satır yüksekliği `em`: kart uzun kelimede
     * puntoyu küçültüyor ve sabit sp satır aralığı o zaman açılıp kalıyordu.
     * Otomatik boyutta `TextAutoSize.StepBased(18.sp, 40.sp)` ile kullanılır.
     */
    val cardWord: TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp,
        lineHeight = 1.2.em,
    )

    /** Kart tanımı, örnekleri ve kendi cevapların. */
    val cardBody: TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 26.sp,
    )

    /** Kitaptan alınan cümle. Rengi çağıran verir (onSurfaceVariant). */
    val quote: TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.sp,
    )

    /** İçindekiler satırı: bölüm adları kitabın kendi sesi, serif kalıyor. */
    val chapter: TextStyle = TextStyle(
        fontFamily = Literata,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    )
}

/**
 * Arayüz ölçeği; bütün roller Manrope.
 *
 * Kurallar: kesirli sp yok (14,5 gibi değerler cihazda yuvarlanıp satırdan
 * satıra farklı çıkıyordu); 20 sp üstünde negatif harf aralığı (grotesk
 * büyük boyda gevşek görünüyor); `FontWeight.Bold` yok, çünkü 700 dosyası
 * yok ve sistem onu 800'e yuvarlıyordu — başlıklar 800, etiketler 600.
 * `bodyLarge` Manrope: Material bunu satır başlığı ve giriş alanı için
 * kullanıyor, okuma metni ise [MerkezReadingType]'tan geliyor.
 */
private val MerkezTypography = Typography(
    displayLarge = ui(44, 48, FontWeight.ExtraBold, -1.2f),
    displayMedium = ui(36, 40, FontWeight.ExtraBold, -1.0f),
    displaySmall = ui(30, 36, FontWeight.ExtraBold, -0.8f),
    headlineLarge = ui(28, 34, FontWeight.ExtraBold, -0.6f),
    headlineMedium = ui(24, 30, FontWeight.ExtraBold, -0.4f),
    headlineSmall = ui(20, 26, FontWeight.ExtraBold, -0.3f),
    titleLarge = ui(18, 24, FontWeight.SemiBold, -0.1f),
    titleMedium = ui(16, 22, FontWeight.SemiBold, 0f),
    titleSmall = ui(14, 20, FontWeight.SemiBold, 0.1f),
    bodyLarge = ui(16, 24, FontWeight.Normal, 0f),
    bodyMedium = ui(14, 20, FontWeight.Normal, 0.1f),
    bodySmall = ui(12, 16, FontWeight.Normal, 0.2f),
    labelLarge = ui(14, 20, FontWeight.SemiBold, 0.1f),
    labelMedium = ui(12, 16, FontWeight.SemiBold, 0.3f),
    labelSmall = ui(11, 16, FontWeight.SemiBold, 0.4f),
)

private fun ui(size: Int, line: Int, weight: FontWeight, tracking: Float): TextStyle = TextStyle(
    fontFamily = Manrope,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp,
)

private val MerkezShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * Boşluk ölçüsü: 4, 8, 12, 16, 20, 28, 40, 64.
 *
 * Küçük adımlar dörder artıyor, büyükler açılıyor; göz küçük farkları
 * ölçüyle, büyükleri oranla algılıyor. Sayfa kenarı [gutter] = 20 —
 * Android'in 16'sı "varsayılan" diye okunuyor ve sayfadan sayfaya
 * 12/16/20/24 arasında gezinmesi menülerin dağınık görünmesinin
 * sebeplerinden biriydi. Kart içi dolgu 16 yatay / 12 dikey.
 *
 * İç içe yuvarlak köşelerde kural: içteki yarıçap = dıştaki − dolgu.
 * Yanlış olduğunda kimse sebebini söyleyemiyor ama göze batıyor.
 */
object MerkezSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 28.dp
    val xxl = 40.dp
    val huge = 64.dp

    /** Sayfa kenarı. Her ekran aynı değeri kullansın diye adı var. */
    val gutter = lg
}

/**
 * Sabit ölçüler. Boşluk olmayan her boyut buradan gelir; ekran kodunda
 * `48.dp` gibi çıplak değer, aynı şeyin bir yerde 44 bir yerde 48 olmasına
 * yol açıyordu.
 */
object MerkezSizes {
    /** En küçük dokunma hedefi; görünen şekil daha küçük olabilir. */
    val touch = 48.dp
    val rowOneLine = 56.dp
    val rowTwoLine = 72.dp
    val icon = 24.dp
    val iconSmall = 20.dp
    val iconCircle = 40.dp
    val swatch = 36.dp
    val thumb = 48.dp
    val progressInline = 16.dp
    val progressScreen = 32.dp
    val topBar = 64.dp
    val readerBar = 64.dp
}

/**
 * Material şemasında karşılığı olmayan anlamlar.
 *
 * Değerler [MerkezTokens]'tan geliyor; burası yalnız Compose rengine
 * çeviriyor ki ekranlar `MaterialTheme.merkezColors.success` diye okusun.
 * `streak` ayrı bir ad taşıyor (değeri `warning`): ileride seri rengi
 * değişirse ekranlara dokunmak gerekmesin.
 */
@Immutable
data class MerkezColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val penWord: Color,
    val penPhrase: Color,
    val decisionLearned: Color,
    val decisionStudied: Color,
    val decisionLater: Color,
    val decisionIgnored: Color,
    val streak: Color,
    val call: Color,
    val whatsapp: Color,
    val onFill: Color,
)

val MerkezLightExtendedColors: MerkezColors = with(MerkezTokens.ExtendedLight) {
    MerkezColors(
        success = Color(success),
        onSuccess = Color(onSuccess),
        successContainer = Color(successContainer),
        onSuccessContainer = Color(onSuccessContainer),
        warning = Color(warning),
        onWarning = Color(onWarning),
        warningContainer = Color(warningContainer),
        onWarningContainer = Color(onWarningContainer),
        penWord = Color(penWord),
        penPhrase = Color(penPhrase),
        decisionLearned = Color(decisionLearned),
        decisionStudied = Color(decisionStudied),
        decisionLater = Color(decisionLater),
        decisionIgnored = Color(decisionIgnored),
        streak = Color(streak),
        call = Color(call),
        whatsapp = Color(whatsapp),
        onFill = Color(onFill),
    )
}

val MerkezDarkExtendedColors: MerkezColors = with(MerkezTokens.ExtendedDark) {
    MerkezColors(
        success = Color(success),
        onSuccess = Color(onSuccess),
        successContainer = Color(successContainer),
        onSuccessContainer = Color(onSuccessContainer),
        warning = Color(warning),
        onWarning = Color(onWarning),
        warningContainer = Color(warningContainer),
        onWarningContainer = Color(onWarningContainer),
        penWord = Color(penWord),
        penPhrase = Color(penPhrase),
        decisionLearned = Color(decisionLearned),
        decisionStudied = Color(decisionStudied),
        decisionLater = Color(decisionLater),
        decisionIgnored = Color(decisionIgnored),
        streak = Color(streak),
        call = Color(call),
        whatsapp = Color(whatsapp),
        onFill = Color(onFill),
    )
}

/**
 * Tema dışında (önizleme, test) okunursa açık değerler döner; çökme yerine
 * makul bir görünüm daha iyi.
 */
val LocalMerkezColors = staticCompositionLocalOf { MerkezLightExtendedColors }

/** `MaterialTheme.colorScheme` ile aynı okunuş: `MaterialTheme.merkezColors`. */
val MaterialTheme.merkezColors: MerkezColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMerkezColors.current

/**
 * İşaretleme renklerinin Compose yüzü. Seçicideki nokta ile sayfadaki iz
 * aynı yerden gelsin diye okuyucu, PDF ve TextAction hep bunu kullanır.
 */
object MerkezHighlight {
    fun dot(c: HighlightColor): Color = Color(MerkezTokens.Highlight.dot(c))

    fun mark(c: HighlightColor, darkPage: Boolean): Color =
        Color(MerkezTokens.Highlight.mark(c, darkPage))

    /**
     * Seçicideki kısa ad. Renk tek başına anlam taşımasın diye her noktanın
     * yanında yazıyor. Mavi bir süre "Bilmediğim" diye yazıldı; kullanıcı
     * (2026-12-13) yalnız rengin adı olsun istedi.
     */
    fun shortLabel(c: HighlightColor): String = when (c) {
        HighlightColor.YELLOW -> "Sarı"
        HighlightColor.BLUE -> "Mavi"
        HighlightColor.GREEN -> "Yeşil"
        HighlightColor.RED -> "Kırmızı"
    }
}

/** Alışkanlık/etiket gibi öğelere atanabilen hazır renk paleti. */
object MerkezPalette {
    val accentColors: List<Color> = listOf(
        Color(0xFF5A5BD8), // çivit
        Color(0xFF00897B), // çam yeşili
        Color(0xFFE65100), // turuncu
        Color(0xFFC2185B), // fuşya
        Color(0xFF2E7D32), // yeşil
        Color(0xFF0277BD), // okyanus
        Color(0xFF8E24AA), // mor
        Color(0xFFF9A825), // hardal
        Color(0xFF6D4C41), // kahve
        Color(0xFF455A64), // arduvaz
    )

    /** Kayda kalıcı renk atamak için: aynı uuid her zaman aynı rengi alır. */
    fun colorFor(seed: String): Color =
        accentColors[(seed.hashCode() and Int.MAX_VALUE) % accentColors.size]
}

@Composable
fun MerkezTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** Duvar kâğıdından türeyen sistem renkleri; artık varsayılan olarak kapalı. */
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // İlk karede hazır: sonradan yüklenince uygulama bir an varsayılan temayla açılıp
    // seçilen temaya atlıyordu.
    remember(context) { ThemeStore.load(context) }
    val config by ThemeStore.config.collectAsState()
    val effectiveDark = config.tone.isDark(darkTheme)

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> buildColorScheme(config, darkTheme)
    }
    val extended = if (effectiveDark) MerkezDarkExtendedColors else MerkezLightExtendedColors
    val designStyle = remember(config.movement) { buildDesignStyle(config.movement) }
    val shapes = remember(config.movement) { buildShapes(config.movement) }
    val typography = remember(config.movement) { buildTypography(config.movement, MerkezTypography) }

    // Durum ve gezinme çubuğu simgeleri seçilen açık/koyu zeminle uyumlu kalsın.
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (context as? android.app.Activity)?.window ?: return@SideEffect
            val insets = androidx.core.view.WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !effectiveDark
            insets.isAppearanceLightNavigationBars = !effectiveDark
        }
    }

    // Kaydırma parmağı hemen izlesin (kullanıcı 2026-12-14: "milimetrik oynama bile
    // hissettirmeli, uygulama genelinde su gibi"): sistemin ~8 dp bekleme eşiği yarıya.
    val baseConfig = androidx.compose.ui.platform.LocalViewConfiguration.current
    val fluid = remember(baseConfig) { if (baseConfig is LowSlopConfig) baseConfig else LowSlopConfig(baseConfig, 0.5f) }
    CompositionLocalProvider(
        LocalMerkezColors provides extended,
        LocalDesignStyle provides designStyle,
        androidx.compose.ui.platform.LocalViewConfiguration provides fluid,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}

/**
 * Kaydırma eşiği küçültülmüş görünüm ayarı; geri kalan her şey sistemin.
 * [base] sistemin kendi ayarı: basılı tutma gibi titremeye duyarlı yerler
 * eski eşiğe onunla dönüyor.
 */
class LowSlopConfig(
    val base: androidx.compose.ui.platform.ViewConfiguration,
    factor: Float,
) : androidx.compose.ui.platform.ViewConfiguration by base {
    override val touchSlop: Float = base.touchSlop * factor
}

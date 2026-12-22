package com.ahmety.uygulama.core.designsystem

import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Parlaklık ve zemin tonu: sistem, açık, sıcak ara ton (kâğıt), koyu ve tam siyah. */
enum class SurfaceTone(val id: String, val label: String) {
    SYSTEM("system", "Sistem"),
    LIGHT("light", "Açık"),
    PAPER("paper", "Kâğıt"),
    DARK("dark", "Koyu"),
    OLED("oled", "Gece"),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT, PAPER -> false
        DARK, OLED -> true
    }

    companion object {
        fun fromId(id: String?): SurfaceTone = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/**
 * 11 tasarım akımı: şekiller, kenarlıklar, simge kutusu, tipografi ve
 * imza renkleriyle bütün uygulamanın karakterini değiştirir.
 */
enum class DesignMovement(
    val id: String,
    val label: String,
    val defaultAccent: Color,
    val secondaryAccent: Color,
    val tertiaryAccent: Color,
) {
    MINIMALISM("minimalism", "Minimalizm", Color(0xFFC96442), Color(0xFF52606D), Color(0xFF6B7280)),
    MATERIAL_YOU("material", "Material You", Color(0xFF4F6AF6), Color(0xFF2E8B57), Color(0xFFD97706)),
    BRUTALISM("brutalism", "Brütalizm", Color(0xFFE63946), Color(0xFFFFB703), Color(0xFF1D3557)),
    CUBISM("cubism", "Kübizm", Color(0xFFB55D32), Color(0xFF2A6F97), Color(0xFFC8963E)),
    BAUHAUS("bauhaus", "Bauhaus", Color(0xFFD62828), Color(0xFF1D4ED8), Color(0xFFE9B400)),
    ART_DECO("art_deco", "Art Deco", Color(0xFFC59B27), Color(0xFF1B6B5C), Color(0xFF3E4C7A)),
    SWISS("swiss", "İsviçre", Color(0xFFE10600), Color(0xFF111111), Color(0xFF555555)),
    WABI_SABI("zen", "Zen", Color(0xFF556B4E), Color(0xFF9C7A54), Color(0xFF6F7D85)),
    // Toprak tonları: kiremit, aşı boyası, adaçayı (kullanıcı 2026-12-08: "bohemian style ekle").
    // İkincil renk alt çubukta yazı rengi oluyor; açık hardal okunmuyordu, koyu tonu seçildi.
    BOHEMIAN("bohemian", "Bohem", Color(0xFFA2472F), Color(0xFF8E5F16), Color(0xFF52694A)),
    RETRO_NEON("retro", "Retro / Y2K", Color(0xFF9D4EDD), Color(0xFF00B4D8), Color(0xFFFF4D8D)),
    SOFT_GLASS("glass", "Soft Glass", Color(0xFF5B8DEF), Color(0xFF7B61FF), Color(0xFF38B2AC)),
    ;

    companion object {
        fun fromId(id: String?): DesignMovement = entries.firstOrNull { it.id == id } ?: MINIMALISM
    }
}

/** Vurgu rengi: akımın kendi rengi ya da elle seçilen renk. */
enum class AccentPreset(val id: String, val label: String, val color: Color?) {
    AUTO("auto", "Akım rengi", null),
    TERRACOTTA("terracotta", "Kiremit", Color(0xFFC96442)),
    COBALT("cobalt", "Kobalt", Color(0xFF2F6FD6)),
    EMERALD("emerald", "Zümrüt", Color(0xFF2E8B57)),
    AMETHYST("amethyst", "Mor", Color(0xFF7A5AC8)),
    CRIMSON("crimson", "Kızıl", Color(0xFFD62839)),
    AMBER("amber", "Kehribar", Color(0xFFC88A12)),
    TEAL("teal", "Turkuaz", Color(0xFF0E8A8A)),
    MONO("mono", "Monokrom", Color(0xFF374151)),
    ;

    companion object {
        fun fromId(id: String?): AccentPreset = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/** Renk ağırlığı: yüzeylerin vurgu renginden ne kadar ton alacağı. */
enum class ColorWeight(val id: String, val label: String, val surfaceTint: Float, val containerTint: Float) {
    SOFT("soft", "Sakin", 0.015f, 0.12f),
    BALANCED("balanced", "Dengeli", 0.045f, 0.20f),
    VIVID("vivid", "Canlı", 0.10f, 0.34f),
    ;

    companion object {
        fun fromId(id: String?): ColorWeight = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

@Immutable
data class ThemeConfig(
    val tone: SurfaceTone = SurfaceTone.SYSTEM,
    val movement: DesignMovement = DesignMovement.MINIMALISM,
    val accent: AccentPreset = AccentPreset.AUTO,
    val weight: ColorWeight = ColorWeight.BALANCED,
)

/**
 * Seçilen tasarım akımının şekil ve çerçeve karakteri.
 * [SettingsGroup], [IconCircle] gibi ortak bileşenler bunu okuyarak bütün
 * uygulamayı aynı akıma uyarlar.
 */
@Immutable
data class DesignStyle(
    val movement: DesignMovement = DesignMovement.MINIMALISM,
    val borderWidth: Dp = 0.dp,
    val iconShape: Shape = CircleShape,
    val iconBorderWidth: Dp = 0.dp,
    /**
     * Düğme ve seçici köşesi. Material düğmeleri her temada tam hap çiziyordu;
     * köşeli kartların (İsviçre, Brütalizm, Bauhaus) içinde başka bir
     * uygulamanın düğmesi gibi duruyordu.
     */
    val buttonShape: Shape = CircleShape,
)

val LocalDesignStyle = staticCompositionLocalOf { DesignStyle() }

/**
 * Görünüm tercihleri. Bellek içi akışla tutulur: kullanıcı ayar ekranında
 * bir seçeneğe dokunduğu anda bütün uygulama yeniden başlamadan dönüşür.
 */
object ThemeStore {

    private const val PREFS = "merkez_gorunum"
    private const val KEY_TONE = "ton"
    private const val KEY_MOVEMENT = "akim"
    private const val KEY_ACCENT = "vurgu"
    private const val KEY_WEIGHT = "agirlik"

    private val _config = MutableStateFlow(ThemeConfig())
    val config: StateFlow<ThemeConfig> = _config.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context): ThemeConfig {
        if (loaded) return _config.value
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val c = ThemeConfig(
            tone = SurfaceTone.fromId(p.getString(KEY_TONE, null)),
            movement = DesignMovement.fromId(p.getString(KEY_MOVEMENT, null)),
            accent = AccentPreset.fromId(p.getString(KEY_ACCENT, null)),
            weight = ColorWeight.fromId(p.getString(KEY_WEIGHT, null)),
        )
        _config.value = c
        loaded = true
        return c
    }

    fun update(context: Context, transform: (ThemeConfig) -> ThemeConfig) {
        val next = transform(load(context))
        _config.value = next
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TONE, next.tone.id)
            .putString(KEY_MOVEMENT, next.movement.id)
            .putString(KEY_ACCENT, next.accent.id)
            .putString(KEY_WEIGHT, next.weight.id)
            .apply()
    }
}

/**
 * Açık zeminde vurgu rengi yazı ve simge rengi de oluyor. Kehribar, altın ve turkuaz
 * gibi açık renkler sayfanın üstünde seçilmiyordu; 3:1'e varana kadar koyulaştırılıyor,
 * zaten yeten renkler olduğu gibi kalıyor.
 */
internal fun readableAccent(color: Color, page: Color): Color {
    val target = (page.luminance() + 0.05f) / 3f - 0.05f
    var result = color
    var step = 0
    while (step < 25 && result.luminance() > target) {
        step++
        result = lerp(color, Color.Black, step * 0.02f)
    }
    return result
}

/** Akım, zemin tonu, vurgu rengi ve renk ağırlığından Material 3 renk şeması kurar. */
internal fun buildColorScheme(config: ThemeConfig, systemDark: Boolean): ColorScheme {
    val dark = config.tone.isDark(systemDark)
    val mv = config.movement
    val rawAccent = config.accent.color ?: mv.defaultAccent
    val secondary = if (dark) lerp(mv.secondaryAccent, Color.White, 0.25f) else mv.secondaryAccent
    val tertiary = if (dark) lerp(mv.tertiaryAccent, Color.White, 0.25f) else mv.tertiaryAccent

    // Zemin renkleri: ton (Açık / Kâğıt / Koyu / Gece) + akımın kendi ruhu.
    val baseBg = when {
        config.tone == SurfaceTone.OLED -> Color(0xFF000000)
        dark -> when (mv) {
            DesignMovement.ART_DECO -> Color(0xFF0D1321)
            DesignMovement.RETRO_NEON -> Color(0xFF120D1D)
            DesignMovement.SOFT_GLASS -> Color(0xFF101622)
            DesignMovement.WABI_SABI -> Color(0xFF171614)
            DesignMovement.BOHEMIAN -> Color(0xFF1B1511)
            DesignMovement.BRUTALISM, DesignMovement.SWISS -> Color(0xFF0D0D0D)
            else -> Color(0xFF141517)
        }
        config.tone == SurfaceTone.PAPER -> Color(0xFFF3ECE0)
        else -> when (mv) {
            DesignMovement.WABI_SABI -> Color(0xFFF5F1E8)
            DesignMovement.BOHEMIAN -> Color(0xFFF5ECDF)
            DesignMovement.CUBISM -> Color(0xFFF6F1E9)
            DesignMovement.ART_DECO -> Color(0xFFF7F4EC)
            DesignMovement.SOFT_GLASS -> Color(0xFFF2F6FC)
            DesignMovement.BRUTALISM, DesignMovement.SWISS -> Color(0xFFFFFFFF)
            else -> Color(0xFFF8F7F4)
        }
    }

    val primary = if (config.accent == AccentPreset.MONO) {
        if (dark) Color(0xFFE5E7EB) else Color(0xFF1F2328)
    } else if (dark) {
        lerp(rawAccent, Color.White, 0.22f)
    } else {
        readableAccent(rawAccent, baseBg)
    }

    val tint = config.weight.surfaceTint
    val bg = if (config.tone == SurfaceTone.OLED || mv == DesignMovement.BRUTALISM || mv == DesignMovement.SWISS) {
        baseBg
    } else {
        lerp(baseBg, primary, tint)
    }

    val surfaceStep = if (dark) Color.White else Color.Black
    val cardBase = when {
        config.tone == SurfaceTone.OLED -> Color(0xFF111214)
        dark -> lerp(bg, Color.White, 0.06f)
        mv == DesignMovement.BRUTALISM || mv == DesignMovement.SWISS -> Color(0xFFF7F7F7)
        // Bohem kartlar kum rengi zemin üstünde sıcak krem; beyaz soğuk duruyordu.
        mv == DesignMovement.BOHEMIAN -> lerp(Color(0xFFFFF8EE), primary, tint * 0.5f)
        else -> lerp(Color.White, primary, tint * 0.5f)
    }
    val surfaceHigh = if (dark) lerp(cardBase, Color.White, 0.06f) else lerp(cardBase, primary, tint + 0.03f)
    val surfaceHighest = if (dark) lerp(cardBase, Color.White, 0.11f) else lerp(cardBase, surfaceStep, 0.07f)

    val onBg = if (dark) Color(0xFFF1F2F4) else Color(0xFF16181C)
    val onMuted = if (dark) Color(0xFFA2A8B2) else Color(0xFF5D6470)
    val outline = when (mv) {
        DesignMovement.BRUTALISM -> if (dark) Color(0xFFF1F2F4) else Color(0xFF111111)
        // İsviçre'nin çizgisi keskin ama ince olmalı: tam siyahken kapalı anahtarlar,
        // yazı alanları ve seçiciler sayfanın en koyu şeyi oluyordu.
        DesignMovement.SWISS -> if (dark) Color(0xFF7C828C) else Color(0xFF868C96)
        // Kapalı anahtarın ve yazı alanının çerçevesi zeminden ayrılmıyordu (1,7:1);
        // denetimlerin sınırı en az 3:1 olunca nereye dokunulacağı görünüyor.
        else -> if (dark) Color(0xFF7C828C) else Color(0xFF858B95)
    }
    // Kart kenarı ve ayraç: denetim çizgisinden bağımsız, yumuşak kalıyor.
    val softLine = if (dark) Color(0xFF3A3F47) else Color(0xFFC5C9D0)
    val outlineVar = when (mv) {
        DesignMovement.BRUTALISM -> if (dark) Color(0xFFD0D4DC) else Color(0xFF181818)
        DesignMovement.CUBISM, DesignMovement.ART_DECO -> lerp(softLine, primary, 0.35f)
        DesignMovement.BOHEMIAN -> lerp(softLine, primary, 0.28f)
        // Koyu temada çip kenarı ve ayraç kartın üstünde hiç seçilmiyordu (1,1:1).
        else -> if (dark) Color(0xFF363A42) else Color(0xFFE3E5EA)
    }

    // Dolu renkli zeminde yazı: beyaz ile koyu, ikisinin karşıtlığının eşitlendiği
    // parlaklıkta (~0.18) ayrılıyor. Eski 0.45 eşiği hardal ve açılmış kiremitte
    // okunmaz beyaz yazı veriyordu; diğer akımların alışılmış görünümü değişmesin
    // diye yalnız Bohem'de.
    // Koyu temada vurgu zaten açılmış oluyor: beyaz yazı orada da okunmuyordu.
    val onThreshold = if (dark || mv == DesignMovement.BOHEMIAN) 0.18f else 0.45f
    val cTint = config.weight.containerTint
    // Monokrom vurgu koyu temada neredeyse beyaz: aynı oranla karışınca orta gri çıkıyor,
    // üstündeki beyaz yazı seçilmiyordu.
    val darkMix = if (config.accent == AccentPreset.MONO) cTint * 0.7f else cTint + 0.08f
    val primaryContainer = if (dark) lerp(cardBase, primary, darkMix) else lerp(Color.White, primary, cTint)
    val onPrimary = if (primary.luminance() > onThreshold) Color(0xFF111111) else Color(0xFFFFFFFF)
    val onPrimaryContainer = if (dark) lerp(primary, Color.White, 0.65f) else lerp(primary, Color.Black, 0.48f)

    // Tonlu düğme, seçili çip ve rozet bu renkle çiziliyor. İsviçre ve Minimalizm'in
    // ikincil rengi gri olduğu için hepsi "devre dışı" gibi görünüyordu; bu iki akımda
    // zemin vurgu renginin açık tonundan geliyor. Monokrom vurguda gri bilerek kalıyor.
    val graySecondary = (mv == DesignMovement.SWISS || mv == DesignMovement.MINIMALISM) && config.accent != AccentPreset.MONO
    val softTint = (cTint * 0.7f).coerceAtLeast(0.12f)
    val secondaryContainer = when {
        graySecondary && dark -> lerp(cardBase, primary, softTint + 0.08f)
        graySecondary -> lerp(Color.White, primary, softTint)
        dark -> lerp(cardBase, secondary, cTint + 0.05f)
        else -> lerp(Color.White, secondary, cTint)
    }
    val onSecondary = if (secondary.luminance() > onThreshold) Color(0xFF111111) else Color(0xFFFFFFFF)
    val onSecondaryContainer = when {
        graySecondary -> onPrimaryContainer
        dark -> lerp(secondary, Color.White, 0.65f)
        else -> lerp(secondary, Color.Black, 0.48f)
    }

    val tertiaryContainer = if (dark) lerp(cardBase, tertiary, cTint + 0.05f) else lerp(Color.White, tertiary, cTint)
    val onTertiary = if (tertiary.luminance() > onThreshold) Color(0xFF111111) else Color(0xFFFFFFFF)
    val onTertiaryContainer = if (dark) lerp(tertiary, Color.White, 0.65f) else lerp(tertiary, Color.Black, 0.48f)

    val error = if (dark) Color(0xFFF87171) else Color(0xFFC62828)
    val errorContainer = if (dark) Color(0xFF4C1414) else Color(0xFFFDE8E8)
    val onErrorContainer = if (dark) Color(0xFFFECACA) else Color(0xFF7F1D1D)

    // Alttan çıkan bildirim ("Geri al") ters zeminde duruyor. Bu üçü verilmeyince
    // Material'ın hazır moru çıkıyordu; hiçbir temaya ait olmayan tek renk oydu.
    val inverseSurface = if (dark) Color(0xFFE8E9EC) else Color(0xFF2B2D31)
    val inverseOnSurface = if (dark) Color(0xFF1C1E22) else Color(0xFFF1F2F4)
    val inversePrimary = when {
        config.accent == AccentPreset.MONO -> inverseOnSurface
        dark -> lerp(rawAccent, Color.Black, 0.25f)
        else -> lerp(rawAccent, Color.White, 0.40f)
    }

    return if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = bg,
            onBackground = onBg,
            surface = bg,
            onSurface = onBg,
            surfaceVariant = surfaceHigh,
            onSurfaceVariant = onMuted,
            surfaceContainerLowest = bg,
            surfaceContainerLow = cardBase,
            surfaceContainer = cardBase,
            surfaceContainerHigh = surfaceHigh,
            surfaceContainerHighest = surfaceHighest,
            outline = outline,
            outlineVariant = outlineVar,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            inversePrimary = inversePrimary,
            error = error,
            onError = Color(0xFF1A0707),
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = bg,
            onBackground = onBg,
            surface = bg,
            onSurface = onBg,
            surfaceVariant = surfaceHigh,
            onSurfaceVariant = onMuted,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = cardBase,
            surfaceContainer = cardBase,
            surfaceContainerHigh = surfaceHigh,
            surfaceContainerHighest = surfaceHighest,
            outline = outline,
            outlineVariant = outlineVar,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            inversePrimary = inversePrimary,
            error = error,
            onError = Color.White,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
        )
    }
}

/** Seçilen tasarım akımına göre köşe şekilleri. */
internal fun buildShapes(movement: DesignMovement): Shapes = when (movement) {
    DesignMovement.MINIMALISM -> Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )
    DesignMovement.MATERIAL_YOU -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(36.dp),
    )
    DesignMovement.BRUTALISM -> Shapes(
        extraSmall = RoundedCornerShape(0.dp),
        small = RoundedCornerShape(0.dp),
        medium = RoundedCornerShape(0.dp),
        large = RoundedCornerShape(0.dp),
        extraLarge = RoundedCornerShape(0.dp),
    )
    DesignMovement.CUBISM -> Shapes(
        extraSmall = CutCornerShape(4.dp),
        small = CutCornerShape(8.dp),
        medium = CutCornerShape(12.dp),
        large = CutCornerShape(16.dp),
        extraLarge = CutCornerShape(22.dp),
    )
    DesignMovement.BAUHAUS -> Shapes(
        extraSmall = RoundedCornerShape(2.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(10.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )
    DesignMovement.ART_DECO -> Shapes(
        extraSmall = CutCornerShape(3.dp),
        small = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
        medium = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp),
        large = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp),
        extraLarge = CutCornerShape(24.dp),
    )
    DesignMovement.SWISS -> Shapes(
        extraSmall = RoundedCornerShape(2.dp),
        small = RoundedCornerShape(2.dp),
        medium = RoundedCornerShape(3.dp),
        large = RoundedCornerShape(4.dp),
        extraLarge = RoundedCornerShape(6.dp),
    )
    DesignMovement.WABI_SABI -> Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(30.dp),
    )
    // Organik, el yapımı: karşılıklı köşeler farklı; en büyük yüzeyler kemer biçiminde.
    DesignMovement.BOHEMIAN -> Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(topStart = 14.dp, topEnd = 6.dp, bottomEnd = 14.dp, bottomStart = 6.dp),
        medium = RoundedCornerShape(topStart = 20.dp, topEnd = 8.dp, bottomEnd = 20.dp, bottomStart = 8.dp),
        large = RoundedCornerShape(topStart = 26.dp, topEnd = 10.dp, bottomEnd = 26.dp, bottomStart = 10.dp),
        extraLarge = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp, bottomEnd = 14.dp, bottomStart = 14.dp),
    )
    DesignMovement.RETRO_NEON -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(36.dp),
    )
    DesignMovement.SOFT_GLASS -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(18.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(30.dp),
        extraLarge = RoundedCornerShape(38.dp),
    )
}

/** Seçilen tasarım akımına göre kenarlık ve simge kutusu biçimi. */
internal fun buildDesignStyle(movement: DesignMovement): DesignStyle = when (movement) {
    DesignMovement.BRUTALISM -> DesignStyle(
        movement = movement,
        borderWidth = 2.dp,
        iconShape = RoundedCornerShape(0.dp),
        iconBorderWidth = 1.5.dp,
        buttonShape = RoundedCornerShape(0.dp),
    )
    DesignMovement.CUBISM -> DesignStyle(
        movement = movement,
        borderWidth = 1.2.dp,
        iconShape = CutCornerShape(7.dp),
        iconBorderWidth = 1.dp,
        buttonShape = CutCornerShape(8.dp),
    )
    DesignMovement.ART_DECO -> DesignStyle(
        movement = movement,
        borderWidth = 1.dp,
        iconShape = CutCornerShape(topStart = 9.dp, bottomEnd = 9.dp),
        iconBorderWidth = 1.dp,
        buttonShape = CutCornerShape(topStart = 9.dp, bottomEnd = 9.dp),
    )
    DesignMovement.SWISS -> DesignStyle(
        movement = movement,
        borderWidth = 1.dp,
        iconShape = RoundedCornerShape(2.dp),
        iconBorderWidth = 0.dp,
        buttonShape = RoundedCornerShape(4.dp),
    )
    DesignMovement.BAUHAUS -> DesignStyle(
        movement = movement,
        borderWidth = 1.dp,
        iconShape = RoundedCornerShape(4.dp),
        iconBorderWidth = 0.dp,
        buttonShape = RoundedCornerShape(6.dp),
    )
    // Simge kutusu bohem dekorun kemer motifi: üstü yuvarlak, altı az kıvrık.
    DesignMovement.BOHEMIAN -> DesignStyle(
        movement = movement,
        borderWidth = 1.dp,
        iconShape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 18, bottomStartPercent = 18),
        iconBorderWidth = 1.dp,
        buttonShape = RoundedCornerShape(topStart = 16.dp, topEnd = 8.dp, bottomEnd = 16.dp, bottomStart = 8.dp),
    )
    DesignMovement.RETRO_NEON -> DesignStyle(
        movement = movement,
        borderWidth = 1.dp,
        iconShape = CircleShape,
        iconBorderWidth = 1.dp,
    )
    DesignMovement.SOFT_GLASS -> DesignStyle(
        movement = movement,
        borderWidth = 0.8.dp,
        iconShape = RoundedCornerShape(10.dp),
        iconBorderWidth = 0.dp,
    )
    else -> DesignStyle(
        movement = movement,
        borderWidth = 0.dp,
        iconShape = CircleShape,
        iconBorderWidth = 0.dp,
    )
}

/** Seçilen tasarım akımına göre tipografi karakteri. */
internal fun buildTypography(movement: DesignMovement, base: Typography): Typography {
    val headingFamily: FontFamily? = when (movement) {
        DesignMovement.BRUTALISM -> FontFamily.Monospace
        DesignMovement.ART_DECO, DesignMovement.WABI_SABI, DesignMovement.BOHEMIAN -> FontFamily.Serif
        else -> null
    }
    val headingWeight: FontWeight? = when (movement) {
        DesignMovement.BRUTALISM, DesignMovement.SWISS, DesignMovement.BAUHAUS -> FontWeight.ExtraBold
        DesignMovement.WABI_SABI -> FontWeight.Medium
        DesignMovement.BOHEMIAN -> FontWeight.SemiBold
        else -> null
    }
    val trackingDelta: Float = when (movement) {
        DesignMovement.ART_DECO -> 0.8f
        DesignMovement.SWISS -> -0.3f
        DesignMovement.BRUTALISM -> 0.4f
        DesignMovement.BOHEMIAN -> 0.2f
        else -> 0f
    }
    if (headingFamily == null && headingWeight == null && trackingDelta == 0f) return base

    fun TextStyle.tune(isHeading: Boolean): TextStyle = copy(
        fontFamily = if (isHeading && headingFamily != null) headingFamily else fontFamily,
        fontWeight = if (isHeading && headingWeight != null) headingWeight else fontWeight,
        letterSpacing = if (isHeading && trackingDelta != 0f) (letterSpacing.value + trackingDelta).sp else letterSpacing,
    )

    return base.copy(
        displaySmall = base.displaySmall.tune(true),
        headlineMedium = base.headlineMedium.tune(true),
        headlineSmall = base.headlineSmall.tune(true),
        titleLarge = base.titleLarge.tune(true),
        titleMedium = base.titleMedium.tune(true),
        titleSmall = base.titleSmall.tune(true),
        labelLarge = base.labelLarge.tune(movement == DesignMovement.BRUTALISM),
    )
}

/**
 * Üstte açılan View tabanlı kartların (Ekrana sor, Pano, son uygulamalar…)
 * tema renkleri, ARGB. Kartlar kendi sabit paletini kullanıyordu; seçilen
 * akım, ton ve vurgu onlara yansımıyordu (kullanıcı 2026-12-09: "kartlar da
 * temaya uysun"). Değerler uygulamanın renk şemasından türetiliyor.
 */
@Immutable
data class OverlayThemeColors(
    val dark: Boolean,
    val surface: Int,
    val surfaceInner: Int,
    val field: Int,
    val stroke: Int,
    val onSurface: Int,
    val muted: Int,
    val hint: Int,
    val accent: Int,
    val onAccent: Int,
    val accentContainer: Int,
    val onAccentContainer: Int,
    /** Kartın köşe yarıçapı (dp); akımın karakterine göre. */
    val cardRadiusDp: Int,
    /** Düğme, çip ve yazı kutusunun köşesi (dp); null ise hap. */
    val controlRadiusDp: Int?,
    /** Başlıklar serif mi (Bohem, Art Deco, Zen); uygulamanın başlıklarıyla aynı. */
    val serifTitles: Boolean,
)

/**
 * [forceDark]: her zaman koyu duran paneller (son uygulamalar, durdurma hapı)
 * temanın koyu hâlini alır; Gece tonu seçiliyse o korunur.
 */
fun overlayThemeColors(context: Context, systemDark: Boolean, forceDark: Boolean = false): OverlayThemeColors {
    val base = ThemeStore.load(context)
    val config = if (forceDark && !base.tone.isDark(systemDark)) base.copy(tone = SurfaceTone.DARK) else base
    val dark = config.tone.isDark(systemDark)
    val s = buildColorScheme(config, systemDark)
    fun Color.argb(): Int = android.graphics.Color.argb(
        (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(),
    )
    val radius = when (config.movement) {
        DesignMovement.BRUTALISM -> 0
        DesignMovement.SWISS -> 6
        DesignMovement.BAUHAUS, DesignMovement.ART_DECO -> 10
        DesignMovement.CUBISM -> 12
        DesignMovement.BOHEMIAN -> 26
        DesignMovement.MATERIAL_YOU, DesignMovement.RETRO_NEON -> 28
        DesignMovement.SOFT_GLASS -> 30
        else -> 24
    }
    return OverlayThemeColors(
        dark = dark,
        surface = s.surfaceContainerLow.argb(),
        surfaceInner = s.surfaceContainerHigh.argb(),
        // Açıkta kutu ve düğme beyaz + ince çizgi: koyu gri dolgu hepsini "kapalı"
        // gibi gösteriyordu. Koyuda bir ton açık dolgu zaten ayrılıyor.
        field = (if (dark) s.surfaceContainerHighest else Color.White).argb(),
        stroke = s.outlineVariant.argb(),
        onSurface = s.onSurface.argb(),
        muted = s.onSurfaceVariant.argb(),
        hint = lerp(s.onSurfaceVariant, s.surfaceContainerLow, 0.25f).argb(),
        accent = s.primary.argb(),
        onAccent = s.onPrimary.argb(),
        accentContainer = s.primaryContainer.argb(),
        onAccentContainer = s.onPrimaryContainer.argb(),
        cardRadiusDp = radius,
        controlRadiusDp = when (config.movement) {
            DesignMovement.BRUTALISM -> 0
            DesignMovement.SWISS -> 4
            DesignMovement.BAUHAUS -> 6
            DesignMovement.CUBISM, DesignMovement.ART_DECO -> 8
            DesignMovement.BOHEMIAN -> 14
            else -> null
        },
        serifTitles = config.movement == DesignMovement.BOHEMIAN ||
            config.movement == DesignMovement.ART_DECO || config.movement == DesignMovement.WABI_SABI,
    )
}

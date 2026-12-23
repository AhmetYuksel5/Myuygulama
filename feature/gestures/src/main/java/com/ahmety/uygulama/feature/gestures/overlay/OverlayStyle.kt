package com.ahmety.uygulama.feature.gestures.overlay

import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.MerkezTokens
import com.ahmety.uygulama.core.designsystem.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * View tabanlı overlay'lerin (Ekrana sor, ajan kartları, görüşme sonu,
 * gelen arama düğmeleri, son uygulamalar…) ortak dili.
 *
 * Neden var: her overlay kendi rengini, köşesini, yazı boyunu ve kapat
 * düğmesini yazıyordu; Roboto, üç ayrı mavi, dört ayrı kırmızı ve 31–44
 * birimlik dokunma hedefleri ortaya çıkmıştı. Buradaki yapıcılar
 * uygulamanın Compose kitiyle aynı tokenları (MerkezTokens), aynı yazı
 * tipini (Manrope) ve aynı simgeleri (mz_ic_*) kullanır; bir overlay
 * yalnız neyi göstereceğini söyler, nasıl görüneceğini buradan alır.
 *
 * Ölçüler dp cinsinden sabitlerdir, [dp] ile piksele çevrilir. Compose
 * yok: overlay'ler erişilebilirlik servisinin penceresinde, Compose'un
 * yaşam döngüsü olmadan çalışıyor.
 */
object OverlayStyle {

    /** Bir overlay'in renkleri. Değerler ARGB; tablo DESIGN.md §5'te. */
    data class Palette(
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
        val success: Int,
        val warning: Int,
        val danger: Int,
        val scrim: Int,
        val ripple: Int,
        /** Kart köşesi (dp); temanın akımına göre. */
        val cardRadius: Int = Radius.CARD,
        /** Kart başlığı serif mi; temanın başlıklarıyla aynı. */
        val serifTitle: Boolean = false,
        /** Düğme, çip ve kutu köşesi (dp); null ise hap. */
        val controlRadius: Int? = null,
    ) {
        /** İç kutunun (önizleme, balon) köşesi, dp: karttan yuvarlak olmasın. */
        val bubbleRadius: Int get() = min(Radius.BUBBLE, cardRadius)
        val panelRadius: Int get() = min(Radius.PANEL, cardRadius)

        /** [heightDp] boyundaki denetimin köşesi, dp. */
        fun corner(heightDp: Int): Float = controlRadius?.coerceAtMost(heightDp / 2)?.toFloat() ?: (heightDp / 2f)
    }

    private val DARK by lazy {
        with(MerkezTokens.OverlayDark) {
            Palette(
                surface, surfaceInner, field, stroke, onSurface, muted, hint, accent, onAccent,
                accentContainer, onAccentContainer, success, warning, danger, scrim, ripple,
            )
        }
    }

    private val LIGHT by lazy {
        with(MerkezTokens.OverlayLight) {
            Palette(
                surface, surfaceInner, field, stroke, onSurface, muted, hint, accent, onAccent,
                accentContainer, onAccentContainer, success, warning, danger, scrim, ripple,
            )
        }
    }

    /**
     * Etkileşimli kartlar telefonun gece modunu izler; [hud] (durdurma hapı,
     * son uygulamalar, karusel, ses balonu) her zaman koyudur, çünkü bunlar
     * herhangi bir uygulamanın üstünde kısa süre görünüyor ve açık bir
     * kutu altındaki ekranla karışıyordu.
     */
    fun palette(context: Context, hud: Boolean = false): Palette {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val systemDark = night == Configuration.UI_MODE_NIGHT_YES
        val key = Triple(com.ahmety.uygulama.core.designsystem.ThemeStore.load(context), systemDark, hud)
        cachedPalette?.let { (k, v) -> if (k == key) return v }
        // Kartlar uygulamanın seçili temasına uyuyor (kullanıcı 2026-12-09):
        // zemin, çizgi, yazı ve vurgu temadan; anlamı sabit renkler (başarı,
        // uyarı, tehlike) ve karartma ise eski tokenlardan.
        val built = runCatching {
            val t = com.ahmety.uygulama.core.designsystem.overlayThemeColors(context, systemDark, forceDark = hud)
            val base = if (t.dark) DARK else LIGHT
            Palette(
                surface = t.surface,
                surfaceInner = t.surfaceInner,
                field = t.field,
                stroke = t.stroke,
                onSurface = t.onSurface,
                muted = t.muted,
                hint = t.hint,
                accent = t.accent,
                onAccent = t.onAccent,
                accentContainer = t.accentContainer,
                onAccentContainer = t.onAccentContainer,
                success = base.success,
                warning = base.warning,
                danger = base.danger,
                scrim = base.scrim,
                ripple = (t.onSurface and 0x00FFFFFF) or 0x1F000000,
                cardRadius = t.cardRadiusDp,
                serifTitle = t.serifTitles,
                controlRadius = t.controlRadiusDp,
            )
        }.getOrElse { if (hud || systemDark) DARK else LIGHT }
        cachedPalette = key to built
        return built
    }

    @Volatile
    private var cachedPalette: Pair<Triple<com.ahmety.uygulama.core.designsystem.ThemeConfig, Boolean, Boolean>, Palette>? = null

    /** Anlamı temadan bağımsız renkler: iki modda da aynı kalır ki kas hafızası bozulmasın. */
    object Fixed {
        val CALL: Int = MerkezTokens.Fixed.CALL
        val WHATSAPP: Int = MerkezTokens.Fixed.WHATSAPP
        val SMS: Int = MerkezTokens.Fixed.SMS

        /** Durdur, Reddet, kayıt: dolu kırmızı. Yazı rengi olarak paletteki danger kullanılır. */
        val DANGER: Int = MerkezTokens.Fixed.DANGER
        val ON_FILL: Int = MerkezTokens.Fixed.ON_FILL
    }

    /** Köşe yarıçapları, dp. İç panel = kart − dolgu (24 − 16), iç içe köşeler paralel dursun diye. */
    object Radius {
        const val CARD = 24
        const val PANEL = 8
        const val BUBBLE = 16
        const val BADGE = 8
    }

    /** Boşluklar, dp; Compose tarafındaki MerkezSpacing ile aynı adımlar. */
    object Space {
        const val XXS = 4
        const val XS = 8
        const val SM = 12
        const val MD = 16
        const val LG = 20
    }

    /** Boyutlar, dp. */
    object Size {
        const val TOUCH = 48
        // Çip ve küçük düğmelerin görünen boyu 32, dokunma alanı 40
        // (kullanıcı 2026-12-05: yazıların altında ve üstünde boşluk çok fazla).
        const val CHIP = 32
        const val CHIP_TOUCH = 40
        const val BUTTON = 48
        const val BIG_BUTTON = 64
        const val ICON = 20
        const val ICON_LARGE = 24
        const val COMPACT_TOUCH = 36
        const val COMPACT_ICON = 18
        const val CARD_MAX_WIDTH = 560
        const val CARD_SIDE_MARGIN = 12
        const val ELEVATION_CARD = 12
        const val ELEVATION_HUD = 8

        /**
         * [dismissibleWindow]'un her kenardaki saydam dolgusu. Kartın gölgesi
         * pencerenin kenarında kesilmesin diye var; [layoutParams] pencereyi bu
         * kadar geniş açar ki kartın kendisi yine `ekran − 24` olsun.
         */
        const val WINDOW_PAD = 8
    }

    /** Overlay yazı rolleri. En küçüğü 12: daha küçüğü telefonda okunmuyordu. */
    enum class TextRole(val sp: Float, val weight: Int, val lineMultiplier: Float) {
        TITLE(17f, 600, 1.2f),
        BODY_LARGE(16f, 400, 1.4f),
        BODY(15f, 400, 1.3f),
        LABEL(14f, 600, 1.2f),
        CAPTION(13f, 400, 1.3f),
        MICRO(12f, 600, 1.2f),
    }

    /**
     * Düğme tonları. PRIMARY kartta en çok bir kez; NEUTRAL ikincil (dolgu +
     * ince çizgi); TEXT pencere içi metin düğmesi; ötekiler sabit anlamlı dolu renkler.
     */
    enum class Tone { PRIMARY, NEUTRAL, TEXT, CALL, WHATSAPP, SMS, DANGER }

    enum class Status { OK, WARNING, ERROR, INFO }

    enum class Position { TOP, BOTTOM, CENTER }

    enum class Width { CARD, FULL }

    private val main = Handler(Looper.getMainLooper())

    // ---- Ölçü, yazı tipi, hareket ----

    private const val KEYBOARD_POLL_MS = 250L
    private const val HIDDEN_POLL_MS = 1_000L
    private const val HIDDEN_FAST_POLLS = 10
    private const val CLOSED_POLLS = 3

    fun dp(context: Context, value: Number): Int =
        (value.toFloat() * context.resources.displayMetrics.density).roundToInt()

    private val fonts = HashMap<Int, Typeface>()

    /**
     * Manrope 400/600/800. Arada bir ağırlık istenirse en yakın dosyaya
     * yuvarlanır: 700 dosyası yok (Türkçe alt kümesi elde değil) ve sistemin
     * sahte kalınlaştırması harfleri bozuyor. Yazı tipi bir kez yüklenir;
     * her TextView'da yeniden okumak liste kaydırırken takılma yapıyordu.
     */
    fun font(context: Context, weight: Int): Typeface {
        val rounded = when {
            weight < 500 -> 400
            weight < 700 -> 600
            else -> 800
        }
        synchronized(fonts) {
            fonts[rounded]?.let { return it }
            val res = when (rounded) {
                400 -> R.font.manrope_400
                600 -> R.font.manrope_600
                else -> R.font.manrope_800
            }
            val app = context.applicationContext ?: context
            // Yedek ağırlığı koruyor: hepsini "medium" yapmak gövde metnini
            // de kalın gösteriyordu.
            val typeface = runCatching { ResourcesCompat.getFont(app, res) }.getOrNull()
                ?: Typeface.create(Typeface.SANS_SERIF, rounded, false)
            fonts[rounded] = typeface
            return typeface
        }
    }

    /**
     * Sistemin animasyon ölçeği. 0 ise (erişilebilirlik ya da geliştirici
     * ayarı) overlay'ler kıpırdamaz; harekete duyarlı kullanıcı bunu bilerek kapatmış.
     */
    fun animationScale(context: Context): Float = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)

    // ---- Yapı taşları ----

    /**
     * Rolüne göre dizilmiş yazı. Satır yüksekliği yazı boyuna göre kesin
     * verilir: Manrope'un kendi satır aralığı geniş, çarpanla büyütmek
     * paragrafları dağınık gösteriyordu.
     */
    fun text(
        context: Context,
        p: Palette,
        role: TextRole,
        value: CharSequence = "",
        color: Int = p.onSurface,
        maxLines: Int = Int.MAX_VALUE,
    ): TextView = TextView(context).apply { style(this, role, color, maxLines); text = value }

    private fun style(view: TextView, role: TextRole, color: Int, maxLines: Int = Int.MAX_VALUE) {
        val dm = view.resources.displayMetrics
        view.typeface = font(view.context, role.weight)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, role.sp)
        view.setTextColor(color)
        view.includeFontPadding = false
        view.lineHeight = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, role.sp * role.lineMultiplier, dm).roundToInt()
        if (maxLines != Int.MAX_VALUE) {
            view.maxLines = maxLines
            view.ellipsize = TextUtils.TruncateAt.END
        }
    }

    /**
     * Kart: yüzey rengi, ince kenar ve gölge. Gölge açık ekranlarda, kenar
     * koyularda kartı altındaki uygulamadan ayırıyor; karartma yok, çünkü
     * kart açıkken arkadaki yazı okunabilmeli (Ekrana sor ona bakıyor).
     */
    fun card(context: Context, p: Palette, radiusDp: Int = p.cardRadius): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(context, p.surface, dp(context, radiusDp).toFloat(), p.stroke)
            elevation = dp(context, Size.ELEVATION_CARD).toFloat()
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = false
            // Üstte az dolgu: 48 birimlik başlık satırının kendi boşluğu zaten var.
            setPadding(dp(context, Space.MD), dp(context, Space.XS), dp(context, Space.MD), dp(context, Space.SM))
            // Cevap gelince ya da durum satırı çıkınca kart zıplamasın, uzasın.
            layoutTransition = LayoutTransition().apply {
                enableTransitionType(LayoutTransition.CHANGING)
                setDuration(180L)
            }
        }

    /** Kart içindeki ikinci katman (cevap alanı, önizleme). */
    fun panel(context: Context, p: Palette): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(context, p.surfaceInner, dp(context, p.panelRadius).toFloat(), null)
            val pad = dp(context, Space.SM)
            setPadding(pad, pad, pad, pad)
        }

    /**
     * Kart başlığı: [leading] (ör. harf avatarı), başlık ve isteğe bağlı alt
     * başlık, sürükleme tutamağı ve ✕. Sürüklemek için [dragHandler] bu
     * satırın kendisine bağlanır; ✕ kendi dokunuşunu aldığı için çakışmaz.
     */
    fun header(
        context: Context,
        p: Palette,
        title: String,
        onClose: (() -> Unit)?,
        dragHandle: Boolean = false,
        leading: View? = null,
        subtitle: String? = null,
        trailing: View? = null,
        compact: Boolean = false,
    ): LinearLayout {
        // Sıkı başlık: simgeler küçük, satır alçak (kullanıcı 2026-12-07:
        // "yukarıdaki alanlar ve simgeler çok fazla yer kaplıyor").
        val touch = if (compact) Size.COMPACT_TOUCH else Size.TOUCH
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, touch)
        }
        if (leading != null) {
            val lp = (leading.layoutParams as? ViewGroup.MarginLayoutParams)
                ?.let { LinearLayout.LayoutParams(it) }
                ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = dp(context, Space.SM)
            row.addView(leading, lp)
        }
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                text(context, p, TextRole.TITLE, title, maxLines = 2).apply {
                    isAccessibilityHeading = true
                    if (p.serifTitle) typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                },
            )
            if (!subtitle.isNullOrBlank()) {
                addView(
                    text(context, p, TextRole.CAPTION, subtitle, color = p.muted, maxLines = 2),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(context, 2) },
                )
            }
        }
        row.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (dragHandle) {
            row.addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.mz_ic_drag)
                    imageTintList = ColorStateList.valueOf(p.hint)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    val pad = dp(context, (Size.TOUCH - Size.ICON) / 2)
                    setPadding(pad, pad, pad, pad)
                    contentDescription = "Kartı taşı"
                },
                LinearLayout.LayoutParams(dp(context, Size.TOUCH), dp(context, Size.TOUCH)),
            )
        }
        if (trailing != null) row.addView(trailing)
        if (onClose != null) {
            row.addView(
                closeButton(context, p, onClose).also { if (compact) compactIcon(it) },
                LinearLayout.LayoutParams(dp(context, touch), dp(context, touch)).apply {
                    // Dokunma alanı 48 ama simge 20: kartın dolgusuna biraz
                    // taşırıyoruz ki ✕ sağ kenarla hizalı görünsün.
                    marginEnd = -dp(context, Space.XS)
                },
            )
        }
        return row
    }

    /** Simge düğmesini sıkı başlığa uydurur: 36 birim dokunma, 18 birim simge. */
    fun compactIcon(button: ImageButton): ImageButton = button.apply {
        val pad = dp(context, (Size.COMPACT_TOUCH - Size.COMPACT_ICON) / 2)
        setPadding(pad, pad, pad, pad)
        layoutParams = ViewGroup.MarginLayoutParams(dp(context, Size.COMPACT_TOUCH), dp(context, Size.COMPACT_TOUCH))
    }

    fun closeButton(context: Context, p: Palette, onClick: () -> Unit): ImageButton =
        iconButton(context, p, R.drawable.mz_ic_close, "Kapat", onClick)

    /**
     * Yalnız simgeli düğme. Görünen simge 20, dokunma alanı 48: eski
     * overlay'lerde ✕ 31–34 birimdi ve ıskalanıyordu.
     */
    fun iconButton(
        context: Context,
        p: Palette,
        @DrawableRes icon: Int,
        description: String,
        onClick: () -> Unit,
        tint: Int = p.muted,
    ): ImageButton = ImageButton(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val pad = dp(context, (Size.TOUCH - Size.ICON) / 2)
        setPadding(pad, pad, pad, pad)
        background = RippleDrawable(
            ColorStateList.valueOf(p.ripple),
            null,
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF000000.toInt()) },
        )
        contentDescription = description
        // Basılı tutunca adı çerçeveli küçük bir yazıyla görünsün (kullanıcı 2026-12-18).
        tooltipText = description
        layoutParams = ViewGroup.MarginLayoutParams(dp(context, Size.TOUCH), dp(context, Size.TOUCH))
        setOnClickListener { onClick() }
    }

    /**
     * Hap biçimli seçim/eylem çipi. Görünen yükseklik 40, dokunma alanı 48:
     * dolgu üstte ve altta 4 birim saydam bırakılıyor. Seçimi sonradan
     * değiştirmek için [selectChip].
     */
    fun chip(
        context: Context,
        p: Palette,
        label: String,
        selected: Boolean = false,
        @DrawableRes icon: Int? = null,
        onClick: () -> Unit,
    ): TextView = ChipView(context, icon).apply {
        style(this, TextRole.LABEL, p.onSurface, maxLines = 1)
        text = label
        gravity = Gravity.CENTER
        minHeight = dp(context, Size.CHIP_TOUCH)
        val side = dp(context, Space.MD)
        setPadding(if (icon != null) dp(context, Space.SM) else side, 0, side, 0)
        compoundDrawablePadding = dp(context, Space.XS)
        layoutParams = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        setOnClickListener { onClick() }
        selectChip(this, p, selected)
    }

    /** Çipin seçili görünümünü (renk, çizgi, TalkBack durumu) günceller. */
    fun selectChip(chip: TextView, p: Palette, selected: Boolean) {
        val context = chip.context
        val fill = if (selected) p.accentContainer else p.field
        val line = if (selected) p.accent else p.stroke
        val color = if (selected) p.onAccentContainer else p.onSurface
        val inset = dp(context, (Size.CHIP_TOUCH - Size.CHIP) / 2)
        val pill = shape(context, fill, dp(context, p.corner(Size.CHIP)).toFloat(), line)
        // Arka plan değişince Android dolguyu çizimin dolgusuyla değiştiriyor
        // (InsetDrawable yanlarda 0): yazı hapın kenarına yapışıyordu
        // (kullanıcı 2026-12-05). Dolgu korunuyor.
        val pad = intArrayOf(chip.paddingStart, chip.paddingTop, chip.paddingEnd, chip.paddingBottom)
        chip.background = RippleDrawable(ColorStateList.valueOf(p.ripple), InsetDrawable(pill, 0, inset, 0, inset), null)
        chip.setPaddingRelative(pad[0], pad[1], pad[2], pad[3])
        chip.setTextColor(color)
        chip.isSelected = selected
        ViewCompat.setStateDescription(chip, if (selected) "Seçili" else null)
        (chip as? ChipView)?.icon?.let { setStartIcon(chip, it, color, Size.ICON) }
    }

    /**
     * Yazılı düğme. Köşe temanın düğme köşesi (çoğunda hap). 64 birimlik
     * büyük düğmede (gelen arama) yazı da büyür ki uzaktan okunsun.
     */
    fun button(
        context: Context,
        p: Palette,
        label: String,
        tone: Tone,
        @DrawableRes icon: Int? = null,
        heightDp: Int = Size.BUTTON,
        onClick: () -> Unit,
    ): TextView = RoleTextView(context, "android.widget.Button").apply {
        val (fill, line, color) = when (tone) {
            Tone.PRIMARY -> Triple(p.accent, null, p.onAccent)
            Tone.NEUTRAL -> Triple(p.field, p.stroke, p.onSurface)
            Tone.TEXT -> Triple(null, null, p.accent)
            Tone.CALL -> Triple(Fixed.CALL, null, Fixed.ON_FILL)
            Tone.WHATSAPP -> Triple(Fixed.WHATSAPP, null, Fixed.ON_FILL)
            Tone.SMS -> Triple(Fixed.SMS, null, Fixed.ON_FILL)
            Tone.DANGER -> Triple(Fixed.DANGER, null, Fixed.ON_FILL)
        }
        val big = heightDp >= Size.BIG_BUTTON
        style(this, if (big) TextRole.TITLE else TextRole.LABEL, color, maxLines = 2)
        text = label
        gravity = Gravity.CENTER
        minHeight = dp(context, heightDp)
        minWidth = dp(context, heightDp)
        val side = dp(context, if (tone == Tone.TEXT) Space.SM else if (big) Space.LG else Space.MD)
        setPadding(side, 0, side, 0)
        val radius = dp(context, p.corner(heightDp)).toFloat()
        background = rippleBackground(context, p, fill, radius, line)
        if (icon != null) {
            compoundDrawablePadding = dp(context, Space.XS)
            setStartIcon(this, icon, color, if (big) Size.ICON_LARGE else Size.ICON)
        }
        layoutParams = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        setOnClickListener { onClick() }
    }

    /** Çip ve düğme sırası: sarar, yatay kaymaz; sağda kalan eylem gizlenmesin diye. */
    fun wrapRow(context: Context, spacingDp: Int = Space.XS): WrapLayout =
        WrapLayout(context).apply {
            horizontalSpacing = dp(context, spacingDp)
            verticalSpacing = dp(context, spacingDp)
        }

    /**
     * Soru/istem kutusu ve yuvarlak gönder düğmesi. Boşken gönder soluk ve
     * kapalı; klavyedeki gönder tuşu da aynı işi yapar. Gönderilen yazı
     * kırpılmış hâliyle [onSubmit]'e gider ve kutu boşalır; klavyeyi
     * kapatmak çağıranın kararı ([InputRow.hideKeyboard]), çünkü ajan
     * sohbetinde yazmaya devam ediliyor.
     */
    fun inputRow(
        context: Context,
        p: Palette,
        hint: String,
        sendDescription: String,
        onSubmit: (String) -> Unit,
    ): InputRow {
        val radius = dp(context, p.corner(Size.CHIP_TOUCH)).toFloat()
        val field = EditText(context).apply {
            style(this, TextRole.BODY_LARGE, p.onSurface)
            this.hint = hint
            setHintTextColor(p.hint)
            highlightColor = p.accentContainer
            // Uzun soru yazılabilsin: yazdıkça beş satıra kadar büyüyor, sonra
            // içinde kayıyor (kullanıcı 2026-12-05: "tek satırda yazmak zorunda
            // kalıyorum"). Enter yeni satır; gönderme sağdaki düğmeyle.
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            minLines = 1
            maxLines = 5
            isVerticalScrollBarEnabled = true
            gravity = Gravity.TOP or Gravity.START
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION
            minHeight = dp(context, Size.CHIP_TOUCH)
            // Odakta çizgi vurgu renginde: hangi kutuya yazıldığı belli olsun.
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), shape(context, p.field, radius, p.accent))
                addState(intArrayOf(), shape(context, p.field, radius, p.stroke))
            }
            textCursorDrawable = GradientDrawable().apply {
                setColor(p.accent)
                setSize(dp(context, 2), 0)
            }
            setPadding(dp(context, Space.MD), dp(context, Space.XS), dp(context, Space.MD), dp(context, Space.XS))
            // Akıllı seçim (adres, telefon tanıma) her basılı tutuşta metni
            // sınıflandırıcıya gönderip cevabını bekliyor; menü bir an gecikiyordu.
            // Soru kutusunda gereksiz: seçim anında olsun.
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                setTextClassifier(android.view.textclassifier.TextClassifier.NO_OP)
            }
        }
        val send = SendButton(context, p).apply {
            contentDescription = sendDescription
            isEnabled = false
        }
        fun submit() {
            val value = field.text?.toString()?.trim().orEmpty()
            if (value.isEmpty()) return
            field.setText("")
            onSubmit(value)
        }
        field.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    send.isEnabled = !s.isNullOrBlank()
                }
            },
        )
        field.setOnEditorActionListener { _, actionId, _ ->
            // Enter artık yeni satır; yalnız klavyenin "gönder" eylemi gönderiyor.
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submit()
                true
            } else {
                false
            }
        }
        send.setOnClickListener { submit() }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            // Kutu büyüyünce gönder düğmesi en alt satırın yanında kalsın.
            gravity = Gravity.BOTTOM
            addView(field, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                send,
                LinearLayout.LayoutParams(dp(context, Size.CHIP_TOUCH), dp(context, Size.CHIP_TOUCH)).apply {
                    marginStart = dp(context, Space.XS)
                },
            )
        }
        // Kap, Android'in metin seçimine eksik olan eylem kipini sağlıyor:
        // basılı tutunca seçim, tutamaklar ve Kes/Kopyala/Yapıştır çalışsın.
        val root = TextActionHost(context, p).apply {
            orientation = LinearLayout.VERTICAL
            addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return InputRow(root, field, send)
    }

    /** [inputRow]'un parçaları; kart düzenine [root] eklenir. */
    class InputRow(val root: LinearLayout, val field: EditText, val send: ImageButton) {

        /** Kutuya odaklanıp klavyeyi açar; overlay penceresi odaklanabilir olmalı. */
        fun focus() {
            field.requestFocus()
            // Pencere eklendiği karede klavye isteği düşüyordu; bir kare sonra.
            field.post {
                (field.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        fun hideKeyboard() {
            (field.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(field.windowToken, 0)
            field.clearFocus()
        }
    }

    /**
     * Kart içi durum satırı: simge + renk + cümle (yalnız renk yetmez).
     * Kart açıkken mesajlar Toast yerine buraya yazılır; TalkBack değişikliği okur.
     */
    fun statusLine(context: Context, p: Palette, status: Status, text: String): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, Size.TOUCH - Space.XS)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        row.addView(
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                // Cümle zaten durumu söylüyor; simgeyi ayrıca okutmak tekrar olur.
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(context, Size.ICON), dp(context, Size.ICON)).apply {
                marginEnd = dp(context, Space.XS)
            },
        )
        row.addView(
            text(context, p, TextRole.BODY, maxLines = 4),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        updateStatusLine(row, p, status, text)
        return row
    }

    /** [statusLine] ile kurulmuş satırın durumunu ve cümlesini yerinde değiştirir. */
    fun updateStatusLine(line: LinearLayout, p: Palette, status: Status, text: String) {
        val icon = line.getChildAt(0) as? ImageView ?: return
        val label = line.getChildAt(1) as? TextView ?: return
        val (res, tint) = when (status) {
            Status.OK -> R.drawable.mz_ic_check to p.success
            Status.WARNING -> R.drawable.mz_ic_warning to p.warning
            Status.ERROR -> R.drawable.mz_ic_warning to p.danger
            Status.INFO -> R.drawable.mz_ic_info to p.muted
        }
        icon.setImageResource(res)
        icon.imageTintList = ColorStateList.valueOf(tint)
        label.text = text
        // Hata cümlesi de renk taşır; ötekilerde yazı okunaklı kalsın diye ana renkte.
        label.setTextColor(if (status == Status.ERROR) p.danger else p.onSurface)
    }

    /** Sırayla yanıp sönen üç nokta. Pencereye eklenince başlar, çıkınca durur. */
    fun loadingDots(context: Context, p: Palette): View = LoadingDotsView(context, p.muted).apply {
        contentDescription = "Yükleniyor"
    }

    /**
     * Kendiliğinden kapanan kartın kalan süresi. [onDone] süre dolunca bir
     * kez çağrılır; [CountdownBar.cancel] (ör. karta dokununca) onu da iptal
     * eder. Süre sistem animasyon ölçeğinden bağımsızdır: ölçek 0 iken
     * kartın hemen kapanmaması gerekiyor.
     */
    fun countdownBar(context: Context, p: Palette, durationMs: Long, onDone: () -> Unit): CountdownBar =
        CountdownBar(context).apply {
            color = p.accent
            trackColor = p.stroke
            start(durationMs, onDone)
        }

    /**
     * Overlay penceresinin kökü. Geri tuşu ve (istenirse) kartın dışına
     * dokunuş [onDismiss]'i çağırır. İlk çocuk kart sayılır; çevresindeki
     * saydam dolgu yalnız gölge içindir ve oraya dokunmak "dışarısı"dır.
     *
     * Dışarıdaki dokunuş: başka uygulamaya dokununca Android yeri gizler
     * (0,0) ve kart kapanır. Kendi pencerelerimize (imleç tutamacı, kenar
     * şeridi) dokununca yer gelir; o zaman kart açık kalır ki imleçle de
     * kullanılabilsin.
     */
    fun dismissibleWindow(
        context: Context,
        onDismiss: () -> Unit,
        closeOnOutside: Boolean = true,
        onBack: (() -> Unit)? = null,
    ): FrameLayout =
        DismissFrame(context, onDismiss, closeOnOutside, onBack).apply {
            clipToPadding = false
            clipChildren = false
            val pad = dp(context, Size.WINDOW_PAD)
            setPadding(pad, pad, pad, pad)
        }

    /**
     * Pencere ayarları. Kart genişliği `min(ekran − 24, 560)` (+ [Size.WINDOW_PAD]
     * gölge payı); TOP durum çubuğunun, BOTTOM gezinme çubuğunun hemen
     * yanında durur. Pencere ekran sınırına bağlı değil: kart sürüklenerek
     * kısmen dışarı itilebiliyor ki altındaki yazı okunabilsin.
     * Odaklanabilir pencerede klavye pencereyi itmez; yerini [liftAboveKeyboard] ayarlar.
     */
    fun layoutParams(
        context: Context,
        position: Position,
        focusable: Boolean,
        width: Width = Width.CARD,
        type: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    ): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        if (!focusable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val w = when (width) {
            Width.CARD -> cardWidth(context) + 2 * dp(context, Size.WINDOW_PAD)
            Width.FULL -> ViewGroup.LayoutParams.MATCH_PARENT
        }
        return WindowManager.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, type, flags, PixelFormat.TRANSLUCENT).apply {
            when (position) {
                Position.TOP -> {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    // Durum çubuğu bildirim perdesine kalsın.
                    y = statusBarHeight(context)
                }
                Position.BOTTOM -> {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    // Gezinme çubuğundaki geri/ana ekran hareketiyle çakışmasın.
                    y = navBarHeight(context)
                }
                Position.CENTER -> gravity = Gravity.CENTER
            }
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Sistem çubuklarına göre kaydırmayı kapatıyoruz: y'yi yukarıda
                // kendimiz verdik, ikinci kez eklenmesin.
                fitInsetsTypes = 0
            }
        }
    }

    /** Kartın kendi genişliği, piksel: `min(ekran − 2 × 12, 560)`. */
    fun cardWidth(context: Context): Int {
        val screen = screenSize(context).first
        return min(screen - 2 * dp(context, Size.CARD_SIDE_MARGIN), dp(context, Size.CARD_MAX_WIDTH))
    }

    /**
     * Klavye açılınca pencereyi klavyenin üstüne taşır, kapanınca geri indirir.
     *
     * Dolgu eklemek yerine pencere taşınıyor: erişilebilirlik overlay'i
     * klavyenin de üstünde çizilir; pencereyi klavye kadar uzatmak saydam
     * kısmın klavyeye gelen dokunuşları yutmasına yol açardı. Taşınınca
     * pencere artık klavyeyle örtüşmediği için bildirilen pay sıfıra iner;
     * bu yüzden kaldırma miktarı klavye görünür kaldıkça tutulur, yalnız
     * klavye kapanınca sıfırlanır. [root] pencereye eklenmiş kök olmalı.
     *
     * [onKeyboardClosed]: kart odaktayken açılan klavye kapandı. Odağı uygulamaya
     * geri vermek isteyen kart için.
     */
    fun liftAboveKeyboard(
        root: View,
        owner: android.accessibilityservice.AccessibilityService? = null,
        onlyWhenFocused: Boolean = false,
        onKeyboardClosed: (() -> Unit)? = null,
    ) {
        // Klavyenin yeri pencere boşluklarından (inset) değil, erişilebilirliğin
        // pencere listesinden okunuyor. Boşluklar kayan klavyenin ara
        // karelerinden geliyordu: önce birikip kartı tepeye fırlatıyor, sonra
        // yarım açık klavyede donup kartı klavyenin altında bırakıyordu
        // (kullanıcı 2026-12-05). Konum her seferinde baştan hesaplanıyor.
        val handler = Handler(Looper.getMainLooper())
        var keyboardUp = false
        var baseY = 0
        var lastApplied = Int.MIN_VALUE
        var dragged = false
        var ownKeyboard = false
        var closedPolls = 0
        var hiddenPolls = 0
        lateinit var check: Runnable
        fun applyTop(found: Int?) {
            if (!root.isAttachedToWindow) return
            // [onlyWhenFocused]: yalnız kartın kendi klavyesi (kart odaktayken)
            // kaldırıyor; başka uygulamanın klavyesinin üstünde katman gibi kalıyor.
            val top = if (onlyWhenFocused && !root.hasWindowFocus()) null else found
            val before = knownKeyboard[root]
            knownKeyboard[root] = top != null
            if (top != null) knownKeyboardTop[root] = top else knownKeyboardTop.remove(root)
            // Klavye açılıp kapanınca kartın içi (cevap alanı) yeniden ölçülsün.
            if (before != (top != null)) root.requestLayout()
            if (onKeyboardClosed != null) {
                if (top != null) {
                    closedPolls = 0
                    if (root.hasWindowFocus()) ownKeyboard = true
                } else if (ownKeyboard && ++closedPolls >= CLOSED_POLLS) {
                    // Klavye uygulamadan karta geçerken bir an kapalı görünebiliyor; tek
                    // yoklamaya bakıp odağı bırakmak yeni açılan klavyeyi kapatırdı.
                    ownKeyboard = false
                    closedPolls = 0
                    onKeyboardClosed()
                }
            }
            val lp = root.layoutParams as? WindowManager.LayoutParams
            if (lp != null && (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) {
                val context = root.context
                val screenH = screenSize(context).second
                when {
                    top == null && keyboardUp -> {
                        // Klavye kapandı: sürüklenmediyse eski yerine dön.
                        if (!dragged) apply(root, lp, baseY)
                        keyboardUp = false
                        dragged = false
                    }
                    top != null -> {
                        if (!keyboardUp) {
                            baseY = lp.y
                            keyboardUp = true
                            lastApplied = Int.MIN_VALUE
                        } else if (lastApplied != Int.MIN_VALUE && lp.y != lastApplied) {
                            // Kullanıcı klavye açıkken kartı sürükledi: artık karışma.
                            dragged = true
                        }
                        if (!dragged) {
                            // Kart ekranın tepesinden taşmasın (uzun cevap, yüksek klavye).
                            val ceiling = screenH - root.height - statusBarHeight(context)
                            val want = max(baseY, screenH - top + dp(context, Space.XS))
                            val target = max(baseY, min(want, ceiling))
                            apply(root, lp, target)
                            lastApplied = target
                        }
                    }
                }
                // Her durumda: kartın üstü durum çubuğunun altında kalsın,
                // başlık (tutamak) hep görünsün. Uzun cevapla kart
                // ekranın tepesinden taşıp geri çekilemiyordu (kullanıcı 2026-12-05).
                val topEdge = screenH - lp.y - root.height
                val minTop = statusBarHeight(context)
                if (root.height > 0 && topEdge < minTop) {
                    val fixed = screenH - root.height - minTop
                    apply(root, lp, fixed)
                    if (keyboardUp) lastApplied = fixed
                }
            }
            handler.postDelayed(check, KEYBOARD_POLL_MS)
        }
        check = Runnable {
            if (!root.isAttachedToWindow) return@Runnable
            // Küçültülmüş ya da kilitte gizli kart saatlerce durabiliyor: klavye sorulmuyor.
            // İlk birkaç turda sıklık aynı; ekran görüntüsü için gizlenme bir an sürüyor.
            if (!root.isShown) {
                hiddenPolls++
                handler.postDelayed(check, if (hiddenPolls < HIDDEN_FAST_POLLS) KEYBOARD_POLL_MS else HIDDEN_POLL_MS)
                return@Runnable
            }
            hiddenPolls = 0
            val screenH = screenSize(root.context).second
            // Klavye penceresini sormak klavye uygulamasına giden, onu bekleyen
            // bir çağrı. Ana iş parçacığında yapılınca klavye tuşlarla meşgulken
            // yazı kutusu donuyordu (kullanıcı 2026-12-07); arka planda soruluyor.
            pollHandler.post {
                val fromServices = runCatching { imeTopFromServices(owner, screenH) }.getOrDefault(IME_UNKNOWN)
                handler.post {
                    val top = when (fromServices) {
                        IME_UNKNOWN -> imeTopFromInsets(root)
                        IME_CLOSED -> null
                        else -> fromServices
                    }
                    applyTop(top)
                }
            }
        }
        root.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    handler.removeCallbacks(check)
                    handler.post(check)
                }
                override fun onViewDetachedFromWindow(v: View) {
                    handler.removeCallbacks(check)
                    knownKeyboard.remove(root)
                    knownKeyboardTop.remove(root)
                }
            },
        )
        if (root.isAttachedToWindow) handler.post(check)
    }

    /** Yoklamanın son bulduğu klavye durumu; ölçüm sırasında yavaş çağrı yapılmasın diye. */
    private val knownKeyboard = java.util.WeakHashMap<View, Boolean>()
    private val knownKeyboardTop = java.util.WeakHashMap<View, Int>()

    /**
     * Klavye açıkken kartın içindeki kaydırılan alanın alabileceği en büyük boy: kartın
     * öbür parçaları ve klavye yerleştikten sonra kalan yer. Kart uzunsa yazı kutusu
     * klavyenin altında kalıyordu (kullanıcı 2026-12-18); kart ekranı kaplamasın, içi kaysın.
     * Klavye bilinmiyorsa null.
     */
    fun roomAboveKeyboard(root: View, scroller: View, card: View): Int? {
        val top = knownKeyboardTop[root] ?: return null
        val context = root.context
        val others = (card.height - scroller.height).coerceAtLeast(0)
        return top - statusBarHeight(context) - dp(context, Space.SM) - others - dp(context, Size.WINDOW_PAD) * 2
    }
    private val pollHandler: Handler by lazy {
        Handler(android.os.HandlerThread("klavye-yoklama").apply { start() }.looper)
    }
    private const val IME_UNKNOWN = -2
    private const val IME_CLOSED = -1

    /**
     * Ekranda (kimin olursa olsun) klavye açık mı. Kart yoklanıyorsa son
     * bilinen durum döner: ölçüm her harfte çağrılıyor, her seferinde klavyeye
     * sormak yazarken donma yapıyordu.
     */
    fun keyboardVisible(root: View, owner: android.accessibilityservice.AccessibilityService? = null): Boolean {
        knownKeyboard[root]?.let { return it }
        val screenH = screenSize(root.context).second
        return when (val t = runCatching { imeTopFromServices(owner, screenH) }.getOrDefault(IME_UNKNOWN)) {
            IME_UNKNOWN -> imeTopFromInsets(root) != null
            IME_CLOSED -> false
            else -> t >= 0
        }
    }

    private fun apply(root: View, lp: WindowManager.LayoutParams, y: Int) {
        if (lp.y == y) return
        lp.y = y
        runCatching { root.context.getSystemService(WindowManager::class.java)?.updateViewLayout(root, lp) }
    }

    /**
     * Klavye penceresinin üst kenarı (ekran koordinatı); kapalıysa null.
     * Önce pencere listesini okuyabilen imleç hizmeti, sonra kartı açan
     * hizmet soruluyor; ikisi de okuyamıyorsa pencerenin klavye boşluğuna
     * düşülüyor (yalnız kenar hareketleri hizmeti açıkken).
     */
    private fun imeTopFromServices(owner: android.accessibilityservice.AccessibilityService?, screenH: Int): Int {
        val services = listOfNotNull(com.ahmety.uygulama.feature.gestures.QuickCursorService.current(), owner).distinct()
        for (service in services) {
            val windows = runCatching { service.windows }.getOrNull()
            if (windows.isNullOrEmpty()) continue
            val ime = windows.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                ?: return IME_CLOSED
            // Bazı telefonlarda gizlenen klavyenin penceresi listede kalıyor.
            if (runCatching { ime.root?.isVisibleToUser }.getOrNull() == false) return IME_CLOSED
            val r = android.graphics.Rect()
            ime.getBoundsInScreen(r)
            // Yüzen ya da tuhaf ölçü bildiren klavyeye göre kart kaldırılmıyor.
            return if (r.height() > 0 && r.top > screenH / 4 && r.height() < screenH * 0.7f) r.top else IME_CLOSED
        }
        return IME_UNKNOWN
    }

    /** Pencere listesi okunamazsa pencerenin klavye boşluğu; ana iş parçacığında. */
    private fun imeTopFromInsets(root: View): Int? {
        val insets = ViewCompat.getRootWindowInsets(root) ?: return null
        if (!insets.isVisible(WindowInsetsCompat.Type.ime())) return null
        val overlap = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        if (overlap <= 0) return null
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        return loc[1] + root.height - overlap
    }

    /**
     * Kutuya odaklanıp klavyeyi açar; pencere odağı henüz gelmediyse gelince.
     * Pencere odak alabilir hâle getirildiği karede istenen klavye düşüyordu
     * (Pano'da hazır metin eklerken klavye hiç açılmıyordu, kullanıcı 2026-12-09).
     */
    fun showKeyboardWhenFocused(field: EditText) {
        val imm = field.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        fun show() {
            field.requestFocus()
            field.post { imm?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }
        }
        field.post {
            if (field.hasWindowFocus()) {
                show()
                return@post
            }
            val listener = object : android.view.ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) return
                    field.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    show()
                }
            }
            field.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        }
    }

    /**
     * Pencere kutuya dokunulana kadar odak almıyor: kart açılınca alttaki
     * uygulamanın (WhatsApp) klavyesi kapanıyordu, yazılan yarıda kalıyordu
     * (kullanıcı 2026-12-05). Kutuya dokununca pencere odaklanabilir olup
     * klavye açılıyor; geri tuşu da o andan sonra kartı kapatıyor.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun focusOnTouch(root: View, field: EditText) {
        field.isFocusableInTouchMode = true
        field.setOnTouchListener { v, event ->
            val lp = root.layoutParams as? WindowManager.LayoutParams
            if (event.actionMasked == MotionEvent.ACTION_UP && lp != null &&
                (lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0
            ) {
                lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                runCatching { root.context.getSystemService(WindowManager::class.java)?.updateViewLayout(root, lp) }
                val imm = field.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                // Pencere odağı bir sonraki karede geliyor; klavye o gelince
                // istenmezse ilk dokunuşta açılmıyordu.
                val listener = object : android.view.ViewTreeObserver.OnWindowFocusChangeListener {
                    override fun onWindowFocusChanged(hasFocus: Boolean) {
                        if (!hasFocus) return
                        field.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                        field.requestFocus()
                        field.post { imm?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }
                    }
                }
                if (v.hasWindowFocus()) {
                    field.requestFocus()
                    field.post { imm?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }
                } else {
                    field.viewTreeObserver.addOnWindowFocusChangeListener(listener)
                }
            }
            false
        }
    }

    /**
     * Sürükleme dinleyicisi; tutamağa (genelde [header]) bağlanır. Pencerenin
     * yerçekimi ne olursa olsun parmağı izler. Kart yanlara ve aşağı ekran
     * dışına itilebilir ama 72 birimi ekranda kalır ki geri çekilebilsin;
     * yukarıda durum çubuğunda durur. Kıpırdamadan bırakılan dokunuş tıklama sayılır.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun dragHandler(wm: WindowManager, root: View, lp: WindowManager.LayoutParams): View.OnTouchListener {
        var startX = 0f
        var startY = 0f
        var fromLeft = 0
        var fromTop = 0
        var moved = false
        return View.OnTouchListener { v, event ->
            val context = root.context
            val (screenW, screenH) = screenSize(context)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    fromLeft = leftOf(lp, root.width, screenW)
                    fromTop = topOf(lp, root.height, screenH)
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    val slop = ViewConfiguration.get(context).scaledTouchSlop
                    if (!moved && abs(dx) < slop && abs(dy) < slop) return@OnTouchListener true
                    moved = true
                    // 72 birimden küçük pencere (küçültülmüş kartın düğmesi) kenara tam yanaşabilsin.
                    val keepX = min(dp(context, 72), root.width)
                    val keepY = min(dp(context, 72), root.height)
                    val left = (fromLeft + dx.roundToInt()).coerceIn(keepX - root.width, screenW - keepX)
                    val top = (fromTop + dy.roundToInt()).coerceIn(statusBarHeight(context), max(statusBarHeight(context), screenH - keepY))
                    setLeft(lp, left, root.width, screenW)
                    setTop(lp, top, root.height, screenH)
                    runCatching { wm.updateViewLayout(root, lp) }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) v.performClick()
                    true
                }

                else -> true
            }
        }
    }

    /**
     * Kart yalnız başlığından değil her yerinden sürüklensin (kullanıcı 2026-12-23: "herhangi bir
     * yere basınca sürükleme yapılabilsin"). Kısa dokunuş düğmelere, dikey kaydırma uzun cevaba
     * kalıyor. [except]: kendi sürüklemesi olan parçalar (boy çubuğu). [frame] [dismissibleWindow]'dan.
     */
    fun dragFromAnywhere(frame: FrameLayout, wm: WindowManager, lp: WindowManager.LayoutParams, except: List<View> = emptyList()) {
        (frame as? DismissFrame)?.dragWith(dragHandler(wm, frame, lp), except)
    }

    private fun leftOf(lp: WindowManager.LayoutParams, w: Int, screenW: Int): Int =
        when (Gravity.getAbsoluteGravity(lp.gravity, View.LAYOUT_DIRECTION_LTR) and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.CENTER_HORIZONTAL -> (screenW - w) / 2 + lp.x
            Gravity.RIGHT -> screenW - w - lp.x
            else -> lp.x
        }

    private fun topOf(lp: WindowManager.LayoutParams, h: Int, screenH: Int): Int =
        when (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.CENTER_VERTICAL -> (screenH - h) / 2 + lp.y
            Gravity.BOTTOM -> screenH - h - lp.y
            else -> lp.y
        }

    private fun setLeft(lp: WindowManager.LayoutParams, left: Int, w: Int, screenW: Int) {
        lp.x = when (Gravity.getAbsoluteGravity(lp.gravity, View.LAYOUT_DIRECTION_LTR) and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.CENTER_HORIZONTAL -> left - (screenW - w) / 2
            Gravity.RIGHT -> screenW - w - left
            else -> left
        }
    }

    private fun setTop(lp: WindowManager.LayoutParams, top: Int, h: Int, screenH: Int) {
        lp.y = when (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.CENTER_VERTICAL -> top - (screenH - h) / 2
            Gravity.BOTTOM -> screenH - h - top
            else -> top
        }
    }

    /** Ekranın tamamı (çubuklar dahil), piksel; overlay'ler ekran koordinatıyla çalışıyor. */
    internal fun screenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { wm.maximumWindowMetrics.bounds }.getOrNull()?.let { return it.width() to it.height() }
        }
        if (wm != null) {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            runCatching { wm.defaultDisplay.getRealMetrics(dm) }
            if (dm.widthPixels > 0) return dm.widthPixels to dm.heightPixels
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    /** Durum çubuğu yüksekliği; sistem söylemezse 24 birim. */
    fun statusBarHeight(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val value = if (id > 0) runCatching { context.resources.getDimensionPixelSize(id) }.getOrDefault(0) else 0
        return if (value > 0) value else dp(context, 24)
    }

    /** Gezinme çubuğu yüksekliği; hareketle gezinmede de küçük bir şerit vardır. */
    fun navBarHeight(context: Context): Int {
        val id = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) runCatching { context.resources.getDimensionPixelSize(id) }.getOrDefault(0) else 0
    }

    /** 180 ms, bağlandığı kenardan 12 birim kayarak ve belirerek gelir; ölçek 0 ise hemen görünür. */
    fun animateIn(view: View, from: Position) {
        view.animate().cancel()
        if (animationScale(view.context) == 0f) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        val shift = dp(view.context, Space.SM).toFloat()
        view.alpha = 0f
        when (from) {
            Position.TOP -> view.translationY = -shift
            Position.BOTTOM -> view.translationY = shift
            Position.CENTER -> {
                view.scaleX = 0.96f
                view.scaleY = 0.96f
            }
        }
        view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /** 120 ms'de geldiği kenara çekilir, sonra [end]; ölçek 0 ise ya da görünmüyorsa hemen [end]. */
    fun animateOut(view: View, to: Position, end: () -> Unit) {
        view.animate().cancel()
        if (animationScale(view.context) == 0f || !view.isAttachedToWindow) {
            end()
            return
        }
        val shift = dp(view.context, Space.SM).toFloat()
        val animator = view.animate().alpha(0f)
            .setDuration(120L)
            .setInterpolator(AccelerateInterpolator())
        when (to) {
            Position.TOP -> animator.translationY(-shift)
            Position.BOTTOM -> animator.translationY(shift)
            Position.CENTER -> animator.scaleX(0.96f).scaleY(0.96f)
        }
        animator.withEndAction(end).start()
    }

    /**
     * Dokunma dalgası. [radiusPx] null ise sınırsız (simge düğmesi gibi
     * çevresine taşar); verilirse o köşeyle kırpılır.
     */
    fun ripple(p: Palette, radiusPx: Float?): RippleDrawable {
        val mask = radiusPx?.let {
            GradientDrawable().apply {
                cornerRadius = it
                setColor(0xFF000000.toInt())
            }
        }
        return RippleDrawable(ColorStateList.valueOf(p.ripple), null, mask)
    }

    /**
     * Dolgulu (ve isteğe bağlı çizgili) yuvarlak köşeli zemin + dalga.
     * [fill] null ise saydam zemin; dalga yine köşeyle kırpılır.
     */
    fun rippleBackground(context: Context, p: Palette, fill: Int?, radiusPx: Float, stroke: Int? = null): Drawable {
        if (fill == null && stroke == null) return ripple(p, radiusPx)
        val content = shape(context, fill ?: 0, radiusPx, stroke)
        return RippleDrawable(ColorStateList.valueOf(p.ripple), content, null)
    }

    /** Her zaman kısa. Kart açıkken kullanma; mesaj kart içinde [statusLine] olur. */
    fun toast(context: Context, text: String) {
        val show = { runCatching { Toast.makeText(context.applicationContext ?: context, text, Toast.LENGTH_SHORT).show() } }
        if (Looper.myLooper() == Looper.getMainLooper()) show() else main.post { show() }
    }

    /** Uygulamayı ilgili sayfasında açar ('Ayarları aç' düğmeleri için). */
    fun openApp(context: Context, route: String) = MerkezDeepLink.open(context, route)

    // ---- İç yardımcılar ----

    private fun shape(context: Context, fill: Int, radiusPx: Float, stroke: Int?): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = radiusPx
            setColor(fill)
            if (stroke != null) setStroke(max(1, dp(context, 1)), stroke)
        }

    private fun setStartIcon(view: TextView, @DrawableRes icon: Int, tint: Int, sizeDp: Int) {
        val size = dp(view.context, sizeDp)
        val drawable = ContextCompat.getDrawable(view.context, icon)?.mutate()?.apply {
            setTint(tint)
            setBounds(0, 0, size, size)
        }
        view.setCompoundDrawablesRelative(drawable, null, null, null)
    }

    /** TalkBack'in "düğme" demesi için sınıf adını bildiren yazı; kapalıyken soluk. */
    private open class RoleTextView(context: Context, private val role: String) : TextView(context) {
        init {
            isClickable = true
            isFocusable = true
        }

        override fun getAccessibilityClassName(): CharSequence = role

        override fun setEnabled(enabled: Boolean) {
            super.setEnabled(enabled)
            alpha = if (enabled) 1f else DISABLED_ALPHA
        }
    }

    private class ChipView(context: Context, @DrawableRes val icon: Int?) :
        RoleTextView(context, "android.widget.Button")

    /**
     * Gönder: boşken sessiz (kutu renginde, ince çizgili, soluk ok), yazı
     * girilince vurgu renginde dolu daire. Eskiden boşken vurgu rengi %38
     * saydamdı; koyu temada büyük soluk lila bir daire gibi duruyordu.
     * Köşesi yanındaki kutuyla aynı.
     */
    private class SendButton(context: Context, private val p: Palette) : ImageButton(context) {
        // Tek satırlık kutuyla aynı boy (40): yan yana eşit dursunlar.
        private val inset = 0

        init {
            setImageResource(R.drawable.mz_ic_send)
            scaleType = ImageView.ScaleType.FIT_CENTER
            paint(true)
        }

        private fun paint(enabled: Boolean) {
            val oval = GradientDrawable().apply {
                cornerRadius = dp(context, p.corner(Size.CHIP_TOUCH)).toFloat()
                setColor(if (enabled) p.accent else p.field)
                if (!enabled) setStroke(maxOf(1, dp(context, 1)), p.stroke)
            }
            background = RippleDrawable(ColorStateList.valueOf(p.ripple), InsetDrawable(oval, inset), null)
            imageTintList = ColorStateList.valueOf(if (enabled) p.onAccent else p.hint)
            val pad = dp(context, (Size.CHIP_TOUCH - Size.ICON) / 2)
            setPadding(pad, pad, pad, pad)
        }

        override fun setEnabled(enabled: Boolean) {
            super.setEnabled(enabled)
            paint(enabled)
        }
    }

    /** Geri tuşunu ve dışarı dokunuşu yakalayan kök. */
    @SuppressLint("ViewConstructor")
    private class DismissFrame(
        context: Context,
        private val onDismiss: () -> Unit,
        private val closeOnOutside: Boolean,
        private val onBack: (() -> Unit)? = null,
    ) : FrameLayout(context) {

        /** Pencere kart genişliğinde mi açıldı; başka genişlik verilmişse dönüşte dokunulmuyor. */
        private var cardWide = false

        private fun windowWidth() = cardWidth(context) + 2 * dp(context, Size.WINDOW_PAD)

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            cardWide = (layoutParams as? WindowManager.LayoutParams)?.width == windowWidth()
        }

        /**
         * Yatayda açılan kart dikeye dönünce ekrandan genişti, ✕ dışarıda kalıyordu.
         * Bir tur sonra: bu haber geldiğinde ekran ölçüsü henüz eski olabiliyor.
         */
        override fun onConfigurationChanged(newConfig: Configuration?) {
            super.onConfigurationChanged(newConfig)
            if (!cardWide) return
            post {
                val lp = layoutParams as? WindowManager.LayoutParams ?: return@post
                val wanted = windowWidth()
                if (!isAttachedToWindow || lp.width == wanted) return@post
                lp.width = wanted
                lp.x = 0
                runCatching { context.getSystemService(WindowManager::class.java)?.updateViewLayout(this, lp) }
            }
        }

        private var drag: View.OnTouchListener? = null
        private var dragExcept: List<View> = emptyList()
        private var downX = 0f
        private var downY = 0f

        /** Dokunuş karttan başladı ve taşımaya açık. */
        private var draggable = false

        fun dragWith(listener: View.OnTouchListener, except: List<View>) {
            drag = listener
            dragExcept = except
        }

        private fun contains(view: View, x: Float, y: Float): Boolean {
            if (!view.isShown) return false
            val at = IntArray(2)
            view.getLocationOnScreen(at)
            return x >= at[0] && x < at[0] + view.width && y >= at[1] && y < at[1] + view.height
        }

        private fun anyUnder(view: View, x: Float, y: Float, test: (View) -> Boolean): Boolean {
            if (!contains(view, x, y)) return false
            if (test(view)) return true
            val group = view as? ViewGroup ?: return false
            return (0 until group.childCount).any { anyUnder(group.getChildAt(it), x, y, test) }
        }

        private fun beginDrag(event: MotionEvent) {
            downX = event.rawX
            downY = event.rawY
            val card = getChildAt(0)
            // Yazılan kutuda parmak imleci taşıyor.
            draggable = card != null && contains(card, downX, downY) &&
                dragExcept.none { contains(it, downX, downY) } &&
                !anyUnder(card, downX, downY) { it is EditText && it.hasFocus() }
            if (draggable) drag?.onTouch(this, event)
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (drag == null) return super.onInterceptTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> beginDrag(event)
                MotionEvent.ACTION_MOVE -> if (draggable) {
                    val dx = abs(event.rawX - downX)
                    val dy = abs(event.rawY - downY)
                    val slop = ViewConfiguration.get(context).scaledTouchSlop
                    if (dx < slop && dy < slop) return false
                    val scrolls = dy >= dx && anyUnder(getChildAt(0), downX, downY) {
                        it.canScrollVertically(1) || it.canScrollVertically(-1)
                    }
                    if (scrolls) draggable = false
                    return draggable
                }
            }
            return false
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) (onBack ?: onDismiss)()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val dragger = drag
            // Boş yere basıldıysa hiçbir çocuk dokunuşu almıyor, bütün hareket buraya geliyor.
            if (dragger != null && draggable && event.actionMasked != MotionEvent.ACTION_OUTSIDE) {
                if (event.actionMasked != MotionEvent.ACTION_DOWN) dragger.onTouch(this, event)
                return true
            }
            if (!closeOnOutside) return super.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    if (event.rawX == 0f && event.rawY == 0f) onDismiss()
                    return false
                }

                MotionEvent.ACTION_DOWN -> {
                    val shown = getChildAt(0)
                    if (shown == null || event.x < shown.left || event.x > shown.right ||
                        event.y < shown.top || event.y > shown.bottom
                    ) {
                        onDismiss()
                        return true
                    }
                }
            }
            return super.onTouchEvent(event)
        }
    }

    internal const val DISABLED_ALPHA = 0.38f
}

/**
 * Kalan süre çizgisi: soldan sağa dolu başlar, süre bitince boşalır.
 * Süre [OverlayStyle.countdownBar] ile başlatılır; pencereden çıkınca
 * kendiliğinden iptal olur ki kapanmış bir kart için [start]'taki iş çalışmasın.
 */
class CountdownBar(context: Context) : View(context) {

    var color: Int = OverlayStyle.palette(context).accent
        set(value) {
            field = value
            invalidate()
        }

    var trackColor: Int = OverlayStyle.palette(context).stroke
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val main = Handler(Looper.getMainLooper())
    private var startedAt = 0L
    private var duration = 1L
    private var running = false
    private var onDone: (() -> Unit)? = null
    private val finish = Runnable {
        if (running) {
            running = false
            invalidate()
            val done = onDone
            onDone = null
            done?.invoke()
        }
    }

    /** Sayıyor mu; dokunuşla durdurulduysa ya da süre dolduysa false. */
    val isRunning: Boolean get() = running

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun start(durationMs: Long, onDone: () -> Unit) {
        main.removeCallbacks(finish)
        duration = max(1L, durationMs)
        startedAt = SystemClock.uptimeMillis()
        running = true
        this.onDone = onDone
        main.postDelayed(finish, duration)
        invalidate()
    }

    /** Sayacı durdurur ve çizgiyi gizler; [start]'taki iş çalışmaz. */
    fun cancel() {
        running = false
        onDone = null
        main.removeCallbacks(finish)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = OverlayStyle.dp(context, 3)
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(max(height, suggestedMinimumHeight), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        // Durdurulan sayaç donmuş bir çizgi olarak kalmasın: kart artık kapanmayacak.
        if (!running) return
        val r = height / 2f
        paint.color = trackColor
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, r, r, paint)
        val elapsed = SystemClock.uptimeMillis() - startedAt
        val remaining = (1f - elapsed.toFloat() / duration).coerceIn(0f, 1f)
        paint.color = color
        val right = width * remaining
        if (layoutDirection == LAYOUT_DIRECTION_RTL) rect.set(width - right, 0f, width.toFloat(), height.toFloat())
        else rect.set(0f, 0f, right, height.toFloat())
        canvas.drawRoundRect(rect, r, r, paint)
        // Animasyon kapalıysa saniyede bir adım: akan hareket yok ama kalan süre yine görünür.
        if (OverlayStyle.animationScale(context) == 0f) postInvalidateDelayed(1_000L) else postInvalidateOnAnimation()
    }
}

/** Yükleniyor: sırayla yanıp sönen üç nokta, paletin soluk renginde. */
@SuppressLint("ViewConstructor")
private class LoadingDotsView(context: Context, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val baseAlpha = android.graphics.Color.alpha(color)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(OverlayStyle.dp(context, 30), widthMeasureSpec),
            resolveSize(OverlayStyle.dp(context, 12), heightMeasureSpec),
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isShown) start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        // Gizlenen göstergenin boşuna kare çizmesin.
        if (isVisible && isAttachedToWindow) start() else stop()
    }

    private fun start() {
        if (animator != null || OverlayStyle.animationScale(context) == 0f) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val r = 3f * d
        val gap = 10f * d
        val total = 2 * gap + 2 * r
        val startX = (width - total) / 2f + r
        val still = animator == null
        for (i in 0 until 3) {
            // Her nokta bir öncekinden biraz sonra tepe yapıyor; hareket yoksa üçü de yarı saydam.
            val wave = if (still) {
                0.5f
            } else {
                val t = ((phase - i * 0.18f) % 1f + 1f) % 1f
                if (t < 0.5f) t * 2f else (1f - t) * 2f
            }
            paint.alpha = ((0.3f + 0.7f * wave) * baseAlpha).toInt()
            canvas.drawCircle(startX + i * gap, height / 2f, r, paint)
        }
    }
}

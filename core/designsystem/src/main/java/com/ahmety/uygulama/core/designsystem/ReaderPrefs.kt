package com.ahmety.uygulama.core.designsystem

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Okuma zemini.
 *
 * Gece zemininin metni bilerek arayüzünkinden sönük: siyah üstüne beyaz
 * uzun okumada yoruyor, astigmatı olanlarda daha da beter. On birim
 * civarı bir karşıtlık düz yazı için doğru yer.
 */
enum class ReaderTheme(val label: String, val background: Color, val text: Color) {
    PAPER("Kâğıt", Color(0xFFFAF7F0), Color(0xFF22201C)),
    CREAM("Krem", Color(0xFFF3EADA), Color(0xFF2B2620)),
    NIGHT("Gece", Color(0xFF14161A), Color(0xFFC6C2BB)),
    INK("Mürekkep", Color(0xFF000000), Color(0xFFB9B5AE)),
}

/**
 * Okuma tercihleri. Kitap okuyucusuyla makale okuyucusu aynı ayarları
 * paylaşıyor: iki okuma ekranının farklı davranması için bir sebep yok.
 */
class ReaderPrefs(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var theme: ReaderTheme
        get() = runCatching { ReaderTheme.valueOf(prefs.getString(KEY_THEME, null) ?: "") }
            .getOrDefault(ReaderTheme.PAPER)
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var fontSizeSp: Int
        get() = prefs.getInt(KEY_FONT, DEFAULT_FONT).coerceIn(MIN_FONT, MAX_FONT)
        set(value) = prefs.edit().putInt(KEY_FONT, value.coerceIn(MIN_FONT, MAX_FONT)).apply()

    /** Sayfa kenarı. Satırın ne kadar uzayacağını da bu belirliyor. */
    var marginDp: Int
        get() = prefs.getInt(KEY_MARGIN, DEFAULT_MARGIN).coerceIn(MIN_MARGIN, MAX_MARGIN)
        set(value) = prefs.edit().putInt(KEY_MARGIN, value.coerceIn(MIN_MARGIN, MAX_MARGIN)).apply()

    /**
     * PDF'te yakınlaştırma oranı.
     *
     * Sayfanın kendi kenar boşlukları metnin parçası; onlardan kurtulmanın
     * tek yolu içeri girmek. Oran saklanıyor ki her sayfada ve her açılışta
     * yeniden ayarlamak gerekmesin.
     */
    var pdfZoom: Float
        get() = prefs.getFloat(KEY_ZOOM, 1f).coerceIn(MIN_ZOOM, MAX_ZOOM)
        set(value) = prefs.edit().putFloat(KEY_ZOOM, value.coerceIn(MIN_ZOOM, MAX_ZOOM)).apply()

    /**
     * PDF'te kenar boşluklarını otomatik kırpma.
     *
     * Varsayılan açık: kırpmanın kaybettireceği bir şey yok, kazandırdığı
     * şey ekranın üçte biri.
     */
    var pdfCrop: Boolean
        get() = prefs.getBoolean(KEY_CROP, true)
        set(value) = prefs.edit().putBoolean(KEY_CROP, value).apply()

    /** Kilitliyken parmak hareketi oranı değiştirmiyor. */
    var pdfZoomLocked: Boolean
        get() = prefs.getBoolean(KEY_ZOOM_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_ZOOM_LOCK, value).apply()

    /** PDF'in metin görünümü açık mı (yazı okuyucunun boyutunda akıyor). */
    var pdfTextMode: Boolean
        get() = prefs.getBoolean(KEY_TEXT_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_TEXT_MODE, value).apply()

    companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 5f

        const val MIN_FONT = 14
        const val MAX_FONT = 28
        const val DEFAULT_FONT = 18
        const val MIN_MARGIN = 12
        const val MAX_MARGIN = 48
        const val DEFAULT_MARGIN = 20

        private const val PREFS_NAME = "merkez_okuyucu"
        private const val KEY_THEME = "theme"
        private const val KEY_FONT = "font_sp"
        private const val KEY_MARGIN = "margin_dp"
        private const val KEY_ZOOM = "pdf_zoom"
        private const val KEY_ZOOM_LOCK = "pdf_zoom_kilit"
        private const val KEY_TEXT_MODE = "pdf_metin_gorunumu"
        private const val KEY_CROP = "pdf_kirp"
    }
}

/**
 * Görünüm penceresi: zemin, yazı boyutu, kenar boşluğu.
 *
 * Alt pencere ve açık perde: değişiklik arkadaki sayfada canlı görünsün,
 * "uygula"ya basıp sonucu görmek için pencereyi kapatmak gerekmesin.
 * Pencere okuma temasının renklerini giyiyor; Gece temasında beyaz bir
 * pencere gözü alıyordu.
 *
 * Boyut ve kenar her tam adımda bildiriliyor ([onFontSize], [onMargin]);
 * değerler eskisi gibi 1 ve 4'lük adımlarda kalıyor.
 *
 * @param themeOnly yalnız tema seçimi (PDF'te yazı boyutu ve kenar yok).
 */
@Composable
fun ReaderDisplayDialog(
    theme: ReaderTheme,
    fontSizeSp: Int,
    marginDp: Int,
    onTheme: (ReaderTheme) -> Unit,
    onFontSize: (Int) -> Unit,
    onMargin: (Int) -> Unit,
    onDismiss: () -> Unit,
    themeOnly: Boolean = false,
) {
    MaterialTheme(colorScheme = readerColorScheme(theme, MaterialTheme.colorScheme)) {
        MerkezSheet(onDismiss = onDismiss, title = "Görünüm", lightScrim = true, edgeToEdge = true) {
            SectionHeader("Tema", Modifier.padding(start = MerkezSpacing.xxs))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MerkezSpacing.gutter),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ReaderTheme.entries.forEach { option ->
                    ChoiceTile(
                        label = option.label,
                        selected = option == theme,
                        onClick = { onTheme(option) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(option.background),
                        ) {
                            Text("Aa", style = MerkezReadingType.body(20.sp), color = option.text)
                        }
                    }
                }
            }
            if (!themeOnly) {
                Box(Modifier.padding(horizontal = MerkezSpacing.xxs)) {
                    SettingsSliderRow(
                        title = "Yazı boyutu",
                        value = fontSizeSp.toFloat(),
                        onValueChange = { v ->
                            val n = v.roundToInt().coerceIn(ReaderPrefs.MIN_FONT, ReaderPrefs.MAX_FONT)
                            if (n != fontSizeSp) onFontSize(n)
                        },
                        valueRange = ReaderPrefs.MIN_FONT.toFloat()..ReaderPrefs.MAX_FONT.toFloat(),
                        valueLabel = { fontSizeWord(it.roundToInt()) },
                        startLabel = "Küçük",
                        endLabel = "Büyük",
                        step = 1f,
                        preview = { Text("Örnek metin", style = MerkezReadingType.body(fontSizeSp.sp)) },
                    )
                }
                Box(Modifier.padding(horizontal = MerkezSpacing.xxs)) {
                    SettingsSliderRow(
                        title = "Kenar boşluğu",
                        value = marginDp.toFloat(),
                        onValueChange = { v ->
                            val n = v.roundToInt().coerceIn(ReaderPrefs.MIN_MARGIN, ReaderPrefs.MAX_MARGIN)
                            if (n != marginDp) onMargin(n)
                        },
                        valueRange = ReaderPrefs.MIN_MARGIN.toFloat()..ReaderPrefs.MAX_MARGIN.toFloat(),
                        valueLabel = {
                            MerkezFormat.word(
                                it.roundToInt(),
                                ReaderPrefs.MIN_MARGIN..ReaderPrefs.MAX_MARGIN,
                                listOf("Dar", "Orta", "Geniş", "Çok geniş"),
                            )
                        },
                        startLabel = "Dar",
                        endLabel = "Geniş",
                        step = 4f,
                    )
                }
            }
        }
    }
}

/** Yazı boyutu sayı yerine kelimeyle: '18 sp' kullanıcıya bir şey söylemiyor. */
private fun fontSizeWord(size: Int): String = when {
    size <= 15 -> "Küçük"
    size <= 19 -> "Orta"
    size <= 23 -> "Büyük"
    else -> "Çok büyük"
}

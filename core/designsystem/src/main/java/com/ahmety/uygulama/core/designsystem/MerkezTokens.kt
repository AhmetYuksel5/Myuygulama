package com.ahmety.uygulama.core.designsystem

import com.ahmety.uygulama.core.model.HighlightColor

/**
 * Uygulamanın bütün renk değerleri, tek yerde ve Compose'suz.
 *
 * Neden düz `Int`: aynı renkleri Compose teması, View ile çizilen
 * overlay'ler, bildirimler ve Glance widget'ı okuyor. Önceden her biri kendi
 * kopyasını tutuyordu ve "üç ayrı mavi, dört ayrı kırmızı" böyle doğdu.
 * Compose tarafı bunları [Theme.kt] içinde `Color(...)`'a çeviriyor; View
 * tarafı doğrudan kullanıyor. Yeni bir renk gerekirse buraya eklenir,
 * çağıran dosyaya yazılmaz.
 */
object MerkezTokens {

    /** Açık tema şeması: ılık kâğıt zemin, derin çivit. */
    object Light {
        val primary = 0xFF4B3FD6.toInt()
        val onPrimary = 0xFFFFFFFF.toInt()
        val primaryContainer = 0xFFE4E0FF.toInt()
        val onPrimaryContainer = 0xFF171067.toInt()

        // Seçili çip, alt çubuk göstergesi ve tonlu düğme bu aileden boyanıyor.
        // Amber iken "seçili" ile "uyarı" aynı renge düşüyordu; düşük
        // doygunluklu çivit markanın rengini taşıyor, amber uyarıya kalıyor.
        val secondary = 0xFF5C5878.toInt()
        val onSecondary = 0xFFFFFFFF.toInt()
        val secondaryContainer = 0xFFE6E3F5.toInt()
        val onSecondaryContainer = 0xFF1D1A33.toInt()

        val tertiary = 0xFF106B62.toInt()
        val onTertiary = 0xFFFFFFFF.toInt()
        val tertiaryContainer = 0xFFB6F0E5.toInt()
        val onTertiaryContainer = 0xFF00201C.toInt()
        val background = 0xFFFBF9F5.toInt()
        val onBackground = 0xFF1C1B1A.toInt()
        val surface = 0xFFFBF9F5.toInt()
        val onSurface = 0xFF1C1B1A.toInt()
        val surfaceVariant = 0xFFE8E3DA.toInt()
        val onSurfaceVariant = 0xFF55524D.toInt()
        val surfaceContainerLowest = 0xFFFFFFFF.toInt()
        val surfaceContainerLow = 0xFFF6F3ED.toInt()
        val surfaceContainer = 0xFFF1EDE6.toInt()
        val surfaceContainerHigh = 0xFFEBE7DF.toInt()
        val surfaceContainerHighest = 0xFFE5E0D7.toInt()
        val surfaceDim = 0xFFDED9D0.toInt()
        val surfaceBright = 0xFFFFFFFF.toInt()
        val outline = 0xFF86827B.toInt()
        val outlineVariant = 0xFFE9E4DA.toInt()
        val error = 0xFFB3261E.toInt()
        val onError = 0xFFFFFFFF.toInt()
        val errorContainer = 0xFFFFDAD5.toInt()
        val onErrorContainer = 0xFF410E0B.toInt()
        val inversePrimary = 0xFFB9B2FF.toInt()
        val inverseSurface = 0xFF31302E.toInt()
        val inverseOnSurface = 0xFFF4F0EA.toInt()
    }

    /** Koyu tema şeması: serin mürekkep zemin, açık çivit. */
    object Dark {
        val primary = 0xFFB9B2FF.toInt()
        val onPrimary = 0xFF251C86.toInt()
        val primaryContainer = 0xFF3A2FB0.toInt()
        val onPrimaryContainer = 0xFFE4E0FF.toInt()

        // Açık temadaki gerekçe: seçili = marka, amber = uyarı.
        val secondary = 0xFFC8C4E4.toInt()
        val onSecondary = 0xFF2F2C46.toInt()
        val secondaryContainer = 0xFF3F3C58.toInt()
        val onSecondaryContainer = 0xFFE6E3F5.toInt()

        val tertiary = 0xFF6FD8C8.toInt()
        val onTertiary = 0xFF00382F.toInt()
        val tertiaryContainer = 0xFF005046.toInt()
        val onTertiaryContainer = 0xFFB6F0E5.toInt()
        val background = 0xFF101216.toInt()
        val onBackground = 0xFFE6E3DE.toInt()
        val surface = 0xFF101216.toInt()
        val onSurface = 0xFFE6E3DE.toInt()
        val surfaceVariant = 0xFF3A3D45.toInt()
        val onSurfaceVariant = 0xFFB7B3AC.toInt()
        val surfaceContainerLowest = 0xFF0A0C0F.toInt()
        val surfaceContainerLow = 0xFF16181D.toInt()
        val surfaceContainer = 0xFF1A1D23.toInt()
        val surfaceContainerHigh = 0xFF232630.toInt()
        val surfaceContainerHighest = 0xFF2C3038.toInt()
        val surfaceDim = 0xFF0C0E11.toInt()
        val surfaceBright = 0xFF363A43.toInt()
        val outline = 0xFF7C7972.toInt()
        val outlineVariant = 0xFF2A2D35.toInt()
        val error = 0xFFFFB4AB.toInt()
        val onError = 0xFF690005.toInt()
        val errorContainer = 0xFF93000A.toInt()
        val onErrorContainer = 0xFFFFDAD6.toInt()
        val inversePrimary = 0xFF4B3FD6.toInt()
        val inverseSurface = 0xFFE6E3DE.toInt()
        val inverseOnSurface = 0xFF2A2D31.toInt()
    }

    /**
     * Material şemasında karşılığı olmayan anlamlar (başarı, uyarı, kalem,
     * karar). Ekranlar bunları elle `Color(0x…)` yazarak buluyordu; her
     * ekranda başka bir yeşil çıkıyordu.
     */
    object ExtendedLight {
        val success = 0xFF2E7D32.toInt()
        val onSuccess = 0xFFFFFFFF.toInt()
        val successContainer = 0xFFDCEFD9.toInt()
        val onSuccessContainer = 0xFF0F3D14.toInt()
        val warning = 0xFF8A5A00.toInt()
        val onWarning = 0xFFFFFFFF.toInt()
        val warningContainer = 0xFFFFE1BE.toInt()
        val onWarningContainer = 0xFF3A1F00.toInt()
        val penWord = 0xFF1565C0.toInt()
        // Hata kırmızısından ayrı: kırmızı kalem bir işaret, bir arıza değil.
        val penPhrase = 0xFFC62828.toInt()
        val decisionLearned = 0xFF1565C0.toInt()
        val decisionStudied = 0xFF2E7D32.toInt()
        val decisionLater = 0xFF8A5A00.toInt()
        val decisionIgnored = 0xFF6F6B65.toInt()
        val streak = warning
        val call = Fixed.CALL
        val whatsapp = Fixed.WHATSAPP
        val onFill = Fixed.ON_FILL
    }

    object ExtendedDark {
        val success = 0xFF81C995.toInt()
        val onSuccess = 0xFF0F3D14.toInt()
        val successContainer = 0xFF1F3B26.toInt()
        val onSuccessContainer = 0xFFDCEFD9.toInt()
        val warning = 0xFFF2B65C.toInt()
        val onWarning = 0xFF3A1F00.toInt()
        val warningContainer = 0xFF4A3000.toInt()
        val onWarningContainer = 0xFFFFE1BE.toInt()
        val penWord = 0xFF90CAF9.toInt()
        val penPhrase = 0xFFFF8A80.toInt()
        val decisionLearned = 0xFF90CAF9.toInt()
        val decisionStudied = 0xFF81C995.toInt()
        val decisionLater = 0xFFF2B65C.toInt()
        // #616161 koyu yüzeyde 2,4:1 kalıyordu; bu ton okunur.
        val decisionIgnored = 0xFFA8A49D.toInt()
        val streak = warning
        val call = Fixed.CALL
        val whatsapp = Fixed.WHATSAPP
        val onFill = Fixed.ON_FILL
    }

    /**
     * İşaretleme renkleri. Seçicideki nokta ile sayfadaki iz aynı tondan
     * gelsin diye tek kaynak: önceden seçicide doygun mavi, sayfada soluk
     * mavi vardı ve kullanıcı ikisini aynı renk olarak eşleyemiyordu.
     */
    object Highlight {
        val yellow = 0xFFFFE082.toInt()
        val blue = 0xFF90CAF9.toInt()
        val green = 0xFFA5D6A7.toInt()
        val red = 0xFFEF9A9A.toInt()

        // Koyu sayfada açık ton yazıyı boğuyor; aynı rengin karanlık hâli.
        val yellowDark = 0xFF4A3A12.toInt()
        val blueDark = 0xFF123553.toInt()
        val greenDark = 0xFF14401F.toInt()
        val redDark = 0xFF4A1830.toInt()

        fun dot(color: HighlightColor): Int = when (color) {
            HighlightColor.YELLOW -> yellow
            HighlightColor.BLUE -> blue
            HighlightColor.GREEN -> green
            HighlightColor.RED -> red
        }

        fun mark(color: HighlightColor, darkPage: Boolean): Int =
            if (!darkPage) {
                dot(color)
            } else {
                when (color) {
                    HighlightColor.YELLOW -> yellowDark
                    HighlightColor.BLUE -> blueDark
                    HighlightColor.GREEN -> greenDark
                    HighlightColor.RED -> redDark
                }
            }
    }

    /**
     * Koyu overlay paleti. Saydamlıklar bilerek: kart arkasındaki uygulamayı
     * hafifçe gösteriyor ki "bu bir pencere, uygulama değil" anlaşılsın.
     */
    object OverlayDark {
        val surface = 0xF7232630.toInt()
        val surfaceInner = 0x0FFFFFFF
        val field = 0x14FFFFFF
        val stroke = 0x1FFFFFFF
        val onSurface = 0xFFE6E3DE.toInt()
        val muted = 0xB8E6E3DE.toInt()
        val hint = 0x99E6E3DE.toInt()
        val accent = 0xFFB9B2FF.toInt()
        val onAccent = 0xFF251C86.toInt()
        val accentContainer = 0x33B9B2FF
        val onAccentContainer = 0xFFE4E0FF.toInt()
        val success = 0xFF81C995.toInt()
        val warning = 0xFFF2B65C.toInt()
        val danger = 0xFFFFB4AB.toInt()
        val scrim = 0x99000000.toInt()
        val ripple = 0x33FFFFFF
    }

    object OverlayLight {
        val surface = 0xFAFBF9F5.toInt()
        val surfaceInner = 0xFFF1EDE6.toInt()
        val field = 0xFFEBE7DF.toInt()
        val stroke = 0x1F1C1B1A
        val onSurface = 0xFF1C1B1A.toInt()
        val muted = 0xFF55524D.toInt()
        val hint = 0xFF6F6B65.toInt()
        val accent = 0xFF4B3FD6.toInt()
        val onAccent = 0xFFFFFFFF.toInt()
        val accentContainer = 0xFFE4E0FF.toInt()
        val onAccentContainer = 0xFF171067.toInt()
        val success = 0xFF2E7D32.toInt()
        val warning = 0xFF8A5A00.toInt()
        val danger = 0xFFB3261E.toInt()
        val scrim = 0x66000000
        val ripple = 0x1F000000
    }

    /**
     * Temadan bağımsız dolgu renkleri. Ara, WhatsApp ve Durdur düğmeleri
     * gece de gündüz de aynı rengi taşımalı: kullanıcı onları renginden
     * tanıyor. WhatsApp için #128C7E değil #075E54: beyaz yazı ilkinde
     * 4,1:1'de kalıyordu.
     */
    object Fixed {
        val CALL = 0xFF2E7D32.toInt()
        val WHATSAPP = 0xFF075E54.toInt()
        val SMS = 0xFF3C4043.toInt()
        val DANGER = 0xFFB3261E.toInt()
        val ON_FILL = 0xFFFFFFFF.toInt()
    }
}

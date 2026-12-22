package com.ahmety.uygulama.feature.habits

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ahmety.uygulama.core.designsystem.MerkezPalette
import com.ahmety.uygulama.core.designsystem.MerkezTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Alışkanlığın rengi iki temada da zemininden ayrılıyor mu. */
class HabitColorTest {

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    @Test
    fun `her renk iki temada zeminden ayriliyor`() {
        val themes = listOf(
            Color(MerkezTokens.Light.surfaceVariant) to Color(MerkezTokens.Light.onSurface),
            Color(MerkezTokens.Dark.surfaceVariant) to Color(MerkezTokens.Dark.onSurface),
        )
        themes.forEach { (background, toward) ->
            MerkezPalette.accentColors.forEach { accent ->
                assertTrue(contrast(accent.readableOn(background, toward), background) >= 3f)
            }
        }
    }

    @Test
    fun `zaten okunan renk degismiyor`() {
        assertEquals(Color.Black, Color.Black.readableOn(Color.White, Color.Black))
    }
}

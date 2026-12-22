package com.ahmety.uygulama.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ortak parçaların hesap yapan kısımları; çizim gerektirmeyenler. */
class KitLogicTest {

    @Test
    fun `aramada büyük küçük ve Türkçe harf farkı yok sayılır`() {
        assertEquals("instagram", MerkezFormat.fold("Instagram"))
        assertEquals("istanbul", MerkezFormat.fold("İSTANBUL"))
        assertEquals("isik", MerkezFormat.fold("Işık"))
        assertEquals("cagri gunlugu", MerkezFormat.fold("Çağrı Günlüğü"))
        assertEquals("hala", MerkezFormat.fold("Hâlâ"))
        // "İ" iki karakter hâlinde de (I + birleşik nokta) aynı sonuca varmalı.
        assertEquals("izmir", MerkezFormat.fold("I\u0307zmir"))
    }

    @Test
    fun `kaydırıcı ortaya yapışır ama düğmeler ortadan uzaklaşabilir`() {
        val range = -100f..100f
        assertEquals(0f, snapValue(1f, range, 1f), 0.0001f)
        assertEquals(1f, snapValue(1f, range, 1f, magnet = false), 0.0001f)
        assertEquals(-1f, snapValue(-1f, range, 1f, magnet = false), 0.0001f)
    }

    @Test
    fun `kaydırıcı adıma yuvarlar ve aralıkta kalır`() {
        assertEquals(15f, snapValue(14f, 0f..100f, 5f), 0.0001f)
        assertEquals(100f, snapValue(140f, 0f..100f, 5f), 0.0001f)
        // Adım aralığa tam bölünmüyorsa üst uç yine ulaşılabilir ve aşılmaz.
        assertTrue(snapValue(10f, 1f..10f, 4f) <= 10f)
        // Sıfır adım: serbest.
        assertEquals(3.7f, snapValue(3.7f, 0f..10f, 0f), 0.0001f)
        // Simetrik olmayan aralıkta sıfıra yapışma yok.
        assertEquals(1f, snapValue(1f, 0f..100f, 1f), 0.0001f)
    }

    @Test
    fun `büyük resim gereken boya inmeden küçültülerek açılır`() {
        assertEquals(1, sampleSize(800, 600, 1024))
        assertEquals(1, sampleSize(2000, 600, 1024))
        assertEquals(2, sampleSize(2048, 600, 1024))
        assertEquals(4, sampleSize(3000, 4096, 1024))
        // Küçültülmüş hâli istenen boyun altına düşmemeli.
        listOf(1500, 3000, 6000, 12000).forEach { edge ->
            assertTrue(edge / sampleSize(edge, 100, 1024) >= minOf(edge, 1024))
        }
    }

    @Test
    fun `açık vurgu rengi beyaz sayfada okunur olana kadar koyulaşır`() {
        fun contrast(a: Color, b: Color): Float {
            val hi = maxOf(a.luminance(), b.luminance())
            val lo = minOf(a.luminance(), b.luminance())
            return (hi + 0.05f) / (lo + 0.05f)
        }
        val amber = Color(0xFFFFB300)
        assertTrue(contrast(amber, Color.White) < 3f)
        assertTrue(contrast(readableAccent(amber, Color.White), Color.White) >= 2.95f)
        // Zaten okunan renk olduğu gibi kalır.
        val terracotta = Color(0xFFC96442)
        assertEquals(terracotta, readableAccent(terracotta, Color.White))
    }

    @Test
    fun `her tema düğme ve yazı renklerinde okunur kalır`() {
        fun contrast(a: Color, b: Color): Float {
            val hi = maxOf(a.luminance(), b.luminance())
            val lo = minOf(a.luminance(), b.luminance())
            return (hi + 0.05f) / (lo + 0.05f)
        }
        val weak = mutableListOf<String>()
        for (tone in SurfaceTone.entries) for (mv in DesignMovement.entries) for (accent in AccentPreset.entries) for (weight in ColorWeight.entries) {
            val c = buildColorScheme(ThemeConfig(tone, mv, accent, weight), systemDark = false)
            fun check(name: String, fg: Color, bg: Color, min: Float) {
                val r = contrast(fg, bg)
                if (r < min) weak += "$tone/$mv/$accent/$weight $name %.2f".format(r)
            }
            check("yazı", c.onBackground, c.background, 7f)
            check("kart yazısı", c.onSurface, c.surfaceContainer, 7f)
            check("soluk yazı", c.onSurfaceVariant, c.surfaceContainer, 4.5f)
            check("tonlu düğme", c.onSecondaryContainer, c.secondaryContainer, 4.5f)
            check("seçili kap", c.onPrimaryContainer, c.primaryContainer, 4.5f)
            check("dolu düğme", c.onPrimary, c.primary, 3f)
            check("vurgu", c.primary, c.background, 2.7f)
        }
        assertTrue("${weak.size} zayıf:\n" + weak.take(40).joinToString("\n"), weak.isEmpty())
    }
}

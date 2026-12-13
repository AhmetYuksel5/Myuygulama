package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.ReaderTheme
import com.ahmety.uygulama.core.designsystem.markRanges
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** V10: görünüş katmanı metni/konumları bozmuyor, renkler her temada okunuyor, eksik görünüşte çökmüyor. */
class PdfTextStyleV10Test {

    private fun contrast(a: Int, b: Int): Float {
        val la = luminanceOf(a); val lb = luminanceOf(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    @Test
    fun v10_readableInk_everyTheme() {
        val colors = listOf(0xFF0000FF.toInt(), 0xFFFF0000.toInt(), 0xFF1F4E79.toInt(), 0xFFFFFF66.toInt(),
            0xFF00FF00.toInt(), 0xFF000080.toInt(), 0xFFFFC000.toInt(), 0xFF7030A0.toInt(), 0xFF92D050.toInt())
        val greys = listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF808080.toInt(), 0xFF222222.toInt(), 0xFFEEEEEE.toInt())
        ReaderTheme.values().forEach { theme ->
            val bg = theme.background.toArgb()
            greys.forEach { assertNull("$theme grey ${Integer.toHexString(it)}", readableInk(it, bg)) }
            colors.forEach { c ->
                val ink = readableInk(c, bg)
                if (ink != null) {
                    assertTrue("$theme ${Integer.toHexString(c)} -> ${Integer.toHexString(ink)}", contrast(ink, bg) >= 4.5f)
                    assertEquals(0xFF, ink ushr 24)
                }
            }
            // Saf mavi/kırmızı her temada renkli kalmalı (düşürülmemeli).
            assertTrue("$theme blue", readableInk(0xFF0000FF.toInt(), bg) != null)
            assertTrue("$theme red", readableInk(0xFFFF0000.toInt(), bg) != null)
        }
        // Alfa taşıyan / alfasız renk girişi de çökmeden.
        readableInk(0x000000FF, ReaderTheme.NIGHT.background.toArgb())
    }

    @Test
    fun v10_spanStyles_neverCrash_andStayInText() {
        val rnd = Random(10)
        val pool = listOf(PdfRunStyle(11f), PdfRunStyle(11f, bold = true), PdfRunStyle(11f, italic = true),
            PdfRunStyle(11f, color = 0xFF0000FF.toInt()), PdfRunStyle(16f, bold = true), PdfRunStyle(0f), PdfRunStyle(Float.NaN))
        val words = listOf("Bir", "iki", "üç-", "dört", "ﬁnal", "  ", "—", "Ne zaman:", "x", "", "ab­cd", "1.", "•")
        repeat(400) {
            var y = 0.1f
            val lines = List(rnd.nextInt(0, 9)) {
                val text = List(rnd.nextInt(0, 6)) { words.random(rnd) }.joinToString(" ")
                val runs = List(rnd.nextInt(0, 4)) {
                    val a = rnd.nextInt(-3, text.length + 4); val b = rnd.nextInt(-3, text.length + 4)
                    PdfRun(a, b, pool.random(rnd))
                }
                y += 0.02f
                PdfLine(text, 0.1f, y - 0.012f, rnd.nextFloat() * 0.8f + 0.15f, y, if (rnd.nextBoolean()) 11f else 0f,
                    bold = rnd.nextBoolean(), runs = runs)
            }
            for (source in PdfLineSource.values()) {
                val page = pdfPageOf(lines, source)
                page.forEach { p ->
                    assertTrue(p.look.heading in 0..2)
                    p.look.spans.forEach { s ->
                        assertTrue("$s in ${p.text.length}", s.start in 0..s.end && s.end <= p.text.length)
                    }
                    ReaderTheme.values().forEach { t -> pdfSpanStyles(p.look, t.background.toArgb()) }
                }
                // Görünüşsüz satırlarda metin eskisiyle aynı.
                assertEquals(pdfParagraphsOf(lines.map { it.copy(runs = emptyList()) }, source),
                    pdfPageOf(lines.map { it.copy(runs = emptyList()) }, source).map { it.text })
            }
        }
    }

    @Test
    fun v10_uniformRuns_textIdenticalToPlain() {
        val rnd = Random(7)
        val words = listOf("okuyucu", "işi", "yarıda", "bırak-", "mışsa", "Ne", "zaman", "kullanılır:", "teknik.")
        repeat(200) {
            var y = 0.1f
            val style = PdfRunStyle(11f)
            val lines = List(rnd.nextInt(1, 10)) {
                val text = List(rnd.nextInt(1, 8)) { words.random(rnd) }.joinToString(" ")
                y += if (rnd.nextInt(5) == 0) 0.04f else 0.0185f
                PdfLine(text, 0.1f, y - 0.012f, 0.9f, y, 11f, runs = listOf(PdfRun(0, text.length, style)))
            }
            assertEquals(pdfParagraphsOf(lines.map { it.copy(runs = emptyList()) }), pdfPageOf(lines).map { it.text })
        }
    }

    @Test
    fun v10_savedMarkInMergedParagraph_reanchorsAfterSplit() {
        val heading = "2. İknadan Önceki An Teknik 4: Yarım bırakılan iş, devam etme isteği"
        val bodyText = "Ne zaman kullanılır: okuyucu bir işi yarıda bırakmışsa bu teknik işe yarar."
        val merged = "$heading $bodyText"
        val word = "yarıda"
        val oldStart = merged.indexOf(word)
        val saved = DocRange(DocPos(0, oldStart), DocPos(0, oldStart + word.length))
        val after = listOf(heading, bodyText)
        val ranges = markRanges(after, mapOf(word to 1), mapOf(word to listOf(saved)))
        val s = bodyText.indexOf(word)
        assertEquals(1, ranges[1].size)
        assertEquals(s, ranges[1][0].range.first)
        assertTrue(ranges[0].isEmpty())
    }
}

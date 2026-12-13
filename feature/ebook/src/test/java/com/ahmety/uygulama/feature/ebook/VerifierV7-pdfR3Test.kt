package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markAtTap
import com.ahmety.uygulama.core.designsystem.markRanges
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Doğrulayıcı V7-pdf, üçüncü tur: bozuk kayıtlı yerler (negatif, taşan, ters) hiçbir yolda çökertmemeli. */
class VerifierV7PdfR3Test {
    private val words = listOf("bir", "kitap", "the", "ve", "o", "Haus", "kapı", "مرحبا")

    @Test
    fun bozukYerler_hicCokmez_boyamaSinirlarIcinde() {
        val r = Random(11)
        repeat(4000) {
            val texts: List<String?> = List(r.nextInt(0, 8)) {
                if (r.nextInt(8) == 0) null else (0 until r.nextInt(0, 12)).joinToString(" ") { words[r.nextInt(words.size)] }
            }
            val word = words[r.nextInt(words.size)]
            val key = highlightKey(word)
            fun rp() = DocPos(r.nextInt(-2, 10), r.nextInt(-5, 80))
            val places = List(r.nextInt(0, 6)) {
                val a = rp(); val b = rp()
                if (r.nextBoolean()) DocRange(a, b) else DocRange(minOf(a, b), maxOf(a, b))
            }
            places.forEach { docText(texts, it) }
            val marks = markRanges(texts, mapOf(key to 1), mapOf(key to places), mapOf(key to places.associateWith { 2 }))
            marks.forEachIndexed { p, spans ->
                val len = texts[p]?.length ?: 0
                spans.forEach { s -> assertTrue("$texts $places $s", s.range.first >= 0 && s.range.last < len) }
                markAtTap(spans, (0..len).toList())
            }
        }
    }
}

package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerLinksTest {
    @Test fun markdownBaglantiAdiylaGorunur() {
        val r = AnswerLinks.parse("Bak: [Resmî site](https://www.turkiye.gov.tr/x) buradan.")
        assertEquals("Bak: Resmî site buradan.", r.text)
        assertEquals(listOf(AnswerLinks.Link(5, 15, "https://www.turkiye.gov.tr/x")), r.links)
    }

    // Cümle sonundaki nokta adrese katılmasın.
    @Test fun ciplakAdresNoktalamasiz() {
        val r = AnswerLinks.parse("Adres https://example.com/a?b=1. Sonra www.ornek.com, bitti")
        assertEquals("Adres https://example.com/a?b=1. Sonra www.ornek.com, bitti", r.text)
        assertEquals(listOf("https://example.com/a?b=1", "https://www.ornek.com"), r.links.map { it.url })
        assertEquals("https://example.com/a?b=1", r.text.substring(r.links[0].start, r.links[0].end))
    }

    @Test fun baglantisizMetinAyni() {
        val r = AnswerLinks.parse("Hiç adres yok.")
        assertEquals("Hiç adres yok.", r.text)
        assertEquals(0, r.links.size)
    }
}

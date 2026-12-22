package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.penFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordListFileTest {

    @Test
    fun `alintiyla baslayan cumle kesilmiyor`() {
        val parsed = WordListFile.parse("Liste\n\"Hold on,\" he said.\n\"choker\",kolye\n\"plump\";dolgun")
        assertEquals(listOf("\"Hold on,\" he said.", "choker", "plump"), parsed?.entries)
    }

    @Test
    fun `turkce karakterler her kayit biciminden dogru geliyor`() {
        val text = "Şiir\nığdır\nçöğüş"
        assertEquals(text, decodeWordList(text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, decodeWordList(text.toByteArray(charset("windows-1254"))))
        assertEquals(text, decodeWordList(byteArrayOf(-1, -2) + text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(text, decodeWordList(byteArrayOf(-2, -1) + text.toByteArray(Charsets.UTF_16BE)))
    }

    @Test
    fun `metin olmayan dosya liste sayilmiyor`() {
        assertNull(decodeWordList("%PDF-1.7 abc".toByteArray()))
        assertNull(decodeWordList(byteArrayOf(0x50, 0x4B, 3, 4, 20)))
        assertNull(decodeWordList(byteArrayOf(65, 0, 1, 66)))
    }

    @Test
    fun `ilk satir listenin adi`() {
        val parsed = WordListFile.parse("COSY\nchoker\nplump flesh")
        assertEquals("COSY", parsed?.name)
        assertEquals(listOf("choker", "plump flesh"), parsed?.entries)
    }

    @Test
    fun `tirnakli ve tirnaksiz ayni sonucu veriyor`() {
        val quoted = WordListFile.parse("\"COSY\"\n\"choker\"\n\"plump flesh\"")
        val plain = WordListFile.parse("COSY\nchoker\nplump flesh")
        assertEquals(plain, quoted)
    }

    @Test
    fun `cumle icindeki virgul maddeyi bolmuyor`() {
        // Virgülden bölseydik bu satır üç maddeye ayrılırdı.
        val parsed = WordListFile.parse("Liste\n\"The truth is, probably, an inconvenience.\"")
        assertEquals(listOf("The truth is, probably, an inconvenience."), parsed?.entries)
    }

    @Test
    fun `metnin icindeki tirnak korunuyor`() {
        // CSV'de tırnak içindeki tırnak iki kez yazılıyor.
        val parsed = WordListFile.parse("Liste\n\"She said \"\"no\"\" twice.\"")
        assertEquals(listOf("She said \"no\" twice."), parsed?.entries)
    }

    @Test
    fun `bos satirlar ve tekrarlar atiliyor`() {
        val parsed = WordListFile.parse("Liste\n\nchoker\n\nChoker\n  \nedge\n")
        assertEquals(listOf("choker", "edge"), parsed?.entries)
    }

    @Test
    fun `tek satirlik dosya liste sayilmiyor`() {
        assertNull(WordListFile.parse("COSY"))
        assertNull(WordListFile.parse(""))
    }

    @Test
    fun `tek kelime mavi digerleri kirmizi`() {
        // Aynı kural üç kapıdan giriyor: yüklenen liste, dışarıdan
        // paylaşılan metin ve kitapta elle işaretleme.
        assertEquals(HighlightColor.BLUE, penFor("choker"))
        assertEquals(HighlightColor.RED, penFor("plump flesh"))
        assertEquals(HighlightColor.RED, penFor("I will hold you to that."))
    }
}

package com.ahmety.uygulama.feature.gestures.wacevirmen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WaCevirmenLogicTest {

    private fun keys(vararg k: Pair<AiProvider, String>): (AiProvider) -> String = { k.toMap()[it].orEmpty() }

    @Test
    fun `yalniz gemini anahtari varsa gemini kullaniliyor`() {
        val c = ModelChooser.choose(AiProvider.CLAUDE, null, "", keys(AiProvider.GEMINI to "g-anahtar"))
        assertEquals(AiProvider.GEMINI, c.provider)
        assertEquals(AiProvider.GEMINI.defaultModel, c.model)
        assertEquals("g-anahtar", c.key)
    }

    @Test
    fun `secili servisin anahtari varsa secim degismiyor`() {
        val all = keys(AiProvider.CLAUDE to "c", AiProvider.GEMINI to "g")
        val c = ModelChooser.choose(AiProvider.GEMINI, "gemini-3.8-flash", "", all)
        assertEquals(AiProvider.GEMINI, c.provider)
        assertEquals("gemini-3.8-flash", c.model)
        assertEquals("eski", ModelChooser.choose(AiProvider.CLAUDE, null, "eski", keys(AiProvider.GEMINI to "g")).key)
    }

    @Test
    fun `kapanan openai modeli yenisine donuyor`() {
        val c = ModelChooser.choose(AiProvider.OPENAI, "gpt-4o", "", keys(AiProvider.OPENAI to "o"))
        assertEquals("gpt-6.1-terra", c.model)
        assertFalse(AiProvider.OPENAI.models.any { it.first.startsWith("gpt-4") })
    }

    @Test
    fun `yarim mesaj silinmiyor taslak yenileniyor`() {
        assertEquals("Hello", ReplyBox.merge("", "", "Hello"))
        assertEquals("Merhaba\nHello", ReplyBox.merge("Merhaba", "", "Hello"))
        assertEquals("Hello there", ReplyBox.merge("Hello", "Hello", "Hello there"))
        assertEquals("Merhaba\nHi", ReplyBox.merge("Merhaba\nHello", "Hello", "Hi"))
        assertEquals("New text", ReplyBox.merge("Hello my dear", "Hello my friend", "New text"))
        // Kısa eski taslakla aynı başlayan kendi mesajı.
        assertEquals("Hello Ali, can we meet?\nYes", ReplyBox.merge("Hello Ali, can we meet?", "Hello!", "Yes"))
    }

    @Test
    fun `hata cumleleri turkce`() {
        assertEquals("Yapay zekâ anahtarı geçersiz", translateError(HttpStatusException(401, "API HTTP 401: invalid x-api-key")))
        assertEquals("Yapay zekâ anahtarı geçersiz", translateError(HttpStatusException(400, "API HTTP 400: API key not valid")))
        assertEquals("Çevrilemedi, yeniden dene", translateError(HttpStatusException(404, "API HTTP 404: not found")))
        assertEquals("İnternet bağlantısı yok", translateError(java.net.UnknownHostException("api.anthropic.com")))
        assertEquals("Bağlantı yavaş, cevap gelmedi", translateError(java.net.SocketTimeoutException("timeout")))
        assertEquals("Mesaj çok uzun, parça parça çevir.", translateError(IllegalStateException("Mesaj çok uzun, parça parça çevir.")))
    }
}

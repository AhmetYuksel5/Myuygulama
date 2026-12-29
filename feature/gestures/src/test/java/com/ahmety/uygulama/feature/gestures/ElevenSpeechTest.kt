package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Test

class ElevenSpeechTest {
    @Test fun nedenlerAyriliyor() {
        assertEquals("ElevenLabs hakkı bitti", ElevenSpeech.reason(401, """{"detail":{"status":"quota_exceeded"}}"""))
        assertEquals("ElevenLabs anahtarı kabul edilmedi", ElevenSpeech.reason(401, """{"detail":{"status":"invalid_api_key"}}"""))
        assertEquals("ElevenLabs cevap vermedi (500)", ElevenSpeech.reason(500, ""))
    }
}

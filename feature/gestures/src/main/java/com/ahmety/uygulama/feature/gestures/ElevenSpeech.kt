package com.ahmety.uygulama.feature.gestures

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File

/**
 * Kaydı ElevenLabs Scribe ile yazıya çevirir. Panelin santral dökümü de bu modeli kullanıyor;
 * OpenAI'den belirgin iyi (kullanıcı 2026-12-29: "çok daha güzel sonuçlar aldık").
 */
internal object ElevenSpeech {
    const val MODEL = "scribe_v3"
    private const val URL = "https://api.elevenlabs.io/v1/speech-to-text"

    /** [reason] ayar sayfasında gösterilen kısa neden. */
    class Failed(val code: Int, val reason: String) : IllegalStateException("ElevenLabs $code: $reason")

    fun transcribe(http: OkHttpClient, file: File, key: String): String = try {
        send(http, file, key, FULL)
    } catch (e: Failed) {
        // Ek seçeneklerden biri kabul edilmezse panelde denenmiş yalın istek.
        if (e.code != 400 && e.code != 422) throw e
        send(http, file, key, PLAIN)
    }

    private val PLAIN = listOf("model_id" to MODEL, "language_code" to "tur", "tag_audio_events" to "false")

    private val FULL = PLAIN + listOf(
        "secondary_language_codes" to "eng",
        "secondary_language_codes" to "ara",
        // "On dört otuz" değil 14.30 (kullanıcı 2026-12-29).
        "numbers_format" to "digits",
    )

    private fun send(http: OkHttpClient, file: File, key: String, fields: List<Pair<String, String>>): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            fields.forEach { (name, value) -> addFormDataPart(name, value) }
            addFormDataPart("file", file.name, file.asRequestBody("audio/wav".toMediaType()))
        }.build()
        val request = Request.Builder().url(URL).header("xi-api-key", key).post(body).build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw Failed(response.code, reason(response.code, text))
            return JSONObject(text).optString("text")
        }
    }

    /** Hak bitince de 401 geliyor; ayrımı cevabın içindeki kod yapıyor. */
    fun reason(code: Int, body: String): String = when {
        "quota_exceeded" in body || code == 402 -> "ElevenLabs hakkı bitti"
        code == 401 || code == 403 -> "ElevenLabs anahtarı kabul edilmedi"
        else -> "ElevenLabs cevap vermedi ($code)"
    }
}

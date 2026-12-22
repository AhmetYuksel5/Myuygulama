package com.ahmety.uygulama.feature.gestures.wacevirmen

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object LlmJsonParser {
    fun parseOutcome(raw: String, engineUsed: String): TranslationOutcome {
        val json = extractJsonObject(raw)
        val detected = json.optString("detectedLang", "en").trim().lowercase().ifEmpty { "en" }
        val langNameTr = json.optString("languageNameTr").trim().ifEmpty { LanguageMap.getNameTr(detected) }
        return TranslationOutcome(
            detectedLang = detected,
            languageNameTr = langNameTr,
            turkishTranslation = json.optString("turkishTranslation").trim(),
            replyInCustomerLanguage = json.optString("replyInCustomerLanguage").trim(),
            replyTurkishMeaning = json.optString("replyTurkishMeaning").trim(),
            engineUsed = engineUsed
        )
    }

    fun extractJsonObject(raw: String): JSONObject {
        val trimmed = raw.trim()
        return try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) {
                JSONObject(trimmed.substring(start, end + 1))
            } else {
                throw IllegalStateException("Çeviri okunamadı, yeniden dene.")
            }
        }
    }
}

class LlmApiEngine {

    fun runTurn(
        settings: AppSettings,
        messageText: String,
        customerName: String,
        chatContext: List<ChatTurn>,
        instruction: String? = null,
        currentReplyForeign: String? = null,
        currentReplyTurkish: String? = null,
        targetLang: String? = null,
        directTranslateOnly: Boolean = false,
        translateOnly: Boolean = false
    ): TranslationOutcome {
        val key = settings.apiKey.trim()
        require(key.isNotEmpty()) { "Yapay zekâ anahtarı girilmemiş" }

        val systemInstruction = buildSystemPrompt(
            settings,
            targetLang = targetLang,
            directTranslateOnly = directTranslateOnly,
            translateOnly = translateOnly && instruction.isNullOrBlank()
        )
        val userPrompt = buildUserPrompt(
            messageText = messageText,
            customerName = customerName,
            chatContext = chatContext,
            instruction = instruction,
            currentReplyForeign = currentReplyForeign,
            currentReplyTurkish = currentReplyTurkish,
            targetLang = targetLang,
            directTranslateOnly = directTranslateOnly,
            translateOnly = translateOnly && instruction.isNullOrBlank()
        )

        return if (settings.provider == AiProvider.GEMINI) {
            callGemini(settings, key, systemInstruction, userPrompt)
        } else if (settings.provider == AiProvider.CLAUDE) {
            callClaude(settings, key, systemInstruction, userPrompt)
        } else {
            callOpenAICompatible(settings, key, systemInstruction, userPrompt)
        }
    }

    internal fun buildSystemPrompt(
        settings: AppSettings,
        targetLang: String? = null,
        directTranslateOnly: Boolean = false,
        translateOnly: Boolean = false
    ): String {
        if (translateOnly) {
            // Gelen mesaj yalnız çevrilir; cevap taslağı "Cevap yaz"la ayrıca istenir.
            return buildString {
                appendLine("Sen WhatsApp'ta yabancı dilde gelen mesajları Türkçeye çeviren bir çevirmensin.")
                appendLine("Kurallar:")
                appendLine("- turkishTranslation alanında YALNIZCA 'SEÇİLEN MÜŞTERİ MESAJI' bölümündeki metni doğal ve eksiksiz Türkçeye çevir; sohbet geçmişini çeviriye katma.")
                appendLine("- detectedLang alanına mesajın dil kodunu, languageNameTr alanına dilin Türkçe adını yaz.")
                appendLine("- replyInCustomerLanguage ve replyTurkishMeaning alanlarını boş bırak (\"\"); cevap yazma.")
                appendLine("- Sadece geçerli JSON döndür.")
            }
        }
        if (directTranslateOnly) {
            val langCode = targetLang?.trim().orEmpty().ifEmpty { "en" }
            val langName = LanguageMap.getNameTr(langCode)
            return buildString {
                appendLine("Sen hassas bir çok dilli çevirmensin.")
                appendLine("Görevin YALNIZCA kullanıcının verdiği cümleyi $langName ($langCode) diline doğal, akıcı ve WhatsApp mesajı olarak göndermeye hazır şekilde birebir çevirmektir.")
                appendLine("Kurallar:")
                appendLine("- Önceki mesajlarla veya eski taslaklarla ASLA birleştirme, cümle ekleme veya çıkarma yapma.")
                appendLine("- detectedLang alanına '$langCode', languageNameTr alanına '$langName' yaz.")
                appendLine("- replyInCustomerLanguage alanına YALNIZCA kullanıcının verdiği cümlenin $langName dilindeki doğrudan çevirisini yaz.")
                appendLine("- replyTurkishMeaning alanına bu çevirinin net Türkçe karşılığını, turkishTranslation alanına kullanıcının orijinal metnini yaz.")
                appendLine("- Sadece geçerli JSON döndür.")
            }
        }
        // Kişisel kullanım (kullanıcı 2026-12-18: "işletme bilgileri olmasın, şahsi kullanıma
        // uygun"): işletme adı, web sitesi ve arkadaşın işine özel kurallar çıktı; yerine
        // kullanıcının cevaplarda bilinmesini istediği kendi bilgileri.
        return buildString {
            appendLine("Sen WhatsApp'ta yabancı dilde yazışan kullanıcının çok dilli yazışma asistanısın.")
            appendLine("Görevlerin:")
            appendLine("1) Karşı tarafın yabancı dildeki mesajını doğal, eksiksiz Türkçeye çevirmek.")
            appendLine("2) Karşı tarafın konuştuğu DİLDE (detectedLang) gönderilmeye hazır, akıcı ve nazik bir yanıt yazmak.")
            appendLine("3) Yazdığın yanıtın birebir Türkçe anlamını (replyTurkishMeaning) kullanıcıya göstermek.")
            appendLine("Varsayılan ton: ${settings.tone.label}.")
            if (settings.businessContext.isNotBlank()) {
                appendLine("Kullanıcının cevaplarda bilinmesini istediği bilgiler: ${settings.businessContext.trim()}")
            }
            appendLine("Kurallar:")
            appendLine("- turkishTranslation alanında YALNIZCA 'SEÇİLEN MÜŞTERİ MESAJI' bölümündeki metni eksiksiz Türkçeye çevir; önceki sohbet geçmişindeki üst mesajları veya kullanıcının ('Ben') yazdıklarını ASLA çeviriye katma.")
            appendLine("- Seçilen mesaj birden fazla baloncuktan oluşuyorsa (satır satır listelenmişse), hepsini eksiksiz çevir ve hepsine tek bir tutarlı, akıcı cevap üret.")
            appendLine("- Cevabı doğrudan karşı tarafın kendi dilinde yaz.")
            appendLine("- Verilmeyen fiyat/tarih/adres bilgisi uydurma; eksikse nazikçe sor veya kullanıcının talimatını uygula.")
            appendLine("- Sadece geçerli JSON döndür.")
        }
    }

    internal fun buildUserPrompt(
        messageText: String,
        customerName: String,
        chatContext: List<ChatTurn>,
        instruction: String?,
        currentReplyForeign: String?,
        currentReplyTurkish: String?,
        targetLang: String?,
        directTranslateOnly: Boolean = false,
        translateOnly: Boolean = false
    ): String {
        if (directTranslateOnly) {
            val langCode = targetLang?.trim().orEmpty().ifEmpty { "en" }
            val langName = LanguageMap.getNameTr(langCode)
            return buildString {
                appendLine("Hedef Dil: $langName ($langCode)")
                appendLine("DOĞRUDAN ÇEVRİLECEK METİN (YALNIZCA BUNU ÇEVİR, BAŞKA BİR ŞEYLE BİRLEŞTİRME):")
                appendLine("\"\"\"${instruction.orEmpty().ifBlank { messageText }}\"\"\"")
            }
        }
        return buildString {
            if (customerName.isNotBlank()) appendLine("Müşteri Adı: $customerName")
            if (chatContext.isNotEmpty()) {
                appendLine("\nArka Plan Sohbet Akışı (SADECE bağlam için — BUNLARI ÇEVİRME):")
                chatContext.takeLast(4).forEach { turn ->
                    appendLine("- ${if (turn.senderMe) "Ben" else "Müşteri"}: ${turn.text}")
                }
            }
            appendLine("\nSEÇİLEN MÜŞTERİ MESAJI (YALNIZCA BUNU ÇEVİR VE YANITLA):\n\"\"\"$messageText\"\"\"")
            if (!instruction.isNullOrBlank()) {
                appendLine("\nHedef Dil: ${targetLang ?: "Müşteri mesajının dili"}")
                if (!currentReplyForeign.isNullOrBlank()) appendLine("Mevcut Taslak Cevap: \"\"\"$currentReplyForeign\"\"\"")
                if (!currentReplyTurkish.isNullOrBlank()) appendLine("Mevcut Taslağın Türkçe Anlamı: \"\"\"$currentReplyTurkish\"\"\"")
                appendLine("\nKULLANICININ DÜZENLEME / EKLEME TALİMATI:\n\"\"\"$instruction\"\"\"")
                appendLine("ÖNEMLİ: Mevcut taslak cevabın doğru ve beğenilen kısımlarını (selamlama, nezaket ve bağlam akışını) koru; kullanıcının yazdığı ek bilgiyi, düzeltmeyi veya cümleyi mevcut taslak ile DOĞAL ŞEKİLDE HARMANLAYIP tek akıcı bir cevap oluştur. Türkçe anlamını (replyTurkishMeaning) da güncelleyip kullanıcının onayına sun.")
            } else if (translateOnly) {
                appendLine("\nBu mesajı yalnız Türkçeye çevir; cevap yazma.")
            } else {
                appendLine("\nBu mesajı Türkçeye çevir ve müşteriye gönderilmeye hazır cevabı müşterinin dilinde oluştur.")
            }
        }
    }

    private fun callGemini(
        settings: AppSettings,
        apiKey: String,
        systemInstruction: String,
        userPrompt: String
    ): TranslationOutcome {
        val preferred = settings.model.ifBlank { AiProvider.GEMINI.defaultModel }.trim()
        val candidates = listOf(
            preferred,
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash",
            "gemini-3.1-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-hydrogen"
        ).distinct()

        var lastError: Exception? = null
        for ((idx, model) in candidates.withIndex()) {
            try {
                return callGeminiSingleModel(model, apiKey, systemInstruction, userPrompt)
            } catch (e: HttpStatusException) {
                lastError = e
                // Auth/bad-key errors fail immediately instead of retrying fallback models
                if (e.statusCode in listOf(400, 401, 403)) {
                    throw e
                }
                // Transient 503/429 or retired 404 -> wait briefly and try next model
                if (idx < candidates.lastIndex && e.statusCode in listOf(404, 429, 500, 502, 503, 504)) {
                    runCatching { Thread.sleep(250L) }
                    continue
                }
                throw e
            }
        }
        throw (lastError ?: IllegalStateException("Çeviri gelmedi, yeniden dene."))
    }

    private fun callGeminiSingleModel(
        model: String,
        apiKey: String,
        systemInstruction: String,
        userPrompt: String
    ): TranslationOutcome {
        val encodedModel = URLEncoder.encode(model, "UTF-8")
        val url = URL("${AiProvider.GEMINI.baseUrl}/models/$encodedModel:generateContent")

        val schema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("detectedLang", JSONObject().put("type", "STRING"))
                put("languageNameTr", JSONObject().put("type", "STRING"))
                put("turkishTranslation", JSONObject().put("type", "STRING"))
                put("replyInCustomerLanguage", JSONObject().put("type", "STRING"))
                put("replyTurkishMeaning", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf("detectedLang", "languageNameTr", "turkishTranslation", "replyInCustomerLanguage", "replyTurkishMeaning")))
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
            put("contents", JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                }
            ))
            // Sıcaklık gönderilmiyor: yeni Gemini Flash modelleri bu ayarı kabul etmiyor.
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
            })
        }

        val rawResponse = httpPost(url, payload.toString(), mapOf("x-goog-api-key" to apiKey))
        val root = JSONObject(rawResponse)
        val parts = root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: throw IllegalStateException("Çeviri gelmedi, yeniden dene.")

        val rawText = buildString {
            for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()

        return LlmJsonParser.parseOutcome(rawText, "Gemini ($model)")
    }

    private fun callOpenAICompatible(
        settings: AppSettings,
        apiKey: String,
        systemInstruction: String,
        userPrompt: String
    ): TranslationOutcome {
        val base = if (settings.provider == AiProvider.CUSTOM) {
            settings.customBaseUrl.trim().trimEnd('/')
        } else {
            settings.provider.baseUrl
        }
        require(base.isNotEmpty()) { "Özel API için Base URL girilmemiş." }

        val model = settings.model.ifBlank { settings.provider.defaultModel }.trim()
        val url = URL("$base/chat/completions")
        val sysWithKeys = "$systemInstruction\nDöndüreceğin JSON anahtarları: detectedLang, languageNameTr, turkishTranslation, replyInCustomerLanguage, replyTurkishMeaning."

        fun payload(name: String) = JSONObject().apply {
            put("model", name)
            // Yeni aile düşünen model: sıcaklığı tanımıyor, düşünmesi de çeviriyi yavaşlatıyor.
            if (name.startsWith("gpt-6")) put("reasoning_effort", "none") else put("temperature", 0.35)
            put("response_format", JSONObject().put("type", "json_object"))
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", sysWithKeys))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            })
        }

        val headers = mapOf("Authorization" to "Bearer $apiKey")
        val rawResponse = try {
            httpPost(url, payload(model).toString(), headers)
        } catch (e: HttpStatusException) {
            // Yeni model reddederse kapanana kadar eskisiyle bir kez daha.
            val older = OLDER_OPENAI[model].takeIf { settings.provider == AiProvider.OPENAI && e.statusCode in listOf(400, 404, 422) }
                ?: throw e
            runCatching { httpPost(url, payload(older).toString(), headers) }.getOrElse { throw e }
        }
        val root = JSONObject(rawResponse)
        val rawText = root.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
            .trim()
        if (rawText.isEmpty()) throw IllegalStateException("Çeviri gelmedi, yeniden dene.")

        return LlmJsonParser.parseOutcome(rawText, "${settings.provider.label} ($model)")
    }

    /** Anthropic Messages API; cevap metnindeki JSON nesnesi ayıklanıyor. */
    private fun callClaude(
        settings: AppSettings,
        apiKey: String,
        systemInstruction: String,
        userPrompt: String
    ): TranslationOutcome {
        val model = settings.model.ifBlank { AiProvider.CLAUDE.defaultModel }.trim()
        val sys = "$systemInstruction\nYalnız tek bir JSON nesnesi döndür; anahtarlar: detectedLang, languageNameTr, turkishTranslation, replyInCustomerLanguage, replyTurkishMeaning."
        val payload = JSONObject().apply {
            put("model", model)
            // Modelin düşünmesi de bu sınırdan yiyor; küçük sınırda uzun mesajın çevirisi yarıda kesiliyordu.
            put("max_tokens", 8000)
            if (com.ahmety.uygulama.feature.gestures.AgentUsage.supportsEffort(model)) {
                put("output_config", JSONObject().put("effort", "low"))
            }
            put("system", sys)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt)))
        }
        val raw = httpPost(
            URL("${AiProvider.CLAUDE.baseUrl}/messages"),
            payload.toString(),
            mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01"),
            readTimeoutMs = 90_000,
        )
        val root = JSONObject(raw)
        if (root.optString("stop_reason") == "max_tokens") throw IllegalStateException("Mesaj çok uzun, parça parça çevir.")
        val blocks = root.optJSONArray("content") ?: JSONArray()
        val text = buildString {
            for (i in 0 until blocks.length()) {
                val b = blocks.optJSONObject(i) ?: continue
                if (b.optString("type") == "text") append(b.optString("text"))
            }
        }.trim()
        if (text.isEmpty()) throw IllegalStateException("Çeviri gelmedi, yeniden dene.")
        return LlmJsonParser.parseOutcome(text, "Claude ($model)")
    }

    private fun httpPost(url: URL, jsonBody: String, extraHeaders: Map<String, String>, readTimeoutMs: Int = 25_000): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { it.write(jsonBody) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).optJSONObject("error")?.optString("message").orEmpty().ifEmpty { text }
                } catch (_: Exception) {
                    text
                }
                throw HttpStatusException(code, "API HTTP $code: $msg")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        val OLDER_OPENAI = mapOf("gpt-6-luna" to "gpt-4o-mini", "gpt-6.1-terra" to "gpt-4.1")
    }
}

/** Servisin hata kodu ve kendi (İngilizce) açıklaması; ekranda [translateError] gösteriliyor. */
internal class HttpStatusException(
    val statusCode: Int,
    message: String
) : IllegalStateException(message)

/** Ham hata yerine ne olduğunu söyleyen kısa Türkçe cümle. */
internal fun translateError(e: Throwable): String = when (e) {
    is HttpStatusException -> {
        val text = e.message.orEmpty().lowercase(java.util.Locale.ROOT)
        when {
            e.statusCode == 402 || "credit balance" in text -> "Yapay zekâ hesabında bakiye yok"
            e.statusCode == 401 || e.statusCode == 403 || "api key" in text -> "Yapay zekâ anahtarı geçersiz"
            e.statusCode == 429 || e.statusCode >= 500 -> "Yapay zekâ şu an yoğun, biraz sonra yeniden dene"
            else -> "Çevrilemedi, yeniden dene"
        }
    }
    is java.net.SocketTimeoutException -> "Bağlantı yavaş, cevap gelmedi"
    is java.net.UnknownHostException, is java.net.ConnectException -> "İnternet bağlantısı yok"
    is java.io.IOException -> "Bağlantı koptu, yeniden dene"
    // Kendi yazdığımız Türkçe açıklamalar.
    is IllegalStateException, is IllegalArgumentException -> e.message ?: "Çevrilemedi, yeniden dene"
    else -> "Çevrilemedi, yeniden dene"
}

package com.ahmety.uygulama.feature.gestures.wacevirmen

import android.content.Context

enum class AiProvider(
    val id: String,
    val label: String,
    val defaultModel: String,
    val baseUrl: String,
    val models: List<Pair<String, String>>
) {
    // Varsayılan Claude Opus (kullanıcı 2026-12-14); anahtar uygulamanın Yapay zekâ
    // anahtarlarındaki Claude anahtarından da gelebiliyor.
    CLAUDE(
        id = "claude",
        label = "Anthropic Claude",
        defaultModel = "claude-opus-5-5",
        baseUrl = "https://api.anthropic.com/v1",
        models = listOf(
            "claude-opus-5-5" to "Claude Opus 5.5",
            "claude-sonnet-5-5" to "Claude Sonnet 5.5",
            "claude-haiku-5-5" to "Claude Haiku 5.5",
        )
    ),
    GEMINI(
        id = "gemini",
        label = "Google Gemini API",
        defaultModel = "gemini-3.5-flash-lite",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        models = listOf(
            "gemini-3.5-flash-lite" to "Gemini 3.5 Flash-Lite (En Stabil)",
            "gemini-3.6-flash" to "Gemini 3.6 Flash (Dengeli)",
            "gemini-3.8-flash" to "Gemini 3.8 Flash",
            "gemini-4-hydrogen" to "Gemini 4 Hydrogen",
            "gemini-4-neon" to "Gemini 4 Neon (Ücretli Plan)"
        )
    ),
    OPENAI(
        id = "openai",
        label = "OpenAI",
        defaultModel = "gpt-6-luna",
        baseUrl = "https://api.openai.com/v1",
        // gpt-4o ailesi 14 Ocak 2027'de kapanıyor; seçilmiş olanı load() yenisine çeviriyor.
        models = listOf(
            "gpt-6-luna" to "GPT Luna",
            "gpt-6.1-terra" to "GPT Terra"
        )
    ),
    GROQ(
        id = "groq",
        label = "Groq",
        defaultModel = "llama-3.3-70b-versatile",
        baseUrl = "https://api.groq.com/openai/v1",
        models = listOf(
            "llama-3.3-70b-versatile" to "Llama 3.3 70B",
            "llama-3.1-8b-instant" to "Llama 3.1 8B Instant"
        )
    ),
    OPENROUTER(
        id = "openrouter",
        label = "OpenRouter",
        defaultModel = "google/gemini-2.5-flash",
        baseUrl = "https://openrouter.ai/api/v1",
        models = listOf(
            "google/gemini-2.5-flash" to "Gemini 2.5 Flash",
            "openai/gpt-4o-mini" to "GPT-4o Mini"
        )
    ),
    CUSTOM(
        id = "custom",
        label = "Özel OpenAI Uyumlu",
        defaultModel = "gpt-4o-mini",
        baseUrl = "",
        models = emptyList()
    );

    companion object {
        fun fromId(id: String?): AiProvider = entries.firstOrNull { it.id == id } ?: CLAUDE
    }
}

enum class ReplyTone(val id: String, val label: String) {
    WARM_PROFESSIONAL("warm_professional", "Sıcak & Profesyonel"),
    FORMAL("formal", "Resmi & Kurumsal"),
    FRIENDLY("friendly", "Samimi & Doğal"),
    CONCISE("concise", "Kısa & Net");

    companion object {
        fun fromId(id: String?): ReplyTone = entries.firstOrNull { it.id == id } ?: WARM_PROFESSIONAL
    }
}

data class AppSettings(
    val provider: AiProvider = AiProvider.CLAUDE,
    val apiKey: String = "",
    val model: String = "claude-opus-5-5",
    val customBaseUrl: String = "",
    val tone: ReplyTone = ReplyTone.WARM_PROFESSIONAL,
    val businessName: String = DEFAULT_BUSINESS_NAME,
    val businessContext: String = DEFAULT_BUSINESS_CONTEXT,
    val instantClickTranslate: Boolean = true,
    val assistantActive: Boolean = false
) {
    companion object {
        // Varsayılan işletme bilgisi yok: uygulamayı herkes kullanacak (kullanıcı 2026-12-16:
        // "Yeşil Temizlik bilgisi var, herkes kullanacak, kaldır"). Herkes kendi bilgisini yazıyor.
        const val DEFAULT_BUSINESS_NAME = ""
        const val DEFAULT_BUSINESS_CONTEXT = ""

        // Eski sürümlerin gömülü değerleri; kayıtta bunlar duruyorsa (elle yazılmamış) siliniyor.
        internal const val OLD_NAME = "Yeşil Temizlik"
        internal const val OLD_SITE = "https://yesiltemizlik.com/"
        internal val OLD_CONTEXT = """
            • Ofis, bina, site, inşaat sonrası ve boş daire temizliği; halı ve cam temizliği.
            • Fiyat iş yerinde ya da fotoğraf/video ile keşiften sonra verilir.
        """.trimIndent()
    }

    fun hasApiKey(): Boolean = apiKey.trim().length > 6
}

/** Çevirmenin kullanacağı servis, model ve anahtar. */
internal class ModelChoice(val provider: AiProvider, val model: String, val key: String)

/** Android'e bağlı olmayan seçim; bilgisayarda sınanıyor. */
internal object ModelChooser {
    /** Kapanan OpenAI modeli → yerine geçen; çekirdekteki listenin aynısı. */
    private val RETIRED = mapOf(
        "gpt-4o-mini" to "gpt-6-luna",
        "gpt-4.1-mini" to "gpt-6-luna",
        "gpt-4o" to "gpt-6.1-terra",
    )

    val SHARED = listOf(AiProvider.CLAUDE, AiProvider.GEMINI, AiProvider.OPENAI)

    /**
     * Seçili servisin anahtarı yoksa anahtarı girilmiş ilk servis. Yalnız Gemini anahtarı
     * olan kullanıcıya "anahtar yok" deniyordu, çünkü varsayılan servis Claude.
     */
    fun choose(saved: AiProvider, savedModel: String?, ownKey: String, sharedKey: (AiProvider) -> String): ModelChoice {
        val model = savedModel?.trim()?.takeIf { it.isNotEmpty() } ?: saved.defaultModel
        val key = sharedKey(saved).ifBlank { ownKey }
        if (key.isBlank()) {
            SHARED.firstOrNull { sharedKey(it).isNotBlank() }?.let { return ModelChoice(it, it.defaultModel, sharedKey(it)) }
        }
        return ModelChoice(saved, if (saved == AiProvider.OPENAI) RETIRED[model] ?: model else model, key)
    }
}

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("waai_prefs", Context.MODE_PRIVATE)
    private val shared = context.getSharedPreferences("merkez_yapay_zeka", Context.MODE_PRIVATE)

    /** Çevirmenin kendi anahtar kutusu; boşsa Claude'da uygulamanın ortak anahtarı kullanılıyor. */
    fun ownKey(): String = prefs.getString("apiKey", "") ?: ""

    init {
        // Bir kez: eski sürümün gömülü işletme bilgisi kayıttan çıkıyor. O siteden okunmuş bilgi
        // de gidiyor; yoksa çeviride yine o işletmenin bilgisi kullanılırdı.
        if (!prefs.getBoolean("gomulu_isletme_temizlendi", false)) {
            val e = prefs.edit()
            if (prefs.getString("businessName", null)?.trim() == AppSettings.OLD_NAME) e.remove("businessName")
            if (prefs.getString("businessContext", null)?.trim() == AppSettings.OLD_CONTEXT) e.remove("businessContext")
            val site = prefs.getString("websiteUrl", null)
            if (site == null || site.trim() == AppSettings.OLD_SITE) {
                e.remove("websiteUrl").remove("websiteKnowledge").remove("websiteUpdatedAt")
            }
            e.putBoolean("gomulu_isletme_temizlendi", true).apply()
        }
    }

    fun load(): AppSettings {
        // Anahtar uygulamanın Anahtarlar sayfasından (kullanıcı 2026-12-18: "api key girme
        // kısmı olmasın, sadece model seçilsin"); eskiden girilmiş kendi anahtarı yedek.
        val choice = ModelChooser.choose(
            saved = AiProvider.fromId(prefs.getString("provider", AiProvider.CLAUDE.id)),
            savedModel = prefs.getString("model", null),
            ownKey = ownKey(),
            sharedKey = ::sharedKey,
        )
        return AppSettings(
            provider = choice.provider,
            apiKey = choice.key,
            model = choice.model,
            customBaseUrl = prefs.getString("customBaseUrl", "") ?: "",
            tone = ReplyTone.fromId(prefs.getString("tone", ReplyTone.WARM_PROFESSIONAL.id)),
            // İşletme adı ve web sitesi artık kullanılmıyor (kişisel kullanım); kayıtta kalsa da okunmuyor.
            businessName = "",
            businessContext = prefs.getString("businessContext", null)?.takeIf { it.isNotBlank() } ?: AppSettings.DEFAULT_BUSINESS_CONTEXT,
            instantClickTranslate = prefs.getBoolean("instantClickTranslate", true),
            assistantActive = prefs.getBoolean("assistantActive", false),
        )
    }

    /** Anahtarlar sayfasındaki anahtar; o sayfada olmayan servisler için boş. */
    fun sharedKey(provider: AiProvider): String = when (provider) {
        AiProvider.CLAUDE -> "claude_key"
        AiProvider.GEMINI -> "gemini_key"
        AiProvider.OPENAI -> "openai_key"
        else -> null
    }?.let { shared.getString(it, null).orEmpty().trim() }.orEmpty()

    /** Seçilebilecek modeller: yalnız anahtarı girilmiş servislerinkiler. */
    fun availableModels(): List<Pair<AiProvider, Pair<String, String>>> =
        ModelChooser.SHARED
            .filter { sharedKey(it).isNotBlank() }
            .flatMap { p -> p.models.map { p to it } }

    fun isAssistantActive(): Boolean = prefs.getBoolean("assistantActive", false)

    /** Çeviri yalnız buradan açılıp kapanıyor; ayar kaydı onu ezmesin diye [save] dokunmuyor. */
    fun saveAssistantActive(active: Boolean) {
        prefs.edit().putBoolean("assistantActive", active).apply()
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString("provider", settings.provider.id)
            // Ortak Claude anahtarı çevirmenin kendi kutusuna kopyalanmasın: orada değişince eskisi kalırdı.
            .putString("apiKey", if (settings.apiKey.trim() == sharedKey(settings.provider)) ownKey() else settings.apiKey.trim())
            .putString("model", settings.model.trim())
            .putString("customBaseUrl", settings.customBaseUrl.trim())
            .putString("tone", settings.tone.id)
            .putString("businessName", settings.businessName.trim())
            .putString("businessContext", settings.businessContext.trim())
            .putBoolean("instantClickTranslate", settings.instantClickTranslate)
            .apply()
    }
}

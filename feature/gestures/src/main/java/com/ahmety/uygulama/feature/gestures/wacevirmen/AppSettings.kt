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
        defaultModel = "gpt-4o-mini",
        baseUrl = "https://api.openai.com/v1",
        models = listOf(
            "gpt-4o-mini" to "GPT-4o Mini",
            "gpt-4.1-mini" to "GPT-4.1 Mini",
            "gpt-4o" to "GPT-4o"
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
    val websiteUrl: String = DEFAULT_WEBSITE_URL,
    val websiteKnowledge: String = "",
    val websiteUpdatedAt: Long = 0L,
    val instantClickTranslate: Boolean = true,
    val assistantActive: Boolean = false
) {
    companion object {
        // Varsayılan işletme bilgisi yok: uygulamayı herkes kullanacak (kullanıcı 2026-12-16:
        // "Yeşil Temizlik bilgisi var, herkes kullanacak, kaldır"). Herkes kendi bilgisini yazıyor.
        const val DEFAULT_BUSINESS_NAME = ""
        const val DEFAULT_WEBSITE_URL = ""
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

    fun needsWebsiteSync(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (websiteUrl.isBlank()) return false
        if (websiteKnowledge.isBlank()) return true
        val twentyFourHoursMs = 24L * 60L * 60L * 1000L
        return (nowMs - websiteUpdatedAt) > twentyFourHoursMs
    }

    fun activeBadgeLabel(): String {
        return if (hasApiKey()) {
            provider.label.substringBefore(' ')
        } else {
            "API Yok"
        }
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
        val provider = AiProvider.fromId(prefs.getString("provider", AiProvider.CLAUDE.id))
        // Anahtar uygulamanın Anahtarlar sayfasından (kullanıcı 2026-12-18: "api key girme
        // kısmı olmasın, sadece model seçilsin"); eskiden girilmiş kendi anahtarı yedek.
        val key = sharedKey(provider).ifBlank { ownKey() }
        return AppSettings(
            provider = provider,
            apiKey = key,
            model = prefs.getString("model", provider.defaultModel) ?: provider.defaultModel,
            customBaseUrl = prefs.getString("customBaseUrl", "") ?: "",
            tone = ReplyTone.fromId(prefs.getString("tone", ReplyTone.WARM_PROFESSIONAL.id)),
            // İşletme adı ve web sitesi artık kullanılmıyor (kişisel kullanım); kayıtta kalsa da okunmuyor.
            businessName = "",
            businessContext = prefs.getString("businessContext", null)?.takeIf { it.isNotBlank() } ?: AppSettings.DEFAULT_BUSINESS_CONTEXT,
            websiteUrl = "",
            websiteKnowledge = "",
            websiteUpdatedAt = prefs.getLong("websiteUpdatedAt", 0L),
            instantClickTranslate = prefs.getBoolean("instantClickTranslate", true),
            assistantActive = prefs.getBoolean("assistantActive", false),
        )
    }

    private fun sharedClaude(): String = shared.getString("claude_key", null).orEmpty().trim()

    /** Anahtarlar sayfasındaki anahtar; o sayfada olmayan servisler için boş. */
    fun sharedKey(provider: AiProvider): String = when (provider) {
        AiProvider.CLAUDE -> "claude_key"
        AiProvider.GEMINI -> "gemini_key"
        AiProvider.OPENAI -> "openai_key"
        else -> null
    }?.let { shared.getString(it, null).orEmpty().trim() }.orEmpty()

    /** Seçilebilecek modeller: yalnız anahtarı girilmiş servislerinkiler. */
    fun availableModels(): List<Pair<AiProvider, Pair<String, String>>> =
        listOf(AiProvider.CLAUDE, AiProvider.GEMINI, AiProvider.OPENAI)
            .filter { sharedKey(it).isNotBlank() }
            .flatMap { p -> p.models.map { p to it } }

    fun isAssistantActive(): Boolean = prefs.getBoolean("assistantActive", false)

    fun saveAssistantActive(active: Boolean) {
        prefs.edit().putBoolean("assistantActive", active).apply()
    }

    fun save(settings: AppSettings) {
        val oldSite = prefs.getString("websiteUrl", null) ?: AppSettings.DEFAULT_WEBSITE_URL
        val siteChanged = oldSite.trim() != settings.websiteUrl.trim()
        prefs.edit()
            .putString("provider", settings.provider.id)
            // Ortak Claude anahtarı çevirmenin kendi kutusuna kopyalanmasın: orada değişince eskisi kalırdı.
            .putString("apiKey", if (settings.apiKey.trim() == sharedKey(settings.provider)) ownKey() else settings.apiKey.trim())
            .putString("model", settings.model.trim())
            .putString("customBaseUrl", settings.customBaseUrl.trim())
            .putString("tone", settings.tone.id)
            .putString("businessName", settings.businessName.trim())
            .putString("businessContext", settings.businessContext.trim())
            .putString("websiteUrl", settings.websiteUrl.trim())
            // Site değişince eski sitenin bilgisi kullanılmasın; ilk çeviride yeniden okunur.
            .putString("websiteKnowledge", if (siteChanged) "" else settings.websiteKnowledge.trim())
            .putLong("websiteUpdatedAt", if (siteChanged) 0L else settings.websiteUpdatedAt)
            .putBoolean("instantClickTranslate", settings.instantClickTranslate)
            .putBoolean("assistantActive", settings.assistantActive)
            .apply()
    }
}

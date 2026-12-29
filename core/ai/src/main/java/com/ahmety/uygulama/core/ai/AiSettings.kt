package com.ahmety.uygulama.core.ai

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Ekran ajanının hangi sağlayıcıyla çalışacağı. */
enum class AgentProvider(val id: String, val label: String) {
    GEMINI("gemini", "Gemini Flash"),
    CLAUDE("claude", "Claude"),
    ;

    companion object {
        fun fromId(id: String?): AgentProvider =
            entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/**
 * Kelime kartlarını, çeviriyi ve kart sorularını hangi sağlayıcının
 * yazacağı. Görsel her durumda OpenAI'den.
 */
enum class WordProvider(val id: String, val label: String) {
    OPENAI("openai", "OpenAI"),
    CLAUDE("claude", "Claude"),
    GEMINI("gemini", "Gemini"),
    ;

    companion object {
        fun fromId(id: String?): WordProvider = entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

/**
 * Öğrenilen diller. Altyazı aramasındaki listeyle aynı; burada da duruyor
 * çünkü seviye kartı yazan yönergeye gidiyor.
 */
enum class LearnLanguage(val code: String, val label: String, val english: String) {
    ENGLISH("en", "İngilizce", "English"),
    ARABIC("ar", "Arapça", "Arabic"),
    GERMAN("de", "Almanca", "German"),
    FRENCH("fr", "Fransızca", "French"),
    SPANISH("es", "İspanyolca", "Spanish"),
    ITALIAN("it", "İtalyanca", "Italian"),
    RUSSIAN("ru", "Rusça", "Russian"),
    PORTUGUESE("pt", "Portekizce", "Portuguese"),
    DUTCH("nl", "Felemenkçe", "Dutch"),
    GREEK("el", "Yunanca", "Greek"),
    POLISH("pl", "Lehçe", "Polish"),
    SWEDISH("sv", "İsveççe", "Swedish"),
    ;

    companion object {
        fun fromCode(code: String?): LearnLanguage? =
            entries.firstOrNull { it.code == code?.trim()?.lowercase()?.take(2) }
    }
}

/**
 * Yapay zekâ anahtarları **yalnızca cihazda** durur.
 *
 * Depo herkese açık olduğu için anahtarlar kaynağa, ayarlara ya da derleme
 * betiklerine hiçbir şekilde yazılmıyor; kullanıcı uygulamadan giriyor ve
 * uygulamanın kendi özel alanında saklanıyor (başka uygulamalar okuyamaz).
 * Yedeklerde de taşınmasın diye `allowBackup=false`.
 */
@Singleton
class AiSettings @Inject constructor(
    @ApplicationContext context: Context,
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        // Ekran ajanının varsayılanı Opus'tan Haiku'ya geçti; önceden kaydedilmiş
        // Opus da bir kez çevriliyor (ajan aynı işi kendi tarafında da yapıyor,
        // hangisi önce açılırsa).
        if (!prefs.getBoolean(KEY_HAIKU_MIGRATED, false)) {
            val edit = prefs.edit().putBoolean(KEY_HAIKU_MIGRATED, true)
            if (prefs.getString(KEY_CLAUDE_MODEL, null)?.trim() == "claude-opus-5-5") {
                edit.putString(KEY_CLAUDE_MODEL, DEFAULT_CLAUDE_MODEL)
            }
            edit.apply()
        }
    }

    var apiKey: String
        get() = prefs.getString(KEY_API, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_API, value.trim()).apply()

    /**
     * Kullanılacak model. Ucuz olanı çoğu kelime için yetiyor ama zor
     * cümlelerde büyük model gözle görülür biçimde daha iyi çözümlüyor;
     * hangisini kullanacağına sen karar ver.
     */
    var model: String
        get() {
            val saved = prefs.getString(KEY_MODEL, null)?.takeIf { it.isNotBlank() } ?: return DEFAULT_MODEL
            // Kapanan bir model seçiliyse yerine geçeni kullanılıyor; yoksa
            // kapanış günü bütün kartlar bir anda hata verirdi.
            return RETIRED[saved] ?: saved
        }
        set(value) = prefs.edit().putString(KEY_MODEL, value.trim()).apply()

    val configured: Boolean get() = apiKey.isNotBlank()

    var wordProvider: WordProvider
        get() = WordProvider.fromId(prefs.getString(KEY_WORD_PROVIDER, null))
        set(value) = prefs.edit().putString(KEY_WORD_PROVIDER, value.id).apply()

    /** Kartların Claude modeli; ajanınkinden ayrı, çünkü kart kaliteyi istiyor. */
    var wordClaudeModel: String
        get() = prefs.getString(KEY_WORD_CLAUDE_MODEL, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_WORD_CLAUDE_MODEL
        set(value) = prefs.edit().putString(KEY_WORD_CLAUDE_MODEL, value.trim()).apply()

    /** Seçili kelime sağlayıcısının anahtarı yoksa gösterilecek ileti. */
    fun missingWordKey(): String? {
        val provider = wordProvider
        val key = when (provider) {
            WordProvider.OPENAI -> apiKey
            WordProvider.CLAUDE -> claudeApiKey
            WordProvider.GEMINI -> geminiApiKey
        }
        return if (key.isBlank()) "${provider.label} anahtarı girilmemiş." else null
    }

    /**
     * Dildeki seviyen, 10 üzerinden (kullanıcı 2026-12-10: "sıfırdan öğrenen
     * de kullanabilsin"). Kartın tanımı, örnekleri, hepsi buna göre yazılıyor.
     */
    fun level(language: LearnLanguage): Int =
        prefs.getInt(KEY_LEVEL_PREFIX + language.code, DEFAULT_LEVEL).coerceIn(1, 10)

    fun setLevel(language: LearnLanguage, value: Int) {
        prefs.edit().putInt(KEY_LEVEL_PREFIX + language.code, value.coerceIn(1, 10)).apply()
    }

    /** Kelime kartları için seçili sağlayıcının anahtarı var mı. */
    val wordsConfigured: Boolean get() = missingWordKey() == null

    /** Ekranda gösterirken anahtarın tamamını asla yazmıyoruz. */
    fun maskedKey(): String = mask(apiKey)

    fun clear() {
        prefs.edit().remove(KEY_API).apply()
    }

    // ---- Ekran ajanı sağlayıcıları (Gemini / Claude) ----
    // Aynı SharedPreferences dosyasında tutuluyor çünkü feature/gestures modülü
    // Hilt ve core:ai bağımlılığı olmadan doğrudan bu dosyayı okuyor.

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_GEMINI_API, value.trim()).apply()

    var geminiModel: String
        get() = prefs.getString(KEY_GEMINI_MODEL, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_GEMINI_MODEL
        set(value) = prefs.edit().putString(KEY_GEMINI_MODEL, value.trim()).apply()

    val geminiConfigured: Boolean get() = geminiApiKey.isNotBlank()

    fun maskedGeminiKey(): String = mask(geminiApiKey)

    fun clearGemini() {
        prefs.edit().remove(KEY_GEMINI_API).apply()
    }

    /** ElevenLabs: sesli yazma. Aynı dosyada, çünkü mikrofon düğmesi anahtarı doğrudan buradan okuyor. */
    var elevenKey: String
        get() = prefs.getString(KEY_ELEVEN, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_ELEVEN, value.trim()).apply()

    fun maskedElevenKey(): String = mask(elevenKey)

    fun clearEleven() {
        prefs.edit().remove(KEY_ELEVEN).apply()
    }

    var claudeApiKey: String
        get() = prefs.getString(KEY_CLAUDE_API, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_CLAUDE_API, value.trim()).apply()

    var claudeModel: String
        get() = prefs.getString(KEY_CLAUDE_MODEL, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_CLAUDE_MODEL
        set(value) = prefs.edit().putString(KEY_CLAUDE_MODEL, value.trim()).apply()

    val claudeConfigured: Boolean get() = claudeApiKey.isNotBlank()

    /**
     * Ekrana sor'un Claude modeli (kullanıcı 2026-12-05: "Opus veya Sonnet
     * olsun"). Ajan modelinden ayrı: ajan her adımda çağrıldığı için ucuz
     * model, tek soruluk Ekrana sor için akıllı model.
     */
    var askModel: String
        get() = prefs.getString(KEY_ASK_MODEL, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_ASK_MODEL
        set(value) = prefs.edit().putString(KEY_ASK_MODEL, value.trim()).apply()

    fun maskedClaudeKey(): String = mask(claudeApiKey)

    fun clearClaude() {
        prefs.edit().remove(KEY_CLAUDE_API).apply()
    }

    /** Doğa sayfasının bitki tanıma servisi (my.plantnet.org); boşsa tanımayı yapay zeka yapıyor. */
    var plantNetKey: String
        get() = prefs.getString(KEY_PLANTNET, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_PLANTNET, value.trim()).apply()

    fun maskedPlantNetKey(): String = mask(plantNetKey)

    fun clearPlantNet() {
        prefs.edit().remove(KEY_PLANTNET).apply()
    }

    /** Ekran ajanında turun başında Opus adım planı yazsın mı; uygulayan seçili model. */
    var claudePlanner: Boolean
        get() = prefs.getBoolean(KEY_CLAUDE_PLANNER, true)
        set(value) = prefs.edit().putBoolean(KEY_CLAUDE_PLANNER, value).apply()

    /** Ekran ajanında Haiku takılınca Sonnet, o da takılınca Opus devralsın mı. */
    var claudeEscalate: Boolean
        get() = prefs.getBoolean(KEY_CLAUDE_ESCALATE, true)
        set(value) = prefs.edit().putBoolean(KEY_CLAUDE_ESCALATE, value).apply()

    /**
     * Ekran ajanının harcaması, model başına. Ajan her cevaptaki token
     * sayısını aynı dosyaya yazıyor (feature/gestures, AgentUsage).
     */
    fun agentUsage(): List<AgentUsageRow> = USAGE_LABELS.mapNotNull { label ->
        val key = "usage.$label"
        val steps = prefs.getLong("$key.steps", 0)
        if (steps == 0L) return@mapNotNull null
        AgentUsageRow(
            label = label,
            steps = steps,
            inputTokens = prefs.getLong("$key.in", 0),
            outputTokens = prefs.getLong("$key.out", 0),
            usd = prefs.getLong("$key.usd_micros", 0) / 1_000_000.0,
        )
    }

    fun agentUsageSince(): Long = prefs.getLong("usage.since", 0)

    fun resetAgentUsage() {
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("usage.") }.forEach { edit.remove(it) }
        edit.apply()
    }

    var agentProvider: AgentProvider
        get() = AgentProvider.fromId(prefs.getString(KEY_AGENT_PROVIDER, null))
        set(value) = prefs.edit().putString(KEY_AGENT_PROVIDER, value.id).apply()

    // ---- Google Drive Apps Script köprüsü (drive_search, drive_read, log, hafıza) ----

    var driveBridgeUrl: String
        get() = prefs.getString(KEY_DRIVE_BRIDGE_URL, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_DRIVE_BRIDGE_URL, value.trim()).apply()

    var driveBridgeToken: String
        get() = prefs.getString(KEY_DRIVE_BRIDGE_TOKEN, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_DRIVE_BRIDGE_TOKEN, value.trim()).apply()

    val driveBridgeConfigured: Boolean
        get() = driveBridgeUrl.isNotBlank() && driveBridgeToken.isNotBlank()

    fun maskedDriveToken(): String = mask(driveBridgeToken)

    fun clearDriveBridge() {
        prefs.edit()
            .remove(KEY_DRIVE_BRIDGE_URL)
            .remove(KEY_DRIVE_BRIDGE_TOKEN)
            .apply()
    }

    // ---- Kişisel Gmail Apps Script köprüsü (opsiyonel, ahmetyuksel5@gmail.com) ----
    // Jeton boş bırakılırsa ana köprünün MERKEZ_TOKEN'ı kullanılır; iki hesapta aynı
    // parolayı kullanan kullanıcı iki kez girmek zorunda kalmaz.

    var personalGmailBridgeUrl: String
        get() = prefs.getString(KEY_PERSONAL_GMAIL_URL, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_PERSONAL_GMAIL_URL, value.trim()).apply()

    var personalGmailBridgeToken: String
        get() = prefs.getString(KEY_PERSONAL_GMAIL_TOKEN, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_PERSONAL_GMAIL_TOKEN, value.trim()).apply()

    val personalGmailBridgeConfigured: Boolean
        get() = personalGmailBridgeUrl.isNotBlank() &&
            (personalGmailBridgeToken.isNotBlank() || driveBridgeToken.isNotBlank())

    val hasOwnPersonalGmailToken: Boolean
        get() = personalGmailBridgeToken.isNotBlank()

    fun maskedPersonalGmailToken(): String =
        if (personalGmailBridgeToken.isNotBlank()) mask(personalGmailBridgeToken) else maskedDriveToken()

    fun clearPersonalGmailBridge() {
        prefs.edit()
            .remove(KEY_PERSONAL_GMAIL_URL)
            .remove(KEY_PERSONAL_GMAIL_TOKEN)
            .apply()
    }

    private fun mask(key: String): String {
        if (key.isBlank()) return ""
        return if (key.length <= 10) "•".repeat(key.length) else key.take(6) + "…" + key.takeLast(4)
    }

    companion object {
        /**
         * OpenAI'nin ucuz metin modeli. Önceki varsayılan `gpt-4o-mini`
         * 14 Ocak 2027'de kapanıyor; bu hem daha ucuz hem onun yerine geçen.
         */
        const val DEFAULT_MODEL = "gpt-6-luna"

        const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
        // Ekran ajanı için Haiku: Opus'tan 40 kat ucuz ve düğme bulmak için
        // yeterli. Takılınca Opus birkaç adım devralıyor.
        const val DEFAULT_CLAUDE_MODEL = "claude-haiku-5-5"

        /** Kapanan model → yerine geçen (OpenAI'nin kaldırma listesinden). */
        private val RETIRED = mapOf(
            "gpt-4o-mini" to "gpt-6-luna",
            "gpt-4.1-mini" to "gpt-6-luna",
            "gpt-4o" to "gpt-6.1-terra",
            "gpt-4.1" to "gpt-6.1-terra",
        )

        /**
         * Hazır seçenekler. Liste kapalı değil: sağlayıcı yeni bir model
         * çıkardığında adını elle yazabilesin diye kutu da düzenlenebilir.
         */
        val MODELS = listOf("gpt-6-luna", "gpt-6.1-terra")
        val GEMINI_MODELS = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
        val CLAUDE_MODELS = listOf("claude-haiku-5-5", "claude-sonnet-5-5", "claude-opus-5-5")
        private val USAGE_LABELS = listOf("Haiku", "Sonnet", "Opus", "Claude", "Gemini")

        const val PREFS_NAME = "merkez_yapay_zeka"
        private const val KEY_API = "openai_key"
        private const val KEY_MODEL = "model"
        const val KEY_GEMINI_API = "gemini_key"
        const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_PLANTNET = "plantnet_key"
        private const val KEY_ELEVEN = "elevenlabs_key"
        const val KEY_CLAUDE_API = "claude_key"
        const val KEY_CLAUDE_MODEL = "claude_model"
        const val KEY_ASK_MODEL = "ask_model"
        const val DEFAULT_ASK_MODEL = "claude-sonnet-5-5"
        val ASK_MODELS = listOf("claude-sonnet-5-5", "claude-opus-5-5")
        const val KEY_AGENT_PROVIDER = "agent_provider"
        private const val KEY_WORD_PROVIDER = "word_provider"
        private const val KEY_LEVEL_PREFIX = "seviye_"
        const val DEFAULT_LEVEL = 5
        private const val KEY_WORD_CLAUDE_MODEL = "word_claude_model"
        const val DEFAULT_WORD_CLAUDE_MODEL = "claude-sonnet-5-5"
        const val KEY_CLAUDE_ESCALATE = "claude_escalate"
        const val KEY_CLAUDE_PLANNER = "claude_planner"
        private const val KEY_HAIKU_MIGRATED = "claude_haiku_migrated"
        const val KEY_DRIVE_BRIDGE_URL = "drive_bridge_url"
        const val KEY_DRIVE_BRIDGE_TOKEN = "drive_bridge_token"
        const val KEY_PERSONAL_GMAIL_URL = "personal_gmail_bridge_url"
        const val KEY_PERSONAL_GMAIL_TOKEN = "personal_gmail_bridge_token"
    }
}

/** Ekran ajanının bir modeldeki toplam harcaması. Dolar yaklaşık, liste fiyatıyla. */
data class AgentUsageRow(
    val label: String,
    val steps: Long,
    val inputTokens: Long,
    val outputTokens: Long,
    val usd: Double,
)

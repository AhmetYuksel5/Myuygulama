package com.ahmety.uygulama.ui.ai

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.AiSettings
import com.ahmety.uygulama.core.ai.WordProvider
import com.ahmety.uygulama.core.designsystem.CheckState
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.CredentialCard
import com.ahmety.uygulama.core.designsystem.CredentialField
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.SettingsChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.feature.gestures.ScreenAgentStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Bir sağlayıcının anahtar ve model durumu; ekran yalnız bunu okur. */
data class ProviderKeyState(
    val configured: Boolean = false,
    val masked: String = "",
    val model: String = "",
)

/** Bir Google köprüsünün kayıtlı durumu. */
data class BridgeState(
    val url: String = "",
    val configured: Boolean = false,
    val ownToken: Boolean = false,
    val maskedToken: String = "",
    val check: CheckState = CheckState.Idle,
)

data class AiKeysUiState(
    val openAi: ProviderKeyState = ProviderKeyState(),
    val gemini: ProviderKeyState = ProviderKeyState(),
    val claude: ProviderKeyState = ProviderKeyState(),
    val plantNet: ProviderKeyState = ProviderKeyState(),
    val eleven: ProviderKeyState = ProviderKeyState(),
    val work: BridgeState = BridgeState(),
    val personal: BridgeState = BridgeState(),
    val askModel: String = AiSettings.DEFAULT_ASK_MODEL,
    val wordProvider: WordProvider = WordProvider.OPENAI,
    val wordClaudeModel: String = AiSettings.DEFAULT_WORD_CLAUDE_MODEL,
)

@HiltViewModel
class AiSettingsViewModel @Inject constructor(
    private val settings: AiSettings,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(read(AiKeysUiState()))

    /**
     * Ekranın tek doğruluk kaynağı. Eskiden her bölüm değerleri remember{}
     * ile kopyalıyordu; başka bir sayfadan (örneğin Eşitleme ya da ajan)
     * değişen anahtar geri dönünce eski hâliyle görünüyordu.
     */
    val state: StateFlow<AiKeysUiState> = _state.asStateFlow()

    /** Sayfa öne gelince tercihler yeniden okunur; deneme sonuçları korunur. */
    fun refresh() = _state.update { read(it) }

    private fun read(prev: AiKeysUiState) = AiKeysUiState(
        openAi = ProviderKeyState(settings.configured, settings.maskedKey(), settings.model),
        gemini = ProviderKeyState(settings.geminiConfigured, settings.maskedGeminiKey(), settings.geminiModel),
        claude = ProviderKeyState(settings.claudeConfigured, settings.maskedClaudeKey(), settings.claudeModel),
        plantNet = ProviderKeyState(settings.plantNetKey.isNotBlank(), settings.maskedPlantNetKey()),
        eleven = ProviderKeyState(settings.elevenKey.isNotBlank(), settings.maskedElevenKey()),
        askModel = settings.askModel,
        wordProvider = settings.wordProvider,
        wordClaudeModel = settings.wordClaudeModel,
        work = prev.work.copy(
            url = settings.driveBridgeUrl,
            configured = settings.driveBridgeConfigured,
            ownToken = settings.driveBridgeConfigured,
            maskedToken = settings.maskedDriveToken(),
        ),
        personal = prev.personal.copy(
            url = settings.personalGmailBridgeUrl,
            configured = settings.personalGmailBridgeConfigured,
            ownToken = settings.hasOwnPersonalGmailToken,
            maskedToken = settings.maskedPersonalGmailToken(),
        ),
    )

    val models: List<String> get() = AiSettings.MODELS
    val geminiModels: List<String> get() = AiSettings.GEMINI_MODELS
    val claudeModels: List<String> get() = AiSettings.CLAUDE_MODELS

    fun save(key: String) { settings.apiKey = key; refresh() }
    fun clear() { settings.clear(); refresh() }
    fun saveModel(value: String) { settings.model = value.ifBlank { AiSettings.DEFAULT_MODEL }; refresh() }

    fun saveGemini(key: String) { settings.geminiApiKey = key; refresh() }
    fun clearGemini() { settings.clearGemini(); refresh() }
    fun saveGeminiModel(value: String) {
        settings.geminiModel = value.ifBlank { AiSettings.DEFAULT_GEMINI_MODEL }
        refresh()
    }

    fun saveClaude(key: String) { settings.claudeApiKey = key; refresh() }
    fun clearClaude() { settings.clearClaude(); refresh() }
    fun saveClaudeModel(value: String) {
        settings.claudeModel = value.ifBlank { AiSettings.DEFAULT_CLAUDE_MODEL }
        refresh()
    }

    fun savePlantNet(key: String) { settings.plantNetKey = key; refresh() }
    fun clearPlantNet() { settings.clearPlantNet(); refresh() }

    fun saveEleven(key: String) { settings.elevenKey = key; refresh() }
    fun clearEleven() { settings.clearEleven(); refresh() }

    fun saveAskModel(value: String) { settings.askModel = value; refresh() }
    fun saveWordProvider(value: WordProvider) { settings.wordProvider = value; refresh() }
    fun saveWordClaudeModel(value: String) { settings.wordClaudeModel = value; refresh() }

    fun saveDriveBridge(url: String, token: String) {
        if (url.isNotBlank()) settings.driveBridgeUrl = url
        if (token.isNotBlank()) settings.driveBridgeToken = token
        _state.update { it.copy(work = it.work.copy(check = CheckState.Idle)) }
        refresh()
    }

    fun clearDriveBridge() {
        settings.clearDriveBridge()
        _state.update { it.copy(work = it.work.copy(check = CheckState.Idle)) }
        refresh()
    }

    fun savePersonalGmailBridge(url: String, token: String) {
        if (url.isNotBlank()) settings.personalGmailBridgeUrl = url
        if (token.isNotBlank()) settings.personalGmailBridgeToken = token
        _state.update { it.copy(personal = it.personal.copy(check = CheckState.Idle)) }
        refresh()
    }

    fun clearPersonalGmailBridge() {
        settings.clearPersonalGmailBridge()
        _state.update { it.copy(personal = it.personal.copy(check = CheckState.Idle)) }
        refresh()
    }

    /**
     * Köprü kayıtlı bilgilerle denenir: istek kodu tercihleri kendisi
     * okuyor. Sonuç tipli durum olarak döner; renk seçmek için metnin
     * "Hata" ile başlayıp başlamadığına bakılmıyor.
     */
    fun checkWork() = runCheck(
        set = { s, c -> s.copy(work = s.work.copy(check = c)) },
        ping = { ScreenAgentStorage.pingBridge(context) },
    )

    fun checkPersonal() = runCheck(
        set = { s, c -> s.copy(personal = s.personal.copy(check = c)) },
        ping = { ScreenAgentStorage.pingPersonalGmailBridge(context) },
    )

    private fun runCheck(set: (AiKeysUiState, CheckState) -> AiKeysUiState, ping: () -> Result<String>) {
        _state.update { set(it, CheckState.Running) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { ping() }
            val next = result.fold(
                onSuccess = { CheckState.Ok(it.trim().removeSuffix(".")) },
                onFailure = {
                    CheckState.Failed(
                        message = "Köprüye ulaşılamadı. Adresi ve jetonu kontrol et.",
                        detail = it.message ?: it.javaClass.simpleName,
                    )
                },
            )
            _state.update { set(it, next) }
        }
    }
}

/**
 * Anahtarlar: OpenAI, Gemini, Claude anahtarları ile Google
 * köprüleri.
 *
 * Anahtarlar yalnızca bu cihazda, uygulamanın kendi özel alanında tutuluyor;
 * depoya veya yedeklere hiçbir şekilde yazılmıyor. Ekranda da tam hâlleri
 * gösterilmiyor. Ajanın kendi ayarları ayrı sayfada (Ekran ajanı): eski tek
 * sayfa altmış denetimle ne aradığını bulmayı zorlaştırıyordu.
 */
@Composable
fun AiSettingsScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: AiSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    MerkezScreen(title = "Anahtarlar", onBack = onBack, modifier = modifier) {
        item(key = "h_ai") { SectionHeader("Yapay zekâ") }
        item(key = "openai") {
            ProviderCard(
                title = "OpenAI",
                purpose = "Kelime görselleri, konuşurken görünen yazı ve ElevenLabs anahtarı yoksa sesli yazma kullanır; Claude anahtarı yoksa Ekrana sor da. Kelime kartları ve WhatsApp çevirisi için de seçilebilir.",
                fieldLabel = "OpenAI anahtarı",
                placeholder = "sk-…",
                key = state.openAi,
                presets = viewModel.models,
                onSaveKey = viewModel::save,
                onClearKey = viewModel::clear,
                onSaveModel = viewModel::saveModel,
            )
        }
        item(key = "gemini") {
            Spacer(Modifier.height(MerkezSpacing.sm))
            ProviderCard(
                title = "Gemini",
                purpose = "Ekran ajanı, kelime kartları ve WhatsApp çevirisi için seçilebilir.",
                fieldLabel = "Gemini anahtarı",
                placeholder = "AIza…",
                key = state.gemini,
                presets = viewModel.geminiModels,
                onSaveKey = viewModel::saveGemini,
                onClearKey = viewModel::clearGemini,
                onSaveModel = viewModel::saveGeminiModel,
            )
        }
        item(key = "claude") {
            Spacer(Modifier.height(MerkezSpacing.sm))
            ProviderCard(
                title = "Claude",
                purpose = "Ekrana sor kullanır. Ekran ajanı, kelime kartları ve WhatsApp çevirisi için de seçilebilir.",
                fieldLabel = "Claude anahtarı",
                placeholder = "sk-ant-…",
                key = state.claude,
                presets = viewModel.claudeModels,
                onSaveKey = viewModel::saveClaude,
                onClearKey = viewModel::clearClaude,
                onSaveModel = viewModel::saveClaudeModel,
            )
        }

        item(key = "elevenlabs") {
            Spacer(Modifier.height(MerkezSpacing.sm))
            CredentialCard(
                title = "ElevenLabs",
                purpose = "Sesli yazmada konuşmayı yazıya çevirir.",
                savedHint = if (state.eleven.configured) shortMask(state.eleven.masked) else null,
                fields = remember { listOf(CredentialField(key = "key", label = "ElevenLabs anahtarı", placeholder = "sk_…")) },
                onSave = { values -> values["key"]?.let(viewModel::saveEleven) },
                onRemove = viewModel::clearEleven,
                removeConfirmText = "Anahtar bu telefondan silinir.",
            )
        }

        item(key = "plantnet") {
            Spacer(Modifier.height(MerkezSpacing.sm))
            CredentialCard(
                title = "Pl@ntNet",
                purpose = "Doğa sayfasında bitkiyi fotoğraftan tanır. Anahtar yoksa tanımayı yapay zeka yapar.",
                savedHint = if (state.plantNet.configured) shortMask(state.plantNet.masked) else null,
                fields = remember { listOf(CredentialField(key = "key", label = "Pl@ntNet anahtarı")) },
                onSave = { values -> values["key"]?.let(viewModel::savePlantNet) },
                onRemove = viewModel::clearPlantNet,
                removeConfirmText = "Anahtar bu telefondan silinir.",
            )
        }

        settingsGroup(key = "modeller", title = "Modeller") {
            // Ekrana sor'un modeli ajanınkinden ayrı: tek soruluk iş, akıllı model.
            SettingsSegmentedRow(
                title = "Ekrana sor modeli",
                options = AiSettings.ASK_MODELS,
                selected = state.askModel.takeIf { it in AiSettings.ASK_MODELS } ?: AiSettings.DEFAULT_ASK_MODEL,
                onSelect = viewModel::saveAskModel,
                label = { if (it.contains("opus")) "Opus · en akıllı" else "Sonnet · hızlı" },
                enabled = state.claude.configured,
            )
            // Kelime kartları üç sağlayıcıdan biriyle; anahtarı olmayan seçenek
            // seçilebiliyor ama kart açılınca "anahtar girilmemiş" diyor.
            SettingsSegmentedRow(
                title = "Kelime kartları",
                options = WordProvider.entries,
                selected = state.wordProvider,
                onSelect = viewModel::saveWordProvider,
                label = { it.label },
            )
            if (state.wordProvider == WordProvider.CLAUDE) {
                SettingsSegmentedRow(
                    title = "Kelime kartlarının Claude modeli",
                    options = AiSettings.CLAUDE_MODELS,
                    selected = state.wordClaudeModel.takeIf { it in AiSettings.CLAUDE_MODELS }
                        ?: AiSettings.DEFAULT_WORD_CLAUDE_MODEL,
                    onSelect = viewModel::saveWordClaudeModel,
                    label = {
                        when {
                            it.contains("haiku") -> "Haiku"
                            it.contains("opus") -> "Opus"
                            else -> "Sonnet"
                        }
                    },
                )
            }
        }

        item(key = "h_bridge") { SectionHeader("Google köprüleri") }
        item(key = "work") {
            val work = state.work
            BridgeCard(
                title = "İş hesabı",
                purpose = "Drive, Gmail, Takvim ve ajan notları",
                bridge = work,
                // Jeton kayıtlıyken yalnız adres değiştirilebilsin: eski
                // ekran da boş jetonla kaydetmeye izin veriyordu.
                tokenLabel = "Erişim jetonu",
                tokenOptional = work.configured,
                savedHint = if (work.configured) shortMask(work.maskedToken) else null,
                help = InfoSpec(
                    title = "İş hesabı köprüsü",
                    text = "Drive araması, Gmail (okuma ve taslak), Takvim, ajan günlüğü ve ajan notlarının eşitlenmesi bu Apps Script köprüsünden geçer.",
                ),
                onSave = { url, token -> viewModel.saveDriveBridge(url, token) },
                onRemove = viewModel::clearDriveBridge,
                onCheck = viewModel::checkWork,
            )
        }
        item(key = "personal") {
            val personal = state.personal
            Spacer(Modifier.height(MerkezSpacing.sm))
            BridgeCard(
                title = "Kişisel hesap",
                purpose = "Kişisel Gmail, Drive ve Takvim",
                bridge = personal,
                tokenLabel = "Erişim jetonu",
                // Jeton boşsa iş hesabının jetonu kullanılıyor; iki hesapta
                // aynı parolayı kullanan iki kez girmek zorunda kalmasın.
                // İş hesabında jeton yoksa (ve bu köprü daha kurulmamışsa)
                // jetonsuz kayıt köprüyü kurmuş saymaz; eski ekran da o
                // durumda Kaydet'i kapalı tutuyordu.
                tokenOptional = state.work.configured || personal.configured,
                savedHint = when {
                    !personal.configured -> null
                    personal.ownToken -> shortMask(personal.maskedToken)
                    else -> "iş hesabının jetonu"
                },
                help = InfoSpec(
                    title = "Kişisel hesap köprüsü",
                    text = "Kişisel Gmail (okuma ve taslak), Drive ve Takvim için ikinci Apps Script köprüsü. Jeton boş kalırsa iş hesabının jetonu kullanılır.",
                ),
                onSave = { url, token -> viewModel.savePersonalGmailBridge(url, token) },
                onRemove = viewModel::clearPersonalGmailBridge,
                onCheck = viewModel::checkPersonal,
            )
        }
    }
}

/** "sk-abc…wxyz" → "…wxyz": kapalı kartta sonu yeter, başı omuz üstünden okunmasın. */
private fun shortMask(masked: String): String =
    if (masked.contains('…')) "…" + masked.substringAfterLast('…') else masked

/** Bir sağlayıcının anahtar kartı; model satırı kartın içinde. */
@Composable
private fun ProviderCard(
    title: String,
    purpose: String,
    fieldLabel: String,
    placeholder: String,
    key: ProviderKeyState,
    presets: List<String>,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onSaveModel: (String) -> Unit,
) {
    val fields = remember(fieldLabel, placeholder) {
        listOf(CredentialField(key = "key", label = fieldLabel, placeholder = placeholder))
    }
    CredentialCard(
        title = title,
        purpose = purpose,
        savedHint = if (key.configured) shortMask(key.masked) else null,
        fields = fields,
        onSave = { values -> values["key"]?.let(onSaveKey) },
        onRemove = onClearKey,
        removeConfirmText = "Anahtar bu telefondan silinir.",
        extra = {
            ModelRow(
                provider = title,
                current = key.model,
                presets = presets,
                onSave = onSaveModel,
            )
        },
    )
}

// Seçim alt penceresinde "Başka model…" satırının değeri; gerçek bir model
// kimliğiyle çakışmasın diye kimlikte geçemeyecek bir karakterle başlıyor.
private const val OTHER_MODEL = "\u0000başka"

/**
 * Model kimlikleri dostça ada çevriliyor. Sıra ucuzdan güçlüye: kullanıcı fiyat/güç ölçeğini
 * yukarıdan aşağı okuyabilsin.
 */
private val MODEL_TIERS: List<Pair<String, String>> = listOf(
    "gpt-6-luna" to "Hızlı",
    "gpt-6.1-terra" to "Güçlü",
    "gemini-3.5-flash-lite" to "Hızlı",
    "gemini-3.6-flash" to "Dengeli",
    "gemini-3.8-flash" to "Güçlü",
    "claude-haiku-5-5" to "Hızlı",
    "claude-sonnet-5-5" to "Dengeli",
    "claude-opus-5-5" to "Güçlü",
)

private fun tierOf(id: String): String? = MODEL_TIERS.firstOrNull { it.first == id }?.second

private fun tierRank(id: String): Int = MODEL_TIERS.indexOfFirst { it.first == id }.let { if (it < 0) Int.MAX_VALUE else it }

/**
 * Model satırı. Liste kapalı değil: sağlayıcı yeni bir model çıkardığında
 * adı 'Başka model…' ile elle yazılabiliyor. Yazılan ad yalnız 'Kaydet'te
 * saklanıyor; eskiden her tuşta kaydedildiği için yarım ad bir an seçili
 * model oluyor ve ajan hata veriyordu.
 */
@Composable
private fun ModelRow(provider: String, current: String, presets: List<String>, onSave: (String) -> Unit) {
    var custom by rememberSaveable { mutableStateOf<String?>(null) }
    val known = current in presets
    val choices = buildList {
        presets.sortedBy(::tierRank).forEach { id ->
            add(Choice(value = id, label = tierOf(id) ?: id))
        }
        if (!known && current.isNotBlank()) {
            add(Choice(value = current, label = "Elle yazılan model", summary = current))
        }
        add(Choice(value = OTHER_MODEL, label = "Başka model…"))
    }
    SettingsChoiceRow(
        title = "Model",
        choices = choices,
        selected = current,
        onSelect = { picked ->
            if (picked == OTHER_MODEL) custom = if (known) "" else current else onSave(picked)
        },
        sheetTitle = "$provider modeli",
        // Kart kendi iç boşluğunu veriyor; satır da veriyordu, model satırı
        // alanlardan bir boşluk içeride duruyordu.
        modifier = Modifier.bleed(),
    )
    custom?.let { text ->
        MerkezConfirmDialog(
            title = "Başka model",
            confirmLabel = "Kaydet",
            confirmEnabled = text.isNotBlank(),
            onConfirm = {
                onSave(text.trim())
                custom = null
            },
            onDismiss = { custom = null },
        ) {
            MerkezTextField(
                value = text,
                onValueChange = { custom = it },
                label = "Model adı",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            )
        }
    }
}

/** Kartın iç boşluğunu taşan satır: ayar satırı kart kenarına kadar uzansın. */
private fun Modifier.bleed(): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val extra = MerkezSpacing.md.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/**
 * İki Google köprüsü aynı kalıpta: adres + jeton, bağlantı denemesi ve
 * kaldırma. Eskiden iki ayrı, birbirinden az farklı kopya vardı.
 */
@Composable
private fun BridgeCard(
    title: String,
    purpose: String,
    bridge: BridgeState,
    tokenLabel: String,
    tokenOptional: Boolean,
    savedHint: String?,
    help: InfoSpec,
    onSave: (url: String, token: String) -> Unit,
    onRemove: () -> Unit,
    onCheck: () -> Unit,
) {
    val fields = remember(bridge.url, tokenOptional) {
        listOf(
            CredentialField(
                key = "url",
                label = "Köprü adresi",
                secret = false,
                keyboardType = KeyboardType.Uri,
                placeholder = "https://script.google.com/…",
                initial = bridge.url,
            ),
            CredentialField(
                key = "token",
                label = tokenLabel,
                optional = tokenOptional,
            ),
        )
    }
    CredentialCard(
        title = title,
        purpose = purpose,
        savedHint = savedHint,
        fields = fields,
        onSave = { values -> onSave(values["url"].orEmpty(), values["token"].orEmpty()) },
        onRemove = onRemove,
        // Deneme kayıtlı bilgilerle yapılıyor; kayıt yokken düğme
        // gösterilmiyor (eski ekranda da yalnız kayıtlıyken vardı).
        onCheck = if (bridge.configured) ({ _ -> onCheck() }) else null,
        checkState = bridge.check,
        help = help,
        removeConfirmText = "Köprü adresi ve jeton bu telefondan silinir.",
    )
}

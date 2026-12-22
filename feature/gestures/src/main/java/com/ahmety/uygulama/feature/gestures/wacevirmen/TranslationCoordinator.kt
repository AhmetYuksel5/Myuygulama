package com.ahmety.uygulama.feature.gestures.wacevirmen


class TranslationCoordinator(
    private val llmEngine: LlmApiEngine = LlmApiEngine()
) {
    fun translateAndReply(
        settings: AppSettings,
        messageText: String,
        customerName: String,
        chatContext: List<ChatTurn>,
        withReply: Boolean = true
    ): TranslationOutcome {
        require(settings.hasApiKey()) {
            "Yapay zekâ anahtarı girilmemiş"
        }
        return llmEngine.runTurn(
            settings = settings,
            messageText = messageText,
            customerName = customerName,
            chatContext = chatContext,
            translateOnly = !withReply
        )
    }

    fun refineWithInstruction(
        settings: AppSettings,
        instruction: String,
        messageText: String,
        customerName: String,
        chatContext: List<ChatTurn>,
        targetLang: String,
        currentReplyForeign: String,
        currentReplyTurkish: String
    ): TranslationOutcome {
        require(settings.hasApiKey()) {
            "Yapay zekâ anahtarı girilmemiş"
        }
        return llmEngine.runTurn(
            settings = settings,
            messageText = messageText,
            customerName = customerName,
            chatContext = chatContext,
            instruction = instruction,
            currentReplyForeign = currentReplyForeign,
            currentReplyTurkish = currentReplyTurkish,
            targetLang = targetLang
        )
    }

    fun translateOnlyCustomText(
        settings: AppSettings,
        textToTranslate: String,
        targetLang: String
    ): TranslationOutcome {
        require(settings.hasApiKey()) {
            "Yapay zekâ anahtarı girilmemiş"
        }
        return llmEngine.runTurn(
            settings = settings,
            messageText = textToTranslate,
            customerName = "",
            chatContext = emptyList(),
            instruction = textToTranslate,
            targetLang = targetLang,
            directTranslateOnly = true
        )
    }
}

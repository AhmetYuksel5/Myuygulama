package com.ahmety.uygulama.ui.gestures

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.SettingsChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.wacevirmen.AppSettings
import com.ahmety.uygulama.feature.gestures.wacevirmen.ReplyTone
import com.ahmety.uygulama.feature.gestures.wacevirmen.SettingsRepository
import com.ahmety.uygulama.feature.gestures.wacevirmen.WaCevirmen
import com.ahmety.uygulama.feature.gestures.WhatsAppMessageBar

/**
 * WhatsApp özellikleri: mesaj çubuğu (Kopyala, Düzenle, Çevir) ve çevirmenin ayarları. Her değişiklik hemen kaydediliyor; servis
 * ayarı her çeviride yeniden okuyor, ayrı bir "Kaydet" düğmesi gerekmiyor.
 */
@Composable
fun WaCevirmenScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Anahtarlar sayfası; verilmezse eksik anahtar satırı düğmesiz görünür. */
    onOpenKeys: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val repo = remember { SettingsRepository(context) }
    var s by remember { mutableStateOf(repo.load()) }
    // Çeviri WhatsApp'taki çubuktan da kapatılabiliyor; buradaki eski kopya
    // kaydedilirse kapatılan çeviri kendiliğinden açılıyordu.
    fun update(next: AppSettings) {
        s = next.copy(assistantActive = repo.isAssistantActive())
        repo.save(s)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { s = s.copy(assistantActive = repo.isAssistantActive()) }
    val edge by rememberEdgeServiceState()

    // Kopyala, Düzenle ve Çevirmen ayrı ayrı (kullanıcı 2026-12-18: "WhatsApp özellikleri").
    var copyOn by remember { mutableStateOf(WhatsAppMessageBar.copyEnabled(context)) }
    var editOn by remember { mutableStateOf(WhatsAppMessageBar.editEnabled(context)) }

    MerkezScreen(title = "WhatsApp özellikleri", onBack = onBack, modifier = modifier) {
        if (edge != EdgeServiceState.WORKING) {
            settingsGroup(key = "hizmet") { EdgeServiceLine(edge) }
        }
        settingsGroup(key = "mesaj", title = "Mesaja dokununca") {
            SettingsSwitchRow(
                title = "Kopyala",
                checked = copyOn,
                onCheckedChange = {
                    copyOn = it
                    WhatsAppMessageBar.setCopyEnabled(context, it)
                },
            )
            SettingsSwitchRow(
                title = "Düzenle",
                checked = editOn,
                onCheckedChange = {
                    editOn = it
                    WhatsAppMessageBar.setEditEnabled(context, it)
                },
            )
            SettingsSwitchRow(
                title = "Çevir",
                checked = s.assistantActive,
                onCheckedChange = {
                    repo.saveAssistantActive(it)
                    s = s.copy(assistantActive = it)
                    WaCevirmen.syncActiveState(it)
                },
            )
        }
        settingsGroup(key = "genel", title = "Çeviri") {
            SettingsChoiceRow(
                title = "Cevap üslubu",
                choices = ReplyTone.entries.map { Choice(it, it.shortName()) },
                selected = s.tone,
                onSelect = { update(s.copy(tone = it)) },
            )
        }
        settingsGroup(key = "yz", title = "Yapay zekâ") {
            // Servis ve anahtar kutusu yok (kullanıcı 2026-12-18): anahtar Anahtarlar sayfasından,
            // burada yalnız model; liste anahtarı girilmiş servislerin modelleri.
            val models = remember { repo.availableModels() }
            if (models.isEmpty()) {
                StatusLine(
                    text = "Yapay zekâ anahtarı yok",
                    tone = StatusTone.Warning,
                    actionLabel = if (onOpenKeys != null) "Anahtar ekle" else null,
                    onAction = onOpenKeys,
                )
            } else {
                SettingsChoiceRow(
                    title = "Model",
                    choices = models.map { (p, m) -> Choice("${p.id}|${m.first}", m.second.substringBefore(" (")) },
                    selected = "${s.provider.id}|${s.model}",
                    onSelect = { id ->
                        val (p, m) = models.first { (p, m) -> "${p.id}|${m.first}" == id }
                        update(s.copy(provider = p, model = m.first, apiKey = repo.sharedKey(p)))
                    },
                )
            }
        }
        // İşletme bilgisi yok, kişisel kullanım: cevap yazılırken bilinmesi istenen şeyler.
        settingsGroup(key = "bilgiler") {
            MerkezTextField(
                value = s.businessContext,
                onValueChange = { update(s.copy(businessContext = it)) },
                label = "Cevap bilgilerim",
                singleLine = false,
                minLines = 4,
                modifier = Modifier
                    .settingsRow()
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
            )
        }
    }
}

/** Satırda sığan kısa ad; saklanan kimlik değişmiyor. */
private fun ReplyTone.shortName(): String = when (this) {
    ReplyTone.WARM_PROFESSIONAL -> "Sıcak"
    ReplyTone.FORMAL -> "Resmî"
    ReplyTone.FRIENDLY -> "Samimi"
    ReplyTone.CONCISE -> "Kısa"
}

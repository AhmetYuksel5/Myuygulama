package com.ahmety.uygulama.ui.gestures

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.SettingsChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.wacevirmen.AiProvider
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
fun WaCevirmenScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { SettingsRepository(context) }
    var s by remember { mutableStateOf(repo.load()) }
    fun update(next: AppSettings) {
        s = next
        repo.save(next)
    }
    // Ekrandan çıkarken yazı kutularındaki son hal de kaydedilsin.
    DisposableEffect(Unit) { onDispose { repo.save(s) } }

    // Kopyala, Düzenle ve Çevirmen ayrı ayrı (kullanıcı 2026-12-18: "WhatsApp özellikleri").
    var copyOn by remember { mutableStateOf(WhatsAppMessageBar.copyEnabled(context)) }
    var editOn by remember { mutableStateOf(WhatsAppMessageBar.editEnabled(context)) }

    MerkezScreen(title = "WhatsApp özellikleri", onBack = onBack, modifier = modifier) {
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
                    update(s.copy(assistantActive = it))
                    WaCevirmen.syncActiveState(it)
                },
            )
        }
        settingsGroup(key = "genel", title = "Çeviri") {
            SettingsChoiceRow(
                title = "Cevap üslubu",
                choices = ReplyTone.entries.map { Choice(it, it.label) },
                selected = s.tone,
                onSelect = { update(s.copy(tone = it)) },
            )
        }
        settingsGroup(key = "yz", title = "Yapay zekâ") {
            SettingsChoiceRow(
                title = "Servis",
                choices = AiProvider.entries.map { Choice(it, it.label) },
                selected = s.provider,
                onSelect = { update(s.copy(provider = it, model = it.defaultModel)) },
            )
            if (s.provider.models.isNotEmpty()) {
                SettingsChoiceRow(
                    title = "Model",
                    choices = s.provider.models.map { Choice(it.first, it.second) },
                    selected = s.model,
                    onSelect = { update(s.copy(model = it)) },
                )
            }
            Field("API anahtarı", s.apiKey, secret = true) { update(s.copy(apiKey = it)) }
            if (s.provider == AiProvider.CUSTOM) {
                Field("Adres", s.customBaseUrl) { update(s.copy(customBaseUrl = it)) }
                Field("Model", s.model) { update(s.copy(model = it)) }
            }
        }
        // İşletme bilgisi yok, kişisel kullanım: cevap yazılırken bilinmesi istenen şeyler.
        settingsGroup(key = "bilgiler", title = "Cevap bilgilerim") {
            Field("Cevap bilgilerim", s.businessContext, lines = 4) { update(s.copy(businessContext = it)) }
        }
    }
}

@Composable
private fun Field(title: String, value: String, secret: Boolean = false, lines: Int = 1, onChange: (String) -> Unit) {
    Column(
        Modifier
            .settingsRow()
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(title) },
            singleLine = lines == 1,
            minLines = lines,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

package com.ahmety.uygulama.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTonalButton
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.ScreenAskSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ekrana sor ayarları: kartta görünecek butonlar, sistem talimatı ve geçmiş.
 */
@Composable
fun ScreenAskSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()

    val actionStates = remember {
        mutableStateMapOf<ScreenAskSettings.Action, Boolean>().apply {
            ScreenAskSettings.Action.entries.forEach { action ->
                put(action, ScreenAskSettings.isActionEnabled(context, action))
            }
        }
    }
    var learnLevel by remember { mutableStateOf(ScreenAskSettings.learnLevel(context)) }
    var instructions by remember { mutableStateOf(ScreenAskSettings.instructions(context)) }
    var history by remember { mutableStateOf(ScreenAskSettings.history(context)) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    // Kaydet'e basmadan çıkınca yazılan talimat kayboluyordu.
    DisposableEffect(Unit) {
        onDispose {
            if (instructions != ScreenAskSettings.instructions(context)) {
                ScreenAskSettings.setInstructions(context, instructions)
            }
        }
    }

    fun copyAnswer(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MyUygulama", text))
        // Android 13 ve üstünde sistem kendi kopyalama balonunu gösteriyor.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbar.show("Kopyalandı")
    }

    MerkezScreen(title = "Ekrana sor", onBack = onBack, modifier = modifier) {
        settingsGroup(key = "main") {
            com.ahmety.uygulama.ui.gestures.FeatureSwitchRow("Ekrana sor", com.ahmety.uygulama.feature.gestures.FeatureSwitch.ASK_SCREEN)
        }
        settingsGroup(key = "buttons", title = "Butonlar") {
            ScreenAskSettings.Action.entries.forEach { action ->
                SettingsSwitchRow(
                    title = action.label,
                    checked = actionStates[action] == true,
                    onCheckedChange = { on ->
                        actionStates[action] = on
                        ScreenAskSettings.setActionEnabled(context, action, on)
                    },
                )
            }
            // Öğret açıksa tek ayar: seviye. Dil ekrandan anlaşılıyor.
            if (actionStates[ScreenAskSettings.Action.LEARN] == true) {
                com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow(
                    title = "Öğretme seviyesi",
                    options = ScreenAskSettings.LEVELS,
                    selected = learnLevel,
                    onSelect = {
                        learnLevel = it
                        ScreenAskSettings.setLearnLevel(context, it)
                    },
                    label = { if (it == ScreenAskSettings.LEVEL_HIGH) "İleri" else "Orta" },
                    dependent = true,
                )
            }
        }

        settingsGroup(key = "instructions", title = "Talimat") {
            Column(
                modifier = Modifier
                    .settingsRow()
                    .fillMaxWidth()
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    MerkezTextButton(
                        onClick = {
                            ScreenAskSettings.resetInstructions(context)
                            instructions = ScreenAskSettings.DEFAULT_INSTRUCTIONS
                            snackbar.show("Varsayılan talimata dönüldü")
                        },
                    ) {
                        Text("Varsayılan")
                    }
                    MerkezTonalButton(
                        onClick = {
                            ScreenAskSettings.setInstructions(context, instructions)
                            instructions = ScreenAskSettings.instructions(context)
                            snackbar.show("Kaydedildi")
                        },
                    ) {
                        Text("Kaydet")
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item(key = "history_header") {
                SectionHeader(
                    text = "Geçmiş",
                    action = {
                        MerkezTextButton(onClick = { confirmClear = true }) { Text("Temizle") }
                    },
                )
            }
            settingsGroup(key = "history_list") {
                history.forEach { entry ->
                    val open = expandedId == entry.id
                    Column(
                        modifier = Modifier
                            .settingsRow()
                            .fillMaxWidth()
                            .clickable { expandedId = if (open) null else entry.id }
                            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = entry.question,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = if (open) 4 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatHistoryTime(entry.timestamp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = MerkezSpacing.xs),
                            )
                        }
                        Text(
                            text = entry.answer,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (open) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (open) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                MerkezIconButton(onClick = { copyAnswer(entry.answer) }, tip = "Kopyala") {
                                    Icon(MerkezIcons.Copy, contentDescription = "Kopyala", modifier = Modifier.size(MerkezSizes.iconSmall))
                                }
                                MerkezIconButton(
                                    onClick = {
                                        ScreenAskSettings.deleteHistory(context, entry.id)
                                        history = ScreenAskSettings.history(context)
                                    },
                                    tip = "Sil",
                                ) {
                                    Icon(MerkezIcons.Trash, contentDescription = "Sil", modifier = Modifier.size(MerkezSizes.iconSmall))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        MerkezConfirmDialog(
            title = "${MerkezFormat.count(history.size, "soru")} silinsin mi?",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                confirmClear = false
                ScreenAskSettings.clearHistory(context)
                history = emptyList()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

private fun formatHistoryTime(ts: Long): String {
    if (ts <= 0L) return ""
    return SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("tr")).format(Date(ts))
}

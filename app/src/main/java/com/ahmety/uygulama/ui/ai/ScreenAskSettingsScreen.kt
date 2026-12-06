package com.ahmety.uygulama.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.ScreenAskSettings

/**
 * Ekrana sor ayarları: kartta görünecek butonlar ve sistem talimatı.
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
    var showAgent by remember { mutableStateOf(ScreenAskSettings.showAgent(context)) }
    var instructions by remember { mutableStateOf(ScreenAskSettings.instructions(context)) }

    MerkezScreen(title = "Ekrana sor", onBack = onBack, modifier = modifier) {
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
            SettingsSwitchRow(
                title = "Ajan düğmesi",
                checked = showAgent,
                onCheckedChange = {
                    showAgent = it
                    ScreenAskSettings.setShowAgent(context, it)
                },
            )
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
                    TextButton(
                        onClick = {
                            ScreenAskSettings.resetInstructions(context)
                            instructions = ScreenAskSettings.DEFAULT_INSTRUCTIONS
                            snackbar.show("Varsayılan talimata dönüldü")
                        },
                    ) {
                        Text("Varsayılan")
                    }
                    FilledTonalButton(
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
    }
}

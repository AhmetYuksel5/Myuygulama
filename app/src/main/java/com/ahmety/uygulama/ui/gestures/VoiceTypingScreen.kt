package com.ahmety.uygulama.ui.gestures

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.ai.AiSettings
import com.ahmety.uygulama.core.designsystem.ColorSwatchRow
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.Swatch
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.VoiceTyping
import kotlin.math.roundToInt

/**
 * Düğme renklerinin adları; [VoiceTyping.COLORS] ile aynı sırada. Eskiden
 * etiketsiz bir renk sırasıydı, neyi boyadığı anlaşılmıyordu.
 */
private val MIKROFON_RENK_ADLARI = listOf("Koyu gri", "Turuncu", "Mavi", "Yeşil", "Mor", "Siyah")

private val DUGME_BOYLARI = VoiceTyping.MIN_SIZE_DP.toInt()..VoiceTyping.MAX_SIZE_DP.toInt()

/**
 * Sesli yazma ayarları.
 *
 * Eskiden Tek elle imleç sayfasının içinde, başlığı yalnız uzun basınca
 * açıklanan bir bloktu. Eksik izin ya da anahtar yüzünden çalışmıyorsa
 * bunu ancak mikrofona dokununca öğreniyordun; artık sayfanın başında
 * yazıyor ve düzeltmenin yolu yanında.
 */
@Composable
fun VoiceTypingScreen(
    onBack: () -> Unit,
    onOpenAiKeys: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Ayar hizmetin okuduğu dosyada; hizmet her klavye açılışında bakıyor.
    val voicePrefs = remember {
        context.getSharedPreferences(VoiceTyping.PREFS, Context.MODE_PRIVATE)
    }
    val aiSettings = remember { AiSettings(context.applicationContext) }

    var voiceOn by remember { mutableStateOf(voicePrefs.getBoolean(VoiceTyping.KEY_ENABLED, true)) }
    var voicePreview by remember { mutableStateOf(voicePrefs.getBoolean(VoiceTyping.KEY_PREVIEW, true)) }
    var voiceSize by remember { mutableFloatStateOf(VoiceTyping.buttonSizeDp(voicePrefs)) }
    var voiceColor by remember { mutableIntStateOf(VoiceTyping.buttonColor(voicePrefs)) }

    fun micGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val edge by rememberEdgeServiceState()
    var hasMic by remember { mutableStateOf(micGranted()) }
    fun keyed() = aiSettings.configured || aiSettings.elevenKey.isNotBlank()
    var hasKey by remember { mutableStateOf(keyed()) }
    var eleven by remember { mutableStateOf(aiSettings.elevenKey.isNotBlank()) }
    fun lastError() = voicePrefs.getString(VoiceTyping.KEY_ENGINE_ERROR, null)
    var engineError by remember { mutableStateOf(lastError()) }

    // Bir kez reddedildikten sonra sistem izin penceresini artık göstermeyebiliyor
    // (kalıcı ret); o zaman düğme ölü kalmasın diye uygulama bilgisi sayfası açılır.
    var micDenied by remember { mutableStateOf(false) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasMic = micGranted()
        if (!ok) micDenied = true
    }

    // Anahtar başka sayfada eklenip geri dönülünce ya da izin sistem
    // ayarlarından verilince uyarı kendiliğinden kalksın.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMic = micGranted()
                hasKey = keyed()
                eleven = aiSettings.elevenKey.isNotBlank()
                engineError = lastError()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MerkezScreen(title = "Sesli yazma", onBack = onBack, modifier = modifier) {
        val broken = engineError.takeIf { eleven }
        if (!hasMic || !hasKey || broken != null || edge != EdgeServiceState.WORKING) {
            settingsGroup(key = "missing") {
                EdgeServiceLine(edge)
                if (!hasMic) {
                    StatusLine(
                        text = "Mikrofon izni yok",
                        tone = StatusTone.Warning,
                        actionLabel = if (micDenied) "Ayarları aç" else "İzin ver",
                        onAction = {
                            if (micDenied) {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            } else {
                                askMic.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    )
                }
                if (!hasKey) {
                    StatusLine(
                        text = "Sesli yazma anahtarı yok",
                        tone = StatusTone.Warning,
                        actionLabel = "Anahtar ekle",
                        onAction = onOpenAiKeys,
                    )
                }
                if (broken != null) {
                    StatusLine(text = broken, tone = StatusTone.Warning, actionLabel = "Anahtarlar", onAction = onOpenAiKeys)
                }
            }
        }

        settingsGroup(key = "button", title = "Mikrofon düğmesi") {
            SettingsSwitchRow(
                title = "Klavyenin üstünde mikrofon",
                checked = voiceOn,
                onCheckedChange = {
                    voiceOn = it
                    voicePrefs.edit().putBoolean(VoiceTyping.KEY_ENABLED, it).apply()
                },
                info = InfoSpec(
                    title = "Sesli yazma",
                    text = "Klavye açılınca köşede bir mikrofon çıkar. Dokun, konuş, yeniden dokun: " +
                        "söylediğin ElevenLabs ile (anahtarı yoksa OpenAI ile) yazıya çevrilip kutuya yazılır. Sürükleyerek " +
                        "taşıyabilir, kayıt sırasında uzun basarak iptal edebilirsin.",
                ),
            )
            SettingsSwitchRow(
                title = "Konuşurken yazıyı göster",
                checked = voicePreview,
                onCheckedChange = {
                    voicePreview = it
                    voicePrefs.edit().putBoolean(VoiceTyping.KEY_PREVIEW, it).apply()
                },
            )
            SettingsNavRow(
                title = "Yazıya çeviren",
                value = when {
                    eleven -> "ElevenLabs"
                    hasKey -> "OpenAI"
                    else -> "Yok"
                },
                onClick = onOpenAiKeys,
            )
            SettingsSliderRow(
                title = "Düğme boyutu",
                value = voiceSize,
                onValueChange = { voiceSize = it },
                onValueChangeFinished = {
                    voicePrefs.edit().putFloat(VoiceTyping.KEY_SIZE, voiceSize).apply()
                },
                valueRange = VoiceTyping.MIN_SIZE_DP..VoiceTyping.MAX_SIZE_DP,
                step = 2f,
                valueLabel = { MerkezFormat.word(it.roundToInt(), DUGME_BOYLARI, SIMGE_SOZLERI) },
                startLabel = "Küçük",
                endLabel = "Büyük",
            )
            Column(
                modifier = Modifier
                    .settingsRow()
                    .fillMaxWidth()
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                Text("Düğme rengi") // Varsayılan stil satır başlığıyla aynı
                val colors = VoiceTyping.COLORS
                ColorSwatchRow(
                    swatches = colors.mapIndexed { i, c ->
                        Swatch(Color(c), MIKROFON_RENK_ADLARI.getOrElse(i) { "Renk ${i + 1}" })
                    },
                    selectedIndex = colors.indexOf(voiceColor),
                    onSelect = { i ->
                        voiceColor = colors[i]
                        voicePrefs.edit().putInt(VoiceTyping.KEY_COLOR, colors[i]).apply()
                    },
                )
            }
        }
    }
}

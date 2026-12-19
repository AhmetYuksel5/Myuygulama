package com.ahmety.uygulama.ui.gestures

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.designsystem.MerkezTokens
import com.ahmety.uygulama.core.designsystem.R as DsR
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.feature.gestures.AfterCall
import com.ahmety.uygulama.feature.gestures.CallButtons
import com.ahmety.uygulama.feature.gestures.InCallBar
import com.ahmety.uygulama.feature.gestures.NotificationFilterStore

/**
 * Aramayla ilgili her şey tek sayfada: görüşme sonu kartı, gelen aramada
 * alttaki düğmeler. "Numaralar" kısayolu kalktı (kullanıcı 2026-12-15: "işlevsiz").
 *
 * Gelen arama düğmeleri üç ayrı izne dayanıyor ve biri eksikken sessizce
 * çalışmıyordu; bu yüzden anahtar açıkken üç izin her zaman satır satır
 * görünüyor, eksik olanın yanında düzeltme düğmesi var. Tanı için duran
 * "son arama bildirimi" Sorun giderme'ye taşındı.
 */
@Composable
fun CallsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    var afterCall by remember { mutableStateOf(AfterCall.isEnabled(context)) }
    var afterSeconds by remember { mutableIntStateOf(AfterCall.seconds(context)) }
    var afterBottom by remember { mutableStateOf(AfterCall.atBottom(context)) }
    var hasPerms by remember { mutableStateOf(AfterCall.hasPermissions(context) && granted(Manifest.permission.CALL_PHONE)) }
    var callButtons by remember { mutableStateOf(CallButtons.isEnabled(context)) }
    var inCallBar by remember { mutableStateOf(InCallBar.isEnabled(context)) }
    var phoneState by remember { mutableStateOf(granted(Manifest.permission.READ_PHONE_STATE)) }
    var answerCalls by remember { mutableStateOf(CallButtons.canControlCalls(context)) }
    var listenerOn by remember { mutableStateOf(NotificationFilterStore.isEnabled(context)) }

    fun refresh() {
        hasPerms = AfterCall.hasPermissions(context) && granted(Manifest.permission.CALL_PHONE)
        phoneState = granted(Manifest.permission.READ_PHONE_STATE)
        answerCalls = CallButtons.canControlCalls(context)
        listenerOn = NotificationFilterStore.isEnabled(context)
    }

    // Telefon izni iki özelliğin ortak izni; hangisinden verilirse verilsin
    // iki bölüm birlikte tazelenir.
    val askPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh()
    }
    fun requestAfterCallPerms() =
        askPerms.launch(
            arrayOf(
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.CALL_PHONE,
            ),
        )
    fun requestRingPerms() =
        askPerms.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))

    // Bildirim erişimi sistem ayarlarından açılıp dönülünce satır tazelensin.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MerkezScreen(title = "Arama kartı", onBack = onBack) {
        settingsGroup(key = "after", title = "Görüşme sonu") {
            SettingsSwitchRow(
                title = "Görüşme sonu mesaj kartı",
                checked = afterCall,
                onCheckedChange = {
                    afterCall = it
                    AfterCall.setEnabled(context, it)
                    if (it && !hasPerms) requestAfterCallPerms()
                },
                info = InfoSpec(
                    title = "Görüşme sonu mesaj kartı",
                    text = "Görüşme kapanınca küçük bir kart çıkar: WhatsApp'tan yaz, " +
                        "SMS gönder, geri ara. Numarayı kaydetmen gerekmez. Karta dokununca süre durur.",
                ),
            )
            SettingsSegmentedRow(
                title = "Ne kadar açık kalsın",
                options = AfterCall.DURATIONS,
                selected = afterSeconds,
                onSelect = {
                    afterSeconds = it
                    AfterCall.setSeconds(context, it)
                },
                label = { if (it == 0) "Kapatma" else "$it sn" },
                enabled = afterCall,
                dependent = true,
            )
            SettingsSegmentedRow(
                title = "Kartın yeri",
                options = listOf(false, true),
                selected = afterBottom,
                onSelect = {
                    afterBottom = it
                    AfterCall.setAtBottom(context, it)
                },
                label = { if (it) "Altta" else "Üstte" },
                enabled = afterCall,
                dependent = true,
            )
            if (afterCall && !hasPerms) {
                StatusLine(
                    text = "Telefon ve arama kaydı izni yok",
                    tone = StatusTone.Warning,
                    actionLabel = "İzin ver",
                    onAction = { requestAfterCallPerms() },
                )
            }
        }

        settingsGroup(key = "gorusme", title = "Görüşme sırasında") {
            SettingsSwitchRow(
                title = "Sonlandır ve WhatsApp butonu",
                checked = inCallBar,
                onCheckedChange = {
                    inCallBar = it
                    InCallBar.setEnabled(context, it)
                },
            )
            InCallBarPreview(enabled = inCallBar)
            // Kapatma izinsiz de çalışıyor (arama ekranındaki düğmeye basılıyor) ama
            // izinle başka uygulamadayken de anında kapanıyor.
            if (inCallBar && !answerCalls) {
                StatusLine(
                    text = "Aramaları yanıtlama izni yok",
                    tone = StatusTone.Warning,
                    actionLabel = "İzin ver",
                    onAction = { askPerms.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS)) },
                )
            }
        }

        settingsGroup(key = "incoming", title = "Gelen arama") {
            SettingsSwitchRow(
                title = "Cevapla ve reddet butonu",
                checked = callButtons,
                onCheckedChange = {
                    callButtons = it
                    CallButtons.setEnabled(context, it)
                    if (it && !(phoneState && answerCalls)) requestRingPerms()
                },
                info = InfoSpec(
                    title = "Cevapla ve reddet butonu",
                    text = "Bir uygulama açıkken arama gelince düğmeler başparmak hizasında da çıkar. " +
                        "Telefonun kendi aramalarında da çıkması için telefon ve aramaları yanıtlama " +
                        "izni, arayanı görmek için bildirim erişimi gerekiyor.",
                ),
            )
            // Düğmelerin ekranda nasıl göründüğü (kullanıcı 2026-12-18: "görsel olarak göster").
            CallButtonsPreview(enabled = callButtons)
            // Verilmiş izin burada yazmıyor; hepsi İzinler sayfasında toplu (kullanıcı 2026-12-18).
            // Yalnız eksik olan, açma düğmesiyle görünüyor.
            if (callButtons && !phoneState) {
                StatusLine(
                    text = "Telefon izni yok",
                    tone = StatusTone.Warning,
                    actionLabel = "İzin ver",
                    onAction = { askPerms.launch(arrayOf(Manifest.permission.READ_PHONE_STATE)) },
                )
            }
            if (callButtons && !answerCalls) {
                StatusLine(
                    text = "Aramaları yanıtlama izni yok",
                    tone = StatusTone.Warning,
                    actionLabel = "İzin ver",
                    onAction = { askPerms.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS)) },
                )
            }
            if (callButtons && !listenerOn) {
                StatusLine(
                    text = "Bildirim erişimi kapalı",
                    tone = StatusTone.Warning,
                    actionLabel = "Aç",
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                )
            }
        }

    }
}

/** Gelen aramada çıkan iki düğmenin küçük örneği: renk, simge ve sıra aynı. */
@Composable
private fun CallButtonsPreview(enabled: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .alpha(if (enabled) 1f else 0.45f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PreviewPill("Reddet", Color(MerkezTokens.Fixed.DANGER), DsR.drawable.mz_ic_call_end, Modifier.weight(1f))
        PreviewPill("Cevapla", Color(MerkezTokens.Fixed.CALL), DsR.drawable.mz_ic_phone, Modifier.weight(1f))
    }
}

@Composable
private fun PreviewPill(label: String, fill: Color, icon: Int, modifier: Modifier) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(fill),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Görüşme sırasındaki butonun örneği: iki yarı bitişik, solda kırmızı, sağda WhatsApp yeşili. */
@Composable
private fun InCallBarPreview(enabled: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .alpha(if (enabled) 1f else 0.45f),
        horizontalArrangement = Arrangement.Center,
    ) {
        Row(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))) {
            Box(Modifier.width(56.dp).fillMaxHeight().background(Color(MerkezTokens.Fixed.DANGER)), contentAlignment = Alignment.Center) {
                Icon(painterResource(DsR.drawable.mz_ic_call_end), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Box(Modifier.width(56.dp).fillMaxHeight().background(Color(MerkezTokens.Fixed.WHATSAPP)), contentAlignment = Alignment.Center) {
                Icon(painterResource(DsR.drawable.mz_ic_chat), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }
}

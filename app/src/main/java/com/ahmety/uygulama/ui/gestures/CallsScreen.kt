package com.ahmety.uygulama.ui.gestures

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.ahmety.uygulama.feature.gestures.NotificationFilterStore
import com.ahmety.uygulama.feature.gestures.Shortcut
import com.ahmety.uygulama.feature.gestures.ShortcutKind
import com.ahmety.uygulama.feature.gestures.ShortcutStore
import com.ahmety.uygulama.feature.gestures.WhatsAppMessageBar

/** Kısayol çubuğunda "Numaralar" kısayolunun saklanan adı. */
private const val NUMBERS_KEY = "numbers"

/**
 * Aramayla ilgili her şey tek sayfada: görüşme sonu kartı, gelen aramada
 * alttaki düğmeler ve "Numaralar" kısayolu.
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
    var waBar by remember { mutableStateOf(WhatsAppMessageBar.isEnabled(context)) }
    var hasPerms by remember { mutableStateOf(AfterCall.hasPermissions(context) && granted(Manifest.permission.CALL_PHONE)) }
    var callButtons by remember { mutableStateOf(CallButtons.isEnabled(context)) }
    var phoneState by remember { mutableStateOf(granted(Manifest.permission.READ_PHONE_STATE)) }
    var answerCalls by remember { mutableStateOf(CallButtons.canControlCalls(context)) }
    var listenerOn by remember { mutableStateOf(NotificationFilterStore.isEnabled(context)) }
    val store = remember { ShortcutStore(context) }
    var numbersAdded by remember {
        mutableStateOf(store.items.any { it.kind == ShortcutKind.SYSTEM && it.value == NUMBERS_KEY })
    }

    fun refresh() {
        hasPerms = AfterCall.hasPermissions(context) && granted(Manifest.permission.CALL_PHONE)
        phoneState = granted(Manifest.permission.READ_PHONE_STATE)
        answerCalls = CallButtons.canControlCalls(context)
        listenerOn = NotificationFilterStore.isEnabled(context)
        numbersAdded = store.items.any { it.kind == ShortcutKind.SYSTEM && it.value == NUMBERS_KEY }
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
                label = { if (it == 0) "Kapanmasın" else "$it sn" },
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

        // WhatsApp'ta mesaja dokununca Kopyala / Düzenle çubuğu (kullanıcı 2026-12-13).
        settingsGroup(key = "whatsapp", title = "WhatsApp") {
            SettingsSwitchRow(
                title = "Mesaja dokununca Kopyala ve Düzenle",
                checked = waBar,
                onCheckedChange = {
                    waBar = it
                    WhatsAppMessageBar.setEnabled(context, it)
                },
            )
        }

        settingsGroup(key = "incoming", title = "Gelen arama") {
            SettingsSwitchRow(
                title = "Cevapla ve Reddet aşağıda dursun",
                checked = callButtons,
                onCheckedChange = {
                    callButtons = it
                    CallButtons.setEnabled(context, it)
                    if (it && !(phoneState && answerCalls)) requestRingPerms()
                },
                info = InfoSpec(
                    title = "Cevapla ve Reddet",
                    text = "Bir uygulama açıkken arama gelince düğmeler başparmak hizasında da çıkar. " +
                        "Telefonun kendi aramalarında da çıkması için telefon ve aramaları yanıtlama " +
                        "izni, arayanı görmek için bildirim erişimi gerekiyor.",
                ),
            )
            if (callButtons) {
                StatusLine(
                    text = if (phoneState) "Telefon izni verildi" else "Telefon izni yok",
                    tone = if (phoneState) StatusTone.Ok else StatusTone.Warning,
                    actionLabel = if (phoneState) null else "İzin ver",
                    onAction = { askPerms.launch(arrayOf(Manifest.permission.READ_PHONE_STATE)) },
                )
                StatusLine(
                    text = if (answerCalls) "Aramaları yanıtlama izni verildi" else "Aramaları yanıtlama izni yok",
                    tone = if (answerCalls) StatusTone.Ok else StatusTone.Warning,
                    actionLabel = if (answerCalls) null else "İzin ver",
                    onAction = { askPerms.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS)) },
                )
                StatusLine(
                    text = if (listenerOn) "Bildirim erişimi açık" else "Bildirim erişimi kapalı",
                    tone = if (listenerOn) StatusTone.Ok else StatusTone.Warning,
                    actionLabel = if (listenerOn) null else "Aç",
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                )
            }
        }

        settingsGroup(key = "shortcut", title = "Kısayol") {
            SettingsSwitchRow(
                title = "Numaralar kısayolu",
                checked = numbersAdded,
                onCheckedChange = { on ->
                    // Açmak çubuğun sonuna ekler, kapatmak her kopyasını kaldırır;
                    // eskiden yalnız eklenebiliyordu, kaldırmak Kısayol çubuğundan
                    // aranıp bulunmayı gerektiriyordu.
                    if (on) {
                        if (!numbersAdded) {
                            store.add(Shortcut(ShortcutKind.SYSTEM, NUMBERS_KEY, "Numaralar"))
                        }
                    } else {
                        store.items = store.items.filterNot {
                            it.kind == ShortcutKind.SYSTEM && it.value == NUMBERS_KEY
                        }
                    }
                    numbersAdded = on
                },
                info = InfoSpec(
                    title = "Numaralar kısayolu",
                    text = "Ekrandaki telefon numaralarını listeler: telefondan ara ya da WhatsApp'tan yaz.",
                ),
            )
        }
    }
}

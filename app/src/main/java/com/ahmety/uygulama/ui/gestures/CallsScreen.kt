package com.ahmety.uygulama.ui.gestures

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezTopBar
import com.ahmety.uygulama.feature.gestures.AfterCall
import com.ahmety.uygulama.feature.gestures.CallButtons
import com.ahmety.uygulama.feature.gestures.Shortcut
import com.ahmety.uygulama.feature.gestures.ShortcutKind
import com.ahmety.uygulama.feature.gestures.ShortcutStore

/**
 * Aramayla ilgili her şey tek sayfada: görüşme sonu kartı, gelen aramada
 * alttaki düğmeler ve "Numaralar" kısayolu. Önceden Tek elle imleç
 * sayfasının dibinde, kapanma geçmişinin altında kalıyordu ve bulunamadı.
 */
@Composable
fun CallsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    var afterCall by remember { mutableStateOf(AfterCall.isEnabled(context)) }
    var afterSeconds by remember { mutableIntStateOf(AfterCall.seconds(context)) }
    var hasPerms by remember { mutableStateOf(AfterCall.hasPermissions(context)) }
    var callButtons by remember { mutableStateOf(CallButtons.isEnabled(context)) }
    fun ringPermsOk() = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED && CallButtons.canControlCalls(context)
    var ringPerms by remember { mutableStateOf(ringPermsOk()) }
    val askRingPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ringPerms = ringPermsOk()
        hasPerms = AfterCall.hasPermissions(context)
    }
    var lastSeen by remember { mutableStateOf(CallButtons.lastSeen(context)) }
    val store = remember { ShortcutStore(context) }
    var numbersAdded by remember {
        mutableStateOf(store.items.any { it.kind == ShortcutKind.SYSTEM && it.value == "numbers" })
    }
    val askPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerms = AfterCall.hasPermissions(context)
    }
    fun requestPerms() = askPerms.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MerkezTopBar(title = "Aramalar", onBack = onBack)

        Toggle(
            label = "Görüşme bitince WhatsApp / SMS kartı",
            checked = afterCall,
            hint = "Görüşme kapanınca ekranın üstünde küçük kart: WhatsApp'tan yaz, Business, SMS. " +
                "Numarayı kaydetmek gerekmez. Karta dokununca sayaç durur.",
        ) {
            afterCall = it
            AfterCall.setEnabled(context, it)
            if (it && !hasPerms) requestPerms()
        }
        if (afterCall) {
            Text("Kart ne kadar açık kalsın", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AfterCall.DURATIONS.forEach { sec ->
                    FilterChip(
                        selected = afterSeconds == sec,
                        onClick = {
                            afterSeconds = sec
                            AfterCall.setSeconds(context, sec)
                        },
                        label = { Text(if (sec == 0) "Kapanmasın" else "$sec sn") },
                    )
                }
            }
            if (!hasPerms) {
                TextButton(onClick = { requestPerms() }) { Text("Telefon ve arama kaydı iznini ver") }
            }
        }

        Toggle(
            label = "Gelen aramada Cevapla / Reddet aşağıda",
            checked = callButtons,
            hint = "Bir uygulama açıkken arama gelince düğmeler başparmak hizasında da çıkar. " +
                "Bildirim süzgecinin izni açık olmalı.",
        ) {
            callButtons = it
            CallButtons.setEnabled(context, it)
            if (it && !ringPerms) {
                askRingPerms.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))
            }
        }
        if (callButtons && !ringPerms) {
            Text(
                "Telefonun kendi aramalarında da çıkması için telefon durumu ve aramaları yanıtlama izni gerekiyor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = {
                askRingPerms.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))
            }) { Text("İzinleri ver") }
        }
        if (callButtons && lastSeen.isNotBlank()) {
            Text("Son arama bildirimi (tanı için)", style = MaterialTheme.typography.labelLarge)
            Text(lastSeen, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Arama bildirimi", lastSeen))
                lastSeen = CallButtons.lastSeen(context)
            }) { Text("Kopyala") }
        }

        Text("Numaralar kısayolu", style = MaterialTheme.typography.labelLarge)
        Text(
            "Ekrandaki numaraları listeler: telefondan ara, WhatsApp'tan yaz.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (numbersAdded) {
            Text("Kısayol çubuğunda.", style = MaterialTheme.typography.bodyMedium)
        } else {
            OutlinedButton(onClick = {
                store.add(Shortcut(ShortcutKind.SYSTEM, "numbers", "Numaralar"))
                numbersAdded = true
            }) { Text("Kısayol çubuğuna ekle") }
        }
    }
}

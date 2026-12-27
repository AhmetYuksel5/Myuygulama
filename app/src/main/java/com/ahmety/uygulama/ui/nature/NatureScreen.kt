package com.ahmety.uygulama.ui.nature

import android.Manifest
import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.ai.NatureKind
import com.ahmety.uygulama.core.ai.NatureReport
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezCard
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSegmented
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.MerkezTonalButton
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.ui.permissions.hasPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Doğa: bitkiyi ya da taşı fotoğraftan tanıma.
 *
 * Deneme sayfası (kullanıcı 2026-12-27: "bir sayfa aç, olmadı sileriz"):
 * silmek için bu klasör, core/ai'deki Nature* dosyaları ve Route.NATURE yeter.
 */
@Composable
fun NatureScreen(
    onBack: () -> Unit,
    onOpenKeys: () -> Unit,
    viewModel: NatureViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    var kind by rememberSaveable { mutableStateOf(NatureKind.PLANT) }
    var askedPlace by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(state.openId) { listState.scrollToItem(0) }

    // Ad sabit: kamera öne gelince sistem uygulamayı kapatırsa dönüşte aynı dosya okunuyor.
    val shotUri = remember {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(context.cacheDir, "doga_cekim.jpg"))
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) viewModel.add(shotUri, kind, here = true)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.add(uri, kind, here = false)
    }
    fun takePhoto() {
        runCatching { camera.launch(shotUri) }.onFailure { snackbar.show("Kamera bulunamadı") }
    }
    // Konum verilmezse de çekim sürüyor; yalnız yöre boş kalıyor.
    val placePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { takePhoto() }

    val open = state.open
    val leave = { if (state.openId != null) viewModel.close() else onBack() }
    BackHandler(enabled = state.openId != null) { viewModel.close() }

    MerkezScreen(
        title = "Doğa",
        onBack = leave,
        listState = listState,
        actions = {
            if (open != null) {
                IconButton(onClick = { deleting = open.id }) { Icon(MerkezIcons.Trash, contentDescription = "Sil") }
            }
        },
    ) {
        if (open == null) {
            item(key = "tur") {
                MerkezSegmented(
                    options = NatureKind.entries,
                    selected = kind,
                    onSelect = { kind = it },
                    label = { it.label },
                )
            }
            item(key = "cek") {
                Row(
                    Modifier.fillMaxWidth().padding(top = MerkezSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
                ) {
                    val ready = state.configured && !state.busy
                    MerkezButton(
                        onClick = {
                            if (askedPlace || context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                                takePhoto()
                            } else {
                                askedPlace = true
                                placePermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        },
                        enabled = ready,
                        modifier = Modifier.weight(1f),
                    ) { Text("Fotoğraf çek", maxLines = 1) }
                    MerkezTonalButton(
                        onClick = {
                            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = ready,
                        modifier = Modifier.weight(1f),
                    ) { Text("Galeri", maxLines = 1) }
                }
            }
        }
        if (!state.configured) {
            item(key = "anahtar") {
                StatusCard(
                    title = "Yapay zeka anahtarı girilmemiş",
                    tone = StatusTone.Warning,
                    modifier = Modifier.padding(top = MerkezSpacing.sm),
                    actionLabel = "Gir",
                    onAction = onOpenKeys,
                )
            }
        }
        if (open != null) {
            item(key = "foto_${open.id}") {
                Photo(open.photo, edge = 1200, Modifier.fillMaxWidth().height(240.dp))
            }
        }
        if (state.busy) {
            item(key = "bekle") {
                InlineProgress("Tanınıyor", Modifier.padding(vertical = MerkezSpacing.sm))
            }
        }
        state.error?.let { message ->
            item(key = "hata") {
                ErrorState(
                    message = message,
                    inline = true,
                    actionLabel = if (open != null) "Yeniden dene" else null,
                    onAction = if (open != null) ({ viewModel.retry() }) else null,
                )
            }
        }
        if (open != null) {
            val report = open.report
            if (report != null) {
                reportItems(open, report, busy = state.busy, onChoose = { viewModel.retry(chosen = it) })
                if (open.kind == NatureKind.STONE) {
                    item(key = "deney_${open.id}") {
                        StoneTests(enabled = state.configured && !state.busy, onSend = { viewModel.retry(tests = it) })
                    }
                }
            } else if (!state.busy && state.error == null) {
                item(key = "tani") {
                    MerkezButton(
                        onClick = { viewModel.retry() },
                        enabled = state.configured,
                        modifier = Modifier.fillMaxWidth().padding(top = MerkezSpacing.sm),
                    ) { Text("Tanı") }
                }
            }
        } else if (state.records.isNotEmpty()) {
            item(key = "h_kayit") { SectionHeader("Kayıtlar") }
            items(state.records, key = { it.id }) { record ->
                MerkezListRow(
                    headline = record.report?.title ?: "Tanınmadı",
                    supporting = listOf(record.place, date(record.id)).filter { it.isNotBlank() }.joinToString(" · "),
                    leading = { Photo(record.photo, edge = 160, Modifier.size(56.dp)) },
                    onClick = { viewModel.open(record.id) },
                    onLongClick = { deleting = record.id },
                    contentPadding = PaddingValues(vertical = MerkezSpacing.xs),
                )
            }
        }
    }

    deleting?.let { id ->
        MerkezConfirmDialog(
            title = "Kayıt silinsin mi?",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                viewModel.delete(id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

private fun LazyListScope.reportItems(
    record: NatureRecord,
    report: NatureReport,
    busy: Boolean,
    onChoose: (Int) -> Unit,
) {
    item(key = "baslik") {
        Column(Modifier.padding(vertical = MerkezSpacing.sm)) {
            Text(report.title, style = MaterialTheme.typography.headlineSmall)
            val second = listOf(report.subtitle, record.place).filter { it.isNotBlank() }.joinToString(" · ")
            if (second.isNotBlank()) {
                Text(
                    second,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (report.danger.isNotEmpty()) {
        item(key = "tehlike") {
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
                report.danger.forEach { StatusCard(title = it, tone = StatusTone.Error) }
                Spacer(Modifier)
            }
        }
    }
    if (report.cautions.isNotEmpty()) {
        item(key = "uyari") {
            StatusCard(
                title = report.cautions.first(),
                tone = StatusTone.Warning,
                summary = report.cautions.drop(1).joinToString("\n").ifBlank { null },
            )
        }
    }
    item(key = "adaylar") {
        SectionHeader("Adaylar")
        MerkezCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = MerkezSpacing.xxs)) {
            report.candidates.forEachIndexed { index, candidate ->
                // Taşta aday seçmek kartı değiştirmiyor; onu deney sonuçları ayırıyor.
                val pickable = record.kind == NatureKind.PLANT && index != report.selected && !busy
                MerkezListRow(
                    headline = candidate.name.ifBlank { candidate.scientific },
                    supporting = candidate.scientific.takeIf { candidate.name.isNotBlank() && it.isNotBlank() },
                    trailing = {
                        Text(
                            "%${candidate.score}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (index == report.selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = if (pickable) ({ onChoose(index) }) else null,
                    contentPadding = PaddingValues(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
                )
            }
        }
    }
    item(key = "kunye") {
        SectionHeader("Künye")
        MerkezCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                report.facts.forEach { (label, value) ->
                    Column {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(value, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
    report.sections.forEach { section ->
        item(key = "b_${section.title}") {
            SectionHeader(section.title)
            MerkezCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
                    section.lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
}

/** Fotoğrafın göremediği üç özellik ve çizgi rengi; cevaplar yeni tanımaya ekleniyor. */
@Composable
private fun StoneTests(enabled: Boolean, onSend: (String) -> Unit) {
    val options = listOf("—", "Evet", "Hayır")
    var glass by rememberSaveable { mutableStateOf("—") }
    var magnet by rememberSaveable { mutableStateOf("—") }
    var fizz by rememberSaveable { mutableStateOf("—") }
    var streak by rememberSaveable { mutableStateOf("") }
    val answers = listOf("Camı çiziyor" to glass, "Mıknatıs çekiyor" to magnet, "Sirkede köpürüyor" to fizz)
        .filter { it.second != "—" }
        .map { "${it.first}: ${it.second}" } +
        listOfNotNull(streak.trim().takeIf { it.isNotBlank() }?.let { "Çizgi rengi: $it" })

    Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
        SettingsGroup(title = "Deney") {
            SettingsSegmentedRow("Camı çiziyor", options, glass, { glass = it }, { it })
            SettingsSegmentedRow("Mıknatıs çekiyor", options, magnet, { magnet = it }, { it })
            SettingsSegmentedRow("Sirkede köpürüyor", options, fizz, { fizz = it }, { it })
        }
        MerkezTextField(
            value = streak,
            onValueChange = { streak = it },
            label = "Çizgi rengi",
            modifier = Modifier.fillMaxWidth(),
        )
        MerkezButton(
            onClick = { onSend(answers.joinToString(", ")) },
            enabled = enabled && answers.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Yeniden değerlendir") }
    }
}

@Composable
private fun Photo(file: File, edge: Int, modifier: Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / edge).coerceAtLeast(1))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        bitmap?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

private fun date(millis: Long): String =
    SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("tr")).format(Date(millis))

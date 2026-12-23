package com.ahmety.uygulama.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.MerkezAlertDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone

/**
 * Güncelleme penceresi: açılır açılmaz denetler.
 *
 * Ayrı bir sayfaya gidip düğmeye basmak gereksiz bir adımdı; burada
 * açılışta denetim başlıyor ve sonuç aynı pencerede görünüyor. Her durum
 * tipli: internet yokken "güncel" denmiyor, indirme yarıda kalınca yeni
 * sürüm bilgisi kaybolmuyor ve hep tam iki düğme var (solda geri çekilme,
 * sağda o anın tek işi).
 */
@Composable
fun UpdateDialog(
    onDismiss: () -> Unit,
    viewModel: UpdateViewModel = hiltViewModel(),
    /** Açılışta yeni sürüm bulunduğu için kendiliğinden açıldı: yeniden bakmaya gerek yok. */
    fromLaunch: Boolean = false,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.refreshInstallPermission()
        if (!fromLaunch) viewModel.check()
    }

    // 'İzin ver' sistem ayarına gidiyor; dönüşte izin yeniden okunmazsa
    // düğme izin verilmiş olsa da 'İzin ver' olarak kalıyordu.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshInstallPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val downloading = state.downloadProgress != null
    val available = state.available
    val busy = state.checking || downloading || state.installing

    MerkezAlertDialog(
        onDismissRequest = onDismiss,
        // Otomatik güncelleme ana ekranda ayrı satır kaplıyordu; güncellemeyle
        // ilgili olduğu için bu pencerenin başlığına taşındı (kullanıcı 2026-12-13).
        title = {
            var auto by remember { mutableStateOf(UpdateChecker.autoUpdate(context)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (fromLaunch) "Yeni sürüm var" else "Güncelleme", modifier = Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .toggleable(value = auto, role = Role.Switch) {
                            auto = it
                            UpdateChecker.setAutoUpdate(context, it)
                        }
                        .heightIn(min = MerkezSizes.touch)
                        .padding(start = MerkezSpacing.xs),
                ) {
                    Text("Otomatik", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(MerkezSpacing.sm))
                    Switch(checked = auto, onCheckedChange = null)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                if (available != null) {
                    Text(
                        text = versionLine(state.currentVersion, available),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    )
                    ReleaseNotes(available.notes)
                }

                when {
                    state.checking -> InlineProgress("Denetleniyor…")
                    state.installing -> InlineProgress("Kuruluyor…")
                    downloading -> InlineProgress("İndiriliyor…", progress = state.downloadProgress)
                    state.installFailed && available != null ->
                        ErrorState("Güncelleme kurulamadı.", inline = true)
                    state.downloadFailed && available != null ->
                        ErrorState("İndirme yarıda kaldı.", inline = true)
                    state.checkFailed ->
                        ErrorState("Denetlenemedi. İnternet bağlantını kontrol et.", inline = true)
                    available == null && state.upToDate -> {
                        // Yeşil zeminli kart: tek satırlık soluk yeşil yazı
                        // gözden kaçıyordu (kullanıcı 2026-12-13).
                        StatusCard(
                            title = buildString {
                                append("En güncel sürümü kullanıyorsun")
                                if (state.currentVersion.isNotBlank()) append(" (${state.currentVersion})")
                            },
                            tone = StatusTone.Ok,
                        )
                        if (state.currentNotes.isNotBlank()) {
                            ReleaseNotes(state.currentNotes)
                        }
                    }
                    // Henüz sonuç yok (açılıştan gelip bilgi kaybolduysa):
                    // yalnız kurulu sürüm.
                    available == null -> Text(
                        text = if (state.currentVersion.isBlank()) "Sürüm bilinmiyor" else "Sürüm ${state.currentVersion}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // İzin yalnız kurulacak bir şey varken sorun; güncelken bu
                // uyarı gereksiz bir kaygıydı.
                if (available != null && !state.canInstall) {
                    StatusLine(
                        text = "Kurmak için ‘Bilinmeyen uygulamaları yükle’ izni gerekiyor",
                        tone = StatusTone.Warning,
                    )
                }
            }
        },
        // Sağda o anın tek işi. Süren bir iş varken düğme yerinde ama
        // devre dışı: düğmeler gelip gidince pencere zıplıyordu.
        confirmButton = {
            when {
                available != null && !state.canInstall -> MerkezTextButton(
                    onClick = {
                        viewModel.openInstallPermissionSettings { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                    },
                ) { Text("İzin ver") }

                available != null -> MerkezTextButton(
                    onClick = { viewModel.downloadAndInstall() },
                    enabled = !busy,
                ) {
                    Text(if (state.downloadFailed || state.installFailed) "Yeniden dene" else "Güncelle")
                }

                state.checkFailed -> MerkezTextButton(onClick = { viewModel.check() }, enabled = !busy) {
                    Text("Yeniden dene")
                }

                // Güncelken denetlenecek bir şey yok: tek düğme Kapat.
                state.upToDate -> MerkezTextButton(onClick = onDismiss) { Text("Kapat") }

                else -> MerkezTextButton(onClick = { viewModel.check() }, enabled = !busy) {
                    Text("Denetle")
                }
            }
        },
        // Kapatma her durumda açık: indirme takılırsa pencereden çıkışın
        // hiçbir yolu kalmıyordu. İndirme görünüm modelinde sürdüğü için
        // pencereyi kapatmak indirmeyi iptal etmiyor.
        dismissButton = if (available == null && state.upToDate && !state.checkFailed) {
            null
        } else {
            {
                MerkezTextButton(onClick = onDismiss) {
                    Text(
                        when {
                            downloading || state.installing -> "Arka planda devam et"
                            available != null -> "Sonra"
                            else -> "Kapat"
                        },
                    )
                }
            }
        },
    )
}

/** '0.297 → 0.301 · 12 MB'; boyut ya da kurulu sürüm bilinmiyorsa o parça düşer. */
private fun versionLine(current: String, info: UpdateInfo): String = buildString {
    if (current.isNotBlank()) append("$current → ")
    append(info.versionName)
    if (info.sizeBytes > 0) append(" · ${MerkezFormat.bytes(info.sizeBytes)}")
}

/** Notun en fazla yüksekliği; uzun not pencereyi ekrandan taşırmasın, kendi içinde kaysın. */
private val NotesMaxHeight = 340.dp

/**
 * Sürüm notu: maddeli, kaydırılabilir.
 *
 * Eskiden not dört yüz karakterde kesiliyordu ve son cümle yarıda
 * kalıyordu. Artık tamamı duruyor; sığmayınca kendi kutusunda kayıyor.
 * Gövde onSurface rengiyle bodyMedium: soluk ve küçük yazı okunmuyordu.
 */
@Composable
private fun ReleaseNotes(raw: String) {
    val blocks = remember(raw) { formatReleaseNotes(raw) }
    if (blocks.isEmpty()) return

    Column(
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = NotesMaxHeight)
            .verticalScroll(rememberScrollState()),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is NoteBlock.Version -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = if (index == 0) 0.dp else MerkezSpacing.sm),
                )

                is NoteBlock.Heading -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                is NoteBlock.Paragraph -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                is NoteBlock.Bullet -> Row {
                    // Sabit genişlik: maddenin ikinci satırı da işaretin
                    // sağından başlıyor, altına kaymıyor.
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(MerkezSpacing.md),
                    )
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

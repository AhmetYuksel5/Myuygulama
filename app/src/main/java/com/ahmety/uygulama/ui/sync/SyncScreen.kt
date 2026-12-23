package com.ahmety.uygulama.ui.sync

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.database.sync.SyncMode
import com.ahmety.uygulama.core.designsystem.ActionEmphasis
import com.ahmety.uygulama.core.designsystem.CopyableText
import com.ahmety.uygulama.core.designsystem.CredentialCard
import com.ahmety.uygulama.core.designsystem.CredentialField
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.InlineEmpty
import com.ahmety.uygulama.core.designsystem.MerkezBottomActionBar
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.RowAction
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsButtonRow
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow

/**
 * İki telefon arasındaki eşitlemenin sayfası.
 *
 * Üç yol var. **Aynı Wi-Fi**: telefonlar birbirini yerel ağda bulup
 * dosyaları doğrudan veriyor — bulut yok, hesap yok, üçüncü uygulama yok.
 * **Klasör**: bir klasör seçilir ve o klasörü iki telefon arasında taşımak
 * başka bir aracın işidir (Syncthing, FolderSync). **GitHub**: özel bir
 * depo orta yer olur, mobil veriyle de çalışır. Veri biçimi üçünde de
 * aynı; yolu değiştirmek veriyi bozmuyor.
 *
 * Eskiden numaralı kartlar ('1. Yol', '2. …') ve en altta düz bir sonuç
 * satırı vardı; sonuç kaydırınca kayboluyordu. Şimdi en üstte son
 * eşitlemenin durumu, altta yapışık 'Şimdi eşitle' duruyor.
 */
@Composable
fun SyncScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: SyncViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = rememberMerkezSnackbar()

    var showKey by rememberSaveable { mutableStateOf(false) }
    var importSheet by rememberSaveable { mutableStateOf(false) }
    // Onay bekleyen yeni anahtar; null değilse onay penceresi açık.
    var pendingKey by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmFolderRemove by rememberSaveable { mutableStateOf(false) }
    var showErrorDetail by rememberSaveable { mutableStateOf(false) }

    // Duyuru ve sunucu yalnızca bu ekran görünürken çalışıyor: ana ekrana dönünce
    // sayfa bellekte kalıyor ve yayın saatlerce sürüyordu.
    LifecycleStartEffect(Unit) {
        viewModel.startPeering()
        onStopOrDispose { viewModel.stopPeering() }
    }

    // Ekran kararınca sunucu da kapanıyor; karşı telefon kitap çekerken aktarım kesilmesin.
    val view = LocalView.current
    val keepAwake = state.mode == SyncMode.LAN && (state.running || state.peers.isNotEmpty())
    DisposableEffect(view, keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    // Kısa sonuçlar snackbar'la; kalıcı durum üstteki kartta.
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbar.show(message)
        viewModel.clearMessage()
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(viewModel::setFolder) }

    val hasKey = state.recoveryKey != null
    fun LazyListScope.keyGroup() {
        settingsGroup(
            key = "anahtar",
            title = "Eşitleme anahtarı",
            info = InfoSpec(
                title = "Eşitleme anahtarı",
                text = "Dışarı çıkan her şey bu anahtarla şifrelenir. Birinci telefonda oluştur, " +
                    "ikinci telefona aynısını gir: birincide Anahtarı göster'den kopyala, ikincide " +
                    "Başka telefonun anahtarını kullan'a yapıştır.",
            ),
        ) {
            val key = state.recoveryKey
            if (key == null) {
                SettingsButtonRow(
                    actions = listOf(
                        RowAction("Anahtar oluştur", onClick = viewModel::generateKey, emphasis = ActionEmphasis.Tonal),
                    ),
                    modifier = Modifier
                        .settingsRow()
                        .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
                )
            } else {
                SettingsNavRow(
                    title = "Anahtarı göster",
                    onClick = { showKey = true },
                )
            }
            SettingsNavRow(
                title = "Başka telefonun anahtarını kullan",
                onClick = { importSheet = true },
            )
        }
    }

    MerkezScreen(
        title = "Eşitleme",
        onBack = onBack,
        modifier = modifier,
        bottomBar = {
            MerkezBottomActionBar(
                primaryLabel = if (state.running) "Eşitleniyor…" else "Şimdi eşitle",
                onPrimary = viewModel::syncNow,
                primaryEnabled = hasKey,
                busy = state.running,
            )
        },
    ) {
        item(key = "durum") {
            val error = state.lastError
            val lastAt = state.lastSyncAt
            when {
                error != null -> {
                    StatusCard(
                        title = "Eşitlenemedi",
                        tone = StatusTone.Error,
                        summary = error.message,
                        secondaryLabel = if (showErrorDetail) "Gizle" else "Ayrıntı",
                        onSecondary = { showErrorDetail = !showErrorDetail },
                    )
                    if (showErrorDetail) {
                        CopyableText(
                            text = error.detail,
                            label = "Ayrıntı",
                            modifier = Modifier.padding(top = MerkezSpacing.xs),
                        )
                    }
                }

                lastAt != null -> StatusCard(
                    title = "Son eşitleme: ${MerkezFormat.date(lastAt)}",
                    tone = StatusTone.Ok,
                    summary = state.lastSummary,
                )

                else -> StatusCard(
                    title = "Henüz eşitlenmedi",
                    tone = StatusTone.Neutral,
                )
            }
        }

        // Anahtarsız hiçbir yol çalışmıyor: ilk kurulumda önce o isteniyor.
        if (!hasKey) keyGroup()

        settingsGroup(key = "yol") {
            // Görüntü sırası yalnız burada: saklanan değer SyncMode'un kendisi.
            SettingsSegmentedRow(
                title = "Nasıl eşitlensin?",
                options = listOf(SyncMode.LAN, SyncMode.FOLDER, SyncMode.GITHUB),
                selected = state.mode,
                onSelect = viewModel::setMode,
                label = { modeLabel(it) },
            )
        }

        when (state.mode) {
            SyncMode.LAN -> settingsGroup(
                key = "yol_lan",
                title = "Aynı Wi-Fi",
                info = InfoSpec(
                    title = "Aynı Wi-Fi",
                    text = "İki telefon aynı Wi-Fi'de ve bu sayfada açıkken birbirini bulur. " +
                        "Veri, eşitleme anahtarıyla şifreli olarak doğrudan aktarılır.",
                ),
            ) {
                ValueRow(title = "Bu telefon", value = state.deviceName.ifBlank { "Adsız" })
                when {
                    // Telefonlar birbirini anahtarla tanıyor; anahtar yokken aranmıyor.
                    !hasKey -> Unit

                    !state.listening -> StatusLine(
                        text = "Ağ dinlenemiyor. Wi-Fi'ye bağlı olduğunu kontrol et.",
                        tone = StatusTone.Error,
                        actionLabel = "Yeniden dene",
                        onAction = viewModel::startPeering,
                    )

                    state.peers.isEmpty() -> InlineEmpty(
                        text = "Aynı ağda başka cihaz bulunamadı",
                        modifier = Modifier.settingsRow(),
                    )

                    else -> state.peers.forEach { name ->
                        StatusLine(text = "Bulundu: $name", tone = StatusTone.Ok)
                    }
                }
            }

            SyncMode.FOLDER -> settingsGroup(
                key = "yol_klasor",
                title = "Klasör",
                info = InfoSpec(
                    title = "Paylaşılan klasör",
                    text = "Seçilen klasörü iki telefon arasında taşımak için Syncthing gibi bir araç gerekir. " +
                        "Klasöre yazılan her şey eşitleme anahtarıyla şifrelenir.",
                ),
            ) {
                SettingsNavRow(
                    title = "Paylaşılan klasör",
                    onClick = { folderPicker.launch(null) },
                    value = state.folderLabel ?: "Seçilmedi",
                    status = if (state.folderLabel == null) StatusTone.Warning else null,
                )
                if (state.folderLabel != null) {
                    SettingsActionRow(
                        title = "Kaldır",
                        onClick = { confirmFolderRemove = true },
                        destructive = true,
                    )
                }
            }

            SyncMode.GITHUB -> item(key = "yol_github") {
                CredentialCard(
                    title = "GitHub deposu",
                    purpose = "Mobil veriyle de çalışır; veri şifreli gider",
                    savedHint = state.maskedToken.ifBlank { null },
                    account = state.repository.ifBlank { null },
                    fields = listOf(
                        CredentialField(
                            key = KEY_REPO,
                            label = "Depo (kullanıcı/depo)",
                            secret = false,
                            keyboardType = KeyboardType.Uri,
                            initial = state.repository,
                        ),
                        // Jeton kayıtlıysa boş bırakılabilir: yalnız depo adı
                        // değişsin, jeton yeniden yazılmasın.
                        CredentialField(
                            key = KEY_TOKEN,
                            label = "Erişim jetonu",
                            secret = true,
                            optional = state.maskedToken.isNotBlank(),
                        ),
                    ),
                    onSave = { values ->
                        viewModel.setGitHub(values[KEY_REPO].orEmpty(), values[KEY_TOKEN].orEmpty())
                    },
                    onRemove = viewModel::clearGitHub,
                    help = InfoSpec(
                        title = "GitHub deposu",
                        text = "Özel bir GitHub deposu ve içeriğe yazma yetkisi olan bir erişim jetonu gerekir. " +
                            "Mobil veriyle de çalışır; giden her şey eşitleme anahtarıyla şifrelenir.",
                    ),
                    removeConfirmText = "Depo adı ve jeton bu telefondan silinir. Depodaki veriye dokunulmaz.",
                    initiallyOpen = true,
                    modifier = Modifier.padding(top = MerkezSpacing.sm),
                )
            }
        }

        if (hasKey) keyGroup()
    }

    val key = state.recoveryKey
    if (showKey && key != null) {
        MerkezSheet(onDismiss = { showKey = false }, title = "Eşitleme anahtarı") {
            CopyableText(text = groupKey(key), label = "Eşitleme anahtarı")
        }
    }

    if (importSheet) {
        ImportKeySheet(
            onDismiss = { importSheet = false },
            onUse = { value ->
                // Anahtar yoksa kaybedilecek bir şey yok, onay gereksiz.
                if (state.recoveryKey == null) viewModel.importKey(value) else pendingKey = value
            },
        )
    }

    pendingKey?.let { value ->
        MerkezConfirmDialog(
            title = "Bu telefonun anahtarı değişsin mi?",
            text = "Eski anahtarla eşitlenen veriye bu telefondan ulaşılamaz.",
            confirmLabel = "Değiştir",
            destructive = true,
            onConfirm = {
                pendingKey = null
                viewModel.importKey(value)
            },
            onDismiss = { pendingKey = null },
        )
    }

    if (confirmFolderRemove) {
        MerkezConfirmDialog(
            title = "Klasör kaldırılsın mı?",
            text = "Bu telefon klasörü unutur. Klasördeki dosyalara dokunulmaz.",
            confirmLabel = "Kaldır",
            destructive = true,
            onConfirm = {
                confirmFolderRemove = false
                viewModel.clearFolder()
            },
            onDismiss = { confirmFolderRemove = false },
        )
    }
}

private const val KEY_REPO = "depo"
private const val KEY_TOKEN = "jeton"

private fun modeLabel(mode: SyncMode): String = when (mode) {
    SyncMode.LAN -> "Aynı Wi-Fi"
    SyncMode.FOLDER -> "Klasör"
    SyncMode.GITHUB -> "GitHub"
}

/**
 * Anahtarı dörderli bloklara böler: elle başka telefona yazılırken yer
 * kaybetmek zorlaşıyor. Alırken boşluklar atıldığı için kopyalanan bu
 * hâli de geçerli.
 */
private fun groupKey(key: String): String = key.chunked(4).joinToString(" ")

/** Yalnız bilgi veren satır ('Bu telefon': cihaz adı); dokunulacak bir şey yok. */
@Composable
private fun ValueRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .settingsRow()
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** Başka telefonun anahtarını yapıştırma alt penceresi. */
@Composable
private fun ImportKeySheet(onDismiss: () -> Unit, onUse: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    MerkezSheet(onDismiss = onDismiss, title = "Başka telefonun anahtarı") {
        val close = rememberCloseSheet()
        MerkezTextField(
            value = input,
            onValueChange = { input = it },
            label = "Eşitleme anahtarı",
            singleLine = false,
            minLines = 2,
            pasteButton = true,
        )
        SettingsButtonRow(
            actions = listOf(
                RowAction(
                    label = "Anahtarı kullan",
                    onClick = {
                        val value = input
                        close { onUse(value) }
                    },
                    emphasis = ActionEmphasis.Primary,
                    enabled = input.isNotBlank(),
                ),
            ),
            alignEnd = true,
        )
    }
}

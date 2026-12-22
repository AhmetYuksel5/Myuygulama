package com.ahmety.uygulama.ui.ai

import android.content.Context
import androidx.activity.compose.BackHandler
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezInfoDialog
import com.ahmety.uygulama.core.designsystem.MerkezScreenColumn
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.feature.gestures.ScreenAgentStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class AgentNotesUiState(
    val text: String = "",
    /** Yazmaya başlanan hâl: değişiklik var mı, diske bu arada ne eklendi buna göre bulunur. */
    val saved: String = "",
    /** O an kaydedilmekte olan metin; Drive'ı beklerken kaybolacak bir şey yok. */
    val saving: String? = null,
    val bridgeConfigured: Boolean = false,
    val busy: Boolean = false,
) {
    val dirty: Boolean get() = text != saved && text != saving
}

/**
 * [edited]'e, [base] okunduktan sonra diske eklenmiş satırları katar.
 * Ajan görev sırasında not ekleyebiliyor; sayfa açıkken yazılan kayıt o
 * notların üstüne yazıp siliyordu.
 */
internal fun mergeAddedNotes(base: String, edited: String, disk: String): String {
    val known = (base.lines() + edited.lines()).mapTo(HashSet()) { it.trim() }
    val added = disk.lines().filter { it.isNotBlank() && it.trim() !in known }
    if (added.isEmpty()) return edited
    return (listOf(edited.trimEnd()).filter { it.isNotEmpty() } + added).joinToString("\n") + "\n"
}

/** Kaydet ve yenile sonuçları; ekran bunları bildirim olarak gösterir. */
sealed interface NotesEvent {
    data object Saved : NotesEvent
    data class SavedLocalOnly(val detail: String) : NotesEvent
    data object Refreshed : NotesEvent
    data class RefreshFailed(val detail: String) : NotesEvent
}

@HiltViewModel
class AgentNotesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(AgentNotesUiState())
    val state: StateFlow<AgentNotesUiState> = _state.asStateFlow()

    private val _events = Channel<NotesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init { refresh() }

    /**
     * Sayfa öne gelince diskteki hâl yeniden okunur (ajan görev sırasında
     * not eklemiş olabilir). Yazılmış ama kaydedilmemiş bir değişiklik
     * varsa dokunulmaz: kullanıcının yazdığı sessizce kaybolmasın.
     */
    fun refresh() {
        val local = ScreenAgentStorage.readLocalMemory(context)
        _state.update {
            if (it.dirty || it.busy) {
                it.copy(bridgeConfigured = ScreenAgentStorage.isBridgeConfigured(context))
            } else {
                it.copy(text = local, saved = local, bridgeConfigured = ScreenAgentStorage.isBridgeConfigured(context))
            }
        }
    }

    fun edit(text: String) = _state.update { it.copy(text = text) }

    fun save() {
        if (_state.value.busy) return
        val text = _state.value.text
        val base = _state.value.saved
        _state.update { it.copy(busy = true, saving = text) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val merged = mergeAddedNotes(base, text, ScreenAgentStorage.readLocalMemory(context))
                ScreenAgentStorage.saveMemory(context, merged)
            }
            // Telefona yazma her durumda yapılıyor; hata yalnız Drive'a
            // gönderimde olabilir. O yüzden ikisi ayrı söyleniyor.
            val local = ScreenAgentStorage.readLocalMemory(context)
            // Bu sırada yazmaya devam edildiyse taban kaydedilen metin kalıyor:
            // araya giren notlar kutuda görünmediği için sonraki kayıtta yine katılmalı.
            _state.update {
                if (it.text == text) {
                    it.copy(busy = false, saving = null, saved = local, text = local)
                } else {
                    it.copy(busy = false, saving = null, saved = text)
                }
            }
            _events.send(
                result.fold(
                    onSuccess = { NotesEvent.Saved },
                    onFailure = { NotesEvent.SavedLocalOnly(it.message ?: it.javaClass.simpleName) },
                ),
            )
        }
    }

    fun pullFromDrive() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { ScreenAgentStorage.syncMemoryFromDrive(context, force = true) }
            result.onSuccess { remote ->
                _state.update { it.copy(busy = false, text = remote, saved = remote) }
                _events.send(NotesEvent.Refreshed)
            }.onFailure { error ->
                _state.update { it.copy(busy = false) }
                _events.send(NotesEvent.RefreshFailed(error.message ?: error.javaClass.simpleName))
            }
        }
    }
}

/**
 * Ajan notları: ekran ajanının her görev başında baktığı kısayollar ve
 * engel aşma kuralları. Drive'daki not dosyasıyla eşitlenir.
 *
 * Tam boy tek alan; eski küçük kutu kendi içinde kayıyor, sayfa da
 * kayıyordu, iki kaydırma iç içe geçince yazarken yer kayboluyordu.
 */
@Composable
fun AgentNotesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AgentNotesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = rememberMerkezSnackbar()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var confirmPull by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                NotesEvent.Saved -> snackbar.show("Kaydedildi")
                is NotesEvent.SavedLocalOnly -> snackbar.show(
                    message = "Telefona kaydedildi; Drive'a gönderilemedi",
                    actionLabel = "Ayrıntı",
                    onAction = { detail = "Drive'a gönderilemedi" to event.detail },
                )
                NotesEvent.Refreshed -> snackbar.show("Drive'dan yenilendi")
                is NotesEvent.RefreshFailed -> snackbar.show(
                    message = "Drive'dan alınamadı",
                    actionLabel = "Ayrıntı",
                    onAction = { detail = "Drive'dan alınamadı" to event.detail },
                )
            }
        }
    }

    BackHandler(enabled = state.dirty) { confirmLeave = true }

    MerkezScreenColumn(
        title = "Ajan notları",
        onBack = { if (state.dirty) confirmLeave = true else onBack() },
        modifier = modifier,
        subtitle = if (state.bridgeConfigured) "Drive ile eşitlenir" else "Yalnız bu telefonda",
        actions = {
            MerkezIconButton(onClick = viewModel::save, enabled = !state.busy, tip = "Kaydet") {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(MerkezSizes.iconSmall))
                } else {
                    Icon(MerkezIcons.Check, contentDescription = "Kaydet")
                }
            }
            // Drive'dan yenileme yalnız köprü kuruluyken anlamlı; eski
            // ekranda da düğme ancak o zaman görünüyordu.
            if (state.bridgeConfigured) {
                Box {
                    MerkezIconButton(onClick = { menuOpen = true }, tip = "Diğer seçenekler") {
                        Icon(MerkezIcons.MoreVert, contentDescription = "Diğer seçenekler")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Drive'dan yenile") },
                            leadingIcon = { Icon(MerkezIcons.Refresh, contentDescription = null) },
                            enabled = !state.busy,
                            onClick = {
                                menuOpen = false
                                if (state.dirty) confirmPull = true else viewModel.pullFromDrive()
                            },
                        )
                    }
                }
            }
        },
    ) {
        // Notlar arayüz metni gibi okunuyor; eş aralıklı yazı küçük ekranda
        // satırları gereksiz yere kırıyordu.
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) {
            MerkezTextField(
                value = state.text,
                onValueChange = viewModel::edit,
                label = "Notlar",
                singleLine = false,
                minLines = 16,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
    }

    if (confirmPull) {
        MerkezConfirmDialog(
            title = "Drive'daki hâl yüklensin mi?",
            text = "Kaydetmediğin değişiklikler kaybolur.",
            confirmLabel = "Yükle",
            destructive = true,
            onConfirm = {
                confirmPull = false
                viewModel.pullFromDrive()
            },
            onDismiss = { confirmPull = false },
        )
    }
    if (confirmLeave) {
        MerkezConfirmDialog(
            title = "Kaydedilmeyen değişiklikler silinsin mi?",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false },
        )
    }
    detail?.let { (title, text) ->
        MerkezInfoDialog(title = title, text = text, onDismiss = { detail = null })
    }
}

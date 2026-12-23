package com.ahmety.uygulama.ui.sync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.database.sync.ActiveTransport
import com.ahmety.uygulama.core.database.sync.GitHubTransport
import com.ahmety.uygulama.core.database.sync.LanPeer
import com.ahmety.uygulama.core.database.sync.SyncMode
import com.ahmety.uygulama.core.database.sync.DocumentTreeTransport
import com.ahmety.uygulama.core.database.sync.SyncCrypto
import com.ahmety.uygulama.core.database.sync.SyncEngine
import com.ahmety.uygulama.core.database.sync.SyncError
import com.ahmety.uygulama.core.database.sync.SyncOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SyncUiState(
    val folderLabel: String? = null,
    val recoveryKey: String? = null,
    val running: Boolean = false,
    /**
     * Bir kez gösterilecek kısa sonuç (snackbar). Ekran gösterince
     * [SyncViewModel.clearMessage] ile siler; kalıcı durum aşağıdaki alanlarda.
     */
    val message: String? = null,
    val mode: SyncMode = SyncMode.LAN,
    /** Bu cihazın ağda görünen adı. */
    val deviceName: String = "",
    /** Ağda bulunan diğer cihazlar. */
    val peers: List<String> = emptyList(),
    val listening: Boolean = false,
    /** GitHub yolu: "kullanıcı/depo" ve maskelenmiş anahtar. */
    val repository: String = "",
    val maskedToken: String = "",
    /** Son başarılı eşitlemenin zamanı; hiç eşitlenmediyse null. */
    val lastSyncAt: Long? = null,
    /** Son başarılı eşitlemenin tek satırlık özeti. */
    val lastSummary: String? = null,
    /**
     * Son denemenin hatası; başarıyla silinir. Tipli tutuluyor ki ekran
     * hatayı metnin "Hata" ile başlayıp başlamadığından tahmin etmesin.
     */
    val lastError: SyncProblem? = null,
)

/** Eşitleme hatası: insan diliyle metin ve yalnız 'Ayrıntı'da görünen kod. */
data class SyncProblem(val message: String, val detail: String)

@HiltViewModel
class SyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: SyncEngine,
    private val transport: DocumentTreeTransport,
    private val active: ActiveTransport,
    private val peer: LanPeer,
    private val github: GitHubTransport,
    private val crypto: SyncCrypto,
) : ViewModel() {

    /**
     * Son eşitlemenin zamanı ve özeti. Eşitleme motoru bunu tutmuyordu;
     * "işe yarıyor mu" sorusunun cevabı sayfanın en üstünde olsun diye
     * burada, ayrı bir dosyada saklanıyor (motorun verisine dokunmadan).
     */
    private val history = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        SyncUiState(
            lastSyncAt = history.getLong(KEY_LAST_AT, 0L).takeIf { it > 0L },
            lastSummary = history.getString(KEY_LAST_SUMMARY, null),
        ),
    )
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            peer.peers.collect { found ->
                _uiState.value = _uiState.value.copy(peers = found.map { it.name })
            }
        }
        viewModelScope.launch {
            peer.running.collect { on ->
                _uiState.value = _uiState.value.copy(listening = on)
            }
        }
    }

    /**
     * Ağ yolunda cihazın duyurusu ve sunucusu ekran açıkken çalışıyor:
     * arka planda sürekli açık tutmak pili yiyor ve iki telefon da bu
     * ekrandayken zaten yetiyor.
     */
    fun startPeering() {
        stopAfterSync = false
        if (active.mode == SyncMode.LAN) peer.start()
    }

    /** Süren eşitleme ağa muhtaç: ortasında kapatılırsa kitap yarım kalır, bitince kapanıyor. */
    fun stopPeering() {
        if (syncing) stopAfterSync = true else peer.stop()
    }

    private var syncing = false
    private var stopAfterSync = false

    /**
     * Sayfadan çıkıldı, eşitleme de iptal edildi. Kapatma onun bitmesine kalırsa
     * hemen yeniden açılan sayfanın ağını kapatırdı.
     */
    override fun onCleared() {
        syncing = false
        if (stopAfterSync) {
            stopAfterSync = false
            peer.stop()
        }
    }

    /**
     * Duyuru, başlarken okunan anahtarın etiketini taşıyor. Anahtar sonradan
     * oluşturulunca ya da değişince telefonlar birbirini görmüyordu.
     */
    private fun restartPeering() {
        if (active.mode != SyncMode.LAN) return
        peer.stop()
        peer.start()
    }

    fun setMode(mode: SyncMode) {
        active.mode = mode
        if (mode == SyncMode.LAN) peer.start() else peer.stop()
        refresh()
    }

    /** Hazır değil uyarısının yol başına değişen karşılığı. */
    private fun notReady(): String = when (active.mode) {
        SyncMode.LAN ->
            "İkinci telefon görünmüyor. İkisi de aynı Wi-Fi'de ve bu sayfada açık olmalı."

        SyncMode.GITHUB -> "GitHub deposu kurulmadı. Önce depoyu ve erişim jetonunu gir."
        SyncMode.FOLDER -> "Paylaşılan klasör seçilmedi. Önce klasörü seç."
    }

    private fun refresh() {
        _uiState.value = _uiState.value.copy(
            folderLabel = transport.folderUri()?.let { folderName(it.lastPathSegment.orEmpty()) },
            recoveryKey = crypto.currentKey(),
            mode = active.mode,
            deviceName = peer.deviceName,
            repository = github.repository,
            maskedToken = github.maskedToken(),
        )
        nameFolder()
    }

    /**
     * İndirilenler gibi yerler klasörü yalnız bir numarayla veriyor; adı
     * sağlayıcıya sorulmadan bilinmiyor.
     */
    private fun nameFolder() {
        val uri = transport.folderUri() ?: return
        if (uri.authority == EXTERNAL_STORAGE) return
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    val document = DocumentsContract.buildDocumentUriUsingTree(
                        uri,
                        DocumentsContract.getTreeDocumentId(uri),
                    )
                    val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    context.contentResolver.query(document, columns, null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull()
            }
            if (!name.isNullOrBlank() && transport.folderUri() == uri) {
                _uiState.value = _uiState.value.copy(folderLabel = name)
            }
        }
    }

    /**
     * GitHub deposunu ve anahtarını kaydeder. Anahtar boşsa kayıtlı olan
     * kalır (yalnız depo adı değiştirilebilsin).
     *
     * Anahtar ekranda bir daha tam hâliyle görünmüyor; yalnızca maskesi.
     * Başarıda ileti yok: kayıt kartı 'Kaydedildi' diyor, ikisi üst üste
     * binmesin.
     */
    fun setGitHub(repository: String, token: String) {
        github.repository = repository
        if (token.isNotBlank()) github.token = token
        if (!github.configured) {
            _uiState.value = _uiState.value.copy(
                message = "Depo 'kullanıcı/depo' biçiminde olmalı ve jeton boş kalmamalı",
            )
        }
        refresh()
    }

    fun clearGitHub() {
        github.clear()
        refresh()
    }

    fun setFolder(uri: Uri) {
        val ok = transport.setFolder(uri)
        _uiState.value = _uiState.value.copy(
            message = if (ok) null else "Klasöre erişilemedi",
        )
        refresh()
    }

    fun clearFolder() {
        transport.clearFolder()
        refresh()
    }

    /** İlk cihazda anahtarı üretir; ikinci cihaza elle taşınacak. */
    fun generateKey() {
        crypto.ensureKey()
        restartPeering()
        refresh()
    }

    /**
     * Başka telefonun anahtarını alır. Anahtar ekranda dörderli bloklar
     * hâlinde gösterilip öyle kopyalanabildiği için boşluklar atılıyor;
     * Base64'te boşluk yok, anlamı değişmiyor.
     */
    fun importKey(value: String) {
        val ok = crypto.importKey(value.filterNot { it.isWhitespace() })
        if (ok) restartPeering()
        _uiState.value = _uiState.value.copy(
            message = if (ok) "Anahtar değişti" else "Anahtar geçersiz görünüyor",
        )
        refresh()
    }

    fun syncNow() {
        if (_uiState.value.running) return
        _uiState.value = _uiState.value.copy(running = true, message = null)
        syncing = true
        viewModelScope.launch {
            val outcome = try {
                engine.sync()
            } finally {
                syncing = false
                if (stopAfterSync) {
                    stopAfterSync = false
                    peer.stop()
                }
            }
            val error = outcome.error
            _uiState.value = if (error == null) {
                val now = System.currentTimeMillis()
                val summary = describe(outcome)
                history.edit().putLong(KEY_LAST_AT, now).putString(KEY_LAST_SUMMARY, summary).apply()
                _uiState.value.copy(
                    running = false,
                    lastSyncAt = now,
                    lastSummary = summary,
                    lastError = null,
                    message = "Eşitlendi · $summary",
                )
            } else {
                val text = when {
                    error == SyncError.NO_FOLDER -> notReady()
                    // Yazmak değil okumak başarısız olduysa "Yazılamadı" demek yanlış yere baktırıyordu.
                    outcome.readFailed && error == SyncError.WRITE_FAILED ->
                        if (active.mode == SyncMode.FOLDER) {
                            "Diğer telefonun verisi alınamadı. Klasör izninin hâlâ geçerli olduğunu kontrol et."
                        } else {
                            "Diğer telefonun verisi alınamadı. İnternet bağlantısını ve erişim jetonunu kontrol et."
                        }
                    else -> problem(error)
                }
                _uiState.value.copy(
                    running = false,
                    lastError = SyncProblem(text, "SyncError.${error.name}"),
                    message = "Eşitlenemedi",
                )
            }
        }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    private companion object {
        const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
        const val HISTORY_PREFS = "esitleme_gecmisi"
        const val KEY_LAST_AT = "son_zaman"
        const val KEY_LAST_SUMMARY = "son_ozet"
    }
}

/**
 * Seçilen klasörün görünen adı. Android klasörü "primary:Belgeler/Eşitleme"
 * gibi bir kimlikle veriyor; satırda yalnız son klasör okunuyor.
 */
internal fun folderName(documentId: String): String {
    val path = documentId.substringAfter(':').trimEnd('/')
    return when {
        path.isNotBlank() -> path.substringAfterLast('/')
        documentId.startsWith("primary") -> "Telefon belleği"
        else -> "SD kart"
    }
}

/** Hata kalıbı: ne oldu, ne yapmalı. */
private fun problem(error: SyncError): String = when (error) {
    SyncError.NO_FOLDER ->
        "Hazır değil. Klasör yolunda klasörü seç; ağ yolunda ikinci telefon da bu sayfada açık olmalı."
    SyncError.NO_KEY -> "Eşitleme anahtarı yok. Önce anahtar oluştur ya da diğer telefonunkini gir."
    SyncError.WRITE_FAILED ->
        "Yazılamadı. Klasör izninin, GitHub'da depo adının ve jetonun hâlâ geçerli olduğunu kontrol et."
    SyncError.DECRYPT_FAILED ->
        "Diğer telefonun verisi çözülemedi. İki telefonda aynı eşitleme anahtarı olmalı."
}

/** Başarılı eşitlemenin tek satırlık özeti: '3 gönderildi, 2 alındı'. */
private fun describe(outcome: SyncOutcome): String = buildString {
    append("${outcome.exportedChanges} değişiklik gönderildi")
    append(", ${outcome.importedChanges} alındı")
    if (outcome.skippedChanges > 0) {
        // Atlananlar hata değil: yereldeki kayıt daha yeniyse gelen uygulanmaz.
        append(", ${outcome.skippedChanges} eski kayıt atlandı")
    }
    if (outcome.receivedFiles > 0) {
        append(", ${outcome.receivedFiles} dosya alındı")
    }
    if (outcome.sentParts > 0) {
        append(", ${outcome.sentParts} dosya parçası gönderildi")
    }
}

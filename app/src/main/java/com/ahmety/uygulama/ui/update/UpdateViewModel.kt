package com.ahmety.uygulama.ui.update

import android.content.pm.PackageInstaller
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Güncelleme penceresinin durumu.
 *
 * Alan adları (currentVersion, available, promptOnLaunch) Diğer sayfası ve
 * alt çubuk rozeti tarafından da okunuyor; değişmiyorlar. Hata ve
 * çevrimdışı durumu ayrı bayraklarla eklendi: eskiden tek bir serbest
 * [message] vardı ve internet yokken de "en güncel" yazıyordu.
 */
data class UpdateUiState(
    val currentVersion: String = "",
    val checking: Boolean = false,
    val downloadProgress: Float? = null,
    val available: UpdateInfo? = null,
    val canInstall: Boolean = true,
    /** Ekranda gösterilecek son sonucun düz metni; okuyan eski kod için kaldı. */
    val message: String? = null,
    /** İndirme bitti, kurulum Android'e verildi. */
    val installing: Boolean = false,
    /** Açılışta yeni sürüm bulundu: pencere kendiliğinden açılsın. */
    val promptOnLaunch: Boolean = false,
    /** Son elle denetim GitHub'a ulaştı ve yeni sürüm yok. */
    val upToDate: Boolean = false,
    /** Son elle denetim GitHub'a ulaşamadı (çoğunlukla internet yok). */
    val checkFailed: Boolean = false,
    /** İndirme yarıda kaldı; [available] durduğu için yeniden denenebilir. */
    val downloadFailed: Boolean = false,
    /** Android kurulumu reddetti ya da kullanıcı onay ekranından vazgeçti. */
    val installFailed: Boolean = false,
    /** Kurulu sürüm güncel olduğunda gösterilen sürüm notları. */
    val currentNotes: String = "",
)

@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val checker: UpdateChecker,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            currentVersion = checker.currentVersionName(),
            canInstall = checker.canInstallPackages(),
        ),
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private var installTimeout: Job? = null

    init {
        // Kurulumun sonucu yayın alıcısına geliyor; pencere "Kuruluyor…"da
        // sonsuza dek kalmasın diye buradan dinleniyor. Onay bekleyen durum
        // sonuç değil: kullanıcı onay ekranında, bekliyoruz.
        viewModelScope.launch {
            InstallResultReceiver.results.collect { status ->
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) return@collect
                installTimeout?.cancel()
                // Onay ekranında "İptal" bilinçli bir vazgeçiş: hata gösterilmez,
                // pencere yeniden "Güncelle"ye döner.
                val failed = status != PackageInstaller.STATUS_SUCCESS &&
                    status != PackageInstaller.STATUS_FAILURE_ABORTED
                _uiState.value = _uiState.value.copy(
                    installing = false,
                    installFailed = failed,
                    message = if (failed) "Güncelleme kurulamadı." else _uiState.value.message,
                )
            }
        }
    }

    fun refreshInstallPermission() {
        _uiState.value = _uiState.value.copy(canInstall = checker.canInstallPackages())
    }

    private var dismissedAt = 0L

    /**
     * Uygulamaya her dönüşte bakılır; yeni sürüm varsa pencere açılıyor.
     * Önceden yalnız uygulama ilk açılırken bakılıyordu; arka planda açık
     * kalınca geri dönüldüğünde pencere hiç çıkmıyordu. "Sonra" dendiyse
     * yarım saat sorulmuyor. Sonuç 5 dakika önbellekte: GitHub'ın girişsiz
     * saatlik sınırı dolmasın.
     */
    fun checkOnLaunch() {
        // Otomatik güncelleme kapalıysa açılışta "Yeni güncelleme var" penceresi yok.
        if (!checker.autoUpdateEnabled()) return
        if (System.currentTimeMillis() - dismissedAt < REPROMPT_MS) return
        if (_uiState.value.promptOnLaunch || _uiState.value.downloadProgress != null) return
        viewModelScope.launch {
            val info = checker.knownUpdate(maxAgeMs = 5 * 60_000L) ?: return@launch
            // Denetim sürerken elle açılan pencere "Sonra" ile kapatılmış olabilir.
            val dismissed = System.currentTimeMillis() - dismissedAt < REPROMPT_MS
            _uiState.value = _uiState.value.copy(available = info, promptOnLaunch = !dismissed)
        }
    }

    fun dismissLaunchPrompt() {
        dismissedAt = System.currentTimeMillis()
        _uiState.value = _uiState.value.copy(promptOnLaunch = false)
    }

    private companion object {
        const val REPROMPT_MS = 30 * 60_000L

        /**
         * Kurulum sonucu bu süre içinde gelmezse "Kuruluyor…" bırakılır.
         * Oturum açılamayıp sistemin kurulum ekranına düşüldüğünde sonuç
         * yayını hiç gelmiyor; pencere kilitli kalıyordu.
         */
        const val INSTALL_TIMEOUT_MS = 2 * 60_000L
    }

    fun check() {
        if (_uiState.value.checking) return
        _uiState.value = _uiState.value.copy(
            checking = true,
            message = null,
            upToDate = false,
            checkFailed = false,
            downloadFailed = false,
            installFailed = false,
        )
        viewModelScope.launch {
            val result = checker.check()
            _uiState.value = when (result) {
                is UpdateCheckResult.Available -> _uiState.value.copy(
                    checking = false,
                    available = result.info,
                )

                is UpdateCheckResult.UpToDate -> _uiState.value.copy(
                    checking = false,
                    available = null,
                    upToDate = true,
                    currentNotes = result.notes,
                    message = "En güncel sürümü kullanıyorsun.",
                )

                // Ulaşılamadıysa önceden bilinen sürüm silinmiyor: "yeni sürüm
                // var" bilgisi internet gidince yok olmasın.
                UpdateCheckResult.Failed -> _uiState.value.copy(
                    checking = false,
                    checkFailed = true,
                    message = "Denetlenemedi. İnternet bağlantını kontrol et.",
                )
            }
        }
    }

    fun downloadAndInstall() {
        val info = _uiState.value.available ?: return
        if (_uiState.value.downloadProgress != null || _uiState.value.installing) return
        _uiState.value = _uiState.value.copy(
            downloadProgress = 0f,
            message = null,
            downloadFailed = false,
            installFailed = false,
        )
        viewModelScope.launch {
            val file = checker.download(info) { progress ->
                _uiState.value = _uiState.value.copy(downloadProgress = progress)
            }
            _uiState.value = _uiState.value.copy(downloadProgress = null)
            if (file == null) {
                _uiState.value = _uiState.value.copy(
                    downloadFailed = true,
                    message = "İndirme yarıda kaldı.",
                )
            } else {
                _uiState.value = _uiState.value.copy(installing = true)
                // Süre kurulumdan önce başlıyor: sonuç kopyalama biter bitmez gelebiliyor.
                installTimeout?.cancel()
                installTimeout = viewModelScope.launch {
                    delay(INSTALL_TIMEOUT_MS)
                    _uiState.value = _uiState.value.copy(installing = false)
                }
                // Dosya kurulum oturumuna kopyalanıyor; ana iş parçacığında imleç ve
                // kenar hareketleri de bu süre boyunca donuyordu.
                withContext(Dispatchers.IO) { checker.install(file, versionName = info.versionName) }
            }
        }
    }

    fun openInstallPermissionSettings(open: (android.content.Intent) -> Unit) {
        open(checker.unknownSourcesSettingsIntent())
    }
}

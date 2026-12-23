package com.ahmety.uygulama.feature.subtitles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.designsystem.CheckState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Ayar penceresinin gördüğü kayıtlı bilgiler. */
data class SubtitleAccount(
    /** Maskeli anahtar ("abcd…wxyz"); kayıt yoksa null. */
    val savedHint: String?,
    val apiKey: String,
    val username: String,
    val password: String,
)

/**
 * OpenSubtitles ayar penceresi.
 *
 * Ayarlar enjekte edilen tek [SubtitleSettings] örneğinden okunuyor;
 * eskiden ekran kendi örneğini kuruyordu ve arama ekranı ile pencere aynı
 * şeyi iki ayrı yerden okuyordu.
 *
 * Bağlantı denemesi hatanın anahtardan mı, hesaptan mı, sunucudan mı
 * geldiğini ayırt etmek için giriş ve aramayı ayrı ayrı deniyor.
 */
@HiltViewModel
class SubtitleSettingsViewModel @Inject constructor(
    private val client: OpenSubtitlesClient,
    private val settings: SubtitleSettings,
) : ViewModel() {

    private val _account = MutableStateFlow(read())
    val account: StateFlow<SubtitleAccount> = _account.asStateFlow()

    private val _check = MutableStateFlow<CheckState>(CheckState.Idle)
    val check: StateFlow<CheckState> = _check.asStateFlow()

    /**
     * Kaç kez kaydedildi ya da kaldırıldı. Deneme sürerken biri olduysa deneme
     * bitince eski değerler geri yazılmıyor: "Kaydedildi" denen anahtar
     * siliniyor, kaldırılan hesap geri geliyordu.
     */
    private var edits = 0

    private fun credentials() = Triple(settings.apiKey, settings.username, settings.password)

    /** Oturum ve sunucu adresi hesaba ait; hesap değişince sonraki aramada yeniden giriş yapılıyor. */
    private fun forgetSession() {
        settings.token = ""
        settings.baseUrl = ""
    }

    private fun read() = SubtitleAccount(
        savedHint = settings.maskedKey().takeIf { it.isNotBlank() },
        apiKey = settings.apiKey,
        username = settings.username,
        password = settings.password,
    )

    /** Pencere yeniden açılınca güncel kaydı göstersin. */
    fun refresh() {
        _account.value = read()
    }

    /**
     * Kaydeder. Kart yalnız dolu alanları gönderiyor; boş kullanıcı adı ve
     * parola bilerek silinmiş demek (alanlar kayıtlı değerle dolu açılıyor).
     */
    fun save(values: Map<String, String>) {
        edits++
        val before = credentials()
        values[FIELD_API]?.let { settings.apiKey = it }
        settings.username = values[FIELD_USER].orEmpty()
        settings.password = values[FIELD_PASS].orEmpty()
        if (credentials() != before) forgetSession()
        _check.value = CheckState.Idle
        refresh()
    }

    fun remove() {
        edits++
        settings.clear()
        _check.value = CheckState.Idle
        refresh()
    }

    /** Pencere kapanınca eski deneme sonucu bir dahaki açılışta görünmesin. */
    fun resetCheck() {
        if (_check.value != CheckState.Running) _check.value = CheckState.Idle
    }

    /**
     * 'Bağlantıyı dene': YAZILAN değerleri dener, alanlar boşsa kayıtlıları.
     *
     * İstemci bilgileri yalnız [SubtitleSettings]'ten okuyor; yazılan
     * değerleri denemek için onları kısa süreliğine ayarlara koyup deneme
     * bitince eskilerini (oturum jetonu ve sunucu adresi dâhil) geri
     * yazıyoruz. Böylece kaydetmeden önce yanlış anahtar yakalanıyor ve
     * kayıtlı hesap bozulmuyor.
     */
    fun test(values: Map<String, String>) {
        if (_check.value == CheckState.Running) return
        val apiKey = values[FIELD_API] ?: settings.apiKey
        if (apiKey.isBlank()) {
            _check.value = CheckState.Failed("Önce API anahtarını gir.")
            return
        }
        val trial = values.isNotEmpty()
        val username = if (trial) values[FIELD_USER].orEmpty() else settings.username
        val password = if (trial) values[FIELD_PASS].orEmpty() else settings.password
        _check.value = CheckState.Running
        val startedAt = edits
        viewModelScope.launch {
            val saved = Snapshot(settings)
            val before = credentials()
            if (trial) {
                settings.apiKey = apiKey
                settings.username = username
                settings.password = password
                // Başka hesabın jetonuyla denemek yanıltır.
                if (credentials() != before) settings.token = ""
            }
            val tried = credentials()
            val result = try {
                run()
            } finally {
                when {
                    // Denenen hesap kaydedilenden başkaysa onun jetonu kalmasın.
                    edits != startedAt -> if (credentials() != tried) forgetSession()
                    // Aynı hesap denendiyse denemenin aldığı yeni jeton duruyor.
                    tried != before -> saved.restore(settings)
                }
            }
            if (edits == startedAt) _check.value = result
        }
    }

    private suspend fun run(): CheckState {
        if (settings.username.isNotBlank()) {
            val login = client.login()
            if (login is SubtitleResult.Failed) {
                return CheckState.Failed(SubtitleErrors.of(login.reason, "Giriş yapılamadı.").message, login.reason)
            }
        }
        return when (val result = client.search("matrix", 1999)) {
            is SubtitleResult.Failed -> {
                CheckState.Failed(
                    SubtitleErrors.of(result.reason, "Deneme araması yapılamadı.").message,
                    result.reason,
                )
            }
            is SubtitleResult.Ok ->
                CheckState.Ok("Bağlantı çalışıyor · deneme aramasında ${result.value.size} altyazı")
        }
    }

    /** Denemeden önceki kayıt; deneme bitince aynen geri yazılıyor. */
    private class Snapshot(settings: SubtitleSettings) {
        val apiKey = settings.apiKey
        val username = settings.username
        val password = settings.password
        val token = settings.token
        val baseUrl = settings.baseUrl

        fun restore(settings: SubtitleSettings) {
            settings.apiKey = apiKey
            settings.username = username
            settings.password = password
            settings.token = token
            settings.baseUrl = baseUrl
        }
    }

    companion object {
        const val FIELD_API = "api"
        const val FIELD_USER = "user"
        const val FIELD_PASS = "pass"
    }
}

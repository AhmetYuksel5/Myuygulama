package com.ahmety.uygulama.feature.subtitles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.CredentialCard
import com.ahmety.uygulama.core.designsystem.CredentialField
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.feature.subtitles.SubtitleSettingsViewModel.Companion.FIELD_API
import com.ahmety.uygulama.feature.subtitles.SubtitleSettingsViewModel.Companion.FIELD_PASS
import com.ahmety.uygulama.feature.subtitles.SubtitleSettingsViewModel.Companion.FIELD_USER

/**
 * 'Altyazı ayarları' alt penceresi.
 *
 * Eskiden bir AlertDialog'un içinde ikinci bir pencere gibi açılıyordu;
 * klavye açılınca alanlar sıkışıyor, dışarı dokunup kapatınca arama ekranı
 * anahtarın girildiğini öğrenmiyordu. Alt pencere klavyeyle birlikte
 * yükseliyor, [onDismiss] her kapanış yolunda çağrılıyor.
 *
 * @param onChanged kayıt eklenince ya da kaldırılınca; arama ekranı uyarı
 *  kartını pencere kapanmadan güncelleyebilsin diye.
 */
@Composable
fun SubtitleSettingsSheet(
    onDismiss: () -> Unit,
    onChanged: () -> Unit = {},
    viewModel: SubtitleSettingsViewModel = hiltViewModel(),
) {
    MerkezSheet(onDismiss = onDismiss, title = "Altyazı ayarları") {
        SubtitleSettingsScreen(viewModel = viewModel, onChanged = onChanged)
    }
}

/**
 * OpenSubtitles erişim bilgileri: tek anahtar kartı.
 *
 * Anahtar opensubtitles.com'da ücretsiz hesap açıp API consumers
 * bölümünden alınıyor. Kullanıcı adı ve parola isteğe bağlı ama girilmesi
 * iyi: girilmezse günlük indirme hakkı çok düşük kalıyor.
 */
@Composable
fun SubtitleSettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SubtitleSettingsViewModel = hiltViewModel(),
    onChanged: () -> Unit = {},
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val check by viewModel.check.collectAsStateWithLifecycle()
    val changed by rememberUpdatedState(onChanged)

    // Aynı görünüm modeli pencere kapanıp açıldıkça yaşıyor: kayıt dışarıda
    // (ör. başka ekrandan) değişmişse eski hâli göstermesin, eski deneme
    // sonucu da bir sonraki açılışta görünmesin.
    LaunchedEffect(Unit) { viewModel.refresh() }
    DisposableEffect(Unit) { onDispose { viewModel.resetCheck() } }

    // Alanlar kayıtlı değerlerle dolu açılıyor (gizli olanlar gizli). Boş
    // açılsaydı yalnız kullanıcı adını değiştirmek için anahtarı yeniden
    // yazmak gerekirdi.
    val fields = remember(account) {
        listOf(
            CredentialField(
                key = FIELD_API,
                label = "API anahtarı",
                secret = true,
                initial = account.apiKey,
            ),
            CredentialField(
                key = FIELD_USER,
                label = "Kullanıcı adı",
                secret = false,
                optional = true,
                keyboardType = KeyboardType.Text,
                initial = account.username,
            ),
            CredentialField(
                key = FIELD_PASS,
                label = "Parola",
                secret = true,
                optional = true,
                initial = account.password,
            ),
        )
    }

    CredentialCard(
        title = "OpenSubtitles",
        purpose = "Film altyazılarını indirmek için",
        savedHint = account.savedHint,
        fields = fields,
        account = account.username.takeIf { it.isNotBlank() }?.let { "Hesap: $it" },
        onSave = { values ->
            viewModel.save(values)
            changed()
        },
        onRemove = {
            viewModel.remove()
            changed()
        },
        onCheck = viewModel::test,
        checkState = check,
        help = InfoSpec(
            title = "Anahtar nereden alınır?",
            text = "opensubtitles.com'da hesabını aç, API consumers bölümünden ücretsiz anahtar al. " +
                "Kullanıcı adı ve parola günlük indirme sınırını artırır.",
        ),
        removeConfirmText = "Anahtar, kullanıcı adı ve parola bu telefondan silinir.",
        initiallyOpen = true,
        modifier = modifier,
    )
}

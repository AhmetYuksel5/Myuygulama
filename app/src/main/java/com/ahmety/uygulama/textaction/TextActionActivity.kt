package com.ahmety.uygulama.textaction

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.ai.WordInfo
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.InlineProgress
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezReadingType
import com.ahmety.uygulama.core.designsystem.MerkezSegmented
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTheme
import com.ahmety.uygulama.core.designsystem.StatusCard
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.WordChipGroup
import com.ahmety.uygulama.core.designsystem.WordChipKind
import com.ahmety.uygulama.core.model.HighlightColor
import dagger.hilt.android.AndroidEntryPoint

/**
 * Başka bir uygulamada metin seçince açılan küçük kutu.
 *
 * İki yoldan geliyor:
 *  - metin seçim menüsündeki "Uygulama" (ACTION_PROCESS_TEXT),
 *  - paylaş menüsündeki "Uygulama" (ACTION_SEND) — bazı uygulamalar (X gibi)
 *    kendi seçim menüsünü koyduğu için seçim menüsü orada çıkmıyor.
 *
 * Metni yapay zekâya kendi ölçütlerimizle sorup sonucu gösteriyor; kullanıcı
 * isterse kelimelere ekliyor. Paylaşılan şey bir sayfa adresiyse kutu
 * okuma listesine kaydetmeyi öneriyor.
 *
 * Kendi Scaffold'u olmadığı için uygulamanın bildirim kanalı burada yok;
 * sonuçlar kutunun içinde satır olarak gösteriliyor.
 */
@AndroidEntryPoint
class TextActionActivity : ComponentActivity() {

    /** Ekranda duran paylaşım. Yeni bir seçim gelirse burası değişiyor. */
    private var shared by mutableStateOf<SharedText?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incoming = sharedText(intent)
        if (incoming == null) {
            finish()
            return
        }
        shared = incoming
        setContent {
            MerkezTheme {
                // Dışına dokunmak da kapatıyor ama bu her kullanıcının
                // bildiği bir şey değil; alt satırda görünür bir 'Kapat' var.
                shared?.let { TextActionDialog(shared = it, onClose = ::finish) }
            }
        }
    }

    /**
     * Etkinlik `singleTask`; kutu açıkken başka bir uygulamadan ikinci bir
     * metin gönderilirse `onCreate` çalışmaz. Bunu karşılamazsak kutuda eski
     * metin durur ve kaydedilen de o olurdu.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedText(intent)?.let { shared = it }
    }

    private fun sharedText(intent: Intent?): SharedText? {
        intent ?: return null
        val text = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT ->
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()

            // Düz String istemek, biçimli metin paylaşan uygulamada boş dönüyordu.
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            else -> null
        }
        if (text.isNullOrBlank()) return null
        return SharedText(
            text = text,
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString(),
            // Yalnızca paylaş menüsünden gelen bir bağlantı sayfa sayılıyor.
            // Metin seçim menüsü (PROCESS_TEXT) her zaman kelime demek.
            fromShare = intent.action == Intent.ACTION_SEND,
        )
    }
}

/** Kutuya gelen paylaşım: metin, varsa başlığı ve hangi menüden geldiği. */
data class SharedText(
    val text: String,
    val subject: String?,
    val fromShare: Boolean,
)

/**
 * Kutunun kabuğu: kayan pencere, gövde kayar, alt düğme satırı yapışık.
 *
 * Eskiden düğmeler kaydırılan sütunun sonundaydı; uzun bir açıklamada
 * 'Ekle'ye ulaşmak için aşağı kaydırmak gerekiyordu. Artık gövde ne kadar
 * uzarsa uzasın düğmeler hep altta, başparmağın yanında.
 */
@Composable
private fun TextActionDialog(
    shared: SharedText,
    onClose: () -> Unit,
    viewModel: TextActionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        viewModel.start(shared.text, shared.subject, shared.fromShare)
    }
    // 'Ayarları aç' ile anahtar girip geri dönülünce kutu kendini yeniler.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshKey()
        onPauseOrDispose { }
    }

    // Ekranın en çok %85'i: kutu tepeye yapışıp arkasındaki uygulamayı
    // tamamen kapatmasın, "başka yerdeyim" hissi kalsın.
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.85f

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.heightIn(max = maxHeight),
    ) {
        Column(modifier = Modifier.padding(DialogPadding)) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
            ) {
                if (state.url != null) {
                    PageContent(state = state)
                } else {
                    WordContent(state = state, viewModel = viewModel)
                }
            }
            Spacer(Modifier.height(MerkezSpacing.md))
            ButtonRow(onClose = onClose) {
                if (state.url != null) {
                    PageButtons(state = state, viewModel = viewModel)
                } else {
                    WordButtons(state = state, viewModel = viewModel)
                }
            }
        }
    }
}

/** Pencere dolgusu 24: köşe yarıçapı 32 olduğu için yazı kavise değmesin. */
private val DialogPadding = PaddingValues(MerkezSpacing.md + MerkezSpacing.xs)

/** Solda 'Kapat', sağda eylemler; eylemler sığmazsa alt satıra sarar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ButtonRow(onClose: () -> Unit, actions: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        MerkezTextButton(onClick = onClose) { Text("Kapat") }
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        ) {
            actions()
        }
    }
}

/**
 * Paylaşılan şey bir sayfa bağlantısıysa çıkan kutu.
 *
 * Tarayıcıdan "paylaş" deyince gelen adres kelime destesine düşmemeli;
 * oraya bir sayfanın adresini yazmanın anlamı yok. Yine de ayırma kuralı
 * yanılabildiği için kelime tarafına geçiş kapısı (alt satırda
 * 'Kelime olarak aç') duruyor.
 */
@Composable
private fun PageContent(state: TextActionUiState) {
    val context = LocalContext.current
    Column {
        Text(
            text = state.pageTitle.ifBlank { "Adsız" },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = state.url.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (state.savingPage) InlineProgress("Sayfa indiriliyor…")

    state.error?.let { error ->
        ErrorState(message = error, detail = state.errorDetail, inline = true)
    }

    if (state.saved != null) {
        val articleId = state.savedArticleId
        StatusLine(
            text = "Pocket'a eklendi",
            tone = StatusTone.Ok,
            actionLabel = articleId?.let { "Aç" },
            // Makale rotası uygulamanın içinde; derin bağlantı uygulamayı
            // o makaleyle açıyor, kutu işini bitirdiği için kapanıyor.
            onAction = articleId?.let {
                {
                    MerkezDeepLink.open(context, "article/$it")
                    (context as? ComponentActivity)?.finish()
                }
            },
        )
    }
}

@Composable
private fun PageButtons(state: TextActionUiState, viewModel: TextActionViewModel) {
    if (state.saved == null) {
        MerkezTextButton(onClick = viewModel::useAsWord) { Text("Kelime olarak aç") }
    }
    MerkezButton(
        enabled = !state.savingPage && state.saved == null,
        onClick = viewModel::saveToPocket,
    ) { Text("Pocket'a kaydet") }
}

/** Seçilen metnin kelime olarak işlendiği kutu. */
@Composable
private fun ColumnScope.WordContent(
    state: TextActionUiState,
    viewModel: TextActionViewModel,
) {
    val context = LocalContext.current

    // Seçilen sözcük okunan metnin parçası: okuma yazısıyla (Literata).
    // Eski sahte italik kaldırıldı; yazı tipinin italik dosyası yok.
    Text(text = state.text, style = MerkezReadingType.headword)

    // Tür: kelime (mavi kalem) ya da ifade (kırmızı kalem). Seçime bakarak
    // kendiliğinden geliyor; eklemeden önce burada durması gerekiyor çünkü
    // rengi sonradan değiştirmek kartın bilgisini attırıyor. Eskiden
    // etiketsiz renkli bir daireydi, neye yaradığı anlaşılmıyordu.
    Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
        Text(
            text = "Tür",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MerkezSegmented(
            options = PEN_OPTIONS,
            selected = state.pen,
            onSelect = { if (it != state.pen) viewModel.togglePen() },
            label = { if (it == HighlightColor.RED) "İfade" else "Kelime" },
        )
    }

    if (state.keyMissing) {
        StatusCard(
            title = "Yapay zekâ anahtarı eklenmemiş",
            tone = StatusTone.Warning,
            actionLabel = "Ayarları aç",
            onAction = { MerkezDeepLink.open(context, MerkezDeepLink.Route.AI_KEYS) },
        )
    }

    if (state.loading) InlineProgress("Anlamı getiriliyor…")

    state.error?.let { error ->
        ErrorState(
            message = error,
            detail = state.errorDetail,
            actionLabel = if (state.aiConfigured) "Yeniden dene" else null,
            onAction = if (state.aiConfigured) viewModel::ask else null,
            inline = true,
        )
    }

    state.info?.let { WordInfoBlocks(it) }

    // 'Bu zaten kelimelerde vardı.' düğmenin 'Eklendi'sinden fazlasını
    // söylüyor; o yüzden yalnız o durumda satır olarak da yazılıyor.
    if (state.addedToVocab && state.saved != null && state.saved != ADDED) {
        StatusLine(text = state.saved.removeSuffix("."), tone = StatusTone.Neutral)
    }

    // Sorulan sorunun cevabı: kutuda duruyor ve 'Kelimelere ekle'
    // basıldığında kartın altına da yazılıyor.
    if (state.answer.isNotBlank()) {
        Text(text = state.answer, style = MaterialTheme.typography.bodyMedium)
    }

    if (state.aiConfigured) {
        MerkezTextButton(
            onClick = viewModel::toggleQuestion,
            contentPadding = PaddingValues(horizontal = MerkezSpacing.xs),
        ) {
            Text(if (state.asking) "Soruyu kapat" else "Soru sor")
        }
    }

    if (state.asking) {
        OutlinedTextField(
            value = state.question,
            onValueChange = viewModel::setQuestion,
            label = { Text("Soru") },
            placeholder = { Text("Bu kelimeyle ilgili ne sormak istersin?") },
            trailingIcon = {
                if (state.answering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(MerkezSizes.progressInline),
                        strokeWidth = 2.dp,
                    )
                } else {
                    MerkezIconButton(
                        enabled = state.question.isNotBlank(),
                        onClick = viewModel::sendQuestion,
                        tip = "Gönder",
                    ) {
                        Icon(MerkezIcons.Send, contentDescription = "Gönder")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WordButtons(state: TextActionUiState, viewModel: TextActionViewModel) {
    // Başarıdan sonra düğme yerinde kalıp 'Eklendi' der: ayrı bir başarı
    // yazısı aramak gerekmesin, ikinci kez basılıp çift kayıt da açılmasın.
    if (state.addedToVocab) {
        MerkezButton(onClick = {}, enabled = false) {
            Icon(
                MerkezIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(MerkezSizes.iconSmall),
            )
            Spacer(Modifier.size(MerkezSpacing.xs))
            Text("Eklendi")
        }
    } else {
        MerkezButton(onClick = viewModel::addToVocab) { Text("Kelimelere ekle") }
    }
}

/**
 * Yapay zekânın getirdiği bilgi: her parça kendi etiketiyle. Eskiden
 * "Kök", "Aile" gibi küçük ön ekler satırın başındaydı ve sabit genişlikte
 * kırpılıyordu; etiket üstte, içerik altta okuması daha kolay.
 */
@Composable
private fun WordInfoBlocks(info: WordInfo) {
    if (info.meaning.isNotBlank() || info.definition.isNotBlank()) {
        Column {
            if (info.meaning.isNotBlank()) {
                Text(
                    text = info.meaning,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (info.definition.isNotBlank()) {
                Text(
                    text = info.definition,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (info.examples.isNotEmpty()) {
        LabeledBlock("Örnekler") {
            info.examples.forEachIndexed { index, example ->
                Text(
                    text = "${index + 1}. $example",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (info.root.isNotBlank()) {
        LabeledBlock("Kök") { BlockText(info.root) }
    }
    if (info.family.isNotEmpty()) {
        LabeledBlock("Aynı kökten") { BlockText(info.family.joinToString(" · ")) }
    }
    WordChipGroup(label = "Eş anlamlı", words = info.synonyms, kind = WordChipKind.Synonym)
    WordChipGroup(label = "Zıt anlamlı", words = info.antonyms, kind = WordChipKind.Antonym)
    WordChipGroup(label = "İlgili", words = info.related, kind = WordChipKind.Related)
    if (info.confusions.isNotEmpty()) {
        LabeledBlock("Sık karıştırılan") {
            info.confusions.forEach { BlockText(it) }
        }
    }
    if (info.collocations.isNotEmpty()) {
        LabeledBlock("Birlikte kullanılanlar") {
            com.ahmety.uygulama.core.designsystem.CollocationLines(
                info.collocations,
                info.word,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun LabeledBlock(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun BlockText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium)
}

/** Segmentin sırası: önce kelime (mavi), sonra ifade (kırmızı). */
private val PEN_OPTIONS = listOf(HighlightColor.BLUE, HighlightColor.RED)

/** VM'nin yeni eklemede yazdığı ileti; 'zaten vardı' bundan ayrılıyor. */
private const val ADDED = "Kelimelere eklendi."

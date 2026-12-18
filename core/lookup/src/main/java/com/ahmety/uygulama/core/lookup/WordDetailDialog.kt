package com.ahmety.uygulama.core.lookup

import androidx.compose.foundation.ScrollState
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ahmety.uygulama.core.ai.WordInfo
import com.ahmety.uygulama.core.designsystem.ErrorState
import com.ahmety.uygulama.core.designsystem.LoadingState
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTopBar
import com.ahmety.uygulama.core.designsystem.WordCard
import com.ahmety.uygulama.core.model.VocabWord

/** Okurken açılan kelime kartının durumu. */
data class WordDetail(
    val word: String,
    /** Kelimenin geçtiği cümle; örnek çoğaltırken aynı bağlam gidiyor. */
    val context: String = "",
    /** Seçim tek kelime değil bir cümleyse: kart da soru da başka. */
    val passage: Boolean = false,
    val info: WordInfo? = null,
    val busy: Boolean = false,
    val error: String = "",
)

/**
 * Kelime kartı, okurken.
 *
 * Kartın kendisi destedekiyle **aynı** bileşen: ortak katmandaki
 * [WordCard]. Buraya ayrı bir kart yazmak, birini değiştirince ötekinin
 * geride kalması demekti — üstelik zaten beğenilen bir kart varken.
 *
 * Deste ekranına gitmek yerine burada açılıyor: gitmek okumayı bölüyor ve
 * kelime henüz işaretlenmemişse destede kart da yok.
 */
@Composable
fun WordDetailDialog(
    detail: WordDetail,
    onMoreExamples: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Tam ekran ve kendi zemini: kart eskiden perdenin üstüne zeminsiz
        // çiziliyordu ve açık temada yükleme yazısı siyah perdede okunmuyordu.
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(Modifier.fillMaxSize()) {
                MerkezTopBar(
                    title = detail.word,
                    onBack = onDismiss,
                    actions = {
                        MerkezIconButton(onClick = onDismiss, tip = "Kapat") {
                            Icon(
                                MerkezIcons.Close,
                                contentDescription = "Kapat",
                                modifier = Modifier.size(MerkezSizes.iconSmall),
                            )
                        }
                    },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = MerkezSpacing.md)
                        .padding(bottom = MerkezSpacing.md),
                ) {
                    val info = detail.info
                    when {
                        info != null -> WordCard(
                            word = info.toVocabWord(detail.context, detail.passage),
                            tint = Color.Transparent,
                            interactive = false,
                            revealed = true,
                            enriching = detail.busy,
                            onMoreExamples = onMoreExamples,
                            // Aynı pencere her kelime için yeniden kullanılıyor;
                            // konum kelimeye bağlanmazsa yeni kart öncekinin
                            // bıraktığı yerden açılıyor.
                            scrollState = rememberSaveable(
                                detail.word,
                                saver = ScrollState.Saver,
                            ) { ScrollState(0) },
                        )

                        detail.error.isNotBlank() -> ErrorState(
                            message = detail.error,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        else -> LoadingState(
                            text = if (detail.passage) {
                                "Cümle çözülüyor…"
                            } else {
                                "Kelime kartı hazırlanıyor…"
                            },
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Kart, destedeki kelime biçimini bekliyor.
 *
 * Okurken kelime henüz destede olmayabiliyor; kartı göstermek için
 * kaydetmeyi şart koşmak yanlış olurdu, o yüzden gelen bilgi geçici bir
 * kelimeye çevriliyor.
 */
private fun WordInfo.toVocabWord(context: String, passage: Boolean) = VocabWord(
    word = word,
    meaning = meaning,
    definition = definition,
    reading = reading,
    examples = examples,
    related = related,
    synonyms = synonyms,
    antonyms = antonyms,
    root = root,
    family = family,
    confusions = confusions,
    collocations = collocations,
    answers = answers,
    context = context,
    // Kart cümlede başka sıralanıyor: önce kolay İngilizcesi, sonra
    // Türkçesi, en sonda zor ifadeler.
    isPassage = passage,
)

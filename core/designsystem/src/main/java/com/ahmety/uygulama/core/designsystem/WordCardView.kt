package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.model.Collocation
import com.ahmety.uygulama.core.model.VocabWord
import java.util.Locale

/**
 * Kelime kartı: kapalı yüzde kelime (ve kitaptaki cümlesi), dokununca
 * anlam, tanım, örnekler ve ilgili kelimeler açılır.
 *
 * Açık yüzde bloklar küçük etiketler taşıyor ('Kök', 'Eş anlamlı'…):
 * etiketsizken zıt anlamlı ile eş anlamlı yalnız renkle ayrılıyordu,
 * renk tek işaret olunca ikisi birbirine karışıyordu.
 */
@Composable
fun WordCard(
    word: VocabWord,
    tint: Color,
    /** Kaydırılırken verilecek kararın adı ve rengi; duruyorken null. */
    decision: Pair<String, Color>? = null,
    /** Kararın ne kadar yaklaştığı (0..1); yazının koyuluğunu veriyor. */
    decisionStrength: Float = 0f,
    fontScale: Int = 100,
    image: ImageBitmap? = null,
    imaging: Boolean = false,
    onGenerateImage: (() -> Unit)? = null,
    interactive: Boolean = true,
    enriching: Boolean = false,
    onEnrich: (() -> Unit)? = null,
    onAsk: (() -> Unit)? = null,
    /** Örnekleri çoğaltır; her basışta üç örnek daha geliyor. */
    onMoreExamples: (() -> Unit)? = null,
    revealed: Boolean = false,
    onToggleReveal: () -> Unit = {},
    onLongPress: () -> Unit = {},
    scrollState: ScrollState? = null,
    /**
     * Anahtar eksikken 'Anahtar ekle' düğmesinin gideceği yer. Verilmezse
     * durum satırı yine görünür, yalnız düğmesiz kalır.
     */
    onOpenAiSettings: (() -> Unit)? = null,
    /** Sol üstte küçük seviye ("3/10"); dil bilinmiyorsa null. */
    levelLabel: String? = null,
    /** Örnek cümlelerin Türkçesi ve içindeki kelimenin anlamı. */
    exampleHelp: ExampleHelpers? = null,
) {

    // Cümle işaretlerinde bağlam çoğu zaman cümlenin kendisi oluyor;
    // altyazıdan gelen replikte ikisi harfi harfine aynı. Aynıysa
    // göstermiyoruz: kart aynı satırı iki kez yazmasın.
    val context = remember(word.word, word.context) {
        fun sade(value: String) = value.trim()
            .trim('"', '“', '”', '«', '»')
            .trim()
            .lowercase()
        if (sade(word.context) == sade(word.word)) "" else word.context
    }

    // Punto ölçeği yalnız yazıya uygulanıyor: yoğunluğun kendisine değil
    // yazı ölçeğine dokunuyoruz, böylece kenar boşlukları ve kartın kendisi
    // yerinde kalıyor, yalnız harfler büyüyor.
    val density = LocalDensity.current
    val scaled = remember(density, fontScale) {
        Density(density.density, density.fontScale * fontScale / 100f)
    }

    // Koyu temada en alt yüzey zeminle neredeyse aynı tonda; kart
    // kalkmış görünsün diye orada bir üst basamağı alıyoruz. Koyuluğu
    // parlaklıktan okuyoruz ki okuyucu teması gibi sistemden bağımsız
    // temalarda da doğru seçilsin.
    val scheme = MaterialTheme.colorScheme
    val cardColor = if (scheme.surface.luminance() < 0.5f) {
        scheme.surfaceContainerHigh
    } else {
        scheme.surfaceContainerLowest
    }

    // Anahtar yokken çağıran bütün yapay zekâ eylemlerini null veriyor;
    // anlam da boşsa kart boş kalıyor ve nedeni söylenmiyordu.
    val keyMissing = onEnrich == null && onAsk == null && onGenerateImage == null &&
        onMoreExamples == null && !enriching &&
        word.meaning.isBlank() && word.definition.isBlank()

    CompositionLocalProvider(LocalDensity provides scaled) {
        Card(
            modifier = Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = cardColor),
            // Gölgesiz kart zeminden bir ton koyu bir dikdörtgen gibi
            // duruyordu; hafif bir gölge kaldırılabilir olduğunu söylüyor.
            // Daha derini destenin arkasındaki kartla üst üste kirleniyordu.
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        // Kaydırılan sütun sınırsız yükseklik görüyor; en az
                        // kart boyu kadar olsun ki kapalı yüzde kelime
                        // ortalanabilsin ve boş yere dokunmak da kartı
                        // çevirsin.
                        val viewport = maxHeight
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                // Kart artık örnekler, aile, ilgili kelimeler ve
                                // eşdizim taşıyor; sığmayan kısım kırpılıyordu.
                                .then(
                                    if (scrollState != null) {
                                        Modifier.verticalScroll(scrollState)
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(
                                    if (constraints.hasBoundedHeight) {
                                        Modifier.heightIn(min = viewport)
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(
                                    if (interactive) {
                                        // Uzun basış da burada: dış katmandaki
                                        // bir algılayıcı dokunuşu göremiyor,
                                        // çünkü bu clickable onu önce tüketiyor.
                                        Modifier.combinedClickable(
                                            onClickLabel = if (revealed) "kelimeye dön" else "anlamı göster",
                                            onClick = onToggleReveal,
                                            onLongClick = onLongPress,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                // Açık yüzde kelimenin üstü sıkı (kullanıcı 2026-12-15: "Languish'in
                                // hemen üzerindeki boşluğu kaldır").
                                .padding(
                                    start = MerkezSpacing.gutter,
                                    end = MerkezSpacing.gutter,
                                    top = if (revealed) MerkezSpacing.xxs else MerkezSpacing.md,
                                    bottom = if (revealed) MerkezSpacing.sm else MerkezSpacing.md,
                                ),
                        ) {
                            if (revealed) {
                                OpenFace(
                                    word = word,
                                    context = context,
                                    image = image,
                                    levelLabel = levelLabel,
                                    exampleHelp = exampleHelp,
                                )
                            } else {
                                ClosedFace(
                                    word = word,
                                    context = context,
                                    interactive = interactive,
                                    levelLabel = levelLabel,
                                )
                            }
                        }
                    }

                    if (revealed) {
                        CardActions(
                            word = word,
                            enriching = enriching,
                            imaging = imaging,
                            hasImage = image != null,
                            keyMissing = keyMissing,
                            onEnrich = onEnrich,
                            onAsk = onAsk,
                            onMoreExamples = onMoreExamples,
                            onGenerateImage = onGenerateImage,
                            onOpenAiSettings = onOpenAiSettings,
                        )
                    }
                }

                DecisionOverlay(
                    tint = tint,
                    decision = decision,
                    strength = decisionStrength,
                )
            }
        }
    }
}

/**
 * Kapalı yüz: yalnız hatırlamaya çalışacağın şey.
 *
 * Üstteki kalem noktası ve kaynak, kelimeyi nerede gördüğünü hatırlatıyor;
 * kelimenin kendisi kartın ortasında. Alttaki ipucu ilk kez kullanana
 * kartın çevrilebildiğini söylüyor.
 */
@Composable
private fun ColumnScope.ClosedFace(
    word: VocabWord,
    context: String,
    interactive: Boolean,
    levelLabel: String?,
) {
    SourceLine(word, levelLabel)

    Spacer(Modifier.weight(1f))

    // Kitaptan seçilen öbekler uzun olabiliyor; tek kelimelik kartın
    // puntosuyla ekrana sığmıyorlar.
    CardTitle(text = word.word, passage = word.isPassage, revealed = false)

    // Arapçada harekesiz yazım okunuşu vermiyor; okunuş kelimenin hemen
    // altında, kapalıyken de görünüyor.
    if (word.reading.isNotBlank()) {
        Spacer(Modifier.height(MerkezSpacing.xs))
        Reading(word.reading)
    }

    // Kitaptan gelen kelimede bağlam cümlesi kapalıyken de görünsün:
    // kelimeyi zaten o cümlede görmüştün.
    if (context.isNotBlank()) {
        Spacer(Modifier.height(MerkezSpacing.lg))
        BookQuote(context)
    }

    Spacer(Modifier.weight(1f))

    if (interactive) {
        Text(
            text = "Anlamı için dokun",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Kalem rengi nokta + 'Kelime'/'İfade' + kaynak (kitap ya da film adı). */
@Composable
private fun SourceLine(word: VocabWord, levelLabel: String? = null) {
    val pen = if (word.isPassage) {
        MaterialTheme.merkezColors.penPhrase
    } else {
        MaterialTheme.merkezColors.penWord
    }
    val kind = if (word.isPassage) "İfade" else "Kelime"
    val source = word.sourceName.ifBlank { word.source.label }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (levelLabel != null) {
            LevelText(levelLabel)
            Spacer(Modifier.width(MerkezSpacing.sm))
        }
        Box(
            modifier = Modifier
                .size(PEN_DOT)
                .background(pen, CircleShape),
        )
        Spacer(Modifier.width(MerkezSpacing.xs))
        Text(
            text = if (source.isBlank()) kind else "$kind · $source",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Açık yüz. Sıra hep aynı: önce anlam (asıl aranan şey), sonra tanım,
 * alıntı, örnekler, etiketli bloklar; görsel en sonda, çünkü metni
 * aşağı itip anlamı ilk ekrandan çıkarıyordu.
 */
@Composable
private fun OpenFace(
    word: VocabWord,
    context: String,
    image: ImageBitmap?,
    levelLabel: String?,
    exampleHelp: ExampleHelpers?,
) {
    if (levelLabel != null) LevelText(levelLabel)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CardTitle(text = word.word, passage = word.isPassage, revealed = true)
        if (word.reading.isNotBlank()) {
            Spacer(Modifier.height(MerkezSpacing.xxs))
            Reading(word.reading)
        }
    }

    Spacer(Modifier.height(MerkezSpacing.lg))

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
    ) {
        if (word.meaning.isNotBlank()) {
            RightToLeftIfArabic(word.meaning) {
                Text(
                    text = word.meaning,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (word.definition.isNotBlank()) {
            RightToLeftIfArabic(word.definition) {
                Text(
                    text = word.definition,
                    style = MerkezReadingType.cardBody,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (context.isNotBlank()) {
            BookQuote(context)
        }

        if (word.examples.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
                word.examples.forEachIndexed { index, example ->
                    NumberedLine(number = index + 1, text = example, helpers = exampleHelp)
                }
            }
        }

        if (word.root.isNotBlank()) {
            LabeledBlock("Kök") { BodyLine(word.root) }
        }

        // Kökendaşlar arasında yön oku yanlış olurdu: biri ötekinden
        // türemiyor, hepsi aynı kökten geliyor.
        if (word.family.isNotEmpty()) {
            LabeledBlock("Aynı kökten") { BodyLine(word.family.joinToString(" · ")) }
        }

        if (word.collocations.isNotEmpty()) {
            LabeledBlock("Birlikte kullanılanlar") {
                CollocationLines(word.collocations, word.word)
            }
        }

        WordChipGroup("Eş anlamlı", word.synonyms, WordChipKind.Synonym)
        WordChipGroup("Zıt anlamlı", word.antonyms.map(::cleanOpposite), WordChipKind.Antonym)

        // İfade kartında "ilgili" satırlar deyim ve öbek fiiller: cümleyi
        // anlamayı asıl bunlar engelliyor, çip içinde ezilmesinler diye
        // tam satır. Kelime kartında aynı anlam alanından tek kelimeler.
        if (word.isPassage) {
            if (word.related.isNotEmpty()) {
                LabeledBlock("Deyim ve kalıplar") {
                    word.related.forEach { BodyLine(it) }
                }
            }
        } else {
            WordChipGroup("İlgili", word.related, WordChipKind.Related)
        }

        // Kelimenin kendisiyle değil ona benzeyen başka kelimelerle ilgili;
        // bu yüzden kelimeye ait blokların ardından geliyor.
        if (word.confusions.isNotEmpty()) {
            LabeledBlock("Sık karıştırılan") {
                word.confusions.forEach { BodyLine(it) }
            }
        }

        // Senin notların; modelin ürettiği bilgiden ayrı dursun diye en
        // sonda ve kendi etiketiyle.
        if (word.answers.isNotEmpty()) {
            LabeledBlock("Sorular ve cevaplar") {
                word.answers.forEach { BodyLine(it) }
            }
        }

        // Hatırlatıcı görsel. Görsel bellek sözlük tanımından daha iyi
        // tutuyor; ama metni itmesin diye en sonda.
        image?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = "Kelimenin görseli",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth(IMAGE_WIDTH)
                    .aspectRatio(1f)
                    .clip(MaterialTheme.shapes.small),
            )
        }
    }
}

/**
 * Kartın dibindeki yapay zekâ eylemleri, tek sırada.
 *
 * Kaydırılan metnin dışında: içerik her kelimede farklı uzunlukta bittiği
 * için metnin arasına konan düğme bazen ekranın dışında kalıyordu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardActions(
    word: VocabWord,
    enriching: Boolean,
    imaging: Boolean,
    hasImage: Boolean,
    keyMissing: Boolean,
    onEnrich: (() -> Unit)?,
    onAsk: (() -> Unit)?,
    onMoreExamples: (() -> Unit)?,
    onGenerateImage: (() -> Unit)?,
    onOpenAiSettings: (() -> Unit)?,
) {
    if (keyMissing) {
        StatusLine(
            text = "Anlam için yapay zekâ anahtarı gerekli",
            tone = StatusTone.Warning,
            actionLabel = onOpenAiSettings?.let { "Anahtar ekle" },
            onAction = onOpenAiSettings,
            modifier = Modifier.padding(bottom = MerkezSpacing.xs),
        )
        return
    }

    val empty = word.meaning.isBlank() && word.definition.isBlank()
    val main: (() -> Unit)? = if (empty) onEnrich else onAsk
    val moreExamples = onMoreExamples.takeIf { !empty }
    if (main == null && moreExamples == null && onGenerateImage == null) return

    // Tek sıra, yalnız simgeler: yazılı düğmeler iki satıra taşıp açık
    // kartın okunacak alanını daraltıyordu. Adı uzun basınca çıkıyor.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.xs, vertical = MerkezSpacing.xxs),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (enriching || imaging) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(horizontal = MerkezSpacing.sm)
                    .size(MerkezSizes.progressInline),
                strokeWidth = PROGRESS_STROKE,
            )
        }
        if (moreExamples != null) {
            CardIconAction(
                label = "Örnek ekle",
                icon = MerkezIcons.Add,
                enabled = !enriching,
                onClick = moreExamples,
            )
        }
        if (onGenerateImage != null) {
            CardIconAction(
                label = if (hasImage) "Görseli yenile" else "Görsel üret",
                icon = MerkezIcons.Image,
                enabled = !imaging,
                onClick = onGenerateImage,
            )
        }
        if (main != null) {
            CardIconAction(
                label = if (empty) "Anlamını getir" else "Soru sor",
                icon = if (empty) MerkezIcons.Sparkle else MerkezIcons.Chat,
                enabled = !enriching,
                tonal = true,
                onClick = main,
            )
        }
    }
}

/** Kart eylemi: simge düğmesi; adı uzun basınca ipucu olarak görünüyor. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CardIconAction(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    tonal: Boolean = false,
) {
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = androidx.compose.material3.rememberTooltipState(),
    ) {
        if (tonal) {
            androidx.compose.material3.FilledTonalIconButton(onClick = onClick, enabled = enabled) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(MerkezSizes.iconSmall))
            }
        } else {
            androidx.compose.material3.IconButton(onClick = onClick, enabled = enabled) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(MerkezSizes.iconSmall))
            }
        }
    }
}

/**
 * Kaydırırken kartın üstüne düşen karar: zemin rengi ve ortada simgeli
 * ad. Eşiğe yaklaştıkça koyulaşıyor; yarıdan sonra tam görünür.
 *
 * Rengi çağıran verir ama eski sabitlerden biriyse temanın karar rengine
 * çeviriyoruz: koyu temada açık mavi/yeşil okunuyor, sabit koyu tonlar
 * okunmuyordu.
 */
@Composable
private fun DecisionOverlay(tint: Color, decision: Pair<String, Color>?, strength: Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        decision?.let { (label, color) ->
            val kind = decisionKindOf(label, color)
            val shown = kind?.color() ?: color
            val alpha = (strength * 1.8f).coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f * alpha),
                        MaterialTheme.shapes.small,
                    )
                    .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                kind?.icon?.let { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = shown.copy(alpha = alpha),
                        modifier = Modifier.size(MerkezSizes.icon),
                    )
                    Spacer(Modifier.width(MerkezSpacing.xs))
                }
                Text(
                    text = kind?.label ?: sentenceCase(label),
                    style = MaterialTheme.typography.headlineSmall,
                    color = shown.copy(alpha = alpha),
                )
            }
        }
    }
}

/** Dört kaydırma kararı; ad, simge ve tema rengi tek yerde. */
private enum class DecisionKind(val label: String, val icon: ImageVector) {
    Learned("Öğrendim", MerkezIcons.Check),
    Studied("Çalıştım", MerkezIcons.Refresh),
    Later("Sonra", MerkezIcons.Clock),
    Ignored("Önemsiz", MerkezIcons.Close),
}

@Composable
private fun DecisionKind.color(): Color = when (this) {
    DecisionKind.Learned -> MaterialTheme.merkezColors.decisionLearned
    DecisionKind.Studied -> MaterialTheme.merkezColors.decisionStudied
    DecisionKind.Later -> MaterialTheme.merkezColors.decisionLater
    DecisionKind.Ignored -> MaterialTheme.merkezColors.decisionIgnored
}

/**
 * Çağıranın verdiği addan ya da renkten kararı bulur. Ad eski büyük harfli
 * biçimde ('ÖĞRENDİM', 'GEÇ') ya da yeni biçimde gelebilir; renk eski
 * sabitlerden ya da temanın karar renklerinden biri olabilir.
 */
@Composable
private fun decisionKindOf(label: String, color: Color): DecisionKind? {
    val key = label.trim().lowercase(CARD_LOCALE)
    val byLabel = when (key) {
        "öğrendim" -> DecisionKind.Learned
        "çalıştım" -> DecisionKind.Studied
        "sonra", "geç" -> DecisionKind.Later
        "önemsiz" -> DecisionKind.Ignored
        else -> null
    }
    if (byLabel != null) return byLabel
    val m = MaterialTheme.merkezColors
    return when (color) {
        DECISION_LEARNED, m.decisionLearned -> DecisionKind.Learned
        DECISION_STUDIED, m.decisionStudied -> DecisionKind.Studied
        DECISION_LATER, m.decisionLater -> DecisionKind.Later
        DECISION_SKIP, m.decisionIgnored -> DecisionKind.Ignored
        else -> null
    }
}

private val CARD_LOCALE: Locale = Locale("tr", "TR")

/** 'ÖĞRENDİM' → 'Öğrendim'; büyük harf bağırıyor gibi okunuyordu. */
private fun sentenceCase(text: String): String =
    text.lowercase(CARD_LOCALE).replaceFirstChar { it.titlecase(CARD_LOCALE) }

/**
 * Kartın başlığındaki kelime ya da ifade.
 *
 * Tek kelime asla ortadan bölünmemeli: Arapça "الإناث" gibi bir kelime
 * satır sonuna denk gelince ikiye ayrılıyor ve okunmaz hâle geliyordu.
 * Sığmadığı sürece punto adım adım küçülüyor. Eskiden bunu her çizimde
 * 2 sp küçülterek yapıyorduk; kart ilk açılışta titriyordu. Otomatik boy
 * ölçümü tek seferde doğru boyu buluyor.
 */
@Composable
private fun CardTitle(text: String, passage: Boolean, revealed: Boolean) {
    val style = MerkezReadingType.cardWord.merge(
        TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        ),
    )
    val modifier = Modifier
        .fillMaxWidth()
        .semantics { heading() }
    val top = if (revealed) TITLE_MAX_OPEN else TITLE_MAX
    when {
        !passage -> BasicText(
            text = text,
            style = style,
            softWrap = false,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(TITLE_MIN, top),
            modifier = modifier,
        )

        // Uzun ifade beş satıra sığmıyorsa kesmek anlamını götürür; en
        // küçük boyda tamamı yazılıyor, kart zaten kayıyor.
        text.length > LONG_PASSAGE -> BasicText(
            text = text,
            style = style.copy(fontSize = TITLE_MIN),
            modifier = modifier,
        )

        else -> BasicText(
            text = text,
            style = style,
            maxLines = PASSAGE_LINES,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(TITLE_MIN, if (text.length > 44) TITLE_MAX_OPEN else top),
            modifier = modifier,
        )
    }
}

/** Okunuş künyesi: harekeli yazım, Latin okunuşu, ezberlenecek biçimler. */
@Composable
private fun Reading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Kitaptan alınan cümle: alıntı olduğu soldaki çizgiden ve renginden
 * belli. İtalik yok — Literata'nın italik dosyası yok, sahte eğik yazı
 * bozuk görünüyordu.
 */
@Composable
private fun BookQuote(text: String) {
    val line = MaterialTheme.colorScheme.outlineVariant
    RightToLeftIfArabic(text) {
        Text(
            text = "“${text.trim().trim('“', '”', '"')}”",
            style = MerkezReadingType.quote,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Çizgi satırın başında: Arapça alıntıda sağda.
                    val w = QUOTE_RULE.toPx()
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                    drawRect(line, topLeft = Offset(x, 0f), size = Size(w, size.height))
                }
                .padding(start = MerkezSpacing.sm),
        )
    }
}

/** Etiket üstte, içerik altında: yan sütun farklı genişlikte hizasız duruyordu. */
@Composable
private fun LabeledBlock(label: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun BodyLine(text: String) {
    RightToLeftIfArabic(text) {
        Text(
            text = text,
            style = MerkezReadingType.cardBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Bir kullanım kalıbı: önce kalıbın adı, ardından o kalıptaki kelimeler.
 * Oxford eşdizim sözlüğündeki gibi — "make · take · reach a decision".
 */
/**
 * Birlikte kullanılanlar: solda yalnız tür ("fiil", "sıfat", "edat"), sağda kelimeler;
 * bütün satırlar aynı hizadan başlıyor (kullanıcı 2026-12-19: "fiil +, sıfat + saçma,
 * artıları kaldır, hepsi ip gibi hizalı bir yerden başlasın"). Kartın kelimesi her
 * eşdizimin yanında soluk renkte, kalıptaki yerinde: "question the truth", "truth of".
 */
@Composable
fun CollocationLines(
    groups: List<Collocation>,
    headword: String,
    style: TextStyle = MerkezReadingType.cardBody,
) {
    // Sol sütun en uzun tür adı kadar: satırların kelimeleri aynı yerden başlasın.
    val widest = groups.maxOfOrNull { collocationLabel(it.pattern).length } ?: 0
    val labelWidth = (widest * 9 + 12).coerceAtLeast(44).dp
    Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs)) {
        groups.forEach { group ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = collocationLabel(group.pattern),
                    style = style,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(labelWidth),
                )
                Text(
                    text = collocationWords(group, headword),
                    style = style,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** "fiil +" → "fiil", "+ edat" → "edat". */
fun collocationLabel(pattern: String): String = pattern.replace("+", " ").trim().replace(Regex("\\s+"), " ")

@Composable
private fun collocationWords(group: Collocation, headword: String): AnnotatedString {
    val faded = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val place = collocationPlace(group.pattern)
    val head = headword.trim()
    return buildAnnotatedString {
        group.words.forEachIndexed { i, w ->
            if (i > 0) append(" · ")
            if (head.isEmpty() || place == 0) {
                append(w)
            } else if (place < 0) {
                withStyle(SpanStyle(color = faded)) { append(head) }
                append(" ")
                append(w)
            } else {
                append(w)
                append(" ")
                withStyle(SpanStyle(color = faded)) { append(head) }
            }
        }
    }
}

/** Kartın kelimesi kalıpta nerede: -1 başta ("+ edat"), 1 sonda ("fiil +"), 0 belli değil. */
fun collocationPlace(pattern: String): Int {
    val p = pattern.trim()
    return when {
        p.startsWith("+") && !p.endsWith("+") -> -1
        p.endsWith("+") && !p.startsWith("+") -> 1
        else -> 0
    }
}

/** Başa yaslı, "1. 2. 3." diye numaralanmış örnek cümle. */
@Composable
private fun NumberedLine(number: Int, text: String, helpers: ExampleHelpers? = null) {
    // Arapça örnekte numara da sağda olmalı: satırın başı sağ taraf.
    // Yazının yönünü Compose kendi çözüyor ama satırın düzenini biz
    // veriyoruz, o yüzden yönü burada çeviriyoruz.
    RightToLeftIfArabic(text) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "$number.",
                style = MerkezReadingType.cardBody,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(MerkezSpacing.xs))
            if (helpers == null) {
                Text(
                    text = text,
                    style = MerkezReadingType.cardBody,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                ExampleSentence(text, helpers)
            }
        }
    }
}

/**
 * Örnek cümle. Dokununca altında Türkçesi açılıyor; içindeki bir kelimeye
 * basılı tutunca o kelimenin anlamı. Tarayıcı sürümündeki Arapça kartla
 * aynı davranış (kullanıcı 2026-12-10). Türkçe kendiliğinden açık durmuyor:
 * göz önce cümleyi anlamaya çalışsın.
 */
@Composable
private fun ExampleSentence(text: String, helpers: ExampleHelpers) {
    val help = helpers.help[text] ?: ExampleHelp()
    var layout by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val latest = androidx.compose.runtime.rememberUpdatedState(helpers)
    Column {
        Text(
            text = text,
            style = MerkezReadingType.cardBody,
            color = MaterialTheme.colorScheme.onSurface,
            onTextLayout = { layout = it },
            modifier = Modifier.pointerInput(text) {
                detectTapGestures(
                    onTap = { latest.value.onTap(text) },
                    onLongPress = { position ->
                        val offset = layout?.getOffsetForPosition(position) ?: return@detectTapGestures
                        val picked = wordAt(text, offset)
                        if (picked.isNotEmpty()) latest.value.onWordLongPress(text, picked)
                    },
                )
            },
        )
        if (help.shown || help.busy) {
            Text(
                text = if (help.busy && help.translation.isBlank()) "…" else help.translation,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = MerkezSpacing.xxs),
            )
        }
        if (help.word.isNotBlank()) {
            Text(
                text = "${help.word} — ${help.wordMeaning.ifBlank { "…" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = MerkezSpacing.xxs),
            )
        }
    }
}

/** Dokunulan yerdeki kelime: harf, kesme ve tire dizisi. */
private fun wordAt(text: String, offset: Int): String {
    fun part(c: Char) = c.isLetter() || c == '\'' || c == '’' || c == '-'
    var start = offset.coerceIn(0, text.length)
    var end = start
    while (start > 0 && part(text[start - 1])) start--
    while (end < text.length && part(text[end])) end++
    return text.substring(start, end).trim('\'', '’', '-')
}

@Composable
private fun LevelText(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Bir örnek cümlenin yardımı: Türkçesi ve basılı tutulan kelimenin anlamı. */
data class ExampleHelp(
    val translation: String = "",
    val shown: Boolean = false,
    val busy: Boolean = false,
    val word: String = "",
    val wordMeaning: String = "",
)

/** Kartın örnek cümleleri için durum ve eylemler; çağıran tutuyor. */
class ExampleHelpers(
    val help: Map<String, ExampleHelp>,
    val onTap: (sentence: String) -> Unit,
    val onWordLongPress: (sentence: String, word: String) -> Unit,
)

/** Metin Arapçaysa içeriği sağdan sola diziyor. */
@Composable
private fun RightToLeftIfArabic(text: String, content: @Composable () -> Unit) {
    if (text.any { it in '؀'..'ۿ' }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    } else {
        content()
    }
}

/** Eski kayıtlarda zıt anlamlılar "scarce (zıt)" diye işaretliydi; artık etiket söylüyor. */
private fun cleanOpposite(word: String): String =
    word.replace("(zıt)", "", ignoreCase = true).trim()

/** Başlık bundan küçülmüyor; okunaklılığın sınırı. */
private val TITLE_MIN = 18.sp

/** Kapalı yüzde kelimenin en büyük boyu; okuma tipindeki kart boyu. */
private val TITLE_MAX = 40.sp

/** Açık yüzde kelime anlamın önüne geçmesin diye biraz daha küçük. */
private val TITLE_MAX_OPEN = 32.sp

/**
 * Bundan uzun ifade otomatik boya bırakılmıyor. Dar kartta en küçük boyda
 * satıra ~18 harf sığıyor; 120'de beşinci satır üç noktayla kesilip
 * ifadenin sonu kayboluyordu, 80 beş satıra güvenle sığıyor.
 */
private const val LONG_PASSAGE = 80
private const val PASSAGE_LINES = 5

/** Alıntının solundaki çizgi; tasarım dilindeki alıntı kalıbı. */
private val QUOTE_RULE = 3.dp

/** Kalem rengini gösteren nokta. */
private val PEN_DOT = 8.dp

/** Satır içi yükleme halkasının çizgisi; 16'lık halkada varsayılan çok kalın. */
private val PROGRESS_STROKE = 2.dp

/** Görsel kartın tamamını kaplayınca metin ekrandan çıkıyordu. */
private const val IMAGE_WIDTH = 0.72f

/**
 * Eski karar renkleri. Herkese açık oldukları için kaldırılmadı: tema
 * okunamayan çizim bloklarında hâlâ işe yarıyorlar ve kart, eski adla
 * gelen kararı bu renklerden tanıyor. Değerler artık tasarım dilinin açık tema
 * karar renklerinden geliyor; Compose içinde
 * `MaterialTheme.merkezColors.decision*` kullan, o koyu temaya da uyuyor.
 */
val DECISION_LEARNED = Color(MerkezTokens.ExtendedLight.decisionLearned)

/** Bkz. [DECISION_LEARNED]; yerine `MaterialTheme.merkezColors.decisionStudied`. */
val DECISION_STUDIED = Color(MerkezTokens.ExtendedLight.decisionStudied)

/** Bkz. [DECISION_LEARNED]; yerine `MaterialTheme.merkezColors.decisionLater`. */
val DECISION_LATER = Color(MerkezTokens.ExtendedLight.decisionLater)

/** Bkz. [DECISION_LEARNED]; yerine `MaterialTheme.merkezColors.decisionIgnored`. */
val DECISION_SKIP = Color(MerkezTokens.ExtendedLight.decisionIgnored)

/**
 * Eski mavi kalem rengi (kelime). Liste satırındaki işaret çizimi hâlâ
 * kullanıyor; yeni kodda `MaterialTheme.merkezColors.penWord` ya da
 * [WordChip] kullan.
 */
val CHIP_BLUE = Color(MerkezTokens.ExtendedLight.penWord)

/**
 * Eski kırmızı kalem rengi (ifade). Yeni kodda
 * `MaterialTheme.merkezColors.penPhrase` ya da [WordChip] kullan; hata
 * renginden bilerek ayrı.
 */
val CHIP_RED = Color(MerkezTokens.ExtendedLight.penPhrase)

/** "kalıp: kelime, kelime" satırlarını çözer; bozuk satırları atlar. */
fun parseCollocations(text: String): List<Collocation> = text.lines()
    .mapNotNull { line ->
        val pattern = line.substringBefore(':', "").trim()
        val words = line.substringAfter(':', "")
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (pattern.isBlank() || words.isEmpty()) null else Collocation(pattern, words)
    }

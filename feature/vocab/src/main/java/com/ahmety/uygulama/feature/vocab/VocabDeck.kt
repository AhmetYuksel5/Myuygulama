package com.ahmety.uygulama.feature.vocab

import android.graphics.Bitmap
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezEmptyState
import com.ahmety.uygulama.core.designsystem.MerkezGlyphs
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.WordCard
import com.ahmety.uygulama.core.designsystem.merkezColors
import com.ahmety.uygulama.core.designsystem.rememberReducedMotion
import com.ahmety.uygulama.core.model.VocabWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Dört kararın yönü; kaydırma ve alttaki düğmeler aynı yolu kullanıyor. */
internal enum class SwipeDirection { Up, Down, Left, Right }

/**
 * Kart destesi: kart, altında ilerleme ve sabit karar çubuğu.
 *
 * Karar çubuğu kaydırmanın görünür eşi. Dört yönün ne anlama geldiği
 * eskiden yalnız kaydırırken beliriyordu; ilk kez açan biri kartı
 * nereye atacağını tahmin etmek zorundaydı.
 */
@Composable
internal fun VocabDeck(
    state: VocabUiState,
    thresholdDp: Int,
    fontScale: Int,
    aiReady: Boolean,
    enrichingWord: String?,
    imagingWord: String?,
    imageTurn: Int,
    viewModel: VocabViewModel,
    onMenu: (VocabWord) -> Unit,
    onAdd: () -> Unit,
    onOpenAiKeys: () -> Unit,
    onRevealedChange: (Boolean) -> Unit = {},
) {
    val top = state.deck.firstOrNull()
    if (top == null) {
        EmptyDeck(
            state = state,
            onMode = viewModel::setMode,
            onAdd = onAdd,
            onShowBothPens = { viewModel.setPen(VocabPen.BOTH) },
            onResetFilter = viewModel::resetFilter,
        )
        return
    }
    val density = LocalDensity.current
    // Karar sayacı anahtarda: aynı kelime yeniden üste gelse bile kart
    // sıfırdan kuruluyor.
    val key = "${top.word}#${state.turn}"
    // Alttaki düğmeye basınca kart da aynı yöne uçuyor; komut karta bu
    // durumla gidiyor, karar kartın kendi uçuşu bitince veriliyor.
    var command by remember(key) { mutableStateOf<SwipeDirection?>(null) }
    // Kart açıkken sayaç gizli ve karar çubuğu yalnız simge: açık yüzün
    // okunacak alanı altta ve üstteki şeritler yüzünden çok daralıyordu.
    var open by remember(key) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
        ) {
            if (state.deck.size > 1) BackSlab()
            SwipeableCard(
                key = key,
                word = top,
                image = wordImage(top.word, imageTurn, viewModel::imageOf),
                imaging = imagingWord == top.word,
                onGenerateImage = if (aiReady) {
                    {
                        viewModel.forgetImage(top)
                        viewModel.generateImage(top)
                    }
                } else {
                    null
                },
                threshold = with(density) { thresholdDp.dp.toPx() },
                fontScale = fontScale,
                enriching = enrichingWord == top.word,
                onEnrich = if (aiReady) ({ viewModel.enrich(top) }) else null,
                onAsk = if (aiReady) ({ viewModel.openQuestion(top) }) else null,
                onMoreExamples = if (aiReady) ({ viewModel.addMoreExamples(top) }) else null,
                onOpenAiKeys = onOpenAiKeys,
                command = command,
                onDecide = { direction, revealed ->
                    when (direction) {
                        SwipeDirection.Up -> viewModel.markKnown(top, revealed)
                        SwipeDirection.Down -> viewModel.markIgnored(top, revealed)
                        SwipeDirection.Left -> viewModel.markLearning(top, revealed)
                        SwipeDirection.Right -> viewModel.skip(top, revealed)
                    }
                },
                onLongPress = { onMenu(top) },
                onRevealedChange = {
                    open = it
                    onRevealedChange(it)
                },
            )
        }
        if (state.progressTotal > 0 && !open) {
            val current = (state.progressDone + 1).coerceAtMost(state.progressTotal)
            Text(
                text = "$current/${state.progressTotal}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = MerkezSpacing.xxs),
            )
        }
        DecisionBar(
            enabled = command == null,
            compact = open,
            onDecide = { command = it },
        )
    }
}

/**
 * Arkadaki kartın yerini tutan düz levha. Eskiden ikinci bir WordCard
 * çiziliyordu: sıradaki kelime öndekinin kenarından okunuyordu ve her
 * karede iki kart birden kuruluyordu. Deste olduğunu bir levha da söylüyor.
 */
@Composable
private fun BackSlab() {
    val shift = with(LocalDensity.current) { MerkezSpacing.xs.toPx() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = 0.95f
                scaleY = 0.95f
                translationY = shift
            }
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large),
    )
}

/**
 * Kartın altındaki dört karar düğmesi; soldan sağa kaydırma yönleriyle
 * aynı sırada. Tek dolu düğme 'Öğrendim': destenin asıl hedefi o.
 */
@Composable
private fun DecisionBar(enabled: Boolean, compact: Boolean, onDecide: (SwipeDirection) -> Unit) {
    val decision = MaterialTheme.merkezColors
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MerkezSpacing.sm, vertical = if (compact) MerkezSpacing.xxs else MerkezSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        ) {
            val buttonModifier = Modifier
                .weight(1f)
                .height(if (compact) 40.dp else MerkezSizes.rowOneLine)
            FilledTonalButton(
                onClick = { onDecide(SwipeDirection.Left) },
                enabled = enabled,
                modifier = buttonModifier,
                contentPadding = DecisionPadding,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = decision.decisionStudied.copy(alpha = 0.14f),
                    contentColor = decision.decisionStudied,
                ),
            ) { DecisionLabel(MerkezIcons.ArrowLeft, "Çalıştım", compact) }
            TextButton(
                onClick = { onDecide(SwipeDirection.Down) },
                enabled = enabled,
                modifier = buttonModifier,
                contentPadding = DecisionPadding,
                colors = ButtonDefaults.textButtonColors(contentColor = decision.decisionIgnored),
            ) { DecisionLabel(MerkezIcons.ArrowDown, "Önemsiz", compact) }
            Button(
                onClick = { onDecide(SwipeDirection.Up) },
                enabled = enabled,
                modifier = buttonModifier,
                contentPadding = DecisionPadding,
                colors = ButtonDefaults.buttonColors(
                    containerColor = decision.decisionLearned,
                    contentColor = decision.onFill,
                ),
            ) { DecisionLabel(MerkezIcons.ArrowUp, "Öğrendim", compact) }
            TextButton(
                onClick = { onDecide(SwipeDirection.Right) },
                enabled = enabled,
                modifier = buttonModifier,
                contentPadding = DecisionPadding,
                colors = ButtonDefaults.textButtonColors(contentColor = decision.decisionLater),
            ) { DecisionLabel(MerkezIcons.ArrowRight, "Sonra", compact) }
        }
    }
}

private val DecisionPadding = PaddingValues(horizontal = MerkezSpacing.xxs)

/** Simge üstte, ad altta: dört düğme dar ekrana yan yana sığsın. */
@Composable
private fun DecisionLabel(icon: ImageVector, label: String, compact: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = if (compact) label else null, modifier = Modifier.size(MerkezSizes.iconSmall))
        if (!compact) Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/**
 * Destenin boş hâli. Her kipte boşluğun sebebi ve tek bir sonraki adım
 * var; "burada kelime yok" deyip bırakmak kullanıcıyı ne yapacağını
 * bilmeden ortada bırakıyordu.
 */
@Composable
private fun EmptyDeck(
    state: VocabUiState,
    onMode: (VocabMode) -> Unit,
    onAdd: () -> Unit,
    onShowBothPens: () -> Unit,
    onResetFilter: () -> Unit,
) {
    val modifier = Modifier.padding(horizontal = MerkezSpacing.gutter)
    // Tür süzgeci açıkken "hiç kelime yok" demek yanıltıcı: kelime var,
    // süzgeç saklıyor. Önce onu söylüyoruz.
    hiddenByPen(state)?.let { other ->
        MerkezEmptyState(
            title = "Bu türde kelime yok",
            description = "$other kelime öbür türde.",
            glyph = { MerkezGlyphs.NoResults() },
            actionLabel = "Süzgeci kaldır",
            onAction = onShowBothPens,
            modifier = modifier,
        )
        return
    }
    when (state.mode) {
        VocabMode.TODAY -> MerkezEmptyState(
            title = "Bugünlük tekrar bitti",
            description = when {
                state.newCount > 0 ->
                    "Bugünkü yeni kelime hedefi tamam; Yeni'de ${state.newCount} kelime bekliyor."
                state.nextDueInDays != null -> "Sıradaki tekrar ${state.nextDueInDays} gün sonra."
                else -> "Kitapta ya da makalede bir kelimeye dokunup işaretle."
            },
            glyph = { MerkezGlyphs.Done() },
            actionLabel = if (state.newCount > 0) "Yeni kelimelere geç" else "Kelime ekle",
            onAction = if (state.newCount > 0) ({ onMode(VocabMode.NEW) }) else onAdd,
            modifier = modifier,
        )
        VocabMode.ALL -> when {
            !state.filter.isDefault -> MerkezEmptyState(
                title = "Bu süzgeçte kelime yok",
                description = "Süzgeci kaldırınca bütün kelimeler görünür.",
                glyph = { MerkezGlyphs.NoResults() },
                actionLabel = "Süzgeci kaldır",
                onAction = onResetFilter,
                modifier = modifier,
            )
            state.totalCount > 0 -> MerkezEmptyState(
                title = "Çalışılacak kelime kalmadı",
                description = "Hepsi öğrenildi ya da önemsiz sayıldı.",
                glyph = { MerkezGlyphs.Done() },
                actionLabel = "Öğrendiklerimi gör",
                onAction = { onMode(VocabMode.KNOWN) },
                modifier = modifier,
            )
            else -> MerkezEmptyState(
                title = "Henüz kelime yok",
                description = "Kitapta ya da makalede bir kelimeye dokunup işaretle.",
                glyph = { MerkezGlyphs.CardStack() },
                actionLabel = "Kelime ekle",
                onAction = onAdd,
                modifier = modifier,
            )
        }
        VocabMode.NEW -> MerkezEmptyState(
            title = "Yeni kelime kalmadı",
            description = "Her kelimeye en az bir kez karar verdin.",
            glyph = { MerkezGlyphs.Done() },
            actionLabel = "Kelime ekle",
            onAction = onAdd,
            modifier = modifier,
        )
        VocabMode.KNOWN -> MerkezEmptyState(
            title = "Öğrendiğin kelime yok",
            description = "Öğrendim'e basınca buraya gelir.",
            glyph = { MerkezGlyphs.CardStack() },
            actionLabel = "Desteye dön",
            onAction = { onMode(VocabMode.ALL) },
            modifier = modifier,
        )
        VocabMode.IGNORED -> MerkezEmptyState(
            title = "Önemsiz kelime yok",
            description = "Önemsiz'e basınca buraya gelir.",
            glyph = { MerkezGlyphs.CardStack() },
            actionLabel = "Desteye dön",
            onAction = { onMode(VocabMode.ALL) },
            modifier = modifier,
        )
    }
}

/**
 * Boşluğun sebebi Tür süzgeciyse öbür türdeki kelime sayısı; değilse null.
 * Liste de aynı kuralı kullanıyor.
 */
internal fun hiddenByPen(state: VocabUiState): Int? = when (state.filter.pen) {
    VocabPen.RED -> state.blueCount.takeIf { state.redCount == 0 && it > 0 }
    VocabPen.BLUE -> state.redCount.takeIf { state.blueCount == 0 && it > 0 }
    VocabPen.BOTH -> null
}

/**
 * Sürüklenebilir kart. Yukarı = öğrendim, sol = çalıştım, sağ = sonra,
 * aşağı = önemsiz. Eşik ayardan geliyor. Uzun basınca kelime menüsü açılıyor.
 * [command] alttaki düğmelerden gelir; kart aynı uçuşu oynatır.
 */
@Composable
private fun SwipeableCard(
    key: String,
    word: VocabWord,
    threshold: Float,
    fontScale: Int,
    image: ImageBitmap?,
    imaging: Boolean,
    onGenerateImage: (() -> Unit)?,
    enriching: Boolean,
    onEnrich: (() -> Unit)?,
    onAsk: (() -> Unit)?,
    onMoreExamples: (() -> Unit)?,
    onOpenAiKeys: () -> Unit,
    command: SwipeDirection?,
    onDecide: (SwipeDirection, revealed: Boolean) -> Unit,
    onLongPress: () -> Unit,
    onRevealedChange: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    // Uçuş mesafesi dp'den: piksel sabitiyle yoğun ekranlı telefonda kart
    // ekranın içinde duruyordu.
    val flyX = with(density) { 720.dp.toPx() }
    val flyY = with(density) { 960.dp.toPx() }
    // Dönüş açısı da yoğunluktan bağımsız: aynı sürükleme her telefonda
    // aynı eğimi versin.
    val tiltUnit = with(density) { 15.dp.toPx() }

    // Anlamı açtıysan hatırlayamadın demektir; karar bunu da taşıyor,
    // program kademeyi ilerletmiyor.
    var revealed by remember(key) { mutableStateOf(false) }
    val latestReveal by rememberUpdatedState(onRevealedChange)
    LaunchedEffect(revealed) { latestReveal(revealed) }
    // Deste boşalıp kart ekrandan kalkınca üstteki seçiciler geri gelsin.
    DisposableEffect(Unit) { onDispose { latestReveal(false) } }
    var offsetX by remember(key) { mutableFloatStateOf(0f) }
    var offsetY by remember(key) { mutableFloatStateOf(0f) }
    var dismissed by remember(key) { mutableStateOf(false) }
    // Parmak kartın üstündeyken kart parmağı birebir izliyor; bırakınca yay
    // ile dönüyor. Sabit süreli dönüş parmağın arkasından geride kalıyordu.
    var dragging by remember(key) { mutableStateOf(false) }
    var flyToX by remember(key) { mutableFloatStateOf(0f) }
    var flyToY by remember(key) { mutableFloatStateOf(0f) }
    var decided by remember(key) { mutableStateOf<SwipeDirection?>(null) }
    // Yeni kartın arkası baştan okunsun: konum hem karta hem de kartın açık
    // olmasına bağlı. Bağlı olmasaydı sıradaki kart, bir öncekinin bıraktığı
    // yerden — metnin ortasından — açılıyordu.
    val scrollState = rememberSaveable(key, revealed, saver = ScrollState.Saver) {
        ScrollState(0)
    }
    // Bu parmak hareketinde metin kaydırıldı mı. Kaydırıldıysa artan dikey
    // hareket karta geçmiyor.
    var scrolled by remember(key) { mutableStateOf(false) }

    fun fly(direction: SwipeDirection) {
        if (dismissed) return
        when (direction) {
            SwipeDirection.Up -> flyToY = -flyY
            SwipeDirection.Down -> flyToY = flyY
            SwipeDirection.Left -> flyToX = -flyX
            SwipeDirection.Right -> flyToX = flyX
        }
        decided = direction
        dismissed = true
    }

    /** Dikey fırlatma kararını uygular; hem jestten hem kaydırma artığından çağrılıyor. */
    fun decideVertical() {
        when {
            offsetY < -threshold -> fly(SwipeDirection.Up)
            offsetY > threshold -> fly(SwipeDirection.Down)
            else -> offsetY = 0f
        }
    }

    LaunchedEffect(command) {
        command?.let(::fly)
    }

    /**
     * Kart açıkken içerik kaydırılabiliyor; ama "öğrendim" ve "önemsiz"
     * jestleri de dikey. Kaydırmanın **tüketemediği** dikey hareketi buradan
     * alıyoruz: metin sonuna gelindiğinde ya da zaten sığıyorsa kart hareket
     * ediyor. Böylece iki davranış da kayboluyor değil, sırayla çalışıyor.
     */
    val verticalGestures = remember(key, threshold) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (dismissed) return Offset.Zero
                // Kart yalnız parmak ekrandayken hareket ediyor. Parmağı
                // kaldırdıktan sonraki atalet metnin sonuna çarpınca artığı
                // karta veriliyordu: kart yukarı kayıp orada kalıyor, sonraki
                // hareket de onu "öğrendim" sayıyordu.
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                // Bu harekette metin kaydırıldıysa artığı karta vermiyoruz.
                // Uzun bir kartı okuyup sonuna gelince parmağını kaldırmak
                // "yukarı fırlattım" sayılıyor ve kelime öğrenildiye
                // gidiyordu.
                if (consumed.y != 0f) {
                    scrolled = true
                    return Offset.Zero
                }
                if (scrolled || available.y == 0f) return Offset.Zero
                dragging = true
                offsetY += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                dragging = false
                if (!dismissed) {
                    if (scrolled) {
                        // Kaydırma hareketiydi: kart yerine dönsün.
                        offsetY = 0f
                    } else if (offsetY != 0f) {
                        decideVertical()
                    }
                }
                // Bir sonraki hareket temiz başlasın.
                scrolled = false
                return Velocity.Zero
            }

            /** Atalet bittiğinde kart mutlaka yerinde olsun. */
            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                dragging = false
                if (!dismissed) offsetY = 0f
                scrolled = false
                return Velocity.Zero
            }
        }
    }

    val spec: AnimationSpec<Float> = when {
        reduced -> snap()
        dismissed -> tween(durationMillis = 200)
        dragging -> snap()
        else -> spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
    }
    val animatedX by animateFloatAsState(
        targetValue = if (dismissed) flyToX else offsetX,
        animationSpec = spec,
        label = "cardOffsetX",
    )
    val animatedY by animateFloatAsState(
        targetValue = if (dismissed) flyToY else offsetY,
        animationSpec = spec,
        label = "cardOffsetY",
    )

    // Kararı animasyonun bitiş dinleyicisine bağlamak yanlıştı: aşağı
    // fırlatmada yatay hedef 0 kaldığı için o animasyon hiç başlamıyor ve
    // karar hiç uygulanmıyordu. Yönden bağımsız olarak burada uyguluyoruz.
    LaunchedEffect(dismissed) {
        if (dismissed) {
            if (!reduced) delay(220)
            decided?.let { onDecide(it, revealed) }
        }
    }

    // Düğmeyle verilen kararda da etiket görünsün: kart uçarken hangi
    // kararın verildiğini söylüyor.
    val showX = if (dismissed) animatedX else offsetX
    val showY = if (dismissed) animatedY else offsetY
    val horizontalProgress = (showX / threshold).coerceIn(-1f, 1f)
    val verticalProgress = (showY / threshold).coerceIn(-1f, 1f)

    // Hangi karara doğru gidiliyor. Dört yönün ne anlama geldiği kart
    // üstünde de yazıyor; renk tek başına anlam taşımasın diye simgeli.
    val colors = MaterialTheme.merkezColors
    val vertical = abs(showY) > abs(showX)
    val label: DecisionOverlay? = when {
        vertical && verticalProgress > 0.1f ->
            DecisionOverlay("Önemsiz", MerkezIcons.ArrowDown, colors.decisionIgnored)
        vertical && verticalProgress < -0.1f ->
            DecisionOverlay("Öğrendim", MerkezIcons.ArrowUp, colors.decisionLearned)
        !vertical && horizontalProgress < -0.1f ->
            DecisionOverlay("Çalıştım", MerkezIcons.ArrowLeft, colors.decisionStudied)
        !vertical && horizontalProgress > 0.1f ->
            DecisionOverlay("Sonra", MerkezIcons.ArrowRight, colors.decisionLater)
        else -> null
    }
    val strength = if (vertical) abs(verticalProgress) else abs(horizontalProgress)

    // Eşiği geçince tek bir titreşim: parmağını kaldırırsan kararın
    // verileceğini ekrana bakmadan da bildiriyor. Geri dönünce yeniden
    // kuruluyor, yoksa eşiğin etrafında oynarken sürekli titriyordu.
    val haptic = LocalHapticFeedback.current
    var crossed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(strength >= 1f) {
        if (strength >= 1f && !crossed && !dismissed) {
            crossed = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (strength < 0.9f) {
            crossed = false
        }
    }
    val tint = label?.color?.copy(alpha = strength * 0.26f) ?: Color.Transparent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = animatedX
                translationY = animatedY
                rotationZ = animatedX / tiltUnit
            }
            .nestedScroll(verticalGestures)
            .pointerInput(key) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    // Metin kaydırıcısı parmağı kapınca "bitti" değil "iptal"
                    // geliyor; yatay artık sıfırlanmazsa kart eğik kalıyor ve
                    // sonraki her hareket yatay sanılıyor.
                    onDragCancel = {
                        dragging = false
                        offsetX = 0f
                    },
                    onDragEnd = {
                        dragging = false
                        when {
                            offsetX < -threshold -> fly(SwipeDirection.Left)
                            offsetX > threshold -> fly(SwipeDirection.Right)
                            else -> offsetX = 0f
                        }
                    },
                    onDrag = { change, dragAmount ->
                        // Dikeyi tüketmiyoruz: kart açıkken metnin kaydırılması
                        // ve "öğrendim/önemsiz" jestleri o katmandan geçiyor.
                        if (abs(dragAmount.x) > abs(dragAmount.y) || offsetX != 0f) {
                            change.consume()
                            offsetX += dragAmount.x
                        }
                    },
                )
            },
    ) {
        WordCard(
            word = word,
            tint = tint,
            // Etiketi kartın kendisi değil biz çiziyoruz: simgeli ve cümle
            // düzeninde olsun diye.
            decision = null,
            fontScale = fontScale,
            image = image,
            imaging = imaging,
            onGenerateImage = onGenerateImage,
            enriching = enriching,
            onEnrich = onEnrich,
            onAsk = onAsk,
            onMoreExamples = onMoreExamples,
            revealed = revealed,
            onToggleReveal = {
                revealed = !revealed
                // Kartın arkasına bakmak zaten "anlamını görmek istiyorum"
                // demek; ayrıca bir düğmeye basmak gereksiz.
                val empty = word.meaning.isBlank() && word.definition.isBlank()
                if (revealed && empty && !enriching) onEnrich?.invoke()
            },
            onLongPress = onLongPress,
            // Kapalı yüzde de kaydırıcı duruyor. Dikey jestler yalnız
            // kaydırılabilir bir katmandan geçtiği için, kaydırıcı yokken
            // "öğrendim" ve "önemsiz" hiç çalışmıyordu.
            scrollState = scrollState,
            onOpenAiSettings = onOpenAiKeys,
        )
        label?.let { overlay ->
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer { alpha = (strength * 1.8f).coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                Icon(overlay.icon, contentDescription = null, tint = overlay.color)
                Text(overlay.label, style = MaterialTheme.typography.headlineSmall, color = overlay.color)
            }
        }
    }
}

private data class DecisionOverlay(val label: String, val icon: ImageVector, val color: Color)

/**
 * Kartın görselini dosyadan okur.
 *
 * Okuma arka planda: dosya erişimi bileşim sırasında yapılırsa kaydırma
 * takılıyor. [turn] değişince yeniden okunuyor — görsel veritabanında
 * durmadığı için akış kendiliğinden tetiklenmiyor.
 */
@Composable
internal fun wordImage(
    word: String,
    turn: Int,
    load: (String) -> Bitmap?,
): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, word, turn) {
        value = withContext(Dispatchers.IO) { load(word)?.asImageBitmap() }
    }
    return state.value
}

package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.ahmety.uygulama.core.model.HighlightColor
import kotlinx.coroutines.delay

/**
 * Okuma metninde kelime seçme düzeneği.
 *
 * Kitap okuyucusu için yazılmıştı; Pocket'taki makalelerde de aynısı
 * gerekiyor — orada bir kelimeye dokununca paragrafın tamamı alıntılanıyordu
 * ve iki ekran birbirine hiç benzemiyordu. Kural tek yerde dursun diye
 * ortak modüle taşındı.
 */

/** Renklerin ekrandaki karşılığı. */
@Composable
fun highlightPaint(color: HighlightColor): Color = MerkezHighlight.dot(color)

/** Renk kutusunun beklettiği seçim: seçilen metin ve geçtiği cümle. */
data class PendingHighlight(val word: String, val sentence: String)

/**
 * Renk kutusunda gösterilen kısa anlam.
 *
 * Bilmediğini sandığın kelimenin çoğu zaman bildiğin bir kelime çıkması
 * için var: işaretlemeden önce bir satırlık karşılığı görüyorsun.
 */
data class WordGloss(
    val text: String = "",
    val busy: Boolean = false,
    val error: String = "",
)

/**
 * Çift dokunuştan sonra üçüncü dokunuşu bekleme süresi.
 *
 * Üçüncü dokunuş artık parmağın indiği anda yakalanıyor (Compose'un kendi
 * çift dokunuş penceresini beklemeden); bu süre yalnız kelime kutusunun
 * ne kadar bekleyeceği. Eskiden üçüncü dokunuş ~120 ms içinde kalkmazsa
 * cümle yerine kelime açılıyordu.
 */
private const val TRIPLE_TAP_WINDOW_MS = 420L

/**
 * Paragrafı çizer; seçim ekranın ortak [ReadingSelectionState]'inde durur.
 *
 * Seçim eskiden her paragrafın kendi içindeydi: parmak alttaki paragrafa
 * geçince seçim başladığı paragrafın sonuna yapışıyordu ("paragraf
 * paragraf sıçrıyor") ve iki paragraflık bir yer hiç seçilemiyordu. Artık
 * uzun basış hangi paragrafta başlarsa başlasın parmağın altındaki
 * paragraf bulunuyor; her paragraf seçimin kendine düşen kısmını boyuyor.
 */
@Composable
fun HighlightableParagraph(
    index: Int,
    selection: ReadingSelectionState,
    colors: Map<String, HighlightColor>,
    textColor: Color,
    fontSizeSp: Int,
    /** Yeri kayıtlı işaretlerin bu bölümdeki yerleri ([placesInChapter]). */
    places: Map<String, List<DocRange>> = emptyMap(),
    /** Kendi rengi olan yerler ([placeColorsInChapter]); aynı metin iki yerde iki renkte. */
    placeColors: Map<String, Map<DocRange, HighlightColor>> = emptyMap(),
    onZoneTap: (Float) -> Unit = {},
    onSelection: (text: String, context: String) -> Unit,
    onPreview: (String?) -> Unit,
    /**
     * Metnin kendi görünüşü (PDF'teki kalın, eğik, renkli yerler); konumlar
     * paragrafın metninde. Yalnız bindiriliyor: metin ve konumlar aynı kalıyor.
     */
    spanStyles: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
    /** Yazı boyunun katı (başlık büyük); okuyucunun seçtiği boya göre. */
    sizeScale: Float = 1f,
    /** Paragraf baştan sona kalın (başlık). */
    strong: Boolean = false,
) {
    // Altyazıdan gelen `<i>` etiketleri ekranın durumunda bir kez
    // ayıklanıyor; konumlar hep etiketsiz metinde.
    val italic = selection.items.getOrNull(index) ?: return
    val paragraph = italic.text
    val slot = remember(selection, index) { ParagraphSlot() }
    var layout by remember(paragraph) { mutableStateOf<TextLayoutResult?>(null) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    DisposableEffect(selection, index) {
        selection.slots[index] = slot
        onDispose { if (selection.slots[index] === slot) selection.slots.remove(index) }
    }

    val marks = selection.marks(colors, places, placeColors).getOrNull(index).orEmpty()
    // Tutamak sürüklemesi listenin katmanında ([selectionHandles]); önizlemeyi
    // oradan da güncelleyebilsin diye.
    SideEffect { selection.onPreview = onPreview }
    // Uzun basış algılayıcısı yalnız seçim ve sıra değişince yeniden
    // kuruluyor; işaretleri doğrudan yakalasaydı sonradan eklenen ya da
    // silinen işaretleri hiç görmezdi (öbek içindeki kelimeye uzun basınca
    // öbek değil kelime açılıyordu).
    val currentMarks by rememberUpdatedState(marks)
    // Geri çağrılar da aynı sebeple hep son hâliyle: algılayıcı ilk
    // kurulduğundaki geri çağrıyı tutsaydı ekranın eski durumunu görürdü.
    val selectionNow by rememberUpdatedState(onSelection)
    val zoneTapNow by rememberUpdatedState(onZoneTap)
    val previewNow by rememberUpdatedState(onPreview)
    val shown = selection.range
    val part = shown?.paintIn(index, paragraph)

    fun publish() = previewNow(selection.text().takeIf { it.isNotBlank() })

    fun confirm() {
        val text = selection.text()
        val context = selection.context()
        selection.lastPlace = selection.range
        selection.clear()
        previewNow(null)
        if (text.isNotBlank()) selectionNow(text, context)
    }

    fun openMark(mark: MarkSpan<HighlightColor>) {
        selection.clear()
        previewNow(null)
        // Kayıttaki yer: kaldırırken ve kutudaki rengi bulurken kayıtla
        // birebir eşleşsin (metin kaymışsa boyanan yer ondan farklı olabilir).
        selection.lastPlace = mark.anchor ?: mark.whole
        val (joined, s, e) = docTextWithin(selection.texts, mark.whole)
        selectionNow(docText(selection.texts, mark.whole), contextAround(joined, s, e))
    }

    LaunchedEffect(selection.pending) {
        val waiting = selection.pending ?: return@LaunchedEffect
        if (waiting.start.para != index) return@LaunchedEffect
        delay(TRIPLE_TAP_WINDOW_MS)
        if (selection.pending == waiting) {
            selection.pending = null
            confirm()
        }
    }

    val haptic = LocalHapticFeedback.current
    val selectionTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
    val handleColor = MaterialTheme.colorScheme.primary
    val onDarkPage = textColor.luminance() > 0.5f

    val painted: AnnotatedString = remember(paragraph, marks, part, selectionTint, onDarkPage, spanStyles) {
        buildAnnotatedString {
            append(paragraph)
            italic.spans.forEach { span ->
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), span.first, span.last + 1)
            }
            // Metnin kendi görünüşü işaretlerin altında: işaretin zemini üstte kalsın.
            spanStyles.forEach { range ->
                val start = range.start.coerceIn(0, paragraph.length)
                val end = range.end.coerceIn(start, paragraph.length)
                if (end > start) addStyle(range.item, start, end)
            }
            // Uzun işaret altta, kısa olan üstte: dokununca açılan da o.
            marks.forEach { mark ->
                addStyle(
                    SpanStyle(background = paintOf(mark.value, onDarkPage)),
                    mark.range.first,
                    mark.range.last + 1,
                )
            }
            part?.let { addStyle(SpanStyle(background = selectionTint), it.first, it.last + 1) }
        }
    }

    // Bu paragraf tutamaklardan birini taşıyor mu.
    val holdsStart = selection.handles && shown != null && shown.start.para == index
    val holdsEnd = selection.handles && shown != null && shown.end.para == index

    // Yön ekrandan değil paragrafın kendisinden: Arapça makale ve PDF soldan
    // sağa diziliyordu. Harfsiz satır ("* * *") çevresindekilerin yönünde.
    val direction = remember(paragraph) {
        when {
            isMostlyRightToLeft(paragraph) -> TextDirection.Rtl
            paragraph.any { it.isLetter() } -> TextDirection.Ltr
            else -> TextDirection.Unspecified
        }
    }

    fun offsetAt(position: Offset): Int? = layout?.getOffsetForPosition(position)

    /** Parmağın gösterdiği yer, hangi paragrafta olursa olsun. */
    fun locate(local: Offset): DocPos? {
        val own = coords ?: return null
        if (!own.isAttached) return null
        return selection.locate(own.localToRoot(local))
    }

    // Tutamak paragrafın altına taşıyor; taşan kısım alttaki paragrafın
    // altında kalmasın diye tutamak taşıyan paragraf üstte çiziliyor.
    Column(modifier = Modifier.fillMaxWidth().zIndex(if (holdsStart || holdsEnd) 1f else 0f)) {
        Text(
            text = painted,
            color = textColor,
            style = readingStyle(fontSizeSp, sizeScale, strong, direction),
            onTextLayout = {
                layout = it
                slot.layout = it
            },
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned {
                    coords = it
                    slot.coords = it
                }
                .pointerInput(selection, index, colors, paragraph) {
                    detectTapGestures(
                        onLongPress = {},
                        onDoubleTap = { position ->
                            if (selection.handles) {
                                selection.clear()
                                previewNow(null)
                            }
                            val offset = offsetAt(position) ?: return@detectTapGestures
                            val tapped = wordRangeAt(paragraph, offset) ?: return@detectTapGestures
                            // "gave up" tek parça seçiliyor. Yalnız kelimeyi isteyen uzun basıyor.
                            val word = phrasalRangeAt(paragraph, tapped) ?: tapped
                            // Bekleme süresince kelime boyalı: dokunuşun
                            // yakalandığı görünsün.
                            selection.select(DocPos(index, word.first), DocPos(index, word.last + 1))
                            selection.pending = selection.words
                            publish()
                        },
                        onTap = { position ->
                            val offset = offsetAt(position) ?: return@detectTapGestures
                            if (selection.handles) {
                                // Seçimin üstüne dokunmak kutuyu açar, başka
                                // yere dokunmak seçimi bırakır.
                                val mine = selection.range?.paintIn(index, paragraph)
                                if (mine != null && offset in mine.first..mine.last + 1) {
                                    confirm()
                                } else {
                                    selection.clear()
                                    previewNow(null)
                                }
                                return@detectTapGestures
                            }
                            if (selection.pending != null) return@detectTapGestures
                            // İşaretli yere tek dokunuş işareti açar: rengi
                            // değişir ya da kaldırılır. Harfin kendisine
                            // bakılıyor ([markAtTap]); yan yana iki işarette
                            // dokunulan açılıyor, satır sonundaki boşluk
                            // çubukları açıp kapatıyor.
                            // Algılayıcı yalnız anahtarları değişince yeniden
                            // kuruluyor; renk haritası aynı kalıp yalnız yerler
                            // değişince (iki yerden biri kaldırıldı) eski
                            // işaretler görülüyor, kaldırılan yer açılıyordu.
                            val chars = layout?.let { charsUnder(it, position, TAP_SLOP.toPx()) }.orEmpty()
                            val mark = markAtTap(currentMarks, chars)
                            if (mark != null) openMark(mark) else zoneTapNow(position.x / size.width.toFloat())
                        },
                    )
                }
                .pointerInput(selection, index, paragraph) {
                    var startOffset = 0
                    var startChars = emptyList<Int>()
                    var moved = false
                    detectDragGesturesAfterLongPress(
                        onDragStart = { position ->
                            if (selection.draggingHandle != null) return@detectDragGesturesAfterLongPress
                            val result = layout ?: return@detectDragGesturesAfterLongPress
                            val offset = result.getOffsetForPosition(position)
                            // Tırnağa ya da paranteze uzun basmak da en yakın
                            // kelimeyi seçsin; eskiden hiçbir şey olmuyordu.
                            val word = wordNear(paragraph, offset, preferNext = true)
                                ?: return@detectDragGesturesAfterLongPress
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selection.pending = null
                            selection.handles = false
                            startOffset = offset
                            startChars = charsUnder(result, position, TAP_SLOP.toPx())
                            moved = false
                            val anchor = DocRange(DocPos(index, word.first), DocPos(index, word.last + 1))
                            selection.anchor = anchor
                            selection.dragLine = index to result.getLineForOffset(word.first)
                            selection.select(anchor.start, anchor.end)
                            publish()
                        },
                        onDrag = { change, _ ->
                            val anchor = selection.anchor ?: return@detectDragGesturesAfterLongPress
                            val pos = locate(change.position) ?: return@detectDragGesturesAfterLongPress
                            val text = selection.texts.getOrNull(pos.para) ?: return@detectDragGesturesAfterLongPress
                            // Boşluğa denk gelince: ileri giderken önceki,
                            // geri giderken sonraki kelimeye tutunuyor.
                            val word = wordNear(text, pos.offset, preferNext = pos < anchor.start)
                                ?: return@detectDragGesturesAfterLongPress
                            val from = DocPos(pos.para, word.first)
                            val to = DocPos(pos.para, word.last + 1)
                            val before = selection.words
                            selection.select(minOf(anchor.start, from), maxOf(anchor.end, to))
                            if (selection.words != before) {
                                moved = true
                                publish()
                            }
                        },
                        onDragEnd = {
                            val anchor = selection.anchor ?: return@detectDragGesturesAfterLongPress
                            selection.anchor = null
                            selection.dragLine = null
                            val words = selection.words
                            when {
                                words == null -> {
                                    selection.clear()
                                    previewNow(null)
                                }
                                words == anchor -> {
                                    // Tek kelimeye uzun basıp bırakmak: işaretli
                                    // bir yerdeyse o işaret açılsın (rengi
                                    // değişsin, kaldırılabilsin), değilse kelime.
                                    // Tek dokunuştaki kuralla aynı harf; harf
                                    // bilinmiyorsa (boşluğa uzun basış) imleç.
                                    val mark = if (moved) {
                                        null
                                    } else {
                                        markAtTap(currentMarks, startChars) ?: markAt(currentMarks, startOffset)
                                    }
                                    if (mark != null) openMark(mark) else confirm()
                                }
                                else -> {
                                    // Birden çok kelime: seçim tutamaklarıyla
                                    // kalıyor, düzeltilip onaylanıyor.
                                    selection.handles = true
                                }
                            }
                        },
                        onDragCancel = {
                            if (selection.anchor != null) {
                                selection.clear()
                                previewNow(null)
                            }
                        },
                    )
                }
                // Üçüncü dokunuş. Zincirin en içinde: dokunuş önce buraya
                // geliyor, tüketilirse diğer algılayıcılar onu görmüyor.
                // Tutamak sürüklemesi burada değil, listenin katmanında
                // ([selectionHandles]).
                .pointerInput(selection, index, paragraph) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Çift dokunuşun ardından inen parmak üçüncü dokunuştur.
                        // Yalnız çift dokunulan paragrafta: başka paragrafa
                        // inen parmak orada bir cümle seçmesin.
                        val waiting = selection.pending
                        if (waiting == null || waiting.start.para != index || selection.handles) {
                            return@awaitEachGesture
                        }
                        down.consume()
                        selection.pending = null
                        // Cümle, çift dokunulan kelimenin cümlesi: üçüncü parmak
                        // aynı paragrafın başka bir cümlesine inince seçim oraya
                        // kaymıyor (eskiden parmağın indiği cümle seçiliyordu).
                        val bounds = sentenceAt(paragraph, waiting.start.offset)
                        if (bounds != null) {
                            selection.select(DocPos(index, bounds.first), DocPos(index, bounds.last + 1))
                        }
                        confirm()
                    }
                }
                .drawWithContent {
                    drawContent()
                    val result = layout ?: return@drawWithContent
                    val range = part ?: return@drawWithContent
                    val r = HANDLE_RADIUS.toPx()
                    SelectionHandle.entries.forEach { which ->
                        if (which == SelectionHandle.Start && !holdsStart) return@forEach
                        if (which == SelectionHandle.End && !holdsEnd) return@forEach
                        val tip = handleTip(result, range, which)
                        val center = handleCenter(result, range, which, r, size.width.toInt())
                        drawCircle(handleColor, r, center)
                        drawRect(
                            handleColor,
                            topLeft = Offset(minOf(tip.x, center.x), tip.y),
                            size = Size(kotlin.math.abs(center.x - tip.x).coerceAtLeast(1f), r),
                        )
                    }
                },
            // Tutamağa yer açılmıyor: eskiden tutamak taşıyan paragrafa alt
            // boşluk veriliyor, tutamak başka paragrafa geçince boşluk yer
            // değiştiriyor ve metin parmağın altında kayıyordu. Tutamak artık
            // alttakinin üstüne taşıyor, dokunuşu listenin katmanı yakalıyor.
        )

        // Seçimi açan düğme, seçimin bittiği paragrafta.
        val result = layout
        if (holdsEnd && selection.draggingHandle == null && result != null && part != null) {
            val gap = with(LocalDensity.current) { MerkezSpacing.sm.roundToPx() }
            val below = with(LocalDensity.current) { (HANDLE_RADIUS * 2).roundToPx() }
            val startTip = handleTip(result, part, SelectionHandle.Start)
            val endTip = handleTip(result, part, SelectionHandle.End)
            val firstLine = result.getLineForOffset(part.first)
            val lastLine = result.getLineForOffset(part.last)
            Popup(
                popupPositionProvider = SelectionToolbarPosition(
                    top = result.getLineTop(firstLine).toInt(),
                    bottom = result.getLineBottom(lastLine).toInt() + below,
                    centerX = if (firstLine == lastLine) {
                        ((startTip.x + endTip.x) / 2f).toInt()
                    } else {
                        endTip.x.toInt()
                    },
                    gap = gap,
                ),
                properties = PopupProperties(focusable = false),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 3.dp,
                ) {
                    MerkezTextButton(
                        onClick = { confirm() },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ),
                    ) {
                        Text("İşaretle")
                    }
                }
            }
        }
    }
}

/**
 * Parmağın altındaki ve [slop] kadar yakınındaki harfler, yakından uzağa;
 * satırın dışında (satır sonundaki boşluk, satır aralığından uzak) boş.
 *
 * Yalnız tam altındaki harf alınınca tek harflik bir işaretin ("o")
 * yanındaki boşluğa düşen parmak boşluğu buluyor, işaret açılmıyordu;
 * yakındaki harfler de sırayla veriliyor ki altındaki işaretsizse yanındaki
 * işaretli harf sayılsın ([markAtTap]). Altındaki harf işaretliyse o kazanıyor:
 * yan yana iki işarette dokunulan açılıyor.
 */
internal fun charsUnder(layout: TextLayoutResult, position: Offset, slop: Float): List<Int> {
    val length = layout.layoutInput.text.length
    if (length == 0 || layout.lineCount == 0) return emptyList()
    val line = layout.getLineForVerticalPosition(position.y)
    if (position.y < layout.getLineTop(line) - slop || position.y > layout.getLineBottom(line) + slop) return emptyList()
    val start = layout.getLineStart(line)
    val end = layout.getLineEnd(line, visibleEnd = true)
    // İmleç harfin sağ yarısında bir sonraki konumu veriyor; iki yanındaki
    // harfler de aday (dar bir boşluğun öte yanı da parmağa yakın olabilir).
    val caret = layout.getOffsetForPosition(position)
    val candidates = (caret - 2..caret + 1).filter { it in start until end && it in 0 until length }
    return nearestChars(position.x, candidates, slop) { i ->
        layout.getBoundingBox(i).let { it.left to it.right }
    }
}

/**
 * [candidates] içinden yatayda [x]'e [slop] kadar yakın olanlar, yakından
 * uzağa (eşitlerde verilen sırayla). [edges] harfin sol ve sağ kenarı.
 */
fun nearestChars(
    x: Float,
    candidates: Iterable<Int>,
    slop: Float,
    edges: (Int) -> Pair<Float, Float>,
): List<Int> =
    candidates.mapNotNull { i ->
        val (left, right) = edges(i)
        val distance = when {
            x < left -> left - x
            x > right -> x - right
            else -> 0f
        }
        if (distance <= slop) i to distance else null
    }.sortedBy { it.second }.map { it.first }

/** Harfin kutusunun dışına bu kadar taşan dokunuş da o harfe sayılıyor. */
private val TAP_SLOP = 4.dp

/** Seçimin iki ucu. */
internal enum class SelectionHandle { Start, End }

/** Tutamağın daire yarıçapı; Android'in kendi tutamağına yakın. */
private val HANDLE_RADIUS = 11.dp

/** Tutamağın dokunma alanı: daireden büyük, parmak ucu tam isabet etmiyor. */
private val HANDLE_TOUCH = 28.dp

/**
 * Parmağın gösterdiği karakter konumu, satır titremesine karşı yapışkan.
 *
 * Parmak bir satırdayken çeyrek satır öteye geçmeden komşu satıra
 * atlanmıyor. Yarım satırdı: parmak alttaki satırın tam üstündeyken bile
 * x eski satıra uygulanıyor, seçim başka bir kelimede bitiyordu.
 */
internal fun stickyOffset(layout: TextLayoutResult, position: Offset, currentLine: Int?): Pair<Int, Int> {
    var line = layout.getLineForVerticalPosition(position.y)
    if (currentLine != null && line != currentLine && currentLine < layout.lineCount &&
        kotlin.math.abs(line - currentLine) == 1
    ) {
        val top = layout.getLineTop(currentLine)
        val bottom = layout.getLineBottom(currentLine)
        val slack = (bottom - top) * 0.25f
        if (position.y > top - slack && position.y < bottom + slack) line = currentLine
    }
    val y = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
    return layout.getOffsetForPosition(Offset(position.x, y)) to line
}

/** Tutamağın sivri ucu: seçimin kenarında, satırın altında. */
private fun handleTip(layout: TextLayoutResult, range: IntRange, which: SelectionHandle): Offset {
    val index = if (which == SelectionHandle.Start) range.first else range.last
    val box = layout.getBoundingBox(index)
    // Sağdan sola yazıda (Arapça) seçimin başı karakterin sağında.
    val rtl = layout.getBidiRunDirection(index) == ResolvedTextDirection.Rtl
    val x = when (which) {
        SelectionHandle.Start -> if (rtl) box.right else box.left
        SelectionHandle.End -> if (rtl) box.left else box.right
    }
    return Offset(x, layout.getLineBottom(layout.getLineForOffset(index)))
}

/**
 * Dairenin merkezi: baş tutamak dışa (LTR'de sola), son tutamak dışa sarkar.
 *
 * Satır başındaki seçimde daire kenar boşluğuna düşüyor ve oraya gelen
 * dokunuş paragrafa hiç ulaşmıyordu: tutamak tutulamıyordu. Daire artık
 * paragrafın içine sığacak kadar içeri çekiliyor. Sağdan sola yazıda
 * yönler de dönüyor.
 */
private fun handleCenter(
    layout: TextLayoutResult,
    range: IntRange,
    which: SelectionHandle,
    radius: Float,
    width: Int,
): Offset {
    val tip = handleTip(layout, range, which)
    val index = if (which == SelectionHandle.Start) range.first else range.last
    val rtl = layout.getBidiRunDirection(index) == ResolvedTextDirection.Rtl
    val outwardLeft = (which == SelectionHandle.Start) != rtl
    val x = if (outwardLeft) tip.x - radius else tip.x + radius
    val maxX = (width - radius).coerceAtLeast(radius)
    return Offset(x.coerceIn(radius, maxX), tip.y + radius)
}

/** Tutamağın gösterdiği imleç: ucun x'i, satırın ortası. */
private fun handleCursor(layout: TextLayoutResult, range: IntRange, which: SelectionHandle): Offset {
    val index = if (which == SelectionHandle.Start) range.first else range.last
    val line = layout.getLineForOffset(index)
    val tip = handleTip(layout, range, which)
    return Offset(tip.x, (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f)
}

/** Yakalanan tutamak: hangisi, hangi paragrafta, hangi satırda ve parmakla ucun arası. */
private class HandleHit(val which: SelectionHandle, val para: Int, val line: Int, val grab: Offset)

/**
 * Ekrandaki ([root]) dokunuş hangi tutamağa denk geliyor; ikisi de yakınsa
 * en yakını. Tutamaklar paragrafların dışına taşabildiği için bütün
 * paragraflara bakılıyor, dokunulan paragrafa değil.
 */
private fun ReadingSelectionState.handleHit(root: Offset, radius: Float, reach: Float): HandleHit? {
    val shown = range ?: return null
    var best: HandleHit? = null
    var bestDistance = Float.MAX_VALUE
    SelectionHandle.entries.forEach { which ->
        val para = if (which == SelectionHandle.Start) shown.start.para else shown.end.para
        val slot = slots[para] ?: return@forEach
        val layout = slot.layout ?: return@forEach
        val coords = slot.coords?.takeIf { it.isAttached } ?: return@forEach
        val text = texts.getOrNull(para) ?: return@forEach
        val part = shown.paintIn(para, text) ?: return@forEach
        val center = coords.localToRoot(handleCenter(layout, part, which, radius, coords.size.width))
        val distance = (center - root).getDistance()
        if (distance > reach || distance >= bestDistance) return@forEach
        // Parmak tutamakta, metnin altında; ucu tuttuğu yerin üstündeki
        // satır belirliyor ki kelime görünür kalsın.
        val cursor = coords.localToRoot(handleCursor(layout, part, which))
        val line = layout.getLineForOffset(if (which == SelectionHandle.Start) part.first else part.last)
        best = HandleHit(which, para, line, cursor - root)
        bestDistance = distance
    }
    return best
}

/**
 * Seçim tutamaklarını yakalayan katman; paragrafları taşıyan listeye (ya
 * da sütuna) konuyor.
 *
 * Tutamak paragrafın altına taşıyor. Eskiden taşan kısım alttaki paragrafa
 * ya da paragraf aralığına düşüp tutulamıyordu; bunun için tutamak taşıyan
 * paragrafa alt boşluk veriliyordu ve tutamak başka paragrafa geçince
 * boşluk da yer değiştirip metni parmağın altında kaydırıyordu. Artık
 * yerleşim hiç değişmiyor: dokunuş bütün listenin üstünde, çocuklardan
 * önce ([PointerEventPass.Initial]) yakalanıyor; tutamağa denk gelirse
 * kaydırma ve paragrafın kendi algılayıcıları onu hiç görmüyor.
 */
fun Modifier.selectionHandles(selection: ReadingSelectionState): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    this
        .onGloballyPositioned { holder[0] = it }
        .pointerInput(selection) {
            val reach = HANDLE_TOUCH.toPx()
            val radius = HANDLE_RADIUS.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!selection.handles) return@awaitEachGesture
                val own = holder[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
                val hit = selection.handleHit(own.localToRoot(down.position), radius, reach)
                    ?: return@awaitEachGesture
                down.consume()
                selection.draggingHandle = hit.which
                selection.dragLine = hit.para to hit.line
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        if (!own.isAttached) continue
                        val pos = selection.locate(own.localToRoot(change.position) + hit.grab) ?: continue
                        if (selection.moveHandle(hit.which, pos)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selection.onPreview?.invoke(selection.text().takeIf { it.isNotBlank() })
                        }
                    }
                } finally {
                    selection.draggingHandle = null
                    selection.dragLine = null
                }
            }
        }
}

/**
 * "İşaretle" düğmesinin yeri: seçimin üstü, sığmazsa tutamakların altı.
 * Pencere kenarından taşmıyor.
 */
private data class SelectionToolbarPosition(
    val top: Int,
    val bottom: Int,
    val centerX: Int,
    val gap: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = (anchorBounds.left + centerX - popupContentSize.width / 2).coerceIn(0, maxX)
        val above = anchorBounds.top + top - popupContentSize.height - gap
        val y = if (above >= 0) above else anchorBounds.top + bottom + gap
        return IntOffset(x, y)
    }
}

/**
 * Sürüklerken seçilen metnin önizlemesi.
 *
 * Metnin içine değil üstüne çiziliyor: akışa girseydi paragrafı aşağı iter
 * ve okuduğun satır parmağının altından kayardı. Koyu zemin, sayfanın
 * temasından bağımsız olarak okunsun diye.
 */
@Composable
fun SelectionPreview(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 3.dp,
    ) {
        // Ortadan kısaltılıyor: seçimin nerede bittiği hep görünsün.
        Text(
            text = middleEllipsis(text),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.xs),
        )
    }
}

/**
 * Seçim kutusu: seçilen metin, kısa anlamı, kalemler, ayrıntı ve soru.
 *
 * Alt pencere, ortadaki kutu değil: okurken başparmak ekranın altında ve
 * pencere çağıranın temasını (okuma şeması) giyiyor, Gece sayfasının
 * üstünde beyaz bir kutu açılmıyor.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    request: PendingHighlight,
    current: HighlightColor?,
    onDismiss: () -> Unit,
    onPick: (HighlightColor, Boolean) -> Unit,
    onRemove: () -> Unit,
    /** Kısa anlam; verilmezse kutuda o satır hiç görünmüyor. */
    gloss: WordGloss? = null,
    /** Kelime kartının tamamını açar; verilmezse düğme çıkmıyor. */
    onDetail: (() -> Unit)? = null,
    /** Seçim hakkında serbest soru; verilmezse "Soru sor" çıkmıyor. */
    onAsk: ((String) -> Unit)? = null,
    /** Sorunun cevabı. */
    answer: WordGloss? = null,
    /** Gelmeyen anlamı yeniden ister; verilmezse düğme çıkmıyor. */
    onRetry: (() -> Unit)? = null,
) {
    // Soru alanı kapalı başlıyor: her seçimde soru sorulmuyor, kutu
    // kalabalıklaşmasın.
    var asking by remember(request.word) { mutableStateOf(false) }
    var question by remember(request.word) { mutableStateOf("") }
    // Bağlam cümlesi kutuda gösterilmiyor ama karta yine de yazılıyor:
    // gösterilmesi ekranı dolduruyordu, saklanması ise kelimenin hangi
    // cümlede görüldüğünü hatırlatan tek şey.
    val keepContext = true
    val colors = MaterialTheme.colorScheme

    MerkezSheet(onDismiss = onDismiss) {
        val close = rememberCloseSheet()
        val askNow = {
            val q = question.trim()
            if (q.isNotEmpty() && answer?.busy != true) onAsk?.invoke(q)
        }

        // Seçilen metin okunan metnin parçası, o yüzden okuma tipiyle.
        // Uzun seçim (cümle) başlık boyunda pencereyi dolduruyordu.
        val long = request.word.length > 40
        // Seçimin tamamı, kısaltmadan: kutuda görünen boyanan ve kaydedilenle
        // harfi harfine aynı olsun (eskiden 140 harften uzunu ortadan
        // kısaltılıyordu). Çok uzunsa kendi içinde kayıyor, kalemler hep görünür.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = request.word,
                style = if (long) MerkezReadingType.body(17.sp) else MerkezReadingType.headword,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }

        // Çeviri seçimin hemen altında: kutuda ilk okunacak şey o.
        // Kalemler onun altında duruyor — önce ne olduğunu görüp sonra
        // işaretleyip işaretlememeye karar veriyorsun.
        gloss?.let { info ->
            when {
                info.busy -> InlineProgress("Anlamına bakılıyor…")
                info.text.isNotBlank() -> Text(
                    text = info.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
                info.error.isNotBlank() -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = info.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                        modifier = Modifier.weight(1f),
                    )
                    if (onRetry != null) MerkezTextButton(onClick = onRetry) { Text("Yeniden dene") }
                }
            }
        }

        // Her noktanın altında kısa adı var: renk tek başına anlam
        // taşımasın, ekran okuyucu da adını söylesin. Seçili
        // renge yeniden dokunmak bir şey yapmıyor; işareti yanlışlıkla
        // silmek kolaydı, kaldırmak yalnız "Kaldır"la.
        //
        // İşaretli yere dokunup açılan kutuda "Kaldır" renklerin hemen
        // yanında: eskiden kutunun en altındaydı, anlam ve soru satırları
        // uzayınca ekranın dışında kalıyor ve silme imkânı yok sanılıyordu.
        val entries = HighlightColor.entries
        ColorSwatchRow(
            swatches = entries.map {
                Swatch(MerkezHighlight.dot(it), it.label, MerkezHighlight.shortLabel(it))
            },
            selectedIndex = current?.let { entries.indexOf(it) } ?: -1,
            onSelect = { index ->
                val color = entries[index]
                if (color != current) onPick(color, keepContext)
            },
            showCaptions = true,
            trailing = if (current != null) {
                { RemoveMarkButton(onRemove) }
            } else {
                null
            },
        )

        // Büyük yazıda üç düğme tek sıraya sığmıyor; "Kapat" alta iniyor.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                if (onDetail != null) {
                    MerkezTonalButton(onClick = onDetail) {
                        Icon(
                            MerkezIcons.Info,
                            contentDescription = null,
                            modifier = Modifier.size(MerkezSizes.iconSmall),
                        )
                        Spacer(Modifier.width(MerkezSpacing.xs))
                        Text("Ayrıntı")
                    }
                }
                // Soru sormak ikincil: hazır "Bilgi al" notu çoğu zaman
                // sorulmayan bir soruya cevap veriyordu; şimdi soruyu okuyan
                // soruyor. Alan dokununca açılıyor.
                if (onAsk != null) {
                    MerkezTextButton(
                        onClick = { asking = !asking },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                    ) { Text("Soru sor") }
                }
            }
            MerkezTextButton(onClick = { close {} }) { Text("Kapat") }
        }

        if (onAsk != null && asking) {
            val focus = remember { FocusRequester() }
            // Alan soru yazmak için açıldı; ayrıca dokunmak gerekmesin.
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            MerkezTextField(
                value = question,
                onValueChange = { question = it },
                label = "Soru",
                modifier = Modifier.focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                onImeAction = askNow,
                trailing = {
                    MerkezIconButton(
                        onClick = askNow,
                        enabled = answer?.busy != true && question.isNotBlank(),
                        tip = "Sor",
                    ) {
                        Icon(
                            MerkezIcons.Send,
                            contentDescription = "Sor",
                            modifier = Modifier.size(MerkezSizes.iconSmall),
                        )
                    }
                },
            )
        }

        answer?.let { info ->
            if (info.busy || info.text.isNotBlank() || info.error.isNotBlank()) {
                Surface(
                    color = colors.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(Modifier.padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm)) {
                        when {
                            info.busy -> InlineProgress("Bakılıyor…")
                            info.text.isNotBlank() -> Text(
                                text = info.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )
                            else -> Text(
                                text = info.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * İşareti kaldırma: renk noktalarıyla aynı boyda ve aynı sırada, hata
 * renginde çöp kutusu ve altında "Kaldır". Her okuyucuda (kitap, makale,
 * PDF'in iki görünümü) aynı kutudan geliyor.
 */
@Composable
private fun RemoveMarkButton(onRemove: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(min = MerkezSizes.touch)
            .clickable(role = Role.Button, onClick = onRemove)
            .semantics(mergeDescendants = true) { contentDescription = "İşareti kaldır" },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(maxOf(MerkezSizes.touch, MerkezSizes.swatch + 8.dp)),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(MerkezSizes.swatch)
                    .border(BorderStroke(1.5.dp, error), CircleShape),
            ) {
                Icon(MerkezIcons.Trash, contentDescription = null, tint = error, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            "Kaldır",
            style = MaterialTheme.typography.labelMedium,
            color = error,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

// --- Metin yardımcıları (saf fonksiyonlar) ---


/**
 * Kelimenin bağlamı.
 *
 * Cümle kısaysa (en fazla [MAX_SENTENCE_WORDS] kelime) cümlenin tamamı;
 * uzunsa kelimenin çevresinden [WINDOW_WORDS] kelimelik bir pencere alınır.
 * Uzun cümlelerin tamamını saklamak kartı okunmaz hâle getiriyordu.
 */
internal fun contextAround(text: String, wordStart: Int, wordEnd: Int): String {
    if (text.isEmpty()) return ""
    // Cümle sınırı üçlü dokunuşla aynı kuraldan ([sentenceAt]): eskiden her
    // noktada duruluyordu ve «Prof. Dr. Kahneman fiyatı 3.5 lira buldu.»
    // cümlesinden karta yalnız «5 lira buldu.» kaydediliyordu.
    val first = sentenceAt(text, wordStart)
    val last = sentenceAt(text, maxOf(wordStart, wordEnd - 1))
    val start = minOf(first?.first ?: wordStart, wordStart)
    val end = maxOf(last?.let { it.last + 1 } ?: wordEnd, wordEnd)
    val sentence = text.substring(start, end).trim()
    if (sentence.split(' ').count { it.isNotBlank() } <= MAX_SENTENCE_WORDS) return sentence

    // Uzun cümle: kelimenin önünden ve arkasından birkaç kelime.
    val before = text.substring(start, wordStart).split(' ').filter { it.isNotBlank() }
    val after = text.substring(wordEnd, end).split(' ').filter { it.isNotBlank() }
    val word = text.substring(wordStart, wordEnd)
    val left = before.takeLast(WINDOW_WORDS)
    val right = after.take(WINDOW_WORDS)
    return buildString {
        if (before.size > WINDOW_WORDS) append("… ")
        if (left.isNotEmpty()) append(left.joinToString(" ")).append(' ')
        append(word)
        if (right.isNotEmpty()) append(' ').append(right.joinToString(" "))
        if (after.size > WINDOW_WORDS) append(" …")
    }.trim()
}

/**
 * Uzun bir metin bloğunda kelimenin bağlamı.
 *
 * PDF ve OCR yolları kelimeyi bulduğu bloğun tamamını veriyor; blok bazen
 * bütün bir sayfa oluyor ve kart okunmaz hâle geliyordu. Kitapta geçerli
 * olan kuralın aynısı buraya da uygulanıyor: kelimenin cümlesi, cümle
 * uzunsa çevresinden bir pencere.
 */
fun readingContext(block: String, word: String): String {
    val flat = block.replace(Regex("\\s+"), " ").trim()
    if (flat.isEmpty()) return ""
    // Aranan da aynı biçime getiriliyor: içinde satır sonu kalırsa metinde
    // hiç bulunamıyor ve bağlam diye sayfanın tamamı dönüyordu.
    val needle = word.replace(Regex("\\s+"), " ").trim()
    if (needle.isEmpty()) return flat

    val index = indexOfWords(flat, needle).takeIf { it >= 0 }
        // Öbek olduğu gibi bulunamazsa ilk kelimesi aranıyor; cümle aynı
        // cümle, yeter ki bir yere tutunsun.
        ?: indexOfWords(flat, needle.substringBefore(' '))
    if (index < 0) return flat

    val length = if (flat.regionMatches(index, needle, 0, needle.length, ignoreCase = true)) {
        needle.length
    } else {
        needle.substringBefore(' ').length
    }
    return contextAround(flat, index, index + length)
}

/**
 * [needle]'ın bütün kelime olarak ilk geçtiği yer; öyle bir yer yoksa ilk
 * geçiş. "art" seçilince önceki cümledeki "part" bulunuyor, karta kelimenin
 * hiç geçmediği bir cümle yazılıyordu.
 */
private fun indexOfWords(text: String, needle: String): Int {
    fun insideWord(at: Int) = inWordAt(text, at - 1) && inWordAt(text, at)
    val first = text.indexOf(needle, ignoreCase = true)
    var at = first
    while (at >= 0) {
        if (!insideWord(at) && !insideWord(at + needle.length)) return at
        at = text.indexOf(needle, at + 1, ignoreCase = true)
    }
    return first
}

private const val MAX_SENTENCE_WORDS = 10
/**
 * Uzun cümlede kelimenin çevresinden alınan pencere.
 *
 * Beş kelimeydi; çeviri için yeterli bağlam vermiyordu. Bu pencere yalnız
 * modele gönderilen bağlam — çevrilen şey her zaman seçimin kendisi.
 */
private const val WINDOW_WORDS = 15

/**
 * Metnin arkasına sürülen işaret rengi.
 *
 * İki takım var: aydınlık zemin için pastel, koyu zemin için derin. Tek
 * takım varken gece temasında sarı işaret parlıyor ve üstündeki yazı
 * okunmuyordu — fosforlu kalemi siyah kâğıda sürmek gibi. Değerler tek
 * kaynaktan ([MerkezHighlight]) gelir: seçicideki nokta sayfadaki izle aynı.
 *
 * Hangi takımın kullanılacağına metnin rengine bakarak karar veriliyor:
 * okuma zemini sistem temasından bağımsız seçiliyor (Kâğıt, Krem, Gece,
 * Mürekkep), o yüzden sistemin karanlık olup olmaması burada yanıltıcı.
 */
private fun paintOf(color: HighlightColor, onDarkPage: Boolean): Color =
    MerkezHighlight.mark(color, onDarkPage)

/** Düz metin ve içindeki eğik yazı aralıkları. */
internal data class ItalicText(val text: String, val spans: List<IntRange>)

/**
 * `<i>…</i>` etiketlerini metinden çıkarır, yerlerini aralık olarak verir.
 *
 * Altyazıda eğik yazı "bu ses sahnede değil" demek: dış ses, telefondaki
 * karşı taraf, radyo. Okurken bunu görmek gerekiyor ama etiketin kendisini
 * görmek gerekmiyor. Kapanışı olmayan `<i>` satırın sonuna kadar sayılıyor;
 * altyazılarda kapanış unutulması sık.
 *
 * Kitaplarda etiket geçmiyor: ilk `<` yoksa metin olduğu gibi dönüyor.
 */
internal fun extractItalics(raw: String): ItalicText {
    if (!raw.contains('<')) return ItalicText(raw, emptyList())
    val out = StringBuilder(raw.length)
    val spans = mutableListOf<IntRange>()
    var open = -1
    var index = 0
    while (index < raw.length) {
        when {
            raw.startsWith("<i>", index, ignoreCase = true) -> {
                if (open < 0) open = out.length
                index += 3
            }

            raw.startsWith("</i>", index, ignoreCase = true) -> {
                if (open in 0 until out.length) spans += open until out.length
                open = -1
                index += 4
            }

            else -> {
                out.append(raw[index])
                index++
            }
        }
    }
    if (open in 0 until out.length) spans += open until out.length
    return ItalicText(out.toString(), spans)
}

/**
 * Paragrafın yazı biçimi. Büyütülmüş paragraf (başlık) daha sık satır
 * aralığıyla: gövdenin 1.6 katı aralık büyük yazıda başlığın satırlarını
 * birbirinden koparıyordu.
 */
private fun readingStyle(fontSizeSp: Int, sizeScale: Float, strong: Boolean, direction: TextDirection): TextStyle {
    val size = (fontSizeSp * sizeScale.coerceIn(0.5f, 3f)).sp
    val base = (if (strong) MerkezReadingType.bodyStrong(size) else MerkezReadingType.body(size))
        .copy(textDirection = direction)
    return if (sizeScale > 1f) base.copy(lineHeight = size * 1.35f) else base
}

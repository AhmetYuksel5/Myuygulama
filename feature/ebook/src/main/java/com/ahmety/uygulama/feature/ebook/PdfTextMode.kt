package com.ahmety.uygulama.feature.ebook

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.HighlightableParagraph
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.rememberReadingSelection
import com.ahmety.uygulama.core.designsystem.selectionHandles
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Okunan yer: sayfa ve sayfanın içinde ne kadar aşağıda olunduğu (0..1).
 *
 * Metin görünümüyle sayfa görünümü aynı listeyi (sayfa başına bir öğe)
 * paylaşıyor ama öğelerin boyu başka: sayfanın resmi ile sayfanın metni.
 * Piksel kaydırması olduğu gibi kalınca kısa öğede bir sonraki sayfaya
 * taşılıyordu; yazı boyu küçülünce de aynısı. Yer oran olarak tutulup yeni
 * yerleşimde geri kuruluyor. [serial] aynı yere ikinci kez dönmeyi de
 * yeni bir istek yapıyor.
 */
internal data class PageAnchor(val page: Int, val fraction: Float, val serial: Long)

/** Listenin şu anki yeri; görünüm ya da yazı boyu değişmeden hemen önce okunuyor. */
internal fun LazyListState.anchor(serial: Long): PageAnchor {
    val page = firstVisibleItemIndex
    val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == page }?.size ?: 0
    val fraction = if (size > 0) firstVisibleItemScrollOffset.toFloat() / size else 0f
    return PageAnchor(page, fraction.coerceIn(0f, 0.999f), serial)
}

/**
 * [anchor]'a döner: önce sayfa, yeni yerleşim ölçülünce sayfanın içindeki
 * oran. İki kare bekleniyor: ilkinde öğe yeni içeriğiyle kuruluyor,
 * ikincisinde ölçülmüş oluyor.
 */
internal suspend fun LazyListState.restore(anchor: PageAnchor, total: Int) {
    if (total <= 0) return
    val page = anchor.page.coerceIn(0, total - 1)
    if (firstVisibleItemIndex != page) scrollToItem(page)
    if (anchor.fraction <= 0f) {
        scrollToItem(page)
        return
    }
    withFrameNanos {}
    withFrameNanos {}
    val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == page }?.size ?: return
    scrollToItem(page, (anchor.fraction * size).roundToInt().coerceAtLeast(0))
}

/**
 * PDF'in metin görünümü: sayfaların yazısı kitap gibi akıyor ve okuyucunun
 * yazı boyutuyla gösteriliyor.
 *
 * Kullanıcı küçük yazılı PDF'te yazıyı yakınlaştırmadan büyütmek istedi:
 * yakınlaştırınca satır ekrana sığmıyor, her satırda yana kaydırmak
 * gerekiyor. Burada satırlar ekran genişliğine göre yeniden kırılıyor;
 * Görünüm'de yazı boyu ya da kenar değişince yerleşim hemen yenileniyor ve
 * okunan yer korunuyor ([restoreTo]).
 * Liste sayfa başına bir öğe; sayfa görünümüyle aynı liste durumu
 * kullanıldığı için iki görünüm arasında geçince aynı sayfada kalınıyor.
 * Seçim ve işaretleme kitaptakinin aynısı (paragraflar arası seçim dahil,
 * sayfa içinde: her sayfa ayrı yükleniyor, seçim sayfa sınırını geçmiyor,
 * sayfanın sonunda duruyor); işaretin yeri sayfa numarası ve paragrafla
 * saklanıyor.
 */
@Composable
internal fun PdfTextPages(
    state: PdfUiState,
    listState: LazyListState,
    viewModel: PdfReaderViewModel,
    fontSizeSp: Int,
    margin: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
    /** Dönülecek yer (görünüm ya da yazı boyu değişti); yoksa null. */
    restoreTo: PageAnchor?,
    onToggleChrome: () -> Unit,
    onSelection: (page: Int, text: String, context: String, place: DocRange?) -> Unit,
    onPreview: (String?) -> Unit,
) {
    val total = state.sizes.size
    // Yazısı gelmiş sayfalar: yere dönmek sayfanın kendi boyunu bekliyor.
    val loaded = remember { mutableStateMapOf<Int, Boolean>() }
    LaunchedEffect(restoreTo) {
        val target = restoreTo ?: return@LaunchedEffect
        if (total <= 0) return@LaunchedEffect
        val page = target.page.coerceIn(0, total - 1)
        if (listState.firstVisibleItemIndex != page) listState.scrollToItem(page)
        // Sayfa yazı tanımayla okunuyorsa birkaç saniye sürebiliyor; o arada
        // okuyucu kaydırdıysa onun yerine dokunulmuyor.
        withTimeoutOrNull(RESTORE_WAIT_MS) { snapshotFlow { loaded[page] == true }.first { it } }
            ?: return@LaunchedEffect
        if (listState.firstVisibleItemIndex != page) return@LaunchedEffect
        listState.restore(target.copy(page = page), total)
    }
    // Önceki sayfa da hazırlanıyor. Yukarı kaydırınca yazısı sonradan gelen
    // sayfa aşağı doğru uzuyor, sonu yerine başı görünüyordu.
    LaunchedEffect(listState, total) {
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { page ->
            if (page in 1 until total) {
                delay(PRELOAD_DELAY_MS)
                viewModel.pageText(page - 1)
            }
        }
    }
    // Seçimi olan sayfa. Her sayfanın kendi seçimi var; yenisi başlayınca
    // ötekiler bırakılıyor, yoksa iki sayfada aynı anda iki seçim duruyordu.
    var selectedPage by remember { mutableStateOf<Int?>(null) }
    val toggleChrome by rememberUpdatedState(onToggleChrome)
    val preview by rememberUpdatedState(onPreview)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            // Paragrafların dışına (sayfa numarası, paragraf arası) dokunmak:
            // seçim varsa bırakır, yoksa çubukları açıp kapatır. Paragrafa
            // dokunuşu paragraf kendisi tüketiyor, buraya gelmiyor.
            .pointerInput(Unit) {
                detectTapGestures {
                    if (selectedPage != null) {
                        selectedPage = null
                        preview(null)
                    } else {
                        toggleChrome()
                    }
                }
            },
        contentPadding = PaddingValues(start = margin, end = margin, top = topPadding, bottom = bottomPadding),
    ) {
        items(total) { page ->
            var attempt by remember { mutableIntStateOf(0) }
            // Okunmuş sayfa ilk karede kendi boyuyla geliyor: önce kısa yer
            // tutucu çizilince liste sonraki sayfalara kayıyordu.
            val text by produceState(viewModel.cachedText(page), page, attempt) {
                if (value == null || value?.failed == true) {
                    loaded[page] = false
                    value = null
                    value = viewModel.pageText(page)
                }
                loaded[page] = true
            }
            DisposableEffect(page) { onDispose { loaded.remove(page) } }
            val shown = text
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
            ) {
                if (page > 0) HorizontalDivider(Modifier.padding(vertical = MerkezSpacing.sm))
                Text(
                    text = "${page + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                when {
                    shown == null -> Box(Modifier.fillMaxWidth().height(160.dp), Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(MerkezSizes.progressInline))
                    }
                    shown.failed -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Yazı okunamadı",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MerkezTextButton(onClick = { attempt++ }) { Text("Yeniden dene") }
                    }
                    shown.paragraphs.isEmpty() -> Text(
                        text = "Bu sayfada yazı yok",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    else -> PdfTextPage(
                        page = page,
                        paragraphs = shown.paragraphs,
                        looks = shown.looks,
                        marks = state.textMarks,
                        selectedPage = selectedPage,
                        onSelectionChange = { active ->
                            if (active) {
                                selectedPage = page
                            } else if (selectedPage == page) {
                                selectedPage = null
                            }
                        },
                        fontSizeSp = fontSizeSp,
                        onToggleChrome = onToggleChrome,
                        onSelection = onSelection,
                        onPreview = onPreview,
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfTextPage(
    page: Int,
    paragraphs: List<String>,
    looks: List<PdfParagraphLook>,
    marks: List<PdfTextMark>,
    selectedPage: Int?,
    onSelectionChange: (Boolean) -> Unit,
    fontSizeSp: Int,
    onToggleChrome: () -> Unit,
    onSelection: (page: Int, text: String, context: String, place: DocRange?) -> Unit,
    onPreview: (String?) -> Unit,
) {
    val selection = rememberReadingSelection(paragraphs)
    val change by rememberUpdatedState(onSelectionChange)
    LaunchedEffect(selection) {
        snapshotFlow { selection.active }.collect { change(it) }
    }
    LaunchedEffect(selectedPage) {
        if (selectedPage != page) selection.clear()
    }
    val pageMarks = remember(marks, page) { pdfTextMarksFor(marks, page) }
    val textColor = MaterialTheme.colorScheme.onSurface
    val background = MaterialTheme.colorScheme.background.toArgb()
    // Görünüş metnin üstüne yalnız bindiriliyor; seçimin metni ayıkladığı
    // (altyazı etiketi) paragrafta konumlar tutmayacağı için düz kalıyor.
    val styled = remember(paragraphs, looks, background, selection) {
        paragraphs.indices.map { index ->
            val look = looks.getOrNull(index)
            if (look == null || selection.texts.getOrNull(index) != paragraphs[index]) {
                emptyList()
            } else {
                pdfSpanStyles(look, background)
            }
        }
    }
    // Seçim sayfa içinde kalıyor (her sayfanın kendi seçimi); parmak sayfanın
    // sonunu geçince seçim sayfanın son kelimesinde duruyor.
    Column(
        modifier = Modifier.selectionHandles(selection),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
    ) {
        paragraphs.indices.forEach { index ->
            val heading = looks.getOrNull(index)?.heading ?: 0
            HighlightableParagraph(
                index = index,
                selection = selection,
                colors = pageMarks.colors,
                places = pageMarks.places,
                placeColors = pageMarks.placeColors,
                textColor = textColor,
                fontSizeSp = fontSizeSp,
                onZoneTap = { onToggleChrome() },
                onSelection = { text, context -> onSelection(page, text, context, selection.lastPlace) },
                onPreview = onPreview,
                spanStyles = styled.getOrNull(index).orEmpty(),
                sizeScale = headingScale(heading),
                strong = heading > 0,
            )
        }
    }
}

/**
 * Başlığın yazı boyu, okuyucunun seçtiği boyun katı olarak. PDF'teki
 * gerçek oran kullanılmıyor: 40 puntoluk bölüm başlığı büyük yazıda
 * ekrana sığmazdı; başlığın başlık olduğu belli olsun yeter.
 */
internal fun headingScale(heading: Int): Float = when (heading) {
    1 -> 1.3f
    2 -> 1.15f
    else -> 1f
}

/** Paragrafın biçimli aralıkları, okuyucunun zemininde okunur renklerle. */
internal fun pdfSpanStyles(look: PdfParagraphLook, background: Int): List<AnnotatedString.Range<SpanStyle>> =
    look.spans.mapNotNull { span ->
        val color = span.color?.let { readableInk(it, background) }
        if (!span.bold && !span.italic && color == null) return@mapNotNull null
        AnnotatedString.Range(
            SpanStyle(
                fontWeight = if (span.bold) FontWeight.SemiBold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                color = color?.let { Color(it) } ?: Color.Unspecified,
            ),
            span.start,
            span.end,
        )
    }

/**
 * PDF'teki yazı rengi okuyucunun zemininde nasıl gösterilir; okuyucunun
 * kendi yazı rengiyle gösterilecekse null.
 *
 * Siyah, beyaz ve gri tonları (renksiz) her zaman okuyucunun yazı rengine
 * dönüyor: siyah yazılı PDF gece zemininde siyah kalırsa okunmaz. Renkli
 * yazı (mavi başlık, kırmızı uyarı) rengini koruyor; zeminde okunmayacak
 * kadar açık ya da koyuysa okunur olana dek koyulaştırılıyor ya da
 * açılıyor.
 */
internal fun readableInk(color: Int, background: Int): Int? {
    val r = color shr 16 and 0xFF
    val g = color shr 8 and 0xFF
    val b = color and 0xFF
    val chroma = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
    if (chroma < MIN_CHROMA) return null
    val ground = luminanceOf(background)
    val toward = if (ground < 0.5f) 0xFFFFFF else 0x000000
    var ink = color or OPAQUE
    var step = 0
    while (contrast(luminanceOf(ink), ground) < MIN_CONTRAST && step < 10) {
        step++
        ink = blend(color, toward, step / 10f)
    }
    return if (contrast(luminanceOf(ink), ground) >= MIN_CONTRAST) ink else null
}

private fun blend(color: Int, toward: Int, amount: Float): Int {
    fun mix(shift: Int): Int {
        val a = color shr shift and 0xFF
        val b = toward shr shift and 0xFF
        return (a + (b - a) * amount).roundToInt().coerceIn(0, 255) shl shift
    }
    return OPAQUE or mix(16) or mix(8) or mix(0)
}

/** Göreli parlaklık (WCAG). */
internal fun luminanceOf(color: Int): Float {
    fun channel(shift: Int): Float {
        val c = (color shr shift and 0xFF) / 255f
        return if (c <= 0.03928f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    }
    return 0.2126f * channel(16) + 0.7152f * channel(8) + 0.0722f * channel(0)
}

private fun contrast(a: Float, b: Float): Float = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

private const val OPAQUE = 0xFF shl 24

/** Bundan az renkli yazı gri sayılıyor (okuyucunun yazı rengi). */
private const val MIN_CHROMA = 0.15f

/** Renkli yazının zeminle en az karşıtlığı (WCAG AA, gövde yazısı). */
private const val MIN_CONTRAST = 4.5f

/** Hızla geçilen sayfaların öncekileri okunmasın. */
private const val PRELOAD_DELAY_MS = 300L

/** Yere dönerken sayfanın yazısını bekleme süresi. */
private const val RESTORE_WAIT_MS = 15_000L

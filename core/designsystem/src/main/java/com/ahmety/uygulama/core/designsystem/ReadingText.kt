package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Compose ikinci dokunuşu hemen bildiriyor ama üçüncüyü, kendi çift dokunuş
 * penceresi dolmadan haber vermiyor; o yüzden bu süre onun üstünde olmak
 * zorunda. Kısaltırsak üç dokunuş hiç çalışmaz.
 */
private const val TRIPLE_TAP_WINDOW_MS = 420L

/**
 * Paragrafı çizer ve dokunulan kelimeyi bulur.
 *
 * Metin tek bir [Text] olarak çiziliyor; dokunma noktası, yerleşim sonucundan
 * karakter konumuna çevrilip kelime sınırları bulunuyor. Böylece kelimeleri
 * ayrı ayrı bileşenlere bölmeden, akıcı bir okuma metni korunuyor.
 */
@Composable
fun HighlightableParagraph(
    raw: String,
    colors: Map<String, HighlightColor>,
    textColor: Color,
    fontSizeSp: Int,
    onZoneTap: (Float) -> Unit = {},
    onSelection: (text: String, context: String) -> Unit,
    onPreview: (String?) -> Unit,
) {
    // Altyazıdan gelen metinde `<i>` etiketleri duruyor: eğik yazı, sesin
    // sahnede olmadığını söylüyor. Etiketleri burada metinden çıkarıp yerine
    // gerçek eğik yazı koyuyoruz. Bundan sonrası tek bir düz metin üzerinde
    // çalışıyor — seçim ve işaretleme konumları etiket görmüyor.
    val italic = remember(raw) { extractItalics(raw) }
    val paragraph = italic.text

    var layout by remember(paragraph) { mutableStateOf<TextLayoutResult?>(null) }
    // Seçim: uzun basınca kelimede başlar, parmak sürüklendikçe genişler.
    var selection by remember(paragraph) { mutableStateOf<IntRange?>(null) }
    var anchor by remember(paragraph) { mutableStateOf<Pair<Int, Int>?>(null) }
    // Çift dokunuşta seçilen kelime hemen açılmıyor: üçüncü bir dokunuş
    // gelirse cümlenin tamamı seçilecek. Bekleme olmadan üçüncü dokunuşa
    // sıra gelmiyordu, çünkü ikinci dokunuşta renk kutusu açılıyordu.
    var pendingWord by remember(paragraph) { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(pendingWord) {
        val bounds = pendingWord ?: return@LaunchedEffect
        delay(TRIPLE_TAP_WINDOW_MS)
        pendingWord = null
        onSelection(
            paragraph.substring(bounds.first, bounds.second),
            contextAround(paragraph, bounds.first, bounds.second),
        )
    }
    val haptic = LocalHapticFeedback.current
    val selectionTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)

    // Sayfa koyu mu: metin rengi açıksa zemin koyudur.
    val onDarkPage = textColor.luminance() > 0.5f

    val painted: AnnotatedString = remember(
        paragraph,
        colors,
        selection,
        selectionTint,
        onDarkPage,
    ) {
        buildAnnotatedString {
            append(paragraph)

            italic.spans.forEach { span ->
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), span.first, span.last + 1)
            }

            // Önce çok kelimeli işaretlemeler: metinde geçtiği her yeri boya.
            colors.forEach { (text, color) ->
                if (!text.contains(' ')) return@forEach
                var index = paragraph.indexOf(text, ignoreCase = true)
                while (index >= 0) {
                    addStyle(
                        SpanStyle(background = paintOf(color, onDarkPage)),
                        index,
                        index + text.length,
                    )
                    index = paragraph.indexOf(text, index + text.length, ignoreCase = true)
                }
            }

            // Sonra tek kelimeler.
            forEachWord(paragraph) { rawStart, rawEnd ->
                val bounds = trimBounds(paragraph, rawStart, rawEnd) ?: return@forEachWord
                val word = paragraph.substring(bounds.first, bounds.second).lowercase()
                colors[word]?.let { color ->
                    addStyle(
                        SpanStyle(background = paintOf(color, onDarkPage)),
                        bounds.first,
                        bounds.second,
                    )
                }
            }

            // En üstte, sürüklenirken görünen seçim.
            selection?.let { range ->
                addStyle(SpanStyle(background = selectionTint), range.first, range.last + 1)
            }
        }
    }

    // Seçilen metni ekranın üstündeki şeride bildiriyoruz. Paragrafın içine
    // koymak metni aşağı itiyor ve okuduğun yer sürüklerken oynuyordu.
    LaunchedEffect(selection) {
        // Yalnız dolu seçimi bildiriyoruz: kaydırırken görünüme giren her
        // paragraf boş bildirseydi başkasının seçimini silerdi. Temizleme
        // parmağın kalktığı yerde yapılıyor.
        selection?.let { onPreview(paragraph.substring(it.first, it.last + 1)) }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = painted,
            color = textColor,
            // Okuma metni temadan değil okuma tipinden: bodyLarge artık
            // arayüzün Manrope'u ve kitabın serif kalması gerekiyor.
            style = MerkezReadingType.body(fontSizeSp.sp),
            onTextLayout = { layout = it },
            modifier = Modifier
                .fillMaxWidth()
                // Dokunma bölgesi: solda geri, sağda ileri, ortada arayüz.
                // onLongPress boş bırakılıyor ki uzun basıp seçim yaparken
                // parmak kalkınca ayrıca "dokunuş" sayılmasın.
                .pointerInput(paragraph, colors) {
                    detectTapGestures(
                        onLongPress = {},
                        // Çift dokunuş kelimeyi, üçüncü dokunuş cümleyi
                        // seçiyor. Uzun basıp sürüklemek hâlâ serbest seçim
                        // için duruyor ama tek kelime ya da tam cümle için
                        // uğraştırıyordu.
                        onDoubleTap = { position ->
                            val result = layout ?: return@detectTapGestures
                            val offset = result.getOffsetForPosition(position)
                            pendingWord = wordBoundsAt(paragraph, offset)
                        },
                        onTap = { position ->
                            val offset = layout?.getOffsetForPosition(position)
                            // Çift dokunuşun ardından gelen dokunuş üçüncüdür:
                            // bekleyen kelime seçimi iptal edilip cümlenin
                            // tamamı seçiliyor.
                            if (pendingWord != null && offset != null) {
                                pendingWord = null
                                val bounds = sentenceBoundsAt(paragraph, offset)
                                if (bounds != null) {
                                    onSelection(
                                        paragraph.substring(bounds.first, bounds.second).trim(),
                                        paragraph,
                                    )
                                    return@detectTapGestures
                                }
                            }
                            // İşaretli bir kelimeye dokunmak renk kutusunu
                            // açsın: işareti kaldırmanın tek yolu oydu ama
                            // dokunuş arayüzü açıp kapatmakla harcanıyordu.
                            val marked = layout?.let {
                                markedAt(paragraph, colors, it.getOffsetForPosition(position))
                            }
                            if (marked != null) {
                                onSelection(
                                    marked.text,
                                    contextAround(paragraph, marked.start, marked.end),
                                )
                            } else {
                                onZoneTap(position.x / size.width.toFloat())
                            }
                        },
                    )
                }
                // Uzun bas + sürükle: birden çok kelime seçilebiliyor. Sarı ile
                // altı çizilecek yerler genelde tek kelime değil.
                .pointerInput(paragraph) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { position ->
                            val result = layout ?: return@detectDragGesturesAfterLongPress
                            val offset = result.getOffsetForPosition(position)
                            val bounds = wordBoundsAt(paragraph, offset)
                                ?: return@detectDragGesturesAfterLongPress
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            anchor = bounds
                            selection = bounds.first until bounds.second
                        },
                        onDrag = { change, _ ->
                            val result = layout ?: return@detectDragGesturesAfterLongPress
                            val start = anchor ?: return@detectDragGesturesAfterLongPress
                            val offset = result.getOffsetForPosition(change.position)
                            val bounds = wordBoundsAt(paragraph, offset)
                                ?: return@detectDragGesturesAfterLongPress
                            selection = minOf(start.first, bounds.first) until
                                maxOf(start.second, bounds.second)
                        },
                        onDragEnd = {
                            onPreview(null)
                            val range = selection
                            if (range != null && !range.isEmpty()) {
                                val text = paragraph.substring(range.first, range.last + 1).trim()
                                if (text.isNotEmpty()) {
                                    onSelection(
                                        text,
                                        contextAround(paragraph, range.first, range.last + 1),
                                    )
                                }
                            }
                            selection = null
                            anchor = null
                        },
                        onDragCancel = {
                            onPreview(null)
                            selection = null
                            anchor = null
                        },
                    )
                },
        )
    }
}

/**
 * Verilen konumdaki cümlenin sınırları.
 *
 * Cümle sonu ".", "!" ya da "?" — ama "Mr." gibi kısaltmalarda yanılmamak
 * için noktadan sonra boşluk arıyoruz.
 */
private fun sentenceBoundsAt(text: String, offset: Int): Pair<Int, Int>? {
    if (text.isEmpty()) return null
    val index = offset.coerceIn(0, text.length - 1)
    var start = index
    while (start > 0) {
        val char = text[start - 1]
        if (char in ".!?" && (start >= text.length || text[start].isWhitespace())) break
        start--
    }
    var end = index
    while (end < text.length) {
        val char = text[end]
        end++
        if (char in ".!?" && (end >= text.length || text[end].isWhitespace())) break
    }
    while (start < end && text[start].isWhitespace()) start++
    return if (end - start < 2) null else start to end
}

/** Paragraftaki bir işaretin metni ve yeri. */
private data class MarkedSpan(val text: String, val start: Int, val end: Int)

/**
 * Dokunulan yerde bir işaret var mı.
 *
 * Önce çok kelimeli işaretlere bakıyoruz — onlar tek kelimeyi de kapsıyor
 * olabilir — sonra tek kelimeye.
 */
private fun markedAt(
    paragraph: String,
    colors: Map<String, HighlightColor>,
    offset: Int,
): MarkedSpan? {
    colors.keys.filter { it.contains(' ') }.forEach { phrase ->
        var index = paragraph.indexOf(phrase, ignoreCase = true)
        while (index >= 0) {
            val end = index + phrase.length
            if (offset in index until end) {
                return MarkedSpan(paragraph.substring(index, end), index, end)
            }
            index = paragraph.indexOf(phrase, end, ignoreCase = true)
        }
    }
    val bounds = wordBoundsAt(paragraph, offset) ?: return null
    val word = paragraph.substring(bounds.first, bounds.second)
    if (word.lowercase() !in colors) return null
    return MarkedSpan(word, bounds.first, bounds.second)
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
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 3,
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
        Text(
            text = request.word,
            style = if (long) MerkezReadingType.body(17.sp) else MerkezReadingType.headword,
            color = colors.onSurface,
            maxLines = if (long) 3 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )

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
                info.error.isNotBlank() -> Text(
                    text = info.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                )
            }
        }

        // Her noktanın altında kısa adı var: renk tek başına anlam
        // taşımasın, mavinin "bilmediğim" demek olduğu görünsün. Seçili
        // renge yeniden dokunmak bir şey yapmıyor; işareti yanlışlıkla
        // silmek kolaydı, kaldırmak artık yalnız aşağıdaki düğmeyle.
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
        )

        if (onDetail != null || onAsk != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            ) {
                if (onDetail != null) {
                    FilledTonalButton(onClick = onDetail) {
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
                    TextButton(
                        onClick = { asking = !asking },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                    ) { Text("Soru sor") }
                }
            }
        }

        if (onAsk != null && asking) {
            MerkezTextField(
                value = question,
                onValueChange = { question = it },
                label = "Soru",
                placeholder = "Bu kelimeyle ilgili ne sormak istersin?",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                onImeAction = askNow,
                trailing = {
                    IconButton(
                        onClick = askNow,
                        enabled = answer?.busy != true && question.isNotBlank(),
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

        // Kaldırma ayrık ve hata renginde, solda; kapatma sağda.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (current != null) {
                TextButton(
                    onClick = onRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                ) { Text("İşareti kaldır") }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { close {} }) { Text("Kapat") }
        }
    }
}

// --- Metin yardımcıları (saf fonksiyonlar) ---

private fun isWordChar(c: Char): Boolean = c.isLetter() || c == '\'' || c == '-' || c == '’'

/** [offset] konumundaki kelimenin [start, end) sınırları; kelime değilse null. */
private fun wordBoundsAt(text: String, offset: Int): Pair<Int, Int>? {
    if (text.isEmpty()) return null
    var index = offset.coerceIn(0, text.length - 1)
    if (!isWordChar(text[index])) {
        // Kelimenin hemen sonrasına dokunulmuş olabilir.
        if (index > 0 && isWordChar(text[index - 1])) index -= 1 else return null
    }
    var start = index
    while (start > 0 && isWordChar(text[start - 1])) start--
    var end = index + 1
    while (end < text.length && isWordChar(text[end])) end++
    return trimBounds(text, start, end)
}

/**
 * Kelimeye yapışan tırnak/tireyi sınırların dışında bırakır. Yalnızca uzunluk
 * kontrolünde kırpmak yetmiyordu: `'quiet'` içindeki kelime `quiet'` olarak
 * kaydedilip boyama eşleşmesini de bozuyordu.
 */
private fun trimBounds(text: String, startIn: Int, endIn: Int): Pair<Int, Int>? {
    var start = startIn
    var end = endIn
    while (start < end && !text[start].isLetter()) start++
    while (end > start && !text[end - 1].isLetter()) end--
    // Tek harfli kelimeler de kelimedir: "a" ve "I" hem kendi başlarına
    // işaretlenebilmeli hem de bir seçimin başında ya da sonunda kalınca
    // seçime girmeli. Eskiden iki harften kısası yok sayılıyordu ve
    // "I owe you a favor" seçimi baştaki "I"yı dışarıda bırakıyordu.
    return if (end <= start) null else start to end
}

/** Paragraf içinde her kelimeyi dolaşır. */
private inline fun forEachWord(text: String, action: (start: Int, end: Int) -> Unit) {
    var i = 0
    while (i < text.length) {
        if (isWordChar(text[i])) {
            val start = i
            while (i < text.length && isWordChar(text[i])) i++
            action(start, i)
        } else {
            i++
        }
    }
}

/**
 * Kelimenin bağlamı.
 *
 * Cümle kısaysa (en fazla [MAX_SENTENCE_WORDS] kelime) cümlenin tamamı;
 * uzunsa kelimenin çevresinden [WINDOW_WORDS] kelimelik bir pencere alınır.
 * Uzun cümlelerin tamamını saklamak kartı okunmaz hâle getiriyordu.
 */
private fun contextAround(text: String, wordStart: Int, wordEnd: Int): String {
    val enders = charArrayOf('.', '!', '?')
    var start = wordStart
    while (start > 0 && text[start - 1] !in enders) start--
    var end = wordEnd
    while (end < text.length && text[end] !in enders) end++
    if (end < text.length) end++
    val sentence = text.substring(start.coerceAtMost(end), end).trim()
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

    val index = flat.indexOf(needle, ignoreCase = true).takeIf { it >= 0 }
        // Öbek olduğu gibi bulunamazsa ilk kelimesi aranıyor; cümle aynı
        // cümle, yeter ki bir yere tutunsun.
        ?: flat.indexOf(needle.substringBefore(' '), ignoreCase = true)
    if (index < 0) return flat

    val length = if (flat.regionMatches(index, needle, 0, needle.length, ignoreCase = true)) {
        needle.length
    } else {
        needle.substringBefore(' ').length
    }
    return contextAround(flat, index, index + length)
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
private data class ItalicText(val text: String, val spans: List<IntRange>)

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
private fun extractItalics(raw: String): ItalicText {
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

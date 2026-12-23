package com.ahmety.uygulama.feature.ebook

import java.text.Normalizer
import kotlin.math.abs

/**
 * PDF sayfasında bir metin satırı: yazısı ve sayfadaki yeri (sayfanın oranı, 0..1).
 *
 * Satırın yeri paragrafı kurmanın en güvenilir ipucu: satır sonu PDF'te
 * paragraf sonu değil, ama satırlar arasındaki boşluk, girinti ve yazı
 * boyu öyle. Yeri bilinmeyen satırda (eski yol, ölçüsüz kaynak) koordinatlar
 * NaN kalıyor ve paragraf yalnız metne bakılarak kuruluyor.
 *
 * [size] yazının boyu; birimi kaynağa göre değişiyor (PDF'in kendi metninde
 * punto, yazı tanımada satır yüksekliği). Yalnız aynı sayfanın satırları
 * arasında karşılaştırılıyor, sıfırsa bilinmiyor.
 */
data class PdfLine(
    val text: String,
    val left: Float = Float.NaN,
    val top: Float = Float.NaN,
    val right: Float = Float.NaN,
    val bottom: Float = Float.NaN,
    val size: Float = 0f,
    /** Satırın çoğu kalın yazıyla; aynı boydaki kalın başlığı gövdeden ayırmak için. */
    val bold: Boolean = false,
    /**
     * Satırın parça parça görünüşü ([text] üzerinde, yarı açık aralıklar);
     * bilinmiyorsa boş ve satır baştan sona [size]/[bold] sayılıyor.
     * Yalnız PDF'in kendi metninde (PDFBox) var.
     */
    val runs: List<PdfRun> = emptyList(),
) {
    val placed: Boolean
        get() = !left.isNaN() && !top.isNaN() && !right.isNaN() && !bottom.isNaN() &&
            right > left && bottom > top
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Bir yazı parçasının görünüşü: boyu (puan), kalınlığı, eğikliği, rengi (ARGB; bilinmiyorsa null). */
data class PdfRunStyle(
    val size: Float = 0f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val color: Int? = null,
)

/** Satırın [start, end) aralığı [style] görünüşünde. */
data class PdfRun(val start: Int, val end: Int, val style: PdfRunStyle)

/**
 * Paragrafın içinde biçimli bir aralık; konumlar paragrafın metninde.
 * Gövdeden farklı olmayan yer aralık taşımıyor ([color] gövde renginden
 * farklıysa dolu).
 */
data class PdfSpan(val start: Int, val end: Int, val bold: Boolean, val italic: Boolean, val color: Int?)

/**
 * Paragrafın görünüşü: başlık düzeyi (0 gövde, 1 büyük başlık, 2 ara
 * başlık) ve biçimli aralıklar. Metnin üstüne bindirilen bir katman:
 * paragrafın metni ve konumları görünüşten bağımsız, işaretler yerinde kalıyor.
 */
data class PdfParagraphLook(val heading: Int = 0, val spans: List<PdfSpan> = emptyList()) {
    companion object {
        val PLAIN = PdfParagraphLook()
    }
}

/** Kurulmuş bir paragraf: metni ve görünüşü. */
data class PdfParagraph(val text: String, val look: PdfParagraphLook = PdfParagraphLook.PLAIN)

/**
 * Satırların nereden geldiği; yazı boyunun ne kadar güvenilir olduğunu söylüyor.
 *
 * PDF'in kendi metninde boy puntodan geliyor ve aynı yazı tipinde birebir
 * aynı. Yazı tanımada boy satırın kutusundan geliyor: "acorn" ile "Kyoto"
 * aynı puntoda bile farklı yükseklikte; küçük farkı başlık saymak gövdeyi
 * satır satır bölerdi.
 */
enum class PdfLineSource(
    internal val sizeTolerance: Float,
    internal val sizeReliable: Boolean,
    /** Gövdenin bu katı ve büyüğü ara başlık; satır kutusundan ölçülen boyda pay daha geniş. */
    internal val headingRatio: Float,
) {
    /** PDFBox: punto. */
    LAYER(0.12f, true, 1.15f),

    /** Android 15'in kendi metni: satır kutusu, yazı tipine göre. */
    PLATFORM(0.2f, true, 1.25f),

    /** Yazı tanıma: kelime kutularının yüksekliği. */
    OCR(0.38f, false, Float.MAX_VALUE),
}

/**
 * PDF sayfasının satırlarını okunacak paragraflara çevirir (yalnız metin).
 *
 * PDF'te satır sonu paragraf sonu değil: satırlar olduğu gibi gösterilseydi
 * büyük yazıda her satır ikiye bölünüp merdiven gibi görünürdü. Satırlar
 * birleştiriliyor; paragraf ancak boş satırda ya da sayfanın tam satır
 * genişliğinden belirgin kısa kalan ve cümle sonuyla biten satırdan sonra
 * bitiyor (paragrafın son satırı kısa kalır). Satır sonundaki tireyle
 * bölünmüş kelime ("keli-" + "me") birleşiyor; yalnız rakamdan oluşan
 * satırlar (sayfa numarası) atılıyor.
 */
fun pdfParagraphs(lines: List<String>): List<String> = pdfParagraphsOf(lines.map { PdfLine(it) })

/**
 * Satırlardan paragraflar; satırların yeri biliniyorsa ona bakarak.
 *
 * Yeri bilinen sayfada (PDF'in metni, yazı tanıma) paragraf şunlarla
 * ayrılıyor: satır aralığından belirgin büyük boşluk, yazı boyu ya da
 * kalınlık değişimi (başlık), girinti, madde işareti, kısa kalıp cümle
 * sonuyla biten satır. Sayfanın tepesinde ve dibinde gövdeden boşlukla
 * ayrılmış sayfa numarası ve numaralı üst bilgi atılıyor. Satırlardan biri
 * bile yersizse sayfa yalnız metne bakılarak kuruluyor ([pdfParagraphs]).
 *
 * Sonuç yalnız sayfanın kendisine bağlı (komşu sayfalara bakılmıyor):
 * işaretler paragraf sırasıyla saklandığı için aynı sayfa her açılışta
 * aynı paragraflara bölünmeli.
 */
fun pdfParagraphsOf(raw: List<PdfLine>, source: PdfLineSource = PdfLineSource.LAYER): List<String> =
    pdfPageOf(raw, source).map { it.text }

/**
 * [pdfParagraphsOf] ile aynı paragraflar, görünüşleriyle.
 *
 * Görünüş metnin üstüne bindiriliyor: paragrafların metni görünüş
 * bilinsin bilinmesin aynı (yalnız görünüş değişimi paragrafı bölebiliyor),
 * işaretlerin konumu da o yüzden kaymıyor.
 */
fun pdfPageOf(raw: List<PdfLine>, source: PdfLineSource = PdfLineSource.LAYER): List<PdfParagraph> {
    val lines = raw.map(::cleaned)
    val texted = lines.filter { it.text.isNotEmpty() }
    if (texted.isEmpty()) return emptyList()
    return if (texted.all { it.placed }) byGeometry(texted, source) else byText(lines)
}

/** Satırın temizlenmiş hâli; görünüş parçaları yeni metne taşınıyor. */
private fun cleaned(line: PdfLine): PdfLine {
    if (line.runs.isEmpty()) return line.copy(text = cleanLine(line.text))
    val (text, from) = cleanLineMapped(line.text)
    val rawStyles = line.charStyles()
    val styles = List(text.length) { i ->
        val source = from[i]
        if (source in rawStyles.indices) rawStyles[source] else null
    }
    return line.copy(text = text, runs = runsOf(styles))
}

/**
 * Satırın her harfinin görünüşü. Parçası olmayan harf satırın kendi
 * boyu ve kalınlığıyla; parçası olmayan satır baştan sona öyle.
 */
internal fun PdfLine.charStyles(): List<PdfRunStyle?> {
    val plain = PdfRunStyle(size = size, bold = bold)
    if (runs.isEmpty()) return List(text.length) { plain }
    val out = MutableList<PdfRunStyle?>(text.length) { plain }
    runs.forEach { run ->
        for (i in run.start.coerceAtLeast(0) until run.end.coerceAtMost(text.length)) out[i] = run.style
    }
    return out
}

/** Harf harf görünüşlerden ardışık parçalar. */
internal fun runsOf(styles: List<PdfRunStyle?>): List<PdfRun> {
    val out = ArrayList<PdfRun>()
    var start = 0
    for (i in 1..styles.size) {
        if (i == styles.size || styles[i] != styles[start]) {
            styles[start]?.let { out += PdfRun(start, i, it) }
            start = i
        }
    }
    return out
}

/**
 * Satırın kalın harflerinin payı (boşluklar sayılmıyor). Parçası olmayan
 * satırda kalınlık bayrağından: ya hep ya hiç.
 */
internal fun PdfLine.boldShare(): Float {
    if (runs.isEmpty()) return if (bold) 1f else 0f
    var letters = 0
    var heavy = 0
    val styles = charStyles()
    text.forEachIndexed { i, c ->
        if (!c.isWhitespace()) {
            letters++
            if (styles[i]?.bold == true) heavy++
        }
    }
    return if (letters == 0) 0f else heavy.toFloat() / letters
}

/** Satırın (neredeyse) tek rengi; renk bilinmiyor ya da karışıksa null. */
internal fun PdfLine.inkColor(): Int? {
    if (runs.isEmpty()) return null
    val counts = HashMap<Int, Int>()
    var letters = 0
    val styles = charStyles()
    text.forEachIndexed { i, c ->
        if (!c.isWhitespace()) {
            letters++
            styles[i]?.color?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
    }
    val top = counts.maxByOrNull { it.value } ?: return null
    return top.key.takeIf { top.value * 10 >= letters * 9 }
}

/**
 * Tanınan kelimelerden satırlar, tanımanın kendi satır ve blok sırasıyla.
 *
 * Satırın metni tanımanın verdiği satır metni: kelimeler arasındaki boşluk
 * orada doğru. Boy kelime kutularının ortanca yüksekliği.
 */
fun ocrLines(words: List<OcrWord>): List<PdfLine> =
    words.groupBy { it.block to it.row }.values.map { row ->
        PdfLine(
            text = row.first().line.ifBlank { row.joinToString(" ") { it.text } },
            left = row.minOf { it.left },
            top = row.minOf { it.top },
            right = row.maxOf { it.right },
            bottom = row.maxOf { it.bottom },
            size = median(row.map { it.bottom - it.top }),
        )
    }

/** Sayfanın metin görünümü için okunmuş hâli. */
data class PdfPageText(
    val paragraphs: List<String>,
    /**
     * Sayfanın yazısı okunamadı (yazı tanıma çalışmadı ya da yanıt vermedi).
     * Boş sayfadan ayrı: orada "yazı yok", burada yeniden denenebilir.
     */
    val failed: Boolean = false,
    /** Paragrafların görünüşü, [paragraphs] ile aynı sırada; eksikse düz yazı. */
    val looks: List<PdfParagraphLook> = emptyList(),
) {
    companion object {
        fun of(paragraphs: List<PdfParagraph>): PdfPageText =
            PdfPageText(paragraphs.map { it.text }, looks = paragraphs.map { it.look })
    }
}

/** Paragraflarda okunacak bir şey var mı (yalnız boşluk ve noktalama değil). */
fun List<String>.hasReadableText(): Boolean = any { p -> p.any { it.isLetterOrDigit() } }

/**
 * Metin katmanı bozuk mu: harfler var ama okunacak yazı değil.
 *
 * Kodlama tablosu (ToUnicode) eksik ya da yanlış olan PDF'te harfler
 * kayık çıkıyor ("The" yerine "Wkh") ya da boşluklar kayboluyor. Latin
 * yazıda ünlüler harflerin üçte biri kadar (en sessiz harfli dillerde bile
 * beşte birden çok); kayık metinde rastgele dağılıyor. Kelimeler de çok
 * uzun çıkıyor. Öyle sayfa yazı tanımaya bırakılıyor. Latin olmayan yazı
 * (Arapça, Çince) bu ölçüye girmiyor.
 */
fun looksGarbled(paragraphs: List<String>): Boolean {
    var latin = 0
    var vowels = 0
    var other = 0
    var tokens = 0
    var tokenChars = 0
    paragraphs.forEach { paragraph ->
        paragraph.split(' ').forEach { token ->
            if (token.isNotEmpty()) {
                tokens++
                tokenChars += token.length
            }
        }
        paragraph.forEach { c ->
            if (c.isLetter()) {
                if (c.code < 0x250) {
                    latin++
                    if (c in VOWELS) vowels++
                } else {
                    other++
                }
            }
        }
    }
    if (latin < 120 || latin < other * 2) return false
    return vowels < latin * 0.19f || tokenChars > tokens * 22
}

private const val VOWELS = "aeiouyäöüıéèàùòìáíóúåæøœâêîôûAEIOUYÄÖÜİÉÈÀÙÒÌÁÍÓÚÅÆØŒÂÊÎÔÛ"

// --- Yalnız metne bakarak (eski yol) ---

private fun byText(lines: List<PdfLine>): List<PdfParagraph> {
    val clean = lines.map { it.text }.filterNot { it.isNotEmpty() && it.all { c -> c.isDigit() } }
    val lengths = clean.filter { it.isNotEmpty() }.map { it.length }.sorted()
    // Tam satırın uzunluğu: başlık ve paragraf sonları kısa, çoğunluk tam.
    val full = if (lengths.isEmpty()) 0 else lengths[(lengths.size * 4 / 5).coerceAtMost(lengths.lastIndex)]
    val out = mutableListOf<PdfParagraph>()
    val current = Styled()
    fun flush() {
        finish(current)?.let { out += PdfParagraph(it.text) }
        current.clear()
    }
    clean.forEach { line ->
        if (line.isEmpty()) {
            flush()
            return@forEach
        }
        current.joinLine(line, List(line.length) { null })
        val short = full > 0 && line.length < full * 7 / 10
        if (short && line.last() in PARAGRAPH_END) flush()
    }
    flush()
    return out
}

// --- Satırların yerine bakarak ---

/** Sayfanın gövde metninin ölçüleri; her karar bunlara göre. */
private class Body(
    /** Gövdenin yazı boyu (en çok harfin yazıldığı boy). */
    val size: Float,
    /** Gövde satırının yüksekliği. */
    val lineHeight: Float,
    /** İki gövde satırının taban çizgileri arası. */
    val pitch: Float,
    /** Tam satırın genişliği (sütun genişliği). */
    val fullWidth: Float,
    /** Gövdenin rengi (en çok harfin rengi); bilinmiyorsa null. */
    val color: Int? = null,
    /** Sayfanın harflerinin kalın payı; hep kalın sayfada kalınlık başlık demek değil. */
    val boldShare: Float = 0f,
)

private fun byGeometry(all: List<PdfLine>, source: PdfLineSource): List<PdfParagraph> {
    val body = bodyOf(all, source)
    val lines = dropRunningLines(all, body, source)
    val built = mutableListOf<StyledText>()
    val current = Styled()
    var previous: PdfLine? = null
    var listParagraph = false
    fun flush() {
        finish(current)?.let { built += it }
        current.clear()
    }
    lines.forEach { line ->
        val prev = previous
        if (prev == null || startsParagraph(prev, line, body, source, listParagraph)) {
            flush()
            current.append(line.text, line.charStyles())
            listParagraph = isListItem(prev?.text, line.text)
        } else {
            current.joinLine(line.text, line.charStyles())
        }
        previous = line
    }
    flush()
    // Kalınlıktan başlık, ancak cümle ortasında kesilmiş bir parça değilse:
    // sonraki paragraf küçük harfle sürüyorsa kalın satır gövdenin parçası.
    return built.mapIndexed { i, paragraph ->
        val cutOff = built.getOrNull(i + 1)?.let { continuesSentence(paragraph.text, it.text) } ?: false
        PdfParagraph(paragraph.text, lookOf(paragraph, body, source, cutOff))
    }
}

/**
 * Paragrafın görünüşü, sayfanın gövdesine göre.
 *
 * Başlık: yazısı gövdeden belirgin büyük (yazı tanımada boy güvenilmez,
 * orada hiç başlık yok) ya da kısa ve baştan sona kalın. Kullanıcı metin
 * görünümünde başlığın gövde yazısından ayırt edilemediğini söyledi.
 * Düzey kaba tutuluyor (iki düzey): PDF'ten çıkan boy oranı yazı tipine
 * göre oynuyor, ince ayrım yanıltıcı olurdu.
 */
private fun lookOf(paragraph: StyledText, body: Body, source: PdfLineSource, cutOff: Boolean = false): PdfParagraphLook {
    val text = paragraph.text
    val styles = paragraph.styles
    val sizes = ArrayList<Float>()
    var letters = 0
    var heavy = 0
    text.forEachIndexed { i, c ->
        if (c.isWhitespace()) return@forEachIndexed
        letters++
        val style = styles.getOrNull(i)
        if (style?.bold == true) heavy++
        style?.size?.takeIf { it > 0f }?.let { sizes += it }
    }
    if (letters == 0) return PdfParagraphLook.PLAIN
    val size = median(sizes)
    val ratio = if (size > 0f && body.size > 0f) size / body.size else 1f
    val allBold = heavy * 10 >= letters * 9
    val heading = when {
        source.sizeReliable && text.length <= HEADING_MAX_CHARS && ratio >= HEADING_1 -> 1
        source.sizeReliable && text.length <= HEADING_MAX_CHARS && ratio >= source.headingRatio -> 2
        allBold && body.boldShare < 0.6f && text.length <= BOLD_HEADING_MAX_CHARS &&
            !cutOff && !startsLowercase(text) -> 2
        else -> 0
    }
    return PdfParagraphLook(heading, spansOf(text, styles, body.color))
}

/**
 * Biçimli aralıklar: kalın, eğik ya da gövdeden başka renkli ardışık
 * harfler. Boşluk önceki harfin biçimini alıyor ki "kalın iki kelime"
 * iki ayrı aralığa bölünmesin.
 */
internal fun spansOf(text: String, styles: List<PdfRunStyle?>, bodyColor: Int?): List<PdfSpan> {
    data class Key(val bold: Boolean, val italic: Boolean, val color: Int?)
    val plain = Key(false, false, null)
    val keys = arrayOfNulls<Key>(text.length)
    var last = plain
    text.forEachIndexed { i, c ->
        keys[i] = if (c.isWhitespace()) {
            last
        } else {
            val style = styles.getOrNull(i)
            val color = style?.color?.takeIf { it != bodyColor }
            Key(style?.bold == true, style?.italic == true, color).also { last = it }
        }
    }
    val out = ArrayList<PdfSpan>()
    var start = 0
    for (i in 1..text.length) {
        if (i == text.length || keys[i] != keys[start]) {
            val key = keys[start] ?: plain
            if (key != plain) {
                // Aralığın sonundaki boşluk aralığa ait değil.
                var end = i
                while (end > start && text[end - 1].isWhitespace()) end--
                if (end > start) out += PdfSpan(start, end, key.bold, key.italic, key.color)
            }
            start = i
        }
    }
    return out
}

private fun bodyOf(lines: List<PdfLine>, source: PdfLineSource): Body {
    // Gövdenin boyu: harf sayısıyla ağırlıklı ortanca. Başlıklar ve dipnotlar
    // az harf taşıyor, gövde çok.
    val sized = lines.filter { it.size > 0f }
    val size = if (sized.isEmpty()) {
        median(lines.map { it.height })
    } else {
        val ordered = sized.sortedBy { it.size }
        val total = ordered.sumOf { it.text.length }
        var seen = 0
        ordered.first { seen += it.text.length; seen * 2 >= total }.size
    }
    fun bodyLike(line: PdfLine) = line.size <= 0f || size <= 0f ||
        abs(line.size - size) <= source.sizeTolerance * maxOf(line.size, size)
    val bodyLines = lines.filter(::bodyLike).ifEmpty { lines }
    val lineHeight = median(bodyLines.map { it.height }).coerceAtLeast(0.002f)
    val steps = lines.zipWithNext().mapNotNull { (a, b) ->
        val step = b.bottom - a.bottom
        val sameColumn = b.left < a.right && a.left < b.right
        if (bodyLike(a) && bodyLike(b) && sameColumn && step > lineHeight * 0.5f && step < lineHeight * 4f) step else null
    }
    // Alt çeyreğe yakın değer: paragraf araları da adımların içinde ve az
    // satırlı sayfada ortanca onlardan birine düşüp her satır aralığını
    // "normal" gösteriyordu.
    val pitch = if (steps.isEmpty()) lineHeight * 1.25f else steps.sorted()[steps.size * 3 / 10]
    val widths = bodyLines.map { it.width }.sorted()
    val fullWidth = widths[(widths.size * 4 / 5).coerceAtMost(widths.lastIndex)]
    // Renk ve kalınlık harf harf sayılıyor: gövdenin rengi en çok harfin rengi.
    // Rengi bilinmeyen harf de sayılıyor: yalnız renkli kelimesi bilinen
    // sayfada o renk gövdenin rengi sanılmasın.
    val colors = HashMap<Int?, Int>()
    var letters = 0
    var heavy = 0
    lines.forEach { line ->
        val styles = line.charStyles()
        line.text.forEachIndexed { i, c ->
            if (c.isWhitespace()) return@forEachIndexed
            letters++
            val style = styles[i]
            if (style?.bold == true) heavy++
            val color = style?.color
            colors[color] = (colors[color] ?: 0) + 1
        }
    }
    val color = colors.maxByOrNull { it.value }?.key
    return Body(size, lineHeight, pitch, fullWidth, color, if (letters == 0) 0f else heavy.toFloat() / letters)
}

/**
 * Sayfa numarası ve üst bilgi: sayfanın tepesinde ya da dibinde, gövdeden
 * boşlukla ayrılmış satırlar.
 *
 * Yalnız numarası olan (ya da gövdeden küçük yazılmış) üst bilgi atılıyor:
 * numarasız satır bir başlık da olabilir, onu atmaktansa ayrı paragraf
 * olarak bırakmak daha az zararlı. Gövdeden büyük yazılmış satır (bölüm
 * başlığı, "IV") hiç atılmıyor.
 */
private fun dropRunningLines(lines: List<PdfLine>, body: Body, source: PdfLineSource): List<PdfLine> {
    if (lines.size <= 1) {
        return lines.filterNot { isPageNumber(it.text) && (it.bottom <= EDGE_ZONE || it.top >= 1f - EDGE_ZONE) }
    }
    // En üstteki ve en alttaki birkaç satıra bakmak yetiyor.
    val byTop = lines.sortedBy { it.top }
    val candidates = (byTop.take(EDGE_CANDIDATES) + byTop.takeLast(EDGE_CANDIDATES)).toSet()
    // Yazı tanımada boy kaba, eşik geniş; yalnız sayfa numarası olan satır
    // orada iri çıksa da sayfa numarası.
    fun bigger(line: PdfLine) = line.size > 0f && body.size > 0f &&
        if (source.sizeReliable) line.size > body.size * 1.15f else line.size > body.size * 1.45f && !isPageNumber(line.text)
    fun inZone(line: PdfLine) = line.bottom <= EDGE_ZONE || line.top >= 1f - EDGE_ZONE
    val dropped = candidates.filter { line ->
        val bottom = line.top >= 1f - EDGE_ZONE
        if (!inZone(line) || bigger(line)) return@filter false
        // Gövdeden ayrı mı: en yakın başka satırın taban çizgisi bir satır
        // aralığından belirgin uzakta.
        val nearest = lines.asSequence()
            .filter { it !== line }
            .filterNot { it.bottom > line.top && line.bottom > it.top } // aynı hizadaki (sağ/sol üst bilgi)
            .minOfOrNull { abs(it.bottom - line.bottom) } ?: Float.MAX_VALUE
        val apart = nearest > body.pitch * 1.25f
        when {
            isPageNumber(line.text) -> apart || bottom
            !apart -> false
            hasPageNumberEnd(line.text) -> true
            source.sizeReliable && line.size > 0f && body.size > 0f && line.size < body.size * 0.88f -> true
            else -> false
        }
    }.toSet()
    // Aynı hizadaki parçalar (solda başlık, sağda numara) birlikte gidiyor.
    val rows = lines.filter { line ->
        line !in dropped && inZone(line) && !bigger(line) &&
            dropped.any { d -> sameRow(d, line) && (isPageNumber(d.text) || hasPageNumberEnd(d.text)) }
    }
    return lines.filterNot { it in dropped || it in rows }
}

private fun sameRow(a: PdfLine, b: PdfLine): Boolean = a.bottom > b.top && b.bottom > a.top

/** [line]'dan önce yeni paragraf başlıyor mu. */
private fun startsParagraph(
    prev: PdfLine,
    line: PdfLine,
    body: Body,
    source: PdfLineSource,
    listParagraph: Boolean,
): Boolean {
    // Yazı boyu değişti: başlık ile gövde, gövde ile dipnot.
    if (prev.size > 0f && line.size > 0f &&
        abs(prev.size - line.size) > source.sizeTolerance * maxOf(prev.size, line.size)
    ) return true

    // Madde işaretiyle başlayan satır yeni madde.
    if (isListItem(prev.text, line.text)) return true

    val movedUp = line.bottom < prev.top
    val sideBySide = sameRow(prev, line) && (line.left >= prev.right || line.right <= prev.left)
    // Aşağı inerken satır aralığından belirgin büyük boşluk paragraf arası.
    if (!movedUp && !sideBySide) {
        val step = line.bottom - prev.bottom
        if (step > body.pitch * GAP_FACTOR + body.lineHeight * 0.15f) return true
    }

    // Satır sonunda bölünmüş kelime paragrafı bitirmiyor.
    if (endsWithBrokenWord(prev.text)) return false

    if (prev.runs.isNotEmpty() && line.runs.isNotEmpty()) {
        // Harf harf görünüş biliniyor: baştan sona kalın satır ile kalın
        // olmayan satır arası her zaman paragraf arası. Kalın başlığın son
        // satırı uzun kalınca (tam satırın %70'inden uzun) başlık altındaki
        // gövdeyle tek paragraf oluyordu ("… [TARTIŞMALI] Ne zaman
        // kullanılır: …"). Satırın başındaki kalın etiket ("Ne zaman
        // kullanılır:") satırı kalın yapmıyor.
        // Cümle sürüyorsa (önceki satır noktalamasız bitiyor, bu satır küçük
        // harfle başlıyor) kalın ya da renkli satır gövdenin içinde: ders
        // kitaplarındaki kalın ana cümle, satıra sarılmış mavi bağlantı.
        // Bölünse kalın parça sahte başlık olur, paragraf sıraları da kayardı.
        val sentenceGoesOn = continuesSentence(prev.text, line.text)
        if (!sentenceGoesOn && body.boldShare < 0.6f && changesWeight(prev.boldShare(), line.boldShare())) return true
        // Bütün satır başka renkte (renkli başlık) ile gövde rengi arası.
        val prevInk = prev.inkColor()
        val ink = line.inkColor()
        if (!sentenceGoesOn && prevInk != null && ink != null && colorDistance(prevInk, ink) > COLOR_STEP) return true
    } else if (prev.bold != line.bold &&
        ((prev.bold && prev.width < body.fullWidth * 0.7f) || (line.bold && line.width < body.fullWidth * 0.7f))
    ) {
        // Kalın kısa satır (aynı boyda başlık) ile normal satır arası.
        return true
    }

    val rtl = isRtl(prev.text) || isRtl(line.text)
    // Girinti: paragrafın ilk satırı içeriden başlıyor. Maddenin devam
    // satırları da içeriden başlıyor (asılı girinti); orada bölünmüyor.
    if (!movedUp && !listParagraph) {
        val indent = if (rtl) prev.right - line.right else line.left - prev.left
        if (indent > body.lineHeight * 0.7f && indent < body.fullWidth * 0.3f) return true
    }

    // Kısa kalan satır: paragrafın son satırı ya da başlık.
    val short = prev.width < body.fullWidth * SHORT_LINE
    val lastChar = prev.text.last()
    if (short && lastChar in PARAGRAPH_END) return true
    if (prev.width < body.fullWidth * 0.6f && lastChar !in CONTINUES && startsLikeSentence(line.text)) return true
    return false
}

/** Biri baştan sona kalın, öteki çoğunlukla kalın değil. */
internal fun changesWeight(prevShare: Float, share: Float): Boolean =
    (prevShare >= WHOLE_BOLD && share < 0.5f) || (share >= WHOLE_BOLD && prevShare < 0.5f)

/** İki rengin kanal farklarının toplamı (0..765). */
internal fun colorDistance(a: Int, b: Int): Int =
    abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) +
        abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) +
        abs((a and 0xFF) - (b and 0xFF))

/**
 * [previous] noktalamasız bitiyor ve [next] küçük harfle başlıyor: aynı
 * cümle sürüyor. Kapanan ayraç/tırnak da cümleyi bitirmiş sayılıyor
 * ("… [TARTIŞMALI]" başlığından sonra gövde gelir).
 */
internal fun continuesSentence(previous: String, next: String): Boolean {
    val last = previous.lastOrNull { !it.isWhitespace() } ?: return false
    if (last in PARAGRAPH_END || last in CLOSERS) return false
    return startsLowercase(next)
}

/** İlk harf küçük harf mi (büyük/küçüğü olmayan yazıda hayır). */
private fun startsLowercase(text: String): Boolean =
    text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() == true

/** Satırın ilk harfi cümle başı gibi mi: büyük harf, rakam ya da büyük/küçüğü olmayan yazı (Arapça). */
private fun startsLikeSentence(text: String): Boolean {
    val first = text.firstOrNull { it.isLetterOrDigit() } ?: return false
    return first.isUpperCase() || first.isDigit() || (first.isLetter() && !first.isLowerCase())
}

/** Satır sonunda bölünmüş kelime: "keli-" (harften sonra tire) ya da yumuşak tire. */
private fun endsWithBrokenWord(text: String): Boolean {
    if (text.endsWith(SOFT_HYPHEN)) return true
    return text.length > 1 && text.last() in HYPHENS && text[text.length - 2].isLetter()
}

/**
 * Satır bir madde mi: "•", "–", "a)", "(iv)" her zaman; "2." ve "IV." yalnız
 * önceki satır cümle sonuyla bitmişse. Türkçede sıra sayısı da noktayla
 * yazılıyor ("19. yüzyılda", "2. Dünya Savaşı") ve satır başına düşen her
 * sıra sayısı paragrafı bölmesin; "A. Tversky", "C. S. Lewis" gibi baş
 * harfler de madde sayılmıyor.
 */
internal fun isListItem(previous: String?, text: String): Boolean {
    if (BULLET.containsMatchIn(text) || PAREN_MARKER.containsMatchIn(text)) return true
    if (!DOT_MARKER.containsMatchIn(text)) return false
    val end = previous?.trimEnd()?.lastOrNull() ?: return true
    return end in ".!?:;…؟"
}

/**
 * Kurulmakta olan paragraf: metni ve harf harf görünüşü. İkisi hep aynı
 * boyda tutuluyor; görünüş metne hiçbir şey eklemiyor, çıkarmıyor.
 */
private class Styled {
    val text = StringBuilder()
    val styles = ArrayList<PdfRunStyle?>()

    fun append(next: String, nextStyles: List<PdfRunStyle?>) {
        text.append(next)
        for (i in next.indices) styles += nextStyles.getOrNull(i)
    }

    fun append(c: Char, style: PdfRunStyle?) {
        text.append(c)
        styles += style
    }

    fun dropLast() {
        text.setLength(text.length - 1)
        styles.removeAt(styles.lastIndex)
    }

    fun clear() {
        text.setLength(0)
        styles.clear()
    }
}

/** Bitmiş paragraf: metni ve harf harf görünüşü. */
private class StyledText(val text: String, val styles: List<PdfRunStyle?>)

/** Paragrafın son hâli: satır sonunda kalmış yumuşak tire görünür tire oluyor. */
private fun finish(current: Styled): StyledText? {
    val raw = current.text.toString()
    val text = raw.trim()
    if (text.isEmpty()) return null
    val lead = raw.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
    val styles = current.styles.subList(lead, lead + text.length).toList()
    return StyledText(if (text.last() == SOFT_HYPHEN) text.dropLast(1) + "-" else text, styles)
}

/** Sağdan sola yazılmış satır (Arapça, İbranice): harflerinin çoğu öyle. */
internal fun isRtl(text: String): Boolean {
    var rtl = 0
    var ltr = 0
    text.forEach { c ->
        when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
        }
    }
    return rtl > ltr
}

/** Yalnız sayfa numarası: "12", "- 12 -", "xiv", "Sayfa 12", "12 / 300", "Page 3 of 9". */
internal fun isPageNumber(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty() || t.length > 24) return false
    return PAGE_NUMBER.any { it.matches(t) }
}

/** Başında ya da sonunda sayfa numarası olan üst bilgi: "24  BÖLÜM İKİ", "Kapitel 3 · 45". */
private fun hasPageNumberEnd(text: String): Boolean =
    text.length <= 90 && (NUMBER_START.containsMatchIn(text) || NUMBER_END.containsMatchIn(text))

// --- Satırları birleştirme ---

/**
 * Satırı paragrafa ekler. Satır sonunda tireyle bölünmüş kelime küçük harfle
 * sürüyorsa birleşiyor ("keli-" + "me"); büyük harfle sürüyorsa bileşik
 * kelimenin tiresi sayılıp korunuyor ("Türk- Alman"). "Ein- und Ausgang",
 * "ön- ve arka" gibi bağlaçtan önceki tire de korunuyor: kelimenin yarısı
 * değil. Yumuşak tire (U+00AD) her zaman bölünme demek.
 */
private fun Styled.joinLine(next: String, nextStyles: List<PdfRunStyle?>) {
    if (text.isEmpty()) {
        append(next, nextStyles)
        return
    }
    val last = text[text.length - 1]
    val firstWord = next.takeWhile { !it.isWhitespace() }.trimEnd(',', '.', ';', ':')
    when {
        last == SOFT_HYPHEN -> {
            dropLast()
            append(next, nextStyles)
        }
        last in HYPHENS && text.length > 1 && text[text.length - 2].isLetter() &&
            next.first().isLowerCase() && firstWord.lowercase() !in SUSPENDED_JOINERS -> {
            dropLast()
            append(next, nextStyles)
        }
        else -> {
            // Satır arası boşluk iki yanı aynı görünüşteyse onu alıyor.
            val before = styles.lastOrNull()
            append(' ', before.takeIf { it == nextStyles.firstOrNull() })
            append(next, nextStyles)
        }
    }
}

/**
 * Satırı sadeleştirir: bağlı harfler (ﬁ → fi), Arapça sunum biçimleri,
 * görünmeyen karakterler, fazla boşluk. Satır sonundaki yumuşak tire
 * birleştirme için kalıyor, satır içindekiler atılıyor (kelimeyi ikiye
 * bölüp işaretin yeniden bulunmasını bozuyorlardı).
 */
internal fun cleanLine(raw: String): String = cleanLineMapped(raw).first

/**
 * [cleanLine], her çıkan harfin ham satırdaki yeriyle: görünüş parçaları
 * temizlenmiş metne taşınabilsin diye. Eklenen harf (bağlı harfin ikinci
 * harfi) kaynağının yerini alıyor.
 */
internal fun cleanLineMapped(raw: String): Pair<String, IntArray> {
    if (raw.isEmpty()) return raw to IntArray(0)
    val trailingSoft = raw.trimEnd().endsWith(SOFT_HYPHEN)
    val out = StringBuilder(raw.length)
    val from = ArrayList<Int>(raw.length)
    fun put(text: String, index: Int) {
        out.append(text)
        repeat(text.length) { from += index }
    }
    raw.forEachIndexed { index, c ->
        when {
            c == SOFT_HYPHEN || c in INVISIBLE -> Unit
            c in LIGATURES -> put(LIGATURES.getValue(c), index)
            // Arapça sunum biçimleri (harfin kelimedeki şekli): asıl harfe.
            c in 'ﭐ'..'﷿' || c in 'ﹰ'..'﻿' ->
                put(Normalizer.normalize(c.toString(), Normalizer.Form.NFKC), index)
            c.isWhitespace() || c == ' ' -> put(" ", index)
            Character.isISOControl(c) -> Unit
            else -> put(c.toString(), index)
        }
    }
    // Art arda boşluklar teke iniyor, baştaki ve sondaki boşluk atılıyor
    // (eski " {2,}" → " " ve trim() ile birebir aynı).
    val text = StringBuilder(out.length)
    val map = ArrayList<Int>(out.length)
    out.forEachIndexed { i, c ->
        if (c == ' ' && text.isNotEmpty() && text[text.length - 1] == ' ') return@forEachIndexed
        text.append(c)
        map += from[i]
    }
    var start = 0
    var end = text.length
    while (start < end && text[start].isWhitespace()) start++
    while (end > start && text[end - 1].isWhitespace()) end--
    var result = text.substring(start, end)
    val indices = map.subList(start, end).toMutableList()
    if (trailingSoft && result.isNotEmpty() && result.last().isLetter()) {
        indices += indices.last()
        result += SOFT_HYPHEN
    }
    return result to indices.toIntArray()
}

private fun median(values: List<Float>): Float {
    if (values.isEmpty()) return 0f
    val sorted = values.sorted()
    return sorted[sorted.size / 2]
}

private const val SOFT_HYPHEN = '­'
private const val HYPHENS = "-‐"
private const val PARAGRAPH_END = ".!?:…\"”»)؟۔"

/** Cümleyi bitirmiş sayılan kapanışlar (paragraf sonu sayılmayanlar). */
private const val CLOSERS = "]}’'›"

/** Bu karakterle biten kısa satır sürüyor demek. */
private const val CONTINUES = ",;-‐­(“«„/"

/** Paragraf arası: satır aralığının bu katından büyük boşluk. */
private const val GAP_FACTOR = 1.38f

/** Tam satırın bu oranından kısa satır paragrafın son satırı olabilir. */
private const val SHORT_LINE = 0.75f

/** Sayfanın tepesinden ve dibinden bu oran üst bilgi/numara bölgesi. */
private const val EDGE_ZONE = 0.1f
private const val EDGE_CANDIDATES = 3

private val SUSPENDED_JOINERS = setOf("und", "oder", "bzw", "sowie", "and", "or", "ve", "veya", "ya", "ile", "ou", "et")

private val LIGATURES = mapOf(
    'ﬀ' to "ff", 'ﬁ' to "fi", 'ﬂ' to "fl", 'ﬃ' to "ffi", 'ﬄ' to "ffl",
    'ﬅ' to "st", 'ﬆ' to "st",
)

private val INVISIBLE = setOf('​', '﻿', '⁠', '­')

/** Satırın kalın sayılması için kalın harflerin payı. */
private const val WHOLE_BOLD = 0.9f

/** Satırı başka renkte saymak için renk farkı (kanal farklarının toplamı). */
private const val COLOR_STEP = 96

/** Gövdenin bu katı ve büyüğü büyük başlık. */
private const val HEADING_1 = 1.5f

/** Boyu yüzünden başlık sayılan paragrafın en uzun hâli; büyük yazılmış uzun alıntı başlık değil. */
private const val HEADING_MAX_CHARS = 300

/** Yalnız kalınlığı yüzünden başlık sayılan paragrafın en uzun hâli. */
private const val BOLD_HEADING_MAX_CHARS = 200

private val BULLET = Regex("^\\s*[•◦▪▫‣∙●○■□➢►\\-–—*]\\s+\\S")
private val PAREN_MARKER = Regex("^\\s*\\(?(?:\\d{1,3}|[a-z]|[ivxlc]{1,5}|[IVXLC]{1,5})\\)\\s+\\S")
/** Tek harfli Roma rakamı ("C.", "V.") baş harf olabilir ("C. S. Lewis"); yalnız iki harf ve üstü. */
private val DOT_MARKER = Regex("^\\s*(?:\\d{1,3}|[IVXLC]{2,5})\\.\\s+\\S")

private val PAGE_NUMBER = listOf(
    Regex("^[\\[(\\-–—\\s]*(?:\\d{1,4}|[٠-٩]{1,4}|[ivxlcdm]{1,7}|[IVXLCDM]{1,7})[\\])\\-–—\\s]*$"),
    Regex("^(?:page|p\\.|sayfa|s\\.|seite|pagina|página|صفحة)\\s*\\d{1,4}(?:\\s*(?:/|of|von|de|من)\\s*\\d{1,5})?$", RegexOption.IGNORE_CASE),
    Regex("^\\d{1,4}\\s*/\\s*\\d{1,5}$"),
)

private val NUMBER_START = Regex("^\\d{1,4}\\s{1,}\\S")
private val NUMBER_END = Regex("\\S\\s{1,}[|·•\\-–—]?\\s*\\d{1,4}$")

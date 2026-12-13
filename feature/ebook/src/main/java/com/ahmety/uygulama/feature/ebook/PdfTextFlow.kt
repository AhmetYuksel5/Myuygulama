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
) {
    val placed: Boolean
        get() = !left.isNaN() && !top.isNaN() && !right.isNaN() && !bottom.isNaN() &&
            right > left && bottom > top
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Satırların nereden geldiği; yazı boyunun ne kadar güvenilir olduğunu söylüyor.
 *
 * PDF'in kendi metninde boy puntodan geliyor ve aynı yazı tipinde birebir
 * aynı. Yazı tanımada boy satırın kutusundan geliyor: "acorn" ile "Kyoto"
 * aynı puntoda bile farklı yükseklikte; küçük farkı başlık saymak gövdeyi
 * satır satır bölerdi.
 */
enum class PdfLineSource(internal val sizeTolerance: Float, internal val sizeReliable: Boolean) {
    /** PDFBox: punto. */
    LAYER(0.12f, true),

    /** Android 15'in kendi metni: satır kutusu, yazı tipine göre. */
    PLATFORM(0.2f, true),

    /** Yazı tanıma: kelime kutularının yüksekliği. */
    OCR(0.38f, false),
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
fun pdfParagraphsOf(raw: List<PdfLine>, source: PdfLineSource = PdfLineSource.LAYER): List<String> {
    val lines = raw.map { it.copy(text = cleanLine(it.text)) }
    val texted = lines.filter { it.text.isNotEmpty() }
    if (texted.isEmpty()) return emptyList()
    return if (texted.all { it.placed }) byGeometry(texted, source) else byText(lines)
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
)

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

private fun byText(lines: List<PdfLine>): List<String> {
    val clean = lines.map { it.text }.filterNot { it.isNotEmpty() && it.all { c -> c.isDigit() } }
    val lengths = clean.filter { it.isNotEmpty() }.map { it.length }.sorted()
    // Tam satırın uzunluğu: başlık ve paragraf sonları kısa, çoğunluk tam.
    val full = if (lengths.isEmpty()) 0 else lengths[(lengths.size * 4 / 5).coerceAtMost(lengths.lastIndex)]
    val out = mutableListOf<String>()
    val current = StringBuilder()
    fun flush() {
        finish(current)?.let { out += it }
        current.setLength(0)
    }
    clean.forEach { line ->
        if (line.isEmpty()) {
            flush()
            return@forEach
        }
        current.joinLine(line)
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
)

private fun byGeometry(all: List<PdfLine>, source: PdfLineSource): List<String> {
    val body = bodyOf(all, source)
    val lines = dropRunningLines(all, body, source)
    val out = mutableListOf<String>()
    val current = StringBuilder()
    var previous: PdfLine? = null
    var listParagraph = false
    fun flush() {
        finish(current)?.let { out += it }
        current.setLength(0)
    }
    lines.forEach { line ->
        val prev = previous
        if (prev == null || startsParagraph(prev, line, body, source, listParagraph)) {
            flush()
            current.append(line.text)
            listParagraph = isListItem(prev?.text, line.text)
        } else {
            current.joinLine(line.text)
        }
        previous = line
    }
    flush()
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
    return Body(size, lineHeight, pitch, fullWidth)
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
    fun bigger(line: PdfLine) = source.sizeReliable && line.size > 0f && body.size > 0f && line.size > body.size * 1.15f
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

    // Kalın kısa satır (aynı boyda başlık) ile normal satır arası.
    if (prev.bold != line.bold &&
        ((prev.bold && prev.width < body.fullWidth * 0.7f) || (line.bold && line.width < body.fullWidth * 0.7f))
    ) return true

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

/** Paragrafın son hâli: satır sonunda kalmış yumuşak tire görünür tire oluyor. */
private fun finish(current: StringBuilder): String? {
    val text = current.toString().trim()
    if (text.isEmpty()) return null
    return if (text.last() == SOFT_HYPHEN) text.dropLast(1) + "-" else text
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
private fun StringBuilder.joinLine(next: String) {
    if (isEmpty()) {
        append(next)
        return
    }
    val last = this[length - 1]
    val firstWord = next.takeWhile { !it.isWhitespace() }.trimEnd(',', '.', ';', ':')
    when {
        last == SOFT_HYPHEN -> {
            setLength(length - 1)
            append(next)
        }
        last in HYPHENS && length > 1 && this[length - 2].isLetter() &&
            next.first().isLowerCase() && firstWord.lowercase() !in SUSPENDED_JOINERS -> {
            setLength(length - 1)
            append(next)
        }
        else -> append(' ').append(next)
    }
}

/**
 * Satırı sadeleştirir: bağlı harfler (ﬁ → fi), Arapça sunum biçimleri,
 * görünmeyen karakterler, fazla boşluk. Satır sonundaki yumuşak tire
 * birleştirme için kalıyor, satır içindekiler atılıyor (kelimeyi ikiye
 * bölüp işaretin yeniden bulunmasını bozuyorlardı).
 */
internal fun cleanLine(raw: String): String {
    if (raw.isEmpty()) return raw
    val trailingSoft = raw.trimEnd().endsWith(SOFT_HYPHEN)
    val out = StringBuilder(raw.length)
    raw.forEach { c ->
        when {
            c == SOFT_HYPHEN || c in INVISIBLE -> Unit
            c in LIGATURES -> out.append(LIGATURES.getValue(c))
            // Arapça sunum biçimleri (harfin kelimedeki şekli): asıl harfe.
            c in 'ﭐ'..'﷿' || c in 'ﹰ'..'﻿' ->
                out.append(Normalizer.normalize(c.toString(), Normalizer.Form.NFKC))
            c.isWhitespace() || c == ' ' -> out.append(' ')
            Character.isISOControl(c) -> Unit
            else -> out.append(c)
        }
    }
    val text = out.toString().replace(SPACES, " ").trim()
    return if (trailingSoft && text.isNotEmpty() && text.last().isLetter()) text + SOFT_HYPHEN else text
}

private fun median(values: List<Float>): Float {
    if (values.isEmpty()) return 0f
    val sorted = values.sorted()
    return sorted[sorted.size / 2]
}

private const val SOFT_HYPHEN = '­'
private const val HYPHENS = "-‐"
private const val PARAGRAPH_END = ".!?:…\"”»)؟۔"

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

private val SPACES = Regex(" {2,}")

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

package com.ahmety.uygulama.feature.ebook

import android.graphics.Bitmap
import com.ahmety.uygulama.core.designsystem.readingContext
import com.ahmety.uygulama.core.model.PdfRect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Taranmış sayfada tanınan bir kelime.
 *
 * Yerler sayfanın oranı olarak (0..1) tutuluyor, piksel olarak değil:
 * tanıma hangi çözünürlükte yapıldıysa yapılsın işaretin sayfadaki yeri
 * değişmesin diye.
 */
data class OcrWord(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Kelimenin geçtiği satırın tamamı; kelime kartındaki bağlam için. */
    val line: String,
    /**
     * Tanımanın kurduğu blok ve satır sırası. Metin görünümü satırları
     * bunlarla kuruyor: iki sütunlu taranmış sayfada aynı hizadaki iki
     * sütunun kelimeleri yüksekliğe bakılarak tek satıra toplanınca satırlar
     * birbirine karışıyordu.
     */
    val block: Int = 0,
    val row: Int = 0,
)

/**
 * Sayfa görüntüsünden yazı tanıma.
 *
 * Taranmış PDF'te sayfa baştan sona resim; içinde harf yok, dolayısıyla
 * PDF'in kendi metnine bakan yol boş dönüyor. Tek çare piksele bakmak.
 *
 * ML Kit'in Play Hizmetleri'nden çalışan sürümü kullanılıyor: tanıma
 * modeli APK'nın içinde taşınmıyor, telefonun kendi Play Hizmetleri'nden
 * geliyor. Uygulamaya eklediği birkaç yüz kilobayt yalnızca çağrı
 * katmanı. Karşılığında model ilk kullanımdan önce inmiş olmalı; inmemişse
 * çağrı hata veriyor ve bunu kullanıcıya söylüyoruz.
 *
 * Latin tanıyıcısı Türkçe için yeterli: ı, ş, ğ, ç, ö, ü Latin alfabesinin
 * parçası olarak tanınıyor.
 */
class PdfOcr : Closeable {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /** Verilen sayfa görüntüsündeki bütün kelimeler. */
    suspend fun words(bitmap: Bitmap): List<OcrWord> {
        val recognized = recognize(bitmap)
        val width = bitmap.width.toFloat().coerceAtLeast(1f)
        val height = bitmap.height.toFloat().coerceAtLeast(1f)
        var rowIndex = 0
        return buildList {
            recognized.textBlocks.forEachIndexed { blockIndex, block ->
                block.lines.forEach { line ->
                    val row = rowIndex++
                    line.elements.forEach { element ->
                        val box = element.boundingBox ?: return@forEach
                        add(
                            OcrWord(
                                text = element.text,
                                left = box.left / width,
                                top = box.top / height,
                                right = box.right / width,
                                bottom = box.bottom / height,
                                line = line.text,
                                block = blockIndex,
                                row = row,
                            ),
                        )
                    }
                }
            }
        }
    }

    /** ML Kit geri çağrıyla çalışıyor; askıya alınmış çağrıya çeviriyoruz. */
    private suspend fun recognize(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { continuation ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { continuation.resume(it) }
                .addOnFailureListener { continuation.resumeWithException(it) }
        }

    override fun close() {
        runCatching { recognizer.close() }
    }
}

/**
 * Tanınan kelimeler satır satır, **okuma sırasıyla**; her satır soldan sağa.
 *
 * Sütunlu sayfada tanımanın kendi satır ve blok sırası kullanılıyor: aynı
 * hizadaki kelimeler tek satıra toplanınca sol sütunda yapılan seçime sağ
 * sütunun kelimeleri de karışıyordu. Ötekilerde yükseklik daha güvenilir;
 * tanıma iki yana yaslı bir satırı parçalara bölebiliyor.
 */
internal fun readingRows(words: List<OcrWord>): List<List<OcrWord>> =
    if (hasColumns(words)) {
        words.groupBy { it.row }.values.map { row -> row.sortedBy { it.left } }
    } else {
        groupLines(words)
    }

/**
 * Sayfada yan yana iki metin sütunu var mı.
 *
 * Tablo hücreleri de yan yana duruyor ama az kelimeli; orada satır soldan
 * sağa okunuyor. Bu yüzden yalnız birkaç satırlık, satırı dolu bloklar.
 */
internal fun hasColumns(words: List<OcrWord>): Boolean {
    val blocks = words.groupBy { it.block }.values
        .filter { block ->
            val rows = block.distinctBy { it.row }.size
            rows >= 2 && block.size >= rows * 3
        }
        .map { block ->
            PdfRect(block.minOf { it.left }, block.minOf { it.top }, block.maxOf { it.right }, block.maxOf { it.bottom })
        }
    return blocks.indices.any { i ->
        blocks.drop(i + 1).any { b ->
            val a = blocks[i]
            val sideBySide = a.right <= b.left || b.right <= a.left
            val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
            sideBySide && overlap > 0.5f * minOf(a.bottom - a.top, b.bottom - b.top)
        }
    }
}

/**
 * Tanınan kelimeleri satırlara toplar; her satır soldan sağa sıralı.
 *
 * Aynı satır sayılmak için dikey olarak örtüşmek yetiyor: tanıma
 * kutuları harflere tam oturmuyor ve tepe noktalarını karşılaştırmak
 * aynı satırdaki kelimeleri ayırıyordu.
 */
private fun groupLines(words: List<OcrWord>): List<List<OcrWord>> {
    if (words.isEmpty()) return emptyList()
    val rows = mutableListOf<MutableList<OcrWord>>()
    words.sortedBy { it.top }.forEach { word ->
        val middle = (word.top + word.bottom) / 2
        val row = rows.lastOrNull { existing ->
            val top = existing.minOf { it.top }
            val bottom = existing.maxOf { it.bottom }
            middle in top..bottom
        }
        if (row == null) rows.add(mutableListOf(word)) else row.add(word)
    }
    return rows
        .map { row -> row.sortedBy { it.left } }
        .sortedBy { row -> row.minOf { it.top } }
}

/** Satırların çerçeveleri, okuma sırasıyla; seçim bunlara göre çiziliyor. */
internal fun ocrBands(words: List<OcrWord>): List<PdfBand> = readingRows(words).map { row ->
    PdfBand(
        left = row.minOf { it.left },
        top = row.minOf { it.top },
        right = row.maxOf { it.right },
        bottom = row.maxOf { it.bottom },
    )
}

/**
 * Seçilen kelimeler; **okuma sırasına göre**.
 *
 * Aradaki her şey değil de iki noktanın çevrelediği dikdörtgene düşen
 * kelimeler alınsaydı seçim metin gibi değil, kutu gibi davranırdı:
 * satır ortasından başlayıp aşağı sürüklerken satırların baş tarafı
 * dışarıda kalırdı. Kitapta seçim nasılsa burada da öyle — tutulan
 * kelimeden bırakılan kelimeye kadar aradaki her kelime.
 *
 * Parmak sürüklenmeden kaldırılmışsa tek kelime seçiliyor; noktanın
 * içine düştüğü kelime, yoksa en yakını — tanıma kutuları harflere tam
 * oturmuyor ve tam isabet beklemek seçimi çoğu zaman boş bırakırdı.
 */
internal fun ocrPick(
    words: List<OcrWord>,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
): PdfWord? {
    val rows = readingRows(words)
    val ordered = rows.flatten()
    if (ordered.isEmpty()) return null

    val tap = kotlin.math.abs(endX - startX) < POINT_SIZE &&
        kotlin.math.abs(endY - startY) < POINT_SIZE

    val chosen = if (tap) {
        val nearest = ordered.minByOrNull { ocrGap(it, startX, startY) } ?: return null
        if (ocrGap(nearest, startX, startY) > OCR_NEAR) return null
        listOf(nearest)
    } else {
        val a = ocrIndexNear(ordered, startX, startY) ?: return null
        val b = ocrIndexNear(ordered, endX, endY) ?: return null
        // İki uç da yazıdan uzaksa ve parmak az oynadıysa bu da bir dokunuş;
        // uzaktaki kelime seçilmesin. En yakın kelime parmak titreyince
        // yanındakine geçebiliyor, o yüzden aynı kelime şartı yetmiyor.
        val far = minOf(ocrGap(ordered[a], startX, startY), ocrGap(ordered[b], endX, endY)) > OCR_NEAR
        if (far && (a == b || kotlin.math.hypot(endX - startX, endY - startY) < OCR_NEAR)) return null
        ordered.subList(minOf(a, b), maxOf(a, b) + 1)
    }
    if (chosen.isEmpty()) return null

    // Tanınan kelimelerde satır sonu yok ama boşluk olabiliyor;
    // tirelemeyi burada birleştirmiyoruz, OCR'da tire gerçek tiredir.
    val text = chosen.joinToString(" ") { it.text }
        .replace(Regex("\\s+"), " ")
        .trim()
    if (text.isBlank()) return null

    // Satır satır: tek çerçeve iki satırlık seçimde seçilmemiş kelimeleri
    // de boyuyordu. [chosen] okuma sırasında, satırları ardışık.
    val picked = java.util.IdentityHashMap<OcrWord, Unit>()
    chosen.forEach { picked[it] = Unit }
    val lines = rows.mapNotNull { row ->
        row.filter { picked.containsKey(it) }.takeIf { it.isNotEmpty() }?.let { part ->
            PdfRect(part.minOf { it.left }, part.minOf { it.top }, part.maxOf { it.right }, part.maxOf { it.bottom })
        }
    }

    return PdfWord(
        text = text,
        left = chosen.minOf { it.left },
        top = chosen.minOf { it.top },
        right = chosen.maxOf { it.right },
        bottom = chosen.maxOf { it.bottom },
        // Bağlam yalnız seçilen satırlardan değil sayfanın tamamından
        // çıkarılıyor: cümle satır sonunda bitmiyor.
        context = readingContext(
            flowText(rows.map { row -> row.joinToString(" ") { it.text } }),
            text,
        ).take(PdfPages.MAX_CONTEXT),
        lines = lines,
    )
}

/**
 * Noktaya karşılık gelen kelimenin sırası.
 *
 * Satır önce geliyor: parmak satırın sağ ucunu geçtiğinde bir alttaki
 * satırın başındaki kelime değil, o satırın son kelimesi seçilmeli.
 */
internal fun ocrIndexNear(ordered: List<OcrWord>, x: Float, y: Float): Int? {
    val onRow = ordered.withIndex().filter { y >= it.value.top && y <= it.value.bottom }
    if (onRow.isNotEmpty()) {
        return onRow.minByOrNull { maxOf(it.value.left - x, 0f, x - it.value.right) }?.index
    }
    return ordered.indices.minByOrNull { i ->
        val word = ordered[i]
        val dy = maxOf(word.top - y, 0f, y - word.bottom)
        val dx = maxOf(word.left - x, 0f, x - word.right)
        dy * 4f + dx
    }
}

/** Noktanın kelime kutusuna uzaklığı; kutunun içindeyse sıfır. */
internal fun ocrGap(word: OcrWord, x: Float, y: Float): Float {
    val dx = maxOf(word.left - x, 0f, x - word.right)
    val dy = maxOf(word.top - y, 0f, y - word.bottom)
    return kotlin.math.hypot(dx, dy)
}

/**
 * Satırları akan bir metne çevirir.
 *
 * PDF'te her satır ayrı bir parça olarak geliyor; olduğu gibi
 * birleştirilirse cümle satır sonunda kesiliyor. Satır sonu paragraf
 * sonu değil — nokta yoksa cümle devam ediyor.
 *
 * Satır sonundaki tire de birleştiriliyor: bir kelime satır sonunda
 * "keli-" ve "me" diye ikiye bölünmüş olabiliyor.
 */
private fun flowText(parts: List<String>): String = buildString {
    parts.flatMap { it.split('\n') }.forEach { raw ->
        val piece = raw.replace(Regex("\\s+"), " ").trim()
        if (piece.isEmpty()) return@forEach
        when {
            isEmpty() -> append(piece)
            endsWith("-") -> {
                setLength(length - 1)
                append(piece)
            }

            else -> append(' ').append(piece)
        }
    }
}

/** Bundan küçük bir aralık sürükleme değil, tek dokunuş sayılıyor. */
private const val POINT_SIZE = 0.01f

/** Kelimenin bu kadar yakınına basmak yetiyor; ötesi boş yer. */
internal const val OCR_NEAR = 0.05f

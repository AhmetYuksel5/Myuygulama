package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.phrasalWordsAt
import android.graphics.Bitmap
import androidx.annotation.RequiresApi
import com.ahmety.uygulama.core.designsystem.readingContext
import com.ahmety.uygulama.core.designsystem.snapToPageWords
import com.ahmety.uygulama.core.model.PdfRect
import com.ahmety.uygulama.core.designsystem.completeCutWords
import android.os.Build
import android.graphics.pdf.models.selection.SelectionBoundary
import android.graphics.Point
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.RectF
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import java.io.Closeable
import java.io.File

/**
 * Sayfanın kırpılacak çerçevesi; oranlar (0..1).
 *
 * Belgenin tamamı için bir kez hesaplanıyor: sayfa başına ayrı hesaplansa
 * bölüm başlıkları gibi seyrek sayfalarda çerçeve değişir ve metnin boyu
 * sayfadan sayfaya oynardı.
 */
data class PdfCrop(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0.05f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.05f)

    companion object {
        val FULL = PdfCrop(0f, 0f, 1f, 1f)
    }
}

/**
 * Sayfada dokunulan kelime: metni, sayfadaki yeri (oran) ve içinde geçtiği
 * metin bloğu.
 */
data class PdfWord(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Kelimenin geçtiği blok; kelime kartındaki bağlam cümlesi için. */
    val context: String,
    /** Satır satır dikdörtgenler; boşsa tek çerçeve (left/top/right/bottom). */
    val lines: List<PdfRect> = emptyList(),
) {
    /** İşaret olarak çizilecek dikdörtgenler. */
    val rects: List<PdfRect>
        get() = lines.ifEmpty { listOf(PdfRect(left, top, right, bottom)) }
}

/** Bir sayfanın en-boy oranı; yerleşim resim gelmeden önce yerini bilsin diye. */
data class PdfPageSize(val width: Int, val height: Int) {
    val ratio: Float get() = if (height > 0) width.toFloat() / height else 0.7f
}

/**
 * Sayfadaki bir metin satırının çerçevesi; oranlar (0..1).
 *
 * Seçimi metin gibi göstermek için gerekiyor: parmakla çizilen dikdörtgen
 * değil, satır satır şeritler. Kitapta seçim böyle görünüyor.
 */
data class PdfBand(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * İki nokta arasındaki seçimin şeritleri.
 *
 * Metin seçimi dikdörtgen değil: ilk satır tutulan yerden satır sonuna,
 * aradaki satırlar baştan sona, son satır satır başından bırakılan yere
 * kadar. Kitaptaki seçimin biçimi bu; PDF'te de aynısı çizilsin diye
 * burada hesaplanıyor.
 *
 * [lines] okuma sırasında gelmeli. Burada yukarıdan aşağı yeniden
 * sıralanınca iki sütunlu sayfada iki sütun birden boyanıyordu.
 */
fun selectionBands(
    lines: List<PdfBand>,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    edges: ClosedFloatingPointRange<Float> = 0.04f..0.96f,
): List<PdfBand> {
    if (lines.isEmpty()) return guessedBands(startX, startY, endX, endY, edges)
    val first = lineIndexAt(lines, startX, startY)
    val last = lineIndexAt(lines, endX, endY)

    // Parmağın hangi sırayla gittiği önemli değil; seçim yukarıdan aşağı.
    val forward = first <= last
    val from = if (forward) first else last
    val to = if (forward) last else first
    val fromX = if (forward) startX else endX
    val toX = if (forward) endX else startX

    if (from == to) {
        val line = lines[from]
        return listOf(
            line.copy(
                left = minOf(fromX, toX).coerceIn(line.left, line.right),
                right = maxOf(fromX, toX).coerceIn(line.left, line.right),
            ),
        )
    }
    return buildList {
        add(lines[from].let { it.copy(left = fromX.coerceIn(it.left, it.right)) })
        for (i in from + 1 until to) add(lines[i])
        add(lines[to].let { it.copy(right = toX.coerceIn(it.left, it.right)) })
    }
}

/**
 * Satır çerçeveleri henüz yokken çizilen tahmini seçim.
 *
 * Çerçeveler taranmış sayfada yazı tanımayı bekliyor ve o bir saniye
 * boyunca hiçbir şey çizilmiyordu: parmak sürüklenirken ne sayfada ne
 * büyüteçte neyin seçildiği görünüyordu. Tahmin gerçeğin yerine geçmiyor,
 * çerçeveler gelir gelmez onların yerini alıyor; ama bir şey görmek hiçbir
 * şey görmemekten iyi.
 *
 * Biçim yine metin seçimi biçimi — parmağın dikdörtgeni değil: tek satırda
 * iki nokta arası, çok satırda ilk satır sağa kadar, aradakiler baştan
 * sona, son satır soldan bırakılan yere.
 */
private fun guessedBands(
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    edges: ClosedFloatingPointRange<Float>,
): List<PdfBand> {
    val half = GUESSED_LINE / 2f
    val downward = startY <= endY
    val topY = if (downward) startY else endY
    val bottomY = if (downward) endY else startY
    val topX = (if (downward) startX else endX).coerceIn(edges)
    val bottomX = (if (downward) endX else startX).coerceIn(edges)

    if (bottomY - topY <= GUESSED_LINE) {
        return listOf(
            PdfBand(
                left = minOf(topX, bottomX),
                top = topY - half,
                right = maxOf(topX, bottomX),
                bottom = topY + half,
            ),
        )
    }
    return listOf(
        PdfBand(topX, topY - half, edges.endInclusive, topY + half),
        PdfBand(edges.start, topY + half, edges.endInclusive, bottomY - half),
        PdfBand(edges.start, bottomY - half, bottomX, bottomY + half),
    ).filter { it.right > it.left && it.bottom > it.top }
}

/**
 * Tahmini satır yüksekliği, sayfanın oranı olarak.
 *
 * Gövde metninde bir sayfaya kabaca kırk satır düşüyor; şerit satırdan
 * kalın olursa üsttekini de boyuyormuş gibi görünüyor.
 */
private const val GUESSED_LINE = 0.024f

/** Noktanın düştüğü satır; hiçbirinin içinde değilse en yakını. */
internal fun lineIndexAt(ordered: List<PdfBand>, x: Float, y: Float): Int {
    val inside = ordered.indexOfFirst { y >= it.top && y <= it.bottom }
    if (inside >= 0) {
        // Aynı hizada birden çok şerit olabilir (iki sütun); yataya da bak.
        val sameRow = ordered.withIndex().filter { y >= it.value.top && y <= it.value.bottom }
        return sameRow.minByOrNull { (_, band) ->
            maxOf(band.left - x, 0f, x - band.right)
        }?.index ?: inside
    }
    return ordered.indices.minByOrNull { i ->
        val band = ordered[i]
        val dy = maxOf(band.top - y, 0f, y - band.bottom)
        val dx = maxOf(band.left - x, 0f, x - band.right)
        dy * 4f + dx
    } ?: 0
}

/**
 * Taranmış sayfada seçimin sonucu.
 *
 * Üç ayrı durum var ve kullanıcıya söylenecekleri farklı: kelime bulundu,
 * sayfada yazı tanınmadı, tanıma hiç çalıştırılamadı.
 */
sealed interface OcrOutcome {
    data class Word(val word: PdfWord) : OcrOutcome

    /** Tanıma çalıştı ama seçilen yerde kelime yok. */
    data object Empty : OcrOutcome

    /** Tanıma çalıştırılamadı; çoğunlukla model henüz inmemiş olur. */
    data class Failed(val message: String) : OcrOutcome
}

/**
 * PDF sayfalarını resme çevirir.
 *
 * Metne iki ayrı yoldan varılıyor: Android 15 ile gelen kendi metin
 * katmanı, o yoksa sayfa görüntüsünden yazı tanıma.
 *
 * `PdfRenderer` aynı anda tek sayfa açılmasına izin veriyor ve iş
 * parçacığı güvenli değil; bütün çizimler tek bir kilidin arkasından
 * geçiyor.
 */
class PdfPages private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {

    private val mutex = Mutex()

    /**
     * OCR'ın kendi kilidi. Sayfa çizmenin kilidiyle aynı olamaz: tanıma
     * önce sayfayı çizdiriyor, tek kilit olsaydı kendini bekleyip
     * kilitlenirdi.
     */
    private val ocrMutex = Mutex()

    private val ocr = PdfOcr()

    /** Tanınan sayfalar. Aynı sayfada ikinci seçim beklemesin diye. */
    private val ocrCache = LinkedHashMap<Int, List<OcrWord>>()

    private val bandMutex = Mutex()

    /** Sayfaların satır çerçeveleri; seçimi çizerken kullanılıyor. */
    private val bandCache = LinkedHashMap<Int, PageBands>()

    /** Satır çerçeveleri; [fromText]: PDF'in kendi metninden (yazı tanımadan değil). */
    private class PageBands(val bands: List<PdfBand>, val fromText: Boolean)

    /** Bir kez okunuyor: kapanmış belgeye sormak hata fırlatıyor. */
    val pageCount: Int = renderer.pageCount

    /** Dosyanın kaba kimliği; saklı çerçeve başka bir belgeye uygulanmasın. */
    val fingerprint: String = "${descriptor.statSize}_$pageCount"

    /** Okuyucudan çıkıldı: sıradaki sayfa işleri bırakılıyor, kilit hemen boşalsın. */
    @Volatile
    private var closed = false

    /**
     * Sayfa ölçüleri. Bir kez okunuyor: yerleşim, sayfa çizilmeden önce
     * ne kadar yer tutacağını bilmezse liste kaydırırken zıplıyor.
     */
    suspend fun sizes(): List<PdfPageSize> = mutex.withLock {
        withContext(Dispatchers.IO) {
            var last = PdfPageSize(595, 842)
            // Sayfa sayfa: bozuk tek bir sayfa eskiden bütün listeyi boşaltıyor,
            // belge hiç sayfası yokmuş gibi açılıyordu. Açılamayan sayfa
            // önceki sayfanın ölçüsünü alıyor.
            (0 until pageCount).map { index ->
                if (closed) return@map last
                runCatching {
                    renderer.openPage(index).use { page -> PdfPageSize(page.width, page.height) }
                }.getOrNull()
                    ?.takeIf { it.width > 0 && it.height > 0 }
                    ?.also { last = it }
                    ?: last
            }
        }
    }

    /**
     * Sayfadaki metne erişilebiliyor mu.
     *
     * PDF'in metnini okumak Android 15 ile geldi (`getTextContents`,
     * `selectContent`). Daha eski sürümlerde sayfa yalnızca resim; kelimeye
     * dokunmanın karşılığı yok.
     */
    val textSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

    /**
     * Verilen noktadaki kelime.
     *
     * Nokta sayfanın oranı olarak geliyor (0..1), böylece yakınlaştırma ve
     * kırpma çağıranın işi olarak kalıyor. Platformun kendi seçimi
     * kullanılıyor: başlangıç ve bitiş sınırı aynı noktaysa o noktadaki
     * kelime seçiliyor — okuyucuların çift dokunuşla yaptığı şey.
     */
    suspend fun wordAt(index: Int, xFraction: Float, yFraction: Float): PdfWord? =
        selection(index, xFraction, yFraction, xFraction, yFraction)

    /**
     * İki nokta arasındaki metin.
     *
     * Aynı noktayı iki kez verirsen o noktadaki kelime seçiliyor; farklı
     * noktalar verirsen aradaki her şey. Parmağı basılı tutup sürüklemek
     * bunu kullanıyor.
     */
    suspend fun selection(
        index: Int,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
    ): PdfWord? {
        if (!textSupported) return null
        return mutex.withLock {
            if (closed) return null
            withContext(Dispatchers.IO) {
                runCatching { readSelection(index, startX, startY, endX, endY) }.getOrNull()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun readSelection(
        index: Int,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
    ): PdfWord? =
        renderer.openPage(index).use { page ->
            fun boundaryAt(x: Float, y: Float) = SelectionBoundary(
                Point(
                    (x * page.width).toInt().coerceIn(0, page.width - 1),
                    (y * page.height).toInt().coerceIn(0, page.height - 1),
                ),
            )
            val selection = page.selectContent(
                boundaryAt(startX, startY),
                boundaryAt(endX, endY),
            ) ?: return null

            val contents = selection.selectedTextContents
            // Parçalar yerlerine bakılarak birleştiriliyor: bitişikse
            // araya boşluk konmuyor. PDF'te bir kelime yazı tipi
            // ayarlamaları yüzünden birden çok parçaya bölünebiliyor —
            // "typeface" bu belgede "typefac" ve "e" diye duruyor — ve her
            // parça sınırına boşluk konursa kelime ikiye ayrılıyor.
            val cut = flowPieces(contents.map { it.asPiece() })
            if (cut.isBlank()) return null
            val pageText = runCatching { flowPieces(page.textContents.map { it.asPiece() }) }
                .getOrDefault("")

            // Platform iki nokta arasını harf harf seçiyor. Uçlar kelimeye
            // oturtulmaya çalışılıyor ama o kutular parmak kalkmadan
            // gelmezse ham parmak noktası gidiyordu ve kutuya
            // "rırken … ba" gibi yarım kelimeler düşüyordu. Bu yüzden
            // sonuç burada, metin olarak tamamlanıyor: önce sayfanın
            // metnindeki yerinden, olmazsa uçlardaki kelimelerden.
            val text = snapToPageWords(cut, pageText)
                ?: completeCutWords(
                    cut,
                    listOf(wordTextAt(page, startX, startY), wordTextAt(page, endX, endY)),
                )
            if (text.isBlank()) return null

            val rects = contents.flatMap { it.bounds }
            if (rects.isEmpty()) return null
            val left = rects.minOf { it.left } / page.width
            val top = rects.minOf { it.top } / page.height
            val right = rects.maxOf { it.right } / page.width
            val bottom = rects.maxOf { it.bottom } / page.height
            // Satır satır: tek çerçeve iki satırlık seçimde ilk satırın
            // başından başlıyor ve seçilmemiş kelimeleri de boyuyordu.
            val lines = groupIntoLines(
                rects.map {
                    PdfRect(
                        it.left / page.width,
                        it.top / page.height,
                        it.right / page.width,
                        it.bottom / page.height,
                    )
                },
            )

            // Bağlam: kelimenin geçtiği cümle. Bloğun tamamı değil —
            // PDF'te bir blok bazen bütün sayfa oluyor ve kart okunmaz
            // hâle geliyordu. Kural kitaptakiyle aynı.
            //
            // Sayfanın metni önce tek bir akan metne çevriliyor. Yalnız
            // kelimenin bulunduğu parçaya bakılsaydı cümle satır sonunda
            // kesilirdi: PDF'te satır sonu paragraf sonuyla aynı görünüyor,
            // oysa nokta yoksa cümle devam ediyor.
            val context = runCatching {
                readingContext(pageText, text).take(MAX_CONTEXT)
            }.getOrDefault("")

            PdfWord(
                text = text,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                context = context.take(MAX_CONTEXT),
                lines = lines,
            )
        }

    /**
     * Verilen noktadaki kelimenin çerçevesi.
     *
     * Seçim başlarken gerekiyor: kelimenin ortasından tutulsa bile seçim
     * kelimenin başından başlamalı. Bırakırken böyle bir zorunluluk yok —
     * nerede bırakıldıysa orası.
     *
     * [held]: parmağın ilk değdiği yer. Orada kelime yakında olmalı; boş
     * kenara ya da resme basınca sayfanın öbür ucundaki kelime seçiliyordu.
     * Sürüklerken sınır yok: parmak satır dışına taşınca en yakın kelime.
     */
    suspend fun wordBoxAt(index: Int, x: Float, y: Float, held: Boolean = false): PdfBand? {
        if (textSupported) {
            textWordBox(index, x, y)?.let { return it }
            val page = pageBands(index)
            if (page.fromText) {
                // Sayfanın kendi metni var, nokta boşluğa düşmüş: en yakın
                // satırın o hizadaki kelimesi. Yazı tanımaya gerek yok.
                val line = page.bands.getOrNull(lineIndexAt(page.bands, x, y)) ?: return null
                val dx = maxOf(line.left - x, 0f, x - line.right)
                val dy = maxOf(line.top - y, 0f, y - line.bottom)
                if (held && kotlin.math.hypot(dx, dy) > OCR_NEAR) return null
                val inset = (line.right - line.left) * 0.01f
                return textWordBox(
                    index,
                    x.coerceIn(line.left + inset, line.right - inset),
                    (line.top + line.bottom) / 2f,
                )
            }
        }
        // Metinden gelmediyse sayfa taranmış demektir. Tanıma seçim için
        // zaten gerekiyor, burada yapılması boşa gitmiyor.
        val ordered = readingRows(ocrWords(index).getOrDefault(emptyList())).flatten()
        val word = ordered.getOrNull(ocrIndexNear(ordered, x, y) ?: return null) ?: return null
        if (held && ocrGap(word, x, y) > OCR_NEAR) return null
        return PdfBand(word.left, word.top, word.right, word.bottom)
    }

    /**
     * [held] bir öbek fiilin parçasıysa öbeğin ilk ve son kelimesi ("give" → "give … up"), değilse
     * null. Metni olan sayfada komşu kelimeler aynı satırda aranıyor, taranmışta sıradaki kelimeler.
     */
    suspend fun phrasalSpan(index: Int, held: PdfBand): Pair<PdfBand, PdfBand>? {
        val x = (held.left + held.right) / 2f
        val y = (held.top + held.bottom) / 2f
        if (textSupported && pageBands(index).fromText) return textPhrasalSpan(index, held)
        val ordered = readingRows(ocrWords(index).getOrDefault(emptyList())).flatten()
        val span = phrasalWordsAt(ordered.map { it.text }, ocrIndexNear(ordered, x, y) ?: return null) ?: return null
        fun band(w: OcrWord) = PdfBand(w.left, w.top, w.right, w.bottom)
        return band(ordered[span.first]) to band(ordered[span.last])
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private suspend fun textPhrasalSpan(index: Int, held: PdfBand): Pair<PdfBand, PdfBand>? {
        val y = (held.top + held.bottom) / 2f
        val step = (held.bottom - held.top) * 0.3f
        /** Yandaki kelime: satır boyu kadar uzağa kadar bakılıyor, ötesi başka sütun. */
        suspend fun beside(from: PdfBand, right: Boolean): PdfBand? {
            for (n in 1..5) {
                val x = if (right) from.right + step * n else from.left - step * n
                if (x !in 0f..1f) return null
                val box = textWordBox(index, x, y) ?: continue
                if (if (right) box.left >= from.right - step else box.right <= from.left + step) return box
            }
            return null
        }
        val boxes = ArrayDeque<PdfBand>().apply { add(held) }
        var at = 0
        while (at < PHRASAL_REACH) {
            boxes.addFirst(beside(boxes.first(), right = false) ?: break)
            at++
        }
        while (boxes.size < at + 1 + PHRASAL_REACH) boxes.addLast(beside(boxes.last(), right = true) ?: break)
        val texts = boxes.map { b -> selection(index, (b.left + b.right) / 2f, y, (b.left + b.right) / 2f, y)?.text.orEmpty() }
        val span = phrasalWordsAt(texts, at) ?: return null
        return boxes[span.first] to boxes[span.last]
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private suspend fun textWordBox(index: Int, x: Float, y: Float): PdfBand? =
        mutex.withLock {
            if (closed) return null
            withContext(Dispatchers.IO) {
                runCatching {
                    renderer.openPage(index).use { page ->
                        val box = wordRect(page, x * page.width, y * page.height)
                            ?: return@use null
                        // Bitişik parçalar da kelimeye dahil: PDF'te bir
                        // kelime birden çok parçaya bölünmüş olabiliyor ve
                        // platform her parçayı ayrı kelime sayıyor. Bu
                        // olmadan "typeface" seçilirken "typefac"ta
                        // duruyordu.
                        grow(page, box)
                        PdfBand(
                            left = box.left / page.width,
                            top = box.top / page.height,
                            right = box.right / page.width,
                            bottom = box.bottom / page.height,
                        )
                    }
                }.getOrNull()
            }
        }

    /** Noktadaki kelimenin metni (nokta sayfanın oranı olarak); yoksa boş. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun wordTextAt(page: PdfRenderer.Page, x: Float, y: Float): String = runCatching {
        val point = SelectionBoundary(
            Point(
                (x * page.width).toInt().coerceIn(0, page.width - 1),
                (y * page.height).toInt().coerceIn(0, page.height - 1),
            ),
        )
        page.selectContent(point, point)
            ?.selectedTextContents
            ?.joinToString("") { it.text }
            .orEmpty()
    }.getOrDefault("")

    /** Noktadaki kelimenin çerçevesi; sayfa pikselinde. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun wordRect(page: PdfRenderer.Page, x: Float, y: Float): RectF? {
        val point = SelectionBoundary(
            Point(
                x.toInt().coerceIn(0, page.width - 1),
                y.toInt().coerceIn(0, page.height - 1),
            ),
        )
        // Başlangıç ve bitiş aynı nokta: platform o noktadaki kelimeyi
        // seçiyor. Bize gereken de o kelimenin yeri.
        val rects = page.selectContent(point, point)
            ?.selectedTextContents
            ?.flatMap { it.bounds }
            .orEmpty()
        if (rects.isEmpty()) return null
        return RectF(
            rects.minOf { it.left },
            rects.minOf { it.top },
            rects.maxOf { it.right },
            rects.maxOf { it.bottom },
        )
    }

    /**
     * Çerçeveyi iki yanındaki bitişik parçalara genişletir.
     *
     * Kutunun hemen sağına ve soluna bakılıyor; oradaki parça araya boşluk
     * girmeden bitişikse kelimenin parçası sayılıp içeri alınıyor. Sayfa
     * zaten açık olduğu için bu birkaç ek sorgudan ibaret.
     */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun grow(page: PdfRenderer.Page, box: RectF) {
        val middle = box.centerY()

        // Bitişik olmayan ilk parçada duruluyor; devam etmenin anlamı yok
        // ve her deneme sayfaya bir sorgu daha demek.
        var merges = 0
        while (merges < MAX_MERGE) {
            val next = wordRect(page, box.right + PROBE, middle) ?: break
            if (next.right <= box.right + PROBE || !joined(box, next)) break
            box.right = next.right
            box.top = minOf(box.top, next.top)
            box.bottom = maxOf(box.bottom, next.bottom)
            merges++
        }

        merges = 0
        while (merges < MAX_MERGE) {
            val previous = wordRect(page, box.left - PROBE, middle) ?: break
            if (previous.left >= box.left - PROBE || !joined(previous, box)) break
            box.left = previous.left
            box.top = minOf(box.top, previous.top)
            box.bottom = maxOf(box.bottom, previous.bottom)
            merges++
        }
    }

    /**
     * Sayfadaki metin satırlarının çerçeveleri.
     *
     * Seçimi metin gibi çizebilmek için gerekiyor. Önce PDF'in kendi metin
     * yerleşimi deneniyor — anında geliyor; yoksa tanınan kelimeler
     * satırlara toplanıyor.
     */
    suspend fun lines(index: Int): List<PdfBand> = pageBands(index).bands

    private suspend fun pageBands(index: Int): PageBands = bandMutex.withLock {
        bandCache[index]?.let { return@withLock it }

        val fromText = if (textSupported) textBands(index) else emptyList()
        val page = if (fromText.isNotEmpty()) {
            PageBands(fromText, fromText = true)
        } else {
            // Tanıma çalışmadıysa saklanmıyor: model indikten sonra da bu
            // sayfada seçim tahmini şeritlerle çiziliyordu.
            val words = ocrWords(index).getOrElse { return@withLock PageBands(emptyList(), fromText = false) }
            PageBands(ocrBands(words), fromText = false)
        }

        bandCache[index] = page
        while (bandCache.size > BAND_CACHE) {
            bandCache.remove(bandCache.keys.first())
        }
        page
    }

    /**
     * Dil kararı için ilk sayfaların metni; metni okunamayan sayfada boş.
     *
     * Birkaç sayfa yetiyor: kapak ve içindekiler sayfasında az yazı
     * oluyor, ondan sonrası metnin kendisi.
     */
    suspend fun textSample(maxPages: Int = 6, maxChars: Int = 8000): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // Android 15 öncesinde PDF'in metni okunamıyor (metin kütüphanesi
            // uygulamayı ~1 MB büyüttüğü için çıkarıldı); dil kararı verilmiyor.
            return ""
        }
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                buildString {
                    for (index in 0 until minOf(maxPages, pageCount)) {
                        if (closed) break
                        runCatching {
                            renderer.openPage(index).use { page ->
                                append(flowPieces(page.textContents.map { it.asPiece() })).append(' ')
                            }
                        }
                        if (length >= maxChars) break
                    }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private suspend fun textBands(index: Int): List<PdfBand> = mutex.withLock {
        if (closed) return emptyList()
        withContext(Dispatchers.IO) {
            runCatching {
                renderer.openPage(index).use { page ->
                    val width = page.width.toFloat().coerceAtLeast(1f)
                    val height = page.height.toFloat().coerceAtLeast(1f)
                    page.textContents
                        .flatMap { it.bounds }
                        .map {
                            PdfBand(
                                left = it.left / width,
                                top = it.top / height,
                                right = it.right / width,
                                bottom = it.bottom / height,
                            )
                        }
                        .filter { it.right > it.left && it.bottom > it.top }
                        .sortedWith(compareBy({ it.top }, { it.left }))
                }
            }.getOrDefault(emptyList())
        }
    }

    /** Metin görünümü için okunmuş sayfalar; aynı sayfaya dönünce yeniden okunmasın. */
    private val textCache = LinkedHashMap<Int, PdfPageText>()

    /**
     * Sayfanın metni, paragraf paragraf: metin görünümü için.
     *
     * Kullanıcı küçük yazılı PDF'i yakınlaştırmadan büyük okumak istedi
     * (yakınlaştırınca satırlar ekrandan taşıyor, yana kaydırmak gerekiyor).
     * Sayfanın metni kitap gibi akıtılıp okuyucunun yazı boyutuyla
     * gösteriliyor.
     *
     * Üç kaynak, sırayla: Android 15'in kendi metni, PDF'in metin katmanı
     * (PDFBox; Android 15 öncesinde asıl yol), en son sayfanın görüntüsünden
     * yazı tanıma (taranmış sayfa). Hiçbir yol hata fırlatmıyor; okunamayan
     * sayfa [PdfPageText.failed] ile dönüyor ve ön belleğe girmiyor, sonra
     * yeniden denenebiliyor.
     */
    suspend fun pageText(index: Int): PdfPageText {
        cachedText(index)?.let { return it }
        // Son güvence: bozuk bir sayfa ya da kapanmış belge (okuyucudan
        // çıkılırken) uygulamayı düşürmesin, sayfa "okunamadı" olsun.
        // Paragraf kurmak ana iş parçacığında yapılmıyor: çağıran (metin
        // görünümünün sayfası) ana iş parçacığında, binlerce satırlık bir
        // sayfa okuyucuyu bir an dondurabilirdi.
        val result = try {
            withContext(Dispatchers.Default) { readPageText(index) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            PdfPageText(emptyList(), failed = true)
        }
        if (!result.failed) {
            synchronized(textCache) {
                textCache[index] = result
                while (textCache.size > TEXT_CACHE) textCache.remove(textCache.keys.first())
            }
        }
        return result
    }

    /** Daha önce okunmuş sayfa, beklemeden; okunmadıysa null. */
    fun cachedText(index: Int): PdfPageText? = synchronized(textCache) { textCache[index] }

    private suspend fun readPageText(index: Int): PdfPageText {
        if (index !in 0 until pageCount) return PdfPageText(emptyList())
        // Bozuk görünen metin yine de saklanıyor: yazı tanıma çalışmazsa
        // hiç yoktan iyi.
        var garbled: PdfPageText? = null
        if (textSupported) {
            val page = PdfPageText.of(pdfPageOf(textLines(index), PdfLineSource.PLATFORM))
            if (page.paragraphs.hasReadableText()) {
                if (!looksGarbled(page.paragraphs)) return page
                garbled = page
            }
        }
        // Metin katmanı yok, boş ya da bozuk: taranmış sayfa gibi görüntüden okunuyor.
        val words = ocrWords(index).getOrElse {
            return garbled ?: PdfPageText(emptyList(), failed = true)
        }
        val recognized = PdfPageText.of(pdfPageOf(ocrLines(words), PdfLineSource.OCR))
        return if (recognized.paragraphs.hasReadableText() || garbled == null) recognized else garbled
    }

    /**
     * Android 15'in kendi metninden satırlar. Her parçanın satırları ve satır
     * çerçeveleri ayrı geliyor; sayıları tutuyorsa satırın yeri de biliniyor,
     * tutmuyorsa paragraf yalnız metne bakılarak kuruluyor.
     */
    private suspend fun textLines(index: Int): List<PdfLine> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return emptyList()
        return mutex.withLock {
            if (closed) return emptyList()
            withContext(Dispatchers.IO) {
                runCatching {
                    renderer.openPage(index).use { page ->
                        val width = page.width.toFloat().coerceAtLeast(1f)
                        val height = page.height.toFloat().coerceAtLeast(1f)
                        page.textContents.flatMap { content ->
                            val parts = content.text.split('\n')
                            val bounds = content.bounds
                            if (parts.size == bounds.size) {
                                parts.mapIndexed { i, part ->
                                    val r = bounds[i]
                                    PdfLine(
                                        text = part,
                                        left = r.left / width,
                                        top = r.top / height,
                                        right = r.right / width,
                                        bottom = r.bottom / height,
                                        size = (r.bottom - r.top) / height,
                                    )
                                }
                            } else {
                                parts.map { PdfLine(it) }
                            }
                        }
                    }
                }.getOrDefault(emptyList())
            }
        }
    }

    /**
     * Taranmış sayfada iki nokta arasındaki metin.
     *
     * PDF'in kendi metnine bakan yol boş dönerse buraya düşülüyor: sayfa
     * yüksekçe bir çözünürlükte çizilip görüntüden yazı tanınıyor. Sayfa
     * bir kez tanınıyor, sonucu saklanıyor — tanıma bir saniyeye yakın
     * sürüyor ve aynı sayfada ikinci kelimeyi beklemenin anlamı yok.
     */
    suspend fun ocrSelection(
        index: Int,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
    ): OcrOutcome {
        val words = ocrWords(index).getOrElse { error ->
            return OcrOutcome.Failed(
                error.message?.takeIf { it.isNotBlank() } ?: error::class.java.simpleName,
            )
        }
        if (words.isEmpty()) return OcrOutcome.Empty
        return ocrPick(words, startX, startY, endX, endY)
            ?.let { OcrOutcome.Word(it) }
            ?: OcrOutcome.Empty
    }

    /** Sayfanın tanınmış kelimeleri; ilk seferde çizip tanıyor. */
    private suspend fun ocrWords(index: Int): Result<List<OcrWord>> = ocrMutex.withLock {
        ocrCache[index]?.let { return@withLock Result.success(it) }

        val bitmap = render(index, OCR_WIDTH, PdfCrop.FULL)
            ?: return@withLock Result.failure(IllegalStateException("Sayfa çizilemedi."))
        // Bitmap elle geri verilmiyor: tanıma iptal edilirse ML Kit onu
        // hâlâ okuyor olabiliyor ve geri verilmiş bir bitmap'e dokunmak
        // uygulamayı düşürüyor. Çöp toplayıcı zaten alıyor.
        //
        // Süre sınırı: model inmemişken ya da Play Hizmetleri meşgulken
        // tanıma hiç dönmeyebiliyor ve metin görünümünde sayfa sonsuza dek
        // dönen bir halkayla kalıyordu. Çağıranın kendi iptali (sayfa
        // ekrandan çıktı) hata sayılmıyor, yukarı gidiyor.
        val found = try {
            Result.success(withTimeout(OCR_TIMEOUT_MS) { ocr.words(bitmap) })
        } catch (timeout: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Yazı tanıma yanıt vermedi."))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Result.failure(t)
        }

        found.onSuccess { list ->
            ocrCache[index] = list
            // Bellekte birkaç sayfa yetiyor; okuyucu ileri gidiyor,
            // gerideki sayfaya dönme ihtimali düşük.
            while (ocrCache.size > OCR_CACHE) {
                ocrCache.remove(ocrCache.keys.first())
            }
        }
        found
    }

    /**
     * Yerini bilen bir metin parçası.
     *
     * Parçaların arasına boşluk konup konmayacağına yerlerine bakarak
     * karar veriliyor; metnin kendisine bakarak karar vermenin yolu yok.
     */
    private data class Piece(val text: String, val first: RectF?, val last: RectF?)

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun PdfPageTextContent.asPiece(): Piece =
        Piece(text, bounds.firstOrNull(), bounds.lastOrNull())

    /**
     * Parçaları akan bir metne çevirir.
     *
     * İki parça aynı satırda ve bitişikse araya boşluk konmuyor: PDF'te bir
     * kelime yazı tipi ayarlamaları yüzünden birden çok parçaya
     * bölünebiliyor ve parça sınırı kelime sınırı değil. Gerçek bir boşluk
     * satır yüksekliğinin beşte biri kadar yer tutuyor; buradaki eşik
     * onun çok altında, yani ayrı kelimeler yanlışlıkla birleşmiyor.
     */
    private fun flowPieces(pieces: List<Piece>): String {
        val builder = StringBuilder()
        var previous: RectF? = null
        pieces.forEach { piece ->
            val body = piece.text
                // Satır sonundaki tireleme: "keli-" + "me" tek kelime.
                .replace(Regex("-\\s*\\n\\s*"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (body.isEmpty()) return@forEach
            when {
                builder.isEmpty() -> Unit
                builder.endsWith("-") -> builder.setLength(builder.length - 1)
                joined(previous, piece.first) -> Unit
                else -> builder.append(' ')
            }
            builder.append(body)
            previous = piece.last ?: piece.first
        }
        return builder.toString().trim()
    }

    /** İki parça aynı satırda ve aralarında boşluk yoksa bitişiktir. */
    private fun joined(previous: RectF?, next: RectF?): Boolean {
        if (previous == null || next == null) return false
        val sameLine = previous.bottom > next.top && next.bottom > previous.top
        if (!sameLine) return false
        val lineHeight = minOf(previous.height(), next.height()).coerceAtLeast(1f)
        val gap = next.left - previous.right
        return gap < lineHeight * TOUCHING
    }

    /** Sayfayı verilen genişlikte çizer; [crop] verilirse o çerçeveye. */
    suspend fun render(index: Int, widthPx: Int, crop: PdfCrop = PdfCrop.FULL): Bitmap? =
        mutex.withLock {
            if (closed) return null
            withContext(Dispatchers.IO) {
                runCatching {
                    renderer.openPage(index).use { page ->
                        drawPage(page, widthPx, crop)
                    }
                }.getOrNull()
            }
        }

    private fun drawPage(page: PdfRenderer.Page, widthPx: Int, crop: PdfCrop): Bitmap {
        // Toplam piksel sınırı. Yakınlaştırma oranı serbest ama bir sayfa
        // dört bayt/piksel tutuyor: üç katta A4 boyu bir sayfa altmış
        // megabaytı buluyor ve uygulama bellekten düşüyor. Sınırın ötesinde
        // görüntü hafifçe yumuşuyor, o kadar.
        val cropW = page.width * crop.width
        val cropH = page.height * crop.height
        val ratio = cropH / cropW
        val capped = minOf(
            widthPx.coerceAtLeast(1),
            MAX_EDGE,
            kotlin.math.sqrt(MAX_PIXELS / ratio).toInt().coerceAtLeast(1),
        )
        val height = (capped * ratio).toInt().coerceIn(1, MAX_EDGE)

        val bitmap = Bitmap.createBitmap(capped, height, Bitmap.Config.ARGB_8888)
        // Sayfa saydam geliyor; altına beyaz koymazsak koyu temada yazı
        // zeminle aynı renge düşüp kayboluyor.
        bitmap.eraseColor(Color.WHITE)

        // Kırpma, kesip atmakla değil dönüşümle yapılıyor: sayfanın
        // istenen parçası doğrudan bitmap'in tamamına çiziliyor. Böylece
        // atılacak piksel hiç üretilmiyor ve çözünürlük metne gidiyor.
        val matrix = Matrix()
        val scaleX = capped / cropW
        val scaleY = height / cropH
        matrix.postScale(scaleX, scaleY)
        matrix.postTranslate(
            -page.width * crop.left * scaleX,
            -page.height * crop.top * scaleY,
        )
        page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    /**
     * Belgedeki yazının kapladığı çerçeve.
     *
     * Sayfanın kenar boşlukları metnin parçası — PDF'e basılı, kaldırmanın
     * yolu yok, ama çizerken atlanabilir.
     *
     * İki karar burada:
     *
     * 1. Örneklenen sayfaların kutuları **birleştiriliyor**, ortalaması
     *    alınmıyor. Ortanca, ilk satırı biraz yukarıda başlayan sayfaların
     *    tepesini kesiyordu — bir sayfayı okunmaz etmektense biraz fazla
     *    boşluk bırakmak yeğ.
     * 2. Her sayfanın kendi üst bilgisi ve sayfa numarası kutunun dışında
     *    bırakılıyor: gövdeden hep beyaz bir şeritle ayrıldıkları için
     *    bulunabiliyorlar. Her sayfada aynı satırı okumanın anlamı yok.
     *
     * Okuyucudan çıkıldıysa null: yarım sonuç saklanmasın.
     */
    suspend fun contentBox(): PdfCrop? {
        if (pageCount == 0) return PdfCrop.FULL
        val step = (pageCount / SAMPLE_PAGES).coerceAtLeast(1)
        val boxes = mutableListOf<PdfCrop>()
        for (index in (0 until pageCount step step).take(SAMPLE_PAGES)) {
            // Kilit sayfa sayfa alınıyor: örneklerin hepsi tek kilitte
            // çizilince okunacak sayfa onların bitmesini bekliyordu.
            val box = mutex.withLock {
                if (closed) return null
                withContext(Dispatchers.IO) {
                    runCatching {
                        renderer.openPage(index).use { page -> inkBox(page) }
                    }.getOrNull()
                }
            }
            // Neredeyse tam sayfa kaplayan örnekler (tam sayfa görsel,
            // kapak) birleşimi anlamsız kılıyor.
            if (box != null && (box.width < 0.95f || box.height < 0.95f)) boxes += box
        }
        if (boxes.isEmpty()) return PdfCrop.FULL

        val box = PdfCrop(
            left = (boxes.minOf { it.left } - PADDING).coerceAtLeast(0f),
            top = (boxes.minOf { it.top } - PADDING).coerceAtLeast(0f),
            right = (boxes.maxOf { it.right } + PADDING).coerceAtMost(1f),
            bottom = (boxes.maxOf { it.bottom } + PADDING).coerceAtMost(1f),
        )
        // Kazanç yoksa hiç uğraşma.
        return if (box.width > 0.96f && box.height > 0.96f) PdfCrop.FULL else box
    }

    /**
     * Tek bir sayfada gövde metninin sınırları; oran olarak.
     *
     * Önce satır satır mürekkep sayılıyor. Üstte ve altta, gövdeden beyaz
     * bir şeritle ayrılmış kısa bloklar varsa (üst bilgi, sayfa numarası)
     * dışarıda bırakılıyor. Sol ve sağ sınır yalnız kalan satırlara
     * bakılarak bulunuyor — yoksa sayfanın iki ucuna yayılan üst bilgi
     * kutuyu gereksiz genişletiyor.
     */
    private fun inkBox(page: PdfRenderer.Page): PdfCrop? = runCatching {
        val width = SAMPLE_WIDTH
        val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()

        // Satır başına mürekkepli piksel sayısı.
        val rowInk = IntArray(height)
        for (y in 0 until height) {
            val row = y * width
            var count = 0
            for (x in 0 until width) {
                if (isInk(pixels[row + x])) count++
            }
            rowInk[y] = count
        }

        // Kısa belgede (mektup, fatura) ve yatay sayfada (slayt) en üstteki
        // satır üst bilgi değil başlık; orada hiçbir satır atılmıyor.
        val rows = bodyRows(rowInk, trim = pageCount >= SHORT_DOCUMENT && page.height >= page.width)
            ?: return@runCatching null

        // Sol ve sağ, yalnız gövde satırlarına bakarak.
        var minX = width
        var maxX = -1
        for (row in rows) {
            val base = row * width
            for (x in 0 until width) {
                if (isInk(pixels[base + x])) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
            }
        }
        if (maxX < 0) return@runCatching null

        PdfCrop(
            left = minX.toFloat() / width,
            top = rows.first.toFloat() / height,
            right = (maxX + 1).toFloat() / width,
            bottom = (rows.last + 1).toFloat() / height,
        )
    }.getOrNull()

    /** Kaba parlaklık: tarama kâğıdı bembeyaz olmuyor, eşik biraz gevşek. */
    private fun isInk(pixel: Int): Boolean {
        val luminance = ((pixel shr 16 and 0xFF) * 3 +
            (pixel shr 8 and 0xFF) * 6 +
            (pixel and 0xFF)) / 10
        return luminance < INK_THRESHOLD
    }

    /**
     * Belgeyi kapatır; asıl kapanış arka planda, sayfa kilidinin arkasında.
     *
     * Ana iş parçacığında kilitsiz kapatılınca belge, başka iş parçacığı bir
     * sayfasını açarken bellekten gidiyordu; yerel kütüphanedeki böyle bir
     * çökme erişilebilirlik servisini de götürür.
     */
    override fun close() {
        if (closed) return
        closed = true
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            mutex.withLock {
                runCatching { ocr.close() }
                runCatching { renderer.close() }
                runCatching { descriptor.close() }
            }
        }
    }

    companion object {
        /** Tek bir kenarın sınırı. */
        private const val MAX_EDGE = 4096

        /**
         * Bir sayfanın toplam piksel sınırı: beş megapiksel, yani dört
         * bayttan yirmi megabayt. Kenar boşluklarını kırpmaya yetecek
         * yakınlaştırma (bir buçuk-iki kat) bu sınırın altında kalıyor.
         */
        private const val MAX_PIXELS = 5_000_000f

        /**
         * Çerçeve için örneklenecek sayfa sayısı. Birleşim alındığı için
         * ne kadar çok sayfaya bakılırsa o kadar az sayfa kesiliyor.
         */
        private const val SAMPLE_PAGES = 16

        /** Örnek sayfanın çizileceği genişlik; sınır bulmaya bu yetiyor. */
        private const val SAMPLE_WIDTH = 140

        /** Bu parlaklığın altındaki piksel yazı sayılıyor. */
        private const val INK_THRESHOLD = 232

        /** Çerçevenin etrafında bırakılan pay; harfler kenara yapışmasın. */
        private const val PADDING = 0.012f

        /** Bundan az sayfalı belgede üst bilgi ve sayfa numarası aranmıyor. */
        private const val SHORT_DOCUMENT = 5

        /** Karta yazılacak bağlamın üst sınırı. */
        internal const val MAX_CONTEXT = 400

        /**
         * Tanıma için sayfanın çizileceği genişlik.
         *
         * Tipik bir kitap sayfasında iki yüz nokta/inç civarına denk
         * geliyor; tanıma için önerilen alt sınırın üstünde, belleği de
         * zorlamıyor.
         */
        private const val OCR_WIDTH = 1600

        /** Bellekte tutulacak tanınmış sayfa sayısı. */
        private const val OCR_CACHE = 8
        private const val TEXT_CACHE = 24

        /** Yazı tanımanın en uzun süresi; sonra sayfa "okunamadı" oluyor. */
        private const val OCR_TIMEOUT_MS = 25_000L

        /**
         * Metin katmanından bir sayfayı bekleme süresi. İlk sayfada belgenin
         * açılması da bunun içinde; aşılırsa sayfa yazı tanımaya geçiyor.
         */

        /** Dil kararı için ilk sayfaları bekleme süresi. */

        /** Bellekte tutulacak satır çerçevesi sayfası. */
        private const val BAND_CACHE = 8

        /**
         * İki parçanın bitişik sayılması için aralarındaki en büyük açıklık;
         * satır yüksekliğinin oranı olarak. Gerçek bir boşluk bunun bir
         * buçuk katından geniş.
         */
        private const val TOUCHING = 0.15f

        /** Kelimenin yanına bakarken kutudan bu kadar piksel dışarı çıkılıyor. */
        private const val PROBE = 1.5f

        /** Bir kelimenin en çok kaç parçadan oluşabileceği (her yön için). */
        private const val MAX_MERGE = 4

        /** PDF'i açar. Metin Android 15'te PDF'in kendisinden, öncesinde yazı tanımadan. */
        fun open(file: File): PdfPages? {
            val descriptor = runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }.getOrNull() ?: return null
            return runCatching {
                PdfPages(descriptor, PdfRenderer(descriptor))
            }.getOrElse {
                // PdfRenderer açamadı (bozuk, parolalı): dosya tutamağı açık kalmasın.
                runCatching { descriptor.close() }
                null
            }
        }

        /** Dosya gerçekten PDF mi — uzantıya değil, ilk baytlara bakıyoruz. */
        fun isPdf(file: File): Boolean = runCatching {
            file.inputStream().use { input ->
                val head = ByteArray(5)
                input.read(head) == 5 && String(head, Charsets.US_ASCII) == "%PDF-"
            }
        }.getOrDefault(false)
    }
}

/**
 * Harf dikdörtgenlerini satırlara toplar: dikeyde yarıdan çok örtüşenler
 * aynı satır. Her satır kendi dikdörtgeni olarak çiziliyor ve dokunuş da
 * yalnız onların içinde işareti açıyor.
 */
fun groupIntoLines(rects: List<PdfRect>): List<PdfRect> {
    val lines = mutableListOf<PdfRect>()
    rects.filter { it.right > it.left && it.bottom > it.top }
        .sortedBy { it.top }
        .forEach { r ->
            val i = lines.indexOfFirst { line ->
                val overlap = minOf(line.bottom, r.bottom) - maxOf(line.top, r.top)
                overlap > 0.5f * minOf(line.bottom - line.top, r.bottom - r.top)
            }
            if (i < 0) {
                lines += r
            } else {
                val l = lines[i]
                lines[i] = PdfRect(
                    minOf(l.left, r.left),
                    minOf(l.top, r.top),
                    maxOf(l.right, r.right),
                    maxOf(l.bottom, r.bottom),
                )
            }
        }
    return lines
}

/**
 * Gövde metninin kapladığı satırlar; sayfada hiç mürekkep yoksa null.
 *
 * [trim] açıkken üstte ve altta gövdeden beyaz bir şeritle ayrılmış kısa
 * blok (üst bilgi, sayfa numarası) dışarıda bırakılıyor; ama yalnız blok
 * sayfanın en kenarındaysa. Yere bakılmadan boyuna bakılınca sayfanın
 * ortasına yakın başlıklar da kesiliyordu ve kesilen yere kaydırılamıyor.
 */
internal fun bodyRows(rowInk: IntArray, trim: Boolean): IntRange? {
    var first = rowInk.indexOfFirst { it > 0 }
    var last = rowInk.indexOfLast { it > 0 }
    if (first < 0 || last < 0) return null
    if (!trim) return first..last

    val height = rowInk.size
    val gap = (height * GAP_RATIO).toInt().coerceAtLeast(2)
    val zone = (height * EDGE_ZONE_ROWS).toInt()

    // Üst bilgi: ilk bloğun ardından yeterince geniş bir beyaz şerit varsa
    // gövde şeritten sonra başlıyor demektir.
    var y = first
    while (y <= last && rowInk[y] > 0) y++
    var blank = y
    while (blank <= last && rowInk[blank] == 0) blank++
    if (y <= zone && blank - y >= gap && blank <= last) first = blank

    // Sayfa numarası: aynısı alttan.
    y = last
    while (y >= first && rowInk[y] > 0) y--
    blank = y
    while (blank >= first && rowInk[blank] == 0) blank--
    if (y + 1 >= height - zone && y - blank >= gap && blank >= first) last = blank

    return first..last
}

/** Üst bilgiyi gövdeden ayıran beyaz şeridin en az yüksekliği. */
private const val GAP_RATIO = 0.018f

/** Üst bilgi aranan bölge: sayfanın tepesinden (ve dibinden) bu kadarı. */
private const val EDGE_ZONE_ROWS = 0.10f

/** Çerçeve kuralı değişince artıyor; eski kuralla saklanan çerçeve kullanılmasın. */
private const val CROP_RULE = 1

/** Belgenin çerçevesinin saklanan hâli; [fingerprint] dosyanın kimliği. */
internal fun storedCrop(crop: PdfCrop, fingerprint: String): String =
    "$CROP_RULE|$fingerprint|${crop.left}|${crop.top}|${crop.right}|${crop.bottom}"

/** Saklı çerçeve; kayıt yoksa, bozuksa ya da başka bir dosyanınsa null. */
internal fun cropFromStored(stored: String?, fingerprint: String): PdfCrop? {
    val parts = stored?.split('|') ?: return null
    if (parts.size != 6 || parts[0] != "$CROP_RULE" || parts[1] != fingerprint) return null
    val (left, top, right, bottom) = parts.drop(2).map { it.toFloatOrNull() ?: return null }
    val valid = left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f && right > left && bottom > top
    return if (valid) PdfCrop(left, top, right, bottom) else null
}

/** Öbek fiilde kelimenin iki yanında bakılan kelime sayısı ("look forward to", "give it up"). */
private const val PHRASAL_REACH = 3

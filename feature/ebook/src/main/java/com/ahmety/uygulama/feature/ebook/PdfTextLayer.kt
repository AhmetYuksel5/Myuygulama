package com.ahmety.uygulama.feature.ebook

import com.tom_roush.fontbox.FontBoxFont
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.fontbox.ttf.TrueTypeFont
import com.tom_roush.pdfbox.android.PDFBoxConfig
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorN
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.CIDFontMapping
import com.tom_roush.pdfbox.pdmodel.font.FontMapper
import com.tom_roush.pdfbox.pdmodel.font.FontMapping
import com.tom_roush.pdfbox.pdmodel.font.FontMappers
import com.tom_roush.pdfbox.pdmodel.font.PDCIDSystemInfo
import com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.text.Bidi

/**
 * PDF'in metin katmanı, PDFBox ile.
 *
 * PdfRenderer sayfanın metnini yalnız Android 15'te veriyor; kullanıcının
 * telefonu (Android 13/14) her sayfada yazı tanımaya düşüyordu: yavaş, harf
 * hatalı ve metin görünümünde her sayfa bir saniye bekletiyordu. Taranmamış
 * PDF'te metin zaten dosyanın içinde; PDFBox onu satır satır, yeriyle ve
 * yazı boyuyla okuyor.
 *
 * Belge bir kez açılıp sayfalar arasında kullanılıyor. PDFBox iş parçacığı
 * güvenli değil: çağıran tek seferde tek sayfa okutmalı (PdfPages bunu
 * kilitle yapıyor). Hiçbir hata dışarı sızmıyor: okunamayan sayfa null,
 * metni olmayan sayfa boş liste; ikisinde de çağıran yazı tanımaya geçiyor.
 */
internal class PdfTextLayer(
    private val file: File,
    /** Büyük akışların taşacağı geçici klasör; bellek sınırlı kalsın diye. */
    private val tempDir: File?,
) : Closeable {

    private var document: PDDocument? = null

    /** Belge PDFBox'la hiç açılamadı (bozuk, parolalı): bir daha denenmiyor. */
    @Volatile
    var unusable: Boolean = false
        private set

    @Volatile
    private var closed = false

    /** Süresi aşılan sayfa sayısı; birkaç kez olursa belge bu yoldan bırakılıyor. */
    private var slowPages = 0

    /** Açılıştan beri okunan sayfa; belli bir sayıdan sonra belge yeniden açılıyor. */
    private var pagesSinceOpen = 0

    /**
     * Sayfanın satırları, okuma sırasıyla; metin katmanı olmayan sayfada boş,
     * okunamazsa null.
     *
     * [stop] her birkaç işlemde bir soruluyor: sayfa ekrandan çıktıysa
     * (hızlı kaydırma) okuma yarıda bırakılıyor, sıradaki sayfa beklemesin.
     * Süre sınırı da aynı yoldan: içinden çıkılmaz bir sayfa uygulamayı
     * bekletmesin.
     */
    fun lines(index: Int, stop: () -> Boolean): List<PdfLine>? {
        if (unusable || closed) return null
        val doc = try {
            open()
        } catch (t: Throwable) {
            // Parolalı (InvalidPasswordException), bozuk ya da bellek yetmedi.
            unusable = true
            closeDocument()
            return null
        }
        return try {
            if (index !in 0 until doc.numberOfPages) return emptyList()
            val deadline = System.nanoTime() + PAGE_BUDGET_NANOS
            val halt = { closed || stop() || System.nanoTime() > deadline }
            var lines = strip(doc, index, sorted = false, halt)
            // Akış sırası karışık sayfa (parçalar rastgele sırayla yazılmış):
            // satırlar aşağı yukarı sıçrıyor. O zaman yere göre sıralanıyor.
            // Varsayılan akış sırası, çünkü iki sütunlu sayfada yere göre
            // sıralamak iki sütunun satırlarını birbirine karıştırıyor.
            if (outOfOrder(lines)) lines = strip(doc, index, sorted = true, halt)
            pagesSinceOpen++
            if (pagesSinceOpen >= REOPEN_AFTER) closeDocument()
            lines
        } catch (stopped: Stopped) {
            if (!closed && !stop()) {
                // Süre aşıldı (sayfa ekranda hâlâ isteniyor).
                if (++slowPages >= MAX_SLOW_PAGES) unusable = true
            }
            null
        } catch (oom: OutOfMemoryError) {
            // Belgenin ön belleği büyümüş olabilir; bırakıp sonra yeniden açılıyor.
            closeDocument()
            null
        } catch (t: Throwable) {
            null
        }
    }

    /** İlk sayfaların düz metni; dil kararı için. */
    fun sample(maxPages: Int, maxChars: Int, stop: () -> Boolean): String = buildString {
        for (index in 0 until maxPages) {
            if (stop()) break
            val lines = lines(index, stop) ?: if (unusable) break else continue
            lines.forEach { append(it.text).append(' ') }
            if (length >= maxChars) break
        }
    }

    private fun open(): PDDocument {
        document?.let { return it }
        val setting = MemoryUsageSetting.setupMixed(MAIN_MEMORY_BYTES).let { s ->
            val dir = tempDir?.takeIf { it.isDirectory || it.mkdirs() }
            if (dir != null) s.setTempDir(dir) else s
        }
        // Boş parola: yalnız izin parolası olan (yazdırma/kopyalama kısıtlı)
        // PDF böyle açılıyor. Açılış parolası olanı PdfRenderer de açmıyor.
        val doc = PDDocument.load(file, "", setting)
        document = doc
        pagesSinceOpen = 0
        return doc
    }

    private fun strip(doc: PDDocument, index: Int, sorted: Boolean, halt: () -> Boolean): List<PdfLine> {
        val stripper = LineStripper(halt)
        stripper.sortByPosition = sorted
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        stripper.getText(doc)
        return stripper.lines
    }

    private fun closeDocument() {
        val doc = document ?: return
        document = null
        runCatching { doc.close() }
    }

    init {
        prepare()
    }

    /** Okumayı durdurur; çalışan okuma bir sonraki işlemde bırakılıyor. */
    fun stop() {
        closed = true
    }

    /** Çağıranın kilidi altında çağrılmalı: okuma sürerken belge kapanmasın. */
    override fun close() {
        closed = true
        closeDocument()
    }

    /** Harfin rengi (ARGB, bilinmiyorsa null) ve sahte kalınlığı. */
    private data class Ink(val color: Int?, val fakeBold: Boolean)

    /** Okumayı yarıda bırakmak için; PDFBox'ın IOException'ı geçiren yolları bozulmasın diye onun türünden. */
    private class Stopped : IOException()

    /**
     * Satırları yeri ve boyuyla toplayan okuyucu.
     *
     * PDFTextStripper metni satırlara zaten bölüyor ve sağdan sola yazıyı
     * (Arapça) okuma sırasına çeviriyor; burada yalnız her satırın nerede
     * durduğu ve hangi boyda yazıldığı da tutuluyor.
     */
    private class LineStripper(private val halt: () -> Boolean) : PDFTextStripper() {
        val lines = ArrayList<PdfLine>()
        private val text = StringBuilder()
        private var left = Float.MAX_VALUE
        private var top = Float.MAX_VALUE
        private var right = -Float.MAX_VALUE
        private var bottom = -Float.MAX_VALUE
        private val sizes = ArrayList<Float>()
        private val runs = ArrayList<PdfRun>()

        /** Harfin çizildiği andaki rengi ve sahte kalınlığı; writeString harfleri sonra, toplu veriyor. */
        private val inks = java.util.IdentityHashMap<TextPosition, Ink>()
        private var lastColor: Any? = null
        private var lastMode: RenderingMode? = null
        private var lastInk = Ink(null, false)
        private var boldChars = 0
        private var chars = 0
        private var operators = 0
        private var glyphs = 0
        private var totalChars = 0

        init {
            lineSeparator = "\n"
            suppressDuplicateOverlappingText = true
            addMoreFormatting = false
            // PDFTextStripper renk işlemlerini dinlemiyor; yazının rengi
            // (renkli başlık) metin görünümünde gösterilebilsin diye ekleniyor.
            addOperator(SetNonStrokingColorSpace())
            addOperator(SetNonStrokingColor())
            addOperator(SetNonStrokingColorN())
            addOperator(SetNonStrokingDeviceGrayColor())
            addOperator(SetNonStrokingDeviceRGBColor())
            addOperator(SetNonStrokingDeviceCMYKColor())
        }

        /** Harf sınırı aşıldı; okuma bir sonraki işlemde bırakılıyor. */
        private var overflow = false

        override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
            // Form içindeki hatayı PDFBox yutup devam ediyor ("Do"); bu yüzden
            // durma kararı her işlemde yeniden soruluyor, yalnız bir kez değil.
            if (overflow || (++operators and 31 == 0 && halt())) throw Stopped()
            if (operator.name in COLOR_OPERATORS) {
                // Okunamayan renk (bilinmeyen renk uzayı, desen) metni
                // etkilemesin: renk bilinmiyor sayılıyor.
                try {
                    super.processOperator(operator, operands)
                } catch (e: Exception) {
                    if (e is Stopped) throw e
                }
                return
            }
            super.processOperator(operator, operands)
        }

        /** O an çizilen yazının rengi ve kalın çizilip çizilmediği. */
        private fun currentInk(): Ink {
            val state = runCatching { graphicsState }.getOrNull() ?: return lastInk
            val color = state.nonStrokingColor
            val mode = runCatching { state.textState.renderingMode }.getOrNull()
            if (color === lastColor && mode == lastMode) return lastInk
            lastColor = color
            lastMode = mode
            val rgb = runCatching { color?.takeUnless { it.isPattern }?.toRGB() }.getOrNull()
            // Doldurup kenarı da çizilen yazı: kalın yazı tipi olmayan PDF'te kalınlığın yolu.
            lastInk = Ink(rgb?.let { it or (0xFF shl 24) }, mode == RenderingMode.FILL_STROKE)
            return lastInk
        }

        override fun processTextPosition(text: TextPosition) {
            // Harf sayısının sınırı: yüz binlerce harflik bir sayfa (dev tablo,
            // harita) belleği doldurmasın. O sayfa yazı tanımaya kalıyor.
            if (++glyphs > MAX_GLYPHS) {
                overflow = true
                return
            }
            inks[text] = currentInk()
            super.processTextPosition(text)
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (totalChars > MAX_CHARS) return
            val logical = runCatching { logicalOrder(textPositions) }.getOrNull() ?: text
            val start = this.text.length
            this.text.append(logical)
            totalChars += logical.length
            runCatching { addRuns(start, logical, logical === text, textPositions) }
            textPositions.forEach { p ->
                val pageWidth = p.pageWidth.takeIf { it > 0f } ?: return@forEach
                val pageHeight = p.pageHeight.takeIf { it > 0f } ?: return@forEach
                // Satırın boyu yazı boyundan, harfin kutusundan değil: PDFBox'ın
                // harf yüksekliği kabaca yazı boyunun yarısı ve harfe göre
                // oynuyor; satır aralığı onunla ölçülünce her satır arası
                // paragraf arası gibi görünüyordu.
                val size = glyphSize(
                    yScale = runCatching { p.yScale }.getOrDefault(Float.NaN),
                    heightDir = p.heightDir,
                    fontSizeInPt = p.fontSizeInPt,
                ) ?: return@forEach
                val x = p.xDirAdj
                val y = p.yDirAdj
                if (!x.isFinite() || !y.isFinite()) return@forEach
                left = minOf(left, x / pageWidth)
                right = maxOf(right, (x + p.widthDirAdj.coerceAtLeast(0f)) / pageWidth)
                top = minOf(top, (y - size * ASCENT) / pageHeight)
                bottom = maxOf(bottom, (y + size * DESCENT) / pageHeight)
                if (sizes.size < 64 && size.isFinite() && size > 0f) sizes += size
                chars++
                val name = runCatching { p.font?.name }.getOrNull().orEmpty()
                if (BOLD.containsMatchIn(name)) boldChars++
                inks.remove(p)
            }
        }

        /**
         * Yazılan parçanın görünüşü. Harfler parçanın metniyle birebir
         * örtüşüyorsa harf harf; örtüşmüyorsa (sağdan sola yazı, açılan
         * bağlı harf) bütün parça çoğunluğun görünüşüyle.
         */
        private fun addRuns(start: Int, written: String, inOrder: Boolean, positions: List<TextPosition>) {
            if (positions.isEmpty() || written.isEmpty()) return
            val styles = positions.map(::styleOf)
            val units = positions.map { it.unicode.orEmpty() }
            if (inOrder && units.sumOf { it.length } == written.length) {
                var at = start
                styles.forEachIndexed { i, style ->
                    val length = units[i].length
                    if (length > 0) addRun(at, at + length, style)
                    at += length
                }
            } else {
                val style = styles.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return
                addRun(start, start + written.length, style)
            }
        }

        private fun addRun(start: Int, end: Int, style: PdfRunStyle) {
            val last = runs.lastOrNull()
            if (last != null && last.end == start && last.style == style) {
                runs[runs.lastIndex] = last.copy(end = end)
            } else {
                runs += PdfRun(start, end, style)
            }
        }

        private fun styleOf(p: TextPosition): PdfRunStyle {
            val font = runCatching { p.font }.getOrNull()
            val name = runCatching { font?.name }.getOrNull().orEmpty()
            val descriptor = runCatching { font?.fontDescriptor }.getOrNull()
            val ink = inks[p]
            val size = glyphSize(
                yScale = runCatching { p.yScale }.getOrDefault(Float.NaN),
                heightDir = p.heightDir,
                fontSizeInPt = p.fontSizeInPt,
            ) ?: 0f
            return PdfRunStyle(
                size = roundedSize(size),
                bold = isBold(
                    name,
                    runCatching { descriptor?.fontWeight }.getOrNull() ?: 0f,
                    runCatching { descriptor?.isForceBold }.getOrNull() == true,
                    ink?.fakeBold == true,
                ),
                italic = isItalic(
                    name,
                    runCatching { descriptor?.isItalic }.getOrNull() == true,
                    runCatching { descriptor?.italicAngle }.getOrNull() ?: 0f,
                ),
                color = ink?.color,
            )
        }

        override fun writeWordSeparator() {
            text.append(' ')
        }

        override fun writeLineSeparator() = flush()

        override fun writeParagraphStart() = flush()

        override fun writeParagraphEnd() = flush()

        override fun writePageEnd() = flush()

        private fun flush() {
            val raw = text.toString()
            if (raw.isNotBlank()) {
                val placed = chars > 0 && right > left && bottom > top
                lines += if (placed) {
                    PdfLine(
                        text = raw,
                        left = left.coerceIn(0f, 1f),
                        top = top.coerceIn(0f, 1f),
                        right = right.coerceIn(0f, 1f),
                        bottom = bottom.coerceIn(0f, 1f),
                        size = sizes.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] },
                        bold = boldChars * 2 > chars,
                        runs = runs.filter { it.end <= raw.length }.toList(),
                    )
                } else {
                    PdfLine(raw)
                }
            }
            text.setLength(0)
            left = Float.MAX_VALUE
            top = Float.MAX_VALUE
            right = -Float.MAX_VALUE
            bottom = -Float.MAX_VALUE
            sizes.clear()
            runs.clear()
            boldChars = 0
            chars = 0
        }
    }

    companion object {
        /** PDFBox'ın bellekte tutacağı en çok veri; fazlası geçici dosyaya. */
        private const val MAIN_MEMORY_BYTES = 8L * 1024 * 1024

        /** Bir sayfanın okunma süresi sınırı. */
        private const val PAGE_BUDGET_NANOS = 8_000_000_000L

        /** Bu kadar sayfa süreyi aşarsa belge yazı tanımaya bırakılıyor. */
        private const val MAX_SLOW_PAGES = 3

        /**
         * Belgenin nesne ön belleği okunan sayfalarla büyüyor; bu kadar
         * sayfadan sonra belge kapatılıp yeniden açılıyor ki beş yüz
         * sayfalık bir kitabı baştan sona okumak belleği doldurmasın.
         */
        private const val REOPEN_AFTER = 120

        /** Yazı boyunun taban çizgisinin üstünde ve altında kalan payı. */
        private const val ASCENT = 0.78f
        private const val DESCENT = 0.22f

        private const val MAX_GLYPHS = 200_000
        private const val MAX_CHARS = 120_000

        private val BOLD = Regex("bold|black|heavy|semibold|demi", RegexOption.IGNORE_CASE)
        private val ITALIC = Regex("italic|oblique|kursiv", RegexOption.IGNORE_CASE)

        private val COLOR_OPERATORS = setOf("cs", "sc", "scn", "g", "rg", "k")

        /**
         * Kalın mı: yazı tipinin adı ("Arial-BoldMT", "Minion-Semibold"),
         * tanımındaki ağırlık (600 ve üstü), "hep kalın" bayrağı ya da
         * doldurup kenarı da çizilerek kalınlaştırılmış yazı.
         */
        internal fun isBold(fontName: String, weight: Float, forceBold: Boolean, fakeBold: Boolean): Boolean =
            BOLD.containsMatchIn(fontName) || weight >= 600f || forceBold || fakeBold

        /** Eğik mi: adı ya da tanımı öyle diyor ya da harfler yatık. */
        internal fun isItalic(fontName: String, flag: Boolean, angle: Float): Boolean =
            ITALIC.containsMatchIn(fontName) || flag || (angle.isFinite() && kotlin.math.abs(angle) >= 5f)

        /**
         * Boy çeyrek puana yuvarlanıyor: aynı yazı tipinin harfleri ölçek
         * hesabından küçük farklarla geliyor ve her fark ayrı bir parça
         * açıyordu.
         */
        internal fun roundedSize(size: Float): Float =
            if (size.isFinite() && size > 0f) kotlin.math.round(size * 4f) / 4f else 0f

        /**
         * Harfin sayfada göründüğü yazı boyu, puan olarak; bulunamazsa null.
         *
         * Önce [yScale]: PDFBox'ın metin çizim matrisinin dikey ölçeği, yani
         * yazı boyu × metin matrisi × sayfanın dönüşümü (CTM). `fontSizeInPt`
         * yalnız yazı boyu × metin matrisi ve tamsayıya kırpılıyor; boyu CTM
         * ile veren PDF'te (eski Ghostscript çıktısı: `0.1 0 0 0.1 cm` +
         * `100 Tf`, ya da büyüten CTM + `1 Tf`) satırlar on kat büyük ya da
         * küçük çıkıyor, satır aralığı ölçülemiyordu: paragraflar birbirine
         * karışıyor ya da her satır ayrı paragraf oluyordu, sayfa numarası
         * da kalıyordu. Ters çevrilmiş yazıda ölçek eksi olabiliyor.
         * [heightDir] (harfin kutusu, yazı boyunun ~0.7'si) ikinci, kırpılmış
         * `fontSizeInPt` son çare.
         */
        internal fun glyphSize(yScale: Float, heightDir: Float, fontSizeInPt: Float): Float? {
            fun usable(v: Float) = v.isFinite() && v > 0.01f && v < 10_000f
            val scale = kotlin.math.abs(yScale)
            return when {
                usable(scale) -> scale
                usable(heightDir) -> heightDir * 1.4f
                usable(fontSizeInPt) -> fontSizeInPt
                else -> null
            }
        }

        private const val FALLBACK_FONT = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"

        /**
         * Yazı tipi eşleyicisini bir kez değiştirir.
         *
         * PDFBox gömülmemiş bir yazı tipi gördüğünde onun yerine geçecek
         * yazı tipini telefonun bütün yazı tiplerini tarayarak arıyor; ilk
         * seferde yüzlerce dosya açılıyor ve sayfa saniyelerce bekliyor
         * (sonucu yazacak yeri de yok, her açılışta yeniden). Metni okumak
         * için yazı tipinin şekli gerekmiyor, yalnız harf genişlikleri; onlar
         * da PDF'in içinde ya da PDFBox'ın kendi ölçü dosyalarında. Bu yüzden
         * her yere PDFBox'la gelen tek yazı tipi veriliyor.
         */
        fun prepare() {
            synchronized(this) {
                if (prepared) return
                runCatching { PDFBoxConfig.setFontLoadLevel(PDFBoxConfig.FontLoadLevel.NONE) }
                runCatching { FontMappers.set(NoScanFontMapper) }
                prepared = true
            }
        }

        private var prepared = false

        /**
         * Sağdan sola yazılmış parçanın okuma sırası, harf kutularından.
         *
         * PDFBox önce bitişik harfi açıyor ("ﻷ" → "لأ") sonra bütün parçayı
         * ters çeviriyor; açılan iki harf de ters dönüyor ve "الأول" kelimesi
         * "األول" oluyordu (lam-elif Arapçada çok sık). Burada önce her harf
         * kutusu tek parça olarak yerine konuyor, açılması sonra
         * ([cleanLine]). Sağdan sola harf yoksa null: PDFBox'ın metni
         * olduğu gibi kalıyor.
         */
        internal fun logicalOrder(positions: List<TextPosition>): String? =
            logicalOrderOf(positions.map { it.unicode.orEmpty() })

        /** [logicalOrder]'ın saf hâli: harf kutularının metinleri, ekrandaki (soldan sağa) sırayla. */
        internal fun logicalOrderOf(units: List<String>): String? {
            if (units.isEmpty()) return null
            var rtl = 0
            var ltr = 0
            val keys = CharArray(units.size) { i ->
                val unit = units[i]
                val strong = unit.firstOrNull { isStrong(Character.getDirectionality(it)) }
                when (strong?.let { Character.getDirectionality(it) }) {
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
                    Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
                }
                strong ?: unit.firstOrNull() ?: ' '
            }
            if (rtl == 0) return null
            val base = if (rtl >= ltr) Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT
            val bidi = Bidi(String(keys), base)
            val levels = ByteArray(units.size) { bidi.getLevelAt(it).toByte() }
            val ordered: Array<Any> = units.toTypedArray()
            Bidi.reorderVisually(levels, 0, ordered, 0, ordered.size)
            return ordered.joinToString("")
        }

        private fun isStrong(direction: Byte): Boolean =
            direction == Character.DIRECTIONALITY_LEFT_TO_RIGHT ||
                direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC

        /**
         * Akış sırası karışık mı: satırların beşte birinden çoğunda bir
         * sonraki satır bir öncekinin belirgin üstünde başlıyor. İki sütunlu
         * sayfada yalnız bir kez (sütun geçişi) yukarı çıkılıyor.
         */
        internal fun outOfOrder(lines: List<PdfLine>): Boolean {
            val placed = lines.filter { it.placed }
            if (placed.size < 6) return false
            val height = placed.map { it.height }.sorted()[placed.size / 2]
            val jumps = placed.zipWithNext().count { (a, b) -> b.bottom < a.top - height * 1.5f }
            return jumps > 2 && jumps * 5 > placed.size
        }
    }

    private object NoScanFontMapper : FontMapper {
        private val fallback: TrueTypeFont by lazy {
            PDFBoxResourceLoader.getStream(FALLBACK_FONT).use { TTFParser().parse(it) }
        }

        override fun getTrueTypeFont(baseFont: String?, fontDescriptor: PDFontDescriptor?): FontMapping<TrueTypeFont> =
            FontMapping(fallback, true)

        override fun getFontBoxFont(baseFont: String?, fontDescriptor: PDFontDescriptor?): FontMapping<FontBoxFont> =
            FontMapping(fallback, true)

        override fun getCIDFont(
            baseFont: String?,
            fontDescriptor: PDFontDescriptor?,
            cidSystemInfo: PDCIDSystemInfo?,
        ): CIDFontMapping = CIDFontMapping(null, fallback, true)
    }
}

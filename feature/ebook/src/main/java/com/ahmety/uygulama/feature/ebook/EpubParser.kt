package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.isMostlyRightToLeft
import com.ahmety.uygulama.core.lookup.TextLanguage
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipFile

/** Kitabın tek bir bölümü: başlık + paragraflar. */
data class EpubChapter(
    val title: String,
    val paragraphs: List<String>,
)

data class EpubBook(
    val title: String,
    val author: String,
    val chapters: List<EpubChapter>,
    /**
     * [TextLanguage.TURKISH], [TextLanguage.OTHER] ya da boş (henüz
     * bakılmadı — bu alandan önce kaydedilmiş kitaplar). Bir kez
     * belirlenip kitapla birlikte saklanıyor.
     */
    val language: String = "",
)

/**
 * EPUB ayrıştırıcı.
 *
 * EPUB, içinde XHTML dosyaları bulunan bir ZIP arşivi. Ayrı bir kitap
 * kitaplığı eklemek yerine standardın kendi yolunu izliyoruz:
 * `META-INF/container.xml` → OPF dosyası → `manifest` (dosya listesi) +
 * `spine` (okuma sırası). Metni Jsoup ile çıkarıyoruz.
 *
 * Ayrıştırma tamamen dosya üzerinde; ağ erişimi yok.
 */
object EpubParser {

    /**
     * Resim paragrafının önündeki işaret.
     *
     * Bölümler metin dizisi olarak saklanıyor; resmi ayrı bir alan yapmak
     * kayıt biçimini ve okuyucuyu birden değiştirmek demekti. Onun yerine
     * resim, arşiv içindeki yolunu taşıyan bir satır olarak akışta duruyor.
     * Baştaki denetim karakteri metinde geçemez, karışma ihtimali yok.
     */
    const val IMAGE_MARKER = "\u0001img:"

    /** Bu satır bir resimse arşivdeki yolu, değilse null. */
    fun imagePath(paragraph: String): String? =
        paragraph.removePrefix(IMAGE_MARKER).takeIf { it != paragraph }

    fun parse(file: File): EpubBook? = runCatching {
        ZipFile(file).use { zip ->
            val opfPath = findOpfPath(zip) ?: return@use null
            val opfDoc = zip.readXml(opfPath) ?: return@use null
            val basePath = opfPath.substringBeforeLast('/', "")

            val title = opfDoc.selectFirst("metadata > dc|title, metadata > title")
                ?.text()
                ?.trim()
                .orEmpty()
                .ifBlank { file.nameWithoutExtension }
            val author = opfDoc.selectFirst("metadata > dc|creator, metadata > creator")
                ?.text()
                ?.trim()
                .orEmpty()

            // manifest: id -> href
            val hrefById = opfDoc.select("manifest > item").associate { item ->
                item.attr("id") to item.attr("href")
            }
            // spine: okuma sırası
            val spine = opfDoc.select("spine > itemref").mapNotNull { ref ->
                hrefById[ref.attr("idref")]
            }
            val hrefs = spine.ifEmpty {
                // spine yoksa manifest'teki xhtml dosyalarına düş.
                opfDoc.select("manifest > item")
                    .filter { it.attr("media-type").contains("xhtml", ignoreCase = true) }
                    .map { it.attr("href") }
            }

            // Bölüm adları önce kitabın kendi içindekiler tablosundan:
            // dosyanın içindeki <title> çoğu kitapta ya dosya adı
            // ("ch003.xhtml", Pandoc böyle yazıyor) ya da kitabın adı.
            val tocTitles = tableOfContents(zip, opfDoc, basePath)
            val chapters = hrefs.mapNotNull { href ->
                val entryPath = resolve(basePath, href)
                readChapter(zip, entryPath, tocTitles[entryPath], title)
            }.filter { it.paragraphs.isNotEmpty() }

            if (chapters.isEmpty()) return@use null
            // Dil kitap yüklenirken bir kez belirleniyor ve saklanıyor:
            // Türkçe kitapta seçim kutusu karşılık sormuyor.
            val language = TextLanguage.decide(declaredLanguage(opfDoc), textSample(chapters))
            EpubBook(title, author, chapters, language)
        }
    }.getOrNull()

    /**
     * Yalnız OPF'teki dil beyanı; kitabın tamamını ayrıştırmadan.
     *
     * Dil alanından önce yüklenmiş kitaplar için: onların metni zaten
     * kayıtlı, bir kez dil için bütün arşivi açıp okumak gereksiz.
     */
    fun declaredLanguage(file: File): String = runCatching {
        ZipFile(file).use { zip ->
            val opfPath = findOpfPath(zip) ?: return@use ""
            val opfDoc = zip.readXml(opfPath) ?: return@use ""
            declaredLanguage(opfDoc)
        }
    }.getOrDefault("")

    private fun declaredLanguage(opfDoc: org.jsoup.nodes.Document): String =
        opfDoc.selectFirst("metadata > dc|language, metadata > language")?.text()?.trim().orEmpty()

    /** Dil kararı için metin örneği: ilk bölümlerin yazıları, resimler hariç. */
    fun textSample(chapters: List<EpubChapter>): String = buildString {
        for (chapter in chapters) {
            for (paragraph in chapter.paragraphs) {
                if (paragraph.startsWith(IMAGE_MARKER)) continue
                append(paragraph).append(' ')
                if (length > 8000) return@buildString
            }
        }
    }

    /**
     * Kitap sağdan sola mı okunuyor. Tek bir Arapça harfe değil çoğunluğa
     * bakılıyor: içinde bir ayet geçen Türkçe kitap baştan sona ters diziliyordu.
     */
    fun isRightToLeft(chapters: List<EpubChapter>): Boolean = isMostlyRightToLeft(textSample(chapters))

    /**
     * Kitabın kapak görseli.
     *
     * Standart tek bir yol söylemiyor, bu yüzden sırayla deneniyor:
     * 1. EPUB 2'nin `<meta name="cover" content="ID">` işareti,
     * 2. EPUB 3'ün `properties="cover-image"` niteliği,
     * 3. adında "cover" geçen bir resim,
     * 4. arşivdeki ilk resim — bir şey göstermek hiç göstermemekten iyi.
     *
     * Ayrı bir fonksiyon: kapak yalnızca kitap yüklenirken bir kez
     * gerekiyor, oysa [parse] kitabı her açışta çalışıyor. Baytları
     * orada taşımak boşuna bellek olurdu.
     */
    fun coverBytes(file: File): ByteArray? = runCatching {
        ZipFile(file).use { zip ->
            val opfPath = findOpfPath(zip) ?: return@use null
            val opfDoc = zip.readXml(opfPath) ?: return@use null
            val basePath = opfPath.substringBeforeLast('/', "")

            // SVG çözülemiyor; "cover" işareti de bazen resmi değil kapak sayfasını
            // gösteriyor. Öyle bir aday öne geçince arşivdeki asıl kapağa hiç
            // bakılmıyordu, bu yüzden dört adımda da yalnız gerçek resimler var.
            val images = opfDoc.select("manifest > item").filter {
                isRasterImage(it.attr("href"), it.attr("media-type"))
            }

            val metaId = opfDoc.selectFirst("metadata > meta[name=cover]")?.attr("content")
            val candidates = buildList {
                if (!metaId.isNullOrBlank()) {
                    images.firstOrNull { it.attr("id") == metaId }?.let { add(it.attr("href")) }
                }
                images.firstOrNull { it.attr("properties").contains("cover-image") }
                    ?.let { add(it.attr("href")) }
                images.firstOrNull {
                    it.attr("id").contains("cover", ignoreCase = true) ||
                        it.attr("href").contains("cover", ignoreCase = true)
                }
                    ?.let { add(it.attr("href")) }
                images.firstOrNull()?.let { add(it.attr("href")) }
            }

            candidates.firstNotNullOfOrNull { href ->
                val entry = zip.getEntry(resolve(basePath, href)) ?: return@firstNotNullOfOrNull null
                if (entry.size > MAX_COVER_BYTES) return@firstNotNullOfOrNull null
                runCatching { zip.getInputStream(entry).use { it.readBytes() } }.getOrNull()
            }
        }
    }.getOrNull()

    private fun isRasterImage(href: String, type: String): Boolean =
        !type.contains("svg", ignoreCase = true) &&
            !href.endsWith(".svg", ignoreCase = true) &&
            (type.startsWith("image/", ignoreCase = true) ||
                IMAGE_SUFFIXES.any { href.endsWith(it, ignoreCase = true) })

    private val IMAGE_SUFFIXES = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif")

    /** Bundan büyük bir kapak zaten kapak değildir. */
    private const val MAX_COVER_BYTES = 8L * 1024 * 1024

    private fun findOpfPath(zip: ZipFile): String? {
        val container = zip.readXml("META-INF/container.xml")
        val fromContainer = container?.selectFirst("rootfile")?.attr("full-path")
        if (!fromContainer.isNullOrBlank()) return fromContainer
        // Bazı kitaplarda container.xml bozuk; .opf'yi arayarak bulalım.
        return zip.entries().asSequence()
            .map { it.name }
            .firstOrNull { it.endsWith(".opf", ignoreCase = true) }
    }

    /**
     * İçindekiler tablosu: arşivdeki dosya yolu → bölüm adı.
     *
     * EPUB 3 bunu `properties="nav"` taşıyan XHTML'de, EPUB 2 `toc.ncx`'te
     * tutuyor; çoğu kitapta ikisi birden var. Aynı dosyaya birden çok
     * bağlantı varsa (alt başlıklar `#bölüm` ekiyle aynı dosyayı gösterir)
     * ilk geçen alınıyor: o, dosyanın başladığı yerin adı.
     */
    private fun tableOfContents(zip: ZipFile, opfDoc: org.jsoup.nodes.Document, basePath: String): Map<String, String> {
        val titles = LinkedHashMap<String, String>()
        val items = opfDoc.select("manifest > item")

        items.firstOrNull { it.attr("properties").split(' ').contains("nav") }?.let { navItem ->
            val navPath = resolve(basePath, navItem.attr("href"))
            val navDir = navPath.substringBeforeLast('/', "")
            val navDoc = zip.readXml(navPath) ?: return@let
            val navs = navDoc.select("nav")
            // Sayfa listesi ve işaret noktaları da <nav>; yalnız içindekiler.
            val toc = navs.firstOrNull { it.attr("epub:type").split(' ').contains("toc") }
                ?: navs.firstOrNull()
                ?: return@let
            toc.select("a[href]").forEach { link ->
                val label = cleanTitle(repairMojibake(link.text().trim()))
                if (label.isNotEmpty()) titles.putIfAbsent(resolve(navDir, link.attr("href")), label)
            }
        }

        // Nav'ın atladığı dosyalar için NCX de okunuyor; ikisi çelişirse nav kazanır.
        val ncxId = opfDoc.selectFirst("spine")?.attr("toc").orEmpty()
        val ncxItem = items.firstOrNull { ncxId.isNotBlank() && it.attr("id") == ncxId }
            ?: items.firstOrNull { it.attr("media-type").contains("dtbncx", ignoreCase = true) }
        ncxItem?.let { item ->
            val ncxPath = resolve(basePath, item.attr("href"))
            val ncxDir = ncxPath.substringBeforeLast('/', "")
            val ncx = zip.readXml(ncxPath) ?: return@let
            // Seçici belgedeki sırayla dönüyor: iç içe noktalarda önce üst
            // başlık geliyor, aynı dosyada o kalıyor.
            ncx.select("navPoint").forEach { point ->
                val label = cleanTitle(
                    repairMojibake(point.selectFirst("navLabel > text")?.text()?.trim().orEmpty()),
                )
                val src = point.selectFirst("content")?.attr("src").orEmpty()
                if (label.isNotEmpty() && src.isNotBlank()) titles.putIfAbsent(resolve(ncxDir, src), label)
            }
        }
        return titles
    }

    /**
     * Ekranda bölüm adı olarak gösterilebilecek bir yazı mı.
     *
     * Dosya adı ("ch003.xhtml", "Text/part0003.html") okura bir şey
     * söylemiyor; öyle bir ad boş sayılıyor, ekran da "Bölüm 3" ya da
     * "Sonraki bölüm" yazıyor. Eski kayıtlar da okunurken bundan geçiyor:
     * o kitaplarda dosya adı bölüm adı olarak saklanmış durumda.
     */
    fun cleanTitle(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        if (FILE_NAME.matches(text)) return ""
        // Boşluksuz ve eğik çizgili bir şey yoldur, başlık değil.
        if (!text.contains(' ') && (text.contains('/') || text.contains('\\'))) return ""
        return text
    }

    /** Uzantısıyla bir dosya adı ya da yol; boşluksuz ad + bilinen uzantı. */
    private val FILE_NAME = Regex(
        "(?i)^\\S*\\.(x?html?|xml|ncx|opf|txt|css|jpe?g|png|gif|svg|webp)$",
    )

    private fun readChapter(
        zip: ZipFile,
        path: String,
        tocTitle: String?,
        bookTitle: String,
    ): EpubChapter? {
        val entry = zip.getEntry(path) ?: return null
        val bytes = runCatching {
            zip.getInputStream(entry).use { it.readBytes() }
        }.getOrNull() ?: return null

        // Kodlama: dosya geçerli UTF-8 ise UTF-8 olarak okuyoruz. Bazı EPUB'lar
        // gövdesi UTF-8 olduğu hâlde meta etiketinde latin-1 ilan ediyor;
        // Jsoup o etikete uyunca tırnaklar "â€™" gibi çıkıyordu.
        val charset = if (isValidUtf8(bytes)) "UTF-8" else null
        val doc = runCatching {
            Jsoup.parse(bytes.inputStream(), charset, "")
        }.getOrNull() ?: return null
        // svg ve betikler gidiyor ama <img> kalıyor: resimler kitabın parçası.
        doc.select("script, style, nav, svg").remove()

        // Sıra: içindekiler → metindeki ilk başlık → <title>. Eskiden
        // seçici belge sırasıyla döndüğü için <head> içindeki <title>
        // her zaman kazanıyordu; Pandoc'un ürettiği kitaplarda o, dosya adı.
        // <title> kitabın adıysa (Calibre her dosyaya onu yazıyor) bölüm adı
        // sayılmıyor: kırk bölümün kırkı da aynı adla görünürdü.
        val heading = cleanTitle(repairMojibake(doc.selectFirst("h1, h2, h3")?.text()?.trim().orEmpty()))
        val headTitle = cleanTitle(repairMojibake(doc.selectFirst("title")?.text()?.trim().orEmpty()))
            .takeUnless { it.equals(bookTitle, ignoreCase = true) }
            .orEmpty()
        val title = tocTitle?.takeIf { it.isNotEmpty() } ?: heading.ifEmpty { headTitle }
        val paragraphs = paragraphsOf(doc.body(), path.substringBeforeLast('/', ""))
        return if (paragraphs.isEmpty()) null else EpubChapter(title, paragraphs)
    }

    /**
     * Bölümün paragrafları, belgedeki sırayla.
     *
     * Belge bir kez baştan sona geziliyor ve her blok etiketinin başında ve
     * sonunda birikmiş yazı bir paragraf oluyor. Böylece metnin hangi etiketle
     * kurulduğu önemli değil: eskiden yalnız p/h/li/blockquote toplanıyor,
     * paragraflarını <div> ile kuran kitapta bölümden geriye yalnız başlık
     * kalıyordu; içinde <p> olan alıntı ve liste maddesi de iki kez yazılıyordu.
     *
     * Resim, yolunu taşıyan bir "paragraf" olarak akışa katılıyor — kitap zaten
     * paragraf dizisi olarak saklandığı için veri biçimi değişmiyor. Cümlenin
     * ortasındaki resim yazıyı bölmüyor, paragrafının ardından geliyor.
     */
    private fun paragraphsOf(body: Element, chapterDir: String): List<String> {
        val out = mutableListOf<String>()
        val run = StringBuilder()
        val images = mutableListOf<String>()

        fun flush() {
            // TextNode.text() boşlukları jsoup'un text()'iyle aynı kurala indiriyor.
            val text = repairMojibake(TextNode(run.toString()).text().trim())
            if (text.length > 1) out += text
            out += images
            run.setLength(0)
            images.clear()
        }

        fun visit(node: Node) {
            if (node is TextNode) {
                run.append(node.wholeText)
                return
            }
            if (node !is Element) return
            // Basılı kitabın sayfa numarası metnin parçası değil.
            val pageBreak = node.attr("epub:type").contains("pagebreak") || node.attr("role") == "doc-pagebreak"
            if (pageBreak && node.text().length < 10) return
            when (val tag = node.normalName()) {
                "br" -> run.append(' ')
                "img" -> {
                    val src = node.attr("src").ifBlank { node.attr("xlink:href") }
                    if (src.isNotBlank()) {
                        images += IMAGE_MARKER + resolve(chapterDir, src)
                        if (run.isBlank()) flush()
                    }
                }
                else -> {
                    val block = tag in BLOCK_TAGS
                    if (block) flush()
                    node.childNodes().forEach(::visit)
                    if (block) flush()
                }
            }
        }

        visit(body)
        flush()
        return out
    }

    /** Başında ve sonunda yeni paragraf açılan etiketler. */
    private val BLOCK_TAGS = setOf(
        "body", "p", "h1", "h2", "h3", "h4", "h5", "h6", "div", "section", "article", "main", "aside", "nav",
        "header", "footer", "blockquote", "pre", "address", "center", "figure", "figcaption", "hr",
        "ul", "ol", "li", "dl", "dt", "dd", "table", "caption", "thead", "tbody", "tfoot", "tr", "td", "th",
    )

    /** OPF'deki göreli yolu ZIP içindeki gerçek yola çevirir. */
    private fun resolve(basePath: String, href: String): String {
        // "My%20Chapter.xhtml" gibi yollar ZIP içinde çözülmüş adla duruyor.
        // "+" yolda gerçek bir artı; form çözümü onu boşluğa çeviriyordu.
        val clean = runCatching {
            URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8")
        }.getOrDefault(href.substringBefore('#'))
        return "$basePath/$clean"
            // "a/b/../c" gibi yolları düzleştir.
            .split('/')
            .fold(mutableListOf<String>()) { acc, part ->
                when (part) {
                    "", "." -> Unit
                    ".." -> if (acc.isNotEmpty()) acc.removeAt(acc.lastIndex) else Unit
                    else -> acc.add(part)
                }
                acc
            }
            .joinToString("/")
    }

    /** Baytlar geçerli UTF-8 mi (kesin kontrol). */
    private fun isValidUtf8(bytes: ByteArray): Boolean = runCatching {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes))
        true
    }.getOrDefault(false)

    /**
     * Kitabın kendisi bozuk üretilmişse (UTF-8 metin latin-1 olarak kaydedilmiş)
     * okuma anında düzeltilemez; metinde "â€™" gibi imzalar varsa baytları geri
     * çevirip yeniden çözüyoruz.
     */
    internal fun repairMojibake(text: String): String {
        if (!text.contains('\u00e2') && !text.contains('\u00c3')) return text
        val repaired = runCatching {
            String(text.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
        }.getOrNull() ?: return text
        // Yalnızca gerçekten düzeldiyse kullan.
        return if (repaired.count { it == '\ufffd' } <= text.count { it == '\ufffd' } &&
            !repaired.contains("\u00e2\u0080")
        ) {
            repaired
        } else {
            text
        }
    }

    private fun ZipFile.readXml(path: String) = runCatching {
        val entry = getEntry(path) ?: return@runCatching null
        getInputStream(entry).use { stream -> Jsoup.parse(stream, null, "", Parser.xmlParser()) }
    }.getOrNull()
}

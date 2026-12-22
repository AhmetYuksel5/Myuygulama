package com.ahmety.uygulama.feature.library

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

// Bu dosyada Android yok: ayrıştırma ve süzgeçler JVM testlerinde gerçek
// akış örnekleriyle denenebilsin diye ağdan ve önbellekten ayrı duruyor.

/** Pocket Keşfet kategorileri. */
internal enum class FeedCategory(val id: String, val label: String) {
    ALL("all", "Tümü"),
    PRODUCTIVITY("productivity", "Verimlilik"),
    LEARNING("learning", "Öğrenme"),
    DECISION("decision", "Karar"),
    PSYCHOLOGY("psychology", "Psikoloji"),
    GROWTH("growth", "Gelişim"),
    IDEAS("ideas", "Fikir"),
    WORK("work", "İş hayatı"),
    TURKISH("tr", "Türkçe"),
    ;

    companion object {
        fun fromId(id: String?): FeedCategory = entries.firstOrNull { it.id == id } ?: GROWTH
    }
}

/** Akıştan gelen, süzgeçten geçmiş tek bir yazı. */
internal data class FeedItem(
    val title: String,
    val source: String,
    val url: String,
    val published: Long,
    val category: FeedCategory = FeedCategory.GROWTH,
    val imageUrl: String? = null,
    val excerpt: String = "",
    /** Akış yazının tamamını veriyorsa kelime sayısı; özet akışında 0. */
    val words: Int = 0,
)

/**
 * Bir akış kaynağı.
 *
 * [fullText] akışın yazının tamamını taşıyıp taşımadığı: uzunluk süzgeci
 * yalnız o zaman anlamlı; özet akışında yazı okuyucuda açılınca çekiliyor.
 * [broad] konu dışı yazısı çok olan genel yayınlar: onlarda konu listesine
 * uymayan yazı düşüyor. [weight] sıralamada kaynağın ağırlığı.
 */
internal data class FeedSource(
    val name: String,
    val url: String,
    val site: String,
    val category: FeedCategory,
    val fullText: Boolean = true,
    val broad: Boolean = false,
    val weight: Double = 1.0,
    val minWords: Int = FeedFilter.MIN_WORDS,
)

/** Ayrıştırıcının ham çıktısı: süzgeçten önce. */
internal data class RawFeedItem(
    val title: String,
    val link: String,
    val published: Long,
    val imageUrl: String?,
    /** Akışın verdiği en uzun gövde (content:encoded / content / description), düz metin. */
    val bodyText: String,
    /** description / summary, düz metin; Substack'te alt başlık. */
    val summaryText: String,
    val categories: List<String>,
)

internal object FeedSources {

    /**
     * 2026-12-13'te tek tek çekilip denenen akışlar. James Clear (2020'den
     * beri ölü), Lifehacker (indirim ve SEO), Mark Manson ve Wait But Why
     * (yazmıyorlar), Wired Ideas (kapandı), MIT Tech Review ve The Verge
     * (konu dışı) çıkarıldı.
     */
    val ALL: List<FeedSource> = listOf(
        FeedSource("Cal Newport", "https://calnewport.com/feed/", "https://calnewport.com", FeedCategory.PRODUCTIVITY, weight = 1.3, minWords = 450),
        FeedSource("Tiago Forte", "https://fortelabs.com/feed/", "https://fortelabs.com", FeedCategory.PRODUCTIVITY),
        FeedSource("Ness Labs", "https://nesslabs.com/feed/", "https://nesslabs.com", FeedCategory.PRODUCTIVITY),
        FeedSource("Scott H. Young", "https://www.scotthyoung.com/blog/feed/", "https://www.scotthyoung.com", FeedCategory.LEARNING, weight = 1.2, minWords = 500),
        FeedSource("Commoncog", "https://commoncog.com/rss/", "https://commoncog.com", FeedCategory.LEARNING),
        FeedSource("Henrik Karlsson", "https://www.henrikkarlsson.xyz/feed", "https://www.henrikkarlsson.xyz", FeedCategory.LEARNING),
        FeedSource("The Learning Scientists", "https://www.learningscientists.org/blog?format=rss", "https://www.learningscientists.org", FeedCategory.LEARNING, weight = 0.9),
        FeedSource("Annie Duke", "https://annieduke.substack.com/feed", "https://annieduke.substack.com", FeedCategory.DECISION),
        FeedSource("Morgan Housel", "https://collabfund.com/feed.xml", "https://collabfund.com", FeedCategory.DECISION, weight = 1.1),
        FeedSource("Psyche", "https://psyche.co/feed", "https://psyche.co", FeedCategory.PSYCHOLOGY, fullText = false, weight = 1.2),
        FeedSource("Experimental History", "https://www.experimental-history.com/feed", "https://www.experimental-history.com", FeedCategory.PSYCHOLOGY),
        FeedSource("Greater Good", "https://greatergood.berkeley.edu/site/rss/articles", "https://greatergood.berkeley.edu", FeedCategory.PSYCHOLOGY, broad = true, weight = 0.7),
        FeedSource("Brad Stulberg", "https://bradstulberg.substack.com/feed", "https://www.bradstulberg.org", FeedCategory.GROWTH, weight = 1.1, minWords = 450),
        FeedSource("Steve Magness", "https://stevemagness.substack.com/feed", "https://stevemagness.substack.com", FeedCategory.GROWTH),
        FeedSource("Sasha Chapin", "https://sashachapin.substack.com/feed", "https://sashachapin.substack.com", FeedCategory.GROWTH),
        FeedSource("Raptitude", "https://www.raptitude.com/feed/", "https://www.raptitude.com", FeedCategory.GROWTH),
        // Leo Babauta ve Adam Grant kısa yazıyor; 600 sınırı ikisini de
        // tamamen silerdi.
        FeedSource("Zen Habits", "https://zenhabits.net/feed/", "https://zenhabits.net", FeedCategory.GROWTH, weight = 0.8, minWords = 400),
        FeedSource("Aeon", "https://aeon.co/feed.rss", "https://aeon.co", FeedCategory.IDEAS, fullText = false, weight = 1.2),
        FeedSource("The Marginalian", "https://www.themarginalian.org/feed/", "https://www.themarginalian.org", FeedCategory.IDEAS),
        FeedSource("Dynomight", "https://dynomight.net/feed.xml", "https://dynomight.net", FeedCategory.IDEAS, weight = 0.9),
        FeedSource("The Atlantic", "https://www.theatlantic.com/feed/channel/ideas/", "https://www.theatlantic.com", FeedCategory.IDEAS, broad = true, weight = 0.8),
        FeedSource("One Useful Thing", "https://www.oneusefulthing.org/feed", "https://www.oneusefulthing.org", FeedCategory.WORK),
        FeedSource("Derek Thompson", "https://www.derekthompson.org/feed", "https://www.derekthompson.org", FeedCategory.WORK, broad = true, weight = 0.9),
        FeedSource("Adam Grant", "https://adamgrant.substack.com/feed", "https://adamgrant.substack.com", FeedCategory.WORK, minWords = 250),
        // HBR akışı bağlantıları göreli veriyor ("/2026/12/..."); site
        // adresi onları tamamlamak için.
        FeedSource("Harvard Business Review", "https://feeds.feedburner.com/harvardbusiness", "https://hbr.org", FeedCategory.WORK, fullText = false, broad = true, weight = 0.7),
        // Türkçe dergi yazıları İngilizcedekilerden kısa; 600'de sağlam
        // yazılar da gidiyordu.
        FeedSource("İndigo Dergisi", "https://www.indigodergisi.com/feed/", "https://www.indigodergisi.com", FeedCategory.TURKISH, broad = true, weight = 0.6, minWords = 450),
    )
}

/** HTML parçasını okunur düz metne çeviren küçük yardımcılar. */
internal object FeedText {

    private val DROP_BLOCKS = Regex(
        """<(script|style|figcaption|noscript)\b[^>]*>.*?</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val BLOCK_TAGS = Regex("""</?(p|div|br|h[1-6]|li|blockquote|figure|tr)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TAGS = Regex("""<[^>]+>""")
    private val SPACES = Regex("""[ \t ]+""")
    private val NEWLINES = Regex("""\s*\n\s*""")

    // WordPress özetin sonuna kendi künyesini ekliyor; özet satırında
    // "The post X appeared first on Y" görünmesin.
    private val WP_TRAILER = Regex("""The post .{1,300}? appeared first on .{1,120}?\.?\s*$""", RegexOption.DOT_MATCHES_ALL)
    // Psyche ve Aeon özetin sonuna "- by Yazar Read on Psyche" ekliyor;
    // giriş satırının son sözü künye olmasın.
    private val READ_ON_TRAILER = Regex("""\s*[-–—]\s*by\s.{1,200}?\s+Read on (Psyche|Aeon)\.?\s*$|\s*Read on (Psyche|Aeon)\.?\s*$""", RegexOption.IGNORE_CASE)
    private val ELLIPSIS_TAIL = Regex("""\s*(\[(…|\.\.\.|&hellip;)\]|Read more|Continue reading.*)\s*$""", RegexOption.IGNORE_CASE)

    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "hellip" to "…", "mdash" to "—", "ndash" to "–", "rsquo" to "’", "lsquo" to "‘",
        "rdquo" to "”", "ldquo" to "“", "laquo" to "«", "raquo" to "»", "middot" to "·",
        "eacute" to "é", "ccedil" to "ç", "ouml" to "ö", "uuml" to "ü", "copy" to "©",
    )
    private val ENTITY = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")

    fun decodeEntities(text: String): String = ENTITY.replace(text) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> e.substring(2).toIntOrNull(16)?.let(::codePoint)
            e.startsWith("#") -> e.substring(1).toIntOrNull()?.let(::codePoint)
            else -> NAMED[e]
        } ?: m.value
    }

    private fun codePoint(cp: Int): String? =
        if (Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else null

    /** Paragraf sonlarını satır sonu olarak koruyan düz metin. */
    fun htmlToText(html: String): String {
        if (html.isBlank()) return ""
        val noBlocks = DROP_BLOCKS.replace(html, " ")
        val lines = BLOCK_TAGS.replace(noBlocks, "\n")
        val plain = decodeEntities(TAGS.replace(lines, " "))
        return NEWLINES.replace(SPACES.replace(plain, " "), "\n").trim()
    }

    /**
     * Okuma süresi (dakika); en az bir. Keşfet ile kaydedilenler aynı hesabı
     * kullanıyor: aynı yazı kaydedilince süresi değişiyordu.
     */
    fun readingMinutes(words: Int): Int = ((words + 229) / 230).coerceAtLeast(1)

    /**
     * Yazının yaşı takvim günüyle. Yirmi dört saatlik farka bakınca dün akşam
     * çıkan yazı bu sabah "bugün" yazıyordu.
     */
    fun ageLabel(published: Long, now: Long, zone: ZoneId): String {
        fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(day(published), day(now)).coerceAtLeast(0)
        return when {
            days == 0L -> "bugün"
            days == 1L -> "dün"
            days < 7 -> "$days gün önce"
            days < 30 -> "${days / 7} hafta önce"
            else -> "${days / 30} ay önce"
        }
    }

    fun wordCount(text: String): Int {
        var count = 0
        var inWord = false
        for (ch in text) {
            val letter = ch.isLetterOrDigit()
            if (letter && !inWord) count++
            inWord = letter || (inWord && (ch == '\'' || ch == '’' || ch == '-'))
        }
        return count
    }

    /** Liste satırındaki iki-üç satırlık giriş. Sözcük ortasında kesilmiyor. */
    fun excerpt(text: String, maxChars: Int = 260): String {
        var t = WP_TRAILER.replace(text, "").replace('\n', ' ')
        t = READ_ON_TRAILER.replace(t, "")
        t = ELLIPSIS_TAIL.replace(t, "").trim()
        if (t.length <= maxChars) return t
        val cut = t.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
        return t.substring(0, cut).trimEnd(',', ';', ':', '—', '–', '-', ' ') + "…"
    }
}

/**
 * RSS 2.0 ve Atom ayrıştırıcısı. Ad alanını bilen DOM kullanılıyor: HBR
 * etiketlerine "ns6:" öneki koyuyor, öneke bakan okuyucu onu hiç görmüyordu.
 */
internal object FeedParser {

    private const val NS_CONTENT = "http://purl.org/rss/1.0/modules/content/"
    private const val NS_MEDIA = "http://search.yahoo.com/mrss/"

    private val IMG_SRC = Regex("""<img\b[^>]*?\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    // Sayaç pikselleri, yazar avatarları ve emojiler kapak değil.
    private val BAD_IMAGE = Regex(
        """(feedburner|stats\.wordpress|pixel|gravatar|/emoji/|s\.w\.org|1x1|spacer|tracking|\.gif(\?|$)|\.svg(\?|$))""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(input: InputStream, base: String): List<RawFeedItem> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
        }
        // Dış varlık yüklemesi kapalı: akış başkasının sunucusundan geliyor.
        // Android'in ayrıştırıcısı bu özellikleri tanımayabilir; tanımazsa
        // zaten dış varlık çözmüyor.
        runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        val doc = factory.newDocumentBuilder().parse(input)
        val nodes = ArrayList<Element>()
        collect(doc.documentElement, nodes)
        return nodes.mapNotNull { parseItem(it, base) }
    }

    private fun collect(node: Node, out: MutableList<Element>) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            val name = localName(child)
            if (name == "item" || name == "entry") out += child else collect(child, out)
        }
    }

    private fun localName(e: Element): String =
        (e.localName ?: e.tagName.substringAfter(':')).lowercase(Locale.ROOT)

    private fun parseItem(item: Element, base: String): RawFeedItem? {
        var title = ""
        var link = ""
        var date = 0L
        var updated = 0L
        var image: String? = null
        var encoded = ""
        var content = ""
        var summary = ""
        val categories = ArrayList<String>()

        val children = item.childNodes
        for (i in 0 until children.length) {
            val c = children.item(i) as? Element ?: continue
            val ns = c.namespaceURI
            when (localName(c)) {
                "title" -> if (ns != NS_MEDIA) title = c.textContent.orEmpty().trim()
                "link" -> {
                    val href = c.getAttribute("href")
                    val rel = c.getAttribute("rel")
                    val type = c.getAttribute("type")
                    if (href.isNotBlank()) {
                        when {
                            rel == "enclosure" && type.startsWith("image/") -> if (image == null) image = href
                            rel.isEmpty() || rel == "alternate" -> if (link.isEmpty() || rel == "alternate") link = href.trim()
                        }
                    } else {
                        val text = c.textContent.orEmpty().trim()
                        if (text.isNotEmpty() && link.isEmpty()) link = text
                    }
                }
                "encoded" -> if (ns == NS_CONTENT) encoded = c.textContent.orEmpty()
                "content" -> if (ns == NS_MEDIA) {
                    if (image == null) image = mediaUrl(c)
                } else {
                    content = c.textContent.orEmpty()
                }
                "thumbnail" -> if (ns == NS_MEDIA && image == null) image = mediaUrl(c)
                "group" -> if (ns == NS_MEDIA && image == null) {
                    val inner = c.getElementsByTagNameNS(NS_MEDIA, "content")
                    if (inner.length > 0) image = mediaUrl(inner.item(0) as Element)
                }
                "enclosure" -> if (image == null) {
                    val t = c.getAttribute("type")
                    val u = c.getAttribute("url")
                    if (u.isNotBlank() && (t.isEmpty() || t.startsWith("image/"))) image = u
                }
                // HBR kapak görselini kendi etiketinde veriyor.
                "feature-image-uri" -> if (image == null) image = c.textContent.orEmpty().trim().ifEmpty { null }
                "description", "summary" -> if (ns != NS_MEDIA) summary = c.textContent.orEmpty()
                "category" -> {
                    val label = c.getAttribute("label").ifBlank { c.getAttribute("term") }
                        .ifBlank { c.textContent.orEmpty() }.trim()
                    if (label.isNotEmpty() && label.any(Char::isLetter)) categories += label
                }
                "pubdate", "published", "date" -> if (date == 0L) date = parseDate(c.textContent.orEmpty().trim())
                // Atom'da "updated" düzeltmede de değişiyor; yayın tarihi varsa o.
                "updated" -> if (updated == 0L) updated = parseDate(c.textContent.orEmpty().trim())
            }
        }

        val resolvedLink = resolve(base, link) ?: return null
        val bodyHtml = listOf(encoded, content, summary).maxByOrNull { it.length }.orEmpty()
        if (image == null) {
            image = IMG_SRC.findAll(bodyHtml).map { it.groupValues[1] }.firstOrNull { !BAD_IMAGE.containsMatchIn(it) }
        }
        val cleanTitle = FeedText.htmlToText(title).replace('\n', ' ')
        if (cleanTitle.isBlank()) return null
        return RawFeedItem(
            title = cleanTitle,
            link = resolvedLink,
            published = if (date > 0) date else updated,
            imageUrl = image?.let { resolve(base, FeedText.decodeEntities(it)) }?.takeUnless { BAD_IMAGE.containsMatchIn(it) },
            bodyText = FeedText.htmlToText(bodyHtml),
            summaryText = FeedText.htmlToText(summary),
            categories = categories,
        )
    }

    private fun mediaUrl(e: Element): String? {
        val u = e.getAttribute("url")
        val medium = e.getAttribute("medium")
        val type = e.getAttribute("type")
        if (u.isBlank()) return null
        if (medium.isNotEmpty() && medium != "image") return null
        if (type.isNotEmpty() && !type.startsWith("image/")) return null
        return u
    }

    /**
     * Göreli bağlantıyı site adresine göre tamamlar; http'yi https'e
     * çevirir (Android düz http'ye izin vermiyor).
     */
    fun resolve(base: String, link: String): String? {
        val trimmed = link.trim()
        if (trimmed.isEmpty()) return null
        val abs = runCatching { URI(base).resolve(URI(trimmed.replace(" ", "%20"))).toString() }.getOrNull()
            ?: return null
        if (!abs.startsWith("http://") && !abs.startsWith("https://")) return null
        return if (abs.startsWith("http://")) "https://" + abs.removePrefix("http://") else abs
    }

    fun parseDate(text: String): Long {
        if (text.isEmpty()) return 0L
        runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        for (pattern in DATE_PATTERNS) {
            runCatching { return SimpleDateFormat(pattern, Locale.US).parse(text)!!.time }
        }
        return 0L
    }

    private val DATE_PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd",
    )
}

/**
 * Pocket'a ne gireceğine karar veren kurallar. Hepsi saf fonksiyon:
 * kaynak listesi değişse de testler aynı kalıyor.
 */
internal object FeedFilter {

    const val MIN_WORDS = 600
    const val PER_WEEK = 3
    const val PER_SOURCE = 8
    const val MAX_AGE_DAYS = 120L
    const val MAX_ITEMS = 120
    private const val DAY = 86_400_000L
    private const val WEEK = 7 * DAY

    private const val NUM = "(\\d+|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty)"

    /** Liste yazıları, indirimler, reklam, podcast, duyuru, burç. */
    private val TITLE_BLACKLIST = listOf(
        "^$NUM (ways|tips|hacks|things|signs|reasons|habits|books|tv series|films|movies)\\b",
        "\\bdeals?\\b", "% off", "\\bsale\\b", "gift guide", "\\bbest .* (for|of) 20\\d\\d", "favorite .* of 20\\d\\d",
        "sponsored", "partner content", "advertorial",
        "podcast", "\\bepisode\\b", "transcript", "^listen\\b", "listen —", "\\[outliers\\]", "book talk",
        "^links\\b", "weekly links", "link roundup", "roundup", "round-up", "weekly reading", "what i'?m reading", "open thread", "mailbag",
        "ask me anything", "happiness calendar",
        "webinar", "(my|our|new|free|online) course", "course launch", "cohort", "\\benroll", "\\blaunch(ing)? (of|my|our)\\b", "pre-?order",
        "welcoming .* to", "why we'?re investing", "apply now", "innovation summit",
        "\\blaunches\\b", "(my|our|new|next) .*\\bclass\\b", "most popular", "^the $NUM most\\b",
        "masterclass", "book tour", "live q ?& ?a", "\\bq ?& ?a\\b", "call for", "attractive single",
        "burç", "kampanya", "indirim", "çekiliş",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** Video, film ve podcast sayfaları okunacak yazı değil. */
    // "podcast" yol parçasının herhangi bir yerinde olabilir: Farnam Street
    // bölümleri "/knowledge-project-podcast/" altında geliyordu.
    private val URL_BLACKLIST = Regex("""/(videos?|films?|portraits|episodes?|audio)/|/[^/?#]*podcast[^/?#]*/|/fla-|/shorts-\d+""", RegexOption.IGNORE_CASE)

    // Sözcük başında eşleşme: kök yeter ("productiv" → productivity,
    // "ertele" → erteleme). "time" ve "work" tek başına her yazıda geçtiği
    // için ancak kalıp içinde sayılıyor.
    private val TOPICS = listOf(
        "focus", "attention", "distract", "habit", "productiv", "time management", "time-blocking", "timebox",
        "schedul", "deep work", "learn", "memory", "memori", "skill", "expert", "practice",
        "decision", "judgment", "judgement", "motivat", "procrastinat", "burnout",
        "burned out", "meaning", "purpose", "career", "mind", "psycholog", "wellbeing", "well-being",
        "resilien", "self-", "anxiety", "stress", "attention", "workday", "work-life", "work life",
        "remote work", "overwork", "workload", "meeting", "leadership", "boredom", "sleep",
        "odak", "alışkanlık", "verimli", "zaman yönetimi", "öğren", "hafıza", "bellek", "karar",
        "motivasyon", "ertele", "tükenmiş", "psikoloj", "kariyer", "beyin", "stres", "özgüven",
    )
    private val TOPIC_REGEX = Regex(
        TOPICS.distinct().joinToString("|", prefix = "(?<![\\p{L}\\p{N}])(", postfix = ")") { Regex.escape(it) },
        RegexOption.IGNORE_CASE,
    )

    private val PAYWALL = listOf(
        "paid subscribers", "keep reading with", "this post is for paid", "upgrade to paid",
        "subscribe to keep reading", "members only", "members have access",
    )
    private val TEASER_TAIL = Regex("""(read more|continue reading[^\n]*|\[…\]|\[\.\.\.\])\s*$""", RegexOption.IGNORE_CASE)

    // HBR'nin sponsorlu yazısı başlıkta değil, girişin ilk sözlerinde belli.
    private val PROMO_LEAD = Regex("""masterclass|webinar|register (now|today)|book tour|live q ?& ?a|enroll(ment)? (now|is open)""", RegexOption.IGNORE_CASE)
    private val SPONSORED_LEAD = Regex("""^(sponsor(ed)? content|partner content|sponsored by|paid post)""", RegexOption.IGNORE_CASE)

    fun titleBlocked(title: String): Boolean = TITLE_BLACKLIST.any { it.containsMatchIn(title) }

    fun urlBlocked(url: String): Boolean = URL_BLACKLIST.containsMatchIn(url)

    /** Konu listesine uyuyor mu? Yalnız başlık, giriş ve etiketlere bakılır: gövdede her sözcük geçer. */
    fun onTopic(title: String, lead: String, categories: List<String> = emptyList()): Boolean {
        val text = normalizeCase(buildString {
            append(title).append(' ')
            append(lead.take(500)).append(' ')
            categories.forEach { append(it).append(' ') }
        })
        return TOPIC_REGEX.containsMatchIn(text)
    }

    // Türkçe "İ" kökenden küçültülünce noktalı i + birleşik nokta oluyor;
    // "İndigo" aramada "indigo" olarak bulunsun.
    private fun normalizeCase(s: String): String = s.lowercase(Locale.ROOT).replace("̇", "")

    /** Substack ve benzerlerinde ücretli yazının görünen ilk paragrafı. */
    fun isPaywallTeaser(body: String, words: Int = FeedText.wordCount(body)): Boolean {
        if (words >= 400) return false
        val lower = body.lowercase(Locale.ROOT)
        return PAYWALL.any { it in lower } || TEASER_TAIL.containsMatchIn(body.trim())
    }

    /** Ham öğeyi kaynağın kurallarıyla değerlendirir; geçmezse null. */
    fun accept(raw: RawFeedItem, src: FeedSource): FeedItem? {
        if (titleBlocked(raw.title) || urlBlocked(raw.link)) return null
        val words = if (src.fullText) FeedText.wordCount(raw.bodyText) else 0
        if (src.fullText) {
            if (isPaywallTeaser(raw.bodyText, words)) return null
            if (words < src.minWords) return null
        }
        val lead = leadText(raw)
        if (SPONSORED_LEAD.containsMatchIn(lead.trim())) return null
        // Özeti bir etkinlik/eğitim duyurusuyla başlayan yazı (HBR "Executive
        // Masterclass…") tanıtım; başlığı masum görünse de alınmıyor.
        if (PROMO_LEAD.containsMatchIn(lead.take(160))) return null
        if (src.broad && !onTopic(raw.title, lead, raw.categories)) return null
        return FeedItem(
            title = raw.title,
            source = src.name,
            url = normalizeUrl(raw.link, keepCase = true),
            published = raw.published,
            category = src.category,
            imageUrl = raw.imageUrl,
            excerpt = FeedText.excerpt(lead),
            words = words,
        )
    }

    /**
     * Giriş metni: kısa bir özet/alt başlık varsa o (Substack'te yazarın
     * kendi alt başlığı), yoksa gövdenin başı.
     */
    fun leadText(raw: RawFeedItem): String {
        val summary = raw.summaryText.trim()
        val summaryWords = FeedText.wordCount(summary)
        val usable = summaryWords in 6..120 && !summary.equals(raw.title, ignoreCase = true)
        val lead = if (usable) summary else raw.bodyText.take(1200)
        // Bazı WordPress akışları gövdeye başlığı ve "By Yazar" satırını
        // da koyuyor; giriş satırında başlık iki kez okunmasın.
        return BYLINE.replace(lead.removePrefix(raw.title).trimStart(), "")
    }

    private val BYLINE = Regex("""^By \p{Lu}[\p{L}.'-]*( \p{Lu}[\p{L}.'-]*)\s+""")

    private val TRACKING_PARAM = Regex("""^(utm_[a-z]+|ref|source|r|s|fbclid|gclid|mc_cid|mc_eid|publication_id|post_id|isFreemail|triedRedirect)$""", RegexOption.IGNORE_CASE)

    /**
     * İzleme parametreleri ve parça atılmış adres. [keepCase] false ise
     * karşılaştırma anahtarı: küçük harf, "www." ve sondaki "/" atılır.
     */
    fun normalizeUrl(url: String, keepCase: Boolean = false): String {
        val noFragment = url.substringBefore('#')
        val path = noFragment.substringBefore('?')
        val query = noFragment.substringAfter('?', "")
            .split('&')
            .filter { it.isNotBlank() && !TRACKING_PARAM.matches(it.substringBefore('=')) }
        val clean = if (query.isEmpty()) path else path + "?" + query.joinToString("&")
        if (keepCase) return clean
        return clean.lowercase(Locale.ROOT)
            .replaceFirst("http://", "https://")
            .replaceFirst("://www.", "://")
            .trimEnd('/')
    }

    fun normalizeTitle(title: String): String =
        normalizeCase(title).filter { it.isLetterOrDigit() || it == ' ' }.split(' ').filter(String::isNotBlank).joinToString(" ")

    fun dedupe(items: List<FeedItem>): List<FeedItem> {
        val urls = HashSet<String>()
        val titles = HashSet<String>()
        return items.filter { urls.add(normalizeUrl(it.url)) and titles.add(normalizeTitle(it.title)) }
    }

    /**
     * Kaynak başına haftada en çok [PER_WEEK] yazı: HBR günde on yazı
     * atıyor, sınır olmasa liste onun olurdu. Haftalar bugünden geriye
     * sayılıyor; her haftada en yenileri kalıyor.
     */
    fun capPerWeek(items: List<FeedItem>, now: Long, perWeek: Int = PER_WEEK): List<FeedItem> =
        items.groupBy { it.source }.values.flatMap { list ->
            list.sortedByDescending { it.published }
                .groupBy { ((now - it.published).coerceAtLeast(0) / WEEK) }
                .values.flatMap { it.take(perWeek) }
        }

    /** Tazelik × kaynak ağırlığı: iki haftada yarıya inen puan. */
    fun score(item: FeedItem, weight: Double, now: Long): Double {
        val ageDays = if (item.published > 0) (now - item.published).coerceAtLeast(0) / DAY.toDouble() else 60.0
        return weight * Math.pow(0.5, ageDays / 14.0)
    }

    /**
     * Bütün kaynaklardan gelen öğeleri tek listeye çevirir: süzgeç,
     * tekrar ayıklama, haftalık sınır, sıralama.
     */
    fun select(
        perSource: List<Pair<FeedSource, List<RawFeedItem>>>,
        now: Long,
    ): List<FeedItem> {
        val weights = HashMap<String, Double>()
        val accepted = perSource.flatMap { (src, raws) ->
            weights[src.name] = maxOf(weights[src.name] ?: 0.0, src.weight)
            raws.mapNotNull { accept(it, src) }
        }.filter { it.published <= 0 || now - it.published <= MAX_AGE_DAYS * DAY }
        return rank(accepted, weights, now)
    }

    fun rank(items: List<FeedItem>, weights: Map<String, Double>, now: Long): List<FeedItem> {
        val fresh = dedupe(items.sortedByDescending { it.published })
        val capped = capPerWeek(fresh, now)
            .groupBy { it.source }.values
            .flatMap { it.sortedByDescending(FeedItem::published).take(PER_SOURCE) }
        return capped.sortedByDescending { score(it, weights[it.source] ?: 1.0, now) }.take(MAX_ITEMS)
    }
}

/**
 * Akış sağlığı. Uzun süredir yazmayan ya da arka arkaya hata veren akış
 * her yenilemede bekletilmesin, ama tamamen de unutulmasın: ara ara yeniden
 * deneniyor.
 */
internal data class FeedHealth(
    val failures: Int = 0,
    val lastAttempt: Long = 0L,
    val newestItem: Long = 0L,
) {
    fun shouldFetch(now: Long): Boolean {
        val since = now - lastAttempt
        if (failures >= FAILURE_LIMIT) {
            val waitDays = (failures - FAILURE_LIMIT + 1).coerceAtMost(7)
            if (since < waitDays * DAY) return false
        }
        if (newestItem > 0 && now - newestItem > SILENT_DAYS * DAY && since < 7 * DAY) return false
        return true
    }

    fun succeeded(now: Long, newest: Long) =
        copy(failures = 0, lastAttempt = now, newestItem = if (newest > 0) newest else newestItem)

    fun failed(now: Long) = copy(failures = failures + 1, lastAttempt = now)

    companion object {
        const val FAILURE_LIMIT = 3
        const val SILENT_DAYS = 180L
        private const val DAY = 86_400_000L

        /** "adres\thata\tson deneme\ten yeni yazı" satırları. */
        fun encode(map: Map<String, FeedHealth>): String = map.entries.joinToString("\n") { (url, h) ->
            "$url\t${h.failures}\t${h.lastAttempt}\t${h.newestItem}"
        }

        fun decode(text: String): Map<String, FeedHealth> = text.lineSequence().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 4) return@mapNotNull null
            val h = FeedHealth(p[1].toIntOrNull() ?: 0, p[2].toLongOrNull() ?: 0L, p[3].toLongOrNull() ?: 0L)
            p[0] to h
        }.toMap()
    }
}

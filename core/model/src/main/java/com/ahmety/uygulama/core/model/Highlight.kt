package com.ahmety.uygulama.core.model

/**
 * İşaretleme rengi. Renkler kullanıcının kendi anlamlarını yüklediği
 * etiketler: mavi "bilmediğim kelime" demek ve kelime çalışma modülüne
 * bu renk aktarılıyor.
 */
enum class HighlightColor(val label: String) {
    YELLOW("Sarı"),
    BLUE("Mavi"),
    GREEN("Yeşil"),
    RED("Kırmızı"),
}

/**
 * Bir maddenin kalemi: tek kelime mavi, boşluk içeren her şey kırmızı.
 *
 * Kart ikisine başka türlü davranıyor — kelimeye sözlük maddesi, ifadeye
 * bağlam, sade İngilizce, çeviri ve içindeki kalıplar. Kural tek yerde
 * duruyor çünkü aynı ayrım üç ayrı kapıdan giriyor: yüklenen liste, başka
 * uygulamadan paylaşılan metin ve kitapta elle işaretleme.
 */
fun penFor(text: String): HighlightColor =
    if (text.trim().any { it.isWhitespace() }) HighlightColor.RED else HighlightColor.BLUE

/**
 * İşaretlemenin nereden geldiğini ve rengini kaydın serbest metin alanında
 * (`Entry.source`) taşıyoruz; böylece veritabanı şeması değişmiyor.
 *
 * Biçim: `book:12;color=BLUE` veya `article:34;color=YELLOW`
 */
/** Sayfada bir dikdörtgen (oran olarak). */
data class PdfRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
    val area: Float get() = (right - left) * (bottom - top)
}

/**
 * Bir PDF işaretinin sayfası ve sayfadaki yeri (oran olarak).
 *
 * [lines]: her satır için ayrı dikdörtgen. Eskiden tek bir çerçeve vardı;
 * iki satırlık seçimde çerçeve ilk satırın başından başlıyor, seçilmeyen
 * kelimeleri de boyuyor ve onlara dokununca bu işaret açılıyordu.
 */
data class PdfSpot(
    val page: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val lines: List<PdfRect> = listOf(PdfRect(left, top, right, bottom)),
    /** İşaretin kendi rengi; null ise kaydın rengi. */
    val color: HighlightColor? = null,
    /**
     * Metin görünümünde aynı sayfadaki bir metin yeri kaldırılınca işaret
     * metin görünümünde artık metne göre boyanmıyor (sayfa görünümünde
     * duruyor). Yoksa kaldırılan kelime ve sayfadaki öteki geçişler boyalı
     * kalıyordu.
     */
    val textHidden: Boolean = false,
    /**
     * Sayfa görünümünde işaretlenen kelimenin metin görünümündeki yeri
     * (biliniyorsa; [HighlightRef.placeBody] biçiminde). Aynı yer kaydın
     * yerlerinde de duruyor: metin görünümünde o geçiş boyanıyor, oradan
     * kaldırılınca sayfa işareti de gidiyor.
     */
    val link: String? = null,
) {
    fun contains(x: Float, y: Float): Boolean = lines.any { it.contains(x, y) }
    val area: Float get() = lines.sumOf { it.area.toDouble() }.toFloat()
}

object HighlightRef {

    const val KIND_BOOK = "book"
    const val KIND_ARTICLE = "article"

    /** Başka bir uygulamada seçilip buraya gönderilen metin. */
    const val KIND_SELECTION = "selection"

    /** Film altyazısından çıkarılan kelime. */
    const val KIND_SUBTITLE = "subtitle"

    /** Dışarıdan yüklenen bir listeden gelen kelime ya da ifade. */
    const val KIND_LIST = "list"

    /** Uygulamanın içinde elle yazılan kelime ya da ifade. */
    const val KIND_MANUAL = "manual"

    /**
     * Filmler de kitaplarla aynı kayıt türünü kullanıyor (kelimeyi kaynağına
     * göre süzebilmek için); kitaplıkta görünmesinler diye kaydın serbest
     * metin alanına bu işaret konuyor.
     */
    const val SUBTITLE_SOURCE_MARKER = "film"

    /**
     * Bu kayıt bir film mi — `Entry.source` alanına bakarak.
     *
     * Eski kayıtlarda yalnız "film" yazıyor, yenilerde metnin yolu da
     * ekli ("film:/…/film_1.json").
     */
    fun isFilmDocument(source: String?): Boolean {
        val value = source ?: return false
        return value == SUBTITLE_SOURCE_MARKER ||
            value.startsWith("$SUBTITLE_SOURCE_MARKER:")
    }

    /**
     * Yüklenen kelime listesinin kaydında duran işaret.
     *
     * Listeler de kitaplarla aynı kayıt türünü kullanıyor (kelimeyi kaynağına
     * göre süzebilmek için) ama okunacak bir metinleri yok; kitaplıkta
     * görünmesinler diye ayırt ediliyorlar.
     */
    const val WORDLIST_SOURCE_MARKER = "liste"

    /**
     * PDF kaydının işareti: `pdf:/…/kitap_1.pdf`.
     *
     * PDF de kitaplıkta duruyor ama okuyucusu ayrı — metni yok, sayfaları
     * resim olarak çiziliyor. Kayıt türünü değiştirmek yerine kaynağın
     * önüne işaret koyuyoruz; film için de aynı yol izlenmişti.
     */
    const val PDF_SOURCE_MARKER = "pdf"

    fun isPdfDocument(source: String?): Boolean =
        source?.startsWith("$PDF_SOURCE_MARKER:") == true

    fun isListDocument(source: String?): Boolean = source == WORDLIST_SOURCE_MARKER

    fun encode(kind: String, sourceId: Long, color: HighlightColor): String =
        "$kind:$sourceId;color=${color.name}"

    fun kind(source: String?): String? =
        source?.substringBefore(':')?.takeIf { it.isNotBlank() }

    fun sourceId(source: String?): Long? =
        source?.substringAfter(':', "")?.substringBefore(';')?.toLongOrNull()

    /** Yalnız kaydın numarasını değiştirir; renk ve yerler aynen kalıyor. */
    fun withSourceId(source: String, id: Long): String {
        if (sourceId(source) == null) return source
        val rest = source.substringAfter(':')
        val tail = rest.indexOf(';').let { if (it < 0) "" else rest.substring(it) }
        return source.substringBefore(':') + ":" + id + tail
    }

    fun color(source: String?): HighlightColor? {
        // Renkten sonra başka alanlar gelebiliyor (PDF'te sayfa ve
        // dikdörtgen); noktalı virgülde kesmezsek renk okunmuyor.
        val raw = source?.substringAfter("color=", "")
            ?.substringBefore(';')
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return runCatching { HighlightColor.valueOf(raw) }.getOrNull()
    }

    /**
     * PDF işaretinin yeri: hangi sayfa ve sayfanın neresi.
     *
     * Kayıt biçimi değişmiyor, kaynağın sonuna bir alan daha ekleniyor:
     * `book:12;color=BLUE;yer=17:0.11,0.32,0.28,0.35`. Dikdörtgen sayfanın
     * oranı olarak duruyor — yakınlaştırma ve kırpma değişince işaret
     * yerinden oynamasın diye.
     */
    fun encodeSpot(
        source: String,
        page: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): String = "$source;$SPOT_KEY=$page:$left,$top,$right,$bottom"

    /** Satır satır dikdörtgenler: `yer=17:l,t,r,b|l,t,r,b`. */
    fun encodeSpot(source: String, page: Int, lines: List<PdfRect>): String =
        "$source;$SPOT_KEY=$page:" + lines.joinToString("|") { "${it.left},${it.top},${it.right},${it.bottom}" }

    /** İlk sayfa işareti; işaret PDF'ten değilse null. */
    fun spot(source: String?): PdfSpot? = spots(source).firstOrNull()

    /**
     * Kaydın bütün sayfa işaretleri (`yer=` alanları).
     *
     * Kayıt metin başına bir tane ama aynı kelime PDF'in birkaç sayfasında
     * sayfa görünümünde işaretlenebiliyor; eskiden tek `yer=` vardı ve ikinci
     * sayfadaki işaret birincisini sessizce siliyordu. Biçim:
     * `yer=<sayfa>:<l,t,r,b|…>[@RENK][~<metin yeri>][!]` (`!` metin
     * görünümünde gizli, [PdfSpot.textHidden]).
     */
    fun spots(source: String?): List<PdfSpot> =
        source?.split(';')
            ?.filter { it.startsWith("$SPOT_KEY=") }
            ?.mapNotNull { parseSpot(it.removePrefix("$SPOT_KEY=")) }
            .orEmpty()

    private fun parseSpot(field: String): PdfSpot? {
        var raw = field.takeIf { it.isNotBlank() } ?: return null
        val hidden = raw.endsWith('!')
        if (hidden) raw = raw.dropLast(1)
        val link = raw.substringAfter('~', "").takeIf { it.isNotEmpty() }
        raw = raw.substringBefore('~')
        val color = raw.substringAfter('@', "").takeIf { it.isNotEmpty() }
            ?.let { runCatching { HighlightColor.valueOf(it) }.getOrNull() }
        raw = raw.substringBefore('@')
        val page = raw.substringBefore(':').toIntOrNull() ?: return null
        // Eski kayıtlarda tek dikdörtgen var; yenilerde "|" ile satırlar.
        val lines = raw.substringAfter(':').split('|').map { rect ->
            val parts = rect.split(',')
            if (parts.size != 4) return null
            val n = parts.map { it.toFloatOrNull() ?: return null }
            PdfRect(n[0], n[1], n[2], n[3])
        }
        if (lines.isEmpty()) return null
        return PdfSpot(
            page,
            lines.minOf { it.left },
            lines.minOf { it.top },
            lines.maxOf { it.right },
            lines.maxOf { it.bottom },
            lines,
            color,
            hidden,
            link,
        )
    }

    private fun spotField(spot: PdfSpot): String = buildString {
        append(SPOT_KEY).append('=').append(spot.page).append(':')
        append(spot.lines.joinToString("|") { "${it.left},${it.top},${it.right},${it.bottom}" })
        spot.color?.let { append('@').append(it.name) }
        spot.link?.let { append('~').append(placeBody(it)) }
        if (spot.textHidden) append('!')
    }

    /** [source]'un sayfa işaretlerini [spots] yapar (boşsa alan kalmaz). */
    fun withSpots(source: String, spots: List<PdfSpot>): String {
        val rest = source.split(';').filterNot { it.startsWith("$SPOT_KEY=") }.joinToString(";")
        return (listOf(rest) + spots.map(::spotField)).joinToString(";")
    }

    /** Sayfa işaretinin görünen rengi: kendi rengi, yoksa kaydın rengi. */
    fun spotColor(source: String?, spot: PdfSpot): HighlightColor? = spot.color ?: color(source)

    /**
     * Metin görünümünde metne göre boyanan sayfa işaretleri: sayfa → renk.
     * Metin yeri bilinen ([PdfSpot.link]) işaret o yerle boyanıyor, gizlenmiş
     * olan hiç boyanmıyor; ikisi de burada yok.
     */
    fun textSpotPages(source: String?): Map<Int, HighlightColor> {
        val out = LinkedHashMap<Int, HighlightColor>()
        spots(source).filter { it.link == null && !it.textHidden }.forEach { spot ->
            spotColor(source, spot)?.let { out.putIfAbsent(spot.page, it) }
        }
        return out
    }

    /**
     * Sayfa görünümünde işaretleme sonrası kaynak: [base] yeni rengi ve
     * türünü taşıyor (`book:12;color=BLUE`), [existing] var olan kayıt.
     *
     * Var olan yerler ve öteki sayfa işaretleri görünen renkleriyle kalıyor;
     * eskiden yeni işaret kaynağı baştan yazıyor, başka sayfadaki sayfa
     * işareti sessizce düşüyordu. Aynı işarete yeniden basmak (aynı sayfa,
     * örtüşen dikdörtgen ya da aynı metin yeri) onu yeniliyor, ikinci bir
     * işaret açmıyor. [link] kelimenin metin görünümündeki yeri (biliniyorsa).
     */
    fun sourceAfterMarkingSpot(
        existing: String?,
        base: String,
        page: Int,
        lines: List<PdfRect>,
        link: String? = null,
    ): String {
        val color = color(base) ?: return base
        val linkBody = link?.let(::placeBody)
        val fresh = PdfSpot(
            page,
            lines.minOf { it.left },
            lines.minOf { it.top },
            lines.maxOf { it.right },
            lines.maxOf { it.bottom },
            lines,
            link = linkBody,
        )
        val old = existing?.takeIf { color(it) != null }
        if (old == null) {
            val s = withSpots(base, listOf(fresh))
            return if (linkBody == null) s else withPlaces(s, listOf(linkBody))
        }
        val replaced = spots(old).filter { sameSpot(it, fresh) }
        val recolored = recolored(old, color)
        val kept = spots(recolored).filterNot { sameSpot(it, fresh) }
        // Yenilenen işaretin metin yeri artık başka yerdeyse eskisi gidiyor.
        val staleLinks = replaced.mapNotNull { it.link }.filter { it != linkBody }.toSet()
        val placesLeft = places(recolored).filterNot { placeBody(it) in staleLinks || placeBody(it) == linkBody }
        val newPlaces = if (linkBody == null) placesLeft else placesLeft + linkBody
        val marked = withSpots(withPlaces(recolored, newPlaces), kept + fresh)
        // Kaydın rengi görünen renklerden seçiliyor: başka sayfada mavi işaret
        // dururken buraya sarı koymak kelimeyi çalışmadan düşürüyordu.
        val target = entryColorFor(visibleColors(marked), color, color(old)) ?: color
        return if (target == color) marked else recolored(marked, target)
    }

    /** Aynı sayfa işareti mi: aynı metin yeri ya da aynı sayfada örtüşen satırlar. */
    private fun sameSpot(a: PdfSpot, b: PdfSpot): Boolean {
        if (a.page != b.page) return false
        if (a.link != null && a.link == b.link) return true
        return a.lines.any { x -> b.lines.any { y -> overlapsMostly(x, y) } }
    }

    private fun overlapsMostly(a: PdfRect, b: PdfRect): Boolean {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (w <= 0f || h <= 0f) return false
        val smaller = minOf(a.area, b.area)
        return smaller <= 0f || w * h >= smaller / 2
    }

    private const val SPOT_KEY = "yer"

    /**
     * Kitapta ve makalede işaretin kayıtlı yerleri: `;konum=0:3.12-3.20|2:5.0-6.14`.
     *
     * Kayıt metne göre tutuluyordu ve aynı kelime paragrafın her yerinde
     * boyanıyordu; seçilen ikinci "bir" bütün "bir"leri boyuyordu. Yerin
     * biçimini okuyucu belirliyor (designsystem `encodePlace`); burada yalnız
     * ham metin olarak saklanıyor. Kaynağın geri kalanı değişmiyor, eski
     * kayıtlarda alan yok ve onlar eskisi gibi her yerde boyanıyor.
     */
    fun places(source: String?): List<String> =
        source?.substringAfter("$PLACE_KEY=", "")
            ?.substringBefore(';')
            ?.split('|')
            ?.filter { it.isNotBlank() }
            .orEmpty()

    /** [source]'un yerlerini [places] yapar (boşsa alanı kaldırır). */
    fun withPlaces(source: String, places: List<String>): String {
        val rest = source.split(';').filterNot { it.startsWith("$PLACE_KEY=") }.joinToString(";")
        val clean = places.filter { it.isNotBlank() && '|' !in it && ';' !in it }
            .distinctBy(::placeBody)
        return if (clean.isEmpty()) rest else "$rest;$PLACE_KEY=" + clean.joinToString("|")
    }

    /**
     * İşareti [place] yerinden kaldırınca kaynağın ne olacağı: null ise kayıt
     * silinir, [source]'un aynısıysa hiçbir şey yapılmaz, başkaysa yeni kaynak.
     *
     * Aynı kelimenin işaretsiz bir geçişinde "kaldır"a basılınca kayıt
     * bütünüyle siliniyor, başka yerdeki gerçek işaret gidiyordu. Artık
     * kayıtlı yerlerde olmayan bir yer hiçbir şeyi silmiyor. Sayfa
     * görünümünde konmuş PDF işareti (sayfası var) metin görünümünde kendi
     * sayfasında metne göre boyanıyor; o sayfada metin yeri yoksa oraya
     * dokunup kaldırmak yalnız sayfa işaretini kaldırıyor, öteki sayfalardaki
     * metin yerleri kalıyor (eskiden boyalı görünüp kaldırılamıyordu). Yer
     * verilmeden (listeden) kaldırmak kaydı siler.
     */
    fun sourceAfterRemoving(source: String?, place: String?): String? {
        if (place == null || source == null) return null
        val body = placeBody(place)
        val known = places(source)
        val bodies = known.map(::placeBody)
        val spots = spots(source)
        if (body in bodies) {
            val rest = known.filterIndexed { i, _ -> bodies[i] != body }
            val page = placePage(body)
            // Bu yerin kendisi olan sayfa işareti (metin yeri biliniyor) onunla
            // gidiyor. Aynı sayfadaki öteki sayfa işaretleri başka bir geçişte
            // olabilir: kalıyorlar, ama o sayfada metin yeri kalmadıysa metin
            // görünümünde metne göre boyanmıyorlar (kaldırılan kelime boyalı
            // kalmasın). Eskiden kayıt ya da sayfa işareti bütünüyle siliniyor,
            // sayfa görünümündeki başka bir kelimenin işareti ve kartı gidiyordu.
            var kept = spots.filterNot { it.link != null && placeBody(it.link) == body }
            if (rest.none { placePage(it) == page }) {
                kept = kept.map { if (it.page == page && it.link == null) it.copy(textHidden = true) else it }
            }
            if (rest.isEmpty() && kept.isEmpty()) return null
            return normalized(withSpots(withPlaces(source, rest), kept))
        }
        if (spots.isEmpty()) return if (known.isEmpty()) null else source
        if (!spotShownAt(source, body)) return source
        // Metin görünümünde metne göre boyanan sayfa işaretine dokunup
        // kaldırmak: o sayfadaki o işaret(ler) gidiyor, başka sayfadakiler ve
        // metin yerleri kalıyor.
        val page = placePage(body)
        val kept = spots.filterNot { it.page == page && it.link == null && !it.textHidden }
        if (known.isEmpty() && kept.isEmpty()) return null
        return normalized(withSpots(source, kept))
    }

    /**
     * Bütün sayfa işaretlerini (ve metin yeri onlara bağlı olanları) kaldırır:
     * metin görünümünde konmuş yerler varsa kayıt onlarla kalıyor, yoksa
     * kayıt silinir (null).
     */
    fun sourceAfterRemovingSpot(source: String?): String? {
        if (source == null) return null
        return withoutSpots(source, spots(source))
    }

    /**
     * Sayfa görünümünde dokunulan işareti ([page] sayfasında, [lines]
     * satırlarıyla örtüşen) kaldırır; başka sayfalardaki işaretler ve metin
     * yerleri kalıyor. Eşleşen işaret yoksa kaynak aynen döner.
     */
    fun sourceAfterRemovingSpot(source: String?, page: Int, lines: List<PdfRect>): String? {
        if (source == null) return null
        if (lines.isEmpty()) return source
        val probe = PdfSpot(page, 0f, 0f, 0f, 0f, lines)
        val gone = spots(source).filter { sameSpot(it, probe) }
        if (gone.isEmpty()) return source
        return withoutSpots(source, gone)
    }

    /**
     * [colors] renklerinde görünen yerleri ve sayfa işaretlerini kaldırır;
     * geri kalan (başka renkteki) işaretlerle kayıt sürüyor, hiçbir şey
     * kalmazsa null (kayıt silinir). Bir yerle ona bağlı sayfa işareti
     * birlikte gidiyor.
     *
     * Kelime kartını silmek ya da düzeltmek yalnız çalışılan renklere
     * dokunmalı: kayıt artık birkaç renkte yer taşıyabiliyor ve kaydın
     * bütünü silinince aynı metnin sarı/yeşil işaretleri de gidiyordu.
     * Yeri ve sayfa işareti olmayan eski kayıt tek renk: o renk
     * [colors]'taysa kayıt silinir.
     */
    fun sourceWithoutColors(source: String?, colors: Set<HighlightColor>): String? {
        if (source == null) return null
        val entry = color(source)
        val known = places(source)
        val spots = spots(source)
        if (known.isEmpty() && spots.isEmpty()) return if (entry in colors) null else source
        val goneBodies = known.filter { (placeColor(it) ?: entry) in colors }.map(::placeBody).toSet()
        val goneSpots = spots.filter { (it.color ?: entry) in colors || (it.link != null && placeBody(it.link) in goneBodies) }
        val goneLinks = goneSpots.mapNotNull { it.link?.let(::placeBody) }.toSet()
        val placesLeft = known.filterNot { placeBody(it) in goneBodies || placeBody(it) in goneLinks }
        if (placesLeft.isEmpty() && spots.none { it !in goneSpots }) return null
        if (goneBodies.isEmpty() && goneSpots.isEmpty() && goneLinks.isEmpty()) return source
        // Metin yeri kalmayan sayfada metne göre boyanmayan sayfa işareti öyle
        // kalıyor ([sourceAfterRemoving] gibi): yoksa silinen mavi geçiş metin
        // görünümünde bu kez sarı boyanırdı.
        val emptied = (known - placesLeft.toSet()).mapNotNull(::placePage).toSet()
            .filter { page -> placesLeft.none { placePage(it) == page } }
            .toSet()
        val spotsLeft = spots.filterNot { it in goneSpots }
            .map { if (it.page in emptied && it.link == null) it.copy(textHidden = true) else it }
        return normalized(withSpots(withPlaces(source, placesLeft), spotsLeft))
    }

    private fun withoutSpots(source: String, gone: List<PdfSpot>): String? {
        val links = gone.mapNotNull { it.link }.toSet()
        val kept = spots(source).filterNot { it in gone }
        val placesLeft = places(source).filterNot { placeBody(it) in links }
        if (placesLeft.isEmpty() && kept.isEmpty()) return null
        return normalized(withSpots(withPlaces(source, placesLeft), kept))
    }

    /**
     * Sayfa işareti metin görünümünde [place]'in sayfasında metne göre
     * görünüyor mu: o sayfada metin yeri bilinmeyen, gizlenmemiş bir sayfa
     * işareti var ve o sayfada metin yeri yok (metin yeri varsa o sayfada
     * yalnız metin yerleri boyanıyor).
     */
    fun spotShownAt(source: String?, place: String): Boolean {
        val page = placePage(place) ?: return false
        return page in textSpotPages(source) && places(source).none { placePage(it) == page }
    }

    private fun placePage(place: String): Int? = placeBody(place).substringBefore(':', "").toIntOrNull()

    // --- Yer başına renk ---

    /**
     * Yerin kendi rengi: `0:3.12-3.20@BLUE`.
     *
     * Kayıt metin başına bir tane (kelime kartı da bir tane) ama aynı metin
     * iki yerde iki ayrı renkle işaretlenebilmeli; eskiden renk metne bağlıydı
     * ve ikinci yeri başka renge boyamak ilkini de boyuyordu. Kaydın rengiyle
     * aynı olan yer eki taşımıyor; eksiz (eski) yerler kaydın rengini alıyor.
     */
    private const val PLACE_COLOR_MARK = '@'

    /** Yerin renk eki atılmış hâli (karşılaştırma ve konum için). */
    fun placeBody(place: String): String = place.substringBefore(PLACE_COLOR_MARK)

    /** Yerin kendi rengi; eki yoksa null (kaydın rengi geçerli). */
    fun placeColor(place: String): HighlightColor? =
        place.substringAfter(PLACE_COLOR_MARK, "").takeIf { it.isNotEmpty() }
            ?.let { raw -> runCatching { HighlightColor.valueOf(raw) }.getOrNull() }

    /** Kaydın [place] yerindeki rengi; yer kayıtta yoksa null. */
    fun colorAt(source: String?, place: String): HighlightColor? {
        val body = placeBody(place)
        val raw = places(source).firstOrNull { placeBody(it) == body } ?: return null
        return placeColor(raw) ?: color(source)
    }

    private fun tagged(body: String, color: HighlightColor?, entry: HighlightColor?): String =
        if (color == null || color == entry) body else "$body$PLACE_COLOR_MARK${color.name}"

    private fun withColor(source: String, color: HighlightColor): String =
        if (source.split(';').any { it.startsWith("color=") }) {
            source.split(';').joinToString(";") { if (it.startsWith("color=")) "color=${color.name}" else it }
        } else {
            "$source;color=${color.name}"
        }

    /**
     * Kaydın rengini [color] yapar; yerlerin gördüğü renk değişmiyor (eksiz
     * yerler eski rengi ek olarak alıyor). Sayfa işareti kaydın rengini taşır.
     */
    fun recolored(source: String, color: HighlightColor): String {
        val old = color(source)
        val known = places(source).map { placeBody(it) to (placeColor(it) ?: old) }
        // Sayfa işaretleri de gördükleri renkte kalıyor (eksizler eski rengi ek olarak alıyor).
        val spots = spots(source).map { it.copy(color = (it.color ?: old).takeIf { c -> c != color }) }
        val placed = withPlaces(withColor(source, color), known.map { (b, c) -> tagged(b, c, color) })
        return if (spots.isEmpty()) placed else withSpots(placed, spots)
    }

    /**
     * Kalemi (mavi kelime / kırmızı ifade) [color] yapar; kelime kartının
     * "bu bir ifade / bu bir kelime" düğmesi.
     *
     * Yalnız kalemin değiştirdiği değişiyor: kaydın rengi ve mavi/kırmızı
     * görünen yerlerle sayfa işaretleri. Sarı/yeşil yerler, kayıtlı yerler ve
     * PDF sayfa işaretleri olduğu gibi kalıyor. Eskiden kaynak
     * `encode(tür, kimlik, renk)` ile baştan yazılıyordu: yerler düşüyor,
     * kitaptaki işaret kelimenin her geçişine yayılıyordu.
     */
    fun withPen(source: String, color: HighlightColor): String {
        val old = color(source)
        fun pen(c: HighlightColor?) = if (c in STUDIED_COLORS) color else c
        val known = places(source).map { placeBody(it) to pen(placeColor(it) ?: old) }
        val spots = spots(source).map { it.copy(color = pen(it.color ?: old).takeIf { c -> c != color }) }
        val placed = withPlaces(withColor(source, color), known.map { (b, c) -> tagged(b, c, color) })
        return if (spots.isEmpty()) placed else withSpots(placed, spots)
    }

    /**
     * Kelime çalışmasına giden renkler (mavi "bilmediğim kelime", kırmızı
     * ifade); kelime çalışması kaydın rengine bakıyor.
     */
    val STUDIED_COLORS = setOf(HighlightColor.BLUE, HighlightColor.RED)

    /**
     * Yerleri [visible] renklerde görünen kaydın rengi: [preferred] (son seçilen
     * ya da şimdiki renk) görünüyorsa o; ama görünen bir mavi/kırmızı yer
     * varken kayıt çalışılmayan bir renge geçmiyor. Eskiden kayıt son seçilen
     * rengi alıyordu: mavi işaretli kelimenin başka yeri sarıya boyanınca
     * kelime, mavi işaret ekranda dururken kelime çalışmasından düşüyordu;
     * bir yer kaldırılınca da kayıt hiçbir yerde görünmeyen bir renkte
     * kalabiliyordu.
     */
    private fun entryColorFor(
        visible: List<HighlightColor>,
        preferred: HighlightColor?,
        current: HighlightColor? = null,
    ): HighlightColor? {
        if (visible.isEmpty()) return preferred
        val studied = visible.filter { it in STUDIED_COLORS }
        fun fits(c: HighlightColor?) = c in visible && (c in STUDIED_COLORS || studied.isEmpty())
        if (fits(preferred)) return preferred
        // Son seçilen uymuyorsa kaydın şimdiki rengi uyuyorsa kalıyor: mavi
        // kayıtta sarı bir yer eklemek kaydı görünen kırmızı yere çevirip
        // kelimeyi ifade kartına dönüştürüyordu.
        if (fits(current)) return current
        return studied.lastOrNull() ?: visible.last()
    }

    /**
     * Sayfa işareti yoksa kaydın rengi görünen renklerden biri olur
     * ([entryColorFor]); hepsi tek renkteyse ekler düşer: kelime kartının
     * rengi görünen renkle aynı kalsın.
     */
    private fun normalized(source: String): String {
        val entry = color(source)
        val target = entryColorFor(visibleColors(source), entry) ?: return source
        if (target == entry) return source
        return recolored(source, target)
    }

    /**
     * Kaydın göründüğü renkler: yerler ve sayfa işaretleri (metin görünümünde
     * gizli olan da sayfa görünümünde duruyor). Sayfa işaretleri de sayılıyor:
     * bir kayıt artık birkaç sayfada ayrı renkli işaret taşıyabiliyor ve kelime
     * kartı en son konan işaretin rengini alırsa ekrandaki maviyle çelişiyordu.
     */
    private fun visibleColors(source: String): List<HighlightColor> {
        val entry = color(source)
        return (places(source).mapNotNull { placeColor(it) ?: entry } +
            spots(source).mapNotNull { it.color ?: entry }).distinct()
    }

    /**
     * Var olan kayıtta [place] yerini [color] ile işaretler; yeni kaynağı verir.
     *
     * - Yer zaten kayıtlıysa yalnız onun rengi değişiyor; başka yerler aynı.
     * - Yeni yer kendi rengiyle ekleniyor: aynı metnin ikinci geçişini başka
     *   renge boyamak ilkini değiştirmiyor.
     * - Yeri olmayan eski kayıt her yerde boyandığı için yer eklenmiyor,
     *   rengi değişiyor (eski davranış).
     * - Sayfa görünümü işaretinin metin görünümünde göründüğü sayfadaki bir
     *   yer o işaretin kendisi: rengi sayfa işaretiyle birlikte değişiyor.
     * - [place] yoksa (listeden) bütün yerler bu renge geçiyor.
     */
    fun sourceAfterMarking(source: String, place: String?, color: HighlightColor): String {
        val spots = spots(source)
        val spot = spots.firstOrNull()
        val known = places(source)
        if (place == null || (known.isEmpty() && spot == null)) {
            val all = withPlaces(withColor(source, color), known.map(::placeBody))
            return if (spots.isEmpty()) all else withSpots(all, spots.map { it.copy(color = null) })
        }
        val body = placeBody(place)
        val entry = color(source)
        if (known.none { placeBody(it) == body } && spotShownAt(source, body)) {
            // Metin görünümünde metne göre boyanan sayfa işareti: yalnız o
            // sayfadakinin rengi değişiyor, öteki sayfalardakiler kalıyor.
            val page = placePage(body)
            val r = recolored(source, color)
            val repainted = withSpots(r, spots(r).map { if (it.page == page && it.link == null && !it.textHidden) it.copy(color = null) else it })
            val target = entryColorFor(visibleColors(repainted), color, entry) ?: color
            return if (target == color) repainted else recolored(repainted, target)
        }
        val effective = known.map { placeBody(it) to (placeColor(it) ?: entry) }.toMutableList()
        val at = effective.indexOfFirst { it.first == body }
        if (at >= 0) effective[at] = body to color else effective += body to color
        // Metin yeri bilinen sayfa işareti bu yerin kendisi: rengi onunla
        // değişiyor; öteki sayfa işaretleri gördükleri renkte kalıyor.
        val spotColors = spots.map { if (it.link == body) color else (it.color ?: entry) }
        // Kayıt, yerler ve sayfa işaretleri dahil görünen renklerden birini
        // alıyor, önce son seçileni ([entryColorFor]). Eskiden sayfa işareti
        // olan kayıt eski rengini koruyordu: tek mavi işaret metinde sarıya
        // boyanınca kelime hiçbir yerde mavi görünmeden çalışmada kalıyordu.
        val visible = (effective.mapNotNull { it.second } + spotColors.filterNotNull()).distinct()
        val newEntry = entryColorFor(visible, color, entry) ?: color
        val placed = withPlaces(withColor(source, newEntry), effective.map { (b, c) -> tagged(b, c, newEntry) })
        val rebuilt = if (spots.isEmpty()) placed else withSpots(
            placed,
            spots.mapIndexed { i, s -> s.copy(color = spotColors[i]?.takeIf { c -> c != newEntry }) },
        )
        return normalized(rebuilt)
    }

    private const val PLACE_KEY = "konum"
}

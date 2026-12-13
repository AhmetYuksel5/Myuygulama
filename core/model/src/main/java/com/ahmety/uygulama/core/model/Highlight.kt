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

    /** Sayfa numarası ve dikdörtgen; işaret PDF'ten değilse null. */
    fun spot(source: String?): PdfSpot? {
        val raw = source?.substringAfter("$SPOT_KEY=", "")
            ?.substringBefore(';')
            ?.takeIf { it.isNotBlank() }
            ?: return null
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
        )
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
        if (body in bodies) {
            val rest = known.filterIndexed { i, _ -> bodies[i] != body }
            val left = withPlaces(source, rest)
            // O sayfadaki son metin yeri gidince sayfa işareti metin
            // görünümünde metne göre boyanmaya başlıyordu: kaldırılan kelime
            // boyalı kalıyor, sayfadaki öteki geçişleri de boyanıyordu. Metin
            // görünümünde o sayfada görünen işaret artık hiç kalmamalı; sayfa
            // işareti de onunla gidiyor.
            if (spotShownAt(left, body)) return sourceAfterRemovingSpot(left)
            if (rest.isEmpty() && spot(source) == null) return null
            return normalized(left)
        }
        val spotPage = spot(source)?.page
        if (spotPage == null) return if (known.isEmpty()) null else source
        if (!spotShownAt(source, body)) return source
        return sourceAfterRemovingSpot(source)
    }

    /**
     * Sayfa görünümündeki işareti kaldırır: metin görünümünde konmuş yerler
     * varsa kayıt onlarla kalıyor (eskiden kayıt bütünüyle siliniyor, başka
     * sayfadaki metin işaretleri de gidiyordu), yoksa kayıt silinir (null).
     */
    fun sourceAfterRemovingSpot(source: String?): String? {
        if (source == null) return null
        if (places(source).isEmpty()) return null
        val rest = source.split(';').filterNot { it.startsWith("$SPOT_KEY=") }.joinToString(";")
        return normalized(rest)
    }

    /**
     * Sayfa işareti metin görünümünde [place]'in sayfasında görünüyor mu:
     * sayfası aynıysa ve o sayfada metin yeri yoksa (metin yeri varsa o
     * sayfada yalnız metin yerleri boyanıyor).
     */
    fun spotShownAt(source: String?, place: String): Boolean {
        val spotPage = spot(source)?.page ?: return false
        val page = placePage(place) ?: return false
        return page == spotPage && places(source).none { placePage(it) == spotPage }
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
        return withPlaces(withColor(source, color), known.map { (b, c) -> tagged(b, c, color) })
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
        if (spot(source) != null) return source
        val entry = color(source)
        val effective = places(source).mapNotNull { placeColor(it) ?: entry }
        val target = entryColorFor(effective.distinct(), entry) ?: return source
        val tagged = places(source).any { placeColor(it) != null }
        if (target == entry && (effective.distinct().size > 1 || !tagged)) return source
        return recolored(source, target)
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
        val spot = spot(source)
        val known = places(source)
        if (place == null || (known.isEmpty() && spot == null)) {
            return withPlaces(withColor(source, color), known.map(::placeBody))
        }
        val body = placeBody(place)
        if (known.none { placeBody(it) == body } && spotShownAt(source, body)) {
            return recolored(source, color)
        }
        val entry = color(source)
        val effective = known.map { placeBody(it) to (placeColor(it) ?: entry) }.toMutableList()
        val at = effective.indexOfFirst { it.first == body }
        if (at >= 0) effective[at] = body to color else effective += body to color
        // Sayfa işareti kaydın rengini taşıyor, o değişmesin; yoksa kayıt
        // görünen renklerden birini alıyor, önce son seçileni ([entryColorFor]).
        val newEntry = if (spot != null) entry ?: color else entryColorFor(effective.mapNotNull { it.second }.distinct(), color, entry) ?: color
        val rebuilt = withPlaces(withColor(source, newEntry), effective.map { (b, c) -> tagged(b, c, newEntry) })
        return normalized(rebuilt)
    }

    private const val PLACE_KEY = "konum"
}

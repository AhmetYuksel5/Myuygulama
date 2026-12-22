package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import java.util.Locale
import kotlin.math.abs

/**
 * Başlatıcının Android'e bağlı olmayan hesapları: kayıt biçimi, hareket
 * ayrımı, arama eşleştirmesi ve yerleşim. Hepsi bilgisayarda sınanıyor;
 * cihazda deneme imkânımız az, hata burada yakalansın.
 */

/** Bir simgeye atanabilen hareketler. Sıra düzenleyicideki sırayla aynı. */
enum class IconGesture(val key: String, val label: String) {
    TAP("t", "Dokun"),
    DOUBLE("d", "Çift dokun"),
    UP("u", "Yukarı kaydır"),
    DOWN("n", "Aşağı kaydır"),
    LEFT("l", "Sola kaydır"),
    RIGHT("r", "Sağa kaydır"),
    ;

    companion object {
        fun of(key: String): IconGesture? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Harekete bağlanan iş. Kayıtta "tür:argüman" biçiminde duruyor; yeni bir
 * tür eklenince eski kayıtlar bozulmasın diye tanınmayan tür [None] oluyor.
 */
sealed interface IconAction {
    fun encode(): String

    data object None : IconAction {
        override fun encode() = "none"
    }

    data class App(val pkg: String) : IconAction {
        override fun encode() = "app:$pkg"
    }

    data class Call(val number: String) : IconAction {
        override fun encode() = "call:$number"
    }

    data class WhatsApp(val number: String) : IconAction {
        override fun encode() = "wa:$number"
    }

    data class Web(val url: String) : IconAction {
        override fun encode() = "web:$url"
    }

    companion object {
        fun decode(raw: String?): IconAction {
            if (raw.isNullOrBlank()) return None
            val sep = raw.indexOf(':')
            if (sep < 0) return None
            val arg = raw.substring(sep + 1)
            if (arg.isBlank()) return None
            return when (raw.substring(0, sep)) {
                "app" -> App(arg)
                "call" -> Call(arg)
                "wa" -> WhatsApp(arg)
                "web" -> Web(arg)
                else -> None
            }
        }
    }
}

/**
 * Ana sayfadaki bir simge. [spot] dp cinsinden sağ alt köşeye uzaklık
 * (kısayol panelindeki serbest yerleşimle aynı model); null ise ilk boş yer.
 * [actions] yalnız atanmış hareketleri tutar; dokunma atanmamışsa simgenin
 * kendi uygulaması açılır.
 *
 * [pkg] simgenin kimliği: uygulamada paket adı, kişi kısayolunda
 * [ContactShortcut.itemId] ("kisi:" önekli). Yerleşim, kaldırma ve hareket
 * düzenleme hep bu kimlikle çalıştığı için ayrı bir alan açılmadı.
 */
data class HomeItem(
    val pkg: String,
    val spot: FreePlacement.Spot? = null,
    val actions: Map<IconGesture, IconAction> = emptyMap(),
    val contact: ContactShortcut? = null,
    /** Kullanıcının verdiği ad; boşsa uygulamanın/kişinin kendi adı. Klasörde klasörün adı. */
    val name: String = "",
    /** Klasörün içindekiler (yalnız klasörde dolu); sırası klasördeki sıra. */
    val children: List<HomeItem> = emptyList(),
    /** Ana ekran sayfası (0 ilk sayfa). Klasörün içindekilerde anlamsız; klasörün sayfası geçerli. */
    val page: Int = 0,
) {
    /** Klasör kendi kimlik önekiyle ayrılıyor: ayrı bir tür açılsaydı bütün kayıt/yerleşim kodu ikiye bölünürdü. */
    val isFolder: Boolean get() = pkg.startsWith(HomeFolders.PREFIX)

    /** Uygulama simgesi mi (kişi ya da klasör değil): uygulama bilgisi/kaldırma yalnız bunda anlamlı. */
    /** Başka uygulamanın ana ekrana sabitlediği kısayol (WhatsApp grubu gibi). */
    val isShortcut: Boolean get() = pkg.startsWith(PinnedShortcuts.PREFIX)

    val isApp: Boolean get() = contact == null && !isFolder && !isShortcut

    /** Verilen ad varsa o; ad silinince (boş) simge yeniden kendi adına dönsün diye ayrı tutuluyor. */
    fun shownLabel(original: String): String = name.trim().ifBlank { original }

    /**
     * Klasörün tek dokunuşu hep klasörü açar (ekran ele alıyor), öbür hareketleri
     * simgedeki gibi atanabiliyor (kullanıcı 2026-12-14: "klasörlere de çift tıklama hakkı").
     */
    fun actionFor(gesture: IconGesture): IconAction = when {
        isFolder && gesture == IconGesture.TAP -> IconAction.None
        isFolder -> actions[gesture] ?: IconAction.None
        else -> actions[gesture] ?: if (gesture == IconGesture.TAP) defaultTap() else IconAction.None
    }

    private fun defaultTap(): IconAction = contact?.let { IconAction.WhatsApp(it.number) } ?: IconAction.App(pkg)

    /** Çift dokunma atanmamışsa tek dokunma beklemeden çalışmalı. */
    val hasDoubleTap: Boolean get() = actionFor(IconGesture.DOUBLE) != IconAction.None

    companion object {
        /** Kişi kısayolu: dokununca WhatsApp sohbeti, çift dokununca arama. */
        fun ofContact(contact: ContactShortcut): HomeItem = HomeItem(
            pkg = contact.itemId,
            actions = mapOf(
                IconGesture.TAP to IconAction.WhatsApp(contact.number),
                IconGesture.DOUBLE to IconAction.Call(contact.number),
            ),
            contact = contact,
        )
    }
}

/**
 * Kayıt biçimi: her simge bir satır, alanlar sekmeyle ayrık. org.json
 * kullanılmadı: Android'in sürümü bilgisayardaki testte çalışmıyor.
 * Satır: paket, sağ, alt (boşsa yer yok), sonra "hareket=iş" alanları.
 * Kişi kısayolunda bir de "k=kişi" alanı var; eski sürüm onu tanımadığı
 * hareket sayıp atlıyor.
 */
object HomeCodec {

    /**
     * Klasörün içindekiler klasör satırının hemen ardından kendi satırlarında,
     * "in=klasör" alanıyla: eski sürüm bu alanı tanımadığı hareket sayıp
     * atlıyor, öğeler ana sayfada görünüyor — kayıt hiçbir sürümde kaybolmuyor.
     */
    fun encode(items: List<HomeItem>): String = items.flatMap { item ->
        listOf(line(item, null)) + item.children.map { line(it, item.pkg) }
    }.joinToString("\n")

    private fun line(item: HomeItem, parent: String?): String = buildList {
        add(escape(item.pkg))
        add(item.spot?.right?.toString().orEmpty())
        add(item.spot?.bottom?.toString().orEmpty())
        item.actions.forEach { (g, a) -> if (keeps(g, a)) add(g.key + "=" + escape(a.encode())) }
        // Kişi alanı kendi kaçışını yapıyor (sekme/satır sonu dahil); ikinci kez kaçırılmıyor.
        item.contact?.let { add(CONTACT_KEY + "=" + it.encode()) }
        if (item.name.isNotBlank()) add(NAME_KEY + "=" + escape(item.name))
        if (parent != null) add(PARENT_KEY + "=" + escape(parent))
        // İlk sayfa yazılmıyor: tek sayfalı kayıt eski sürümle bire bir aynı kalsın.
        if (parent == null && item.page > 0) add(PAGE_KEY + "=" + item.page)
    }.joinToString("\t")

    fun decode(raw: String?): List<HomeItem> {
        if (raw.isNullOrBlank()) return emptyList()
        val rows = raw.split('\n').mapNotNull { line -> decodeLine(line) }
        // Klasörü bulunamayan öğe ana sayfaya düşüyor: bozuk kayıt veri silmesin.
        val folders = rows.filter { it.first.isFolder && it.second == null }.map { it.first.pkg }.toSet()
        val inside = LinkedHashMap<String, MutableList<HomeItem>>()
        val top = ArrayList<HomeItem>()
        rows.forEach { (item, parent) ->
            if (parent != null && parent in folders && !item.isFolder) {
                inside.getOrPut(parent) { mutableListOf() } += item.copy(spot = null)
            } else {
                top += item
            }
        }
        val seen = HashSet<String>()
        val built = top.map { item ->
            if (!item.isFolder) return@map item
            item.copy(children = inside[item.pkg].orEmpty().filter { seen.add(it.pkg) })
        }.filter { it.isFolder || seen.add(it.pkg) }
        return HomeFolders.normalize(built).distinctBy { it.pkg }
    }

    private fun decodeLine(line: String): Pair<HomeItem, String?>? {
        val parts = line.split('\t')
        val pkg = unescape(parts.getOrNull(0).orEmpty()).trim()
        if (pkg.isEmpty()) return null
        val right = parts.getOrNull(1)?.toIntOrNull()
        val bottom = parts.getOrNull(2)?.toIntOrNull()
        val spot = if (right != null && bottom != null) FreePlacement.Spot(right, bottom) else null
        val contact = if (!pkg.startsWith(ContactShortcut.PREFIX)) {
            null
        } else {
            parts.drop(3).firstOrNull { it.startsWith("$CONTACT_KEY=") }
                ?.let { ContactShortcut.decode(it.substring(CONTACT_KEY.length + 1)) }
        }
        // Paket adında ':' olmaz; önekli kimlik ileride eklenecek bir tür ya da
        // bozuk kişi kaydı demek. Çalıştırılamayacağı için sessizce düşüyor.
        // Sabitlenmiş kısayol da önekli ama tanınan bir tür.
        if (pkg.contains(':') && contact == null && !pkg.startsWith(HomeFolders.PREFIX) && PinnedShortcuts.parse(pkg) == null) return null
        val actions = parts.drop(3).mapNotNull { field ->
            val eq = field.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            if (field.substring(0, eq) in setOf(CONTACT_KEY, NAME_KEY, PARENT_KEY, PAGE_KEY)) return@mapNotNull null
            val gesture = IconGesture.of(field.substring(0, eq)) ?: return@mapNotNull null
            val text = unescape(field.substring(eq + 1))
            val action = IconAction.decode(text)
            // Tanınmayan tür dokunmayı kapatmasın; yalnız açık "none" kapatır.
            if (action == IconAction.None && text != IconAction.None.encode()) null
            else if (keeps(gesture, action)) gesture to action else null
        }.toMap()
        fun field(key: String) = parts.drop(3).firstOrNull { it.startsWith("$key=") }?.let { unescape(it.substring(key.length + 1)) }
        // Okunamayan sayfa numarası öğeyi düşürmüyor, ilk sayfaya koyuyor.
        val page = field(PAGE_KEY)?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return HomeItem(pkg, spot, actions, contact, name = field(NAME_KEY).orEmpty().trim(), page = page) to field(PARENT_KEY)
    }

    private const val CONTACT_KEY = "k"
    private const val NAME_KEY = "ad"
    private const val PARENT_KEY = "in"
    private const val PAGE_KEY = "sy"

    /** Hiçbiri yalnız dokunmada anlamlı; öbür hareketlerde zaten varsayılan. */
    fun keeps(gesture: IconGesture, action: IconAction): Boolean =
        action != IconAction.None || gesture == IconGesture.TAP

    // Numara ya da adres içinde sekme/satır sonu olursa kayıt bölünmesin.
    private fun escape(s: String) = s.replace("%", "%25").replace("\t", "%09").replace("\n", "%0A")

    private fun unescape(s: String) = s.replace("%0A", "\n").replace("%09", "\t").replace("%25", "%")
}

/** Kaydırma yönünü ayırmak. Parmak bir eksende baskın değilse hareket sayılmıyor. */
object SwipeClassifier {

    /**
     * [threshold] aşılmadıysa ya da çapraz (baskın eksen ötekinin 1,3 katı
     * değil) ise null: köşegen kayma yanlışlıkla bir iş başlatmasın.
     */
    fun classify(dx: Float, dy: Float, threshold: Float): IconGesture? {
        val ax = abs(dx)
        val ay = abs(dy)
        if (maxOf(ax, ay) < threshold) return null
        return when {
            ay >= ax * DOMINANCE -> if (dy < 0) IconGesture.UP else IconGesture.DOWN
            ax >= ay * DOMINANCE -> if (dx < 0) IconGesture.LEFT else IconGesture.RIGHT
            else -> null
        }
    }

    /**
     * Kısa dokunuştan sonra ne olacağı. Çift dokunma atanmamışsa beklemeden
     * tek dokunma: yoksa her açılış çift dokunma süresi kadar gecikirdi.
     */
    fun tapResult(hasDoubleTap: Boolean, secondTapArrived: Boolean): IconGesture =
        if (hasDoubleTap && secondTapArrived) IconGesture.DOUBLE else IconGesture.TAP

    private const val DOMINANCE = 1.3f
}

/** Uygulama ve kişi araması. */
object LauncherSearch {
    private val TR = Locale.forLanguageTag("tr")

    /**
     * Türkçe büyük/küçük harf ve şapka/nokta farkı görmeden karşılaştırma.
     * Önce Türkçe küçültülüyor ("I" → "ı", "İ" → "i"), sonra ı/i ve öbür
     * Türkçe harfler düzleniyor: "ınstagram", "Instagram", "İnstagram" ve
     * "instagram" aynı şey; "şık" da "sik" yazarak bulunuyor.
     */
    fun fold(s: String): String {
        val lower = s.lowercase(TR)
        val sb = StringBuilder(lower.length)
        for (c in lower) {
            sb.append(
                when (c) {
                    'ı', 'î', 'ì', 'í' -> 'i'
                    'ş' -> 's'
                    'ç' -> 'c'
                    'ğ' -> 'g'
                    'ö', 'ô' -> 'o'
                    'ü', 'û' -> 'u'
                    'â', 'à', 'á' -> 'a'
                    '̇' -> continue // "İ" bazı yerlerde i + üst nokta olarak küçülüyor.
                    else -> c
                },
            )
        }
        return sb.toString()
    }

    /**
     * 0 = eşleşmedi; büyük olan önce. Baştan eşleşme en önde, sonra bir
     * kelimenin başı, sonra herhangi bir yer.
     */
    fun score(label: String, query: String): Int {
        val q = fold(query.trim())
        if (q.isEmpty()) return 0
        val l = fold(label)
        return when {
            l.startsWith(q) -> 3
            l.split(' ', '-', '.', '_').any { it.startsWith(q) } -> 2
            l.contains(q) -> 1
            else -> 0
        }
    }

    /** Numara aramada boşluk/tire görmeden: "532 1" de "05321…" bulsun. */
    fun digits(s: String): String = s.filter { it.isDigit() }

    fun <T> rank(items: List<T>, query: String, label: (T) -> String): List<T> =
        items.map { it to score(label(it), query) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
}

/** Ana sayfanın yerleşimi; kısayol panelinin hesabını kullanıyor. */
object HomeLayout {

    /** Hücre boyu: simge + kenar payı (+ adlar açıksa iki satırlık yazı). */
    fun cellWidth(iconDp: Int): Int = iconDp + CELL_PAD * 2

    fun cellHeight(iconDp: Int, labels: Boolean, labelDp: Int = LABEL_DP): Int = iconDp + CELL_PAD * 2 + if (labels) labelDp else 0

    /**
     * Adın payı: iki satır + üst boşluk. [lineDp] satırın o anki yazı ölçeğindeki
     * boyu; büyük yazıda ikinci satır kesiliyordu. Olağan yazıda pay değişmiyor,
     * kayıtlı yerler oynamasın.
     */
    fun labelDp(lineDp: Float): Int = kotlin.math.ceil(lineDp * 2 + LABEL_GAP - 0.01f).toInt().coerceAtLeast(LABEL_DP)

    /**
     * Yerleşim sonucu. [fits] false olan simge ekrana sığmadığı için geçici
     * bir yere kondu (döndürme, ayar değişti); bırakmada sabitlenmemeli, yoksa
     * dikey ekrana dönünce de o geçici yerde kalırdı.
     */
    data class Placed(val spots: List<FreePlacement.Spot>, val fits: List<Boolean>)

    /**
     * Yerler dp. Panelden farkı: alan tüm ekran, yukarı büyümüyor. Ekrana
     * sığmayan simge sağ alttan ilk boş hücreye; boş hücre yoksa üst kenara
     * yaslanıyor (o zaman binişme kaçınılmaz).
     */
    fun place(
        widthDp: Int,
        heightDp: Int,
        iconDp: Int,
        gapDp: Int,
        labels: Boolean,
        saved: List<FreePlacement.Spot?>,
    ): Placed {
        val cw = cellWidth(iconDp)
        val ch = cellHeight(iconDp, labels)
        val maxBottom = (heightDp - ch).coerceAtLeast(0)
        val raw = FreePlacement.place(widthDp, cw, ch, gapDp, saved).spots
        val fits = raw.map { it.bottom <= maxBottom }
        val taken = raw.filterIndexed { i, _ -> fits[i] }.toMutableList()
        val columns = ((widthDp + gapDp) / (cw + gapDp)).coerceAtLeast(1)
        val rows = (maxBottom / (ch + gapDp)) + 1
        val spots = raw.mapIndexed { i, spot ->
            if (fits[i]) return@mapIndexed spot
            val free = (0 until columns * rows).asSequence()
                .map { FreePlacement.Spot((it % columns) * (cw + gapDp), (it / columns) * (ch + gapDp)) }
                .firstOrNull { c -> c.bottom <= maxBottom && taken.none { overlaps(it, c, cw, ch) } }
            (free ?: spot.copy(bottom = maxBottom)).also { taken += it }
        }
        return Placed(spots, fits)
    }

    private fun overlaps(a: FreePlacement.Spot, b: FreePlacement.Spot, w: Int, h: Int): Boolean =
        a.right < b.right + w && b.right < a.right + w && a.bottom < b.bottom + h && b.bottom < a.bottom + h

    /** Sürüklenip bırakılan simgenin yeni yeri; ekranın içinde tutuluyor. */
    fun dropSpot(
        widthDp: Int,
        heightDp: Int,
        cellW: Int,
        cellH: Int,
        leftDp: Int,
        topDp: Int,
    ): FreePlacement.Spot {
        val left = leftDp.coerceIn(0, (widthDp - cellW).coerceAtLeast(0))
        val top = topDp.coerceIn(0, (heightDp - cellH).coerceAtLeast(0))
        return FreePlacement.Spot(right = widthDp - left - cellW, bottom = heightDp - top - cellH)
    }

    const val CELL_PAD = 6
    const val LABEL_DP = 30
    private const val LABEL_GAP = 4

    /** Sayfa noktalarının payı: birden çok sayfada en alttaki simge sırası bunun üstünde duruyor. */
    const val DOTS_DP = 16
}

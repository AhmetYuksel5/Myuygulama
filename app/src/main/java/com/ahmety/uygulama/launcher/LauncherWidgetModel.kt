package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import kotlin.math.roundToInt

/**
 * Widget'ların ve simge rozetinin Android'e bağlı olmayan hesapları:
 * kayıt biçimi, boyutlandırma sınırları, simgelerle ortak yerleşim. Cihazda
 * deneme imkânı az olduğu için hepsi bilgisayarda sınanıyor.
 */

/**
 * Ana sayfadaki bir widget. [id] sistemin verdiği widget kimliği; [spot]
 * simgelerdeki gibi sağ alt köşeye uzaklık (dp), null ise ilk boş yer.
 * Boyut dp: sağlayıcıya da bu boyut bildiriliyor. [provider] sağlayıcının
 * bileşen adı: uygulama güncellenirken sistem widget'ı bir an tanımıyor,
 * o arada silmemek için paketin gerçekten kalkıp kalkmadığına bakılıyor.
 */
data class HomeWidget(
    val id: Int,
    val spot: FreePlacement.Spot? = null,
    val widthDp: Int,
    val heightDp: Int,
    val provider: String = "",
    /** Ana ekran sayfası; eski kayıtta sütun yok, ilk sayfa sayılıyor. */
    val page: Int = 0,
) {
    val providerPackage: String get() = provider.substringBefore('/')
}

/** Kayıt: her widget bir satır, "kimlik, sağ, alt, en, boy, sağlayıcı" sekmeyle ayrık. */
object WidgetCodec {

    fun encode(widgets: List<HomeWidget>): String = widgets.joinToString("\n") { w ->
        listOf(
            w.id.toString(),
            w.spot?.right?.toString().orEmpty(),
            w.spot?.bottom?.toString().orEmpty(),
            w.widthDp.toString(),
            w.heightDp.toString(),
            w.provider.replace('\t', ' ').replace('\n', ' '),
            w.page.toString(),
        ).joinToString("\t")
    }

    fun decode(raw: String?): List<HomeWidget> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val p = line.split('\t')
            val id = p.getOrNull(0)?.trim()?.toIntOrNull() ?: return@mapNotNull null
            val w = p.getOrNull(3)?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val h = p.getOrNull(4)?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val right = p.getOrNull(1)?.toIntOrNull()
            val bottom = p.getOrNull(2)?.toIntOrNull()
            val spot = if (right != null && bottom != null) FreePlacement.Spot(right, bottom) else null
            val page = p.getOrNull(6)?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            HomeWidget(id, spot, w, h, p.getOrNull(5)?.trim().orEmpty(), page)
        }.distinctBy { it.id }
    }
}

/**
 * Çift dokunmanın hedefi simgenin sol alt köşesinde küçük rozet olarak
 * görünüyor (Smart Launcher gibi): hangi simgenin çift dokunuşta neyi
 * açtığı ezberlenmek zorunda kalınmasın.
 */
sealed interface DoubleTapBadge {
    data object None : DoubleTapBadge
    data class App(val pkg: String) : DoubleTapBadge
    data object Call : DoubleTapBadge
    data object WhatsApp : DoubleTapBadge
    data object Web : DoubleTapBadge

    companion object {
        /**
         * Simgenin kendi uygulaması çift dokunuşa atanmışsa rozet yok:
         * simgenin küçüğü yalnız kalabalık yapardı, yeni bilgi vermezdi.
         */
        fun of(item: HomeItem): DoubleTapBadge = when (val a = item.actionFor(IconGesture.DOUBLE)) {
            IconAction.None -> None
            is IconAction.App -> if (a.pkg == item.pkg) None else App(a.pkg)
            is IconAction.Call -> Call
            is IconAction.WhatsApp -> WhatsApp
            is IconAction.Web -> Web
        }

        /** Simgenin %40'ı; en küçük simgede bile seçilebilsin diye alt sınır var. */
        fun sizeDp(iconDp: Int): Int = (iconDp * 0.4f).roundToInt().coerceAtLeast(MIN_DP)

        private const val MIN_DP = 14
    }
}

/** Widget boyutlandırma: sınırlar, tutamak hareketi, ızgaraya yaslama. */
object WidgetSizing {

    /**
     * İzin verilen aralık (dp). [horizontal]/[vertical] kapalı eksende
     * boy değişmiyor; sağlayıcıdan gelen sınırlarda ikisi de hep açık.
     */
    data class Limits(
        val minW: Int,
        val minH: Int,
        val maxW: Int = Int.MAX_VALUE,
        val maxH: Int = Int.MAX_VALUE,
        val horizontal: Boolean = true,
        val vertical: Boolean = true,
    )

    /** Widget'ın yeri ve boyu; yer sağ alt köşeye uzaklık. */
    data class Frame(val right: Int, val bottom: Int, val w: Int, val h: Int)

    /** Tutamağın hangi kenarları taşıdığı; köşe tutamağı iki kenar birden. */
    enum class Handle(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
        LEFT(true, false, false, false),
        TOP(false, true, false, false),
        RIGHT(false, false, true, false),
        BOTTOM(false, false, false, true),
        TOP_LEFT(true, true, false, false),
        TOP_RIGHT(false, true, true, false),
        BOTTOM_LEFT(true, false, false, true),
        BOTTOM_RIGHT(false, false, true, true),
    }

    /**
     * Sağlayıcının bildirdiği değerlerden sınırlar (hepsi dp). Yalnız en
     * küçük boy sağlayıcıdan: minResize yoksa (0) minWidth, o da yoksa
     * [FLOOR]. resizeMode ve maxResize bilerek yok sayılıyor; kullanıcı her
     * widget'ı her yöne büyütmek istiyor (YouTube Music yalnız yatay
     * bildiriyordu, aşağı çekilemiyordu).
     */
    fun limits(
        minWidth: Int,
        minHeight: Int,
        minResizeWidth: Int,
        minResizeHeight: Int,
    ): Limits {
        val minW = (if (minResizeWidth > 0) minResizeWidth else minWidth).coerceAtLeast(FLOOR)
        val minH = (if (minResizeHeight > 0) minResizeHeight else minHeight).coerceAtLeast(FLOOR)
        return Limits(minW, minH)
    }

    /** Eklenirken ilk boy: sağlayıcının önerdiği, ekrana sığdırılmış. */
    fun initial(minWidth: Int, minHeight: Int, areaW: Int, areaH: Int): Pair<Int, Int> {
        val w = minWidth.coerceAtLeast(FLOOR).coerceAtMost(areaW.coerceAtLeast(FLOOR))
        val h = minHeight.coerceAtLeast(FLOOR).coerceAtMost(areaH.coerceAtLeast(FLOOR))
        return w to h
    }

    /** [snap] katına yuvarla, sonra sınırların içine al. */
    fun clamp(value: Int, min: Int, max: Int, snap: Int): Int {
        val snapped = if (snap > 1) ((value.toFloat() / snap).roundToInt() * snap) else value
        val hi = max.coerceAtLeast(min)
        return snapped.coerceIn(min, hi)
    }

    /**
     * Tutamak [dx]/[dy] dp kadar çekildi. Çekilmeyen kenarlar yerinde
     * kalıyor (sol tutamakta sağ kenar, üstte alt kenar); widget ekranın
     * dışına taşmıyor. Kapalı eksende boy ve yer [start]'taki gibi kalıyor.
     * Başlangıç boyu zaten sınır dışındaysa (sağlayıcı sonradan değişti)
     * o eksen ilk dokunuşta sınıra çekiliyor.
     */
    fun resize(
        start: Frame,
        handle: Handle,
        dx: Int,
        dy: Int,
        limits: Limits,
        areaW: Int,
        areaH: Int,
        snap: Int = SNAP,
    ): Frame {
        val left = areaW - start.right - start.w
        val top = areaH - start.bottom - start.h
        var right = start.right
        var bottom = start.bottom
        var w = start.w
        var h = start.h
        if (limits.horizontal && (handle.left || handle.right)) {
            val wanted = if (handle.left) start.w - dx else start.w + dx
            // Sol tutamakta sol kenar ekranın soluna, sağda sağ kenar sağa kadar.
            val room = if (handle.left) areaW - start.right else areaW - left
            w = clamp(wanted, limits.minW, minOf(limits.maxW, room), snap)
            if (handle.right) right = (areaW - left - w).coerceAtLeast(0)
        }
        if (limits.vertical && (handle.top || handle.bottom)) {
            val wanted = if (handle.top) start.h - dy else start.h + dy
            val room = if (handle.top) areaH - start.bottom else areaH - top
            h = clamp(wanted, limits.minH, minOf(limits.maxH, room), snap)
            if (handle.bottom) bottom = (areaH - top - h).coerceAtLeast(0)
        }
        return Frame(right, bottom, w, h)
    }

    /**
     * Çerçeveyi boyu değişmeden [dx]/[dy] dp kaydırır; ekranın dışına taşmıyor.
     * Yer sağ alt köşeye uzaklık olduğu için sağa/aşağı gitmek onu küçültüyor.
     */
    fun moveBy(start: Frame, dx: Int, dy: Int, areaW: Int, areaH: Int): Frame {
        val right = (start.right - dx).coerceIn(0, (areaW - start.w).coerceAtLeast(0))
        val bottom = (start.bottom - dy).coerceIn(0, (areaH - start.h).coerceAtLeast(0))
        return start.copy(right = right, bottom = bottom)
    }

    /** Ekran küçüldüyse (döndürme) widget ekrandan büyük çizilmesin. */
    fun fit(w: Int, h: Int, areaW: Int, areaH: Int): Pair<Int, Int> =
        w.coerceAtMost(areaW.coerceAtLeast(FLOOR)) to h.coerceAtMost(areaH.coerceAtLeast(FLOOR))

    /** Tutamağın merkezi (dp, alanın sol üstünden). */
    fun handleCenter(frame: Frame, handle: Handle, areaW: Int, areaH: Int): Pair<Int, Int> {
        val left = areaW - frame.right - frame.w
        val top = areaH - frame.bottom - frame.h
        val x = when {
            handle.left -> left
            handle.right -> left + frame.w
            else -> left + frame.w / 2
        }
        val y = when {
            handle.top -> top
            handle.bottom -> top + frame.h
            else -> top + frame.h / 2
        }
        return x to y
    }

    /**
     * Basılan noktaya en yakın kullanılabilir tutamak; [radius] dp'den
     * uzaksa null. Tutamaklar ayrı ayrı dokunuş almıyor, tek katman bunu
     * soruyor: küçük widget'ta tutamak kutuları üst üste biniyordu ve
     * kutu çerçeveyle birlikte kaydığı için parmak altından kaçıyordu.
     */
    fun nearestHandle(frame: Frame, limits: Limits, areaW: Int, areaH: Int, x: Float, y: Float, radius: Int = GRAB): Handle? {
        var best: Handle? = null
        var bestD = Float.MAX_VALUE
        Handle.entries.forEach { h ->
            val horizontal = h.left || h.right
            val vertical = h.top || h.bottom
            if ((horizontal && !limits.horizontal) || (vertical && !limits.vertical)) return@forEach
            val (cx, cy) = handleCenter(frame, h, areaW, areaH)
            val d = (cx - x) * (cx - x) + (cy - y) * (cy - y)
            if (d < bestD) {
                bestD = d
                best = h
            }
        }
        return best?.takeIf { bestD <= radius.toFloat() * radius }
    }

    /** 4 dp: elle ince ayar yapılabiliyor, yine de kenarlar hizalanıyor. */
    const val SNAP = 4
    const val GRAB = 28
    const val FLOOR = 40
}

/** Simgeler ve widget'lar aynı serbest alanda; ikisinin ortak yerleşimi. */
object MixedLayout {

    /**
     * Yerleşecek bir kutu: boyu ve kayıtlı yeri (yoksa null). [floor]: alttan en
     * az bu kadar boşluk (sayfa noktaları). [slack]: boyun yazı büyüdüğü için
     * uzayan kısmı; üst kenardaki simge yalnız bu yüzden taşıyorsa başka yere
     * atılmıyor, o kadar aşağı iniyor.
     */
    data class Box(val w: Int, val h: Int, val saved: FreePlacement.Spot?, val floor: Int = 0, val slack: Int = 0) {
        /** Kayıtlı yerin alt boşluğu, [heightDp] boyundaki alana göre. */
        internal fun bottomIn(heightDp: Int): Int {
            val s = (saved?.bottom ?: 0).coerceAtLeast(floor)
            val room = heightDp - h
            return if (s > room && s - slack <= room && room >= floor) room else s
        }
    }

    /**
     * Kayıtlı yeri ekrana sığanlar orada kalıyor (yalnız yana taşmışsa içeri
     * alınıyor). Yeri olmayanlar ve sığmayanlar sağ alttan başlayarak ilk
     * boş yere: önce simge ızgarasının noktaları, sonra yerleşmiş kutuların
     * kenarları denenir; böylece simgeler düzenli diziliyor, widget da
     * simgelerin arasındaki boşluğa sığabiliyorsa oraya oturuyor. Hiç boş
     * yer yoksa üst kenara yaslanıyor (binişme kaçınılmaz) ve fits = false.
     */
    fun place(widthDp: Int, heightDp: Int, cellW: Int, cellH: Int, gapDp: Int, boxes: List<Box>): HomeLayout.Placed {
        if (boxes.isEmpty() || widthDp <= 0) return HomeLayout.Placed(emptyList(), emptyList())
        val out = arrayOfNulls<FreePlacement.Spot>(boxes.size)
        val fits = BooleanArray(boxes.size)
        val taken = ArrayList<Rect>()
        boxes.forEachIndexed { i, b ->
            val s = b.saved ?: return@forEachIndexed
            val maxRight = (widthDp - b.w).coerceAtLeast(0)
            val spot = FreePlacement.Spot(s.right.coerceIn(0, maxRight), b.bottomIn(heightDp))
            if (spot.bottom + b.h <= heightDp) {
                out[i] = spot
                fits[i] = true
                taken += Rect(spot.right, spot.bottom, b.w, b.h)
            }
        }
        val stepX = cellW + gapDp
        val stepY = cellH + gapDp
        boxes.forEachIndexed { i, b ->
            if (out[i] != null) return@forEachIndexed
            val maxRight = widthDp - b.w
            val maxBottom = heightDp - b.h
            val found = if (maxRight < 0 || maxBottom < b.floor) {
                null
            } else {
                candidates(maxRight, maxBottom, stepX, stepY, gapDp, taken, b.floor)
                    .firstOrNull { c -> taken.none { it.overlaps(Rect(c.right, c.bottom, b.w, b.h)) } }
            }
            if (found != null) {
                out[i] = found
                fits[i] = true
                taken += Rect(found.right, found.bottom, b.w, b.h)
            } else {
                // Sığmadı: geçici yer. Kayıtlı yer korunsun diye fits = false.
                val spot = FreePlacement.Spot(
                    (b.saved?.right ?: 0).coerceIn(0, (widthDp - b.w).coerceAtLeast(0)),
                    (heightDp - b.h).coerceAtLeast(0),
                )
                out[i] = spot
                fits[i] = false
                taken += Rect(spot.right, spot.bottom, b.w, b.h)
            }
        }
        // Kayıtlı yeri olup ekrana sığmayan ama boş yer bulan da geçici:
        // ekran eski boyuna dönünce kendi yerine dönsün.
        boxes.forEachIndexed { i, b ->
            val s = b.saved
            if (s != null && b.bottomIn(heightDp) + b.h > heightDp) fits[i] = false
        }
        return HomeLayout.Placed(out.map { it!! }, fits.toList())
    }

    private fun candidates(
        maxRight: Int,
        maxBottom: Int,
        stepX: Int,
        stepY: Int,
        gap: Int,
        taken: List<Rect>,
        floor: Int,
    ): List<FreePlacement.Spot> {
        val xs = sortedSetOf(0)
        val ys = sortedSetOf(floor)
        if (stepX > 0) generateSequence(0) { it + stepX }.takeWhile { it <= maxRight }.forEach { xs += it }
        if (stepY > 0) generateSequence(floor) { it + stepY }.takeWhile { it <= maxBottom }.forEach { ys += it }
        taken.forEach { r ->
            (r.right + r.w + gap).takeIf { it <= maxRight }?.let { xs += it }
            (r.bottom + r.h + gap).takeIf { it in floor..maxBottom }?.let { ys += it }
        }
        // Önce alttaki satır, satırda önce sağdaki: başparmağa en yakın yer.
        return ys.flatMap { y -> xs.map { x -> FreePlacement.Spot(x, y) } }
    }

    private data class Rect(val right: Int, val bottom: Int, val w: Int, val h: Int) {
        fun overlaps(o: Rect) =
            right < o.right + o.w && o.right < right + w && bottom < o.bottom + o.h && o.bottom < bottom + h
    }
}

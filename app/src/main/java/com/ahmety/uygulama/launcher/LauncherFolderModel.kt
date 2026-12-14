package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement

/**
 * Ana sayfa klasörlerinin Android'e bağlı olmayan hesapları. Klasör de bir
 * [HomeItem]: kimliği [PREFIX] önekli, içindekiler [HomeItem.children]'da.
 * Böylece yerleşim, sürükleme ve kayıt simgeyle aynı yoldan yürüyor.
 *
 * Kural: klasörde en az iki öğe olur. Tek öğe kalınca klasör kalkıyor,
 * öğe klasörün yerine geçiyor; boşalan klasör siliniyor ([normalize]).
 */
object HomeFolders {
    const val PREFIX = "klasor:"
    const val DEFAULT_NAME = "Klasör"

    /** Ekranda görünen ad; kullanıcı ad vermediyse (ya da sildiyse) varsayılan. */
    fun title(folder: HomeItem): String = folder.name.ifBlank { DEFAULT_NAME }

    /** En büyük numaranın bir fazlası: iki klasör aynı kimliği alıp kayıtta birbirine karışmasın. */
    fun newId(items: List<HomeItem>): String {
        val max = items.filter { it.isFolder }.mapNotNull { it.pkg.removePrefix(PREFIX).toIntOrNull() }.maxOrNull() ?: 0
        return PREFIX + (max + 1)
    }

    /** Tek öğeli klasör öğeye dönüşüyor (klasörün yerinde), boş klasör kalkıyor. */
    fun normalize(items: List<HomeItem>): List<HomeItem> = items.mapNotNull { item ->
        if (!item.isFolder) return@mapNotNull item
        when (item.children.size) {
            0 -> null
            1 -> item.children[0].copy(spot = item.spot)
            else -> item
        }
    }

    /** Ana sayfada ya da bir klasörün içinde. */
    fun find(items: List<HomeItem>, id: String): HomeItem? =
        items.firstOrNull { it.pkg == id } ?: items.firstNotNullOfOrNull { f -> f.children.firstOrNull { it.pkg == id } }

    /** Öğe bir klasördeyse o klasör; ana sayfadaysa null. */
    fun folderOf(items: List<HomeItem>, id: String): HomeItem? =
        items.firstOrNull { f -> f.isFolder && f.children.any { it.pkg == id } }

    fun contains(items: List<HomeItem>, id: String): Boolean = find(items, id) != null

    /** Her öğeye (klasörlerin içindekiler dahil) aynı değişiklik. */
    fun mapAll(items: List<HomeItem>, change: (HomeItem) -> HomeItem): List<HomeItem> = items.map { top ->
        val c = change(top)
        if (c.isFolder) c.copy(children = c.children.map(change)) else c
    }

    /** Öğeyi bulunduğu yerden çıkarır; klasör kuralı burada uygulanmıyor (çağıran uygular). */
    private fun detach(items: List<HomeItem>, id: String): List<HomeItem> =
        items.filterNot { it.pkg == id }.map { f ->
            if (f.isFolder && f.children.any { it.pkg == id }) f.copy(children = f.children.filterNot { it.pkg == id }) else f
        }

    /**
     * [draggedId] [targetId]'nin üstüne bırakıldı. Hedef klasörse içine
     * giriyor; değilse ikisinden hedefin yerinde yeni klasör kuruluyor.
     * Klasör başka bir şeyin üstüne bırakılınca birleşme yok (iç içe klasör
     * yok); hedef yalnız ana sayfadaki bir öğe olabilir.
     */
    fun merge(items: List<HomeItem>, draggedId: String, targetId: String): List<HomeItem> {
        if (draggedId == targetId) return items
        val dragged = find(items, draggedId) ?: return items
        if (dragged.isFolder) return items
        if (items.none { it.pkg == targetId }) return items
        val newId = newId(items)
        val clean = dragged.copy(spot = null)
        val out = detach(items, draggedId).map { t ->
            when {
                t.pkg != targetId -> t
                t.isFolder -> t.copy(children = t.children + clean.copy(page = t.page))
                // Klasör hedefin sayfasında kuruluyor; yoksa varsayılan 0'a düşüp öğeler açık sayfadan kayboluyor.
                else -> HomeItem(pkg = newId, spot = t.spot, page = t.page, children = listOf(t.copy(spot = null), clean.copy(page = t.page)))
            }
        }
        return normalize(out)
    }

    /** Klasördeki öğe ana sayfaya, [spot]'a çıkıyor. */
    fun takeOut(items: List<HomeItem>, id: String, spot: FreePlacement.Spot?): List<HomeItem> {
        val item = find(items, id) ?: return items
        // Çıkan öğe klasörün açık olduğu sayfaya iner, içerideyken taşıdığı eski sayfaya değil.
        val folder = folderOf(items, id) ?: return items
        return normalize(detach(items, id)) + item.copy(spot = spot, page = folder.page)
    }

    /**
     * Klasör dağılıyor: ilk öğe klasörün yerine, öbürleri ilk boş yerlere
     * (yerleşim kendisi buluyor). Sıra korunuyor.
     */
    fun dissolve(items: List<HomeItem>, folderId: String): List<HomeItem> {
        val index = items.indexOfFirst { it.pkg == folderId && it.isFolder }
        if (index < 0) return items
        val f = items[index]
        val kids = f.children.mapIndexed { i, c -> c.copy(spot = if (i == 0) f.spot else null, page = f.page) }
        return items.take(index) + kids + items.drop(index + 1)
    }

    /** Ana sayfadan ya da klasörden kaldırma; klasörün kendisi kaldırılırsa içindekiler de gidiyor. */
    fun remove(items: List<HomeItem>, id: String): List<HomeItem> = normalize(detach(items, id))

    fun rename(items: List<HomeItem>, id: String, name: String): List<HomeItem> =
        mapAll(items) { if (it.pkg == id) it.copy(name = name.trim()) else it }

    /** Klasörün içinde iki öğe yer değiştiriyor. */
    fun swap(items: List<HomeItem>, folderId: String, aId: String, bId: String): List<HomeItem> = items.map { f ->
        if (f.pkg != folderId) return@map f
        val a = f.children.indexOfFirst { it.pkg == aId }
        val b = f.children.indexOfFirst { it.pkg == bId }
        if (a < 0 || b < 0 || a == b) return@map f
        val list = f.children.toMutableList()
        list[a] = f.children[b]
        list[b] = f.children[a]
        f.copy(children = list)
    }

    /** Bırakma hedefi adayının merkezi (sürükleyenle aynı birimde). */
    data class Center(val id: String, val x: Float, val y: Float)

    /**
     * Sürüklenen simgenin merkezi ([x], [y]) bir adayın merkezine [radius]
     * içinde yakınsa en yakını. Simgeler arasında boşluğa bırakmak
     * klasör kurmasın diye yarıçap hücrenin yarısından küçük tutuluyor.
     */
    fun dropTarget(x: Float, y: Float, candidates: List<Center>, radius: Float): String? =
        candidates.map { it to ((it.x - x) * (it.x - x) + (it.y - y) * (it.y - y)) }
            .filter { it.second <= radius * radius }
            .minByOrNull { it.second }
            ?.first?.id

    /**
     * Ana sayfada çizilecekler: kişi, kurulu uygulama ve klasör. Klasörün
     * kimliği paket değil; kurulu-uygulama süzgecinden geçirilince yeni
     * kurulan klasör bırakıldığı anda ekrandan kayboluyordu. İçindekiler de
     * aynı süzgeçten geçiyor; görünür öğesi kalmayan klasör çizilmiyor.
     * [installed] null ise (liste daha yüklenmedi) kayıt olduğu gibi.
     */
    fun visible(items: List<HomeItem>, installed: Set<String>?): List<HomeItem> {
        if (installed == null) return items
        val keep = { item: HomeItem -> item.contact != null || item.pkg in installed }
        return items.mapNotNull { item ->
            when {
                !item.isFolder -> item.takeIf(keep)
                else -> item.copy(children = item.children.filter(keep)).takeIf { it.children.isNotEmpty() }
            }
        }
    }

    /** Klasöre girebilir mi: klasör klasöre girmiyor. Widget zaten öğe değil. */
    fun canEnter(item: HomeItem): Boolean = !item.isFolder

    /** Hedef yarıçapı: hücre genişliğinin bu kesri. */
    const val TARGET_FRACTION = 0.45f
}

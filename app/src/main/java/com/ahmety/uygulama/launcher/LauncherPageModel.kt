package com.ahmety.uygulama.launcher

/**
 * Ana ekranın sayfaları. Saf hesap: kayıt ve ekran bunu çağırıyor, sayfa
 * kayması gibi kolay şaşan işler bilgisayardaki testte sınanıyor.
 */
object HomePages {

    /** Sayfa sınırı: kaydırma çubuğundaki noktalar ekrana sığsın. */
    const val MAX = 9

    /** Sayfa numarası geçerli aralığa; kayıttaki taşan numara öğeyi kaybettirmesin. */
    fun clamp(page: Int, pages: Int): Int = page.coerceIn(0, (pages - 1).coerceAtLeast(0))

    /**
     * Kayıttan okunan sayı öğelerle tutarlı olsun: sayfa sayısı yazılmamış ya
     * da bozuk olsa bile en büyük sayfadaki öğe görünür kalmalı.
     */
    fun normalize(state: LauncherState): LauncherState {
        val used = maxOf(state.items.maxOfOrNull { it.page } ?: 0, state.widgets.maxOfOrNull { it.page } ?: 0)
        return state.copy(pages = maxOf(state.pages, used + 1).coerceIn(1, maxOf(MAX, used + 1)))
    }

    fun itemsOn(items: List<HomeItem>, page: Int): List<HomeItem> = items.filter { it.page == page }

    fun widgetsOn(widgets: List<HomeWidget>, page: Int): List<HomeWidget> = widgets.filter { it.page == page }

    fun isEmpty(state: LauncherState, page: Int): Boolean =
        state.items.none { it.page == page } && state.widgets.none { it.page == page }

    /** Sona boş bir sayfa; sınırdaysa olduğu gibi. */
    fun addPage(state: LauncherState): LauncherState =
        if (state.pages >= MAX) state else state.copy(pages = state.pages + 1)

    /**
     * Boş sayfayı kaldırır; sonraki sayfaların numarası bir azalır. Dolu
     * sayfa ya da son kalan sayfa kaldırılmıyor: sayfa silmek simge silmek olmasın.
     */
    fun removePage(state: LauncherState, page: Int): LauncherState {
        if (state.pages <= 1 || page !in 0 until state.pages || !isEmpty(state, page)) return state
        return state.copy(
            pages = state.pages - 1,
            items = state.items.map { if (it.page > page) it.copy(page = it.page - 1) else it },
            widgets = state.widgets.map { if (it.page > page) it.copy(page = it.page - 1) else it },
        )
    }

    /**
     * Öğeyi başka sayfaya taşır; yeri unutuluyor ki hedef sayfada ilk boş
     * yere otursun (öbür sayfadaki yeri orada bir simgenin üstüne düşebilir).
     * Klasörün içindeki öğe aranmıyor: klasörle birlikte taşınıyor.
     */
    fun moveItem(state: LauncherState, pkg: String, page: Int): LauncherState {
        val target = clamp(page, state.pages)
        return state.copy(
            items = state.items.map { if (it.pkg == pkg && it.page != target) it.copy(page = target, spot = null) else it },
        )
    }

    /** Kenarda sayfa dönünce bırakılan simge, yeni sayfada parmağın altındaki yere konuyor; boş yer aramasına bırakılmıyor. */
    fun moveItemTo(state: LauncherState, pkg: String, page: Int, spot: com.ahmety.uygulama.feature.gestures.FreePlacement.Spot): LauncherState {
        val target = clamp(page, state.pages)
        return state.copy(
            items = state.items.map { if (it.pkg == pkg) it.copy(page = target, spot = spot) else it },
        )
    }

    /** Kenarda sayfa dönünce bırakılan widget da yeni sayfada parmağın altındaki yere konuyor. */
    fun moveWidgetTo(state: LauncherState, id: Int, page: Int, spot: com.ahmety.uygulama.feature.gestures.FreePlacement.Spot): LauncherState {
        val target = clamp(page, state.pages)
        return state.copy(
            widgets = state.widgets.map { if (it.id == id) it.copy(page = target, spot = spot) else it },
        )
    }

    fun moveWidget(state: LauncherState, id: Int, page: Int): LauncherState {
        val target = clamp(page, state.pages)
        return state.copy(
            widgets = state.widgets.map { if (it.id == id && it.page != target) it.copy(page = target, spot = null) else it },
        )
    }
}

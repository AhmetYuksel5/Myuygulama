package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.SharedPreferences
import com.ahmety.uygulama.feature.gestures.FreePlacement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LauncherState(
    val items: List<HomeItem> = emptyList(),
    val widgets: List<HomeWidget> = emptyList(),
    val iconDp: Int = LauncherStore.DEFAULT_ICON,
    val gapDp: Int = LauncherStore.DEFAULT_GAP,
    val labels: Boolean = true,
    val contactsAsked: Boolean = false,
    /** Çekmecede ve aramada görünmeyen uygulamalar (paket adları). */
    val hidden: Set<String> = emptySet(),
    /** Ana ekran sayfa sayısı (en az 1); öğeler [HomeItem.page] ile sayfasını taşıyor. */
    val pages: Int = 1,
    /** Çekmece ızgarası ana ekrandan ayrı ayarlanıyor: çekmecede daha çok uygulama sığsın isteniyor. */
    val drawerIconDp: Int = LauncherStore.DEFAULT_DRAWER_ICON,
    val drawerColumns: Int = LauncherStore.DEFAULT_DRAWER_COLUMNS,
    /** Widget köşe yarıçapı (dp); 0 keskin. Başka başlatıcılar gibi varsayılan yuvarlak. */
    val widgetCornerDp: Int = LauncherStore.DEFAULT_WIDGET_CORNER,
)

/**
 * Başlatıcının kaydı. Süreç içinde tek kopya: ayar sayfası uygulamanın
 * içinde, başlatıcı ayrı görevde ama aynı süreçte; ikisi aynı akışı
 * okuduğu için ayar değişince ana sayfa anında güncelleniyor.
 */
object LauncherStore {
    private const val PREFS = "baslatici"
    private const val K_ITEMS = "simgeler"
    private const val K_WIDGETS = "widgetlar"
    private const val K_ICON = "simge_boyu"
    private const val K_GAP = "simge_araligi"
    private const val K_LABELS = "simge_adlari"
    private const val K_CONTACTS = "rehber_soruldu"
    private const val K_HIDDEN = "gizli_uygulamalar"
    private const val K_PAGES = "sayfa_sayisi"
    private const val K_CUSTOM = "ozel_simgeler"
    private const val K_CUSTOM_ON = "ozel_simgeler_acik"
    private const val K_SHORTCUTS_MENU = "menude_kisayollar"
    private const val K_DRAWER_ICON = "cekmece_simge_boyu"
    private const val K_DRAWER_COLUMNS = "cekmece_sutun"
    private const val K_WIDGET_CORNER = "widget_kosesi"

    const val DEFAULT_ICON = 52
    const val DEFAULT_GAP = 8
    val ICON_RANGE = 36..72
    val GAP_RANGE = 0..32
    const val DEFAULT_DRAWER_ICON = 48
    const val DEFAULT_DRAWER_COLUMNS = 4
    val DRAWER_ICON_RANGE = 36..64
    val DRAWER_COLUMN_RANGE = 3..6
    const val DEFAULT_WIDGET_CORNER = 16
    val WIDGET_CORNER_RANGE = 0..32

    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun load(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // Sayfa sayısı öğelerle düzeltiliyor: kayıt eksik/bozuksa da hiçbir öğe görünmez sayfada kalmasın.
            _state.value = HomePages.normalize(LauncherState(
                items = HomeCodec.decode(p.getString(K_ITEMS, null)),
                widgets = WidgetCodec.decode(p.getString(K_WIDGETS, null)),
                iconDp = p.getInt(K_ICON, DEFAULT_ICON).coerceIn(ICON_RANGE.first, ICON_RANGE.last),
                gapDp = p.getInt(K_GAP, DEFAULT_GAP).coerceIn(GAP_RANGE.first, GAP_RANGE.last),
                labels = p.getBoolean(K_LABELS, true),
                contactsAsked = p.getBoolean(K_CONTACTS, false),
                hidden = p.getString(K_HIDDEN, null).orEmpty().split('\n').filter { it.isNotBlank() }.toSet(),
                pages = runCatching { p.getInt(K_PAGES, 1) }.getOrDefault(1),
                // Eski kayıtta anahtar yok; varsayılan bugünkü görünümle aynı.
                drawerIconDp = runCatching { p.getInt(K_DRAWER_ICON, DEFAULT_DRAWER_ICON) }.getOrDefault(DEFAULT_DRAWER_ICON)
                    .coerceIn(DRAWER_ICON_RANGE.first, DRAWER_ICON_RANGE.last),
                drawerColumns = runCatching { p.getInt(K_DRAWER_COLUMNS, DEFAULT_DRAWER_COLUMNS) }.getOrDefault(DEFAULT_DRAWER_COLUMNS)
                    .coerceIn(DRAWER_COLUMN_RANGE.first, DRAWER_COLUMN_RANGE.last),
                widgetCornerDp = runCatching { p.getInt(K_WIDGET_CORNER, DEFAULT_WIDGET_CORNER) }.getOrDefault(DEFAULT_WIDGET_CORNER)
                    .coerceIn(WIDGET_CORNER_RANGE.first, WIDGET_CORNER_RANGE.last),
            ))
            // Klasör numaraları yeniden kullanılıyor: kalkmış klasörün resmi yeni kurulana geçmesin.
            val folders = _state.value.items.filter { it.isFolder }.mapTo(HashSet()) { it.pkg }
            _customIcons.value = CustomIcons.decode(p.getString(K_CUSTOM, null))
                .filterKeys { !it.startsWith(HomeFolders.PREFIX) || it in folders }
            _customIconsOn.value = p.getBoolean(K_CUSTOM_ON, true)
            _shortcutsInMenu.value = p.getBoolean(K_SHORTCUTS_MENU, false)
            prefs = p
        }
    }

    // Özel simgeler ana durumdan ayrı akışta: simge değişince bütün
    // ızgara değil yalnız simgeyi okuyan çizim yeniden kurulsun.
    private val _customIcons = MutableStateFlow<Map<String, CustomIcon>>(emptyMap())
    val customIcons: StateFlow<Map<String, CustomIcon>> = _customIcons.asStateFlow()
    private val _customIconsOn = MutableStateFlow(true)
    val customIconsOn: StateFlow<Boolean> = _customIconsOn.asStateFlow()

    /** [icon] null ise asıl simgeye dönülür. */
    fun setCustomIcon(pkg: String, icon: CustomIcon?) {
        _customIcons.update { if (icon == null) it - pkg else it + (pkg to icon) }
        prefs?.edit()?.putString(K_CUSTOM, CustomIcons.encode(_customIcons.value))?.apply()
    }

    /** Kapatmak kaydı silmiyor; açınca seçilen simgeler geri geliyor. */
    // Basılı tutunca uygulamanın kendi kısayol önerileri; varsayılan kapalı (kullanıcı 2026-12-15).
    private val _shortcutsInMenu = MutableStateFlow(false)
    val shortcutsInMenu: StateFlow<Boolean> = _shortcutsInMenu.asStateFlow()

    fun setShortcutsInMenu(on: Boolean) {
        _shortcutsInMenu.value = on
        prefs?.edit()?.putBoolean(K_SHORTCUTS_MENU, on)?.apply()
    }

    fun setCustomIconsOn(on: Boolean) {
        _customIconsOn.value = on
        prefs?.edit()?.putBoolean(K_CUSTOM_ON, on)?.apply()
    }

    private fun save(change: (LauncherState) -> LauncherState) {
        _state.update(change)
        val s = _state.value
        prefs?.edit()
            ?.putString(K_ITEMS, HomeCodec.encode(s.items))
            ?.putString(K_WIDGETS, WidgetCodec.encode(s.widgets))
            ?.putInt(K_ICON, s.iconDp)
            ?.putInt(K_GAP, s.gapDp)
            ?.putBoolean(K_LABELS, s.labels)
            ?.putBoolean(K_CONTACTS, s.contactsAsked)
            ?.putString(K_HIDDEN, s.hidden.sorted().joinToString("\n"))
            ?.putInt(K_PAGES, s.pages)
            ?.putInt(K_DRAWER_ICON, s.drawerIconDp)
            ?.putInt(K_DRAWER_COLUMNS, s.drawerColumns)
            ?.putInt(K_WIDGET_CORNER, s.widgetCornerDp)
            ?.apply()
    }

    fun setItems(items: List<HomeItem>) = save { it.copy(items = items.distinctBy(HomeItem::pkg)) }

    /**
     * Klasörün içindeyse de var sayılıyor: aynı uygulama iki yerde durmasın.
     * False: zaten vardı, eklenmedi (çağıran söylesin, yoksa hiçbir şey olmamış görünüyor).
     */
    private fun addItem(item: HomeItem): Boolean {
        if (HomeFolders.contains(_state.value.items, item.pkg)) return false
        save { s ->
            if (HomeFolders.contains(s.items, item.pkg)) s else s.copy(items = s.items + item.copy(page = HomePages.clamp(item.page, s.pages)))
        }
        return true
    }

    /** Yeni simge ilk boş yere (yeri boş bırakılınca yerleşim kendisi buluyor). */
    fun add(pkg: String, page: Int = 0): Boolean = addItem(HomeItem(pkg, page = page))

    /** Kişi kısayolu da ilk boş yere; aynı kişi-numara ikinci kez eklenmiyor. */
    fun addContact(contact: ContactShortcut, page: Int = 0): Boolean = addItem(HomeItem.ofContact(contact).copy(page = page))

    /** Sabitlenen kısayol açık sayfaya değil ilk sayfanın ilk boş yerine; aynısı ikinci kez eklenmiyor. */
    fun addShortcut(id: String, label: String, page: Int = 0): Boolean = addItem(HomeItem(id, name = label, page = page))

    /** Kaldırılan öğe ve eski yeri; [icon] kaldırılan klasörün kendi resmi. */
    class Removed(internal val place: HomeFolders.Place, val icon: CustomIcon?)

    /**
     * Ana sayfadan ya da klasörden kaldırır; geri almak için eski yerini döndürür.
     * [spots]: öbür simgeler durdukları yere sabitleniyor, boşalan yere kaymasınlar.
     */
    fun remove(pkg: String, spots: Map<String, FreePlacement.Spot> = emptyMap()): Removed? {
        var place: HomeFolders.Place? = null
        edit(spots) { items ->
            place = HomeFolders.placeOf(items, pkg)
            HomeFolders.remove(items, pkg)
        }
        return place?.let { Removed(it, dropFolderIcon(pkg)) }
    }

    /** Kaldırmayı geri alma: aynı sayfa, aynı yer, klasörse içindekilerle. */
    fun restore(removed: Removed) {
        val old = removed.place.item
        // Arada kurulan yeni klasör aynı numarayı almış olabilir.
        val item = if (old.isFolder && HomeFolders.contains(_state.value.items, old.pkg)) {
            old.copy(pkg = HomeFolders.newId(_state.value.items))
        } else {
            old
        }
        save { s ->
            val back = removed.place.copy(item = item.copy(page = HomePages.clamp(item.page, s.pages)))
            s.copy(items = HomeFolders.putBack(s.items, back))
        }
        removed.icon?.let { setCustomIcon(item.pkg, it) }
    }

    /** Klasör numaraları yeniden kullanılıyor; uygulamanın özel simgesine dokunulmuyor, çekmecede de o çiziliyor. */
    private fun dropFolderIcon(id: String): CustomIcon? {
        if (!id.startsWith(HomeFolders.PREFIX)) return null
        return _customIcons.value[id]?.also { setCustomIcon(id, null) }
    }

    /**
     * Önce verilen yerler sabitleniyor (bırakmadaki gibi), sonra simgeler
     * değişiyor; ikisi tek kayıtta: klasör kurulurken öbür simgeler boşalan
     * yere kaymasın, klasör de hedef simgenin o anki yerini alsın.
     */
    fun edit(
        spots: Map<String, FreePlacement.Spot> = emptyMap(),
        widgetSpots: Map<Int, FreePlacement.Spot> = emptyMap(),
        change: (List<HomeItem>) -> List<HomeItem>,
    ) = save { s ->
        val pinned = s.items.map { item -> spots[item.pkg]?.let { item.copy(spot = it) } ?: item }
        s.copy(
            items = change(pinned),
            widgets = s.widgets.map { w -> widgetSpots[w.id]?.let { w.copy(spot = it) } ?: w },
        )
    }

    /** Ana sayfadaki ad ya da klasör adı; boş ad asıl ada döndürüyor. */
    fun rename(id: String, name: String) = save { s -> s.copy(items = HomeFolders.rename(s.items, id, name)) }

    /** Dağılan klasörün özel resmini döndürür; dosyasını çağıran siliyor. */
    fun dissolve(folderId: String): CustomIcon? {
        save { s -> s.copy(items = HomeFolders.dissolve(s.items, folderId)) }
        return dropFolderIcon(folderId)
    }

    fun swapInFolder(folderId: String, a: String, b: String) = save { s -> s.copy(items = HomeFolders.swap(s.items, folderId, a, b)) }

    fun setHidden(pkg: String, hide: Boolean) = save { s -> s.copy(hidden = if (hide) s.hidden + pkg else s.hidden - pkg) }

    /**
     * Bırakılan simgenin yeri; öbürleri o anda durdukları yere sabitleniyor
     * (paneldeki gibi): yoksa boşalan yere kendiliğinden kayarlardı.
     */
    fun placeAll(
        spots: Map<String, FreePlacement.Spot>,
        widgetSpots: Map<Int, FreePlacement.Spot> = emptyMap(),
    ) = save { s ->
        s.copy(
            items = s.items.map { item -> spots[item.pkg]?.let { item.copy(spot = it) } ?: item },
            widgets = s.widgets.map { w -> widgetSpots[w.id]?.let { w.copy(spot = it) } ?: w },
        )
    }

    fun addPage() = save(HomePages::addPage)

    /** Yalnız boş sayfa kalkıyor; dolu sayfada hiçbir şey değişmiyor. */
    fun removePage(page: Int) = save { HomePages.removePage(it, page) }

    fun moveToPage(pkg: String, page: Int) = save { HomePages.moveItem(it, pkg, page) }

    fun moveToPageAt(pkg: String, page: Int, spot: FreePlacement.Spot) = save { HomePages.moveItemTo(it, pkg, page, spot) }

    fun moveWidgetToPage(id: Int, page: Int) = save { HomePages.moveWidget(it, id, page) }

    fun moveWidgetToPageAt(id: Int, page: Int, spot: FreePlacement.Spot) = save { HomePages.moveWidgetTo(it, id, page, spot) }

    fun addWidget(widget: HomeWidget) = save { s ->
        if (s.widgets.any { it.id == widget.id }) s else s.copy(widgets = s.widgets + widget.copy(page = HomePages.clamp(widget.page, s.pages)))
    }

    fun removeWidget(id: Int) = save { s -> s.copy(widgets = s.widgets.filterNot { it.id == id }) }

    /** Boyutlandırma bitince yeni boy ve yer birlikte yazılıyor. */
    fun setWidgetFrame(id: Int, spot: FreePlacement.Spot, widthDp: Int, heightDp: Int) = save { s ->
        s.copy(widgets = s.widgets.map { if (it.id == id) it.copy(spot = spot, widthDp = widthDp, heightDp = heightDp) else it })
    }

    /** Sağlayıcısı kaldırılmış widget'lar; kimlikleri ayrıca sisteme geri veriliyor. */
    fun dropWidgets(ids: Set<Int>) {
        if (ids.isEmpty() || _state.value.widgets.none { it.id in ids }) return
        save { s -> s.copy(widgets = s.widgets.filterNot { it.id in ids }) }
    }

    fun setAction(pkg: String, gesture: IconGesture, action: IconAction) = save { s ->
        s.copy(
            items = HomeFolders.mapAll(s.items) { item ->
                if (item.pkg != pkg) return@mapAll item
                val map = item.actions.toMutableMap()
                if (HomeCodec.keeps(gesture, action)) map[gesture] = action else map.remove(gesture)
                item.copy(actions = map)
            },
        )
    }

    fun setIcon(dp: Int) = save { it.copy(iconDp = dp.coerceIn(ICON_RANGE.first, ICON_RANGE.last)) }

    fun setGap(dp: Int) = save { it.copy(gapDp = dp.coerceIn(GAP_RANGE.first, GAP_RANGE.last)) }

    fun setLabels(on: Boolean) = save { it.copy(labels = on) }

    fun setDrawerIcon(dp: Int) = save { it.copy(drawerIconDp = dp.coerceIn(DRAWER_ICON_RANGE.first, DRAWER_ICON_RANGE.last)) }

    fun setDrawerColumns(n: Int) = save { it.copy(drawerColumns = n.coerceIn(DRAWER_COLUMN_RANGE.first, DRAWER_COLUMN_RANGE.last)) }

    fun setWidgetCorner(dp: Int) = save { it.copy(widgetCornerDp = dp.coerceIn(WIDGET_CORNER_RANGE.first, WIDGET_CORNER_RANGE.last)) }

    fun markContactsAsked() = save { it.copy(contactsAsked = true) }

    /** Bütün yerleri unutur; geri almak için eski durumu döndürür. */
    fun resetPlaces(): LauncherState {
        val before = _state.value
        save { s -> s.copy(items = s.items.map { it.copy(spot = null) }, widgets = s.widgets.map { it.copy(spot = null) }) }
        return before
    }

    /** Sıfırlamayı geri alma; arada eklenip silinenler korunuyor. */
    fun restorePlaces(before: LauncherState) = save { s ->
        val icons = before.items.associate { it.pkg to it.spot }
        val widgets = before.widgets.associate { it.id to it.spot }
        s.copy(
            items = s.items.map { if (it.pkg in icons) it.copy(spot = icons[it.pkg]) else it },
            widgets = s.widgets.map { if (it.id in widgets) it.copy(spot = widgets[it.id]) else it },
        )
    }

    /**
     * Kaldırılmış uygulamaların simgeleri sessizce düşüyor. Kişi kısayolları
     * dokunulmadan kalıyor: kişi rehberden silinse de saklı numarayla çalışıyor.
     */
    fun prune(installed: Set<String>) {
        if (installed.isEmpty()) return
        val keep = { item: HomeItem -> item.contact != null || item.isFolder || item.isShortcut || item.pkg in installed }
        val items = _state.value.items
        if (items.all { keep(it) && it.children.all(keep) }) return
        save { s ->
            val kept = s.items.filter(keep).map { if (it.isFolder) it.copy(children = it.children.filter(keep)) else it }
            s.copy(items = HomeFolders.normalize(kept))
        }
    }
}

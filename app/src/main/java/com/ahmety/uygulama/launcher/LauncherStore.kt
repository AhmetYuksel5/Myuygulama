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

    const val DEFAULT_ICON = 52
    const val DEFAULT_GAP = 8
    val ICON_RANGE = 36..72
    val GAP_RANGE = 0..32

    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun load(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _state.value = LauncherState(
                items = HomeCodec.decode(p.getString(K_ITEMS, null)),
                widgets = WidgetCodec.decode(p.getString(K_WIDGETS, null)),
                iconDp = p.getInt(K_ICON, DEFAULT_ICON).coerceIn(ICON_RANGE.first, ICON_RANGE.last),
                gapDp = p.getInt(K_GAP, DEFAULT_GAP).coerceIn(GAP_RANGE.first, GAP_RANGE.last),
                labels = p.getBoolean(K_LABELS, true),
                contactsAsked = p.getBoolean(K_CONTACTS, false),
            )
            prefs = p
        }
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
            ?.apply()
    }

    fun setItems(items: List<HomeItem>) = save { it.copy(items = items.distinctBy(HomeItem::pkg)) }

    /** Yeni simge ilk boş yere (yeri boş bırakılınca yerleşim kendisi buluyor). */
    fun add(pkg: String) = save { s ->
        if (s.items.any { it.pkg == pkg }) s else s.copy(items = s.items + HomeItem(pkg))
    }

    /** Kişi kısayolu da ilk boş yere; aynı kişi-numara ikinci kez eklenmiyor. */
    fun addContact(contact: ContactShortcut) = save { s ->
        val item = HomeItem.ofContact(contact)
        if (s.items.any { it.pkg == item.pkg }) s else s.copy(items = s.items + item)
    }

    fun remove(pkg: String) = save { s -> s.copy(items = s.items.filterNot { it.pkg == pkg }) }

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

    fun addWidget(widget: HomeWidget) = save { s ->
        if (s.widgets.any { it.id == widget.id }) s else s.copy(widgets = s.widgets + widget)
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
            items = s.items.map { item ->
                if (item.pkg != pkg) return@map item
                val map = item.actions.toMutableMap()
                if (HomeCodec.keeps(gesture, action)) map[gesture] = action else map.remove(gesture)
                item.copy(actions = map)
            },
        )
    }

    fun setIcon(dp: Int) = save { it.copy(iconDp = dp.coerceIn(ICON_RANGE.first, ICON_RANGE.last)) }

    fun setGap(dp: Int) = save { it.copy(gapDp = dp.coerceIn(GAP_RANGE.first, GAP_RANGE.last)) }

    fun setLabels(on: Boolean) = save { it.copy(labels = on) }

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
        val keep = { item: HomeItem -> item.contact != null || item.pkg in installed }
        val items = _state.value.items
        if (items.all(keep)) return
        save { s -> s.copy(items = s.items.filter(keep)) }
    }
}

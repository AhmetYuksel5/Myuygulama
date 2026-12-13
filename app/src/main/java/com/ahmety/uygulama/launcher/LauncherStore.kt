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

    fun remove(pkg: String) = save { s -> s.copy(items = s.items.filterNot { it.pkg == pkg }) }

    /**
     * Bırakılan simgenin yeri; öbürleri o anda durdukları yere sabitleniyor
     * (paneldeki gibi): yoksa boşalan yere kendiliğinden kayarlardı.
     */
    fun placeAll(spots: Map<String, FreePlacement.Spot>) = save { s ->
        s.copy(items = s.items.map { item -> spots[item.pkg]?.let { item.copy(spot = it) } ?: item })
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

    /** Bütün yerleri unutur; geri almak için eski listeyi döndürür. */
    fun resetPlaces(): List<HomeItem> {
        val before = _state.value.items
        save { s -> s.copy(items = s.items.map { it.copy(spot = null) }) }
        return before
    }

    /** Kaldırılmış uygulamaların simgeleri sessizce düşüyor. */
    fun prune(installed: Set<String>) {
        if (installed.isEmpty()) return
        val items = _state.value.items
        if (items.all { it.pkg in installed }) return
        save { s -> s.copy(items = s.items.filter { it.pkg in installed }) }
    }
}

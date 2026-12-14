package com.ahmety.uygulama.launcher

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ana ekranın boş alanındaki hareketler; her birine ayarlardan iş seçiliyor. */
enum class HomeGesture(val key: String, val label: String) {
    UP("u", "Yukarı kaydır"),
    DOWN("n", "Aşağı kaydır"),
    LEFT("l", "Sola kaydır"),
    RIGHT("r", "Sağa kaydır"),
    DOUBLE("d", "Çift dokun"),
}

/** Bir harekete bağlanabilen işler. */
enum class HomeAction(val key: String, val label: String) {
    DRAWER("cekmece", "Uygulama çekmecesi"),
    PAGES("sayfa", "Sonraki sayfa"),
    SEARCH("ara", "Arama"),
    NOTIFICATIONS("bildirim", "Bildirimler"),
    QUICK_SETTINGS("hizli", "Hızlı ayarlar"),
    RECENTS("son", "Son uygulamalar"),
    LOCK("kilit", "Ekranı kilitle"),
    NONE("yok", "Hiçbiri"),
    ;

    companion object {
        fun of(key: String?): HomeAction? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Hareket ayarlarının kaydı. Başlatıcının büyük kaydından ayrı: yeni bir ayar
 * eklenince simge ve widget kaydının biçimine dokunmak gerekmesin.
 * Varsayılanlar: çekmece solda (parmak sağa), sağda sayfalar (parmak sola)
 * (kullanıcı 2026-12-14: "sağa kaydırınca ikinci sayfa veya sayfalar").
 */
object HomeGestureStore {
    private const val PREFS = "baslatici_hareket"

    val DEFAULTS = mapOf(
        HomeGesture.UP to HomeAction.DRAWER,
        HomeGesture.DOWN to HomeAction.SEARCH,
        HomeGesture.LEFT to HomeAction.PAGES,
        HomeGesture.RIGHT to HomeAction.DRAWER,
        HomeGesture.DOUBLE to HomeAction.LOCK,
    )

    private val _actions = MutableStateFlow(DEFAULTS)
    val actions: StateFlow<Map<HomeGesture, HomeAction>> = _actions.asStateFlow()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Okunamayan değer varsayılana düşüyor; kayıt bozulsa da hareketler çalışsın.
        _actions.value = HomeGesture.entries.associateWith { g -> HomeAction.of(p.getString(g.key, null)) ?: DEFAULTS.getValue(g) }
    }

    fun set(context: Context, gesture: HomeGesture, action: HomeAction) {
        load(context)
        _actions.value = _actions.value + (gesture to action)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(gesture.key, action.key).apply()
    }

    fun of(gesture: HomeGesture): HomeAction = _actions.value[gesture] ?: DEFAULTS.getValue(gesture)
}

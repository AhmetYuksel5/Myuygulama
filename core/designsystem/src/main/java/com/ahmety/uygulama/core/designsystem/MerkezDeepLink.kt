package com.ahmety.uygulama.core.designsystem

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Uygulamanın içindeki bir sayfayı dışarıdan açmak.
 *
 * Overlay'ler, bildirimler, widget ve TextAction "Ayarları aç" dediğinde
 * kullanıcıyı ilgili sayfaya götürmek zorunda; eskiden yol tarifi
 * yazıyorlardı ("Daha › İzinler › …"). Rota dizeleri NavHost ile aynı
 * olsun diye burada tek yerde. Hedef etkinlik sınıfına bağlanmıyoruz:
 * kit `app` modülünü göremiyor, paketin başlatma niyeti yetiyor.
 */
object MerkezDeepLink {
    const val EXTRA_ROUTE = "com.ahmety.uygulama.ROUTE"

    object Route {
        const val BOOKS = "books"
        const val VOCAB = "vocab"
        const val POCKET = "pocket"
        const val MORE = "more"
        const val HABITS = "aliskanliklar"
        const val PERMISSIONS = "permissions"
        const val SYNC = "sync"
        const val AI_KEYS = "ai"
        const val AGENT = "ekran_ajani"
        const val AGENT_NOTES = "ajan_notlari"
        const val SCREEN_ASK = "ekrana_sor"
        const val APPEARANCE = "gorunum"
        const val GESTURES = "gestures"
        const val CURSOR = "cursor"
        const val SHORTCUTS = "kisayollar"
        /** Kısayollar sayfası, "Ne eklensin?" açık: paneldeki + düğmesi. */
        const val SHORTCUTS_ADD = "kisayol_ekle"
        const val APP_SWITCH = "uygulama_gecisi"
        const val RECENTS = "son_uygulamalar"
        const val WA_CEVIRMEN = "wa_cevirmen"
        const val VOICE = "sesli_yazma"
        const val CLIPBOARD = "pano"
        const val CALLS = "aramalar"
        const val FILTER = "bildirim_suzgeci"
        const val TROUBLESHOOT = "sorun_giderme"
        const val SUBTITLES = "altyazi"
        const val UPDATE = "guncelleme"
        const val LAUNCHER = "baslatici"
        const val ADBLOCK = "reklam_engelleyici"
        const val CALL_FILTER = "arama_engelleyici"
        const val NATURE = "doga"
    }

    /**
     * Uygulamayı [route] ile açan niyet. CLEAR_TOP|SINGLE_TOP: uygulama
     * zaten açıksa yeni bir kopya açılmasın, `onNewIntent` ile aynı
     * etkinlik rotayı değiştirsin. NEW_TASK: overlay ve bildirim bir
     * etkinlik bağlamından çağırmıyor.
     */
    fun intent(context: Context, route: String): Intent {
        val base = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
        return base
            .putExtra(EXTRA_ROUTE, route)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
    }

    /**
     * Bildirim ve widget için. İstek kodu rotadan türüyor: aynı kodla iki
     * farklı rota verilirse sistem ilk niyetin ekini yeniden kullanıyor ve
     * bildirim yanlış sayfayı açıyordu.
     */
    fun pendingIntent(context: Context, route: String, requestCode: Int = route.hashCode()): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent(context, route),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Overlay'den doğrudan açmak için; arka planda başlatma yasağına takılırsa sessiz geçer. */
    fun open(context: Context, route: String) {
        runCatching { context.startActivity(intent(context, route)) }
    }
}

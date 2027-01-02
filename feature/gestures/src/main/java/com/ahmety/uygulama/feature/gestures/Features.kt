package com.ahmety.uygulama.feature.gestures

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.DrawableRes
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink.Route
import com.ahmety.uygulama.core.designsystem.R
import android.content.Context
import com.ahmety.uygulama.feature.gestures.adb.LocalAdb
import com.ahmety.uygulama.feature.gestures.wacevirmen.SettingsRepository
import com.ahmety.uygulama.feature.gestures.wacevirmen.WaCevirmen

/**
 * Aç/kapa anahtarları: Araçlar sayfasında ve yüzen butonun panelinde aynısı (kullanıcı 2027-01-02).
 * Her özelliğin kendi ayarını okuyup yazıyor, ayrı bir kopya tutmuyor.
 */
enum class Features(
    val label: String,
    @DrawableRes val icon: Int,
    private val read: (Context) -> Boolean,
    private val write: (Context, Boolean) -> Unit,
) {
    /** Çalışıp çalışmadığı hizmetin ayakta olmasından belli; başlaması bir an sürüyor. */
    ADBLOCK(
        "Reklam engelleyici", R.drawable.mz_ic_shield,
        { AdBlockDns.isOn(it) || AdBlockDns.privateDnsIsAdGuard(it) },
        { c, on -> runCatching { if (on) AdBlockDns.start(c) else AdBlockDns.stop(c) } },
    ),
    CALL_FILTER("Arama engelleyici", R.drawable.mz_ic_phone_off, { CallFilterStore(it).blocking }, { c, on -> CallFilterStore(c).isOn = on }),
    EDGES("Kenar hareketleri", R.drawable.mz_ic_edge_swipe, { GestureSettings(it).enabled }, { c, on -> GestureSettings(c).enabled = on }),
    BUTTON("Yüzen buton", R.drawable.mz_ic_floating, { QuickCursorSettings(it).enabled }, { c, on -> QuickCursorSettings(c).enabled = on }),

    /** İmleç yüzen butondan sürülüyor: açılınca buton da açılıyor. */
    CURSOR(
        "Fare imleci", R.drawable.mz_ic_cursor,
        { FeatureSwitch.CURSOR.isOn(it) && QuickCursorSettings(it).enabled },
        { c, on ->
            FeatureSwitch.CURSOR.set(c, on)
            if (on) QuickCursorSettings(c).enabled = true
        },
    ),
    LAST_APP("Önceki uygulama", R.drawable.mz_ic_swap, FeatureSwitch.LAST_APP::isOn, FeatureSwitch.LAST_APP::set),
    RECENTS(
        "Son uygulamalar paneli", R.drawable.mz_ic_cards,
        { GestureSettings(it).ownRecents },
        { c, on ->
            GestureSettings(c).ownRecents = on
            // Bağlantı açık kalırsa telefon "bağlandı / koptu" bildirimi gösteriyor.
            if (!on) LocalAdb.shutdown(c)
        },
    ),
    AGENT(
        "Ekran ajanı", R.drawable.mz_ic_agent,
        AgentSwitch::isOn,
        { c, on ->
            AgentSwitch.set(c, on)
            if (on) AgentScheduler.rearmAll(c)
        },
    ),
    ASK("Ekrana sor", R.drawable.mz_ic_question, FeatureSwitch.ASK_SCREEN::isOn, FeatureSwitch.ASK_SCREEN::set),
    VOICE("Sesli yazma", R.drawable.mz_ic_mic, { voice(it).getBoolean(VoiceTyping.KEY_ENABLED, true) }, { c, on -> voice(c).edit().putBoolean(VoiceTyping.KEY_ENABLED, on).apply() }),
    WHATSAPP("WhatsApp özellikleri", R.drawable.mz_ic_translate, { c -> WHATSAPP_PARTS.any { it.read(c) } }, { c, on -> switchParts(c, "whatsapp", WHATSAPP_PARTS, on) }),
    CALLS("Arama kartları", R.drawable.mz_ic_call_card, { c -> CALL_PARTS.any { it.read(c) } }, { c, on -> switchParts(c, "aramalar", CALL_PARTS, on) }),
    NOTIFICATIONS(
        "Bildirim engelleyici", R.drawable.mz_ic_bell,
        { FeatureSwitch.NOTIFICATIONS.isOn(it) && NotificationFilterStore.isEnabled(it) },
        FeatureSwitch.NOTIFICATIONS::set,
    ),
    CLIPBOARD("Pano", R.drawable.mz_ic_clipboard, { c -> CLIP_PARTS.any { it.read(c) } }, { c, on -> switchParts(c, "pano", CLIP_PARTS, on) }),
    CALENDAR("Takvim bildirimi", R.drawable.mz_ic_calendar, { calendar?.read?.invoke(it) == true }, { c, on -> calendar?.write?.invoke(c, on) }),
    LAUNCHER("Başlatıcı", R.drawable.mz_ic_apps, { launcher?.read?.invoke(it) == true }, { c, on -> launcher?.write?.invoke(c, on) });

    fun isOn(context: Context): Boolean = read(context)

    fun set(context: Context, on: Boolean) = write(context, on)

    /** Paneldeki simgenin altına sığan kısa ad; uzunu "Reklam e…" diye kesiliyordu. */
    val short: String
        get() = when (this) {
            ADBLOCK -> "Reklamsız"
            CALL_FILTER -> "Engelleyici"
            NOTIFICATIONS -> "Bild. engeli"
            EDGES -> "Kenarlar"
            LAST_APP -> "Önceki"
            RECENTS -> "Son uyg."
            AGENT -> "Ajan"
            VOICE -> "Sesli yazı"
            WHATSAPP -> "WhatsApp"
            CALLS -> "Aramalar"
            CALENDAR -> "Takvim"
            else -> label
        }

    /**
     * Panelden değiştirilemiyorsa gidilecek sayfa: telefonun bir kerelik onayı ya da bir ayarı
     * gerekiyor ve onu yalnız bir ekran sorabiliyor. Doğrudan değişebiliyorsa null.
     */
    internal fun pageFor(context: Context, on: Boolean): String? = when (this) {
        ADBLOCK -> Route.ADBLOCK.takeIf {
            AdBlockDns.privateDnsHost(context) != null || (on && AdBlockDns.consentIntent(context) != null)
        }
        CALL_FILTER -> Route.CALL_FILTER.takeIf { on && !CallFilterStore.isEnabled(context) }
        NOTIFICATIONS -> Route.FILTER.takeIf { on && !NotificationFilterStore.isEnabled(context) }
        CALENDAR -> Route.PERMISSIONS.takeIf {
            on && Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        }
        else -> null
    }

    /** Kodu uygulama modülünde olan özelliğin ayarı; uygulama açılırken bağlanıyor. */
    class Hook(val read: (Context) -> Boolean, val write: (Context, Boolean) -> Unit)

    companion object {
        var calendar: Hook? = null
        var launcher: Hook? = null

        /** Panele konabilenler. Yüzen butonun kendisi yok: kapatınca geri açacak panel de gidiyor. */
        val forPanel: List<Features> get() = entries - BUTTON - LAUNCHER

        fun of(id: String): Features? = entries.firstOrNull { it.name == id }
    }
}

/** Birden çok anahtarı olan sayfanın bir parçası; [first]: hiç açık parça yokken açılınca bu da açılsın mı. */
internal class Part(val id: String, val first: Boolean, val read: (Context) -> Boolean, val write: (Context, Boolean) -> Unit)

private fun voice(c: Context) = c.getSharedPreferences(VoiceTyping.PREFS, Context.MODE_PRIVATE)

private val WHATSAPP_PARTS = listOf(
    Part("kopyala", true, WhatsAppMessageBar::copyEnabled, WhatsAppMessageBar::setCopyEnabled),
    Part("duzenle", true, WhatsAppMessageBar::editEnabled, WhatsAppMessageBar::setEditEnabled),
    Part("cevir", false, { SettingsRepository(it).isAssistantActive() }) { c, on ->
        SettingsRepository(c).saveAssistantActive(on)
        WaCevirmen.syncActiveState(on)
    },
)

private val CALL_PARTS = listOf(
    Part("gelen", true, CallButtons::isEnabled, CallButtons::setEnabled),
    Part("suren", true, InCallBar::isEnabled, InCallBar::setEnabled),
    Part("biten", true, AfterCall::isEnabled, AfterCall::setEnabled),
)

private val CLIP_PARTS = listOf(
    Part("gecmis", true, ClipboardStore::isEnabled, ClipboardStore::setEnabled),
    Part("dugme", false, { voice(it).getBoolean(VoiceTyping.KEY_CLIPBOARD_BUTTON, false) }) { c, on ->
        voice(c).edit().putBoolean(VoiceTyping.KEY_CLIPBOARD_BUTTON, on).apply()
    },
)

/** Kapatırken açık parçalar not ediliyor; yeniden açınca hepsi değil, yalnız onlar geri geliyor. */
private fun switchParts(context: Context, key: String, parts: List<Part>, on: Boolean) {
    val memory = context.getSharedPreferences("araclar_anahtarlari", Context.MODE_PRIVATE)
    if (on) {
        val restore = partsToRestore(memory.getStringSet(key, null), parts.filter { it.first }.map { it.id })
        parts.filter { it.id in restore }.forEach { it.write(context, true) }
    } else {
        memory.edit().putStringSet(key, parts.filter { it.read(context) }.map { it.id }.toSet()).apply()
        parts.forEach { it.write(context, false) }
    }
}

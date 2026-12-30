package com.ahmety.uygulama.ui.more

import android.content.Context
import com.ahmety.uygulama.feature.gestures.AfterCall
import com.ahmety.uygulama.feature.gestures.AgentScheduler
import com.ahmety.uygulama.feature.gestures.AgentSwitch
import com.ahmety.uygulama.feature.gestures.CallButtons
import com.ahmety.uygulama.feature.gestures.ClipboardStore
import com.ahmety.uygulama.feature.gestures.FeatureSwitch
import com.ahmety.uygulama.feature.gestures.GestureSettings
import com.ahmety.uygulama.feature.gestures.InCallBar
import com.ahmety.uygulama.feature.gestures.NotificationFilterStore
import com.ahmety.uygulama.feature.gestures.QuickCursorSettings
import com.ahmety.uygulama.feature.gestures.VoiceTyping
import com.ahmety.uygulama.feature.gestures.WhatsAppMessageBar
import com.ahmety.uygulama.feature.gestures.adb.LocalAdb
import com.ahmety.uygulama.feature.gestures.wacevirmen.SettingsRepository
import com.ahmety.uygulama.feature.gestures.wacevirmen.WaCevirmen
import com.ahmety.uygulama.launcher.LauncherIcon

/** Araçlar sayfasındaki anahtarlar: her özelliğin kendi ayarını okuyup yazıyor, ayrı bir kopya tutmuyor. */
internal enum class Features(private val read: (Context) -> Boolean, private val write: (Context, Boolean) -> Unit) {
    EDGES({ GestureSettings(it).enabled }, { c, on -> GestureSettings(c).enabled = on }),
    BUTTON({ QuickCursorSettings(it).enabled }, { c, on -> QuickCursorSettings(c).enabled = on }),

    /** İmleç yüzen butondan sürülüyor: açılınca buton da açılıyor. */
    CURSOR(
        { FeatureSwitch.CURSOR.isOn(it) && QuickCursorSettings(it).enabled },
        { c, on ->
            FeatureSwitch.CURSOR.set(c, on)
            if (on) QuickCursorSettings(c).enabled = true
        },
    ),
    LAST_APP(FeatureSwitch.LAST_APP::isOn, FeatureSwitch.LAST_APP::set),
    RECENTS(
        { GestureSettings(it).ownRecents },
        { c, on ->
            GestureSettings(c).ownRecents = on
            // Bağlantı açık kalırsa telefon "bağlandı / koptu" bildirimi gösteriyor.
            if (!on) LocalAdb.shutdown(c)
        },
    ),
    AGENT(
        AgentSwitch::isOn,
        { c, on ->
            AgentSwitch.set(c, on)
            if (on) AgentScheduler.rearmAll(c)
        },
    ),
    ASK(FeatureSwitch.ASK_SCREEN::isOn, FeatureSwitch.ASK_SCREEN::set),
    VOICE({ voice(it).getBoolean(VoiceTyping.KEY_ENABLED, true) }, { c, on -> voice(c).edit().putBoolean(VoiceTyping.KEY_ENABLED, on).apply() }),
    WHATSAPP({ c -> WHATSAPP_PARTS.any { it.read(c) } }, { c, on -> switchParts(c, "whatsapp", WHATSAPP_PARTS, on) }),
    CALLS({ c -> CALL_PARTS.any { it.read(c) } }, { c, on -> switchParts(c, "aramalar", CALL_PARTS, on) }),
    NOTIFICATIONS(
        { FeatureSwitch.NOTIFICATIONS.isOn(it) && NotificationFilterStore.isEnabled(it) },
        FeatureSwitch.NOTIFICATIONS::set,
    ),
    CLIPBOARD({ c -> CLIP_PARTS.any { it.read(c) } }, { c, on -> switchParts(c, "pano", CLIP_PARTS, on) }),
    LAUNCHER(LauncherIcon::isOn, LauncherIcon::set);

    fun isOn(context: Context): Boolean = read(context)

    fun set(context: Context, on: Boolean) = write(context, on)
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

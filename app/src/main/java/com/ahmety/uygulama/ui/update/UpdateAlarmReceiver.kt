package com.ahmety.uygulama.ui.update

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ahmety.uygulama.feature.gestures.AdBlockDns
import com.ahmety.uygulama.takvim.TakvimBildirimi
import java.util.Calendar

/**
 * Güncelleme denetimi: günde bir kez (öğlen civarı) ve MyUygulama'nın bir
 * özelliği kullanıldığında (feature/gestures modülündeki UpdatePing bu alıcıya
 * sınıf adıyla yayın gönderiyor). Yeni sürüm varsa ya sormadan kuruluyor ya da
 * bildirim düşüyor.
 *
 * Uygulama hiç açılmasa da bildirim gelsin istendi, ama sık denetim değil:
 * önceki 6 saatlik alarm fazla bulunmuştu. Adı o alarmdan kalma; aynı
 * PendingIntent'le kurulduğu için eski alarmın yerine geçiyor.
 */
class UpdateAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        UpdateChecker(context.applicationContext).updateInBackground()
    }

    companion object {
        /** Süreç her başladığında; aynı alarm üst üste kurulmuyor, yerine geçiyor. */
        fun scheduleDaily(context: Context) {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            val pending = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, UpdateAlarmReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val noon = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 30)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            runCatching {
                // Tam saat gerekmiyor: telefon uyanıkken o civarda bakılması yetiyor.
                manager.setInexactRepeating(AlarmManager.RTC, noon.timeInMillis, AlarmManager.INTERVAL_DAY, pending)
            }
        }
    }
}

/**
 * Uygulama güncellendi. Android eski sürümü kapatırken takvim bildirimini ve
 * reklam engelleyiciyi de götürüyor, anahtarları ise açık görünmeye devam
 * ediyordu; açık olanlar burada geri geliyor.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // "Güncellendi" bildirimi yok (kullanıcı 2026-12-20: "bildirim gelmesin"); sessiz
        // kurulumun kaydı yalnız temizleniyor.
        context.getSharedPreferences(UpdateChecker.CACHE_PREFS, Context.MODE_PRIVATE)
            .edit().remove("silent_code").apply()
        UpdateChecker.deleteApks(context)
        if (TakvimBildirimi.acikMi(context)) TakvimBildirimi.goster(context)
        AdBlockDns.resumeAfterBoot(context)
    }
}

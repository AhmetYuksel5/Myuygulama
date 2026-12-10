package com.ahmety.uygulama.ui.update

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
 * Uygulama güncellendi. Güncellemeyi MyUygulama arka planda kendisi
 * kurduysa kullanıcı fark etmiyordu; "güncellendi" bildirimi düşüyor. Elle
 * kurulan güncellemede bildirim yok.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val checker = UpdateChecker(context.applicationContext)
        val prefs = context.getSharedPreferences(UpdateChecker.CACHE_PREFS, Context.MODE_PRIVATE)
        val silent = prefs.getLong("silent_code", 0L)
        if (silent != 0L && silent == checker.currentVersionCode() && UpdateChecker.autoUpdate(context)) {
            InstallResultReceiver.notifyUpdated(context, checker.currentVersionName())
        }
        prefs.edit().remove("silent_code").apply()
    }
}

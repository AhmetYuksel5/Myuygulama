package com.ahmety.uygulama

import android.app.Application
import com.ahmety.uygulama.ui.update.UpdateAlarmReceiver
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MerkezApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Uygulama açılmasa da günde bir kez güncelleme denetimi (öğlen civarı).
        UpdateAlarmReceiver.scheduleDaily(this)
        com.ahmety.uygulama.launcher.LauncherIcon.migrate(this)
        // Yüzen butonun paneli takvim barını göstersin; takvimin kodu bu modülde.
        com.ahmety.uygulama.feature.gestures.PanelWidgets.calendarView = { com.ahmety.uygulama.takvim.TakvimBildirimi.ayGorunumu(it) }
        // Aç/kapa anahtarları panelde de var; bu ikisinin kodu bu modülde.
        com.ahmety.uygulama.feature.gestures.Features.calendar = com.ahmety.uygulama.feature.gestures.Features.Hook(
            com.ahmety.uygulama.takvim.TakvimBildirimi::acikMi, com.ahmety.uygulama.takvim.TakvimBildirimi::ayarla,
        )
        com.ahmety.uygulama.feature.gestures.Features.launcher = com.ahmety.uygulama.feature.gestures.Features.Hook(
            com.ahmety.uygulama.launcher.LauncherIcon::isOn, com.ahmety.uygulama.launcher.LauncherIcon::set,
        )
    }
}

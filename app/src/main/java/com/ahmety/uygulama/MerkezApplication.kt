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
    }
}

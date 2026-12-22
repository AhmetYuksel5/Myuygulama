package com.ahmety.uygulama.feature.gestures

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ahmety.uygulama.core.designsystem.MerkezNotifier
import com.ahmety.uygulama.core.designsystem.R

/**
 * Sesli yazma kaydı sürerken açık duran ön plan hizmeti.
 *
 * Kaydı kendisi yapmıyor; yalnız varlığı yetiyor. Android, ekranda
 * görünmeyen bir uygulamanın mikrofonu dinlemesine ancak böyle bildirimli
 * bir hizmet varken izin veriyor. Yoksa kayıt hata vermeden sessiz çıkıyor.
 *
 * Bildirim öteki bildirimlerle aynı aileden (MerkezNotifier): marka simgesi
 * ve rengi, kanal kimliği eskisiyle aynı ki ikinci bir "Sesli yazma"
 * kanalı açılmasın.
 */
class VoiceRecordService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_FINISH) {
            // Bildirimdeki "Bitir": mikrofona dokunmakla aynı yol. Kayıt
            // bitince VoiceTyping hizmeti kendisi durduruyor.
            if (!VoiceTyping.finishActive()) stopSelf()
            return START_NOT_STICKY
        }
        val finish = PendingIntent.getService(
            this,
            ID,
            Intent(this, VoiceRecordService::class.java).setAction(ACTION_FINISH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = MerkezNotifier.builder(this, MerkezNotifier.Kind.VOICE)
            .setContentTitle("Dinleniyor")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .addAction(NotificationCompat.Action(R.drawable.mz_ic_stop, "Bitir", finish))
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(ID, notification)
            }
        }.onFailure { stopSelf() }
        starting = false
        // Kayıt, hizmet daha başlamadan bitmişti (mikrofon açılamadı, hemen iptal edildi).
        if (stopWhenStarted) {
            stopWhenStarted = false
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val ID = 4107
        private const val ACTION_FINISH = "com.ahmety.uygulama.SESLI_YAZMA_BITIR"

        // Başlatma istendi ama startForeground daha çağrılmadı. Hizmet bu aralıkta
        // durdurulursa Android bütün süreci (erişilebilirlik hizmetiyle birlikte)
        // çökertiyor; durdurma isteği not edilip başladıktan sonra uygulanıyor.
        // İkisine de yalnız ana iş parçacığından dokunuluyor.
        private var starting = false
        private var stopWhenStarted = false

        fun start(context: Context) {
            stopWhenStarted = false
            // Başlatılamazsa kayıt yine denenir; ses gelmezse kullanıcıya
            // söyleniyor.
            starting = runCatching {
                context.startForegroundService(Intent(context, VoiceRecordService::class.java))
            }.isSuccess
        }

        fun stop(context: Context) {
            if (starting) {
                stopWhenStarted = true
                return
            }
            runCatching { context.stopService(Intent(context, VoiceRecordService::class.java)) }
        }
    }
}

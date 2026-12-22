package com.ahmety.uygulama.feature.gestures.adb

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle
import java.util.concurrent.Executors

/**
 * Eşleştirme akışı: kod bildirimden yazılıyor.
 *
 * Kodu gösteren pencere Ayarlar'da açıkken başka uygulamaya geçilirse kapanıyor
 * ve kod geçersiz oluyor. Bildirim perdesi pencereyi kapatmıyor; kod oradan
 * yazılınca eşleşme pencere açıkken yapılabiliyor (Shizuku da böyle yapıyor).
 */
object AdbPairing {

    private const val CHANNEL = "adb_eslestirme"
    private const val NOTIFICATION_ID = 7341
    internal const val KEY_CODE = "kod"
    internal const val ACTION_PAIR = "com.ahmety.uygulama.ADB_ESLES"

    /** Bildirimi koyar ve kablosuz hata ayıklama ekranını açar. */
    fun start(context: Context) {
        if (!canNotify(context)) return
        notify(context, "Eşleştirme kodunu yaz", withInput = true, text = "Kablosuz hata ayıklama › Eşleştirme koduyla cihaz eşle")
        openWirelessDebugging(context)
    }

    /**
     * Eşleşmiş telefonda satıra basılınca: bağlantıyı dener, sonucu bildirimde
     * gösterir. Bağlanamazsa yeniden eşleşme yolu açılıyor.
     */
    fun check(context: Context) {
        if (!canNotify(context)) return
        val app = context.applicationContext
        notify(app, "Bağlanılıyor…", withInput = false)
        checker.execute {
            if (LocalAdb.check(app)) {
                notify(app, "Bağlantı tamam", withInput = false)
            } else {
                notify(app, "Bağlanılamadı", withInput = true, text = LocalAdb.lastError.ifBlank { null })
                openWirelessDebugging(app)
            }
        }
    }

    /**
     * Kod yalnız bildirimden yazılabiliyor, sonuç da orada görünüyor. Bildirimler kapalıyken
     * basınca hiçbir şey olmuyor gibi duruyordu; izin ekranı açılıyor.
     */
    private fun canNotify(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        val blocked = manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        if (manager.areNotificationsEnabled() && !blocked) return true
        OverlayStyle.toast(context, "Önce bildirimlere izin ver")
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        return false
    }

    private val checker = java.util.concurrent.Executors.newSingleThreadExecutor()

    internal fun notify(context: Context, title: String, withInput: Boolean, text: String? = null) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Kablosuz hata ayıklama", NotificationManager.IMPORTANCE_HIGH),
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.mz_ic_phone)
            .setContentTitle(title)
            .setOnlyAlertOnce(false)
            .setAutoCancel(!withInput)
        if (text != null) builder.setContentText(text)
        if (withInput) {
            val input = RemoteInput.Builder(KEY_CODE).setLabel("Altı haneli kod").build()
            val intent = Intent(context, AdbPairingReceiver::class.java).setAction(ACTION_PAIR)
            val pending = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.mz_ic_phone, "Kodu yaz", pending)
                    .addRemoteInput(input)
                    .build(),
            )
        }
        runCatching { manager.notify(NOTIFICATION_ID, builder.build()) }
    }

    /**
     * Geliştirici seçeneklerinde kablosuz hata ayıklama satırına gider.
     * Geliştirici seçenekleri hiç açılmamışsa o ekran yok; o zaman "Telefon
     * hakkında" açılıyor (yapı numarasına yedi kez dokunmak gerekiyor).
     */
    private fun openWirelessDebugging(context: Context) {
        val developer = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val enabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val intent = if (enabled) {
            developer
        } else {
            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

/** Bildirimden gelen kodla eşleşir; sonucu aynı bildirimde gösterir. */
class AdbPairingReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AdbPairing.ACTION_PAIR) return
        val code = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(AdbPairing.KEY_CODE)
            ?.toString()
            ?.filter(Char::isDigit)
            .orEmpty()
        Log.i(TAG, "kod geldi: ${code.length} hane")
        if (code.isEmpty()) {
            AdbPairing.notify(context, "Eşleştirme kodunu yaz", withInput = true)
            return
        }
        AdbPairing.notify(context, "Eşleşiliyor…", withInput = false)
        val app = context.applicationContext
        // goAsync kullanılmıyor: bildirimden gelen yayına Android 10 sn tanıyor,
        // eşleşme + bağlanma + izin bunu aşınca uygulama "yanıt vermiyor"
        // sayılıp öldürülüyordu (sanal telefonda görüldü). Alıcı hemen bitiyor,
        // iş süreç içinde sürüyor; süreç çoğu zaman erişilebilirlik servisiyle
        // zaten ayakta.
        worker.execute {
            LocalAdb.pair(app, code)
                .onSuccess { AdbPairing.notify(app, "Eşleşme tamam", withInput = false) }
                .onFailure {
                    Log.w(TAG, "eşleşme olmadı", it)
                    AdbPairing.notify(
                        app,
                        "Eşleşme olmadı",
                        withInput = true,
                        text = it.message ?: "Yeni kod alıp tekrar dene.",
                    )
                }
        }
    }

    private companion object {
        const val TAG = "AdbEslestirme"
        val worker = Executors.newSingleThreadExecutor()
    }
}

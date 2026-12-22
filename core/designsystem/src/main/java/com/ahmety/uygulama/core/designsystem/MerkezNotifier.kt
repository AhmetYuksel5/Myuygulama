package com.ahmety.uygulama.core.designsystem

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Bütün bildirimlerin tek kapısı.
 *
 * Her özellik kendi bildirimini kendisi kuruyordu: biri sistem simgesiyle,
 * biri renksiz, biri dokununca hiçbir yere gitmeden. Burada simge, marka
 * rengi, kanal ve dokununca açılacak sayfa tek seferde veriliyor.
 *
 * Kanal kimlikleri bilerek eskileriyle aynı: kimlik değişirse Android yeni
 * bir kanal açar ve kullanıcının eskisinde yaptığı ses/önem ayarı kaybolur.
 * Yalnız görünen ad güncelleniyor; `createNotificationChannel` var olan
 * kanalın adını değiştirebiliyor, önemini değiştiremiyor.
 */
object MerkezNotifier {

    enum class Kind(
        val channelId: String,
        val channelName: String,
        val importance: Int,
        @DrawableRes val smallIcon: Int,
    ) {
        UPDATE("guncelleme", "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT, R.drawable.mz_stat_update),

        // Kimlik TakvimBildirimi.CHANNEL_ID ile aynı olmalı; kit app'i
        // göremediği için değer burada elle tekrarlanıyor.
        CALENDAR("takvim_v4", "Takvim", NotificationManager.IMPORTANCE_MIN, R.drawable.mz_stat_calendar),
        EDGE("erisilebilirlik_bekcisi", "Kenar ve imleç uyarıları", NotificationManager.IMPORTANCE_HIGH, R.drawable.mz_stat_warning),
        AGENT("ajan_zamanlayici", "Zamanlanmış görevler", NotificationManager.IMPORTANCE_DEFAULT, R.drawable.mz_stat_agent),
        VOICE("sesli_yazma", "Sesli yazma", NotificationManager.IMPORTANCE_LOW, R.drawable.mz_stat_mic),
    }

    fun ensureChannel(context: Context, kind: Kind) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(kind.channelId, kind.channelName, kind.importance).apply {
            // Sessiz türler (takvim, sesli yazma) titreşip ses çıkarmasın:
            // ikisi de sürekli duran bildirim, uyarı değil.
            if (kind.importance <= NotificationManager.IMPORTANCE_LOW) {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        }
        runCatching { manager.createNotificationChannel(channel) }
    }

    /** Simge, marka rengi ve kanal hazır; dokununca kendiliğinden kapanır. */
    fun builder(context: Context, kind: Kind): NotificationCompat.Builder {
        ensureChannel(context, kind)
        return NotificationCompat.Builder(context, kind.channelId)
            .setSmallIcon(kind.smallIcon)
            // Uygulamanın kendi vurgusu: bildirim sabit mor geliyordu, temada olmayan bir renk.
            .setColor(overlayThemeColors(context, systemDark = false).accent)
            .setAutoCancel(true)
    }

    /**
     * Gönderir. [route] verilirse dokununca o sayfa açılır; [contentIntent]
     * verilirse o önceliklidir (ör. kurulum ekranı). Bildirim izni yoksa
     * sessizce geçer: izin istemek çağıranın değil İzinler sayfasının işi.
     */
    fun post(
        context: Context,
        kind: Kind,
        id: Int,
        title: String,
        text: String,
        route: String?,
        bigText: String? = null,
        ongoing: Boolean = false,
        tag: String? = null,
        actions: List<NotificationCompat.Action> = emptyList(),
        contentIntent: PendingIntent? = null,
        /** Aynı bildirim perdede dururken yenisi gelirse yine ses çıkarsın mı (tekrarlanan görev). */
        alertAgain: Boolean = false,
    ) {
        val builder = builder(context, kind)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(!alertAgain)
        if (bigText != null) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
        }
        val tap = contentIntent ?: route?.let { MerkezDeepLink.pendingIntent(context, it) }
        if (tap != null) builder.setContentIntent(tap)
        actions.forEach { builder.addAction(it) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching { NotificationManagerCompat.from(context).notify(tag, id, builder.build()) }
    }

    fun cancel(context: Context, id: Int, tag: String? = null) {
        NotificationManagerCompat.from(context).cancel(tag, id)
    }
}

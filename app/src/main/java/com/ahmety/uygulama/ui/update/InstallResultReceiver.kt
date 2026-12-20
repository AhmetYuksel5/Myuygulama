package com.ahmety.uygulama.ui.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.MerkezNotifier
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Kurulum oturumunun sonucu. Android onay isterse (ilk güncelleme ya da
 * telefon sorarsa): düğmeye basılarak başladıysa onay ekranı hemen açılıyor;
 * arka plan güncellemesiyse bildirim düşüyor, dokununca açılıyor.
 *
 * Bütün güncelleme bildirimleri MerkezNotifier'dan geçiyor: aynı kanal
 * ("guncelleme") ve aynı kimlik (8), ama marka simgesi ve dokununca
 * güncelleme penceresini açan bağlantıyla. Başlıkta uygulama adı yok;
 * bildirim zaten uygulamanın adıyla geliyor.
 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val background = intent.getBooleanExtra(EXTRA_BACKGROUND, false)
        val version = intent.getStringExtra(EXTRA_VERSION)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        // Açık pencere "Kuruluyor…"da takılı kalmasın: sonucu görünüm modeline
        // de duyuruyoruz. Uygulama kapalıysa dinleyen yok, kaybolması sorun değil.
        _results.tryEmit(status)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                } ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // Arka plandaki kurulum onay isterse bildirim yok; uygulama açılınca pencere soruyor.
                if (!background) {
                    runCatching { context.startActivity(confirm) }
                        .onFailure { notifyReady(context, confirm, version) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            // Kullanıcı onay ekranında "İptal"e bastı: bilerek vazgeçti,
            // "kurulamadı" bildirimi yanlış olur.
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            // Eskiden Toast'tı: ekrana bakmayan kullanıcı hiç görmüyordu ve
            // yeniden denemenin yolu yoktu. Bildirim pencereyi geri açıyor.
            // Arka plan kurulumunda bildirim yok: bir sonraki denemede
            // "Yeni sürüm var" zaten düşüyor, iki uyarı üst üste binmesin.
            else -> if (!background) {
                MerkezNotifier.post(
                    context = context,
                    kind = MerkezNotifier.Kind.UPDATE,
                    id = NOTIFICATION_ID,
                    title = "Güncelleme kurulamadı",
                    text = "Yeniden denemek için dokun.",
                    route = MerkezDeepLink.Route.UPDATE,
                )
            }
        }
    }

    /** Onay bekleyen kurulum: dokununca sistemin kurulum onayı açılıyor. */
    private fun notifyReady(context: Context, confirm: Intent, version: String?) {
        val open = PendingIntent.getActivity(
            context,
            0,
            confirm,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        MerkezNotifier.post(
            context = context,
            kind = MerkezNotifier.Kind.UPDATE,
            id = NOTIFICATION_ID,
            title = if (version.isNullOrBlank()) "Güncelleme hazır" else "Güncelleme hazır: $version",
            text = "Kurmak için dokun.",
            route = null,
            contentIntent = open,
        )
    }

    companion object {
        private val _results = MutableSharedFlow<Int>(extraBufferCapacity = 4)

        /** Kurulum oturumlarının sonuç kodları (PackageInstaller.STATUS_*). */
        val results: SharedFlow<Int> = _results.asSharedFlow()

        /**
         * Kurulum oturumu açılamadığında ya da kurma izni yokken: dokununca
         * uygulamayı güncelleme penceresiyle açan bildirim.
         */
        fun notifyAvailable(context: Context, versionName: String) {
            MerkezNotifier.post(
                context = context,
                kind = MerkezNotifier.Kind.UPDATE,
                id = NOTIFICATION_ID,
                title = "Yeni sürüm var: $versionName",
                text = "Kurmak için dokun.",
                route = MerkezDeepLink.Route.UPDATE,
            )
        }

        /**
         * Arka planda sessizce kurulan güncellemeden sonra. Metin, sürüm
         * notunun ilk maddesi: "güncellendi" tek başına neyin değiştiğini
         * söylemiyordu. Önbellekteki not başka bir sürümünse genel cümle.
         */
        fun notifyUpdated(context: Context, versionName: String) {
            MerkezNotifier.post(
                context = context,
                kind = MerkezNotifier.Kind.UPDATE,
                id = NOTIFICATION_ID,
                title = "Güncellendi: $versionName",
                text = installedHighlight(context) ?: "Yeni sürüm kuruldu.",
                route = MerkezDeepLink.Route.UPDATE,
            )
        }

        /** Kurulu sürümün önbellekteki notundan ilk madde, noktayla biten tek cümle. */
        private fun installedHighlight(context: Context): String? {
            val prefs = context.getSharedPreferences(UpdateChecker.CACHE_PREFS, Context.MODE_PRIVATE)
            val cachedCode = prefs.getLong("code", 0L)
            val installed = UpdateChecker(context.applicationContext).currentVersionCode()
            if (cachedCode == 0L || cachedCode != installed) return null
            val first = firstReleaseNote(prefs.getString("notes", null).orEmpty()) ?: return null
            return if (first.endsWith('.') || first.endsWith('!') || first.endsWith('?')) first else "$first."
        }

        const val EXTRA_BACKGROUND = "arkaplan"

        /** Kurulan sürümün adı; bildirim başlığında gösteriliyor. */
        const val EXTRA_VERSION = "surum"

        // Kimlik eskisiyle aynı: değişirse eski bildirim silinmeden yenisi
        // yanına düşerdi.
        private const val NOTIFICATION_ID = 8
    }
}

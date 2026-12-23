package com.ahmety.uygulama.takvim

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ahmety.uygulama.R
import com.ahmety.uygulama.core.designsystem.MerkezNotifier
import java.time.LocalDate
import java.time.ZoneId
import java.time.YearMonth

/**
 * Bildirim çubuğunda duran ay takvimi.
 *
 * Sürekli açık kalıyor ve uygulamayı açmadan bakılabiliyor. Görünüm
 * Compose değil `RemoteViews`: bildirimi sistem kendi sürecinde çiziyor,
 * oraya yalnızca XML düzenler ve sınırlı bir görünüm kümesi geçebiliyor.
 *
 * Gösterilen ay bir kayma olarak saklanıyor (bugünün ayına göre kaç ay
 * ileri/geri). Mutlak tarih saklasaydık ay dönünce takvim geçmişte kalırdı.
 */
object TakvimBildirimi {

    /**
     * Kanal kimliği sürüm taşıyor.
     *
     * Bir kanalın önem düzeyi kurulduktan sonra değiştirilemiyor — ne
     * yükseltilebiliyor ne düşürülebiliyor, o ayar artık kullanıcıya ait ve
     * sistem uygulamanın değiştirmesini yok sayıyor. Düzeyi değiştirmenin
     * tek yolu yeni bir kanal açmak. Eskiler siliniyor ki ayarlarda üst
     * üste "Takvim" satırları birikmesin.
     *
     * Bir tur sırayı yükseltmeyi denedik (varsayılan önem, çubuğun üstü);
     * telefonun bildirimi kendiliğinden açık göstermesini sağlamadı ve
     * karşılığında durum çubuğunda simge bıraktı. Geri alındı; şimdi tam
     * tersi yönde, en düşük öneme çekildi.
     *
     * Kanalı artık MerkezNotifier.Kind.CALENDAR kuruyor; oradaki kimlik
     * bununla aynı olmalı (kit app modülünü göremediği için elle tekrar).
     */
    @Suppress("unused")
    private const val CHANNEL_ID = "takvim_v4"
    private val ESKI_CHANNEL_IDS = listOf("takvim", "takvim_v2", "takvim_v3")
    private const val NOTIFICATION_ID = 4201
    private const val PREFS = "merkez_takvim"
    private const val KEY_KAYMA = "ay_kaymasi"

    /** Kaymanın yazıldığı gün: ertesi gün takvim yeniden bugünden başlıyor. */
    private const val KEY_KAYMA_GUNU = "ay_kaymasi_gunu"
    private const val KEY_ACIK = "acik"

    const val ACTION_GERI = "com.ahmety.uygulama.TAKVIM_GERI"
    const val ACTION_ILERI = "com.ahmety.uygulama.TAKVIM_ILERI"
    const val ACTION_BUGUN = "com.ahmety.uygulama.TAKVIM_BUGUN"

    /** Gece yarısı: gösterilen ay bugüne dönsün, daire doğru güne kaysın. */
    const val ACTION_GUN_DONDU = "com.ahmety.uygulama.TAKVIM_GUN_DONDU"

    private val GUNLER = listOf(
        "Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar",
    )

    private val AYLAR = listOf(
        "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
        "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
    )

    fun acikMi(context: Context): Boolean = prefs(context).getBoolean(KEY_ACIK, false)

    fun ayarla(context: Context, acik: Boolean) {
        prefs(context).edit().putBoolean(KEY_ACIK, acik).apply()
        if (acik) goster(context) else kaldir(context)
    }

    /** Gösterilen ayı [delta] kadar kaydırır; sıfır verilirse bugüne döner. */
    fun kaydir(context: Context, delta: Int) {
        val yeni = if (delta == 0) 0 else kayma(context) + delta
        prefs(context).edit()
            .putInt(KEY_KAYMA, yeni)
            .putLong(KEY_KAYMA_GUNU, LocalDate.now().toEpochDay())
            .apply()
        // Bildirim kapalıyken de oklar yüzen butonun panelindeki takvimi çeviriyor;
        // bildirim yalnız açıksa yenileniyor.
        if (acikMi(context)) goster(context)
        com.ahmety.uygulama.feature.gestures.PanelWidgets.calendarChanged()
    }

    /**
     * Bugün geçerli kayma. Gece yarısı alarmı yalnız bildirim açıkken kurulu;
     * kapalıyken paneldeki takvim bir kez çevrilen ayda günlerce kalıyordu.
     */
    private fun kayma(context: Context): Int {
        val store = prefs(context)
        return gecerliKayma(
            kayma = store.getInt(KEY_KAYMA, 0),
            yazildigiGun = store.getLong(KEY_KAYMA_GUNU, Long.MIN_VALUE),
            bugun = LocalDate.now().toEpochDay(),
        )
    }

    fun kaldir(context: Context) {
        alarmIptal(context)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /**
     * Gece yarısı tetiklenen yenileme.
     *
     * İki işi birden görüyor: gösterilen ayı bugüne döndürüyor ve bugünün
     * dairesini doğru güne kaydırıyor. Olmasaydı bir kez ileri sarıp
     * bıraktığın ay orada kalır, sabah baktığında da daire dünün üstünde
     * dururdu.
     */
    fun gunDondu(context: Context) {
        prefs(context).edit().putInt(KEY_KAYMA, 0).apply()
        if (acikMi(context)) goster(context)
    }

    /**
     * Ayın açık görünümü: bildirimin büyük hâli ve yüzen butonun panelindeki takvim
     * (kullanıcı 2026-12-22: "takvim barını buraya ekleyebilmek") aynı görünüm.
     */
    fun ayGorunumu(context: Context): RemoteViews {
        val bugun = LocalDate.now()
        val ay = YearMonth.from(bugun).plusMonths(kayma(context).toLong())
        val buAy = ay == YearMonth.from(bugun)
        val ayBasligi = "${AYLAR[ay.monthValue - 1]} ${ay.year}"

        // Bugün hapının yazısı tema kaynağından: açık temada beyaz, koyuda
        // koyu çivit. Sabit beyaz koyu temadaki açık mor hapın üstünde
        // okunmuyordu.
        val bugunYazi = ContextCompat.getColor(context, R.color.merkez_on_primary)

        val govde = RemoteViews(context.packageName, R.layout.takvim_bildirim)
        govde.setTextViewText(R.id.takvim_ay, ayBasligi)
        govde.setOnClickPendingIntent(R.id.takvim_geri, yayin(context, ACTION_GERI))
        govde.setOnClickPendingIntent(R.id.takvim_ileri, yayin(context, ACTION_ILERI))
        govde.setOnClickPendingIntent(R.id.takvim_bugun_dugme, yayin(context, ACTION_BUGUN))
        // 'Bugün' yalnız başka bir aya gidilmişken işe yarıyor; bu aydayken
        // basmak hiçbir şey değiştirmeyeceği için gösterilmiyor.
        govde.setViewVisibility(
            R.id.takvim_bugun_dugme,
            if (buAy) View.GONE else View.VISIBLE,
        )

        // Günler. Ay pazartesiyle başlamıyorsa baştaki hücreler boş kalıyor.
        govde.removeAllViews(R.id.takvim_gunler)
        val ilkGunSutunu = ay.atDay(1).dayOfWeek.value - 1
        val gunSayisi = ay.lengthOfMonth()
        val toplamHucre = ilkGunSutunu + gunSayisi
        val satirSayisi = (toplamHucre + 6) / 7

        for (satir in 0 until satirSayisi) {
            val satirGorunum = RemoteViews(context.packageName, R.layout.takvim_satir)
            for (sutun in 0..6) {
                val sira = satir * 7 + sutun
                val gun = sira - ilkGunSutunu + 1
                val hucre = if (gun in 1..gunSayisi) {
                    // Son iki sütun cumartesi ve pazar.
                    gunHucresi(
                        context,
                        gun = gun,
                        bugunMu = buAy && gun == bugun.dayOfMonth,
                        haftaSonu = sutun >= 5,
                        bugunYazi = bugunYazi,
                    )
                } else {
                    RemoteViews(context.packageName, R.layout.takvim_hucre).apply {
                        setTextViewText(R.id.takvim_hucre_yazi, "")
                    }
                }
                satirGorunum.addView(R.id.takvim_satir, hucre)
            }
            govde.addView(R.id.takvim_gunler, satirGorunum)
        }
        return govde
    }

    fun goster(context: Context) {
        kanalKur(context)
        alarmKur(context)

        val bugun = LocalDate.now()
        val ay = YearMonth.from(bugun).plusMonths(kayma(context).toLong())
        val ayBasligi = "${AYLAR[ay.monthValue - 1]} ${ay.year}"
        val bugunYazi = ContextCompat.getColor(context, R.color.merkez_on_primary)
        val govde = ayGorunumu(context)

        // Kapalı hâlde sistem yalnızca bir satırlık yer veriyor; bütün ay
        // oraya sığmıyor. Sığan şey gün adlarıyla içinde bulunulan hafta:
        // çubuğu indirir indirmez, açmadan görülüyor. Aynı düzen kullanılıyor
        // ki sütunlar açık görünümle birebir hizalı kalsın; yalnız üst satır
        // (oklar ve ay) gizleniyor.
        val kapali = RemoteViews(context.packageName, R.layout.takvim_bildirim)
        kapali.setViewVisibility(R.id.takvim_baslik_satiri, View.GONE)
        kapali.removeAllViews(R.id.takvim_gunler)
        val hafta = RemoteViews(context.packageName, R.layout.takvim_satir)
        val haftaBasi = bugun.minusDays((bugun.dayOfWeek.value - 1).toLong())
        for (gun in 0..6) {
            val tarih = haftaBasi.plusDays(gun.toLong())
            hafta.addView(
                R.id.takvim_satir,
                gunHucresi(
                    context,
                    gun = tarih.dayOfMonth,
                    bugunMu = tarih == bugun,
                    haftaSonu = gun >= 5,
                    bugunYazi = bugunYazi,
                ),
            )
        }
        kapali.addView(R.id.takvim_gunler, hafta)

        // Simge, marka rengi ve kanal MerkezNotifier'dan: öbür bildirimlerle
        // aynı aileden görünsün. Kanal kimliği (takvim_v4) aynı kaldı.
        val bildirim = MerkezNotifier.builder(context, MerkezNotifier.Kind.CALENDAR)
            .setContentTitle(ayBasligi)
            .setContentText(
                "${bugun.dayOfMonth} ${AYLAR[bugun.monthValue - 1]} " +
                    GUNLER[bugun.dayOfWeek.value - 1],
            )
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(kapali)
            .setCustomBigContentView(govde)
            // Dokununca uygulama açılmıyor: takvim burada duruyor, başka
            // bir yere gitmek için bir sebep yok. Sürekli durduğu için
            // dokununca kendiliğinden kapanması da istenmiyor.
            .setAutoCancel(false)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        // Bildirim izni yoksa (Android 13+) takvim hiç görünmez. Ayar açık
        // kalırsa Diğer'deki anahtar açık görünüp hiçbir şey göstermiyordu;
        // kapalı kaydediliyor ki anahtar gerçeği söylesin.
        val gonderildi = izinVar(context) && runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, bildirim)
        }.isSuccess
        if (!gonderildi) {
            prefs(context).edit().putBoolean(KEY_ACIK, false).apply()
            alarmIptal(context)
        }
    }

    /** Ayın bir günü; bugünse marka renginde hap, hafta sonuysa hafif zemin. */
    private fun gunHucresi(
        context: Context,
        gun: Int,
        bugunMu: Boolean,
        haftaSonu: Boolean,
        bugunYazi: Int,
    ): RemoteViews {
        val hucre = RemoteViews(context.packageName, R.layout.takvim_hucre)
        hucre.setTextViewText(R.id.takvim_hucre_yazi, gun.toString())
        when {
            // Bugün her zaman öne çıkıyor: hafta sonuna denk gelse bile
            // hap kazanıyor.
            bugunMu -> {
                hucre.setInt(
                    R.id.takvim_hucre_yazi,
                    "setBackgroundResource",
                    R.drawable.takvim_bugun,
                )
                // Hap rengini sistem tema değişince yeniden okuyor; yazı sayı olarak
                // verilince eski temanın renginde kalıp okunmuyordu.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    hucre.setColor(R.id.takvim_hucre_yazi, "setTextColor", R.color.merkez_on_primary)
                } else {
                    hucre.setTextColor(R.id.takvim_hucre_yazi, bugunYazi)
                }
            }

            haftaSonu -> hucre.setInt(
                R.id.takvim_hucre_yazi,
                "setBackgroundResource",
                R.drawable.takvim_haftasonu,
            )
        }
        return hucre
    }

    private fun izinVar(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Bir sonraki gece yarısı için günlük yenileme kurar.
     *
     * Kesin alarm istemiyoruz: takvimin birkaç dakika geç tazelenmesinin
     * zararı yok ve kesin alarmlar pili boşuna yoruyor.
     */
    private fun alarmKur(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val geceYarisi = LocalDate.now()
            .plusDays(1)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        runCatching {
            manager.setInexactRepeating(
                AlarmManager.RTC,
                geceYarisi,
                AlarmManager.INTERVAL_DAY,
                yayin(context, ACTION_GUN_DONDU),
            )
        }
    }

    private fun alarmIptal(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { manager.cancel(yayin(context, ACTION_GUN_DONDU)) }
    }

    private fun yayin(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, TakvimBildirimAlicisi::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun kanalKur(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ESKI_CHANNEL_IDS.forEach { eski ->
            runCatching { manager.deleteNotificationChannel(eski) }
        }
        // Kanalın kendisini MerkezNotifier kuruyor (en düşük önem, sessiz).
        // En düşük önem bilinçli: bu seviyede bildirim durum çubuğunda simge
        // göstermiyor; sistem simgeyi gizlemek için ayrı bir anahtar sunmuyor.
        // Bedeli, bildirimin çubuğun altına inmesi ve kendiliğinden açık
        // gösterilmemesi.
        MerkezNotifier.ensureChannel(context, MerkezNotifier.Kind.CALENDAR)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Kayma yalnız yazıldığı gün geçerli; başka bir günde takvim bugünün ayına döner. */
internal fun gecerliKayma(kayma: Int, yazildigiGun: Long, bugun: Long): Int =
    if (yazildigiGun == bugun) kayma else 0

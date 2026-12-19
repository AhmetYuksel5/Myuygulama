package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils

/**
 * Quick Cursor benzeri "tek elle erişim" tutamağının ayarları.
 *
 * Ekranın dibinde yatay bir çubuk durur; ona parmağını basıp gezdirince
 * ekranda bir sanal imleç (trackpad gibi, görece hareketle) dolaşır, parmağını
 * kaldırınca imlecin olduğu yere dokunma gönderilir. Sol üst köşe gibi tek elle
 * ulaşılamayan yerlere basmak için.
 *
 * Tutamak önce kenarda duran bir toptu ve hangi kenarda olacağı seçiliyordu.
 * Çubuk dibe yatay oturunca kenar seçiminin karşılığı kalmadı: çubuk zaten
 * enine uzanıyor, yatay yeri merkeze göre kaydırılıyor.
 */
class QuickCursorSettings(context: Context) {

    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        // Top çubuğa dönüşünce eski konum anlamını yitirdi: kenarda 180 dp
        // yukarıda duran bir topun değeri, dipte enine uzanan bir çubuğu
        // ekranın ortasına asıyordu. Eski kurulumlarda konumu bir kez
        // sıfırlıyoruz; kullanıcı sonra istediği yere taşıyor.
        if (prefs.contains(KEY_LEGACY_SIZE) && !prefs.contains(KEY_MIGRATED)) {
            prefs.edit()
                .remove(KEY_LEGACY_SIZE)
                .remove(KEY_LEGACY_SIDE_OFFSET)
                .remove(KEY_LEGACY_RIGHT)
                .putInt(KEY_OFFSET, 0)
                .putBoolean(KEY_MIGRATED, true)
                .apply()
        }
    }

    // İlk kurulumdaki değerler kullanıcının kendi telefonundaki ayarlar
    // (2026-12-13, ekran görüntülerinden): yeni kurulum aynı hâlde başlasın.
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    /** Çubuğun ekranın altından yukarı doğru konumu (dp). 0 = en dipte. */
    var bottomOffsetDp: Int
        get() = prefs.getInt(KEY_OFFSET, 0)
        set(value) = prefs.edit().putInt(KEY_OFFSET, value.coerceAtLeast(0)).apply()

    /** Yükseklik gezinme çubuğu dahil ölçülmeye geçildi mi (bir kez düzeltiliyor). */
    var navLevelMigrated: Boolean
        get() = prefs.getBoolean("cubuk_gezinme_duzeyi", false)
        set(value) = prefs.edit().putBoolean("cubuk_gezinme_duzeyi", value).apply()

    /**
     * Çubuğun yatay kayması (dp), ekranın ortasına göre. Eksi değer sola,
     * artı değer sağa. 0 = tam ortada.
     */
    var centerOffsetDp: Int
        get() = prefs.getInt(KEY_CENTER_OFFSET, 140)
        set(value) = prefs.edit().putInt(KEY_CENTER_OFFSET, value).apply()

    /** Çubuğun eni (dp). */
    var handleWidthDp: Int
        get() = prefs.getInt(KEY_WIDTH, 60)
        set(value) = prefs.edit().putInt(KEY_WIDTH, value.coerceIn(60, 320)).apply()

    /** Çubuğun kalınlığı (dp). */
    var handleHeightDp: Int
        get() = prefs.getInt(KEY_HEIGHT, 32)
        set(value) = prefs.edit().putInt(KEY_HEIGHT, value.coerceIn(8, 56)).apply()

    /**
     * Çubuğun görünürlüğü: 0 = tamamen saydam (görünmez ama yine
     * dokunulabilir), 100 = tam opak.
     *
     * Taban eskiden 20'ydi. Çubuğun yeri zaten kullanıcının seçtiği yer;
     * onu görünmez yapıp yalnız dokunarak kullanmak isteyeni engellemenin
     * bir sebebi yok — kenar şeridi de sıfıra inebiliyor.
     */
    var opacityPercent: Int
        get() = prefs.getInt(KEY_OPACITY, 7)
        set(value) = prefs.edit().putInt(KEY_OPACITY, value.coerceIn(0, 100)).apply()

    /**
     * İmlecin ardında bıraktığı izin rengi.
     *
     * Saklanan şey saydamlıksız bir renk; izin sönmesi zaten çizerken
     * hesaplanıyor, ayarda tutulan değere alfa karışırsa ikisi çarpışır.
     */
    /** Yüzen butonun rengi/deseni; [HandleStyles.ALL] içindeki sıra (kullanıcı 2026-12-19). */
    var handleStyle: Int
        get() = prefs.getInt(KEY_HANDLE_STYLE, 0).coerceIn(0, HandleStyles.ALL.lastIndex)
        set(value) = prefs.edit().putInt(KEY_HANDLE_STYLE, value).apply()

    /** İmlecin başının biçimi; [CursorMarker] sabitlerinden biri. */
    var marker: Int
        get() = prefs.getInt(KEY_MARKER, CursorMarker.ARROW).coerceIn(0, CursorMarker.NAMES.size - 1)
        set(value) = prefs.edit().putInt(KEY_MARKER, value).apply()

    var izRengi: Int
        get() = prefs.getInt(KEY_IZ_RENGI, IZ_RENKLERI.first())
        set(value) = prefs.edit().putInt(KEY_IZ_RENGI, value).apply()

    /**
     * İmleci ekranın üst köşelerine götürünce perde açılsın mı.
     *
     * Sol yarı bildirimler, sağ yarı hızlı ayarlar. Açık geliyor: tek elle
     * en zor ulaşılan yer tepesi ve imleci oraya götürüp dokunmanın zaten
     * bir karşılığı yok, perde orayı kaplıyor.
     */
    var edgeActions: Boolean
        get() = prefs.getBoolean(KEY_EDGE_ACTIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_EDGE_ACTIONS, value).apply()

    /**
     * Perde bırakınca mı açılsın, bölgeye girer girmez mi.
     *
     * Açık geliyor: eski davranış buydu ve yanlışlıkla tepeye kaçan imleçten
     * parmağı aşağı çekerek dönülebiliyor. Kapalıyken hız kazanılıyor ama
     * vazgeçme payı kalmıyor.
     */
    var edgeOnRelease: Boolean
        get() = prefs.getBoolean(KEY_EDGE_ON_RELEASE, true)
        set(value) = prefs.edit().putBoolean(KEY_EDGE_ON_RELEASE, value).apply()

    /** Geçiş şeridi ne kadar görünsün (ms; kullanıcı 2026-12-13). */
    var carouselVisibleMs: Int
        get() = prefs.getInt("serit_sure", 1500).coerceIn(CAROUSEL_MS_MIN, CAROUSEL_MS_MAX)
        set(value) = prefs.edit().putInt("serit_sure", value.coerceIn(CAROUSEL_MS_MIN, CAROUSEL_MS_MAX)).apply()

    /** Şerit birden kaybolmasın, yavaşça silinsin. */
    var carouselFade: Boolean
        get() = prefs.getBoolean("serit_solma", false)
        set(value) = prefs.edit().putBoolean("serit_solma", value).apply()

    /** Uygulama geçişinde ortada görünen şeritte kaç uygulama olsun (2–4). */
    var carouselCount: Int
        get() = prefs.getInt(KEY_CAROUSEL, 3)
        set(value) = prefs.edit().putInt(KEY_CAROUSEL, value.coerceIn(2, 4)).apply()

    /**
     * Bir önceki uygulamaya dönerken sistemin hızlı geçişi (son uygulamalar
     * iki kez) kullanılsın mı. Pencereyi bırakıldığı hâliyle getiriyor.
     *
     * Kapalı başlıyor: Realme'nin son uygulamalar ekranı iki komutu art
     * arda kaldıramıyor, arada siyah bir ekranda kalınıyordu. Anahtar da
     * yeni; ilk sürümde açık kaydedilen değer devreye girmesin diye.
     */
    var systemQuickSwitch: Boolean
        get() = prefs.getBoolean(KEY_QUICK_SWITCH, false)
        set(value) = prefs.edit().putBoolean(KEY_QUICK_SWITCH, value).apply()

    /** İmleç hassasiyeti: parmak hareketinin kaç katı imleç hareketi. */
    /** İmleç başparmağın üstü yerine seçilen yükseklik ve yataydaki yerden başlasın. */
    var fixedStart: Boolean
        get() = prefs.getBoolean(KEY_FIXED_START, true)
        set(value) = prefs.edit().putBoolean(KEY_FIXED_START, value).apply()

    /** Sabit başlangıcın yüksekliği: ekranın tepesinden yüzde (10 üst, 90 alt). */
    var startHeightPercent: Int
        get() = prefs.getInt(KEY_START_HEIGHT, 80).coerceIn(10, 90)
        set(value) = prefs.edit().putInt(KEY_START_HEIGHT, value.coerceIn(10, 90)).apply()

    /** Sabit başlangıcın yatay yeri: soldan yüzde (0 sol kenar, 100 sağ kenar). */
    var startXPercent: Int
        get() = prefs.getInt(KEY_START_X, 90).coerceIn(5, 95)
        set(value) = prefs.edit().putInt(KEY_START_X, value.coerceIn(5, 95)).apply()

    var sensitivity: Float
        get() = prefs.getFloat(KEY_SENSITIVITY, 2.6f)
        set(value) = prefs.edit().putFloat(KEY_SENSITIVITY, value.coerceIn(1f, 4f)).apply()

    companion object {
        const val PREFS_NAME = "merkez_quick_cursor"
        const val CAROUSEL_MS_MIN = 300
        const val CAROUSEL_MS_MAX = 5000
        private const val KEY_ENABLED = "enabled"
        private const val KEY_OFFSET = "bottom_offset"
        // Yeni anahtarlar: eski "side_offset" kenardan içeri ölçülüyordu,
        // yenisi merkezden. Aynı adı kullanmak eski değeri yanlış yerde
        // gösterirdi.
        private const val KEY_CENTER_OFFSET = "center_offset"
        private const val KEY_WIDTH = "handle_width"
        private const val KEY_HEIGHT = "handle_height"
        private const val KEY_OPACITY = "opacity"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_IZ_RENGI = "iz_rengi"
        private const val KEY_MARKER = "marker"
        private const val KEY_HANDLE_STYLE = "tutamak_stili"
        private const val KEY_EDGE_ACTIONS = "edge_actions"
        private const val KEY_EDGE_ON_RELEASE = "edge_on_release"
        private const val KEY_CAROUSEL = "carousel_count"
        private const val KEY_QUICK_SWITCH = "quick_switch_v2"
        private const val KEY_FIXED_START = "fixed_start"
        private const val KEY_START_HEIGHT = "start_height"
        private const val KEY_START_X = "start_x"

        /**
         * Seçilebilen iz renkleri.
         *
         * Hepsi mat: parlak renkler ekranın üstünde neon bir çizgi gibi
         * duruyor ve altındaki yazıyı okunmaz yapıyor. İlki eskiden beri
         * kullanılan kırmızı, varsayılan o.
         */
        val IZ_RENKLERI = intArrayOf(
            0xFFD6483E.toInt(), // kırmızı
            0xFFE08A2C.toInt(), // kehribar
            0xFF3F9E52.toInt(), // yeşil
            0xFF2F7FD1.toInt(), // mavi
            0xFF6B4FC9.toInt(), // mor
            0xFF2AA6A0.toInt(), // turkuaz
            0xFFD1477F.toInt(), // pembe
            0xFFE9E4DC.toInt(), // kirli beyaz
        )

        // Topun bıraktıkları; yalnız bir kez temizlemek için duruyorlar.
        private const val KEY_LEGACY_SIZE = "handle_size"
        private const val KEY_LEGACY_SIDE_OFFSET = "side_offset"
        private const val KEY_LEGACY_RIGHT = "right"
        private const val KEY_MIGRATED = "bar_migrated"

        fun isServiceEnabled(context: Context): Boolean {
            val expected = "${context.packageName}/${QuickCursorService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) return true
            }
            return false
        }

        fun accessibilitySettingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    }
}

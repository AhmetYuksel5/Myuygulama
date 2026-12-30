package com.ahmety.uygulama.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Uygulamanın kendi çizdiği simgeler: 24 kutu, 1,8 çizgi, yuvarlak uç.
 *
 * `material-icons-extended` iki binden fazla simge taşıyor ve küçültme
 * kapalı olduğu için tamamı APK'ya giriyordu — paketin en büyük parçası
 * oydu. Gereken simgeleri burada çizmek hem bağımlılığı kaldırıyor hem de
 * hepsini aynı çizgi kalınlığında tutuyor; karışık kalınlık "derme çatma"
 * görünümün sebeplerindendi.
 *
 * Bir anlam, bir simge: Calendar yalnız Takvim, Shield yalnız İzinler,
 * Bookmark yalnız Okuma listesi.
 */
object MerkezIcons {

    /** Kitaplık sekmesi: açık kitap. */
    val Book: ImageVector by lazy {
        outlined("MerkezBook") {
            // Sırt ortada; iki yaprak simetrik iki yamuk.
            moveTo(12f, 8f)
            lineTo(3f, 6f)
            lineTo(3f, 17f)
            lineTo(12f, 19f)
            close()
            moveTo(12f, 8f)
            lineTo(21f, 6f)
            lineTo(21f, 17f)
            lineTo(12f, 19f)
            close()
        }
    }

    /** Kelimeler sekmesi: iki ayrı yazının yan yana durması. */
    val Translate: ImageVector by lazy {
        outlined("MerkezTranslate") {
            // Solda Latin olmayan bir yazı izlenimi veren çizgiler.
            moveTo(2.5f, 5.5f)
            lineTo(10.5f, 5.5f)
            moveTo(6.5f, 3.2f)
            lineTo(6.5f, 7f)
            moveTo(6.5f, 7f)
            lineTo(3f, 12.5f)
            moveTo(6.5f, 7f)
            lineTo(10f, 12.5f)
            // Sağda "A": ikisi bir arada olunca çeviri okunuyor.
            moveTo(13f, 21f)
            lineTo(17.5f, 10.5f)
            lineTo(22f, 21f)
            moveTo(14.6f, 17.6f)
            lineTo(20.4f, 17.6f)
        }
    }

    /** Güncelleme: aşağı ok, altında tabla. */
    val Download: ImageVector by lazy {
        outlined("MerkezDownload") {
            moveTo(12f, 3.5f)
            lineTo(12f, 14.5f)
            moveTo(7.5f, 10.5f)
            lineTo(12f, 15f)
            lineTo(16.5f, 10.5f)
            // Tabla: okun indiği yer.
            moveTo(4.5f, 18.5f)
            lineTo(19.5f, 18.5f)
        }
    }

    /** Kapat: çarpı. */
    val Close: ImageVector by lazy {
        outlined("MerkezClose") {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
    }

    /** Okuma listesi sekmesi: yer imi. */
    val Bookmark: ImageVector by lazy {
        outlined("MerkezBookmark") {
            moveTo(6.5f, 3.8f)
            lineTo(17.5f, 3.8f)
            lineTo(17.5f, 20.2f)
            lineTo(12f, 15.6f)
            lineTo(6.5f, 20.2f)
            close()
        }
    }

    /**
     * Pocket sekmesi: kapanmış uygulamanın kendi biçimi — üstü düz, altı
     * yuvarlanan bir cep ve içinde aşağı bakan çengel.
     *
     * Yer imi simgesi duruyordu; bu sekmenin adı Pocket ve o uygulamanın
     * hatırası kastediliyor, simgenin de onu söylemesi gerekiyor.
     */
    val Pocket: ImageVector by lazy {
        outlined("MerkezPocket") {
            // Cebin ağzı: iki üst köşe hafif yuvarlak.
            moveTo(3f, 7.2f)
            curveTo(3f, 5.9f, 3.9f, 5f, 5.2f, 5f)
            lineTo(18.8f, 5f)
            curveTo(20.1f, 5f, 21f, 5.9f, 21f, 7.2f)
            // Yanlar aşağı inip altta birleşiyor.
            lineTo(21f, 10.6f)
            curveTo(21f, 15.6f, 16.9f, 19.6f, 12f, 19.6f)
            curveTo(7.1f, 19.6f, 3f, 15.6f, 3f, 10.6f)
            close()
            // Aşağı bakan çengel.
            moveTo(8.1f, 9.9f)
            lineTo(12f, 13.7f)
            lineTo(15.9f, 9.9f)
        }
    }

    /** Geri: sola bakan ok. */
    val Back: ImageVector by lazy {
        outlined("MerkezBack") {
            moveTo(19f, 12f)
            lineTo(5f, 12f)
            moveTo(11.5f, 5.5f)
            lineTo(5f, 12f)
            lineTo(11.5f, 18.5f)
        }
    }

    /** Bölüm listesi: üç satır ve önlerinde birer nokta. */
    val ListLines: ImageVector by lazy {
        outlined("MerkezList") {
            moveTo(9f, 6.5f)
            lineTo(20f, 6.5f)
            moveTo(9f, 12f)
            lineTo(20f, 12f)
            moveTo(9f, 17.5f)
            lineTo(20f, 17.5f)
            moveTo(4.5f, 6.5f)
            lineTo(4.6f, 6.5f)
            moveTo(4.5f, 12f)
            lineTo(4.6f, 12f)
            moveTo(4.5f, 17.5f)
            lineTo(4.6f, 17.5f)
        }
    }

    /** Görünüm ayarları: büyük ve küçük "A". */
    val TextSize: ImageVector by lazy {
        outlined("MerkezTextSize") {
            // Küçük A
            moveTo(3f, 18f)
            lineTo(6.6f, 9.5f)
            lineTo(10.2f, 18f)
            moveTo(4.3f, 15.2f)
            lineTo(8.9f, 15.2f)
            // Büyük A
            moveTo(12.6f, 18f)
            lineTo(17.3f, 6f)
            lineTo(22f, 18f)
            moveTo(14.4f, 13.6f)
            lineTo(20.2f, 13.6f)
        }
    }

    /** Takvim: ayın kutusu ve iki halka. */
    val Calendar: ImageVector by lazy {
        outlined("MerkezCalendar") {
            moveTo(4f, 6.5f)
            lineTo(20f, 6.5f)
            lineTo(20f, 20f)
            lineTo(4f, 20f)
            close()
            moveTo(4f, 10.5f)
            lineTo(20f, 10.5f)
            moveTo(8f, 4f)
            lineTo(8f, 8f)
            moveTo(16f, 4f)
            lineTo(16f, 8f)
        }
    }

    /** Alışkanlık: alev. */
    val Flame: ImageVector by lazy {
        outlined("MerkezFlame") {
            moveTo(12f, 3f)
            curveTo(12f, 7f, 7.5f, 8f, 7.5f, 13f)
            curveTo(7.5f, 16.6f, 9.5f, 20f, 12f, 20f)
            curveTo(14.5f, 20f, 16.5f, 16.6f, 16.5f, 13f)
            curveTo(16.5f, 10.5f, 15f, 9.5f, 14.5f, 8f)
            curveTo(13.5f, 9.5f, 12.8f, 10f, 12f, 10f)
            curveTo(12.8f, 7.5f, 12f, 5f, 12f, 3f)
            close()
        }
    }

    /** Altyazı: çerçeve ve içinde iki satır. */
    val Subtitle: ImageVector by lazy {
        outlined("MerkezSubtitle") {
            moveTo(3f, 5f)
            lineTo(21f, 5f)
            lineTo(21f, 19f)
            lineTo(3f, 19f)
            close()
            moveTo(6.5f, 13f)
            lineTo(12f, 13f)
            moveTo(14.5f, 13f)
            lineTo(17.5f, 13f)
            moveTo(6.5f, 16f)
            lineTo(10f, 16f)
        }
    }

    /**
     * Kenar hareketleri: telefon ve yandan içeri giren ok. Eski çizim (iki çizgi
     * ve ok) neyi anlattığı okunmuyordu (kullanıcı 2026-12-18).
     */
    val EdgeSwipe: ImageVector by lazy {
        outlinedPath(
            "MerkezEdgeSwipe",
            "M4.5 4.5a1.5 1.5 0 0 1 1.5 -1.5H13a1.5 1.5 0 0 1 1.5 1.5V19.5a1.5 1.5 0 0 1 -1.5 1.5H6" +
                "a1.5 1.5 0 0 1 -1.5 -1.5ZM21.5 12H10M13 9L10 12L13 15",
        )
    }

    /**
     * Hareketler: dört yöne ok ve ortada dokunuş halkası; kaydırma da dokunma da atanabiliyor
     * (kullanıcı 2026-12-20: "bütün yönler ve çift tıklama, şık bir simge").
     */
    val Gestures: ImageVector by lazy {
        outlinedPath(
            "MerkezGestures",
            "M12 2.8V8.2M12 15.8V21.2M2.8 12H8.2M15.8 12H21.2" +
                "M9.8 5L12 2.8L14.2 5M9.8 19L12 21.2L14.2 19M5 9.8L2.8 12L5 14.2M19 9.8L21.2 12L19 14.2" +
                "M10.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z",
        )
    }

    /** Tek elle imleç: sağ kenarda bir tutamak ve ok ucu. */
    val Cursor: ImageVector by lazy {
        outlined("MerkezCursor") {
            moveTo(7f, 4f)
            lineTo(7f, 15f)
            lineTo(10f, 12.5f)
            lineTo(12f, 17.5f)
            lineTo(14.2f, 16.5f)
            lineTo(12.2f, 11.6f)
            lineTo(16f, 11.2f)
            close()
        }
    }

    /** İzinler: kalkan. */
    val Shield: ImageVector by lazy {
        outlined("MerkezShield") {
            moveTo(12f, 3.5f)
            lineTo(19.5f, 6.2f)
            lineTo(19.5f, 12f)
            curveTo(19.5f, 16.2f, 16.5f, 19.2f, 12f, 20.5f)
            curveTo(7.5f, 19.2f, 4.5f, 16.2f, 4.5f, 12f)
            lineTo(4.5f, 6.2f)
            close()
        }
    }

    /** Senkronizasyon: birbirini kovalayan iki ok. */
    val Sync: ImageVector by lazy {
        outlined("MerkezSync") {
            moveTo(4.5f, 12f)
            curveTo(4.5f, 7.9f, 7.9f, 4.5f, 12f, 4.5f)
            curveTo(14.6f, 4.5f, 16.9f, 5.9f, 18.2f, 8f)
            moveTo(19.5f, 12f)
            curveTo(19.5f, 16.1f, 16.1f, 19.5f, 12f, 19.5f)
            curveTo(9.4f, 19.5f, 7.1f, 18.1f, 5.8f, 16f)
            moveTo(18.6f, 4.4f)
            lineTo(18.6f, 8.3f)
            lineTo(14.7f, 8.3f)
            moveTo(5.4f, 19.6f)
            lineTo(5.4f, 15.7f)
            lineTo(9.3f, 15.7f)
        }
    }

    /** Yapay zekâ: dört uçlu parıltı. */
    val Sparkle: ImageVector by lazy {
        outlined("MerkezSparkle") {
            moveTo(12f, 3.5f)
            curveTo(12.7f, 8.4f, 15.6f, 11.3f, 20.5f, 12f)
            curveTo(15.6f, 12.7f, 12.7f, 15.6f, 12f, 20.5f)
            curveTo(11.3f, 15.6f, 8.4f, 12.7f, 3.5f, 12f)
            curveTo(8.4f, 11.3f, 11.3f, 8.4f, 12f, 3.5f)
            close()
        }
    }

    /** Aşağı bakan küçük ok: açılır seçim. */
    val ChevronDown: ImageVector by lazy {
        outlined("MerkezChevronDown") {
            moveTo(6f, 9.5f)
            lineTo(12f, 15.5f)
            lineTo(18f, 9.5f)
        }
    }

    /** Kilitli asma kilit. */
    val Lock: ImageVector by lazy {
        outlined("MerkezLock") {
            moveTo(5.5f, 10.5f)
            lineTo(18.5f, 10.5f)
            lineTo(18.5f, 20f)
            lineTo(5.5f, 20f)
            close()
            // Kulp kapalı: gövdenin içine iniyor.
            moveTo(8f, 10.5f)
            lineTo(8f, 7.5f)
            curveTo(8f, 5.3f, 9.8f, 3.5f, 12f, 3.5f)
            curveTo(14.2f, 3.5f, 16f, 5.3f, 16f, 7.5f)
            lineTo(16f, 10.5f)
        }
    }

    /** Açık asma kilit: kulp bir yandan kalkmış. */
    val LockOpen: ImageVector by lazy {
        outlined("MerkezLockOpen") {
            moveTo(5.5f, 10.5f)
            lineTo(18.5f, 10.5f)
            lineTo(18.5f, 20f)
            lineTo(5.5f, 20f)
            close()
            moveTo(8f, 10.5f)
            lineTo(8f, 7.5f)
            curveTo(8f, 5.3f, 9.8f, 3.5f, 12f, 3.5f)
            curveTo(14.2f, 3.5f, 16f, 5.3f, 16f, 7.5f)
        }
    }

    /** Kırpma işareti: iki gönye üst üste. */
    val Crop: ImageVector by lazy {
        outlined("MerkezCrop") {
            moveTo(6.5f, 2.5f)
            lineTo(6.5f, 17.5f)
            lineTo(21.5f, 17.5f)
            moveTo(2.5f, 6.5f)
            lineTo(17.5f, 6.5f)
            lineTo(17.5f, 21.5f)
        }
    }

    /** Ekle: artı. */
    val Add: ImageVector by lazy {
        outlined("MerkezAdd") {
            moveTo(12f, 5f)
            lineTo(12f, 19f)
            moveTo(5f, 12f)
            lineTo(19f, 12f)
        }
    }

    /** Onay: tik. */
    val Check: ImageVector by lazy {
        outlined("MerkezCheck") {
            moveTo(5f, 12.8f)
            lineTo(9.8f, 17.6f)
            lineTo(19f, 6.6f)
        }
    }

    /** Verilmiş izin: daire içinde tik. */
    val CheckCircle: ImageVector by lazy {
        outlined("MerkezCheckCircle") {
            // Daire: iki yarım yay. Yol komutlarında hazır bir çember yok.
            moveTo(3f, 12f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
            close()
            moveTo(7.6f, 12.3f)
            lineTo(10.8f, 15.5f)
            lineTo(16.4f, 8.9f)
        }
    }

    /** Satır menüsü: alt alta üç nokta. */
    val MoreVert: ImageVector by lazy {
        filled("MerkezMoreVert") {
            dot(12f, 6f)
            dot(12f, 12f)
            dot(12f, 18f)
        }
    }

    /** "Daha" sekmesi: yan yana üç nokta. */
    val MoreHoriz: ImageVector by lazy {
        filled("MerkezMoreHoriz") {
            dot(6f, 12f)
            dot(12f, 12f)
            dot(18f, 12f)
        }
    }

    // Aşağıdakiler yol dizesiyle yazıldı: aynı dize res/drawable/mz_ic_*
    // ikizlerine de kopyalanıyor (overlay ve bildirim Compose çizemiyor),
    // böylece iki dünyada simge birebir aynı kalıyor.

    /** Sağa küçük ok: satırın devamı var. */
    val ChevronRight: ImageVector by lazy { outlinedPath("MerkezChevronRight", "M9.5 5.5L16 12L9.5 18.5") }

    /** Sola küçük ok. */
    val ChevronLeft: ImageVector by lazy { outlinedPath("MerkezChevronLeft", "M14.5 5.5L8 12L14.5 18.5") }

    /** Yukarı ok. */
    val ArrowUp: ImageVector by lazy { outlinedPath("MerkezArrowUp", "M12 19V5M5.5 11.5L12 5L18.5 11.5") }

    /** Aşağı ok. */
    val ArrowDown: ImageVector by lazy { outlinedPath("MerkezArrowDown", "M12 5V19M5.5 12.5L12 19L18.5 12.5") }

    /** Sola ok; geri değil yön anlamında. */
    val ArrowLeft: ImageVector by lazy { outlinedPath("MerkezArrowLeft", "M19 12H5M11.5 5.5L5 12L11.5 18.5") }

    /** Sağa ok. */
    val ArrowRight: ImageVector by lazy { outlinedPath("MerkezArrowRight", "M5 12H19M12.5 5.5L19 12L12.5 18.5") }

    /** Uygulama dışında açılır: kutudan çıkan ok. */
    val OpenExternal: ImageVector by lazy { outlinedPath("MerkezOpenExternal", "M13.5 4.5H19.5V10.5M19.5 4.5L11 13M17.5 14V19.5H4.5V6.5H10") }

    /** Eksi: sayaç ve ince adım. */
    val Minus: ImageVector by lazy { outlinedPath("MerkezMinus", "M5 12H19") }

    /** Bilgi: daire içinde i. */
    val Info: ImageVector by lazy { outlinedPath("MerkezInfo", "M3 12a9 9 0 1 1 18 0a9 9 0 1 1 -18 0ZM12 11V16.5M12 7.75V7.85") }

    /** Ayarlar: dişli. */
    val Settings: ImageVector by lazy { outlinedPath("MerkezSettings", "M12.22 2h-.44a2 2 0 0 0 -2 2v.18a2 2 0 0 1 -1 1.73l-.43 .25a2 2 0 0 1 -2 0l-.15 -.08a2 2 0 0 0 -2.73 .73l-.22 .38a2 2 0 0 0 .73 2.73l.15 .1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1 -1 1.74l-.15 .09a2 2 0 0 0 -.73 2.73l.22 .38a2 2 0 0 0 2.73 .73l.15 -.08a2 2 0 0 1 2 0l.43 .25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2 -2v-.18a2 2 0 0 1 1 -1.73l.43 -.25a2 2 0 0 1 2 0l.15 .08a2 2 0 0 0 2.73 -.73l.22 -.39a2 2 0 0 0 -.73 -2.73l-.15 -.08a2 2 0 0 1 -1 -1.74v-.5a2 2 0 0 1 1 -1.74l.15 -.09a2 2 0 0 0 .73 -2.73l-.22 -.38a2 2 0 0 0 -2.73 -.73l-.15 .08a2 2 0 0 1 -2 0l-.43 -.25a2 2 0 0 1 -1 -1.73V4a2 2 0 0 0 -2 -2ZM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z") }

    /** Ara: büyüteç. */
    val Search: ImageVector by lazy { outlinedPath("MerkezSearch", "M4 10.5a6.5 6.5 0 1 1 13 0a6.5 6.5 0 1 1 -13 0ZM15.3 15.3L20 20") }

    /** Yenile: kendine dönen ok. */
    val Refresh: ImageVector by lazy { outlinedPath("MerkezRefresh", "M19.5 12a7.5 7.5 0 1 1 -2.2 -5.3M17.8 3.5V7H14.3") }

    /** Geri al: geri kıvrılan ok. */
    val Undo: ImageVector by lazy { outlinedPath("MerkezUndo", "M9 14L4.5 9.5L9 5M4.5 9.5H14a5.5 5.5 0 0 1 0 11H10") }

    /** Süzgeç: huni. */
    val Filter: ImageVector by lazy { outlinedPath("MerkezFilter", "M4 5H20L14 12.5V19L10 17V12.5Z") }

    /** Sürükleme tutamağı: altı nokta. */
    val DragHandle: ImageVector by lazy { outlinedPath("MerkezDragHandle", "M9 6H9.01M15 6H15.01M9 12H9.01M15 12H15.01M9 18H9.01M15 18H15.01") }

    /** Sil: çöp kutusu. */
    val Trash: ImageVector by lazy { outlinedPath("MerkezTrash", "M4.5 7H19.5M10 7V4.5H14V7M6.5 7L7.5 20H16.5L17.5 7M10 11V16M14 11V16") }

    /** Düzenle: kalem. */
    val Edit: ImageVector by lazy { outlinedPath("MerkezEdit", "M15.5 4.5L19.5 8.5L8.5 19.5H4.5V15.5ZM13 7L17 11") }

    /** Kopyala: üst üste iki sayfa. */
    val Copy: ImageVector by lazy { outlinedPath("MerkezCopy", "M9 9H19.5V19.5H9ZM15 9V4.5H4.5V15H9") }

    /** Yapıştır: pano. */
    val Paste: ImageVector by lazy { outlinedPath("MerkezPaste", "M8.5 5.5H6V20.5H18V5.5H15.5M9 3.5H15V7H9Z") }

    /** Paylaş: üç düğüm. */
    val Share: ImageVector by lazy { outlinedPath("MerkezShare", "M15.7 5.5a2.3 2.3 0 1 1 4.6 0a2.3 2.3 0 1 1 -4.6 0ZM3.7 12a2.3 2.3 0 1 1 4.6 0a2.3 2.3 0 1 1 -4.6 0ZM15.7 18.5a2.3 2.3 0 1 1 4.6 0a2.3 2.3 0 1 1 -4.6 0ZM8 10.9L16 6.6M8 13.1L16 17.4") }

    /** Sabitle: raptiye. */
    val Pin: ImageVector by lazy { outlinedPath("MerkezPin", "M9 4H15L14 10L17.5 13.5H6.5L10 10ZM12 13.5V20") }

    /** Arşiv: kutu. */
    val Archive: ImageVector by lazy { outlinedPath("MerkezArchive", "M3.5 4.5H20.5V8.5H3.5ZM5 8.5V19.5H19V8.5M10 12.5H14") }

    /** Görsel: dağ ve güneş. */
    val Image: ImageVector by lazy { outlinedPath("MerkezImage", "M3.5 5H20.5V19H3.5ZM3.5 16L9 11L14 15.5L16.5 13.5L20.5 17M15.5 9H15.51") }

    /** Alıntı: iki tırnak. */
    val Quote: ImageVector by lazy { outlinedPath("MerkezQuote", "M5 17.5C7.5 16.5 9 14.5 9 11.5V7H4.5V11.5H9M15 17.5C17.5 16.5 19 14.5 19 11.5V7H14.5V11.5H19") }

    /** Telefon ahizesi. */
    val Phone: ImageVector by lazy { outlinedPath("MerkezPhone", "M5 4.5H8.5L10 8.5L8 10C9 12.2 11.8 15 14 16L15.5 14L19.5 15.5V19C19.5 19.6 19 20 18.5 20C10.5 19.5 4.5 13.5 4 5.5C4 5 4.4 4.5 5 4.5Z") }

    /** Ahize ve çapraz çizgi: arama engelleyici. */
    val PhoneOff: ImageVector by lazy { outlinedPath("MerkezPhoneOff", "M5 4.5H8.5L10 8.5L8 10C9 12.2 11.8 15 14 16L15.5 14L19.5 15.5V19C19.5 19.6 19 20 18.5 20C10.5 19.5 4.5 13.5 4 5.5C4 5 4.4 4.5 5 4.5ZM13.5 4.5L19.5 10.5M19.5 4.5L13.5 10.5") }

    /** Aramayı bitir: yatık ahize. */
    val CallEnd: ImageVector by lazy { outlinedPath("MerkezCallEnd", "M3 14.5C3 12 7 9.5 12 9.5C17 9.5 21 12 21 14.5V16.5L17 15.5V13.2C15.8 12.7 14 12.4 12 12.4C10 12.4 8.2 12.7 7 13.2V15.5L3 16.5Z") }

    /** Bildirim: zil. */
    val Bell: ImageVector by lazy { outlinedPath("MerkezBell", "M6 16.5V11a6 6 0 0 1 12 0V16.5L19.5 18H4.5L6 16.5ZM10 20.5H14") }

    /** Mikrofon. */
    val Mic: ImageVector by lazy { outlinedPath("MerkezMic", "M9 6.5a3 3 0 0 1 6 0V11.5a3 3 0 0 1 -6 0ZM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V20.5") }

    /** Ses: hoparlör ve dalgalar. */
    val Volume: ImageVector by lazy { outlinedPath("MerkezVolume", "M4 9.5H7.5L12 5.5V18.5L7.5 14.5H4ZM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11") }

    /** Titreşim: telefon ve iki yanında çizgiler. */
    val Vibrate: ImageVector by lazy { outlinedPath("MerkezVibrate", "M8 4.5H16V19.5H8ZM4.5 8.5V15.5M19.5 8.5V15.5M2 10.5V13.5M22 10.5V13.5") }

    /** Görünür: göz. */
    val Eye: ImageVector by lazy { outlinedPath("MerkezEye", "M2.5 12C4.8 7.8 8.2 5.5 12 5.5C15.8 5.5 19.2 7.8 21.5 12C19.2 16.2 15.8 18.5 12 18.5C8.2 18.5 4.8 16.2 2.5 12ZM9 12a3 3 0 1 1 6 0a3 3 0 1 1 -6 0Z") }

    /** Gizli: üstü çizili göz. */
    val EyeOff: ImageVector by lazy { outlinedPath("MerkezEyeOff", "M2.5 12C4.8 7.8 8.2 5.5 12 5.5C15.8 5.5 19.2 7.8 21.5 12C19.2 16.2 15.8 18.5 12 18.5C8.2 18.5 4.8 16.2 2.5 12ZM9 12a3 3 0 1 1 6 0a3 3 0 1 1 -6 0ZM4 4L20 20") }

    /** Anahtar. */
    val Key: ImageVector by lazy { outlinedPath("MerkezKey", "M4.5 15a3.5 3.5 0 1 1 7 0a3.5 3.5 0 1 1 -7 0ZM10.5 12.5L19.5 3.5M15.5 7.5L18 10M18 5L20.5 7.5") }

    /** Uyarı: üçgen içinde ünlem. */
    /** Hata: uyarının üçgeninden ayrı, daire içinde ünlem. İkisi yalnız renkle ayrılıyordu. */
    val Error: ImageVector by lazy { outlinedPath("MerkezError", "M3 12a9 9 0 1 1 18 0a9 9 0 1 1 -18 0ZM12 7.5V13M12 16.2V16.3") }

    val Warning: ImageVector by lazy { outlinedPath("MerkezWarning", "M12 4L21 19.5H3ZM12 10V14M12 16.8V16.9") }

    /** Ekran ajanı: imleç ve kıvılcım. */
    val Agent: ImageVector by lazy { outlinedPath("MerkezAgent", "M5 4V15L8 12.5L10 17.5L12.2 16.5L10.2 11.6L14 11.2ZM18 3.5C18.3 5.5 19 6.2 21 6.5C19 6.8 18.3 7.5 18 9.5C17.7 7.5 17 6.8 15 6.5C17 6.2 17.7 5.5 18 3.5Z") }

    /** Sorun giderme: İngiliz anahtarı. */
    val Wrench: ImageVector by lazy { outlinedPath("MerkezWrench", "M15 4a5 5 0 0 0 -4.7 6.7L4 17V20H7L13.3 13.7A5 5 0 0 0 20 9L17 12L13.5 10.5L12 7L15 4Z") }

    /** Uygulamalar: 2×2 kare. */
    val Apps: ImageVector by lazy { outlinedPath("MerkezApps", "M4.5 4.5H10.5V10.5H4.5ZM13.5 4.5H19.5V10.5H13.5ZM4.5 13.5H10.5V19.5H4.5ZM13.5 13.5H19.5V19.5H13.5Z") }

    /** Yüzen buton: yatay, uçları yuvarlak hap; kare duruyordu (kullanıcı 2026-12-13). */
    val FloatingButton: ImageVector by lazy { outlinedPath("MerkezFloatingButton", "M7 7H17A5 5 0 0 1 17 17H7A5 5 0 0 1 7 7Z") }

    /** Arama kartı: altında üç düğme olan kart (WhatsApp, SMS, Ara). */
    val CallCard: ImageVector by lazy { outlinedPath("MerkezCallCard", "M5 3.5H19A1.5 1.5 0 0 1 20.5 5V19A1.5 1.5 0 0 1 19 20.5H5A1.5 1.5 0 0 1 3.5 19V5A1.5 1.5 0 0 1 5 3.5ZM7 8H14M7 11H11M7.5 16a1 1 0 1 0 2 0a1 1 0 1 0 -2 0ZM11 16a1 1 0 1 0 2 0a1 1 0 1 0 -2 0ZM14.5 16a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z") }

    /** Pano: herkesin bildiği kıskaçlı pano; kopyala simgesine benziyordu. */
    val Clipboard: ImageVector by lazy { outlinedPath("MerkezClipboard", "M9 4.5H7A1.5 1.5 0 0 0 5.5 6V19.5A1.5 1.5 0 0 0 7 21H17A1.5 1.5 0 0 0 18.5 19.5V6A1.5 1.5 0 0 0 17 4.5H15M10 3H14A1 1 0 0 1 15 4V5A1 1 0 0 1 14 6H10A1 1 0 0 1 9 5V4A1 1 0 0 1 10 3ZM9 11H15M9 14.5H13") }

    /** Ekrana sor: daire içinde soru işareti. */
    val Question: ImageVector by lazy { outlinedPath("MerkezQuestion", "M3 12a9 9 0 1 1 18 0a9 9 0 1 1 -18 0ZM9.6 9.6a2.4 2.4 0 1 1 3.3 2.2C12.3 12.1 12 12.6 12 13.3V13.8M12 16.9V17") }

    /** Geçiş: karşılıklı iki ok. */
    val Swap: ImageVector by lazy { outlinedPath("MerkezSwap", "M4 8.5H19M15.5 5L19 8.5L15.5 12M20 15.5H5M8.5 12L5 15.5L8.5 19") }

    /** Kelime destesi: arkadan görünen ikinci kart. */
    val Cards: ImageVector by lazy { outlinedPath("MerkezCards", "M7 6.5H19.5V19.5H7ZM4.5 16.5V4H16") }

    /** Widget: üç kare ve sağ üstte döndürülmüş kare; "Kartlar" kopyalaya benziyordu. */
    val Widgets: ImageVector by lazy {
        outlinedPath(
            "MerkezWidgets",
            "M4 4H10.5V10.5H4ZM4 13.5H10.5V20H4ZM13.5 13.5H20V20H13.5ZM16.75 3L20.75 7L16.75 11L12.75 7Z",
        )
    }

    /** Gönder: kâğıt uçak. */
    val Send: ImageVector by lazy { outlinedPath("MerkezSend", "M4 4.5L20.5 12L4 19.5L6.5 12ZM6.5 12H12") }

    /** Durdur: kare. */
    val Stop: ImageVector by lazy { outlinedPath("MerkezStop", "M7 7H17V17H7Z") }

    /** Sohbet: konuşma balonu. */
    val Chat: ImageVector by lazy { outlinedPath("MerkezChat", "M4 5.5H20V16H10L5.5 19.5V16H4Z") }

    /** Kısa mesaj: satırlı balon. */
    val Sms: ImageVector by lazy { outlinedPath("MerkezSms", "M4 5.5H20V16H10L5.5 19.5V16H4ZM8 9.5H16M8 12.5H13") }

    /** Ana ekran: ev. */
    val Home: ImageVector by lazy { outlinedPath("MerkezHome", "M4 11L12 4.5L20 11M6 9.5V19.5H18V9.5M10 19.5V14H14V19.5") }

    /** Son uygulamalar: kare. */
    val Recents: ImageVector by lazy { outlinedPath("MerkezRecents", "M5 5H19V19H5Z") }

    /** Klasör. */
    val Folder: ImageVector by lazy { outlinedPath("MerkezFolder", "M3.5 5.5H9.5L11.5 8H20.5V18.5H3.5Z") }

    /** İnternet: dalgalar. */
    val Wifi: ImageVector by lazy { outlinedPath("MerkezWifi", "M3 9.5a13 13 0 0 1 18 0M6 12.8a8.5 8.5 0 0 1 12 0M9 16a4 4 0 0 1 6 0M12 19H12.01") }

    /** Banka: sütunlu bina. */
    val Bank: ImageVector by lazy { outlinedPath("MerkezBank", "M3.5 9L12 4L20.5 9ZM5.5 9V17M9.8 9V17M14.2 9V17M18.5 9V17M3.5 20H20.5") }

    /** Saat. */
    val Leaf: ImageVector by lazy { outlinedPath("MerkezLeaf", "M6.5 17.5C3.5 11 9 4.5 19.5 4.5C20 14.5 13.5 20.5 6.5 17.5ZM4 20.5C6.5 15.5 10 12 14.5 9.5") }

    val Clock: ImageVector by lazy { outlinedPath("MerkezClock", "M3 12a9 9 0 1 1 18 0a9 9 0 1 1 -18 0ZM12 7.5V12L15 14") }

    /** Dolu bir daire. Yay komutlarıyla; `addOval` vektör yolunda yok. */
    private fun PathBuilder.dot(centerX: Float, centerY: Float, radius: Float = 1.9f) {
        moveTo(centerX - radius, centerY)
        arcToRelative(radius, radius, 0f, true, true, radius * 2, 0f)
        arcToRelative(radius, radius, 0f, true, true, -radius * 2, 0f)
        close()
    }

    /**
     * İçi boş, çizgiyle çizilen simge. Rengi çağıran taraf veriyor:
     * [Color.Black] burada yalnızca "ne verilirse onunla boya" demek —
     * `Icon` bileşeni tint uyguluyor.
     */
    private fun outlined(name: String, pathData: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = { pathData() },
            )
        }.build()

    /** Yol dizesinden çizgi simgesi; [outlined] ile aynı kalem. */
    private fun outlinedPath(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(pathData),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()

    private fun filled(name: String, pathData: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black), pathBuilder = { pathData() })
        }.build()
}

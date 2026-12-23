package com.ahmety.uygulama.ui.permissions

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.ahmety.uygulama.feature.gestures.QuickCursorService
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Uygulamanın çalışması için gereken izinler.
 *
 * Bu uygulama Play Store'a çıkmadığı için mağazanın kısıtladığı izinleri
 * (tüm dosyalara erişim, tam saatinde alarm, arka planda kapanmama)
 * serbestçe isteyebiliyoruz. Yine de her izin tek tek isteniyor ve ne işe
 * yaradığı satırındaki ⓘ'de yazıyor; toptan bir "hepsine izin ver" düğmesi yok.
 */
enum class PermissionKind {
    /** Sistem diyaloğuyla istenen normal çalışma zamanı izni. */
    RUNTIME,

    /** Ayarlar ekranına yönlendirerek verilen özel izin. */
    SPECIAL,
}

/**
 * İzinler sayfasındaki grup adları, görünme sırasıyla.
 *
 * Eskiden on bir izin tek uzun listedeydi ve hangisinin neye yaradığı
 * yalnız uzun basınca okunuyordu. Diğer sayfasının gruplarına benzer
 * başlıklar, bir izni hangi özelliğin istediğini ilk bakışta söylüyor.
 */
object PermissionGroups {
    const val BASIC = "Temel"
    const val EDGE = "Kenar, imleç ve ekran"
    const val PHONE = "Telefon"
    const val CALENDAR = "Takvim ve hatırlatma"
    const val FILES = "Dosyalar ve güncelleme"
    const val DEVELOPER = "Geliştirici"

    val ORDER = listOf(BASIC, EDGE, PHONE, CALENDAR, FILES, DEVELOPER)
}

data class PermissionSpec(
    val id: String,
    /** Kısa: dar telefonda ⓘ ve düğmenin yanında tek satıra sığsın. */
    val title: String,
    /** Neden istendiği; satırda görünmez, ⓘ ile açılır. */
    val rationale: String,
    val kind: PermissionKind,
    /** RUNTIME izinler için istenecek Android izin adları. */
    val manifestPermissions: List<String> = emptyList(),
    val isGranted: (Context) -> Boolean,
    /**
     * SPECIAL izinler için ayarlar ekranını açan intent. null ise izin
     * telefondan verilemiyor (bilgisayardan verilen izin); satır yalnız
     * durumu gösteriyor.
     */
    val settingsIntent: ((Context) -> Intent)? = null,
    /** [PermissionGroups] içindeki grup adı. */
    val group: String = PermissionGroups.BASIC,
    /** Grup içindeki sıra; eksikler yine de öne alınıyor. */
    val sort: Int = 0,
)

/** Uygulamanın kendi ayar sayfası: özel ekranı olmayan izinlerin ortak kapısı. */
private fun appDetails(context: Context): Intent = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.fromParts("package", context.packageName, null),
)

/**
 * Bütün izinler.
 *
 * @param includeDeveloper bilgisayardan verilen "güvenli ayarları yazma"
 *  izni de listeye girsin mi. Varsayılan hayır: telefondan verilemeyen bir
 *  izin Diğer sekmesindeki "izin eksik" rozetini hiç sönmeyecek şekilde
 *  yakardı. İzinler sayfası onu yalnız durum olarak gösterir.
 */
fun permissionSpecs(includeDeveloper: Boolean = false): List<PermissionSpec> = buildList {
    // --- Temel ---------------------------------------------------------
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(
            PermissionSpec(
                id = "notifications",
                title = "Bildirimler",
                rationale = "Hatırlatmalar, takvim bildirimi ve uyarılar bildirimle geliyor; izin yoksa hiçbiri görünmez.",
                kind = PermissionKind.RUNTIME,
                manifestPermissions = listOf(Manifest.permission.POST_NOTIFICATIONS),
                isGranted = { it.hasPermission(Manifest.permission.POST_NOTIFICATIONS) },
                group = PermissionGroups.BASIC,
                sort = 0,
            ),
        )
    }

    add(
        PermissionSpec(
            id = "battery",
            title = "Arka planda çalışma",
            rationale = "Android, pil tasarrufu için uygulamayı uyutabiliyor. Bu izinle hatırlatmalar ve " +
                "kenar hizmeti arka planda çalışmayı sürdürür.",
            kind = PermissionKind.SPECIAL,
            isGranted = { context ->
                val powerManager = context.getSystemService(PowerManager::class.java)
                powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
            },
            settingsIntent = { context ->
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.fromParts("package", context.packageName, null),
                )
            },
            group = PermissionGroups.BASIC,
            sort = 1,
        ),
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        // Android, uzun süre açılmayan uygulamanın izinlerini kendiliğinden
        // geri alıyor; telefon seyrek kullanılınca erişilebilirlik hizmeti de
        // bu yüzden düşebiliyor. Ayrı bir ekranı yok: uygulama bilgisinde
        // "kullanılmıyorsa izinleri kaldır" anahtarı kapatılıyor.
        add(
            PermissionSpec(
                id = "auto_revoke",
                title = "Kalıcı izinler",
                rationale = "Android, uzun süre açılmayan uygulamanın izinlerini geri alır. Açılan sayfada " +
                    "kullanılmayan uygulamanın izinlerini kaldırma ayarını kapat.",
                kind = PermissionKind.SPECIAL,
                isGranted = { context ->
                    runCatching { context.packageManager.isAutoRevokeWhitelisted }
                        .getOrDefault(false)
                },
                settingsIntent = ::appDetails,
                group = PermissionGroups.BASIC,
                sort = 2,
            ),
        )
    }

    // --- Kenar, imleç ve ekran ------------------------------------------
    // Erişilebilirlik hizmeti sistem tarafından kendiliğinden kapatılabiliyor
    // (üreticinin pil temizleyicisi, uzun süre kullanılmayan uygulama); o
    // yüzden durumu burada görünüp tek dokunuşla geri açılabilmeli. Kenar
    // hareketleri ve imleç tek hizmette: listede tek satır.
    add(
        PermissionSpec(
            id = "quick_cursor",
            title = "Kenar ve imleç",
            rationale = "Kenardan kaydırma, fare imleci ve yüzen buton Android'in erişilebilirlik " +
                "hizmetiyle çalışır. Açılan sayfada MyUygulama'yı bulup aç.",
            kind = PermissionKind.SPECIAL,
            // Ayarda açık olması yetmiyor: hizmet bağlı değilse (temizleyici
            // kapattıysa) eksik sayılıyor, satır kapatıp açmaya götürüyor.
            isGranted = { it.isEdgeServiceWorking() },
            settingsIntent = { Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
            group = PermissionGroups.EDGE,
            sort = 0,
        ),
    )

    // Xiaomi'de otomatik başlatma kapalıysa temizleyici süreci öldürdükten
    // sonra sistem erişilebilirlik hizmetini yeniden başlatmıyor; uygulama
    // açılıyor ama kenar, imleç, arama düğmeleri çalışmıyor.
    if (isMiui) {
        add(
            PermissionSpec(
                id = "miui_autostart",
                title = "Otomatik başlatma",
                rationale = "Xiaomi telefon temizlenince hizmeti kapatır; bu ayar açıksa hizmet kendiliğinden yeniden başlar.",
                kind = PermissionKind.SPECIAL,
                isGranted = { miuiOp(it, 10008) ?: true },
                settingsIntent = { context ->
                    val autostart = Intent().setComponent(
                        android.content.ComponentName(
                            "com.miui.securitycenter",
                            "com.miui.permcenter.autostart.AutoStartManagementActivity",
                        ),
                    )
                    if (context.packageManager.resolveActivity(autostart, 0) != null) autostart else appDetails(context)
                },
                group = PermissionGroups.EDGE,
                sort = 1,
            ),
        )
    }

    // Bankalar (Enpara gibi) ekranlarını erişilebilirlikten gizliyor; bu izin
    // olmadan önceki uygulamaya geçiş onları göremiyor.
    add(
        PermissionSpec(
            id = "usage_access",
            title = "Kullanım erişimi",
            rationale = "Önceki uygulamaya geçiş, en son hangi uygulamada olduğunu buradan öğrenir.",
            kind = PermissionKind.SPECIAL,
            isGranted = { context ->
                runCatching {
                    context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        context.packageName,
                    ) == AppOpsManager.MODE_ALLOWED
                }.getOrDefault(false)
            },
            settingsIntent = { context ->
                Intent(
                    Settings.ACTION_USAGE_ACCESS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
            },
            group = PermissionGroups.EDGE,
            sort = 1,
        ),
    )

    // Ses yalnız mikrofona dokunup konuşurken kaydediliyor ve yazıya
    // çevrilmek üzere OpenAI'ye gidiyor.
    add(
        PermissionSpec(
            id = "microphone",
            title = "Mikrofon",
            rationale = "Sesli yazma ve sesli soru için. Yalnız sen başlatınca kaydeder.",
            kind = PermissionKind.RUNTIME,
            manifestPermissions = listOf(Manifest.permission.RECORD_AUDIO),
            isGranted = { it.hasPermission(Manifest.permission.RECORD_AUDIO) },
            group = PermissionGroups.EDGE,
            sort = 2,
        ),
    )

    // --- Telefon ---------------------------------------------------------
    // Numara telefondan çıkmıyor; yalnız görüşmenin bittiğini ve son
    // aramanın numarasını öğrenmek için.
    add(
        PermissionSpec(
            id = "calls",
            title = "Arama kaydı",
            rationale = "Görüşme bitince çıkan mesaj kartı aramanın numarasını buradan okur; karttaki Ara düğmesi " +
                "de bununla arar.",
            kind = PermissionKind.RUNTIME,
            // CALL_PHONE: karttaki "Ara" doğrudan arasın, arama ekranına atmasın.
            manifestPermissions = listOf(
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.CALL_PHONE,
            ),
            isGranted = {
                it.hasPermission(Manifest.permission.READ_PHONE_STATE) &&
                    it.hasPermission(Manifest.permission.READ_CALL_LOG) &&
                    it.hasPermission(Manifest.permission.CALL_PHONE)
            },
            group = PermissionGroups.PHONE,
            sort = 0,
        ),
    )

    // Aramalar sayfası bunu kendi satırında da istiyor; burada da görünsün ki
    // eksik izinlerin hepsi tek yerden okunabilsin.
    add(
        PermissionSpec(
            id = "answer_calls",
            title = "Aramaları yanıtlama",
            rationale = "Gelen aramada Cevapla ve Reddet düğmeleri bu izinle çalışır.",
            kind = PermissionKind.RUNTIME,
            manifestPermissions = listOf(
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.ANSWER_PHONE_CALLS,
            ),
            isGranted = {
                it.hasPermission(Manifest.permission.READ_PHONE_STATE) &&
                    it.hasPermission(Manifest.permission.ANSWER_PHONE_CALLS)
            },
            group = PermissionGroups.PHONE,
            sort = 1,
        ),
    )

    // Bildirim süzgeci bu erişimle çalışıyor; sürekli bağlı olduğu için
    // kenar ve imleç hizmetinin kapanmasını da o fark ediyor.
    add(
        PermissionSpec(
            id = "notification_access",
            title = "Bildirim erişimi",
            rationale = "Bildirim engelleyici, istemediğin bildirimleri bu erişimle gizler.",
            kind = PermissionKind.SPECIAL,
            isGranted = { context ->
                context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
            },
            settingsIntent = { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
            group = PermissionGroups.PHONE,
            sort = 2,
        ),
    )

    // --- Takvim ve hatırlatma -------------------------------------------
    // Takvim cihazdaki sağlayıcı üzerinden okunup yazılıyor; ayrı bir hesap
    // girişine gerek kalmıyor.
    add(
        PermissionSpec(
            id = "calendar",
            title = "Takvim",
            rationale = "Telefondaki takvimi okumak ve takvime yazmak için.",
            kind = PermissionKind.RUNTIME,
            manifestPermissions = listOf(
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR,
            ),
            isGranted = {
                it.hasPermission(Manifest.permission.READ_CALENDAR) &&
                    it.hasPermission(Manifest.permission.WRITE_CALENDAR)
            },
            group = PermissionGroups.CALENDAR,
            sort = 0,
        ),
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Verilmezse Android hatırlatmaları pil için toplayıp geciktiriyor.
        add(
            PermissionSpec(
                id = "exact_alarm",
                title = "Dakik hatırlatma",
                rationale = "Verilmezse Android hatırlatmaları geciktirebilir.",
                kind = PermissionKind.SPECIAL,
                isGranted = { context ->
                    val alarmManager = context.getSystemService(AlarmManager::class.java)
                    alarmManager?.canScheduleExactAlarms() == true
                },
                settingsIntent = { context ->
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.fromParts("package", context.packageName, null),
                    )
                },
                group = PermissionGroups.CALENDAR,
                sort = 1,
            ),
        )
    }

    // --- Dosyalar ve güncelleme -----------------------------------------
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        // Görünür klasörde dursun ki uygulama silinse de dosyalar kalsın.
        add(
            PermissionSpec(
                id = "all_files",
                title = "Dosya erişimi",
                rationale = "PDF'ler ve yedekler telefondaki MyUygulama klasöründe durur; uygulama silinse de kalır.",
                kind = PermissionKind.SPECIAL,
                isGranted = { Environment.isExternalStorageManager() },
                settingsIntent = { context ->
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.fromParts("package", context.packageName, null),
                    )
                },
                group = PermissionGroups.FILES,
                sort = 0,
            ),
        )
    }

    // Play Store'da olmadığımız için güncellemeyi uygulama kendisi kuruyor;
    // Android buna ancak kullanıcı bir kez izin verirse müsaade ediyor.
    add(
        PermissionSpec(
            id = "install_packages",
            title = "Uygulama yükleme",
            rationale = "Güncellemeler uygulamanın içinden bu izinle kurulur. Android'de adı 'Bilinmeyen uygulamaları yükle'.",
            kind = PermissionKind.SPECIAL,
            isGranted = { context -> context.packageManager.canRequestPackageInstalls() },
            settingsIntent = { context ->
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", context.packageName, null),
                )
            },
            group = PermissionGroups.FILES,
            sort = 1,
        ),
    )

    // --- Geliştirici -----------------------------------------------------
    // Telefondan verilemiyor, yalnız bilgisayardan adb ile. Verilirse bekçi
    // kapanan hizmeti kendisi geri açıyor. Komut Sorun giderme'de.
    if (includeDeveloper) {
        add(
            PermissionSpec(
                id = "write_secure_settings",
                title = "Güvenli ayarlar",
                rationale = "Kapanan kenar hizmetini uygulama kendisi yeniden açabilir. Telefondan verilemez; " +
                    "bilgisayarda çalıştırılacak komut Araçlar › Sorun giderme'de.",
                kind = PermissionKind.SPECIAL,
                isGranted = { it.hasPermission(Manifest.permission.WRITE_SECURE_SETTINGS) },
                settingsIntent = null,
                group = PermissionGroups.DEVELOPER,
                sort = 0,
            ),
        )
    }
}

/**
 * Erişilebilirlik servisi açık mı.
 *
 * Sistem açık servisleri iki nokta üst üste ile ayrılmış tek bir dizide
 * tutuyor; kendi servisimizi orada arıyoruz. Adlar karıştırılmadığı için
 * (R8 kuralında `-dontobfuscate`) sınıf adı çalışma zamanında da aynı.
 */
fun Context.isAccessibilityServiceOn(serviceClassName: String): Boolean {
    val enabled = Settings.Secure.getString(
        contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    val target = "$packageName/$serviceClassName"
    return enabled.split(':').any { it.trim().equals(target, ignoreCase = true) }
}

/** Kenar ve imleç hizmeti ayarda açık ve gerçekten çalışıyor mu. */
fun Context.isEdgeServiceWorking(): Boolean =
    isAccessibilityServiceOn(QuickCursorService::class.java.name) && QuickCursorService.isRunning()

/** Ayarda açık görünüyor ama hizmet bağlı değil: kapatıp açmak gerekiyor. */
fun Context.isEdgeServiceStuck(): Boolean =
    isAccessibilityServiceOn(QuickCursorService::class.java.name) && !QuickCursorService.isRunning()

/** Xiaomi / Redmi / Poco (MIUI, HyperOS). */
val isMiui: Boolean
    get() = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
        Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

/**
 * MIUI kendi izinlerini AppOps'ta tutuyor; gizli yöntemle okunuyor. Okunamazsa
 * null (bilinmiyor). 10008 otomatik başlatma. My Asistan'daki okuma ile aynı.
 */
private fun miuiOp(context: Context, op: Int): Boolean? = try {
    val ops = context.getSystemService(AppOpsManager::class.java)
    val m = AppOpsManager::class.java.getMethod(
        "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java,
    )
    (m.invoke(ops, op, Process.myUid(), context.packageName) as Int) == AppOpsManager.MODE_ALLOWED
} catch (e: Exception) {
    null
}

fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

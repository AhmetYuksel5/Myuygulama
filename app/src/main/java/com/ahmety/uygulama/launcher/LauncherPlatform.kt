package com.ahmety.uygulama.launcher

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.ContactsContract
import android.util.LruCache
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import com.ahmety.uygulama.R
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LauncherApp(val pkg: String, val label: String)

data class LauncherContact(val name: String, val number: String, val contactId: Long = 0, val lookupKey: String = "")

/** Başlatıcının telefona dokunan işleri: uygulama listesi, simgeler, niyetler, rehber. */
object LauncherPlatform {

    /** Kendi başlatıcı etkinliğimiz listede yer almasın; uygulamanın ana simgesi kalsın. */
    suspend fun apps(context: Context): List<LauncherApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val collator = Collator.getInstance(Locale.forLanguageTag("tr")).apply { strength = Collator.SECONDARY }
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo?.name != LauncherActivity::class.java.name && it.activityInfo?.name?.endsWith(".launcher.LauncherIcon") != true }
                .distinctBy { it.activityInfo?.packageName }
                .mapNotNull { r ->
                    val pkg = r.activityInfo?.packageName ?: return@mapNotNull null
                    r.activityInfo.applicationInfo?.sourceDir?.let { sources[pkg] = it }
                    LauncherApp(pkg, r.loadLabel(pm).toString())
                }
                .sortedWith { a, b -> collator.compare(a.label, b.label) }
        }.getOrDefault(emptyList())
    }

    /**
     * Simgeler en büyük ayar boyunda bir kez çözülüp saklanıyor: boy
     * kaydırıcısı oynarken yeniden çözmek takılma yapardı. 16 MB'ta yüzü aşkın
     * uygulamalı telefonda çekmecenin simgeleri birbirini önbellekten atıyor,
     * çekmece her açılışta simgeleri yeniden yüklüyor ve titriyordu (kullanıcı
     * 2026-12-18). Artık belleğin altıda biri (en az 32 MB): bütün simgeler sığıyor.
     */
    private val icons = object : LruCache<String, ImageBitmap>(
        maxOf(32L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    // Kurulum yolu her güncellemede değişiyor: simge hangi yoldan okunduysa yanında duruyor,
    // yol değişince yeniden okunuyor. Süreç günlerce yaşadığı için güncellenen uygulamanın
    // eski simgesi kalıyordu.
    private val sources = ConcurrentHashMap<String, String>()
    private val readFrom = ConcurrentHashMap<String, String>()

    /** Yenilenen simgenin sayacı; ekrandaki çizimler yenisini alsın diye. */
    private val iconVersions = mutableStateMapOf<String, Int>()

    /**
     * Uygulama kurulunca, kaldırılınca, güncellenince haber verir; dönen iş dinlemeyi
     * bırakır. Kaldırma arka planda sürerken ana ekran öne geliyor, o andaki liste eski kalıyordu.
     */
    fun onPackagesChanged(context: Context, changed: () -> Unit): () -> Unit {
        val la = context.applicationContext.getSystemService(LauncherApps::class.java) ?: return {}
        val mine = Process.myUserHandle()
        val callback = object : LauncherApps.Callback() {
            override fun onPackageAdded(pkg: String?, user: UserHandle?) = tell(user)
            override fun onPackageRemoved(pkg: String?, user: UserHandle?) = tell(user)
            override fun onPackageChanged(pkg: String?, user: UserHandle?) = tell(user)
            override fun onPackagesAvailable(pkgs: Array<out String>?, user: UserHandle?, replacing: Boolean) = Unit
            override fun onPackagesUnavailable(pkgs: Array<out String>?, user: UserHandle?, replacing: Boolean) = Unit

            private fun tell(user: UserHandle?) {
                if (user == mine) changed()
            }
        }
        runCatching { la.registerCallback(callback, Handler(Looper.getMainLooper())) }.onFailure { return {} }
        return { runCatching { la.unregisterCallback(callback) } }
    }

    /**
     * Uygulama listesi gelince bütün simgeler arka planda önceden çözülüyor: çekmece ilk
     * açıldığında da simgeler boş kutu olarak görünüp sonradan gelmiyor.
     */
    suspend fun prewarm(context: Context, pkgs: List<String>) = withContext(Dispatchers.IO) {
        val px = (LauncherStore.ICON_RANGE.last * context.resources.displayMetrics.density).toInt()
        pkgs.forEach { pkg ->
            val source = sources[pkg].orEmpty()
            val known = icons.get(pkg) != null
            val updated = known && (readFrom.putIfAbsent(pkg, source) ?: source) != source
            if (!known || updated) {
                runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap() }
                    .getOrNull()?.let {
                        icons.put(pkg, it)
                        readFrom[pkg] = source
                        // Önce yeni resim konuyor, sonra haber veriliyor: ekrandaki simge arada boş kutuya dönmesin.
                        if (updated) iconVersions[pkg] = (iconVersions[pkg] ?: 0) + 1
                    }
            }
        }
    }

    @Composable
    fun rememberIcon(pkg: String, original: Boolean = false): ImageBitmap? {
        val context = LocalContext.current
        val customs by LauncherStore.customIcons.collectAsState()
        val customOn by LauncherStore.customIconsOn.collectAsState()
        // Sabitlenen kısayolun tek simgesi kaydedilen resim; özel simgeler kapalıyken de o çiziliyor.
        val custom = if ((customOn || pkg.startsWith(PinnedShortcuts.PREFIX)) && !original) customs[pkg] else null
        // Önbellek anahtarı kaynağa göre: aynı uygulamanın asıl ve özel simgesi karışmasın.
        val key = custom?.let { CustomIcons.cacheKey(it) } ?: pkg
        // Anahtar değişince eski resim değer olarak kalıyordu ve "boşsa yükle" denetimi yeni
        // resmi hiç yüklemiyordu: simge değiştirilince ekrana ancak yeniden açılışta yansıyordu
        // (kullanıcı 2026-12-15). Her anahtarda önce önbelleğe bakılıyor, yoksa yükleniyor.
        val icon by produceState(icons.get(key), key, iconVersions[key]) {
            value = icons.get(key)
            if (value == null) {
                value = withContext(Dispatchers.IO) {
                    val px = (LauncherStore.ICON_RANGE.last * context.resources.displayMetrics.density).toInt()
                    val chosen = runCatching {
                        when (custom) {
                            is CustomIcon.Image -> BitmapFactory.decodeFile(LauncherIconFiles.file(context, custom.id).path)
                                ?.asImageBitmap()
                            is CustomIcon.OtherApp -> context.packageManager.getApplicationIcon(custom.pkg)
                                .toBitmap(px, px).asImageBitmap()
                            null -> null
                        }
                    }.getOrNull()?.also { icons.put(key, it) }
                    chosen ?: ownIcon(context, pkg, px)
                }
            }
        }
        return icon
    }

    /**
     * Öğenin kendi simgesi; seçilen özel simge okunamayınca da (kaynağı kaldırılmış uygulama,
     * silinmiş resim) bu çiziliyor, gri kutu kalmasın. Resmi olmayan sabitlenmiş kısayolda
     * sahibi uygulamanınki. Özel simgenin anahtarıyla değil kendi kimliğiyle saklanıyor.
     */
    private fun ownIcon(context: Context, pkg: String, px: Int): ImageBitmap? = icons.get(pkg) ?: runCatching {
        context.packageManager.getApplicationIcon(PinnedShortcuts.parse(pkg)?.first ?: pkg).toBitmap(px, px).asImageBitmap()
    }.getOrNull()?.also { icons.put(pkg, it) }

    /** [hint]: simge bir kişi kısayoluysa o kişi; WhatsApp onun satırıyla açılıyor. */
    fun run(context: Context, action: IconAction, hint: ContactShortcut? = null) {
        when (action) {
            IconAction.None -> Unit
            is IconAction.App -> {
                // Sabitlenmiş kısayol da dokununca App(kimlik) olarak geliyor.
                if (action.pkg.startsWith(PinnedShortcuts.PREFIX)) {
                    if (!PinnedShortcuts.start(context, action.pkg)) toast(context, "Kısayol açılamadı")
                    return
                }
                val intent = context.packageManager.getLaunchIntentForPackage(action.pkg)
                if (intent == null) toast(context, "Uygulama bulunamadı") else start(context, intent)
            }
            is IconAction.Call -> call(context, action.number)
            is IconAction.WhatsApp -> whatsApp(context, action.number, hint)
            is IconAction.Web -> {
                val url = action.url.trim().let { if (it.contains("://")) it else "https://$it" }
                start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    /** İzin verildiyse doğrudan arar, yoksa numara yazılı arama ekranı. */
    fun call(context: Context, number: String) {
        val direct = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val uri = Uri.parse("tel:" + Uri.encode(number))
        start(context, Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri))
    }

    /**
     * Sohbet doğrudan açılıyor (rehber satırı, yoksa whatsapp://send);
     * ikisi de olmazsa (WhatsApp kurulu değil) son çare wa.me.
     */
    fun whatsApp(context: Context, number: String, hint: ContactShortcut? = null) {
        if (ContactLinks.openWhatsApp(context, number, hint)) return
        val d = PhoneNumbers.e164Digits(number) ?: LauncherSearch.digits(number)
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d")))
    }

    /** Sistemin uygulama bilgisi sayfası (izinler, depolama, zorla durdur). */
    fun appInfo(context: Context, pkg: String) =
        start(context, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    /** Sistemin kaldırma onayı; kaldırılınca simge kendiliğinden düşüyor. */
    fun uninstall(context: Context, pkg: String) =
        start(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))

    /** Hizmet kapalıysa sessizce hiçbir şey olmuyor (kullanıcı istemişti: uyarı yok). */
    fun lockScreen() {
        runCatching { com.ahmety.uygulama.feature.gestures.QuickCursorService.lockScreen() }
    }

    private fun start(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { toast(context, "Açılamadı") }
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun hasContacts(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Rehber bir kez okunup bellekte süzülüyor; her harfte sorgu yavaştı. */
    suspend fun contacts(context: Context): List<LauncherContact> = withContext(Dispatchers.IO) {
        if (!hasContacts(context)) return@withContext emptyList()
        runCatching {
            val out = ArrayList<LauncherContact>()
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ),
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val number = c.getString(1) ?: continue
                    out += LauncherContact(name, number, c.getLong(2), c.getString(3).orEmpty())
                }
            }
            // Aynı kişinin aynı numarası farklı yazımla birden çok satırda olabiliyor.
            out.distinctBy { it.name to LauncherSearch.digits(it.number).takeLast(10) }
        }.getOrDefault(emptyList())
    }

    fun canPin(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Telefonun ana ekranına başlatıcıya giden ikinci bir simge. */
    fun pinShortcut(context: Context): Boolean {
        if (!canPin(context)) return false
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(context, LauncherActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val info = ShortcutInfoCompat.Builder(context, "baslatici")
            .setShortLabel("Başlatıcı")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_baslatici))
            .setIntent(intent)
            .build()
        return runCatching { ShortcutManagerCompat.requestPinShortcut(context, info, null) }.getOrDefault(false)
    }
}

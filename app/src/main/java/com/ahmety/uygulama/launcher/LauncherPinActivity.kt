package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.graphics.drawable.toBitmap

/**
 * Başka bir uygulamanın "ana ekrana ekle" isteği (WhatsApp'ta grup ›
 * Kısayol ekle gibi). Sistem bu isteği varsayılan ana ekranın bu ekranına
 * gönderiyor; kabul edince kısayol ana sayfaya simge olarak düşüyor
 * (kullanıcı 2026-12-14: "WhatsApp grubu kısayolunu da ekle"). Sormadan
 * ekliyor: kullanıcı isteği zaten öbür uygulamada onayladı.
 */
class LauncherPinActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 26 && savedInstanceState == null) accept()
        finish()
    }

    private fun accept() {
        val la = getSystemService(LauncherApps::class.java) ?: return
        val request = runCatching { la.getPinItemRequest(intent) }.getOrNull() ?: return
        LauncherStore.load(this)
        val (id, label) = PinnedShortcuts.accept(this, request) ?: return
        val added = LauncherStore.addShortcut(id, label)
        Toast.makeText(this, if (added) "Ana ekrana eklendi" else "Zaten ana ekranda", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Ana sayfadaki sabitlenmiş kısayol: kimliği "kisayol:<paket>/<kısayol kimliği>".
 * Paket adında "/" olmadığı için ilk bölü işareti ayırıcı.
 */
object PinnedShortcuts {
    const val PREFIX = "kisayol:"

    fun itemId(pkg: String, shortcutId: String) = "$PREFIX$pkg/$shortcutId"

    fun parse(itemId: String): Pair<String, String>? {
        if (!itemId.startsWith(PREFIX)) return null
        val body = itemId.removePrefix(PREFIX)
        val slash = body.indexOf('/')
        if (slash <= 0 || slash == body.length - 1) return null
        return body.substring(0, slash) to body.substring(slash + 1)
    }

    private const val NAMES = "kisayol_adlari"

    /** Harekete atanan kısayolun adı: ana sayfada simgesi olmayabiliyor, ad buradan. */
    fun saveLabel(context: Context, itemId: String, label: String) {
        context.getSharedPreferences(NAMES, Context.MODE_PRIVATE).edit().putString(itemId, label).apply()
    }

    fun label(context: Context, itemId: String): String? =
        context.getSharedPreferences(NAMES, Context.MODE_PRIVATE).getString(itemId, null)

    /** Uygulamanın gönderdiği kısayolu kabul edip simgesini saklar; kimliği ve adını döndürür. */
    fun accept(context: Context, request: LauncherApps.PinItemRequest): Pair<String, String>? {
        if (request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || !request.isValid) return null
        val info = request.shortcutInfo ?: return null
        val la = context.getSystemService(LauncherApps::class.java) ?: return null
        val id = itemId(info.`package`, info.id)
        val label = (info.shortLabel ?: info.longLabel ?: "").toString()
        // Simge şimdi kaydediliyor: kısayolun simgesi sonradan okunamayabiliyor (uygulama
        // güncellenince, kısayol devre dışı kalınca); ana sayfa özel simge yolundan çiziyor.
        val bitmap = runCatching {
            la.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)?.toBitmap(192, 192, Bitmap.Config.ARGB_8888)
        }.getOrNull()
        if (!runCatching { request.accept() }.getOrDefault(false)) return null
        saveIcon(context, id, bitmap)
        saveLabel(context, id, label)
        return id to label
    }

    private fun saveIcon(context: Context, id: String, bitmap: Bitmap?) {
        bitmap?.let { LauncherIconFiles.saveBitmap(context, id, it) }?.let { LauncherStore.setCustomIcon(id, it) }
    }

    private const val INTENT = "niyet:"

    /**
     * Eski usul kısayol: uygulama sisteme kayıt açmak yerine açılacak niyeti veriyor. Niyet
     * saklanıyor; yalnız o uygulamanın kendi ekranına gidebilir, başka yere yönlendiremez.
     */
    fun acceptLegacy(context: Context, pkg: String, target: Intent, label: String, icon: Bitmap?): Pair<String, String>? {
        if (!ownedBy(context, target, pkg)) return null
        val uri = target.toUri(Intent.URI_INTENT_SCHEME)
        val id = itemId(pkg, "eski-" + Integer.toHexString(uri.hashCode()))
        context.getSharedPreferences(NAMES, Context.MODE_PRIVATE).edit().putString(INTENT + id, uri).apply()
        saveIcon(context, id, icon)
        saveLabel(context, id, label)
        return id to label
    }

    private fun ownedBy(context: Context, intent: Intent, pkg: String): Boolean =
        (intent.component?.packageName ?: intent.`package` ?: runCatching {
            intent.resolveActivity(context.packageManager)?.packageName
        }.getOrNull()) == pkg

    /** Kısayolu başlatır; açılamazsa false (kısayol silinmiş ya da devre dışı). */
    fun start(context: Context, itemId: String): Boolean {
        val (pkg, sid) = parse(itemId) ?: return false
        context.getSharedPreferences(NAMES, Context.MODE_PRIVATE).getString(INTENT + itemId, null)?.let { uri ->
            val intent = runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull()
            if (intent == null || !ownedBy(context, intent, pkg)) return false
            intent.selector = null
            return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        val la = context.getSystemService(LauncherApps::class.java) ?: return false
        return runCatching { la.startShortcut(pkg, sid, null, null, Process.myUserHandle()) }.isSuccess
    }
}

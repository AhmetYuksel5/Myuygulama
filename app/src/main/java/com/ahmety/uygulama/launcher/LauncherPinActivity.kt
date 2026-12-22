package com.ahmety.uygulama.launcher

import android.content.Context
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
        if (request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) return
        val info = request.shortcutInfo ?: return
        if (!request.isValid) return
        LauncherStore.load(this)
        val id = PinnedShortcuts.itemId(info.`package`, info.id)
        val label = (info.shortLabel ?: info.longLabel ?: "").toString()
        // Simge şimdi kaydediliyor: kısayolun simgesi sonradan okunamayabiliyor (uygulama
        // güncellenince, kısayol devre dışı kalınca); ana sayfa özel simge yolundan çiziyor.
        val bitmap = runCatching {
            la.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)?.toBitmap(192, 192, Bitmap.Config.ARGB_8888)
        }.getOrNull()
        bitmap?.let { LauncherIconFiles.saveBitmap(this, id, it) }?.let { LauncherStore.setCustomIcon(id, it) }
        if (runCatching { request.accept() }.getOrDefault(false)) {
            val added = LauncherStore.addShortcut(id, label)
            Toast.makeText(this, if (added) "Ana ekrana eklendi" else "Zaten ana ekranda", Toast.LENGTH_SHORT).show()
        }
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

    /** Kısayolu başlatır; açılamazsa false (kısayol silinmiş ya da devre dışı). */
    fun start(context: Context, itemId: String): Boolean {
        val (pkg, sid) = parse(itemId) ?: return false
        val la = context.getSystemService(LauncherApps::class.java) ?: return false
        return runCatching { la.startShortcut(pkg, sid, null, null, Process.myUserHandle()) }.isSuccess
    }
}

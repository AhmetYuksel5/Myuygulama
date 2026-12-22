package com.ahmety.uygulama.launcher

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kişi kısayolunun rehbere ve WhatsApp'a dokunan işleri. */
object ContactLinks {

    fun installedWhatsApps(context: Context): List<String> =
        listOf(WhatsAppRoute.WHATSAPP, WhatsAppRoute.BUSINESS).filter { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }

    /**
     * Kişinin bugünkü kimliği. Hesap eşitlemesinde kimlik değişebiliyor,
     * arama anahtarıyla yeniden bulunuyor; kişi silindiyse null.
     */
    fun currentContactId(context: Context, c: ContactShortcut): Long? {
        if (c.contactId <= 0 || !LauncherPlatform.hasContacts(context)) return null
        return runCatching {
            val uri = if (c.lookupKey.isNotBlank()) {
                ContactsContract.Contacts.lookupContact(
                    context.contentResolver,
                    ContactsContract.Contacts.getLookupUri(c.contactId, c.lookupKey),
                )
            } else {
                ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, c.contactId)
            } ?: return@runCatching null
            context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts._ID), null, null, null)
                ?.use { cur -> if (cur.moveToFirst()) cur.getLong(0) else null }
        }.getOrNull()
    }

    /** Kişinin WhatsApp/Business satırları; WhatsApp o kişiyi eşitlemediyse boş. */
    fun whatsAppRows(context: Context, contactIds: Collection<Long>): List<WhatsAppRoute.DataRow> {
        if (contactIds.isEmpty() || !LauncherPlatform.hasContacts(context)) return emptyList()
        return runCatching {
            val out = ArrayList<WhatsAppRoute.DataRow>()
            val ids = contactIds.joinToString(",")
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1),
                ContactsContract.Data.CONTACT_ID + " IN ($ids) AND " + ContactsContract.Data.MIMETYPE + " IN (?, ?)",
                arrayOf(WhatsAppRoute.MIME_WHATSAPP, WhatsAppRoute.MIME_BUSINESS),
                null,
            )?.use { cur ->
                while (cur.moveToNext()) {
                    out += WhatsAppRoute.DataRow(cur.getLong(0), cur.getString(1) ?: continue, cur.getString(2))
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Numarası bu olan kişiler; uygulama simgesine atanmış numaralı iş de doğrudan yolu kullansın diye. */
    private fun contactIdsForNumber(context: Context, number: String): List<Long> {
        if (number.isBlank() || !LauncherPlatform.hasContacts(context)) return emptyList()
        return runCatching {
            val out = ArrayList<Long>()
            context.contentResolver.query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )?.use { cur -> while (cur.moveToNext()) out += cur.getLong(0) }
            out
        }.getOrDefault(emptyList())
    }

    /** Kişinin hangi WhatsApp'larla açılabileceği; eklerken birden çoksa sorulur. */
    suspend fun choices(context: Context, c: ContactShortcut): List<String> = withContext(Dispatchers.IO) {
        val ids = listOfNotNull(currentContactId(context, c)).ifEmpty { contactIdsForNumber(context, c.number) }
        WhatsAppRoute.choices(whatsAppRows(context, ids), installedWhatsApps(context))
    }

    /**
     * Sohbeti arada sayfa olmadan açar. [hint] kişi kısayolunun kendisi:
     * numara onunkiyse kişi kimliğiyle aranıyor, seçilen WhatsApp önde.
     * Rehber sorguları dizinli ve tek kişilik, dokunuşta beklemeden bitiyor.
     */
    fun openWhatsApp(context: Context, number: String, hint: ContactShortcut?): Boolean {
        if (hint != null && byNumber(context, hint.itemId)) return openByNumber(context, number, hint.waPackage)
        val useHint = hint != null && PhoneNumbers.same(hint.number, number)
        val ids = (if (useHint) listOfNotNull(currentContactId(context, hint!!)) else emptyList())
            .ifEmpty { contactIdsForNumber(context, number) }
        val rows = whatsAppRows(context, ids)
        val preferred = if (useHint) hint!!.waPackage.ifBlank { null } else null
        val steps = WhatsAppRoute.plan(rows, number, preferred, installedWhatsApps(context))
        return steps.any { step ->
            // Numarayla açmadan önce sohbet ekranı doğrudan: whatsapp://send WhatsApp'a numarayı
            // önce arattırıyor, rehberde adı farklı kayıtlı işletme hesaplarında (Ofis Cep /
            // Yeşil Temizlik Ofis) "aranıyor" diye bekletiyordu (kullanıcı 2026-12-15).
            // WhatsApp bu ekranı dışarı kapatmışsa açılış hatası verir, sıradaki yol deneniyor.
            (step is WhatsAppRoute.Step.Scheme && tryStart(context, conversationIntent(step))) ||
                tryStart(context, intentFor(step))
        }
    }

    private const val PREFS = "baslatici_kisi"
    private const val KEY_BY_NUMBER = "numarayla_wa"

    /**
     * Bu kişinin WhatsApp'ı rehber kaydına bakılmadan yalnız numarayla açılsın mı
     * (kullanıcı 2026-12-22: arkadaşın Samsung Note 8'inde rehber satırı başka kişiye
     * gidiyordu, kişiyi silip yeniden kaydetmek de düzeltmedi). Kişiye göre seçiliyor.
     */
    fun byNumber(context: Context, itemId: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_BY_NUMBER, emptySet())!!.contains(itemId)

    fun setByNumber(context: Context, itemId: String, on: Boolean) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = sp.getStringSet(KEY_BY_NUMBER, emptySet())!!.toMutableSet()
        if (on) now += itemId else now -= itemId
        sp.edit().putStringSet(KEY_BY_NUMBER, now).apply()
    }

    /**
     * Yalnız numarayla: WhatsApp numarayı kendisi arıyor ("aranıyor" diye kısa bir bekleme),
     * ama rehberdeki hangi kişiye bağlı olduğu karışmıyor.
     */
    private fun openByNumber(context: Context, number: String, preferred: String): Boolean {
        val digits = PhoneNumbers.e164Digits(number) ?: number.filter { it.isDigit() }
        if (digits.isEmpty()) return false
        val installed = installedWhatsApps(context)
        val pkg = preferred.takeIf { it in installed } ?: installed.firstOrNull()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digits"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pkg != null) intent.setPackage(pkg)
        return tryStart(context, intent)
    }

    private fun conversationIntent(step: WhatsAppRoute.Step.Scheme): Intent =
        Intent(Intent.ACTION_MAIN)
            .setComponent(android.content.ComponentName(step.pkg, "com.whatsapp.Conversation"))
            .putExtra("jid", step.digits + "@s.whatsapp.net")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun intentFor(step: WhatsAppRoute.Step): Intent = when (step) {
        is WhatsAppRoute.Step.Row -> Intent(Intent.ACTION_VIEW).setDataAndType(
            ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, step.id),
            step.mime,
        )
        is WhatsAppRoute.Step.Scheme -> Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=" + step.digits))
    }.setPackage(step.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun tryStart(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent) }.isSuccess

    /** Kişi fotoğrafları; yoksa harfli yuvarlak çiziliyor, o yüzden "yok" da saklanıyor. */
    private val photos = object : LruCache<String, Photo>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Photo) = value.image?.let { it.width * it.height * 4 } ?: 1
    }

    /** [version]: fotoğrafın okunduğu andaki [photoVersion]. */
    private class Photo(val image: ImageBitmap?, val version: Int)

    /** Artınca saklanan fotoğraflar yeniden okunuyor; okunana dek eskisi ekranda kalıyor. */
    private var photoVersion by mutableIntStateOf(0)

    @Volatile
    private var contactsChanged = false
    private var watching = false

    /**
     * Ana ekran her öne gelişte çağırıyor. Süreç günlerce yaşadığı için değişen kişi
     * fotoğrafı ana sayfaya hiç yansımıyordu; rehber değiştiyse (ya da izin yeni
     * verildiyse) fotoğraflar bir kez yeniden okunuyor.
     */
    fun refreshPhotos(context: Context) {
        if (!LauncherPlatform.hasContacts(context)) {
            contactsChanged = true
            return
        }
        if (!watching) {
            watching = runCatching {
                context.applicationContext.contentResolver.registerContentObserver(
                    ContactsContract.Contacts.CONTENT_URI,
                    true,
                    object : ContentObserver(null) {
                        override fun onChange(selfChange: Boolean) {
                            contactsChanged = true
                        }
                    },
                )
            }.isSuccess
        }
        if (contactsChanged) {
            contactsChanged = false
            photoVersion++
        }
    }

    @Composable
    fun rememberPhoto(c: ContactShortcut): ImageBitmap? {
        val context = LocalContext.current
        val key = c.contactId.toString() + "|" + c.lookupKey
        val version = photoVersion
        val photo by produceState(photos.get(key)?.image, key, version) {
            // Anahtar değişince eski fotoğraf kalmasın (simgedeki gibi).
            val known = photos.get(key)
            value = known?.image
            if (known?.version != version && c.contactId > 0) {
                val loaded = withContext(Dispatchers.IO) { loadPhoto(context, c) }
                photos.put(key, Photo(loaded, version))
                value = loaded
            }
        }
        return photo
    }

    private fun loadPhoto(context: Context, c: ContactShortcut): ImageBitmap? = runCatching {
        val id = currentContactId(context, c) ?: return@runCatching null
        val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)
        val bitmap = ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver, uri, true)
            ?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
        // Büyük fotoğraf simge boyuna indiriliyor: önbellek birkaç kişiyle dolmasın.
        val px = (LauncherStore.ICON_RANGE.last * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val side = minOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        Bitmap.createScaledBitmap(square, px, px, true).asImageBitmap()
    }.getOrNull()
}

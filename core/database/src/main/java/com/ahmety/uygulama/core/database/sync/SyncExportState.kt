package com.ahmety.uygulama.core.database.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Bu telefonun en son nereye, hangi anahtarla ve hangi klasöre yazdığı. */
@Singleton
class SyncExportState @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val target: String? get() = prefs.getString(KEY_TARGET, null)
    val key: String? get() = prefs.getString(KEY_KEY, null)
    val logStamp: Long get() = prefs.getLong(KEY_LOG, 0L)
    val filesStamp: Long get() = prefs.getLong(KEY_FILES, 0L)

    /** Hepsi tek yazmada: yarısı kalırsa geçmiş eksik gönderilirdi. */
    fun save(target: String, key: String, logStamp: Long, filesStamp: Long): Boolean =
        prefs.edit()
            .putString(KEY_TARGET, target)
            .putString(KEY_KEY, key)
            .putLong(KEY_LOG, logStamp)
            .putLong(KEY_FILES, filesStamp)
            .commit()

    private companion object {
        const val PREFS_NAME = "merkez_senkron_gonderim"
        const val KEY_TARGET = "hedef"
        const val KEY_KEY = "anahtar_ozeti"
        const val KEY_LOG = "gunluk_damgasi"
        const val KEY_FILES = "dosya_damgasi"
    }
}

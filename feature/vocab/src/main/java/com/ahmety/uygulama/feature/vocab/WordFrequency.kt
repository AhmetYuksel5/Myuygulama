package com.ahmety.uygulama.feature.vocab

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sıklık listeleri.
 *
 * Kelimeler bir derlemede ne kadar sık geçtiklerine göre sıralı; listedeki
 * yer, kelimenin ne kadar bilindik olduğunun ölçüsü. Altyazıdan kelime ve
 * cümle seçerken zorluk buradan hesaplanıyor.
 *
 * Derlem OpenSubtitles: ölçmek istediğimiz şey tam olarak film dili.
 *
 * Liste dosyaları uygulamayı ~0,5 MB büyüttüğü için kullanıcı isteğiyle
 * silindi (2026-12-14). Dosya yoksa okuma boş liste veriyor; zorluk ve
 * kapsam o zaman yalnız kullanıcının kendi kelime kayıtlarına bakıyor.
 * Listeler geri konursa kod olduğu gibi yine çalışır.
 */
@Singleton
class WordFrequencyStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    @Volatile
    private var cached: List<String>? = null

    @Volatile
    private var cachedArabic: List<String>? = null

    /** Sıklık sırasına göre 10.000 İngilizce kelime. */
    fun words(): List<String> = cached ?: load(ASSET_NAME).also { cached = it }

    /**
     * Sıklık sırasına göre 15.000 Arapça kelime.
     *
     * İngilizce listesinden uzun olmasının sebebi Arapçanın çekim ve ek
     * zenginliği: aynı kelime listede birkaç yazımla görünüyor ve
     * kısaltmak arama isabetini düşürüyor.
     */
    fun arabicWords(): List<String> =
        cachedArabic ?: load(ARABIC_ASSET_NAME).also { cachedArabic = it }

    private val others = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /**
     * Dil koduna göre liste. İngilizce ve Arapça yukarıdakiler; diğerleri
     * (Almanca, Fransızca, Rusça…) aynı derlemden ilk on bin kelime. Listesi
     * olmayan dilde boş döner; zorluk o zaman altyazının kendi sıklığından.
     */
    fun wordsFor(code: String): List<String> = when (code) {
        "en" -> words()
        "ar" -> arabicWords()
        else -> others.getOrPut(code) { load("vocab_${code}_10k.txt") }
    }

    private fun load(asset: String): List<String> = runCatching {
        context.assets.open(asset).bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }
    }.getOrDefault(emptyList())

    private companion object {
        const val ASSET_NAME = "vocab_level_10k.txt"
        const val ARABIC_ASSET_NAME = "vocab_ar_15k.txt"
    }
}

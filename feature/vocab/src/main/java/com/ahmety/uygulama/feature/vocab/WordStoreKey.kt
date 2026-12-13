package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.designsystem.highlightKey

/**
 * Kelime bilgisi ve görsel depolarının anahtarı: kartın anahtarı
 * ([highlightKey]).
 *
 * Depolar `lowercase()` ile anahtarlanıyordu; o Türkçe bilmiyor, I'yı i
 * yapıyor. Kart listesi kayıtları [highlightKey] ile ayırdığı için «DIŞ»
 * kartı «dış», ama bilgisi «diş» kartınınkiydi: anlamı "tooth" çıkıyor,
 * düzeltince «diş» kartının bilgisi siliniyordu.
 */
internal object WordStoreKey {

    fun of(word: String): String = highlightKey(word)

    /**
     * Eski (`lowercase()`) anahtar; yeni anahtarla aynıysa ya da başka bir
     * kartla paylaşılıyor olabilirse null.
     *
     * I içermeyen kelimede eski anahtar yalnız bu karta ait (lowercase ile
     * katlama, I dışında, kart anahtarıyla birebir). I içerende eski anahtar
     * başka kartınki olabilir («DIŞ» → «diş»): [shared] false verilmedikçe
     * okunmuyor, yoksa yine yanlış kartın bilgisi gelirdi.
     */
    fun legacy(word: String, shared: Boolean = 'I' in word): String? {
        if (shared) return null
        val old = word.lowercase()
        return old.takeIf { it != of(word) }
    }

    /**
     * Görselin eski dosya adı için anahtar: paylaşım olasılığına bakmadan.
     * Görsel yalnız gösteriliyor; I'lı başlıkta taşınmıyor ([legacy] null).
     */
    fun legacyImageKey(word: String): String? = word.lowercase().takeIf { it != of(word) }

    /**
     * [words] içinde eski anahtarı başka bir kartla ortak olan kartların
     * anahtarları. Kart listesi elde olunca I içeren kelimenin eski bilgisi
     * de taşınabiliyor: eski anahtarı paylaşan başka kart yoksa o bilgi onun.
     */
    fun sharedLegacy(words: Collection<String>): Set<String> =
        words.groupBy { it.lowercase() }
            .values
            .filter { group -> group.map(::of).distinct().size > 1 }
            .flatMap { group -> group.map(::of) }
            .toSet()

    /** Okunan kayıt ve (eski anahtardan geldiyse) o anahtar. */
    data class Found(val key: String, val raw: String?, val movedFrom: String?)

    /**
     * [word]'ün ham kaydını bulur: önce yeni anahtar, yoksa (izin varsa)
     * eski anahtar. Yeni anahtarda boş değer "unutuldu" işaretidir: eski
     * anahtara düşülmüyor, yoksa silinen bilgi geri gelirdi.
     */
    fun find(word: String, shared: Boolean, read: (String) -> String?): Found {
        val key = of(word)
        val raw = read(key)
        if (raw != null) return Found(key, raw.takeIf { it.isNotEmpty() }, null)
        val old = legacy(word, shared) ?: return Found(key, null, null)
        val legacyRaw = read(old)?.takeIf { it.isNotEmpty() } ?: return Found(key, null, null)
        return Found(key, legacyRaw, old)
    }
}

package com.ahmety.uygulama.core.lookup

import java.util.Locale

/**
 * Bir eserin Türkçe olup olmadığı.
 *
 * Seçim kutusu açılınca kelimenin Türkçe karşılığı soruluyor; eser zaten
 * Türkçeyse bu, seçilen cümlenin kendisini bir kez daha yazan boş bir
 * satır ve boşa giden bir istek. Karar eser başına bir kez verilip
 * saklanıyor (kullanıcı: "her seferinde algılama yapmasın, tek sefer");
 * buradaki fonksiyonlar yalnız o ilk kararı veriyor.
 */
object TextLanguage {

    /** Saklanan değer: Türkçe. */
    const val TURKISH = "tr"

    /** Saklanan değer: bakıldı, Türkçe değil ya da anlaşılamadı. */
    const val OTHER = "und"

    private val TR = Locale.forLanguageTag("tr")

    /** Türkçede sık geçen, başka dillerde pek görülmeyen kısa kelimeler. */
    private val COMMON = setOf(
        "ve", "bir", "bu", "için", "ile", "da", "de", "çok", "daha", "gibi",
        "olarak", "ama", "ne", "şey", "kadar", "sonra", "değil", "ben", "sen", "onun",
    )

    /** Kararı verecek kadar metin; daha azında yanılmak kolay. */
    private const val MIN_WORDS = 20

    /** Yalnız ilk bu kadar harfe bakılıyor: koca kitabı taramaya gerek yok. */
    private const val SAMPLE_CHARS = 8000

    /** `tr`, `tr-TR`, `tur` gibi bir dil kodu Türkçe mi. */
    fun isTurkishCode(code: String?): Boolean {
        val clean = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return clean == "tr" || clean == "tur" || clean.startsWith("tr-") || clean.startsWith("tr_")
    }

    /**
     * Metin Türkçeye benziyor mu.
     *
     * İki işaret birlikte aranıyor: Türkçeye özgü harfler (ğ, ş, ı —
     * ç/ö/ü Almanca ve Fransızcada da var, onlar sayılmıyor) ve sık
     * kelimeler. Yalnız harfe bakmak İngilizce bir metindeki Türkçe
     * adlara, yalnız kelimeye bakmak "de"/"ne" gibi başka dillerde de
     * geçenlere aldanırdı. Örnek kısaysa (taranmış PDF, tek paragraf)
     * Türkçe denmiyor: yanlışlıkla karşılığı kapatmak, gereksiz yere
     * göstermekten kötü.
     */
    fun looksTurkish(text: String): Boolean {
        val sample = text.take(SAMPLE_CHARS).lowercase(TR)
        val words = sample.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        if (words.size < MIN_WORDS) return false
        val letters = sample.count { it.isLetter() }.coerceAtLeast(1)
        val specific = sample.count { it == 'ğ' || it == 'ş' || it == 'ı' }
        val common = words.count { it in COMMON }
        val specificRatio = specific.toFloat() / letters
        val commonRatio = common.toFloat() / words.size
        return specificRatio >= 0.02f && commonRatio >= 0.02f
    }

    /**
     * Örnek bir karar vermeye yetiyor mu. Yetmiyorsa karar saklanmamalı:
     * kısa örnekte "Türkçe değil" demek, kitabın geri kalanına bakmadan
     * karşılığı hep açık bırakmak olurdu.
     */
    fun enoughToDecide(text: String): Boolean =
        text.take(SAMPLE_CHARS).split(Regex("[^\\p{L}]+")).count { it.isNotEmpty() } >= MIN_WORDS

    /**
     * İlk karar: önce eserin kendi beyanı, sonra metin.
     *
     * Beyan "tr" ise yeter. Başka bir dil yazıyorsa da metne bakılıyor:
     * dönüştürücüler (Calibre, Pandoc) dil alanına çoğu zaman kendi
     * varsayılanını ("en", "und") yazıyor, Türkçe kitap İngilizce
     * görünüyordu.
     */
    fun decide(declared: String?, sample: String): String =
        if (isTurkishCode(declared) || looksTurkish(sample)) TURKISH else OTHER
}

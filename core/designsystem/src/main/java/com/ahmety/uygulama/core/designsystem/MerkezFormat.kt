package com.ahmety.uygulama.core.designsystem

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Arayüzde görünen her sayının Türkçe yazımı.
 *
 * Neden tek yer: ekranlar ham değeri birimiyle basıyordu ("350 ms",
 * "15 ×10", "6%"). Kullanıcı birimi değil anlamı görmeli; yazım da TDK'ya
 * uymalı — yüzde işareti başta, ondalık virgül, binlik nokta. Her ekran
 * bunu kendi `String.format`'ıyla yapınca biri "0.35", öbürü "0,35"
 * yazıyordu. Compose'suz, çünkü overlay'ler ve bildirimler de kullanıyor.
 */
object MerkezFormat {

    /** Türkçe yerel ayar; büyük/küçük harf dönüşümünde de bu kullanılmalı (ı/İ). */
    val TR: Locale = Locale("tr", "TR")

    private val symbols = DecimalFormatSymbols(TR).apply {
        decimalSeparator = ','
        groupingSeparator = '.'
    }

    // DecimalFormat iş parçacığı güvenli değil; overlay'ler ve arka plan
    // işleri aynı anda çağırabildiği için her çağrıda yenisi kuruluyor.
    private fun decimal(pattern: String) = DecimalFormat(pattern, symbols)

    private val months = listOf(
        "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
        "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
    )

    /**
     * Aramada karşılaştırma biçimi: büyük/küçük harf ve Türkçe harf farkı yok sayılır.
     * Yalnız Türkçe küçültmek yetmiyor: "Instagram" → "ınstagram" oluyor ve "insta"
     * yazan bulamıyordu.
     */
    fun fold(text: String): String = buildString(text.length) {
        text.lowercase(TR).forEach { c ->
            when (c) {
                'ı', 'î' -> append('i')
                'ş' -> append('s')
                'ğ' -> append('g')
                'ç' -> append('c')
                'ö' -> append('o')
                'ü', 'û' -> append('u')
                'â' -> append('a')
                '\u0307' -> Unit // "I" + birleşik nokta: küçülünce ayrı karakter olarak kalıyor
                else -> append(c)
            }
        }
    }

    /** 6 → "%6". */
    fun percent(value: Int): String = "%$value"

    /** 350 → "0,35 sn", 1500 → "1,5 sn", 3000 → "3 sn". */
    fun seconds(ms: Int): String = decimal("0.##").format(ms / 1000.0) + " sn"

    /** Onda birle saklanan çarpan: 15 → "1,5×", 10 → "1×". */
    fun multiplier(tenths: Int): String = decimal("0.#").format(tenths / 10.0) + "×"

    /** 3000 → "3.000". */
    fun thousands(n: Long): String = decimal("#,##0").format(n)

    /** Türkçede sayıdan sonra ad tekil kalır: "12 kelime", "3 izin". */
    fun count(n: Int, noun: String): String = "${thousands(n.toLong())} $noun"

    /** Dosya boyutu: "820 KB", "4,2 MB", "12 MB". Küçük sayıda bir ondalık yeter. */
    fun bytes(n: Long): String {
        val kb = 1024.0
        val mb = kb * 1024
        val gb = mb * 1024
        fun unit(value: Double, name: String) =
            (if (value < 10) decimal("0.#") else decimal("#,##0")).format(value) + " " + name
        return when {
            n < kb -> "${thousands(n)} B"
            n < mb -> unit(n / kb, "KB")
            n < gb -> unit(n / mb, "MB")
            else -> unit(n / gb, "GB")
        }
    }

    /**
     * Tahmini harcama: "≈ 0,05 $". Bir sentin altı sıfır yazılırsa "bedava"
     * diye okunuyor; o yüzden "< 0,01 $".
     */
    fun money(usd: Double): String = when {
        usd <= 0.0 -> "0 $"
        usd < 0.01 -> "< 0,01 $"
        else -> "≈ " + decimal("#,##0.00").format(usd) + " $"
    }

    /** 45 → "45°". */
    fun degrees(v: Int): String = "$v°"

    /**
     * "bugün 14:20", "dün 09:05", "28 Kasım", başka yılda "28 Kasım 2025".
     * Yakın günlerde saat önemli, uzakta gün yeter.
     */
    fun date(epochMs: Long, now: Long = System.currentTimeMillis()): String {
        val target = Calendar.getInstance(TR).apply { timeInMillis = epochMs }
        val today = Calendar.getInstance(TR).apply { timeInMillis = now }
        val time = String.format(TR, "%02d:%02d", target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE))
        val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        fun Calendar.sameDay(other: Calendar) =
            get(Calendar.YEAR) == other.get(Calendar.YEAR) &&
                get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)
        return when {
            target.sameDay(today) -> "bugün $time"
            target.sameDay(yesterday) -> "dün $time"
            else -> {
                val dayMonth = "${target.get(Calendar.DAY_OF_MONTH)} ${months[target.get(Calendar.MONTH)]}"
                if (target.get(Calendar.YEAR) == today.get(Calendar.YEAR)) {
                    dayMonth
                } else {
                    "$dayMonth ${target.get(Calendar.YEAR)}"
                }
            }
        }
    }

    /**
     * Sürekli bir değeri kelimeye çevirir: aralığı [words] sayısı kadar eşit
     * dilime böler. "Şerit genişliği 9" bir şey söylemiyor, "Orta" söylüyor.
     */
    fun word(value: Int, range: IntRange, words: List<String>): String {
        if (words.isEmpty()) return ""
        val span = (range.last - range.first).coerceAtLeast(1)
        val ratio = (value - range.first).toDouble() / span
        val index = (ratio * words.size).toInt().coerceIn(0, words.size - 1)
        return words[index]
    }

    /**
     * İşaretli konum: 0'da [center], küçük kaymada "Biraz yukarıda",
     * büyükte "Yukarıda". [negative]/[positive] cümle başı biçiminde verilir
     * ("Aşağıda", "Yukarıda"). [limit] kaydırıcının bir ucu; yarısını
     * geçmeyen kayma "biraz" sayılıyor.
     */
    fun position(
        value: Int,
        negative: String,
        positive: String,
        center: String = "Ortada",
        limit: Int = 300,
    ): String {
        if (value == 0) return center
        val side = if (value < 0) negative else positive
        return if (abs(value) * 2 < limit.coerceAtLeast(1)) {
            "Biraz " + side.lowercase(TR)
        } else {
            side
        }
    }

    /** Ekranın ne kadarını kapladığı: 280'e 800 → "%35". */
    fun screenShare(dp: Int, screenDp: Int): String {
        if (screenDp <= 0) return percent(0)
        return percent((dp * 100.0 / screenDp).roundToLong().toInt())
    }
}

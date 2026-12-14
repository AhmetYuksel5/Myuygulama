package com.ahmety.uygulama.launcher

import java.util.Locale

/*
 * Kişi kısayolu (kullanıcı 2026-12-13): ana sayfada bir kişinin simgesi;
 * dokununca WhatsApp sohbeti arada hiçbir sayfa olmadan açılıyor, çift
 * dokununca doğrudan aranıyor. Buradaki hesaplar Android'e bağlı değil,
 * bilgisayarda sınanıyor.
 */

/**
 * Ana sayfadaki kişi. [contactId] ve [lookupKey] rehberde yeniden bulmak
 * için (eşitlemede kimlik değişebiliyor, arama anahtarı kalıyor); [number]
 * kişi silinse de kısayolun çalışmaya devam etmesi için saklanıyor.
 * [waPackage] hem WhatsApp hem Business kuruluysa eklerken seçilen;
 * boşsa açarken hangisi varsa.
 */
data class ContactShortcut(
    val contactId: Long,
    val lookupKey: String,
    val name: String,
    val number: String,
    val waPackage: String = "",
) {
    /**
     * Ana sayfa simgelerini ayıran kimlik. Paket adlarında ':' olmadığı için
     * önek uygulamalarla çakışmıyor; numara da içinde, aynı kişinin iki
     * numarası iki ayrı simge olabilsin.
     */
    val itemId: String
        get() = PREFIX + contactId + ":" + (PhoneNumbers.e164Digits(number) ?: LauncherSearch.digits(number))

    /** Ad boşsa (yalnız numara eklendiyse) numara görünsün. */
    val label: String get() = name.ifBlank { number }

    fun encode(): String = listOf(contactId.toString(), lookupKey, name, number, waPackage).joinToString("|") { esc(it) }

    companion object {
        const val PREFIX = "kisi:"

        /** Bozuk ya da numarasız kayıt null: çalıştırılamayacak simge göstermeyelim. */
        fun decode(raw: String?): ContactShortcut? {
            if (raw.isNullOrBlank()) return null
            val p = raw.split('|').map { unesc(it) }
            val id = p.getOrNull(0)?.toLongOrNull() ?: return null
            val number = p.getOrNull(3).orEmpty().trim()
            if (number.isEmpty()) return null
            return ContactShortcut(id, p.getOrNull(1).orEmpty(), p.getOrNull(2).orEmpty(), number, p.getOrNull(4).orEmpty())
        }

        // Alan ayırıcısı '|' ad içinde de geçebilir; kayıt satırını bölen sekme/satır sonu da.
        private fun esc(s: String) =
            s.replace("%", "%25").replace("|", "%7C").replace("\t", "%09").replace("\n", "%0A")

        private fun unesc(s: String) =
            s.replace("%0A", "\n").replace("%09", "\t").replace("%7C", "|").replace("%25", "%")
    }
}

/** Telefon numarasını WhatsApp'ın beklediği uluslararası biçime çevirmek. */
object PhoneNumbers {

    /**
     * Başında '+' olmayan E.164 rakamları ("905321112233") ya da numara
     * sayılamayacak kadar kısa/uzunsa null. Rehberde numaralar çoğunlukla
     * "0532 …" diye yazılı; ülke kodu yoksa Türkiye sayılıyor, çünkü
     * WhatsApp ülke kodsuz numarayla sohbet açmıyor.
     */
    fun e164Digits(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        var d = trimmed.filter { it.isDigit() }
        if (d.isEmpty()) return null
        when {
            trimmed.startsWith("+") -> Unit
            d.startsWith("00") -> d = d.drop(2)
            d.startsWith("0") -> d = TR_CODE + d.drop(1)
            d.length == 10 && d[0] in '2'..'5' -> d = TR_CODE + d
        }
        return d.takeIf { it.length in 8..15 }
    }

    /**
     * İki yazım aynı numara mı. Biri ülke kodlu biri değilse de tutsun diye
     * çevrilemeyenlerde son on haneye bakılıyor.
     */
    fun same(a: String?, b: String?): Boolean {
        val x = e164Digits(a)
        val y = e164Digits(b)
        if (x != null && y != null) return x == y
        val dx = a.orEmpty().filter { it.isDigit() }
        val dy = b.orEmpty().filter { it.isDigit() }
        return dx.length >= 7 && dx.takeLast(10) == dy.takeLast(10)
    }

    private const val TR_CODE = "90"
}

/** Fotoğrafı olmayan kişinin yuvarlak simgesindeki harfler ve zemin rengi. */
object ContactInitials {
    private val TR = Locale.forLanguageTag("tr")

    /** İlk ve son kelimenin baş harfi ("Ahmet Can Yüksel" → "AY"); harf yoksa "#". */
    fun of(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { w -> w.firstOrNull()?.isLetter() == true }
        if (words.isEmpty()) return "#"
        val first = words.first().first()
        val last = if (words.size > 1) words.last().first().toString() else ""
        return (first.toString() + last).uppercase(TR)
    }

    /** Aynı ad hep aynı renk olsun diye addan hesaplanan sıra. */
    fun colorIndex(name: String, paletteSize: Int): Int {
        if (paletteSize <= 0) return 0
        return Math.floorMod(name.trim().lowercase(TR).hashCode(), paletteSize)
    }
}

/**
 * WhatsApp sohbetini açma sırası. Rehberdeki WhatsApp satırı (Rehber
 * uygulamasının "Mesaj +90…" satırı) sohbeti doğrudan açıyor; satır yoksa
 * (WhatsApp o kişiyi henüz eşitlememiş) whatsapp://send paketle birlikte
 * veriliyor — paket verilmeyince tarayıcı ya da seçici çıkıyordu.
 */
object WhatsAppRoute {
    const val WHATSAPP = "com.whatsapp"
    const val BUSINESS = "com.whatsapp.w4b"
    const val MIME_WHATSAPP = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    const val MIME_BUSINESS = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile"

    /** Rehberdeki bir WhatsApp satırı: Data tablosundaki kimlik, türü ve DATA1 (jid). */
    data class DataRow(val id: Long, val mime: String, val jid: String?)

    sealed interface Step {
        val pkg: String

        /** ACTION_VIEW, Data satırının adresi ve türüyle. */
        data class Row(val id: Long, val mime: String, override val pkg: String) : Step

        /** ACTION_VIEW whatsapp://send?phone=… */
        data class Scheme(val digits: String, override val pkg: String) : Step
    }

    fun packageOf(mime: String): String? = when (mime) {
        MIME_WHATSAPP -> WHATSAPP
        MIME_BUSINESS -> BUSINESS
        else -> null
    }

    fun mimeOf(pkg: String): String = if (pkg == BUSINESS) MIME_BUSINESS else MIME_WHATSAPP

    /**
     * Eklerken sorulacak seçenekler: kişinin satırı hangi uygulamalarda
     * varsa onlar; hiç satır yoksa kurulu olanlar. Tek seçenekse sorulmuyor.
     */
    fun choices(rows: List<DataRow>, installed: Collection<String>): List<String> {
        val fromRows = listOf(WHATSAPP, BUSINESS).filter { p -> p in installed && rows.any { packageOf(it.mime) == p } }
        return fromRows.ifEmpty { listOf(WHATSAPP, BUSINESS).filter { it in installed } }
    }

    /**
     * Denenecek adımlar, sırayla. Seçilen uygulama önce (satırı, yoksa
     * numarayla); seçilmemişse satırı olan uygulama, o da yoksa WhatsApp.
     * Kişinin birden çok numarası varsa yalnız bu numaranın satırı numaradan
     * önce gelir: başka numaranın satırı öne geçerse aynı kişinin iki
     * numarasına açılan iki simge aynı sohbeti açıyordu. Başka numaranın
     * satırı ancak en sonda, numarayla açılamazsa deneniyor.
     */
    fun plan(rows: List<DataRow>, number: String?, preferred: String?, installed: Collection<String>): List<Step> {
        val digits = PhoneNumbers.e164Digits(number)
        val known = listOf(WHATSAPP, BUSINESS).filter { it in installed }
        if (known.isEmpty()) return emptyList()
        val usable = rows.filter { packageOf(it.mime) in known }
        val own = usable.filter { fits(it.jid, digits) }
        val firstWithRow = own.firstNotNullOfOrNull { packageOf(it.mime) }
        val lead = preferred?.takeIf { it in known } ?: firstWithRow ?: known.first()
        val order = listOf(lead) + known.filter { it != lead }
        val steps = ArrayList<Step>()
        order.forEach { pkg ->
            // Numara biliniyorsa önce numarayla: rehberdeki WhatsApp satırı eskiyebiliyor,
            // o satırla açılan WhatsApp hemen kapanıyordu (kullanıcı 2026-12-14: iki kişiden
            // biri açılıp geri çıkıyor). Satır yalnız numara olmadığında ya da yedek olarak.
            if (digits != null) steps += Step.Scheme(digits, pkg)
            own.filter { packageOf(it.mime) == pkg }
                .sortedByDescending { matches(it.jid, digits) }
                .firstOrNull()
                ?.let { steps += Step.Row(it.id, it.mime, pkg) }
        }
        order.forEach { pkg ->
            (usable - own.toSet()).firstOrNull { packageOf(it.mime) == pkg }
                ?.let { steps += Step.Row(it.id, it.mime, pkg) }
        }
        return steps
    }

    /**
     * Satır bu numaraya ait sayılır mı: numara yoksa her satır; jid yoksa
     * (başka numaraya ait olduğu kanıtlanamıyor) evet; varsa eşleşmeli.
     */
    private fun fits(jid: String?, digits: String?): Boolean =
        digits == null || jid.isNullOrBlank() || matches(jid, digits)

    /** jid "905321112233@s.whatsapp.net": '@' öncesi numara. */
    private fun matches(jid: String?, digits: String?): Boolean {
        if (jid == null || digits == null) return false
        return jid.substringBefore('@').filter { it.isDigit() } == digits
    }
}

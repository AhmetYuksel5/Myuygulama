package com.ahmety.uygulama.feature.reader

/** Makale adresleriyle ilgili saf kurallar. */
internal object PageAddress {

    private val URL_PATTERN = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

    private val URL_START = Regex("""^https?://[^\s"'<>]""", RegexOption.IGNORE_CASE)

    private val PAGE_TYPES = setOf("application/xhtml+xml", "application/xml")

    /** Metnin içindeki ilk adres; cümlenin noktalaması adrese katılmıyor. */
    fun find(text: String): String? = URL_PATTERN.find(text)?.value?.let(::withoutTail)

    /**
     * Elle yazılan ya da yapıştırılan metinden indirilecek adres; yoksa null.
     * "Başlık + bağlantı" da olabilir, "site.com/yazi" gibi çıplak adres de.
     */
    fun normalize(raw: String): String? {
        val text = raw.trim()
        // "site.com/git?u=https://…": içerideki değil dıştaki adres.
        val bare = text.none(Char::isWhitespace) && text.substringBefore("://").contains('.')
        // Yalnız adres yapıştırıldıysa bütünü adres: içindeki kesme işareti
        // ("Schrödinger's_cat") cümle içindeki arama kuralında adresi kesiyordu.
        if (text.none { it.isWhitespace() || it in "\"<>" } && URL_START.containsMatchIn(text)) return withoutTail(text)
        if (!bare) return find(text)
        return withoutTail(text).takeIf { it.contains('.') }?.let { "https://$it" }
    }

    /**
     * Kaydedilecek adres. Aynı sitede kalan yönlendirmede (https, www, sondaki
     * çizgi) istenen adres duruyor: öneri listesi kayıtlı olanı onunla tanıyor.
     * Kısa bağlantıda sitenin kendi adresi; kısa olanın ömrü bitebiliyor.
     */
    fun toKeep(requested: String, final: String): String {
        val from = hostOf(requested)
        val to = hostOf(final)
        // "feeds.site.com" ve "m.site.com" da aynı site; öneri akışları böyle bağlantı veriyor.
        val sameSite = from == to || from.endsWith(".$to") || to.endsWith(".$from")
        return if (sameSite) requested else final
    }

    /** Bu içerik türü okunacak bir sayfa mı; tür yazılmamışsa denenir. */
    fun isPage(type: String?): Boolean {
        val name = type?.lowercase() ?: return true
        return name.startsWith("text/") || name in PAGE_TYPES
    }

    private fun hostOf(url: String): String = url.substringAfter("://")
        .substringBefore('/').substringBefore('?').substringBefore('#').lowercase().removePrefix("www.")

    private fun withoutTail(url: String): String {
        var end = url
        while (end.isNotEmpty()) {
            val last = end.last()
            val stray = last in ".,;:!?…”’»" ||
                // "(https://…)": ayraç cümlenin. Wikipedia adresindeki ise adresin.
                (last == ')' && end.count { it == ')' } > end.count { it == '(' })
            if (!stray) break
            end = end.dropLast(1)
        }
        return end
    }
}

package com.ahmety.uygulama.feature.gestures

/**
 * Yapay zekâ cevabındaki bağlantılar. Cevap düz yazı olarak gösteriliyordu,
 * içindeki adres tıklanmıyordu (kullanıcı 2026-12-17: "linkli cevap yazı
 * olarak çıkıyor, tıklanabilir olması lazım"). Saf hesap: Android'siz sınanıyor.
 *
 * - `[ad](https://…)` biçimi ekranda yalnız "ad" olarak, bağlantılı.
 * - Çıplak `https://…`, `http://…`, `www.…` olduğu gibi, bağlantılı.
 */
internal object AnswerLinks {
    data class Link(val start: Int, val end: Int, val url: String)
    data class Result(val text: String, val links: List<Link>)

    // Adresin içinde açılıp kapanan parantez ("Merkür_(gezegen)") adresin parçası;
    // açılmadan kapanan parantez cümlenin.
    private val MARKDOWN = Regex("""\[([^\]\n]{1,200})]\((https?://(?:[^\s()]|\([^\s()]*\))+)\)""")
    private val BARE = Regex("""(?i)\b(?:https?://|www\.)(?:[^\s<>"'()\[\]]|\([^\s<>"'()\[\]]*\))+""")
    // Cümle sonundaki noktalama adresin parçası değil.
    private const val TRAILING = ".,;:!?…»”’"

    fun parse(raw: String): Result {
        val out = StringBuilder()
        val links = ArrayList<Link>()
        var last = 0
        for (m in MARKDOWN.findAll(raw)) {
            bare(raw.substring(last, m.range.first), out, links)
            val start = out.length
            out.append(m.groupValues[1])
            links += Link(start, out.length, m.groupValues[2])
            last = m.range.last + 1
        }
        bare(raw.substring(last), out, links)
        return Result(out.toString(), links)
    }

    private fun bare(part: String, out: StringBuilder, links: MutableList<Link>) {
        var last = 0
        for (m in BARE.findAll(part)) {
            var url = m.value
            while (url.isNotEmpty() && url.last() in TRAILING) url = url.dropLast(1)
            if (url.length < 5) continue
            out.append(part, last, m.range.first)
            val start = out.length
            out.append(url)
            links += Link(start, out.length, if (url.startsWith("www.", ignoreCase = true)) "https://$url" else url)
            last = m.range.first + url.length
        }
        out.append(part, last, part.length)
    }
}

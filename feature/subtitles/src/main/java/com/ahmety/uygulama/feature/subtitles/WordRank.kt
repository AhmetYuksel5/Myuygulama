package com.ahmety.uygulama.feature.subtitles

/**
 * Kelimenin sıklık listesindeki yeri.
 *
 * Altyazı listesi artık zorluğa göre seçilmiyor; bu yalnız kitap
 * kapsamının (hangi kelimeleri tanıdığın) ve Arapçada ad elemenin
 * ihtiyacı.
 */
object WordRank {

    /**
     * Kelimenin sıklık listesindeki yeri — çekimlerini köküne indirerek.
     *
     * "lions" listede yok ama "lion" var; ikisini ayrı kelime saymak
     * bilinen bir kelimeyi "çok nadir" diye listeye sokuyordu. Kök adayları
     * içinde listede geçen en sık olanı alıyoruz: bir kelimeyi biliyorsan
     * çekimini de biliyorsundur.
     */
    fun rankOf(word: String, ranks: Map<String, Int>): Int? {
        val candidates = if (ArabicText.isArabic(word)) {
            ArabicText.stems(word)
        } else {
            stems(word)
        }
        return candidates.mapNotNull { ranks[it] }.minOrNull()
    }

    /**
     * Kök adayları. Gerçek bir biçimbilim çözümleyicisi değil; İngilizcenin
     * düzenli çekimlerini geri alan birkaç kural. Yanlış bir aday üretmesi
     * zararsız: listede yoksa yok sayılıyor.
     */
    internal fun stems(word: String): List<String> {
        val base = word.lowercase()
        val out = mutableListOf(base)
        fun add(value: String) {
            if (value.length >= 2 && value !in out) out += value
        }

        val length = base.length
        val doubled = length >= 4 && base[length - 3] == base[length - 4]

        when {
            base.endsWith("ies") && length > 4 -> {
                add(base.dropLast(3) + "y")
                add(base.dropLast(2))
            }

            base.endsWith("ves") && length > 4 -> {
                add(base.dropLast(3) + "f")
                add(base.dropLast(3) + "fe")
            }

            base.endsWith("es") && length > 3 -> {
                add(base.dropLast(1))
                add(base.dropLast(2))
            }

            base.endsWith("s") && !base.endsWith("ss") && length > 3 -> add(base.dropLast(1))
        }

        if (base.endsWith("ed") && length > 3) {
            // owed → owe, straightened → straighten, stopped → stop
            add(base.dropLast(1))
            add(base.dropLast(2))
            if (doubled) add(base.dropLast(3))
            if (base.endsWith("ied")) add(base.dropLast(3) + "y")
        }

        if (base.endsWith("ing") && length > 4) {
            // making → make, running → run
            add(base.dropLast(3))
            add(base.dropLast(3) + "e")
            if (length >= 5 && base[length - 4] == base[length - 5]) add(base.dropLast(4))
        }

        if (base.endsWith("ly") && length > 4) add(base.dropLast(2))

        if (base.endsWith("est") && length > 4) {
            add(base.dropLast(3))
            add(base.dropLast(2))
        } else if (base.endsWith("er") && length > 4) {
            add(base.dropLast(2))
            add(base.dropLast(1))
        }

        return out
    }
}

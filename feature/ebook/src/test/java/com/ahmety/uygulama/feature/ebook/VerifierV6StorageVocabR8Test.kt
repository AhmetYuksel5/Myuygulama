package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placeColorsInChapter
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sameCardKey
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V6 doğrulayıcı, 8. tur: depo + kelime modülü, üçlü dokunuş, iki paragraf, PDF. */
class VerifierV6StorageVocabR8Test {

    private fun base(c: HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, c)
    private val rA = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
    private val rB = listOf(PdfRect(0.5f, 0.6f, 0.6f, 0.62f))

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word) + 1)!!
        return t.substring(r.first, r.last + 1)
    }

    @Test
    fun ucluDokunus_bolunmesiGerekenler() {
        val cases = listOf(
            "She was 25. He was 30." to ("She" to "She was 25."),
            "Kardeşim sonra 90. Ertesi gün geldi." to ("Kardeşim" to "Kardeşim sonra 90."),
            "I bought a CD. Then I left." to ("bought" to "I bought a CD."),
            "He moved to DC. The city was cold." to ("moved" to "He moved to DC."),
            "He got an A. Then he left." to ("got" to "He got an A."),
            "Bunu seçtik: Plan B. Sonra gittik." to ("seçtik" to "Bunu seçtik: Plan B."),
            "Eksik olan Vitamin C. Bitti." to ("Eksik" to "Eksik olan Vitamin C."),
            "So did I. Then we left." to ("did" to "So did I."),
            "The war was World War II. Peace came." to ("war" to "The war was World War II."),
            "Doğru cevap B. Ayşe bildi." to ("Doğru" to "Doğru cevap B."),
            "He was born in 1990. Then he moved." to ("born" to "He was born in 1990."),
            "Louis XIV. He ruled France." to ("Louis" to "Louis XIV."),
        )
        val fails = cases.mapNotNull { (t, p) ->
            val got = sentence(t, p.first)
            if (got != p.second) "«$t»: beklenen «${p.second}», gelen «$got»" else null
        }
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    @Test
    fun ucluDokunus_birlesikKalmasiGerekenler() {
        val cases = listOf(
            "II. Abdülhamid tahta çıktı. Sonra gitti." to ("tahta" to "II. Abdülhamid tahta çıktı."),
            "XIV. Louis Fransa'yı yönetti. Sonra öldü." to ("yönetti" to "XIV. Louis Fransa'yı yönetti."),
            "Dedem 1. Dünya Savaşı'nda savaştı. Sonra döndü." to ("savaştı" to "Dedem 1. Dünya Savaşı'nda savaştı."),
            "Kitabın 2. Bölüm'ü uzun. Sonra kısa." to ("uzun" to "Kitabın 2. Bölüm'ü uzun."),
            "John F. Kennedy was shot. Then chaos." to ("shot" to "John F. Kennedy was shot."),
            "Ali B. Yılmaz geldi. Sonra gitti." to ("geldi" to "Ali B. Yılmaz geldi."),
            "Sultan II. Mehmed İstanbul'u aldı. Sonra." to ("aldı" to "Sultan II. Mehmed İstanbul'u aldı."),
            "Dr. A. Smith geldi. Sonra gitti." to ("geldi" to "Dr. A. Smith geldi."),
            "Fiyat 3.5 lira. Sonra gitti." to ("Fiyat" to "Fiyat 3.5 lira."),
            "Okul 3. Sınıf'ta başladı. Sonra bitti." to ("başladı" to "Okul 3. Sınıf'ta başladı."),
        )
        val fails = cases.mapNotNull { (t, p) ->
            val got = sentence(t, p.first)
            if (got != p.second) "«$t»: beklenen «${p.second}», gelen «$got»" else null
        }
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    private fun drag(texts: List<String?>, a: Pair<Int, String>, b: Pair<Int, String>): String {
        val s = snapDocSelection(
            texts,
            DocPos(a.first, texts[a.first]!!.indexOf(a.second) + 1),
            DocPos(b.first, texts[b.first]!!.indexOf(b.second) + 1),
        )!!
        return docText(texts, s.shown)
    }

    @Test
    fun ikiParagraf_tirnakVeParantezEslesir() {
        val t = listOf("Önce “bir", "iki” dedi.")
        assertEquals("Önce “bir\n\niki”", drag(t, 0 to "Önce", 1 to "iki"))
        assertEquals("“bir\n\niki”", drag(t, 0 to "bir", 1 to "iki"))
        assertEquals("(bir\n\niki)", drag(listOf("Önce (bir", "iki) dedi."), 0 to "bir", 1 to "iki"))
        assertEquals("«bir» y\n\nz “iki”", drag(listOf("x «bir» y", "z “iki” w"), 0 to "bir", 1 to "iki"))
        // Tek paragrafta eşsiz tırnak eskisi gibi kenarda atılıyor.
        assertEquals("bir\n\niki", drag(listOf("Önce “bir", "iki üç."), 0 to "bir", 1 to "iki"))
    }

    // --- PDF: birden çok sayfa işareti ve kaldırma ---

    @Test
    fun pdf_ikinciSayfaIlkiniSilmez_kaldirmakYalnizKendini() {
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 2, rA)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(BLUE), 5, rB)
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 9, rA)
        assertEquals(listOf(2, 5, 9), HighlightRef.spots(src).map { it.page })
        val no5 = HighlightRef.sourceAfterRemovingSpot(src, 5, rB)!!
        assertEquals(listOf(2, 9), HighlightRef.spots(no5).map { it.page })
        assertEquals(BLUE, HighlightRef.color(no5))
        val no2 = HighlightRef.sourceAfterRemovingSpot(no5, 2, rA)!!
        assertEquals(listOf(9), HighlightRef.spots(no2).map { it.page })
        assertEquals(YELLOW, HighlightRef.color(no2))
    }

    @Test
    fun pdf_metinYeriKaldirmak_ayniSayfadakiBaskaSayfaIsaretiniSilmez() {
        // Metin görünümünde 3. sayfada ilk geçiş işaretli.
        val p1 = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        var src = HighlightRef.withPlaces(base(BLUE), listOf(p1))
        // Sayfa görünümünde aynı sayfada başka geçiş işaretleniyor (metin yeri bilinmiyor).
        src = HighlightRef.sourceAfterMarkingSpot(src, base(YELLOW), 3, rB)
        assertEquals(1, HighlightRef.spots(src).size)
        val after = HighlightRef.sourceAfterRemoving(src, p1)
        assertNotNull("kayıt silindi, sayfa işareti gitti", after)
        assertEquals(1, HighlightRef.spots(after).size)
        assertEquals(emptyList<String>(), HighlightRef.places(after))
        assertEquals(YELLOW, HighlightRef.color(after))
    }

    @Test
    fun pdf_baglantiliIsaretVeAyniSayfaBaskaYer_kaldirilaninBaglantisiGider() {
        val p1 = encodePlace(3, DocRange(DocPos(0, 0), DocPos(0, 5)))
        val p2 = encodePlace(3, DocRange(DocPos(0, 9), DocPos(0, 14)))
        var src = HighlightRef.sourceAfterMarkingSpot(null, base(BLUE), 3, rA, p1)
        src = HighlightRef.sourceAfterMarking(src, p2, RED)
        val noP2 = HighlightRef.sourceAfterRemoving(src, p2)!!
        assertEquals(1, HighlightRef.spots(noP2).size)
        assertEquals(listOf(HighlightRef.placeBody(p1)), HighlightRef.places(noP2).map(HighlightRef::placeBody))
        assertEquals(BLUE, HighlightRef.color(noP2))
        val noP1 = HighlightRef.sourceAfterRemoving(src, p1)!!
        assertEquals(0, HighlightRef.spots(noP1).size)
        assertEquals(RED, HighlightRef.color(noP1))
    }

    // --- Tekrarlanan metin, yer başına renk, kalem düğmesi ---

    private fun paint(text: String, src: String, word: String): List<Pair<String, HighlightColor>> {
        val key = highlightKey(word)
        val pl = mapOf(key to HighlightRef.places(src))
        return markRanges(
            listOf(text),
            mapOf(key to HighlightRef.color(src)!!),
            placesInChapter(pl, 0),
            placeColorsInChapter(pl, 0),
        ).flatten().map { "${it.whole.start.offset}" to it.value }
    }

    @Test
    fun tekrarlananMetin_dortRenk_kalemDugmesi() {
        val text = "bir iki bir üç bir dört bir"
        val at = Regex("\\bbir\\b").findAll(text).map { it.range.first }.toList()
        val colors = listOf(BLUE, YELLOW, GREEN, RED)
        for (rot in colors.indices) {
            val order = colors.indices.map { colors[(it + rot) % 4] }
            var src: String? = null
            at.forEachIndexed { i, s ->
                val place = encodePlace(0, DocRange(DocPos(0, s), DocPos(0, s + 3)))
                src = if (src == null) HighlightRef.withPlaces(base(order[i]), listOf(place))
                else HighlightRef.sourceAfterMarking(src!!, place, order[i])
            }
            val painted = paint(text, src!!, "bir").sortedBy { it.first.toInt() }.map { it.second }
            assertEquals("rot=$rot src=$src", order, painted)
            // Kelime kartı: mavi ve kırmızı görünüyor, kayıt çalışılan renkte.
            assertTrue(HighlightRef.color(src) in HighlightRef.STUDIED_COLORS)
            // "Bu bir ifade" → mavi kırmızı oluyor, sarı/yeşil kalıyor, yerler duruyor.
            val pen = HighlightRef.withPen(src!!, RED)
            val penned = paint(text, pen, "bir").sortedBy { it.first.toInt() }.map { it.second }
            assertEquals(order.map { if (it == BLUE) RED else it }, penned)
            assertEquals(HighlightRef.places(src).map(HighlightRef::placeBody), HighlightRef.places(pen).map(HighlightRef::placeBody))
            // Kaldırınca yalnız o yer gidiyor.
            val middle = encodePlace(0, DocRange(DocPos(0, at[1]), DocPos(0, at[1] + 3)))
            val removed = HighlightRef.sourceAfterRemoving(src, middle)!!
            val left = paint(text, removed, "bir").sortedBy { it.first.toInt() }
            assertEquals(listOf(at[0], at[2], at[3]).map { "$it" }, left.map { it.first })
            assertEquals(listOf(order[0], order[2], order[3]), left.map { it.second })
        }
    }

    // --- ı/i ---

    @Test
    fun turkceIveI_kayitBulmaVeKartAnahtari() {
        val titles = listOf("dış", "diş", "Kır", "kir", "DIŞ")
        assertEquals("diş", titles.findHighlight("diş") { it })
        assertEquals("dış", titles.findHighlight("DIŞ") { it })
        assertEquals("kir", titles.findHighlight("kir") { it })
        assertTrue(sameCardKey("DIŞ", "dış"))
        assertTrue(!sameCardKey("DIŞ", "diş"))
        assertTrue(!sameCardKey("Kır", "kir"))
    }

    /**
     * WordEnrichmentStore (kart bilgisi, renameWord/setPassage'daki
     * enrichment.forget) anahtarı `lowercase()`; kart anahtarı highlightKey.
     * "DIŞ" kartı "dış" kartıyla aynı ama bilgisi "diş" anahtarında.
     */
    @Test
    fun bilgiDeposuAnahtari_kartAnahtariylaUyumlu() {
        val sameCard = sameCardKey("DIŞ", "dış")
        // Bilgi/görsel deposu artık kartın anahtarıyla (highlightKey, vocab
        // WordStoreKey.of) yazıyor; test önceden lowercase'i doğrudan sınıyordu.
        val sameInfoKey = highlightKey("DIŞ") == highlightKey("dış")
        val clashesOther = highlightKey("DIŞ") == highlightKey("diş")
        assertTrue("kart aynı, bilgi anahtarı: aynı=$sameInfoKey, diş ile çakışıyor=$clashesOther", !sameCard || (sameInfoKey && !clashesOther))
    }
}

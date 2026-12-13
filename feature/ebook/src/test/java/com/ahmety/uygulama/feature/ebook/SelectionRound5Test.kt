package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.findHighlight
import com.ahmety.uygulama.core.designsystem.foldText
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.punctuate
import com.ahmety.uygulama.core.designsystem.sameHighlight
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Beşinci tur: tırnak sonrası cümle, diyalog etiketi, kart bağlamı, büyük I, kaydın rengi. */
class SelectionRound5Test {

    private fun sentence(t: String, word: String): String {
        val r = sentenceAt(t, t.indexOf(word))!!
        return t.substring(r.first, r.last + 1)
    }

    /** Sürükleme yolu: kelimeler [from]..[to] arası, sonra noktalama kuralı. */
    private fun dragged(t: String, from: String, to: String): String {
        val s = t.indexOf(from)
        val e = t.indexOf(to, s) + to.length
        val r = punctuate(t, s until e)
        return t.substring(r.first, r.last + 1)
    }

    private fun context(t: String, word: String): String {
        val kt = Class.forName("com.ahmety.uygulama.core.designsystem.ReadingTextKt")
        val m = kt.declaredMethods.first { it.name.startsWith("contextAround") }
        m.isAccessible = true
        val i = t.indexOf(word)
        return m.invoke(null, t, i, i + word.length) as String
    }

    // --- 1/7. Kapanış tırnağından sonraki cümle noktasını kaybetmiyor ---

    @Test
    fun tirnakVeParantezSonrasi_cumleNoktasiKalir() {
        listOf(
            Triple("“Gel.” Sonra gitti. Ali geldi.", "Sonra" to "gitti", "Sonra gitti."),
            Triple("Ali “geldi.” Veli gitti! Son", "Veli" to "gitti", "Veli gitti!"),
            Triple("Bunu (bkz. Ek 2.) Sonra okudum. Bitti", "Sonra" to "okudum", "Sonra okudum."),
            Triple("«Tamam.» Yarın görüşürüz? Belki", "Yarın" to "görüşürüz", "Yarın görüşürüz?"),
        ).forEach { (t, words, want) ->
            assertEquals("üçlü: $t", want, sentence(t, words.first))
            assertEquals("sürükle: $t", want, dragged(t, words.first, words.second))
        }
        // Ortadan bir öbek hâlâ noktasız: cümle başından başlamıyor.
        val t = "“Gel.” Sonra eve gitti. Ali geldi."
        assertEquals("eve gitti", dragged(t, "eve", "gitti"))
    }

    // --- 2. Diyalog etiketi, üç nokta, kısaltmalar ---

    @Test
    fun diyalogEtiketiVeUcNokta_tekCumle() {
        val q = "“Nereye gidiyorsun?” diye sordu. Cevap gelmedi."
        assertEquals("“Nereye gidiyorsun?” diye sordu.", sentence(q, "sordu"))
        assertEquals("“Nereye gidiyorsun?” diye sordu.", sentence(q, "Nereye"))
        assertEquals("Cevap gelmedi.", sentence(q, "Cevap"))
        val g = "“Gel!” dedi. Sonra gitti."
        assertEquals("“Gel!” dedi.", sentence(g, "dedi"))
        val b = "Belki… belki de haklıydı. Sonra sustu."
        assertEquals("Belki… belki de haklıydı.", sentence(b, "haklıydı"))
        // Büyük harfle süren soru/ünlem yine cümleyi bitiriyor.
        val n = "Neden? Bilmiyorum. Gel! Hadi."
        assertEquals("Neden?", sentence(n, "Neden"))
        assertEquals("Gel!", sentence(n, "Gel"))
        // Sürüklemede etiket cümlesi başı sayılmıyor: noktası yalnız sonda.
        assertEquals("diye sordu", dragged("“Ne?” diye sordu. Sonra", "diye", "sordu"))
    }

    @Test
    fun yeniKisaltmalar_cumleyiBolmez() {
        listOf(
            "Hz. Muhammed Medine'ye gitti. Sonra döndü." to "Hz. Muhammed Medine'ye gitti.",
            "Sn. Ahmet Yılmaz geldi. Sonra gitti." to "Sn. Ahmet Yılmaz geldi.",
            "St. Louis şehrine vardı. Sonra döndü." to "St. Louis şehrine vardı.",
            "Gen. Kenan konuştu. Sonra sustu." to "Gen. Kenan konuştu.",
            "Atatürk Cad. No. 5 adresine gitti. Sonra döndü." to "Atatürk Cad. No. 5 adresine gitti.",
            "Moda Mah. Bahariye Sok. 12 numara. Sonra döndü." to "Moda Mah. Bahariye Sok. 12 numara.",
            "Yeşil Ltd. Şti. teklif verdi. Sonra döndü." to "Yeşil Ltd. Şti. teklif verdi.",
        ).forEach { (t, first) ->
            assertEquals(t, first, sentence(t, t.substring(first.length - 6, first.length - 2)))
            assertEquals(t, t.substring(first.length + 1), sentence(t, "Sonra"))
        }
        // Küçük harfli sıradan kelime cümleyi bitiriyor ("sok" emir kipi).
        assertEquals("Elini cebine sok.", sentence("Elini cebine sok. Sonra bak.", "cebine"))
    }

    // --- 3. Kart bağlamı ondalık ve kısaltmada kesilmiyor ---

    @Test
    fun kartBaglami_cumleKuraliIleAyni() {
        val t = "Prof. Dr. Kahneman fiyatı 3.5 lira buldu. Sonra gitti."
        assertEquals("Prof. Dr. Kahneman fiyatı 3.5 lira buldu.", context(t, "lira"))
        assertEquals("Sonra gitti.", context(t, "gitti"))
        val d = "“Nereye gidiyorsun?” diye sordu. Cevap gelmedi."
        assertEquals("“Nereye gidiyorsun?” diye sordu.", context(d, "diye"))
        // İki cümleye yayılan seçim iki cümleyi birden alıyor.
        val two = "Ali geldi. Veli gitti. Son."
        val s = two.indexOf("geldi")
        val e = two.indexOf("Veli") + 4
        val kt = Class.forName("com.ahmety.uygulama.core.designsystem.ReadingTextKt")
        val m = kt.declaredMethods.first { it.name.startsWith("contextAround") }
        m.isAccessible = true
        assertEquals("Ali geldi. Veli gitti.", m.invoke(null, two, s, e))
    }

    // --- 4/8. Büyük harfli I ---

    @Test
    fun buyukHarfliKelimedeI_noktasiz() {
        assertFalse(sameHighlight("DIŞ", "diş"))
        assertTrue(sameHighlight("DIŞ", "dış"))
        assertTrue(sameHighlight("DİŞ", "diş"))
        assertTrue(sameHighlight("IŞIK", "ışık"))
        assertTrue(sameHighlight("KIR", "kır"))
        assertFalse(sameHighlight("KIR", "kir"))
        // Baş harfteki I belirsiz: cümle başındaki "Işık" ve İngilizce "In".
        assertTrue(sameHighlight("Işık", "ışık"))
        assertTrue(sameHighlight("In", "in"))
        assertTrue(sameHighlight("I", "i"))
        // Uzunluk ve konum korunuyor (boyama katlanmış metinde indeksle arıyor).
        val t = "Kapı DIŞ tarafta"
        assertEquals(t.length, foldText(t).length)
        assertEquals("kapı dış tarafta", foldText(t))
    }

    @Test
    fun depoEslesmesi_birebirAnahtarOnce() {
        data class E(val title: String)
        val list = listOf(E("işık"), E("ışık"))
        assertEquals("ışık", list.findHighlight("Işık") { it.title }?.title)
        assertEquals("ışık", list.findHighlight("ışık") { it.title }?.title)
        val dis = listOf(E("diş"))
        assertNull(dis.findHighlight("DIŞ") { it.title })
        assertEquals("diş", dis.findHighlight("DİŞ") { it.title }?.title)
        assertEquals(highlightKey("dış"), highlightKey("DIŞ"))
    }

    // --- 5/6. Kaydın rengi görünen renklerden biri, mavi/kırmızı önde ---

    private fun place(n: Int) = "0:0.${n * 10}-0.${n * 10 + 3}"

    private fun visible(source: String): List<HighlightColor> =
        HighlightRef.places(source).mapNotNull { HighlightRef.colorAt(source, it) }

    private fun mark(source: String?, n: Int, c: HighlightColor): String =
        if (source == null) HighlightRef.withPlaces(HighlightRef.encode("book", 1, c), listOf(place(n)))
        else HighlightRef.sourceAfterMarking(source, place(n), c)

    @Test
    fun kaldirinca_kayitRengiGorunenRenk() {
        var s = mark(null, 0, BLUE)
        s = mark(s, 1, YELLOW)
        s = mark(s, 2, GREEN)
        s = HighlightRef.sourceAfterRemoving(s, place(2))!!
        assertEquals(listOf(BLUE, YELLOW), visible(s))
        assertTrue(HighlightRef.color(s) in visible(s))
        assertEquals(BLUE, HighlightRef.color(s))
        // Yalnız sarı ve yeşil kalınca, kaldırılan yeşilse kayıt sarı.
        var y = mark(null, 0, YELLOW)
        y = mark(y, 1, GREEN)
        y = mark(y, 2, BLUE)
        y = HighlightRef.sourceAfterRemoving(y, place(2))!!
        assertEquals(listOf(YELLOW, GREEN), visible(y))
        assertTrue(HighlightRef.color(y) in visible(y))
    }

    @Test
    fun maviYerVarken_kayitCalismadanDusmez() {
        var s = mark(null, 0, BLUE)
        s = mark(s, 1, YELLOW)
        assertEquals(listOf(BLUE, YELLOW), visible(s))
        assertEquals(BLUE, HighlightRef.color(s))
        assertTrue(HighlightRef.color(s) in HighlightRef.STUDIED_COLORS)
        // Kırmızı seçilince kırmızı (o da çalışılıyor; son karar).
        s = mark(s, 2, RED)
        assertEquals(RED, HighlightRef.color(s))
        assertEquals(listOf(BLUE, YELLOW, RED), visible(s))
        // Mavi yer sarıya çevrilince çalışılan renk kırmızı kalıyor.
        s = mark(s, 0, YELLOW)
        assertEquals(listOf(YELLOW, YELLOW, RED), visible(s))
        assertEquals(RED, HighlightRef.color(s))
        // Hiç çalışılan renk kalmayınca son seçilen.
        s = mark(s, 2, GREEN)
        assertEquals(listOf(YELLOW, YELLOW, GREEN), visible(s))
        assertEquals(GREEN, HighlightRef.color(s))
        // Tek yerin rengi değişince kayıt da değişiyor (mavi → sarı çalışmadan çıkar).
        var one = mark(null, 0, BLUE)
        one = mark(one, 0, YELLOW)
        assertEquals(YELLOW, HighlightRef.color(one))
        assertEquals(listOf(YELLOW), visible(one))
    }

    @Test
    fun dortRenk_herYerKendiRengini_korur() {
        var s: String? = null
        listOf(YELLOW, BLUE, GREEN, RED).forEachIndexed { i, c -> s = mark(s, i, c) }
        assertEquals(listOf(YELLOW, BLUE, GREEN, RED), visible(s!!))
        assertTrue(HighlightRef.color(s) in HighlightRef.STUDIED_COLORS)
        listOf(3, 1).forEach { s = HighlightRef.sourceAfterRemoving(s, place(it)) }
        assertEquals(listOf(YELLOW, GREEN), visible(s!!))
        assertTrue(HighlightRef.color(s) in visible(s!!))
    }
}

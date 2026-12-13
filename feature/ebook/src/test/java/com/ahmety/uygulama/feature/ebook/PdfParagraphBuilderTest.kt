package com.ahmety.uygulama.feature.ebook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PDF metin görünümünün paragraf kurucusu, gerçek satır ölçüleriyle.
 *
 * Satırlar Chrome'un bastığı A5 kitap sayfalarından (PDFBox'ın verdiği
 * yer ve punto) alındı: girintili kitap düzeni, boşluklu blok düzeni, iki
 * sütun, Arapça; Türkçe ve Almanca kelime bölmeleri.
 */
class PdfParagraphBuilderTest {

    /** Taban çizgisi [baseline] olan satır; A5 sayfada [size] puntoluk yazının kutusu. */
    private fun ln(
        text: String,
        baseline: Float,
        left: Float = 0.121f,
        right: Float = 0.877f,
        size: Float = 13f,
        bold: Boolean = false,
    ) = PdfLine(text, left, baseline - size * 0.78f / 595f, right, baseline + size * 0.22f / 595f, size, bold)

    private val step = 0.0227f

    @Test
    fun kitapSayfasi_girinti_baslik_tire_ustBilgi() {
        var y = 0.146f
        val lines = mutableListOf(
            ln("Chapter One", y, 0.347f, 0.651f, size = 24f, bold = true),
        )
        y = 0.203f
        listOf(
            "It was a bright cold day in April, and the clocks were striking",
            "thirteen. Winston Smith, his chin nuzzled into his breast in an",
            "effort to escape the vile wind, slipped quickly through the",
            "glass doors of Victory Mansions, though not quickly enough to",
        ).forEach { lines += ln(it, y); y += step }
        lines += ln("prevent a swirl of gritty dust from entering along with him.", y, right = 0.838f); y += step
        lines += ln("The hallway smelt of boiled cabbage and old rag mats. At", y, left = 0.157f); y += step
        lines += ln("forty-five, with a heavy black moustache and ruggedly hand‐", y); y += step
        lines += ln("some features.", y, right = 0.299f); y += 0.05f
        lines += ln("Notes on the experiment", y, right = 0.55f, size = 17f, bold = true); y += 0.034f
        lines += ln("Researchers found that the participants walked more slowly down the corri‐", y); y += step
        lines += ln("dor. Many replications failed.", y, right = 0.42f); y += 0.039f
        lines += ln("First item of the list that is long enough to wrap onto a", y, left = 0.193f); y += step
        lines += ln("second line of text in the page.", y, left = 0.193f, right = 0.565f); y += step
        lines += ln("Second item.", y, left = 0.193f, right = 0.35f); y += 0.039f
        lines += ln("Mr. A. Tversky and Prof. D. Kahneman wrote about heuris‐", y, left = 0.157f); y += step
        lines += ln("tics. The well-known results were published in 1974, and the", y)
        // Chrome'un üst ve alt bilgisi akışın sonunda geliyor.
        lines += ln("12/13/26, 11:01 AM", 0.038f, 0.057f, 0.22f, size = 10f)
        lines += ln("file:///tmp/kitap.html 1/3", 0.972f, 0.057f, 0.942f, size = 10f)

        assertEquals(
            listOf(
                "Chapter One",
                "It was a bright cold day in April, and the clocks were striking thirteen. Winston Smith, his chin " +
                    "nuzzled into his breast in an effort to escape the vile wind, slipped quickly through the glass " +
                    "doors of Victory Mansions, though not quickly enough to prevent a swirl of gritty dust from " +
                    "entering along with him.",
                "The hallway smelt of boiled cabbage and old rag mats. At forty-five, with a heavy black moustache " +
                    "and ruggedly handsome features.",
                "Notes on the experiment",
                "Researchers found that the participants walked more slowly down the corridor. Many replications failed.",
                "First item of the list that is long enough to wrap onto a second line of text in the page.",
                "Second item.",
                "Mr. A. Tversky and Prof. D. Kahneman wrote about heuristics. The well-known results were " +
                    "published in 1974, and the",
            ),
            pdfParagraphsOf(lines),
        )
    }

    @Test
    fun blokDuzen_bosluklaAyrilir_numaraliMadde_siraSayisiMaddeDegil() {
        var y = 0.12f
        val lines = mutableListOf<PdfLine>()
        fun add(text: String, right: Float = 0.877f, gapAfter: Float = step) {
            lines += ln(text, y, right = right)
            y += gapAfter
        }
        add("Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaş-")
        add("lılıkla ilgili kelimeleri okuyan insanların koridorda daha yavaş")
        add("yürüdüğü bulgular yayımlandı. Bunlar sonra tartışıldı ve 2. Dünya")
        add("Savaşı'ndan sonraki çalışmalar da sorgulandı; tartışma ilk kez", gapAfter = step)
        add("19. yüzyıldan kalma bir yöntemle yürütüldü ve yazar A. Tversky,")
        add("A. Tversky'nin yöntemini savundu.", right = 0.5f, gapAfter = 0.036f)
        add("Yapılacaklar:", right = 0.3f, gapAfter = 0.036f)
        add("1. Gözden geçirilmiş bütçeyi üç senaryoyla kurul toplantısına hazırla.")
        add("2. Mimarla görüş.", right = 0.35f)
        add("3. Sonraki toplantıyı planla.", right = 0.4f)

        assertEquals(
            listOf(
                "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili kelimeleri okuyan " +
                    "insanların koridorda daha yavaş yürüdüğü bulgular yayımlandı. Bunlar sonra tartışıldı ve 2. " +
                    "Dünya Savaşı'ndan sonraki çalışmalar da sorgulandı; tartışma ilk kez 19. yüzyıldan kalma bir " +
                    "yöntemle yürütüldü ve yazar A. Tversky, A. Tversky'nin yöntemini savundu.",
                "Yapılacaklar:",
                "1. Gözden geçirilmiş bütçeyi üç senaryoyla kurul toplantısına hazırla.",
                "2. Mimarla görüş.",
                "3. Sonraki toplantıyı planla.",
            ),
            pdfParagraphsOf(lines),
        )
    }

    @Test
    fun almanca_bolunmusKelimeBirlesir_baglactanOncekiTireKalir() {
        var y = 0.2f
        val lines = listOf(
            "Die Donaudampfschiff-",
            "fahrtsgesellschaft verhandelte über Ein-",
            "und Ausgangsbedingungen der Straßen­",
            "bahnhaltestellen sowie die Nord-",
            "Süd-Verbindung.",
        ).map { text -> ln(text, y).also { y += step } }
        assertEquals(
            listOf(
                "Die Donaudampfschifffahrtsgesellschaft verhandelte über Ein- und Ausgangsbedingungen der " +
                    "Straßenbahnhaltestellen sowie die Nord- Süd-Verbindung.",
            ),
            pdfParagraphsOf(lines),
        )
    }

    @Test
    fun arapca_sagaYasli_kisaSonSatir_sagdanGirinti() {
        val lines = listOf(
            ln("ولد الكاتب في عام 2024 م في مدينة Paris الجميلة، ثم انتقل إلى", 0.125f, 0.144f, 0.863f, 14f),
            ln("لا مكان. قال: لا، لن أذهب!", 0.153f, 0.574f, 0.863f, 14f),
            // Yeni paragraf sağdan girintili başlıyor.
            ln("الصفحة رقم 12 من الكتاب تحتوي على 345 كلمة وهي", 0.181f, 0.144f, 0.83f, 14f),
            ln("صفحة طويلة.", 0.209f, 0.6f, 0.863f, 14f),
        )
        assertEquals(
            listOf(
                "ولد الكاتب في عام 2024 م في مدينة Paris الجميلة، ثم انتقل إلى لا مكان. قال: لا، لن أذهب!",
                "الصفحة رقم 12 من الكتاب تحتوي على 345 كلمة وهي صفحة طويلة.",
            ),
            pdfParagraphsOf(lines),
        )
    }

    @Test
    fun ustBilgiVeSayfaNumarasi_atilir_bolumBasligiKalir() {
        var y = 0.15f
        val body = (0 until 8).map { i ->
            ln("Body line number $i of the page that goes all the way across", y).also { y += step }
        }
        fun page(top: List<PdfLine>, bottom: List<PdfLine>) = pdfParagraphsOf(top + body + bottom).single()
        val expected = body.joinToString(" ") { it.text }
        // Numaralı üst bilgi ve tek başına numara.
        assertEquals(expected, page(listOf(ln("24  THE TITLE OF THE BOOK", 0.06f)), listOf(ln("- 12 -", 0.95f, 0.45f, 0.55f))))
        assertEquals(expected, page(listOf(ln("CHAPTER TWO  25", 0.06f)), listOf(ln("Sayfa 3 / 120", 0.95f, 0.4f, 0.6f))))
        assertEquals(expected, page(emptyList(), listOf(ln("xiv", 0.95f, 0.48f, 0.52f))))
        // Küçük puntolu numarasız üst bilgi de gidiyor.
        assertEquals(expected, page(listOf(ln("The Title of the Book", 0.06f, size = 9f)), emptyList()))
        // Gövdeden büyük bölüm numarası tepede olsa da kalıyor.
        assertEquals(
            listOf("IV", expected),
            pdfParagraphsOf(listOf(ln("IV", 0.07f, 0.45f, 0.55f, size = 26f)) + body),
        )
        // Sayfanın ortasındaki sayı (tablo değeri) atılmıyor.
        val middle = listOf(ln("1984", 0.5f, 0.45f, 0.55f))
        assertTrue("1984" in pdfParagraphsOf(body + middle))
    }

    @Test
    fun ikiSutun_paragrafSutunAtlayincaSuruyor() {
        var y = 0.2f
        val left = (0 until 4).map { i ->
            ln("left column line $i continues the sentence without stopping and", y, 0.1f, 0.48f).also { y += step }
        }
        y = 0.2f
        val right = listOf(
            "goes on in the right column until it finally ends.",
            "A new paragraph starts in the right column and it",
            "continues here.",
        ).mapIndexed { i, text ->
            ln(text, y, if (i == 1) 0.55f else 0.52f, if (i == 2) 0.65f else 0.9f).also { y += step }
        }
        val paragraphs = pdfParagraphsOf(left + right)
        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[0].endsWith("and goes on in the right column until it finally ends."))
        assertEquals("A new paragraph starts in the right column and it continues here.", paragraphs[1])
    }

    @Test
    fun yaziTanima_kutuYuksekligiOynasaBileBolmez_buyukBaslikBoler() {
        var y = 0.2f
        val heights = listOf(0.018f, 0.014f, 0.019f, 0.015f, 0.018f)
        val lines = mutableListOf(PdfLine("Introduction", 0.1f, 0.12f, 0.4f, 0.15f, 0.03f))
        heights.forEachIndexed { i, h ->
            lines += PdfLine("ocr line $i of a paragraph that keeps going on", 0.1f, y - h, 0.9f, y, h)
            y += 0.024f
        }
        assertEquals(
            listOf("Introduction", (0 until 5).joinToString(" ") { "ocr line $it of a paragraph that keeps going on" }),
            pdfParagraphsOf(lines, PdfLineSource.OCR),
        )
    }

    @Test
    fun yersizSatirlar_eskiKurala_dusuyor() {
        // Bir satırın bile yeri yoksa paragraflar yalnız metne bakılarak kuruluyor.
        val lines = listOf(PdfLine("Kısa bir başlık"), ln("Uzun bir satır ki cümlesi devam ediyor ve", 0.2f))
        assertEquals(listOf("Kısa bir başlık Uzun bir satır ki cümlesi devam ediyor ve"), pdfParagraphsOf(lines))
        assertTrue(pdfParagraphsOf(emptyList()).isEmpty())
        assertTrue(pdfParagraphsOf(listOf(ln("   ", 0.2f), PdfLine("​"))).isEmpty())
    }

    @Test
    fun satirTemizligi_bagliHarf_yumusakTire_gorunmezKarakter() {
        assertEquals("final office", cleanLine("ﬁnal oﬃce"))
        assertEquals("kelime", cleanLine("ke­li​me"))
        assertEquals("keli­", cleanLine("keli­"))
        assertEquals("a b", cleanLine("a \t b"))
        assertEquals("لأ", cleanLine("ﻷ"))
        var y = 0.2f
        val lines = listOf("Bir keli­", "me daha.").map { ln(it, y).also { y += step } }
        assertEquals(listOf("Bir kelime daha."), pdfParagraphsOf(lines))
        // Paragrafın sonunda kalan yumuşak tire görünür tireye dönüyor.
        assertEquals(listOf("Sayfa sonunda keli-"), pdfParagraphsOf(listOf(ln("Sayfa sonunda keli­", 0.2f))))
    }

    @Test
    fun sayfaNumarasiTanima() {
        listOf("12", "- 12 -", "[7]", "xiv", "XIV", "Sayfa 3", "Page 3 of 9", "s. 45", "12 / 300", "٤٥", "Seite 7")
            .forEach { assertTrue(it, isPageNumber(it)) }
        listOf("12 kişi geldi", "Chapter 12 begins", "", "I am here").forEach { assertFalse(it, isPageNumber(it)) }
    }

    @Test
    fun madde_isaretleri() {
        assertTrue(isListItem("önceki satır", "• Madde"))
        assertTrue(isListItem("önceki satır", "– Konuşma çizgisi"))
        assertTrue(isListItem("önceki satır", "a) Seçenek"))
        assertTrue(isListItem("önceki satır", "(iv) Seçenek"))
        assertTrue(isListItem("Yapılacaklar:", "1. Bütçe"))
        assertTrue(isListItem(null, "2. Bütçe"))
        // Cümle ortasında satır başına düşen sıra sayısı ve baş harf madde değil.
        assertFalse(isListItem("tartışma ilk kez", "19. yüzyıldan kalma"))
        assertFalse(isListItem("yazan", "A. Tversky"))
        assertFalse(isListItem("Bitti.", "C. S. Lewis yazdı"))
    }

    @Test
    fun bozukMetinKatmani_taninir() {
        val shifted = "Wkh txlfn eurzq ira mxpsv ryhu wkh odcb grj zkloh wkh frpplwwhh gholehudwhv derxw " +
            "wkh ixwxuh ri sxeolf wudqvsruw lq wkh rog flwb fhqwuh dqg lwv pdqb qduurz vwuhhwv"
        assertTrue(looksGarbled(listOf(shifted)))
        val noSpaces = ",WZDVDEULJKWFROGGD\\LQ\$SULODQGWKHFORFNVZHUHVWULNLQJ WKLUWHHQ: LQVWRQ6PLWKKLVFKLQQX]]OHGLQWRKLVEUHDVWLQDQ " +
            "H RUWWRHVFDSHWKHYLOHZLQG VOLSSHGTXLFNO\\ WKURXJKWKH JODVVGRRUVRI9LFWRU\\0 DQVLRQVWKRXJKQRWT"
        assertTrue(looksGarbled(listOf(noSpaces)))
        assertFalse(looksGarbled(listOf("It was a bright cold day in April, and the clocks were striking thirteen. ".repeat(3))))
        assertFalse(
            looksGarbled(
                listOf("Die Bundesrepublik Deutschland und die Donaudampfschifffahrtsgesellschaftskapitäne verhandelten über Straßenbahnhaltestellen. ".repeat(2)),
            ),
        )
        assertFalse(looksGarbled(listOf("Bu konu ikna literatürünün en çok yara alan alanı; yaşlılıkla ilgili kelimeleri okuyan insanlar. ".repeat(3))))
        // Sessiz harfi bol diller (Lehçe, Çekçe) de bozuk sayılmıyor.
        assertFalse(
            looksGarbled(
                listOf(
                    ("Litwo! Ojczyzno moja! ty jesteś jak zdrowie. Ile cię trzeba cenić, ten tylko się dowie, kto cię " +
                        "stracił. Byl pozdní večer, první máj, večerní máj, byl lásky čas. Hrdliččin zval ku lásce hlas. ").repeat(2),
                ),
            ),
        )
        // Arapça bu ölçüye girmiyor; kısa metin de.
        assertFalse(looksGarbled(listOf("كان يوما مشرقا باردا من أيام شهر أبريل ".repeat(10))))
        assertFalse(looksGarbled(listOf("Wkh txlfn")))
    }

    @Test
    fun sagdanSola_harfKutulariOkumaSirasina() {
        // Chrome'un bastığı "الفصل الأول": kutular ekrandaki soldan sağa sırayla.
        val title = listOf("ل", "و", "ﻷ", "ا", " ", "ﻞ", "ﺼ", "ﻔ", "ﻟ", "ا")
        assertEquals("الفصل الأول", cleanLine(PdfTextLayer.logicalOrderOf(title)!!))
        // Sayı soldan sağa kalıyor: "عام 2024 م".
        val mixed = listOf("م", " ", "2", "0", "2", "4", " ", "م", "ا", "ع")
        assertEquals("عام 2024 م", PdfTextLayer.logicalOrderOf(mixed))
        // "لا" bitişik harfi açılınca "ال" olmuyor.
        assertEquals("لا مكان", cleanLine(PdfTextLayer.logicalOrderOf(listOf("ن", "ا", "ك", "م", " ", "ﻻ"))!!))
        // Soldan sağa yazıya dokunulmuyor.
        assertNull(PdfTextLayer.logicalOrderOf(listOf("a", "b", " ", "1")))
        assertNull(PdfTextLayer.logicalOrderOf(emptyList()))
    }

    @Test
    fun akisSirasiKarisik_taninir_ikiSutunKarisikSayilmaz() {
        fun at(top: Float, left: Float = 0.1f) = PdfLine("x", left, top, left + 0.3f, top + 0.015f, 10f)
        val ordered = (0 until 12).map { at(0.1f + it * 0.02f) }
        assertFalse(PdfTextLayer.outOfOrder(ordered))
        val twoColumns = (0 until 6).map { at(0.1f + it * 0.02f) } + (0 until 6).map { at(0.1f + it * 0.02f, 0.55f) }
        assertFalse(PdfTextLayer.outOfOrder(twoColumns))
        val shuffled = listOf(5, 1, 9, 3, 11, 0, 7, 2, 10, 4, 8, 6).map { at(0.1f + it * 0.02f) }
        assertTrue(PdfTextLayer.outOfOrder(shuffled))
    }

    @Test
    fun yaziTanimaSatirlari_tanimaninSirasiyla() {
        fun word(text: String, line: String, left: Float, top: Float, block: Int, row: Int) =
            OcrWord(text, left, top, left + 0.1f, top + 0.02f, line, block, row)
        // İki sütun aynı hizada: yüksekliğe bakılarak toplansaydı satırlar karışırdı.
        val words = listOf(
            word("Sol", "Sol sütun", 0.1f, 0.1f, 0, 0), word("sütun", "Sol sütun", 0.2f, 0.1f, 0, 0),
            word("devam", "devam eder", 0.1f, 0.13f, 0, 1), word("eder", "devam eder", 0.2f, 0.13f, 0, 1),
            word("Sağ", "Sağ sütun", 0.6f, 0.1f, 1, 2), word("sütun", "Sağ sütun", 0.7f, 0.1f, 1, 2),
        )
        assertEquals(listOf("Sol sütun", "devam eder", "Sağ sütun"), ocrLines(words).map { it.text })
        assertEquals(0.6f, ocrLines(words)[2].left, 0.0001f)
    }
}

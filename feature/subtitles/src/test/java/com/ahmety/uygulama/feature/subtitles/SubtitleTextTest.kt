package com.ahmety.uygulama.feature.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleTextTest {

    private val srt = """
        1
        00:00:01,000 --> 00:00:03,000
        The <i>abundant</i> harvest fed the village.

        2
        00:00:04,000 --> 00:00:06,000
        - We can't stay here.
        - The harvest is abundant.
    """.trimIndent()

    @Test
    fun `zaman ve sira satirlari atiliyor`() {
        val lines = SubtitleText.lines(srt)
        assertEquals(3, lines.size)
        assertTrue(lines.none { it.contains("-->") })
        assertTrue(lines.none { it.contains("<i>") })
    }

    @Test
    fun `kelimeler sayiliyor ve baglam aliniyor`() {
        val words = SubtitleText.words(srt).associateBy { it.word }
        assertEquals(2, words.getValue("abundant").count)
        assertEquals(2, words.getValue("harvest").count)
        assertTrue(words.getValue("abundant").context.contains("harvest"))
        // Kesme işaretli kısaltmalar alınmıyor: sözlükte karşılıkları yok.
        assertTrue(words.keys.none { it.contains('\'') })
    }

    @Test
    fun `cekimler kokune inip bilinen kelime sayiliyor`() {
        // "lions" listede yok ama "lion" var: bilinen bir kelimeyi
        // "çok nadir" diye listeye sokmamalı.
        val ranks = mapOf("lion" to 1500, "owe" to 900, "straighten" to 3800)
        assertEquals(1500, WordRank.rankOf("lions", ranks))
        assertEquals(900, WordRank.rankOf("owes", ranks))
        assertEquals(3800, WordRank.rankOf("straightened", ranks))
        // Listede hiç karşılığı olmayan kelimenin yeri yok.
        assertNull(WordRank.rankOf("amorphous", ranks))
    }

    @Test
    fun `ozel adlar eleniyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            I set up Janice in an apartment.

            2
            00:00:04,000 --> 00:00:06,000
            Janice can do what she wants.

            3
            00:00:07,000 --> 00:00:09,000
            The apartment was empty.
        """.trimIndent()

        val names = SubtitleText.properNouns(srt)
        assertTrue("janice" in names)
        // "The" satır başında büyük ama başka yerde küçük geçiyor: özel ad değil.
        assertTrue("the" !in names)
        assertTrue("apartment" !in names)
    }

    @Test
    fun `kelimeler filmde gecme sikligina gore siralaniyor`() {
        val words = listOf(
            SubtitleWord("amorphous", 1, "an amorphous shape"),
            SubtitleWord("lions", 4, "throw him to the lions"),
            SubtitleWord("harvest", 2, "the harvest"),
            SubtitleWord("village", 2, "the village"),
        )
        val picked = SubtitleText.selectWords(
            words = words,
            ranks = emptyMap(),
            properNouns = emptySet(),
            alreadySeen = emptySet(),
            limit = 10,
        ).map { it.text }
        // Zorluk eşiği yok: hepsi listede, en sık geçen önde; eşitlerde
        // filmdeki ilk geçiş sırası korunuyor.
        assertEquals(listOf("lions", "harvest", "village", "amorphous"), picked)
    }

    @Test
    fun `ozel ad ve kaydedilmis kelime listeye girmiyor`() {
        val words = listOf(
            SubtitleWord("janice", 9, "Janice can do what she wants"),
            SubtitleWord("apartment", 3, "an apartment"),
            SubtitleWord("empty", 2, "it was empty"),
            SubtitleWord("diner", 1, "at the diner"),
        )
        val picked = SubtitleText.selectWords(
            words = words,
            ranks = emptyMap(),
            properNouns = setOf("janice"),
            alreadySeen = setOf("apartment"),
            limit = 2,
        ).map { it.text }
        assertEquals(listOf("empty", "diner"), picked)
    }

    @Test
    fun `bicim etiketleri ve konum etiketleri temizleniyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            {\an8}<font color="#ffffff">Meet me at the <b>docks</b>.</font>
        """.trimIndent()

        val lines = SubtitleText.lines(srt)
        assertEquals(listOf("Meet me at the docks."), lines)
    }

    @Test
    fun `nokta ve rakamlar kelime sanilmiyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            Room 237 -- well-lit, quiet, O'Brien said.
        """.trimIndent()

        val words = SubtitleText.words(srt).map { it.word }
        assertTrue("well-lit" in words)
        assertTrue("room" in words)
        assertTrue("said" in words)
        // Rakamlar, kesme işaretliler ve üç harften kısalar dışarıda.
        assertTrue(words.none { it.any(Char::isDigit) })
        assertTrue(words.none { it.contains('\'') })
    }

    @Test
    fun `kapanmayan isaret repligi yutmuyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            It's 5 < 10, believe me.

            2
            00:00:04,000 --> 00:00:06,000
            The pointer --> north, remember.
        """.trimIndent()

        val lines = SubtitleText.lines(srt)
        // Kapanışı olmayan "<" etiket değil; satırın kalanı duruyor.
        assertTrue(lines.any { it.contains("believe me") })
        // İçinde ok geçen replik zaman satırı değil.
        assertTrue(lines.any { it.contains("north") })
    }

    @Test
    fun `arapca yazim sadelestiriliyor`() {
        // Harekeli ve harekesiz aynı kelime; elifin üç biçimi tek elif.
        assertEquals("كتاب", ArabicText.normalize("كِتَاب"))
        assertEquals("امر", ArabicText.normalize("أمر"))
        assertEquals("علي", ArabicText.normalize("على"))
        assertEquals("مدرسه", ArabicText.normalize("مدرسة"))
    }

    @Test
    fun `arapca ekler soyuluyor`() {
        // "ve kalemle" -> و + ب + ال + قلم
        assertTrue("قلم" in ArabicText.stems("وبالقلم"))
        assertTrue("كتاب" in ArabicText.stems("الكتاب"))
        assertTrue("معلم" in ArabicText.stems("المعلمون"))
    }

    @Test
    fun `arapca kelimeler ayiklaniyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            هذا الكتاب جميل جدا.
        """.trimIndent()

        val words = SubtitleText.words(srt).map { it.word }
        assertTrue("الكتاب" in words)
        assertTrue("جميل" in words)
        // Latin harf yok, tek karakterli parçalar kelime sayılmıyor.
        assertTrue(words.none { it.any { char -> char in 'a'..'z' } })
    }

    @Test
    fun `arapcada listede olmayan yazim eleniyor`() {
        // Arapçada büyük harf yok, özel adı oradan ayırt edemiyoruz; listede
        // hiç geçmeyen yazımı eliyoruz.
        val words = listOf(
            SubtitleWord("مدرسه", 3, "هذه مدرسه"),
            SubtitleWord("جوزيبينا", 2, "اسمها جوزيبينا"),
        )
        val ranks = mapOf("مدرسه" to 9000)
        val picked = SubtitleText.selectWords(
            words = words,
            ranks = ranks,
            properNouns = emptySet(),
            alreadySeen = emptySet(),
            limit = 10,
        ).map { it.text }
        assertTrue("مدرسه" in picked)
        assertTrue("جوزيبينا" !in picked)
    }

    @Test
    fun `replikler ayri paragraf kaliyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            I had to straighten out
            her boss at the diner.

            2
            00:00:04,000 --> 00:00:06,000
            Let's go.
        """.trimIndent()

        // Okuma ekranı için birim replik: iki replik birleşmiyor. Cümle
        // birleştirme burada yanlış olurdu, noktası olmayan altyazılarda
        // metin tek duvara dönüşüyordu.
        val cues = SubtitleText.cues(srt)
        assertEquals(2, cues.size)
        // Repliğin kendi satır sonu da duruyor: altyazının biçimi bilgi
        // taşıyor, onu düzleştirmek okuyanı yanıltıyordu.
        assertEquals("I had to straighten out\nher boss at the diner.", cues.first())
        assertEquals("Let's go.", cues.last())
    }

    @Test
    fun `karsilikli konusma tek cumleye donusmuyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            - Yes, if I'm not mistaken.
            - Do you know how to read a map?
        """.trimIndent()

        // Eskiden satırlar boşlukla birleşip baştaki tireler siliniyordu;
        // iki kişinin konuşması tek bir cümle gibi görünüyordu.
        val cue = SubtitleText.cues(srt).single()
        assertEquals("- Yes, if I'm not mistaken.\n- Do you know how to read a map?", cue)
    }

    @Test
    fun `italik kaliyor diger etiketler gidiyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            <i>Have you ever looked at a map?</i>

            2
            00:00:04,000 --> 00:00:06,000
            <b>Bold</b> and {\an8}positioned.
        """.trimIndent()

        val cues = SubtitleText.cues(srt)
        // İtalik "bu ses sahnede değil" demek; okurken gerekiyor.
        assertEquals("<i>Have you ever looked at a map?</i>", cues.first())
        // Kalın yazı ve konumlandırma yalnızca biçim.
        assertEquals("Bold and positioned.", cues.last())
    }

    @Test
    fun `italik kelime cikarmayi bozmuyor`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            <i>Peculiar</i> circumstances.
        """.trimIndent()

        // Kelime çıkarma etiketsiz metin görmeye devam ediyor:
        // italik yalnızca okuma ekranına gidiyor.
        val words = SubtitleText.words(srt).map { it.word }
        assertTrue("peculiar" in words)
        assertTrue("circumstances" in words)
    }

    @Test
    fun `ayni surum grubu eslesiyor`() {
        val english = "The.Matrix.1999.1080p.BluRay.x264-YIFY"
        val turkishYify = "The.Matrix.1999.1080p.BluRay.x264.YTS"
        val turkishOther = "The.Matrix.1999.720p.HDTV.RARBG"
        assertTrue(
            ReleaseMatch.score(english, turkishYify) > ReleaseMatch.score(english, turkishOther),
        )
        assertEquals("yify", ReleaseMatch.groupOf(turkishYify))
    }

    @Test
    fun `yalniz rakamli replik kalir sira numarasi gider`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            3

            2
            00:00:04,000 --> 00:00:06,000
            Call
            911

            3

            00:00:07,000 --> 00:00:08,000
            1984
        """.trimIndent()

        assertEquals(listOf("3", "Call\n911", "1984"), SubtitleText.cues(srt))
    }

    private fun hit(
        language: String,
        release: String,
        movie: String = "Dune",
        year: Int = 2021,
        downloads: Int = 10,
    ) = SubtitleHit(
        fileId = 1,
        language = language,
        release = release,
        movieName = movie,
        year = year,
        downloads = downloads,
        fromHash = false,
    )

    @Test
    fun `turkce altyazi ayni adli baska filmden secilmiyor`() {
        val english = hit("en", "Dune.2021.1080p.WEBRip.x264-YIFY")
        val old = hit("tr", "Dune.1984.1080p.BluRay.x264-YIFY", year = 1984, downloads = 900)
        val right = hit("tr", "Dune.2021.720p.WEB.RARBG")
        assertEquals(right, ReleaseMatch.turkishFor(english, listOf(english, old, right)))
        assertNull(ReleaseMatch.turkishFor(english, listOf(english, old)))
        // Yıl gelmemişse bilinmiyor sayılıyor, elenmiyor.
        val unknown = old.copy(year = 0)
        assertEquals(unknown, ReleaseMatch.turkishFor(english, listOf(unknown)))
        assertNull(ReleaseMatch.turkishFor(english, listOf(right.copy(movieName = "Dune: Part Two"))))
    }
}

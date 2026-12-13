package com.ahmety.uygulama.feature.ebook

import com.ahmety.uygulama.core.designsystem.DocPos
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.docText
import com.ahmety.uygulama.core.designsystem.encodePlace
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.inWordAt
import com.ahmety.uygulama.core.designsystem.markAt
import com.ahmety.uygulama.core.designsystem.markForPlace
import com.ahmety.uygulama.core.designsystem.markRanges
import com.ahmety.uygulama.core.designsystem.placesInChapter
import com.ahmety.uygulama.core.designsystem.sentenceAt
import com.ahmety.uygulama.core.designsystem.snapDocSelection
import com.ahmety.uygulama.core.designsystem.wordRangeAt
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Doğrulayıcı V2 (metin ve kayıt). "hata_" ile başlayan testler bugünkü
 * YANLIŞ davranışı kayda geçiriyor: geçmeleri hatanın sürdüğünü gösterir.
 */
class VerifierTextStorageV2Test {

    private val shot = "Bu konu ikna literatürünün en çok yara alan alanı. 1990'larda yaşlılıkla ilgili " +
        "kelimeleri okuyan insanların koridorda daha yavaş yürüdüğü, para resmine bakanların daha " +
        "bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
        "yerleştirilen bir kavramın davranışı değiştirmesi) dendi. 2012'den itibaren bu bulguların " +
        "çoğu tekrarlanamadı."

    private fun at(t: String, word: String, inside: Int = 1, from: Int = 0): Int {
        val i = t.indexOf(word, from)
        require(i >= 0) { word }
        return i + inside
    }

    private fun shown(texts: List<String?>, a: DocPos, b: DocPos): DocRange = snapDocSelection(texts, a, b)!!.shown

    /** Seç, kaydet (yerli), yeniden boya; boyanan == kutu metni, her harfte doğru renk. */
    private fun saveAndRedraw(texts: List<String?>, range: DocRange, color: HighlightColor): String {
        val dialog = docText(texts, range)
        val key = highlightKey(dialog)
        val source = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, color), listOf(encodePlace(0, range)))
        val marks = markRanges(texts, mapOf(key to HighlightRef.color(source)!!), placesInChapter(mapOf(key to HighlightRef.places(source)), 0))
        val redrawn = marks.flatMapIndexed { p, l -> l.map { texts[p]!!.substring(it.range.first, it.range.last + 1) } }.joinToString("\n\n")
        assertEquals(dialog, redrawn)
        marks.forEachIndexed { p, l -> l.forEach { s -> (s.range.first..s.range.last).forEach { o -> assertEquals(color, markAt(marks[p], o)!!.value) } } }
        return dialog
    }

    @Test
    fun ekranGoruntusu_bakanlarindanDegistirmesine_dortRenk() {
        val t = listOf<String?>(shot)
        val r = shown(t, DocPos(0, at(shot, "bakanların", 0)), DocPos(0, at(shot, "değiştirmesi)", 12)))
        HighlightColor.entries.forEach { c ->
            assertEquals(
                "bakanların daha bencil davrandığı gibi bulgular yayımlandı. Bunlara “sosyal priming” (fark edilmeden zihne " +
                    "yerleştirilen bir kavramın davranışı değiştirmesi)",
                saveAndRedraw(t, r, c),
            )
        }
    }

    /** Ekran görüntüsü paragrafında her kelime çifti: kaydedilen yer tam olarak boyanıyor. */
    @Test
    fun herKelimeCifti_kayitYenidenAyniYeriBoyar() {
        val p2 = "“Gel,” dedi o. Kahneman’ın 2012'den beri 3.5 puanla ‘tren kazası’ dediği (yani %50) şey; o da öyle."
        val texts = listOf<String?>(shot, null, p2)
        val starts = texts.indices.flatMap { p ->
            val t = texts[p] ?: return@flatMap emptyList()
            t.indices.filter { inWordAt(t, it) && (it == 0 || !inWordAt(t, it - 1)) }.map { DocPos(p, it) }
        }
        var n = 0
        for (x in starts.indices step 3) for (y in x until starts.size step 2) {
            val r = shown(texts, starts[x], DocPos(starts[y].para, starts[y].offset + 1))
            saveAndRedraw(texts, r, HighlightColor.entries[n++ % 4])
        }
        assertTrue(n > 200)
    }

    @Test
    fun tekrarlananKelime_yalnizSecilenYerBoyanir() {
        val p = "o geldi, o gitti, o kaldı."
        val t = listOf<String?>(p)
        val second = at(p, "o gitti", 0)
        val r = shown(t, DocPos(0, second), DocPos(0, second + 1))
        assertEquals("o", saveAndRedraw(t, r, HighlightColor.RED))
        val key = highlightKey("o")
        val places = placesInChapter(mapOf(key to listOf(encodePlace(0, r))), 0)
        val marks = markRanges(t, mapOf(key to HighlightColor.RED), places)[0]
        assertEquals(1, marks.size)
        assertNull(markAt(marks, 0))
        // Üçüncü "o"yu seçen kutuda renk görmüyor, kaldır hiçbir şey silmiyor.
        val third = at(p, "o kaldı", 0)
        val thirdPlace = encodePlace(0, DocRange(DocPos(0, third), DocPos(0, third + 1)))
        assertNull(markForPlace(mapOf(key to HighlightColor.RED), mapOf(key to listOf(encodePlace(0, r))), "o", thirdPlace))
    }

    /**
     * Aynı metnin iki yeri iki farklı renkle: ikinci yeri MAVİ yapmak birinci
     * (SARI) yeri değiştirmiyor. (Eskiden bu test hatayı belgeliyordu: renk
     * metne bağlıydı ve ilk yer de mavi boyanıyordu.)
     */
    @Test
    fun tekrarlananKelime_ikinciRenkIlkYeriDegistirmez() {
        val p = "o geldi, o gitti."
        val t = listOf<String?>(p)
        val a = DocRange(DocPos(0, 0), DocPos(0, 1))
        val bStart = at(p, "o gitti", 0)
        val b = DocRange(DocPos(0, bStart), DocPos(0, bStart + 1))
        // BookRepository.setHighlight'ın yaptığı.
        val first = HighlightRef.withPlaces(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, HighlightColor.YELLOW), listOf(encodePlace(0, a)))
        val second = HighlightRef.sourceAfterMarking(first, encodePlace(0, b), HighlightColor.BLUE)
        val key = highlightKey("o")
        val raw = mapOf(key to HighlightRef.places(second))
        val marks = markRanges(
            t,
            mapOf(key to HighlightRef.color(second)!!),
            placesInChapter(raw, 0),
            com.ahmety.uygulama.core.designsystem.placeColorsInChapter(raw, 0),
        )[0]
        assertEquals(HighlightColor.YELLOW, markAt(marks, 0)!!.value)
        assertEquals(HighlightColor.BLUE, markAt(marks, bStart)!!.value)
    }

    @Test
    fun ikiParagraf_resimVeSondakiBosluk_dortRenk() {
        val p1 = "Birinci paragraf burada bitiyor (gerçekten).  "
        val p2 = "  İkinci paragraf “alıntı” ile başlıyor."
        val t = listOf<String?>(p1, null, p2)
        HighlightColor.entries.forEach { c ->
            val r = shown(t, DocPos(0, at(p1, "burada", 2)), DocPos(2, at(p2, "alıntı", 2)))
            assertEquals("burada bitiyor (gerçekten).\n\nİkinci paragraf “alıntı”", saveAndRedraw(t, r, c))
            val r2 = shown(t, DocPos(2, at(p2, "paragraf", 3)), DocPos(0, at(p1, "Birinci", 0)))
            assertEquals("Birinci paragraf burada bitiyor (gerçekten).\n\nİkinci paragraf", saveAndRedraw(t, r2, c))
        }
    }

    @Test
    fun ucParagraf_ortadakiTamamen() {
        val t = listOf<String?>("Bir iki üç.", "Orta paragraf tamamen.", "Dört beş altı.")
        val r = shown(t, DocPos(0, 4), DocPos(2, 6))
        assertEquals("iki üç.\n\nOrta paragraf tamamen.\n\nDört beş", saveAndRedraw(t, r, HighlightColor.GREEN))
    }

    @Test
    fun altyaziSatirSonu_paragrafIcinde() {
        // Altyazı kalıbında iki satır tek paragrafta "\n" ile.
        val t = listOf<String?>("Nereye gidiyorsun?\nEve dönüyorum.", "Bekle beni.")
        val r = shown(t, DocPos(0, 8), DocPos(1, 3))
        assertEquals("gidiyorsun?\nEve dönüyorum.\n\nBekle", saveAndRedraw(t, r, HighlightColor.YELLOW))
    }

    @Test
    fun rakamVeKesme_tamKelime() {
        val p = "1990'larda 1.000.000 kişi %50 oranında 3,5 puan aldı; Kahneman'ın 2012’de dediği gibi."
        listOf("1990'larda", "1.000.000", "50", "3,5", "Kahneman'ın", "2012’de").forEach { w ->
            val i = at(p, w, w.length / 2)
            val r = wordRangeAt(p, i)!!
            assertEquals(w, p.substring(r.first, r.last + 1))
            val s = shown(listOf(p), DocPos(0, i), DocPos(0, i))
            assertEquals(w, docText(listOf(p), s))
        }
    }

    @Test
    fun arapcaKelime_tamKelime() {
        val p = "قَالَ الرَّجُلُ: «أَيْنَ الكِتَابُ؟» ثُمَّ ذَهَبَ."
        val i = at(p, "الكِتَابُ", 3)
        val r = shown(listOf(p), DocPos(0, i), DocPos(0, i + 1))
        assertEquals("الكِتَابُ", docText(listOf(p), r))
        val two = shown(listOf(p), DocPos(0, at(p, "أَيْنَ", 1)), DocPos(0, i))
        // ؟ artık cümle sonu: seçim tırnağın içindeki cümlenin başından
        // başladığı için soru işareti alınıyor, ardından saran tırnak çifti
        // ("ikisi ya da hiçbiri"; Latin yazıdaki “Where is the book?” ile aynı).
        // Eskiden ؟ cümle sonu sayılmadığı için beklenti tırnaksızdı.
        assertEquals("«أَيْنَ الكِتَابُ؟»", saveAndRedraw(listOf(p), two, HighlightColor.BLUE))
    }

    /** Arapça soru işareti (؟) cümle sonu (eskiden bu test hatayı belgeliyordu). */
    @Test
    fun arapcaSoruIsareti_cumleyiBitirir() {
        val p = "ما اسمك؟ اسمي أحمد."
        val s = sentenceAt(p, 1)!!
        assertEquals("ما اسمك؟", p.substring(s.first, s.last + 1))
    }

    /**
     * PDF: sayfa görünümünde 3. sayfada konmuş işaret, metin görünümünde 5.
     * sayfada da konunca 3. sayfada her geçişte boyanıyor (yeri yok), ama
     * kutu onu işaretsiz sayıyor ve "kaldır" hiçbir şey silmiyor.
     */
    @Test
    fun pdfSayfaIsareti_metinGorunumundeBoyaliVeKaldirilabilir() {
        val page3 = "Bu sayfada kelime geçiyor."
        val mark = PdfTextMark(
            key = highlightKey("kelime"),
            color = HighlightColor.RED,
            places = listOf(encodePlace(5, DocRange(DocPos(0, 0), DocPos(0, 6)))),
            spotPage = 3,
        )
        val (colors, places) = pdfTextMarksFor(listOf(mark), 3)
        val spans = markRanges(listOf<String?>(page3), colors, places)[0]
        val tapped = markAt(spans, at(page3, "kelime", 2))
        assertNotNull("3. sayfada boyalı", tapped)
        // openMark: anchor null → lastPlace = whole.
        val place = encodePlace(3, tapped!!.anchor ?: tapped.whole)
        // Eskiden kutu işaretsiz gösteriyor, kaldır hiçbir şey yapmıyordu.
        assertEquals(HighlightColor.RED, pdfTextCurrent(listOf(mark), "kelime", place))
        val source = HighlightRef.withPlaces(
            HighlightRef.encodeSpot(HighlightRef.encode(HighlightRef.KIND_BOOK, 1, HighlightColor.RED), 3, 0f, 0f, 1f, 1f),
            mark.places,
        )
        val after = HighlightRef.sourceAfterRemoving(source, place)!!
        assertNull(HighlightRef.spot(after)) // sayfa işareti gitti
        assertEquals(mark.places, HighlightRef.places(after)) // 5. sayfadaki metin yeri kaldı
    }

    /**
     * Sıradan kelimeler ("der", "gör", "av") ve "Plan B." cümleyi bitiriyor
     * (eskiden bu test hatayı belgeliyordu: kısaltma sayılıp sonraki cümle
     * de alınıyordu).
     */
    @Test
    fun kisaltmaListesi_derGorAv_cumleyiBitirir() {
        listOf(
            "Herkes böyle der. Ben inanmam.",
            "Gidip kendin gör. Sonra konuşuruz.",
            "Babam her kış av. Sonra döner.",
            "Plan B. Sonra ne olacak?",
        ).forEach { p ->
            val s = sentenceAt(p, 1)!!
            assertEquals(p.substring(0, p.indexOf(". ") + 1), p.substring(s.first, s.last + 1))
        }
    }
}

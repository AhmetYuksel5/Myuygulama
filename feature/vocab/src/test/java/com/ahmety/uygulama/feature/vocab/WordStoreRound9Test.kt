package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bilgi/görsel deposunun anahtarı kartın anahtarı; kart silme ve düzeltme
 * yalnız mavi/kırmızı işaretlere dokunuyor.
 */
class WordStoreRound9Test {

    private fun store(vararg pairs: Pair<String, String>) = mutableMapOf(*pairs)

    @Test
    fun `bilgi anahtari kart anahtari - DIS ile dis ayri`() {
        assertEquals(WordStoreKey.of("DIŞ"), WordStoreKey.of("dış"))
        assertNotEquals(WordStoreKey.of("DIŞ"), WordStoreKey.of("diş"))
        assertNotEquals(WordStoreKey.of("KIR"), WordStoreKey.of("kir"))
        assertEquals(highlightKey("Kelime"), WordStoreKey.of("kelime"))
    }

    @Test
    fun `DIS karti dis kartinin eski bilgisini okumuyor`() {
        // Eski depo: «diş» kartı "tooth" bilgisini lowercase anahtarla yazmış.
        val prefs = store("diş" to "{\"t\":\"tooth\"}")
        val found = WordStoreKey.find("DIŞ", shared = 'I' in "DIŞ") { prefs[it] }
        assertNull(found.raw)
        // «diş» kartı kendi bilgisini buluyor.
        assertEquals("{\"t\":\"tooth\"}", WordStoreKey.find("diş", false) { prefs[it] }.raw)
    }

    @Test
    fun `kart listesinde es yoksa I li kelimenin eski bilgisi tasiniyor`() {
        val prefs = store("diş" to "{\"t\":\"outside\"}")
        // Listede yalnız «DIŞ» var: eski «diş» anahtarı onun.
        val alone = WordStoreKey.sharedLegacy(listOf("DIŞ", "kitap"))
        val found = WordStoreKey.find("DIŞ", WordStoreKey.of("DIŞ") in alone) { prefs[it] }
        assertEquals("{\"t\":\"outside\"}", found.raw)
        assertEquals("diş", found.movedFrom)
        // «diş» kartı da listedeyse eski anahtar paylaşılıyor: okunmuyor.
        val both = WordStoreKey.sharedLegacy(listOf("DIŞ", "diş"))
        assertTrue(WordStoreKey.of("DIŞ") in both)
        assertNull(WordStoreKey.find("DIŞ", WordStoreKey.of("DIŞ") in both) { prefs[it] }.raw)
    }

    @Test
    fun `I icermeyen kelimede eski anahtar her zaman okunuyor, unutulani geri getirmiyor`() {
        val old = "İstanbul".lowercase()
        val prefs = store(old to "{\"t\":\"x\"}")
        assertEquals(old, WordStoreKey.legacy("İstanbul"))
        assertEquals("{\"t\":\"x\"}", WordStoreKey.find("İstanbul", 'I' in "İstanbul") { prefs[it] }.raw)
        // forget yeni anahtara boş değer yazıyor: eski anahtara düşülmüyor.
        prefs[WordStoreKey.of("İstanbul")] = ""
        assertNull(WordStoreKey.find("İstanbul", false) { prefs[it] }.raw)
        // Anahtarı değişmeyen kelimede eski anahtar yok.
        assertNull(WordStoreKey.legacy("kitap"))
    }

    @Test
    fun `liste dosyasi dis ile dis i ayri madde sayiyor`() {
        val parsed = WordListFile.parse("Liste\ndış\ndiş\nDIŞ\nKelime\nkelime")
        assertEquals(listOf("dış", "diş", "Kelime"), parsed?.entries)
    }

    private val base = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, BLUE)

    @Test
    fun `kart silinince ayni metnin sari ve yesil yerleri kaliyor`() {
        val source = HighlightRef.withPlaces(base, listOf("0:1.0-1.5", "2:3.0-3.5@YELLOW", "4:0.0-0.5@GREEN"))
        val rest = HighlightRef.sourceWithoutColors(source, HighlightRef.STUDIED_COLORS)
        assertNotNull(rest)
        assertEquals(listOf("2:3.0-3.5", "4:0.0-0.5"), HighlightRef.places(rest).map(HighlightRef::placeBody))
        assertTrue(HighlightRef.color(rest) !in HighlightRef.STUDIED_COLORS)
        assertEquals(YELLOW, HighlightRef.colorAt(rest, "2:3.0-3.5"))
        assertEquals(GREEN, HighlightRef.colorAt(rest, "4:0.0-0.5"))
    }

    @Test
    fun `yalniz mavi kirmizi kayit bütünuyle siliniyor`() {
        assertNull(HighlightRef.sourceWithoutColors(base, HighlightRef.STUDIED_COLORS))
        val placed = HighlightRef.withPlaces(base, listOf("0:1.0-1.5", "1:0.0-0.5@RED"))
        assertNull(HighlightRef.sourceWithoutColors(placed, HighlightRef.STUDIED_COLORS))
        // Sarı eski kayıt (yersiz) dokunulmadan kalıyor.
        val yellow = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, YELLOW)
        assertEquals(yellow, HighlightRef.sourceWithoutColors(yellow, HighlightRef.STUDIED_COLORS))
    }

    @Test
    fun `pdf sayfa isaretleri renge gore ayriliyor`() {
        val rect = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.2f))
        val blue = HighlightRef.encodeSpot(base, 2, rect)
        val both = HighlightRef.sourceAfterMarkingSpot(
            blue,
            HighlightRef.encode(HighlightRef.KIND_BOOK, 7, YELLOW),
            5,
            listOf(PdfRect(0.5f, 0.5f, 0.6f, 0.6f)),
        )
        assertEquals(BLUE, HighlightRef.color(both))
        val rest = HighlightRef.sourceWithoutColors(both, HighlightRef.STUDIED_COLORS)
        assertNotNull(rest)
        assertEquals(listOf(5), HighlightRef.spots(rest).map { it.page })
        assertEquals(YELLOW, HighlightRef.color(rest))
    }

    @Test
    fun `bagli sayfa isareti yeriyle birlikte gidiyor, bos kalan sayfadaki isaret metinde gizleniyor`() {
        val rect = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.2f))
        val linked = HighlightRef.sourceAfterMarkingSpot(null, base, 3, rect, link = "3:1.0-1.5")
        val withYellowSpot = HighlightRef.sourceAfterMarkingSpot(
            linked,
            HighlightRef.encode(HighlightRef.KIND_BOOK, 7, YELLOW),
            3,
            listOf(PdfRect(0.7f, 0.7f, 0.8f, 0.8f)),
        )
        val rest = HighlightRef.sourceWithoutColors(withYellowSpot, HighlightRef.STUDIED_COLORS)
        assertNotNull(rest)
        assertTrue(HighlightRef.places(rest).isEmpty())
        val spots = HighlightRef.spots(rest)
        assertEquals(1, spots.size)
        assertNull(spots.single().link)
        assertTrue(spots.single().textHidden)
        assertEquals(YELLOW, HighlightRef.color(rest))
    }

    @Test
    fun `duzeltme kaydi kart kismi ve geri kalan diye boluyor`() {
        val source = HighlightRef.withPlaces(base, listOf("0:1.0-1.5", "2:3.0-3.5@YELLOW", "3:0.0-0.5@RED"))
        val split = splitStudied(source)
        assertNotNull(split)
        split!!
        assertEquals(listOf("0:1.0-1.5", "3:0.0-0.5"), HighlightRef.places(split.studied).map(HighlightRef::placeBody))
        assertTrue(HighlightRef.color(split.studied) in HighlightRef.STUDIED_COLORS)
        assertEquals(RED, HighlightRef.colorAt(split.studied, "3:0.0-0.5"))
        assertEquals(listOf("2:3.0-3.5"), HighlightRef.places(split.rest).map(HighlightRef::placeBody))
        assertEquals(YELLOW, HighlightRef.color(split.rest))
        // Hepsi çalışılan renkteyse bölünmüyor (başlık olduğu gibi değişir).
        assertNull(splitStudied(HighlightRef.withPlaces(base, listOf("0:1.0-1.5"))))
        assertNull(splitStudied(base))
    }
}

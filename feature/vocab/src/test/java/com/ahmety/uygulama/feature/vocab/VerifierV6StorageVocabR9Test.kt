package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightColor.BLUE
import com.ahmety.uygulama.core.model.HighlightColor.GREEN
import com.ahmety.uygulama.core.model.HighlightColor.RED
import com.ahmety.uygulama.core.model.HighlightColor.YELLOW
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V6 doğrulayıcı, 9. tur: kelime bilgisi/görsel anahtarı, kart silme/düzeltme. */
class VerifierV6StorageVocabR9Test {

    private fun base(c: HighlightColor) = HighlightRef.encode(HighlightRef.KIND_BOOK, 7, c)
    private val rA = listOf(PdfRect(0.1f, 0.1f, 0.2f, 0.12f))
    private val rB = listOf(PdfRect(0.5f, 0.6f, 0.6f, 0.62f))

    @Test
    fun silme_karisikRenk_sariKalir_kartDuser() {
        val s = HighlightRef.withPlaces(base(BLUE), listOf("0:1.2-1.5", "0:3.1-3.4@YELLOW", "1:0.0-0.3@RED"))
        val rest = HighlightRef.sourceWithoutColors(s, HighlightRef.STUDIED_COLORS)
        assertNotNull(rest)
        assertEquals(YELLOW, HighlightRef.color(rest))
        assertEquals(listOf("0:3.1-3.4"), HighlightRef.places(rest).map(HighlightRef::placeBody))
        val split = splitStudied(s)!!
        assertTrue(HighlightRef.color(split.studied) in HighlightRef.STUDIED_COLORS)
        assertEquals(setOf("0:1.2-1.5", "1:0.0-0.3"), HighlightRef.places(split.studied).map(HighlightRef::placeBody).toSet())
        assertEquals(YELLOW, HighlightRef.color(split.rest))
    }

    @Test
    fun silme_pdf_ikiSayfa_yesilSayfaIsaretiKalir() {
        var s = HighlightRef.encodeSpot(base(BLUE), 2, rA)
        s = HighlightRef.sourceAfterMarkingSpot(s, base(GREEN), 5, rB)
        val rest = HighlightRef.sourceWithoutColors(s, HighlightRef.STUDIED_COLORS)
        assertNotNull(rest)
        assertEquals(listOf(5), HighlightRef.spots(rest).map { it.page })
        assertEquals(GREEN, HighlightRef.spotColor(rest, HighlightRef.spots(rest).single()))
        assertNull(HighlightRef.sourceWithoutColors(HighlightRef.encodeSpot(base(RED), 2, rA), HighlightRef.STUDIED_COLORS))
    }

    @Test
    fun eskiKayit_yersiz_maviTumdenSilinir_sariDokunulmaz() {
        assertNull(HighlightRef.sourceWithoutColors(base(BLUE), HighlightRef.STUDIED_COLORS))
        assertEquals(base(YELLOW), HighlightRef.sourceWithoutColors(base(YELLOW), HighlightRef.STUDIED_COLORS))
        assertNull(splitStudied(base(RED)))
    }

    @Test
    fun kalemDugmesi_yerVeSayfaIsaretiKorunur() {
        var s = HighlightRef.withPlaces(base(BLUE), listOf("0:1.2-1.5", "0:3.1-3.4@YELLOW"))
        s = HighlightRef.encodeSpot(s, 4, rA)
        val red = HighlightRef.withPen(s, RED)
        assertEquals(RED, HighlightRef.color(red))
        assertEquals(2, HighlightRef.places(red).size)
        assertEquals(YELLOW, HighlightRef.colorAt(red, "0:3.1-3.4"))
        assertEquals(RED, HighlightRef.colorAt(red, "0:1.2-1.5"))
        assertEquals(1, HighlightRef.spots(red).size)
        assertEquals(RED, HighlightRef.spotColor(red, HighlightRef.spots(red).single()))
    }

    @Test
    fun bilgiAnahtari_turkce() {
        assertTrue(WordStoreKey.of("DIŞ") != WordStoreKey.of("diş"))
        assertEquals(WordStoreKey.of("DIŞ"), WordStoreKey.of("dış"))
        assertEquals(highlightKey("İstanbul"), WordStoreKey.of("istanbul"))
    }

    // Silinen kartın bilgisi artık silmede unutuluyor (VocabRepository.deleteWord
    // → enrichment.forget); eski anahtarda «DIŞ»a taşınacak artık kalmıyor.

    /**
     * Görsel deposu kart listesini görmüyor: I içeren her başlıkta («It»,
     * «I wish…», «In») eski görsel dosyası hiç bulunmuyor / taşınmıyor.
     */
    @Test
    fun Iliuyesi_eskiGorselBulunabilmeli() {
        // Görsel deposu I'lı başlıkta eski dosyayı taşımadan okuyor.
        assertNotNull("«I wish I knew» kartının eski görseli aranmıyor", WordStoreKey.legacyImageKey("I wish I knew"))
        assertNull(WordStoreKey.legacyImageKey("dış"))
    }
}

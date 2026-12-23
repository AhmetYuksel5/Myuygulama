package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class CustomCategoryTest {
    @Test fun kayitGidipGeliyor() {
        val list = listOf(CustomCategory("o1", "İş"), CustomCategory("o2", "Banka ve fatura"))
        assertEquals(list, CustomCategories.decode(CustomCategories.encode(list)))
        val map = mapOf("com.a" to "o1", "com.b" to "o2")
        assertEquals(map, CustomCategories.decodeMap(CustomCategories.encodeMap(map)))
    }

    // Silinen kategorinin kimliği yeniye geçmesin: eski atamalar yeni kategoriye düşmesin.
    @Test fun yeniKimlikEnBuyuktenSonra() {
        assertEquals("o4", CustomCategories.newId(listOf(CustomCategory("o3", "x"), CustomCategory("o1", "y"))))
        assertEquals("o1", CustomCategories.newId(emptyList()))
    }

    @Test fun adTemizleniyor() = assertEquals("a b", CustomCategories.cleanName("  a\tb\n"))

    @Test fun seritSirasi() {
        val keys = CustomCategories.railKeys(
            listOf(AppCategory.SOCIAL, AppCategory.FINANCE),
            setOf(AppCategory.FINANCE),
            listOf(CustomCategory("o1", "İş")),
        )
        assertEquals(listOf("ALL", "SOCIAL", "c:o1"), keys)
    }

    @Test fun seritHarfiTurkce() {
        assertEquals("İ", CustomCategories.initial("iş"))
        assertEquals("I", CustomCategories.initial("ışık"))
        assertEquals("Ş", CustomCategories.initial("şirket"))
        assertEquals("\uD83C\uDFE0", CustomCategories.initial("\uD83C\uDFE0 Ev"))
        assertEquals("", CustomCategories.initial(""))
    }

    @Test fun seciliKategoriGorunurAlana() {
        // Görünüyorsa şerit yerinden oynamasın.
        assertEquals(null, RailScroll.target(start = 100, end = 148, scroll = 0, viewport = 360, margin = 16))
        assertEquals(null, RailScroll.target(start = 500, end = 548, scroll = 0, viewport = 0, margin = 16))
        assertEquals(204, RailScroll.target(start = 500, end = 548, scroll = 0, viewport = 360, margin = 16))
        assertEquals(84, RailScroll.target(start = 100, end = 148, scroll = 300, viewport = 360, margin = 16))
        assertEquals(0, RailScroll.target(start = 5, end = 53, scroll = 300, viewport = 360, margin = 16))
    }
}
